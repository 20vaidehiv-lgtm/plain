package com.plainphone.app;

import android.content.Context;

/**
 * Which home screen to show, and the guard that keeps a broken Stage from locking the user out of
 * their phone: every Stage start is counted until it has stayed up for a moment, and after
 * {@link #MAX_FAILED_STARTS} starts in a row that never settled, home falls back to Minimal.
 */
final class HomeSwitch {

    static final int MAX_FAILED_STARTS = 2;
    /** How long Stage has to stay up before its start counts as good. */
    static final long SETTLE_MS = 4000;

    /** Set while the user has stepped out to the classic list from Stage; lives only as long as the process. */
    private static boolean classicRequested;

    private HomeSwitch() {}

    static boolean showsStage(Context context) {
        return !classicRequested && Config.getHomeStyle(context) == HomeStyle.STAGE;
    }

    static boolean classicRequested() {
        return classicRequested;
    }

    static void requestClassic(boolean on) {
        classicRequested = on;
    }

    static boolean shouldFallBack(int unsettledStarts) {
        return unsettledStarts >= MAX_FAILED_STARTS;
    }

    /**
     * Call before building the Stage home. Returns false when it must not be built: the style has
     * just been put back to Minimal.
     */
    static boolean beginStageStart(Context context) {
        int unsettled = Config.getStageUnsettledStarts(context);
        if (shouldFallBack(unsettled)) {
            Config.setStageUnsettledStarts(context, 0);
            Config.setHomeStyle(context, HomeStyle.MINIMAL);
            return false;
        }
        Config.setStageUnsettledStarts(context, unsettled + 1);
        return true;
    }

    static void stageSettled(Context context) {
        Config.setStageUnsettledStarts(context, 0);
    }
}
