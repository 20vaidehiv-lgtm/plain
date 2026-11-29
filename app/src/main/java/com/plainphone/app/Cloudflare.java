package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Cloudflare: zones, their traffic from the GraphQL analytics, and Workers. */
final class Cloudflare extends CloudService {

    private static final String[] HOSTS = {"api.cloudflare.com"};
    private static final String API = "https://api.cloudflare.com/client/v4";
    private static final int ZONES = 5;

    private static final String TRAFFIC = "query($zone: String, $since: Time) { viewer { zones(filter: "
            + "{zoneTag: $zone}) { httpRequests1hGroups(limit: 25, filter: {datetime_geq: $since}, "
            + "orderBy: [datetime_ASC]) { dimensions { datetime } sum { requests cachedRequests bytes "
            + "threats responseStatusMap { edgeResponseStatus requests } } } } } }";
    private static final String WORKERS = "query($account: string, $since: string) { viewer { accounts("
            + "filter: {accountTag: $account}) { workersInvocationsAdaptive(limit: 100, filter: "
            + "{datetime_geq: $since}) { sum { requests errors } dimensions { scriptName } } } } }";

    Cloudflare() {
        super("cloudflare", "Cloudflare", HOSTING, "#f38020", "API token",
                "My profile, API tokens. Read access to Zone, Analytics and Workers; add Cache "
                        + "purge and Zone settings edit to use the actions.", null);
    }

    @Override Found connect(String token, String extra) throws Exception {
        JSONObject zones = Http.getObject(API + "/zones?per_page=5", token, HOSTS, null);
        JSONArray result = array(zones, "result");
        String label = str(at(result, 0).optJSONObject("account"), "name");
        return new Found(label.isEmpty() ? "Cloudflare" : label, "");
    }

