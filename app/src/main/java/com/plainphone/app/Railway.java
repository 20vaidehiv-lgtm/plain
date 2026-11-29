package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Railway's GraphQL API: projects, deployments and their logs. */
final class Railway extends CloudService {

    private static final String[] HOSTS = {"backboard.railway.com"};
    private static final String API = "https://backboard.railway.com/graphql/v2";
    private static final int PROJECTS = 8;

    Railway() {
        super("railway", "Railway", HOSTING, "#ffffff", "API token",
                "Account settings, Tokens. An account token sees all your projects.", null);
    }

    /** The {@code data} of a query; a refused query answers 200 with an {@code errors} list. */
    private static JSONObject query(String token, String query, JSONObject variables) throws Exception {
        JSONObject body = new JSONObject().put("query", query);
        if (variables != null) body.put("variables", variables);
        JSONObject answer = Http.postObject(API, token, HOSTS, body, null);
        return data(answer);
    }

    static JSONObject data(JSONObject answer) throws Exception {
        JSONObject data = answer.optJSONObject("data");
        JSONArray errors = answer.optJSONArray("errors");
        if (data == null || (errors != null && errors.length() > 0)) {
            throw new Http.HttpException(403, "", java.util.Collections.emptyMap());
        }
        return data;
    }

    private static JSONArray projects(String token) throws Exception {
        return array(query(token, "query { projects { edges { node { id name } } } }", null)
                .optJSONObject("projects"), "edges");
    }

    @Override Found connect(String token, String extra) throws Exception {
        JSONArray projects = projects(token);
        return new Found(projects.length() == 1 ? str(at(projects, 0).optJSONObject("node"), "name")
                : "Railway", "");
    }

    @Override CloudReport report(Context c, DevAccount a, String token) throws Exception {
        CloudReport r = new CloudReport();
        JSONArray projects = projects(token);
        List<Long> times = new ArrayList<>();
        for (int i = 0; i < projects.length() && i < PROJECTS; i++) {
            JSONObject p = at(projects, i).optJSONObject("node");
            if (p == null) continue;
            JSONArray deployments = new JSONArray();
            try {
                deployments = array(query(token, "query deployments($input: DeploymentListInput!, $first: Int) "
                                + "{ deployments(input: $input, first: $first) { edges { node "
                                + "{ id status createdAt url staticUrl } } } }",
                        new JSONObject().put("input", new JSONObject().put("projectId", str(p, "id")))
                                .put("first", 10)).optJSONObject("deployments"), "edges");
            } catch (Exception ignored) {
                r.partial = true;
            }
            project(r, str(p, "id"), str(p, "name"), deployments, times);
        }
        r.value = String.valueOf(projects.length());
        r.label = projects.length() == 1 ? "project" : "projects";
        r.trend = CloudReport.perDay(times, 14, System.currentTimeMillis());
        r.kpi("Projects", projects.length());
        r.kpi("Deploys 14 d", Math.round(CloudReport.sum(r.trend)));
        r.charts.add(new CloudReport.Chart("Deploys per day", true, r.trend,
                CloudReport.dayTips(r.trend, "deploy", "deploys"), "14 days ago", "today"));
        return r;
    }

    static void project(CloudReport r, String projectId, String name, JSONArray edges, List<Long> times) {
        String url = "https://railway.com/project/" + projectId;
        String latest = "";
        for (int i = 0; i < edges.length(); i++) {
            JSONObject d = at(edges, i).optJSONObject("node");
            if (d == null) continue;
            String id = str(d, "id"), status = str(d, "status");
            boolean failed = "FAILED".equals(status) || "CRASHED".equals(status);
            boolean ok = "SUCCESS".equals(status) || "SLEEPING".equals(status);
            long when = time(str(d, "createdAt"));
            times.add(when);
            r.events.add(new CloudEvent("railway|" + id, CloudReport.DEPLOY,
                    failed ? CloudReport.Health.BAD : ok || "REMOVED".equals(status)
                            ? CloudReport.Health.OK : CloudReport.Health.UNKNOWN,
                    (failed ? "Deploy failed · " : "Deploy · ") + name, status.toLowerCase(java.util.Locale.ROOT),
                    url, id, when));
            if (latest.isEmpty() && (failed || ok)) {
                latest = status;
                if (failed) {
                    CloudReport.Issue issue = new CloudReport.Issue(CloudReport.Health.BAD,
                            name + " " + status.toLowerCase(java.util.Locale.ROOT), Fmt.age(when), url)
                            .of(CloudReport.DEPLOY, id);
                    issue.listed = true;
                    r.issues.add(issue);
                }
                r.actions.add(mutation(id, "Redeploy " + name, "Builds and deploys this version again.",
                        "mutation deploymentRedeploy($id: String!) { deploymentRedeploy(id: $id) { id } }"));
                r.actions.add(mutation(id, "Restart " + name, "Restarts without building.",
                        "mutation deploymentRestart($id: String!) { deploymentRestart(id: $id) }"));
            }
            if (i < 3 || failed) {
                String when2 = Fmt.age(when);
                r.logs.add(logs(id, name + " build · " + when2, "buildLogs"));
                r.logs.add(logs(id, name + " run · " + when2, "deploymentLogs"));
            }
        }
        r.section("Projects").add(name, latest.isEmpty() ? "no deployments"
                        : latest.toLowerCase(java.util.Locale.ROOT),
                latest.isEmpty() ? null : "SUCCESS".equals(latest) || "SLEEPING".equals(latest), url);
    }

    private static CloudReport.Action mutation(String id, String label, String question, String query) {
        return new CloudReport.Action(id, label, question,
                token -> query(token, query, new JSONObject().put("id", id)));
    }

    private static CloudReport.LogSource logs(String id, String name, String field) {
        return new CloudReport.LogSource(id, name, token -> {
            String q = "query " + field + "($deploymentId: String!, $limit: Int) { " + field
                    + "(deploymentId: $deploymentId, limit: $limit) { timestamp message severity } }";
            return lines(array(query(token, q, new JSONObject().put("deploymentId", id).put("limit", 200)),
                    field));
        });
    }

    static List<CloudReport.LogLine> lines(JSONArray logs) {
        List<CloudReport.LogLine> out = new ArrayList<>();
        for (int i = 0; i < logs.length(); i++) {
            JSONObject l = at(logs, i);
            out.add(new CloudReport.LogLine(time(str(l, "timestamp")), level(str(l, "severity")),
                    str(l, "message")));
        }
        return out;
    }
}
