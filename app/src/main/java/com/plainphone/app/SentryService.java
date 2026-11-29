package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Sentry: unresolved issues, the error rate, and the latest stack trace of an issue. */
final class SentryService extends CloudService {

    /** Organisations live in a region of their own, each on a sentry.io subdomain. */
    private static final String[] HOSTS = {"sentry.io", "*.sentry.io"};
    private static final String API = "https://sentry.io/api/0";

    SentryService() {
        super("sentry", "Sentry", CODE_GROUP, "#a891d9", "Auth token",
                "Settings, Auth tokens (user token). org:read, project:read and event:read; "
                        + "event:write to resolve issues.", "Organisation slug (empty for the first)");
    }

    @Override Found connect(String token, String slug) throws Exception {
        JSONArray orgs = Http.getArray(API + "/organizations/", token, HOSTS, null);
        for (int i = 0; i < orgs.length(); i++) {
            JSONObject o = at(orgs, i);
            if (slug != null && !slug.isEmpty() && !slug.equals(str(o, "slug"))) continue;
            // Remember the region with the slug: "slug|https://de.sentry.io".
            String region = str(o.optJSONObject("links"), "regionUrl");
            return new Found(str(o, "slug"), str(o, "slug") + (region.isEmpty() ? "" : "|" + region));
        }
        throw new Http.HttpException(404, "", java.util.Collections.emptyMap());
    }

    private static String organisation(String base) {
        int bar = base.indexOf('|');
        String slug = bar < 0 ? base : base.substring(0, bar);
        String host = bar < 0 ? "https://sentry.io" : base.substring(bar + 1);
        return host + "/api/0/organizations/" + part(slug);
    }

    @Override CloudReport report(Context c, DevAccount a, String token) throws Exception {
        CloudReport r = new CloudReport();
        String org = organisation(a.base);
        issues(r, org, Http.getArray(org + "/issues/?query=is%3Aunresolved&statsPeriod=24h&sort=date&limit=25",
                token, HOSTS, null), System.currentTimeMillis());
        try {
            stats(r, Http.getObject(org + "/stats_v2/?groupBy=outcome&field=sum%28quantity%29&category=error"
                    + "&statsPeriod=24h&interval=1h", token, HOSTS, null));
        } catch (Exception ignored) {
        }
        return r;
    }

    static void issues(CloudReport r, String org, JSONArray issues, long now) {
        ServiceData.Section s = r.section("Unresolved issues");
        int fresh = 0;
        for (int i = 0; i < issues.length(); i++) {
            JSONObject it = at(issues, i);
            String id = str(it, "id"), title = str(it, "title"), where = str(it, "culprit");
            String url = str(it, "permalink");
            long first = time(str(it, "firstSeen"));
            String detail = (where.isEmpty() ? "" : where + " · ") + str(it, "count") + " events · "
                    + it.optInt("userCount") + " users";
            s.add(title, detail, null, url.isEmpty() ? null : url);
            boolean isNew = first > 0 && now - first < 24L * 3600 * 1000;
            r.events.add(new CloudEvent("sentry|" + id, CloudReport.ERROR,
                    CloudReport.Health.WARN, title, detail, url, id, first));
            if (isNew) {
                fresh++;
                CloudReport.Issue issue = new CloudReport.Issue(CloudReport.Health.WARN, title,
                        "new · " + detail, url).of(CloudReport.ERROR, id);
                issue.listed = true;
                r.issues.add(issue);
            }
            r.actions.add(new CloudReport.Action(id, "Resolve " + str(it, "shortId"),
                    title + " is marked resolved; it reopens if it happens again.",
                    token -> Http.send("PUT", org + "/issues/" + part(id) + "/", token, HOSTS,
                            new JSONObject().put("status", "resolved"), null)));
            r.logs.add(new CloudReport.LogSource(id, str(it, "shortId") + " stack trace",
                    token -> trace(Http.getObject(org + "/issues/" + part(id) + "/events/latest/", token,
                            HOSTS, null))));
        }
        r.kpi("Unresolved", issues.length() >= 25 ? "25+" : issues.length());
        r.kpi("New 24 h", fresh);
        r.value = String.valueOf(issues.length());
        r.label = "unresolved";
    }

    /** Errors accepted per hour. */
    static void stats(CloudReport r, JSONObject answer) {
        JSONArray intervals = array(answer, "intervals"), groups = array(answer, "groups");
        int n = intervals.length();
        if (n < 2) return;
        double[] values = new double[n];
        for (int g = 0; g < groups.length(); g++) {
            JSONObject by = at(groups, g).optJSONObject("by");
            if (!"accepted".equals(str(by, "outcome"))) continue;
            JSONArray series = array(at(groups, g).optJSONObject("series"), "sum(quantity)");
            for (int i = 0; i < n && i < series.length(); i++) values[i] += series.optDouble(i, 0);
        }
        String[] tips = new String[n];
        for (int i = 0; i < n; i++) {
            String at = intervals.optString(i);
            tips[i] = (at.length() >= 16 ? at.substring(11, 16) + " UTC: " : "")
                    + Math.round(values[i]) + " errors";
        }
        r.trend = values;
        r.value = String.valueOf(Math.round(CloudReport.sum(values)));
        r.label = "errors, 24 h";
        r.kpi("Errors 24 h", r.value);
        r.charts.add(new CloudReport.Chart("Errors per hour", false, values, tips, "24 h ago", "now"));
    }

    /** An event as log lines: its message, then each exception with its frames, newest call last. */
    static List<CloudReport.LogLine> trace(JSONObject event) {
        List<CloudReport.LogLine> out = new ArrayList<>();
        long when = time(str(event, "dateCreated"));
        out.add(new CloudReport.LogLine(when, "bad", str(event, "title")));
        JSONArray entries = array(event, "entries");
        for (int i = 0; i < entries.length(); i++) {
            JSONObject data = at(entries, i).optJSONObject("data");
            if (!"exception".equals(str(at(entries, i), "type")) || data == null) continue;
            JSONArray values = array(data, "values");
            for (int v = 0; v < values.length(); v++) {
                JSONObject x = at(values, v);
                out.add(new CloudReport.LogLine(0, "bad", str(x, "type") + ": " + str(x, "value")));
                JSONArray frames = array(x.optJSONObject("stacktrace"), "frames");
                for (int f = 0; f < frames.length(); f++) {
                    JSONObject frame = at(frames, f);
                    String file = str(frame, "filename"), function = str(frame, "function");
                    out.add(new CloudReport.LogLine(0, frame.optBoolean("inApp") ? "warn" : "info",
                            "at " + (function.isEmpty() ? "?" : function) + " (" + file
                                    + (frame.isNull("lineNo") ? "" : ":" + frame.optInt("lineNo")) + ")"));
                }
            }
        }
        return out;
    }
}
