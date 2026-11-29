package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Supabase Management API calls for {@link SupabasePanel} and {@link DevAccountsActivity}. */
final class Supabase {

    private Supabase() {}

    static final String[] HOSTS = {"api.supabase.com"};
    private static final String API = "https://api.supabase.com";

    static CloudService service() {
        return new CloudService(DevAccount.SUPABASE, "Supabase", CloudService.DATA_GROUP, "#3fcf8e",
                "Access token", "Account, Access tokens.", "Project ref") {
            @Override Found connect(String token, String ref) throws Exception {
                String name = projectName(token, ref);
                if (name == null) throw new Http.HttpException(404, "", java.util.Collections.emptyMap());
                return new Found(name, ref);
            }

            @Override CloudReport report(Context c, DevAccount a, String token) throws Exception {
                return Supabase.report(c, a, token);
            }
        };
    }

    /** Look up a project name by ref/id for a token (used at add time). */
    static String projectName(String token, String ref) throws Exception {
        JSONArray arr = Http.getArray(API + "/v1/projects", token, HOSTS, null);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject p = arr.getJSONObject(i);
            if (ref.equals(p.optString("id")) || ref.equals(p.optString("ref"))) {
                return p.optString("name");
            }
        }
        return null;
    }

    static List<ServiceData.Section> sections(Context ctx, DevAccount a, String token) throws Exception {
        String ref = a.base;
        List<ServiceData.Section> out = new ArrayList<>();

        ServiceData.Section health = new ServiceData.Section("Health");
        try {
            JSONObject p = Http.getObject(API + "/v1/projects/" + ref, token, HOSTS, null);
            String status = p.optString("status");
            health.add("Status", status, "ACTIVE_HEALTHY".equals(status), null);
            health.add("Region", p.optString("region"));
            long created = millis(p.optString("created_at"));
            if (created > 0) health.add("Created", Fmt.age(created));
        } catch (Exception e) {
            health.add("Status", "unavailable", Boolean.FALSE, null);
        }
        out.add(health);

        // SQL-backed sections — each best-effort, hidden on failure or scope error.
        ServiceData.Section db = new ServiceData.Section("Database");
        sqlPairs(db, token, ref,
                "select 'Size' as k, pg_size_pretty(pg_database_size(current_database())) as v"
                        + " union all select 'Connections',"
                        + " (select count(*)::text from pg_stat_activity) || ' / ' ||"
                        + " (select setting from pg_settings where name = 'max_connections')");
        if (!db.rows.isEmpty()) out.add(db);

        ServiceData.Section tables = new ServiceData.Section("Tables");
        sqlRows(tables, token, ref,
                "select relname as name, n_live_tup as n from pg_stat_user_tables"
                        + " order by n_live_tup desc limit 20", "name", "n", " rows");
        if (!tables.rows.isEmpty()) out.add(tables);

        ServiceData.Section buckets = new ServiceData.Section("Storage buckets");
        sqlRows(buckets, token, ref,
                "select name, case when public then 'public' else 'private' end as vis"
                        + " from storage.buckets order by name", "name", "vis", "");
        if (!buckets.rows.isEmpty()) out.add(buckets);

        try {
            JSONArray fns = Http.getArray(API + "/v1/projects/" + ref + "/functions", token, HOSTS, null);
            if (fns.length() > 0) {
                ServiceData.Section s = new ServiceData.Section("Edge functions");
                for (int i = 0; i < fns.length(); i++) {
                    JSONObject f = fns.getJSONObject(i);
                    s.add(f.optString("slug", f.optString("name")), f.optString("status", ""));
                }
                out.add(s);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static CloudReport report(Context ctx, DevAccount a, String token) throws Exception {
        // The lists below are each allowed to fail; this one is not, so a refused token is an error.
        Http.getObject(API + "/v1/projects/" + Http.q(a.base), token, HOSTS, null);
        CloudReport r = new CloudReport();
        r.sections = sections(ctx, a, token);
        summarise(r);
        r.partial = r.meters.isEmpty();
        String ref = a.base;
        String url = API + "/v1/projects/" + Http.q(ref);
        for (CloudReport.Issue i : r.issues) {
            if (i.resource == null) i.resource = ref;
        }
        for (ServiceData.Section s : r.sections) {
            for (ServiceData.Row row : s.rows) {
                if ("Health".equals(s.header) && "INACTIVE".equals(row.subtitle)) {
                    r.actions.add(new CloudReport.Action(ref, "Restore project",
                            "The paused project starts again.",
                            t -> Http.send("POST", url + "/restore", t, HOSTS, null, null)));
                }
            }
        }
        r.logs.add(new CloudReport.LogSource(ref, "Database log", t -> logs(t, url, "postgres_logs")));
        r.logs.add(new CloudReport.LogSource(ref, "API log", t -> logs(t, url, "edge_logs")));
        return r;
    }

    private static List<CloudReport.LogLine> logs(String token, String project, String table)
            throws Exception {
        String sql = "select timestamp, event_message from " + table + " order by timestamp desc limit 100";
        JSONObject o = Http.getObject(project + "/analytics/endpoints/logs.all?sql=" + Http.q(sql), token,
                HOSTS, null);
        return lines(o.optJSONArray("result"));
    }

    /** Log rows, newest first as asked for, turned oldest first. Times come in microseconds. */
    static List<CloudReport.LogLine> lines(JSONArray rows) {
        List<CloudReport.LogLine> out = new ArrayList<>();
        for (int i = rows == null ? -1 : rows.length() - 1; i >= 0; i--) {
            JSONObject o = rows.optJSONObject(i);
            if (o == null) continue;
            long time = o.optLong("timestamp", 0);
            if (time > 100_000_000_000_000L) time /= 1000;
            String text = o.optString("event_message").trim();
            String level = text.contains("ERROR") || text.contains("FATAL") ? "bad"
                    : text.contains("WARNING") ? "warn" : "info";
            out.add(new CloudReport.LogLine(time, level, text));
        }
        return out;
    }

    /** Headline, numbers and problems from the sections. */
    static void summarise(CloudReport r) {
        String size = null;
        for (ServiceData.Section s : r.sections) {
            for (ServiceData.Row row : s.rows) {
                if ("Health".equals(s.header) && "Status".equals(row.title)) {
                    judge(r, row.subtitle);
                } else if ("Database".equals(s.header) && "Size".equals(row.title)) {
                    size = row.subtitle;
                } else if ("Database".equals(s.header) && "Connections".equals(row.title)) {
                    connections(r, row.subtitle);
                }
            }
            if ("Tables".equals(s.header)) {
                r.kpis.add(new CloudReport.Kpi("Tables", s.rows.size() >= 20 ? "20+" : String.valueOf(s.rows.size())));
            } else if ("Edge functions".equals(s.header)) {
                r.kpis.add(new CloudReport.Kpi("Functions", String.valueOf(s.rows.size())));
            }
        }
        if (size != null) {
            r.value = size;
            r.label = "database";
            r.kpis.add(0, new CloudReport.Kpi("Size", size));
        }
    }

    /** What a project status means; the status is the headline until the database size is known. */
    static void judge(CloudReport r, String status) {
        boolean healthy = "ACTIVE_HEALTHY".equals(status);
        String words = status == null || status.isEmpty() ? "unavailable"
                : status.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        r.value = healthy ? "Healthy" : words;
        r.label = "project";
        if (healthy) return;
        boolean unknown = "unavailable".equals(words);
        boolean down = !unknown && (status.contains("UNHEALTHY") || status.contains("FAILED")
                || "REMOVED".equals(status));
        r.issues.add(new CloudReport.Issue(down ? CloudReport.Health.BAD
                : unknown ? CloudReport.Health.UNKNOWN : CloudReport.Health.WARN,
                "Project " + words, "Supabase status", null).of(CloudReport.OTHER, null));
    }

    /** A meter from "7 / 60". */
    static void connections(CloudReport r, String text) {
        String[] parts = text.split("/");
        if (parts.length != 2) return;
        try {
            double used = Double.parseDouble(parts[0].trim());
            double max = Double.parseDouble(parts[1].trim());
            if (max <= 0) return;
            r.meters.add(new CloudReport.Meter("Connections", text, used / max));
            if (used / max >= CloudReport.NEARLY_FULL) {
                r.issues.add(new CloudReport.Issue(CloudReport.Health.WARN, "Connections nearly full",
                        text, null).of(CloudReport.QUOTA, null));
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private static JSONArray runSql(String token, String ref, String sql) throws Exception {
        JSONObject body = new JSONObject();
        body.put("query", sql);
        return Http.postArray(API + "/v1/projects/" + ref + "/database/query", token, HOSTS, body, null);
    }

    private static void sqlPairs(ServiceData.Section sec, String token, String ref, String sql) {
        try {
            JSONArray rows = runSql(token, ref, sql);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject o = rows.getJSONObject(i);
                sec.add(o.optString("k"), o.optString("v"));
            }
        } catch (Exception ignored) {
        }
    }

    private static void sqlRows(ServiceData.Section sec, String token, String ref, String sql,
                                String keyCol, String valCol, String suffix) {
        try {
            JSONArray rows = runSql(token, ref, sql);
            for (int i = 0; i < rows.length(); i++) {
                JSONObject o = rows.getJSONObject(i);
                sec.add(o.optString(keyCol), o.optString(valCol) + suffix);
            }
        } catch (Exception ignored) {
        }
    }

    private static long millis(String iso) {
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }
}
