package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/** Upstash's developer API: Redis databases and their use. Signs in with e-mail and API key. */
final class Upstash extends CloudService {

    private static final String[] HOSTS = {"api.upstash.com"};
    private static final String API = "https://api.upstash.com/v2";
    private static final int DATABASES = 6;

    Upstash() {
        super("upstash", "Upstash", DATA_GROUP, "#00e9a3", "API key",
                "Console, Account, API keys. A read-only key is enough.", "Account e-mail");
    }

    @Override String secret(String token, String email) {
        return email + ":" + token;
    }

    private static String get(String path, String secret) throws Exception {
        return Http.get(API + path, null, HOSTS, basic(secret)).body;
    }

    @Override Found connect(String secret, String email) throws Exception {
        get("/redis/databases", secret);
        return new Found(email, "");
    }

    @Override CloudReport report(Context c, DevAccount a, String secret) throws Exception {
        CloudReport r = new CloudReport();
        JSONArray databases = new JSONArray(get("/redis/databases", secret));
        long today = 0;
        for (int i = 0; i < databases.length() && i < DATABASES; i++) {
            JSONObject d = at(databases, i);
            JSONObject stats = new JSONObject();
            try {
                stats = new JSONObject(get("/redis/stats/" + part(str(d, "database_id")) + "?period=1d",
                        secret));
            } catch (Exception ignored) {
            }
            today += database(r, d, stats);
        }
        r.value = compact(today);
        r.label = "commands today";
        r.kpi("Databases", databases.length());
        r.kpi("Commands", r.value);
        return r;
    }

    /** One database; returns its commands today. */
    static long database(CloudReport r, JSONObject d, JSONObject stats) {
        String name = str(d, "database_name"), state = str(d, "state");
        long commands = stats.optLong("daily_net_commands", 0);
        r.section("Databases").add(name, (state.isEmpty() ? "" : state + " · ") + str(d, "region") + " · "
                        + compact(commands) + " commands today",
                state.isEmpty() ? null : "active".equals(state),
                "https://console.upstash.com/redis/" + str(d, "database_id"));
        if (!state.isEmpty() && !"active".equals(state)) {
            r.issues.add(new CloudReport.Issue(CloudReport.Health.WARN, name + " " + state, "Upstash",
                    null).of(CloudReport.DATA, str(d, "database_id")));
        }
        chart(r, name + " · throughput, 24 h", array(stats, "throughput"));
        chart(r, name + " · connections, 24 h", array(stats, "connection_count"));
        return commands;
    }

    /** A line chart of {@code [{x: time, y: value}]}. */
    private static void chart(CloudReport r, String title, JSONArray series) {
        int n = series.length();
        if (n < 2) return;
        double[] values = new double[n];
        String[] tips = new String[n];
        for (int i = 0; i < n; i++) {
            JSONObject p = at(series, i);
            values[i] = p.optDouble("y", 0);
            String x = str(p, "x");
            tips[i] = (x.length() >= 16 ? x.substring(11, 16) + " UTC: " : "") + Math.round(values[i]);
        }
        r.charts.add(new CloudReport.Chart(title, false, values, tips, "24 h ago", "now"));
    }

    private static String compact(long n) {
        if (n < 1000) return Long.toString(n);
        if (n < 1_000_000) return String.format(java.util.Locale.US, "%.1fk", n / 1000.0);
        return String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0);
    }
}