    @Override CloudReport report(Context c, DevAccount a, String token) throws Exception {
        CloudReport r = new CloudReport();
        JSONArray zones = array(Http.getObject(API + "/zones?per_page=20", token, HOSTS, null), "result");
        String since = Instant.now().minus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.HOURS).toString();
        Traffic total = new Traffic();
        for (int i = 0; i < zones.length(); i++) {
            JSONObject z = at(zones, i);
            zone(r, z);
            if (i >= ZONES) continue;
            try {
                JSONObject answer = Http.postObject(API + "/graphql", token, HOSTS, new JSONObject()
                        .put("query", TRAFFIC).put("variables", new JSONObject()
                                .put("zone", str(z, "id")).put("since", since)), null);
                total.add(answer);
            } catch (Exception ignored) {
                r.partial = true;
            }
        }
        total.into(r);
        r.kpi("Zones", zones.length());
        String account = str(at(zones, 0).optJSONObject("account"), "id");
        if (!account.isEmpty()) {
            try {
                workers(r, Http.postObject(API + "/graphql", token, HOSTS, new JSONObject()
                        .put("query", WORKERS).put("variables", new JSONObject()
                                .put("account", account).put("since", since)), null));
            } catch (Exception ignored) {
                r.partial = true;
            }
        }
        return r;
    }

    static void zone(CloudReport r, JSONObject z) {
        String id = str(z, "id"), name = str(z, "name"), status = str(z, "status");
        boolean paused = z.optBoolean("paused", false), active = "active".equals(status) && !paused;
        boolean developing = z.optInt("development_mode", 0) > 0;
        String url = "https://dash.cloudflare.com/";
        r.section("Zones").add(name, (paused ? "paused" : status)
                + (developing ? " · development mode" : ""), active, url);
        if (!active) {
            r.issues.add(new CloudReport.Issue(CloudReport.Health.WARN,
                    name + " " + (paused ? "paused" : status), "Cloudflare zone", url)
                    .of(CloudReport.OTHER, id));
        }
        String base = API + "/zones/" + part(id);
        r.actions.add(new CloudReport.Action(id, "Purge cache of " + name,
                "Everything cached for this zone is dropped; the origin gets more traffic for a while.",
                token -> Http.send("POST", base + "/purge_cache", token, HOSTS,
                        new JSONObject().put("purge_everything", true), null)));
        r.actions.add(new CloudReport.Action(id,
                (developing ? "Turn off" : "Turn on") + " development mode for " + name,
                developing ? "Caching starts again." : "Caching is bypassed for three hours.",
                token -> Http.send("PATCH", base + "/settings/development_mode", token, HOSTS,
                        new JSONObject().put("value", developing ? "off" : "on"), null)));
    }

    /** The last day's traffic, added up over zones hour by hour. */
    static final class Traffic {
        private final java.util.TreeMap<String, Long> hours = new java.util.TreeMap<>();
        long requests, cached, bytes, threats;
        final long[] classes = new long[4];   // 2xx, 3xx, 4xx, 5xx

        void add(JSONObject answer) {
            JSONObject data = answer.optJSONObject("data");
            JSONObject viewer = data == null ? null : data.optJSONObject("viewer");
            JSONArray groups = array(at(array(viewer, "zones"), 0), "httpRequests1hGroups");
            for (int i = 0; i < groups.length(); i++) {
                JSONObject g = at(groups, i);
                JSONObject sum = g.optJSONObject("sum");
                if (sum == null) continue;
                long n = sum.optLong("requests");
                hours.merge(str(g.optJSONObject("dimensions"), "datetime"), n, Long::sum);
                requests += n;
                cached += sum.optLong("cachedRequests");
                bytes += sum.optLong("bytes");
                threats += sum.optLong("threats");
                JSONArray status = array(sum, "responseStatusMap");
                for (int j = 0; j < status.length(); j++) {
                    int c = at(status, j).optInt("edgeResponseStatus") / 100;
                    if (c >= 2 && c <= 5) classes[c - 2] += at(status, j).optLong("requests");
                }
            }
        }

        void into(CloudReport r) {
            if (hours.isEmpty()) {
                r.value = "-";
                r.label = "no traffic data";
                return;
            }
            r.value = compact(requests);
            r.label = "requests, 24 h";
            r.kpi("Requests", r.value);
            r.kpi("Cached", requests == 0 ? "-" : Math.round(100.0 * cached / requests) + "%");
            r.kpi("Data", Fmt.bytes(bytes));
            r.section("Last 24 hours").add("Threats blocked", compact(threats))
                    .add("Responses", "2xx " + compact(classes[0]) + " · 3xx " + compact(classes[1])
                            + " · 4xx " + compact(classes[2]) + " · 5xx " + compact(classes[3]));
            double[] values = new double[hours.size()];
            String[] tips = new String[hours.size()];
            int i = 0;
            for (java.util.Map.Entry<String, Long> h : hours.entrySet()) {
                values[i] = h.getValue();
                String at = h.getKey();
                tips[i] = (at.length() >= 16 ? at.substring(11, 16) + " UTC: " : "")
                        + compact(h.getValue()) + " requests";
                i++;
            }
            r.trend = values;
            r.charts.add(new CloudReport.Chart("Requests per hour", false, values, tips, "24 h ago", "now"));
        }
    }

    static void workers(CloudReport r, JSONObject answer) {
        JSONObject data = answer.optJSONObject("data");
        JSONObject viewer = data == null ? null : data.optJSONObject("viewer");
        JSONArray rows = array(at(array(viewer, "accounts"), 0), "workersInvocationsAdaptive");
        java.util.Map<String, long[]> byScript = new java.util.LinkedHashMap<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject sum = at(rows, i).optJSONObject("sum");
            String name = str(at(rows, i).optJSONObject("dimensions"), "scriptName");
            if (sum == null || name.isEmpty()) continue;
            long[] t = byScript.computeIfAbsent(name, k -> new long[2]);
            t[0] += sum.optLong("requests");
            t[1] += sum.optLong("errors");
        }
        for (java.util.Map.Entry<String, long[]> e : byScript.entrySet()) {
            long calls = e.getValue()[0], errors = e.getValue()[1];
            double rate = calls == 0 ? 0 : 100.0 * errors / calls;
            String detail = compact(calls) + " calls · "
                    + String.format(java.util.Locale.US, "%.2f%% errors", rate);
            boolean failing = rate >= 1 && errors >= 10;
            r.section("Workers, 24 h").add(e.getKey(), detail, !failing, null);
            if (failing) {
                r.issues.add(new CloudReport.Issue(CloudReport.Health.WARN, e.getKey() + " errors",
                        detail, null).of(CloudReport.ERROR, e.getKey()));
            }
        }
    }

    private static String compact(long n) {
        if (n < 1000) return Long.toString(n);
        if (n < 1_000_000) return String.format(java.util.Locale.US, "%.1fk", n / 1000.0);
        return String.format(java.util.Locale.US, "%.2fM", n / 1_000_000.0);
    }
}
