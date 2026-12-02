package com.plainphone.app;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Lets a running flow into locked apps, after the PIN was entered for that run. Held in memory
 * only and short-lived, so nothing of it outlasts the run, a crash or a restart. It lifts the
 * app lock alone: time blocks and the flagged-app wait still apply.
 */
final class AutoPass {

    private AutoPass() {}

    /** How long the pass lasts unless the flow shows it is still running. Longer than any pause. */
    static final long LASTS_MS = 90_000;

    private static final Set<String> apps = new HashSet<>();
    private static long until;

    static synchronized void open(Collection<String> allowed, long now) {
        apps.clear();
        apps.addAll(allowed);
        until = now + LASTS_MS;
    }

    /** The flow is still going. Does not bring back a pass that has run out. */
    static synchronized void renew(long now) {
        if (now < until) until = now + LASTS_MS;
    }

    static synchronized boolean covers(String app, long now) {
        return now < until && apps.contains(app);
    }

    /** Ends the pass, returning the apps it covered. */
    static synchronized Set<String> close() {
        Set<String> were = new HashSet<>(apps);
        apps.clear();
        until = 0;
        return were;
    }
}
