package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The activity feed kept on the phone, and the problems currently open on each account, so that a
 * problem is announced once when it starts and once when it ends. All methods that touch the file
 * are synchronized: the app and the background check both call them.
 */
final class CloudHistory {

    private CloudHistory() {}

    static final int KEEP = 300;
    static final long KEEP_MS = 30L * 24 * 3600 * 1000;
    private static final String FILE = "cloud_history.json";

    /** What changed on one account since it was last read. */
    static final class Changes {
        /** Problems that were not open before. Empty the first time an account is read. */
        final List<CloudEvent> started = new ArrayList<>();
        final List<CloudEvent> ended = new ArrayList<>();
        /** Open problems afterwards: key to title. */
        final Map<String, String> open = new LinkedHashMap<>();
    }

    /**
     * Compares the problems open before ({@code before}, key to title, or null if the account was
     * never read) with those in the new report.
     */
    static Changes diff(Map<String, String> before, List<CloudReport.Issue> issues,
                        String accountId, String service, long now) {
        return diff(before, issues, false, accountId, service, now);
    }

    /** As above; with {@code partial} set, nothing is taken to have ended. */
    static Changes diff(Map<String, String> before, List<CloudReport.Issue> issues, boolean partial,
                        String accountId, String service, long now) {
        Changes c = new Changes();
        for (CloudReport.Issue i : issues) {
            if (i.health != CloudReport.Health.BAD && i.health != CloudReport.Health.WARN) {
                continue;
            }
            String key = i.category + "|" + i.title;
            c.open.put(key, i.title);
            if (before != null && !before.containsKey(key)) {
                CloudEvent e = new CloudEvent("start|" + accountId + "|" + key + "|" + now, i.category,
                        i.health, i.title, i.detail, i.url, i.resource, now).from(accountId, service);
                c.started.add(e);
            }
        }
        if (before != null) {
            for (Map.Entry<String, String> old : before.entrySet()) {
                if (c.open.containsKey(old.getKey())) continue;
                if (partial) {
                    c.open.put(old.getKey(), old.getValue());
                    continue;
                }
                String category = old.getKey().substring(0, Math.max(0, old.getKey().indexOf('|')));
                c.ended.add(new CloudEvent("end|" + accountId + "|" + old.getKey() + "|" + now, category,
                        CloudReport.Health.OK, "Resolved: " + old.getValue(), "", null, null, now)
                        .from(accountId, service));
            }
        }
        return c;
    }

    /** Old and new events together: one per id (the new one wins), newest first, trimmed. */
    static List<CloudEvent> merge(List<CloudEvent> old, List<CloudEvent> added, long now) {
        Map<String, CloudEvent> byId = new LinkedHashMap<>();
        for (CloudEvent e : old) byId.put(e.id, e);
        for (CloudEvent e : added) byId.put(e.id, e);
        List<CloudEvent> out = new ArrayList<>();
        for (CloudEvent e : byId.values()) {
            if (e.time > 0 && now - e.time <= KEEP_MS) out.add(e);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out.size() > KEEP ? new ArrayList<>(out.subList(0, KEEP)) : out;
    }

    // --- the file ---------------------------------------------------------------

    static synchronized List<CloudEvent> events(Context c) {
        return parseEvents(read(c).optJSONArray("events"));
    }

    static synchronized CloudEvent event(Context c, String id) {
        for (CloudEvent e : events(c)) if (e.id.equals(id)) return e;
        return null;
    }

    /** Records a successful read of an account; returns what started and ended. */
    static synchronized Changes record(Context c, String accountId, String service, CloudReport r) {
        long now = System.currentTimeMillis();
        JSONObject all = read(c);
        JSONObject open = all.optJSONObject("open");
        if (open == null) open = new JSONObject();
        Changes changes = diff(map(open.optJSONObject(accountId)), r.issues, r.partial, accountId,
                service, now);

        List<CloudEvent> added = new ArrayList<>();
        for (CloudEvent e : r.events) added.add(e.from(accountId, service));
        Set<String> listed = new HashSet<>();
        for (CloudReport.Issue i : r.issues) if (i.listed) listed.add(i.title);
        for (CloudEvent e : changes.started) if (!listed.contains(e.title)) added.add(e);
        added.addAll(changes.ended);

        try {
            open.put(accountId, new JSONObject(changes.open));
            all.put("open", open);
            all.put("events", write(merge(parseEvents(all.optJSONArray("events")), added, now)));
            save(c, all);
        } catch (JSONException | IOException ignored) {
            // A feed that cannot be saved is rebuilt from the services on the next read.
        }
        return changes;
    }

    /** Adds events that do not come from an account, such as a site going down. */
    static synchronized void add(Context c, List<CloudEvent> added) {
        if (added.isEmpty()) return;
        JSONObject all = read(c);
        try {
            all.put("events", write(merge(parseEvents(all.optJSONArray("events")), added,
                    System.currentTimeMillis())));
            save(c, all);
        } catch (JSONException | IOException ignored) {
        }
    }

    static synchronized void forget(Context c, String accountId) {
        JSONObject all = read(c);
        List<CloudEvent> kept = new ArrayList<>();
        for (CloudEvent e : parseEvents(all.optJSONArray("events"))) {
            if (!e.accountId.equals(accountId)) kept.add(e);
        }
        try {
            JSONObject open = all.optJSONObject("open");
            if (open != null) open.remove(accountId);
            all.put("events", write(kept));
            save(c, all);
        } catch (JSONException | IOException ignored) {
        }
    }

    private static Map<String, String> map(JSONObject o) {
        if (o == null) return null;
        Map<String, String> out = new HashMap<>();
        for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next();
            out.put(k, o.optString(k));
        }
        return out;
    }

    private static List<CloudEvent> parseEvents(JSONArray a) {
        List<CloudEvent> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            try {
                out.add(CloudEvent.fromJson(a.getJSONObject(i)));
            } catch (JSONException ignored) {
            }
        }
        return out;
    }

    private static JSONArray write(List<CloudEvent> events) throws JSONException {
        JSONArray a = new JSONArray();
        for (CloudEvent e : events) a.put(e.toJson());
        return a;
    }

    private static JSONObject read(Context c) {
        try {
            byte[] bytes = Files.readAllBytes(new File(c.getFilesDir(), FILE).toPath());
            return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return new JSONObject();
        }
    }

    private static void save(Context c, JSONObject all) throws IOException {
        File target = new File(c.getFilesDir(), FILE);
        File fresh = new File(c.getFilesDir(), FILE + ".new");
        try (OutputStream out = new FileOutputStream(fresh)) {
            out.write(all.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (!fresh.renameTo(target)) throw new IOException("could not replace " + FILE);
    }
}
