package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/** Neon: projects, storage, compute time, branches, endpoints and operations. */
final class Neon extends CloudService {

    private static final String[] HOSTS = {"console.neon.tech"};
    private static final String API = "https://console.neon.tech/api/v2";
    /** Projects looked at in detail, to stay within a handful of requests. */
    private static final int DETAILED = 4;

    Neon() {
        super("neon", "Neon", DATA_GROUP, "#37c38f", "API key",
                "Account settings, API keys. A personal key reads your projects.", null);
    }

    @Override Found connect(String key, String extra) throws Exception {
        // Keys of an organisation have no personal organisations to list.
        String org = "", label = "";
        try {
            JSONArray orgs = array(Http.getObject(API + "/users/me/organizations", key, HOSTS, null),
                    "organizations");
            if (orgs.length() > 0) {
                org = str(at(orgs, 0), "id");
                label = str(at(orgs, 0), "name");
            }
        } catch (Http.HttpException e) {
            if (e.status == 401) throw e;
        }
        Http.getObject(projectsUrl(org), key, HOSTS, null);
        return new Found(label.isEmpty() ? "Neon" : label, org);
    }

    private static String projectsUrl(String org) {
        return API + "/projects?limit=50" + (org.isEmpty() ? "" : "&org_id=" + Http.q(org));
    }

    @Override CloudReport report(Context c, DevAccount a, String key) throws Exception {
        CloudReport r = new CloudReport();
        JSONArray projects = array(Http.getObject(projectsUrl(a.base), key, HOSTS, null), "projects");
        projects(r, projects);
        for (int i = 0; i < projects.length() && i < DETAILED; i++) {
            JSONObject p = at(projects, i);
            String id = str(p, "id"), name = str(p, "name");
            String base = API + "/projects/" + part(id);
            try {
                branches(r, name, array(Http.getObject(base + "/branches", key, HOSTS, null), "branches"));
            } catch (Exception ignored) {
                r.partial = true;
            }
            try {
                operations(r, name,
                        array(Http.getObject(base + "/operations?limit=20", key, HOSTS, null), "operations"));
            } catch (Exception ignored) {
                r.partial = true;
            }
            try {
                endpoints(r, base, name,
                        array(Http.getObject(base + "/endpoints", key, HOSTS, null), "endpoints"));
            } catch (Exception ignored) {
                r.partial = true;
            }
        }
        return r;
    }

    static void projects(CloudReport r, JSONArray projects) {
        double storage = 0, compute = 0;
        ServiceData.Section list = r.section("Projects");
        for (int i = 0; i < projects.length(); i++) {
            JSONObject p = at(projects, i);
            storage += p.optDouble("synthetic_storage_size", 0);
            compute += p.optDouble("cpu_used_sec", 0);
            list.add(str(p, "name"), str(p, "region_id") + " · "
                    + Fmt.bytes((long) p.optDouble("synthetic_storage_size", 0)),
                    null, "https://console.neon.tech/app/projects/" + str(p, "id"));
        }
        r.value = Fmt.bytes((long) storage);
        r.label = "storage";
        r.kpi("Projects", projects.length());
        r.kpi("Storage", r.value);
        r.kpi("CPU time", String.format(java.util.Locale.US, "%.1f h", compute / 3600));
    }

    static void branches(CloudReport r, String project, JSONArray branches) {
        ServiceData.Section s = r.section("Branches");
        for (int i = 0; i < branches.length(); i++) {
            JSONObject b = at(branches, i);
            s.add(project + " / " + str(b, "name"), str(b, "current_state") + " · "
                    + Fmt.bytes(b.optLong("logical_size", 0)));
        }
    }

    static void operations(CloudReport r, String project, JSONArray operations) {
        for (int i = 0; i < operations.length(); i++) {
            JSONObject o = at(operations, i);
            String status = str(o, "status"), action = str(o, "action").replace('_', ' ');
            long when = time(str(o, "created_at"));
            boolean failed = "failed".equals(status) || "error".equals(status);
            r.events.add(new CloudEvent("neon-op|" + str(o, "id"), CloudReport.DATA,
                    failed ? CloudReport.Health.BAD : CloudReport.Health.OK,
                    action + " · " + project, failed ? str(o, "error") : status, null,
                    str(o, "endpoint_id"), when));
            // Only the newest operation says whether something is wrong now.
            if (failed && i == 0) {
                CloudReport.Issue issue = new CloudReport.Issue(CloudReport.Health.BAD,
                        project + ": " + action + " failed", str(o, "error"), null)
                        .of(CloudReport.DATA, str(o, "endpoint_id"));
                issue.listed = false;
                r.issues.add(issue);
            }
        }
    }

    static void endpoints(CloudReport r, String projectUrl, String project, JSONArray endpoints) {
        ServiceData.Section s = r.section("Computes");
        for (int i = 0; i < endpoints.length(); i++) {
            JSONObject e = at(endpoints, i);
            String id = str(e, "id"), state = str(e, "current_state"), name = project + " · " + str(e, "type");
            s.add(name, state + " · " + str(e, "host"));
            String url = projectUrl + "/endpoints/" + part(id);
            if ("active".equals(state)) {
                r.actions.add(new CloudReport.Action(id, "Suspend " + name,
                        "Open connections to this compute are closed.",
                        key -> Http.send("POST", url + "/suspend", key, HOSTS, null, null)));
            }
            r.actions.add(new CloudReport.Action(id, "Restart " + name,
                    "The compute restarts and connections drop.",
                    key -> Http.send("POST", url + "/restart", key, HOSTS, null, null)));
        }
    }
}
