package com.plainphone.app;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The latest report of each cloud account, shared by the overview and the service pages so one
 * fetch serves both. Held in memory only. Main thread only, apart from the fetch itself.
 */
final class CloudStore {

    private CloudStore() {}

    /** A report fetched less than this long ago is not fetched again unless asked. */
    private static final long FRESH_MS = 60_000;

    static final class Entry {
        CloudReport report;
        /** Why the last fetch failed, or null. The report, if any, is then the previous one. */
        String error;
        long at;
        boolean loading;
        private long attempted;
    }

    private static final Map<String, Entry> entries = new HashMap<>();
    private static final Set<Runnable> listeners = new LinkedHashSet<>();

    static Entry entry(String accountId) {
        Entry e = entries.get(accountId);
        if (e == null) {
            e = new Entry();
            entries.put(accountId, e);
        }
        return e;
    }

    static void addListener(Runnable r) {
        listeners.add(r);
    }

    static void removeListener(Runnable r) {
        listeners.remove(r);
    }

    static void refresh(Context context, DevAccount account, boolean force) {
        Entry e = entry(account.id);
        long now = System.currentTimeMillis();
        if (e.loading || (!force && now - e.attempted < FRESH_MS)) return;
        e.loading = true;
        e.attempted = now;
        Context app = context.getApplicationContext();
        String token = account.token(app);
        notifyListeners();
        NetIo.POOL.execute(() -> {
            CloudReport report = null;
            String error = null;
            CloudHistory.Changes changes = null;
            try {
                report = load(app, account, token);
                changes = CloudHistory.record(app, account.id, account.kind, report);
                CloudAlerts.post(app, changes.started);
            } catch (Exception ex) {
                error = ServicePanel.friendly(ex);
            }
            CloudReport loaded = report;
            String failed = error;
            NetIo.MAIN.post(() -> {
                e.loading = false;
                e.error = failed;
                if (loaded != null) {
                    e.report = loaded;
                    e.at = System.currentTimeMillis();
                }
                notifyListeners();
            });
        });
    }

    private static CloudReport load(Context c, DevAccount a, String token) throws Exception {
        CloudService service = CloudService.of(a.kind);
        if (service == null || token == null) throw new IllegalStateException(a.kind);
        return service.report(c, a, token);
    }

    private static void notifyListeners() {
        for (Runnable r : new ArrayList<>(listeners)) r.run();
    }
}
