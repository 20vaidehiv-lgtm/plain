package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Render: services, their deploys and logs. */
final class Render extends CloudService {

    private static final String[] HOSTS = {"api.render.com"};
    private static final String API = "https://api.render.com/v1";
    private static final int SERVICES = 8;

    Render() {
        super("render", "Render", HOSTING, "#ffffff", "API key", "Account settings, API keys.", null);
    }

    @Override Found connect(String key, String extra) throws Exception {
        JSONArray owners = Http.getArray(API + "/owners?limit=20", key, HOSTS, null);
        String name = str(at(owners, 0).optJSONObject("owner"), "name");
        return new Found(name.isEmpty() ? "Render" : name, "");
    }

    @Override CloudReport report(Context c, DevAccount a, String key) throws Exception {
        CloudReport r = new CloudReport();
        JSONArray services = Http.getArray(API + "/services?limit=" + SERVICES, key, HOSTS, null);
        List<Long> times = new ArrayList<>();
        for (int i = 0; i < services.length() && i < SERVICES; i++) {
            JSONObject s = at(services, i).optJSONObject("service");
            if (s == null) continue;
            JSONArray deploys = new JSONArray();
            try {
                deploys = Http.getArray(API + "/services/" + part(str(s, "id")) + "/deploys?limit=10",
                        key, HOSTS, null);
            } catch (Exception ignored) {
                r.partial = true;
            }
            service(r, s, deploys, times);
        }
        totals(r, services.length(), times, System.currentTimeMillis());
        return r;
    }

    static void service(CloudReport r, JSONObject s, JSONArray deploys, List<Long> times) {
        String id = str(s, "id"), name = str(s, "name"), url = str(s, "dashboardUrl");
        String owner = str(s, "ownerId"), type = str(s, "type").replace('_', ' ');
        boolean suspended = "suspended".equals(str(s, "suspended"));
        String latest = "";
        for (int i = 0; i < deploys.length(); i++) {
            JSONObject d = at(deploys, i).optJSONObject("deploy");
            if (d == null) continue;
            String status = str(d, "status");
            boolean failed = status.endsWith("_failed"), live = "live".equals(status);
            long when = time(str(d, "createdAt"));
            times.add(when);
            JSONObject commit = d.optJSONObject("commit");
            String message = str(commit, "message").split("\n", 2)[0];
            r.events.add(new CloudEvent("render|" + str(d, "id"), CloudReport.DEPLOY,
                    failed ? CloudReport.Health.BAD : live || "deactivated".equals(status)
                            ? CloudReport.Health.OK : CloudReport.Health.UNKNOWN,
                    (failed ? "Deploy failed · " : "Deploy · ") + name,
                    status.replace('_', ' ') + (message.isEmpty() ? "" : " · " + message), url, id, when));
            if (latest.isEmpty() && (failed || live)) {
                latest = status;
                if (failed) {
                    CloudReport.Issue issue = new CloudReport.Issue(CloudReport.Health.BAD,
                            name + " deploy failed", message, url).of(CloudReport.DEPLOY, id);
                    issue.listed = true;
                    r.issues.add(issue);
                }
            }
        }
        r.section("Services").add(name, type + (suspended ? " · suspended"
                        : latest.isEmpty() ? "" : " · " + latest.replace('_', ' ')),
                latest.isEmpty() || suspended ? null : "live".equals(latest), url.isEmpty() ? null : url);
        if (suspended) {
            r.issues.add(new CloudReport.Issue(CloudReport.Health.WARN, name + " suspended", type, url)
                    .of(CloudReport.OTHER, id));
            return;
        }
        String base = API + "/services/" + part(id);
        r.actions.add(new CloudReport.Action(id, "Deploy " + name, "Starts a new deploy.",
                key -> Http.send("POST", base + "/deploys", key, HOSTS, new JSONObject(), null)));
        if (!"static site".equals(type) && !"cron job".equals(type)) {
            r.actions.add(new CloudReport.Action(id, "Restart " + name,
                    "The running service restarts.",
                    key -> Http.send("POST", base + "/restart", key, HOSTS, null, null)));
        }
        r.logs.add(new CloudReport.LogSource(id, name, key -> logs(key, owner, id)));
    }

    private static List<CloudReport.LogLine> logs(String key, String owner, String resource)
            throws Exception {
        JSONObject o = Http.getObject(API + "/logs?ownerId=" + Http.q(owner) + "&resource="
                + Http.q(resource) + "&limit=100&direction=backward", key, HOSTS, null);
        return lines(array(o, "logs"));
    }

    /** Oldest first, whichever way the service sent them. */
    static List<CloudReport.LogLine> lines(JSONArray logs) {
        List<CloudReport.LogLine> out = new ArrayList<>();
        for (int i = 0; i < logs.length(); i++) {
            JSONObject l = at(logs, i);
            String level = "";
            JSONArray labels = array(l, "labels");
            for (int j = 0; j < labels.length(); j++) {
                if ("level".equals(str(at(labels, j), "name"))) level = str(at(labels, j), "value");
            }
            out.add(new CloudReport.LogLine(time(str(l, "timestamp")), level(level), str(l, "message")));
        }
        Collections.sort(out, (x, y) -> Long.compare(x.time, y.time));
        return out;
    }

    static void totals(CloudReport r, int services, List<Long> times, long now) {
        r.value = String.valueOf(services);
        r.label = services == 1 ? "service" : "services";
        r.trend = CloudReport.perDay(times, 14, now);
        r.kpi("Services", services);
        r.kpi("Deploys 7 d", Math.round(CloudReport.sum(CloudReport.perDay(times, 7, now))));
        r.charts.add(new CloudReport.Chart("Deploys per day", true, r.trend,
                CloudReport.dayTips(r.trend, "deploy", "deploys"), "14 days ago", "today"));
    }
}
