package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Vercel REST calls for {@link VercelPanel} and {@link DevAccountsActivity}. */
final class Vercel {

    private Vercel() {}

    static final String[] HOSTS = {"api.vercel.com"};
    private static final String API = "https://api.vercel.com";

    private static String team(DevAccount a) {
        return a.teamId() != null ? "&teamId=" + a.teamId() : "";
    }

    static CloudService service() {
        return new CloudService(DevAccount.VERCEL, "Vercel", CloudService.HOSTING, "#ffffff", "Token",
                "Account settings, Tokens.", null) {
            @Override Found connect(String token, String extra) throws Exception {
                JSONObject o = Http.getObject(API + "/v2/user", token, HOSTS, null);
                JSONObject u = o.optJSONObject("user");
                String name = u != null ? u.optString("username") : o.optString("username");
                return new Found(name.isEmpty() ? "Vercel" : name, "");
            }

            @Override CloudReport report(Context c, DevAccount a, String token) throws Exception {
                return Vercel.report(c, a, token);
            }
        };
    }

    /** Projects to offer in the WATCHING list: {@code {id, name}}. */
    static List<String[]> watchCandidates(Context ctx, DevAccount a, String token) throws Exception {
        List<String[]> out = new ArrayList<>();
        JSONObject o = Http.getObject(API + "/v9/projects?limit=100" + team(a), token, HOSTS, null);
        JSONArray arr = o.optJSONArray("projects");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.getJSONObject(i);
                out.add(new String[]{p.optString("id"), p.optString("name")});
            }
        }
        return out;
    }

    static List<ServiceData.Section> sections(Context ctx, DevAccount a, String token) throws Exception {
        return report(ctx, a, token).sections;
    }

    static CloudReport report(Context ctx, DevAccount a, String token) throws Exception {
        CloudReport report = new CloudReport();
        List<ServiceData.Section> out = new ArrayList<>();
        report.sections = out;

        // Project index (id + name -> project object) — also used to prettify deploys.
        Map<String, JSONObject> byId = new HashMap<>();
        try {
            JSONObject o = Http.getObject(API + "/v9/projects?limit=100" + team(a), token, HOSTS, null);
            JSONArray arr = o.optJSONArray("projects");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject p = arr.getJSONObject(i);
                    byId.put(p.optString("id"), p);
                }
            }
        } catch (Exception ignored) {
        }

        // --- Watched projects: framework + production state ------------------
        if (!a.watch.isEmpty()) {
            ServiceData.Section projects = new ServiceData.Section("Projects");
            for (String id : a.watch) {
                JSONObject p = byId.get(id);
                if (p == null) {
                    String tq = team(a).isEmpty() ? "" : "?" + team(a).substring(1);
                    try {
                        p = Http.getObject(API + "/v9/projects/" + Http.q(id) + tq, token, HOSTS, null);
                    } catch (Exception e) {
                        projects.add(id, "unavailable", Boolean.FALSE, null);
                        continue;
                    }
                }
                String name = p.optString("name", id);
                String framework = p.optString("framework", "");
                if (framework == null || framework.isEmpty() || "null".equals(framework)) framework = "-";
                JSONObject prod = null;
                JSONObject targets = p.optJSONObject("targets");
                if (targets != null) prod = targets.optJSONObject("production");
                String state = prod == null ? "" : prod.optString("readyState", prod.optString("state", ""));
                long created = prod == null ? 0 : prod.optLong("createdAt", prod.optLong("created", 0));
                Boolean ok = state.isEmpty() ? null : ("READY".equals(state) ? Boolean.TRUE
                        : ("ERROR".equals(state) || "CANCELED".equals(state) ? Boolean.FALSE : null));
                StringBuilder sub = new StringBuilder(framework);
                if (!state.isEmpty()) sub.append(" · prod ").append(state);
                if (created > 0) sub.append(" · ").append(Fmt.age(created));
                projects.add(name, sub.toString(), ok, "https://" + name + ".vercel.app");
            }
            if (!projects.rows.isEmpty()) out.add(projects);

            // --- Domains per watched project -------------------------------
            ServiceData.Section domains = new ServiceData.Section("Domains");
            for (String id : a.watch) {
                String name = byId.containsKey(id) ? byId.get(id).optString("name", id) : id;
                try {
                    JSONObject o = Http.getObject(
                            API + "/v9/projects/" + Http.q(id) + "/domains?limit=20" + team(a),
                            token, HOSTS, null);
                    JSONArray arr = o.optJSONArray("domains");
                    if (arr == null) continue;
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject d = arr.getJSONObject(i);
                        boolean verified = d.optBoolean("verified", true);
                        if (!verified) {
                            report.issues.add(new CloudReport.Issue(CloudReport.Health.WARN,
                                    d.optString("name") + " unverified", name + " · domain",
                                    "https://" + d.optString("name")).of(CloudReport.OTHER, id));
                        }
                        domains.add(d.optString("name"),
                                name + " · " + (verified ? "verified" : "unverified"),
                                verified ? Boolean.TRUE : Boolean.FALSE,
                                "https://" + d.optString("name"));
                    }
                } catch (Exception ignored) {
                    report.partial = true;
                }
            }
            if (!domains.rows.isEmpty()) out.add(domains);
        }

        // --- Web Analytics traffic (production, last 30d) -------------------
        // Only token-scoped endpoint that reports request volume; needs Web
        // Analytics enabled on the project (else 4xx). Bandwidth / edge-request
        // / function-invocation / storage-size counters are Observability Plus
        // only and not wired. Uses watched projects, else the whole list.
        ServiceData.Section traffic = new ServiceData.Section("Traffic · 30d");
        long since = System.currentTimeMillis() - 30L * 24 * 3600 * 1000;
        List<String> ids = new ArrayList<>(a.watch.isEmpty() ? byId.keySet() : a.watch);
        int errs = 0;
        for (int i = 0; i < ids.size() && i < 12; i++) {
            String id = ids.get(i);
            String name = byId.containsKey(id) ? byId.get(id).optString("name", id) : id;
            try {
                JSONObject o = Http.getObject(
                        API + "/v1/query/web-analytics/visits/count?projectId=" + Http.q(id)
                                + "&since=" + since + "&until=" + System.currentTimeMillis() + team(a),
                        token, HOSTS, null);
                JSONObject d = o.optJSONObject("data");
                if (d == null) continue;
                long views = d.optLong("pageviews", 0);
                long visitors = d.optLong("visitors", 0);
                traffic.add(name, compact(views) + " views · " + compact(visitors) + " visitors");
            } catch (Exception e) {
                errs++;
            }
        }
        if (traffic.rows.isEmpty() && !ids.isEmpty()) {
            traffic.add(errs > 0 ? "Web Analytics not enabled" : "No traffic data",
                    errs > 0 ? "enable it per-project on vercel.com" : "last 30 days", Boolean.FALSE, null);
        }
        if (!traffic.rows.isEmpty()) out.add(traffic);

        // --- Recent deployments + state tally -------------------------------
        ServiceData.Section deploys = new ServiceData.Section("Recent deployments");
        Map<String, Integer> tally = new LinkedHashMap<>();
        long newest = 0;
        JSONObject o = Http.getObject(API + "/v6/deployments?limit=" + HISTORY + team(a), token, HOSTS, null);
        JSONArray arr = o.optJSONArray("deployments");
        if (arr != null) {
            summarise(report, arr, System.currentTimeMillis(), team(a));
            for (int i = 0; i < arr.length() && i < LISTED; i++) {
                JSONObject d = arr.getJSONObject(i);
                String state = d.optString("state", d.optString("readyState", "")); // READY/ERROR/BUILDING/…
                String project = d.optString("name");
                String branch = branchOf(d);
                long when = d.optLong("created", d.optLong("createdAt", 0));
                if (when > newest) newest = when;
                if (!state.isEmpty()) {
                    Integer n = tally.get(state);
                    tally.put(state, n == null ? 1 : n + 1);
                }
                Boolean ok = state.isEmpty() ? null : ("READY".equals(state) ? Boolean.TRUE
                        : ("ERROR".equals(state) || "CANCELED".equals(state) ? Boolean.FALSE : null));
                String url = d.optString("inspectorUrl", null);
                if (url == null || url.isEmpty()) {
                    String host = d.optString("url");
                    url = host.isEmpty() ? null : "https://" + host;
                }
                deploys.add(project,
                        state + (branch.isEmpty() ? "" : " · " + branch) + " · " + Fmt.age(when),
                        ok, url);
            }
        }

        // Summary goes first: counts by state over the pulled window + last deploy.
        if (!tally.isEmpty()) {
            ServiceData.Section summary = new ServiceData.Section("Summary");
            for (Map.Entry<String, Integer> e : tally.entrySet()) {
                summary.add(e.getKey(), e.getValue() + " of " + Math.min(arr.length(), LISTED));
            }
            if (newest > 0) summary.add("Last deploy", Fmt.age(newest));
            out.add(summary);
        }
        out.add(deploys);
        return report;
    }

    /** Deployments asked for, and how many of the newest are listed. */
    private static final int HISTORY = 100, LISTED = 20;
    private static final long DAY = 24L * 3600 * 1000;

    /**
     * Headline, charts and problems from the deployment list, newest first. A project is failing
     * when its newest finished deployment failed.
     */
    static void summarise(CloudReport r, JSONArray deployments, long now) {
        summarise(r, deployments, now, "");
    }

    static void summarise(CloudReport r, JSONArray deployments, long now, String team) {
        events(r, deployments, team);
        List<Long> times = new ArrayList<>();
        List<Long> failedTimes = new ArrayList<>();
        Set<String> judged = new HashSet<>();
        List<double[]> builds = new ArrayList<>();   // {seconds, failed}, newest first
        long oldest = now;
        for (int i = 0; i < deployments.length(); i++) {
            JSONObject d = deployments.optJSONObject(i);
            if (d == null) continue;
            String state = d.optString("state", d.optString("readyState", ""));
            String project = d.optString("name");
            long when = d.optLong("created", d.optLong("createdAt", 0));
            boolean failed = "ERROR".equals(state);
            if (when > 0) {
                times.add(when);
                oldest = Math.min(oldest, when);
                if (failed) failedTimes.add(when);
            }
            if ((failed || "READY".equals(state)) && judged.add(project) && failed) {
                String branch = branchOf(d);
                String url = d.optString("inspectorUrl", "");
                CloudReport.Issue issue = new CloudReport.Issue(CloudReport.Health.BAD,
                        project + " build failed", (branch.isEmpty() ? "" : branch + " · ") + Fmt.age(when),
                        url.isEmpty() ? null : url).of(CloudReport.DEPLOY, d.optString("uid"));
                issue.listed = true;
                r.issues.add(issue);
            }
            long start = d.optLong("buildingAt", 0), end = d.optLong("ready", 0);
            if (builds.size() < 10 && start > 0 && end > start) {
                builds.add(new double[]{(end - start) / 1000.0, failed ? 1 : 0});
            }
        }
        double[] week = CloudReport.perDay(times, 7, now);
        r.value = String.valueOf(Math.round(sum(week)));
        r.label = "deploys, 7 days";
        // A full page says nothing about the days before its oldest entry.
        long reach = (now - oldest) / DAY + 1;
        int days = deployments.length() >= HISTORY ? (int) Math.max(1, Math.min(14, reach)) : 14;
        double[] daily = CloudReport.perDay(times, days, now);
        r.trend = daily;
        r.kpis.add(new CloudReport.Kpi("Deploys 7 d", r.value));
        r.kpis.add(new CloudReport.Kpi("Failed 7 d",
                String.valueOf(Math.round(sum(CloudReport.perDay(failedTimes, 7, now))))));
        if (!builds.isEmpty()) {
            r.kpis.add(new CloudReport.Kpi("Last build", Math.round(builds.get(0)[0]) + " s"));
        }
        if (days > 1 && !times.isEmpty()) {
            r.charts.add(new CloudReport.Chart("Deploys per day", true, daily,
                    CloudReport.dayTips(daily, "deploy", "deploys"), days + " days ago", "today"));
        }
        if (builds.size() > 1) {
            int n = builds.size();
            double[] seconds = new double[n];
            boolean[] bad = new boolean[n];
            String[] tips = new String[n];
            for (int i = 0; i < n; i++) {
                double[] b = builds.get(n - 1 - i);
                seconds[i] = b[0];
                bad[i] = b[1] > 0;
                tips[i] = Math.round(b[0]) + " s" + (bad[i] ? ", failed" : "");
            }
            CloudReport.Chart chart = new CloudReport.Chart("Build time", true, seconds, tips,
                    "older", "latest");
            chart.bad = bad;
            r.charts.add(chart);
        }
    }

    private static double sum(double[] values) {
        return CloudReport.sum(values);
    }

    /** Deployments that get a build log and actions: the newest few and every failed one listed. */
    private static final int WITH_LOG = 8;

    /** Feed entries, build logs, redeploys and rollbacks from the deployment list, newest first. */
    private static void events(CloudReport r, JSONArray deployments, String team) {
        Set<String> newest = new HashSet<>(), rollback = new HashSet<>(), live = new HashSet<>();
        for (int i = 0; i < deployments.length() && i < LISTED; i++) {
            JSONObject d = deployments.optJSONObject(i);
            if (d == null) continue;
            String uid = d.optString("uid"), project = d.optString("name");
            if (uid.isEmpty()) continue;
            String state = d.optString("state", d.optString("readyState", ""));
            String branch = branchOf(d), url = d.optString("inspectorUrl", "");
            boolean failed = "ERROR".equals(state), ready = "READY".equals(state);
            boolean production = "production".equals(d.optString("target"));
            long when = d.optLong("created", d.optLong("createdAt", 0));
            r.events.add(new CloudEvent("vercel|" + uid, CloudReport.DEPLOY,
                    failed ? CloudReport.Health.BAD : ready || "CANCELED".equals(state)
                            ? CloudReport.Health.OK : CloudReport.Health.UNKNOWN,
                    (failed ? "Build failed · " : ready ? "Deployed · " : "Building · ") + project,
                    (branch.isEmpty() ? "" : branch + " · ") + (production ? "production" : "preview"),
                    url, uid, when));
            if (i < WITH_LOG || failed) {
                r.logs.add(new CloudReport.LogSource(uid, project + " build · " + Fmt.age(when),
                        token -> lines(Http.getArray(API + "/v3/deployments/" + Http.q(uid)
                                + "/events?builds=1&direction=forward&limit=500" + team, token, HOSTS, null))));
            }
            if (newest.add(project) || failed) {
                r.actions.add(new CloudReport.Action(uid, "Redeploy " + project,
                        "Builds this deployment's source again" + (production ? " for production." : "."),
                        token -> {
                            JSONObject body = new JSONObject().put("deploymentId", uid).put("name", project);
                            if (production) body.put("target", "production");
                            Http.send("POST", API + "/v13/deployments?forceNew=1" + team, token, HOSTS, body, null);
                        }));
            }
            String id = d.optString("projectId");
            if (!ready || !production || id.isEmpty()) continue;
            // The first good production deploy is what is live; the next one is where to go back to.
            if (live.add(project)) continue;
            if (rollback.add(project)) {
                String query = team.isEmpty() ? "" : "?" + team.substring(1);
                r.actions.add(new CloudReport.Action(uid, "Roll " + project + " back to " + Fmt.age(when),
                        "Production serves this earlier deployment" + (branch.isEmpty() ? "." : " (" + branch + ")."),
                        token -> Http.send("POST", API + "/v10/projects/" + Http.q(id) + "/promote/"
                                + Http.q(uid) + query, token, HOSTS, null, null)));
            }
        }
    }

    /** A deployment's build events as log lines. */
    static List<CloudReport.LogLine> lines(JSONArray events) {
        List<CloudReport.LogLine> out = new ArrayList<>();
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (e == null) continue;
            JSONObject payload = e.optJSONObject("payload");
            String text = payload != null && payload.has("text") ? payload.optString("text") : e.optString("text");
            if (text.isEmpty()) continue;
            String type = e.optString("type");
            String level = "fatal".equals(type) || "stderr".equals(type) ? "bad" : "info";
            out.add(new CloudReport.LogLine(e.optLong("created", e.optLong("date", 0)), level, text));
        }
        return out;
    }

    /** 1234 -> "1.2k", 1200000 -> "1.2M". */
    private static String compact(long n) {
        if (n < 1000) return Long.toString(n);
        if (n < 1_000_000) return String.format("%.1fk", n / 1000.0);
        return String.format("%.1fM", n / 1_000_000.0);
    }

    private static String branchOf(JSONObject d) {
        JSONObject meta = d.optJSONObject("meta");
        if (meta != null) {
            String b = meta.optString("githubCommitRef", meta.optString("gitBranch", ""));
            String sha = meta.optString("githubCommitSha", "");
            if (!b.isEmpty()) return sha.length() >= 7 ? b + "@" + sha.substring(0, 7) : b;
        }
        return "";
    }
}
