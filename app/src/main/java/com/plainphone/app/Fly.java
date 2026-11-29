package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;

/** Fly.io's Machines API: apps and their machines. */
final class Fly extends CloudService {

    private static final String[] HOSTS = {"api.machines.dev"};
    private static final String API = "https://api.machines.dev/v1";
    private static final int APPS = 8;

    Fly() {
        super("fly", "Fly.io", HOSTING, "#a78bfa", "Access token",
                "From fly tokens create, or the dashboard's Tokens page.",
                "Organisation (empty for personal)");
    }

    /** Macaroon tokens come with their own scheme word; plain tokens are bearer tokens. */
    private static Map<String, String> auth(String token) {
        return header("Authorization", token.startsWith("FlyV1 ") ? token : "Bearer " + token);
    }

    private static String get(String url, String token) throws Exception {
        return Http.get(url, null, HOSTS, auth(token)).body;
    }

    @Override Found connect(String token, String extra) throws Exception {
        String org = extra == null || extra.isEmpty() ? "personal" : extra;
        get(API + "/apps?org_slug=" + Http.q(org), token);
        return new Found(org, org);
    }

    @Override CloudReport report(Context c, DevAccount a, String token) throws Exception {
        CloudReport r = new CloudReport();
        JSONArray apps = array(new JSONObject(get(API + "/apps?org_slug=" + Http.q(a.base), token)), "apps");
        int[] machines = {0, 0};   // all, started
        for (int i = 0; i < apps.length() && i < APPS; i++) {
            String name = str(at(apps, i), "name");
            JSONArray list = new JSONArray();
            try {
                list = new JSONArray(get(API + "/apps/" + part(name) + "/machines", token));
            } catch (Exception ignored) {
                r.partial = true;
            }
            app(r, name, str(at(apps, i), "status"), list, machines);
        }
        r.value = machines[1] + "/" + machines[0];
        r.label = "machines running";
        r.kpi("Apps", apps.length());
        r.kpi("Machines", machines[0]);
        r.kpi("Running", machines[1]);
        return r;
    }

    static void app(CloudReport r, String name, String status, JSONArray machines, int[] count) {
        String url = "https://fly.io/apps/" + name;
        r.section("Apps").add(name, status + " · " + machines.length() + " machines", null, url);
        for (int i = 0; i < machines.length(); i++) {
            JSONObject m = at(machines, i);
            String id = str(m, "id"), state = str(m, "state"), label = name + " · " + str(m, "region");
            count[0]++;
            if ("started".equals(state)) count[1]++;
            String failing = "";
            JSONArray checks = array(m, "checks");
            for (int j = 0; j < checks.length(); j++) {
                if ("critical".equals(str(at(checks, j), "status"))) failing = str(at(checks, j), "name");
            }
            r.section("Machines").add(label + " · " + str(m, "name"), state
                            + (failing.isEmpty() ? "" : " · check " + failing + " failing"),
                    failing.isEmpty() ? null : Boolean.FALSE, url);
            if (!failing.isEmpty() || "failed".equals(state)) {
                r.issues.add(new CloudReport.Issue(CloudReport.Health.BAD, label + " unhealthy",
                        failing.isEmpty() ? state : "check " + failing, url).of(CloudReport.ERROR, id));
            }
            JSONArray events = array(m, "events");
            for (int j = 0; j < events.length() && j < 5; j++) {
                JSONObject e = at(events, j);
                long when = e.optLong("timestamp", 0);
                r.events.add(new CloudEvent("fly|" + id + "|" + when + "|" + str(e, "type"),
                        CloudReport.DEPLOY, "failed".equals(str(e, "status")) ? CloudReport.Health.BAD
                        : CloudReport.Health.OK, str(e, "type") + " · " + label, str(e, "status"), url,
                        id, when));
            }
            r.actions.add(new CloudReport.Action(id, "Restart " + label + " " + str(m, "name"),
                    "The machine restarts.",
                    token -> Http.send("POST", API + "/apps/" + part(name) + "/machines/" + part(id)
                            + "/restart", null, HOSTS, null, auth(token))));
        }
    }
}
