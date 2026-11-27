package com.plainphone.app;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import java.util.concurrent.atomic.AtomicInteger;

/** Process entry point — wires up {@link Nav} so Plain reopens where you left off. */
public class PlainApp extends Application {

    // Any Activity resumed right now: Android 10+ only lets the app the user is
    // actually looking at read the clipboard, so DevService's phone->PC
    // clipboard poll (DevService.java) checks this before trying.
    private static final AtomicInteger resumedActivities = new AtomicInteger(0);

    static boolean isForeground() {
        return resumedActivities.get() > 0;
    }

    /** The wallpaper each live screen was last given. */
    private static final java.util.WeakHashMap<Activity, StageWallpaper> dressed = new java.util.WeakHashMap<>();

    /** Activate the screen's skin and, in Stage, put the wallpaper behind opaque screens. */
    static void dress(Activity a) {
        Skin skin = Skin.forActivity(a);
        Skin.activate(skin);
        if (!skin.stage) return;
        android.content.res.TypedArray theme = a.obtainStyledAttributes(
                new int[]{android.R.attr.windowIsTranslucent, android.R.attr.windowIsFloating});
        boolean seeThrough = theme.getBoolean(0, false) || theme.getBoolean(1, false);
        theme.recycle();
        if (seeThrough) return;
        StageWallpaper chosen = StageWallpaper.current(a);
        if (dressed.put(a, chosen) == chosen) return;
        a.getWindow().setBackgroundDrawable(StageUi.wallpaper(a));
        StageUi.clearBars(a.getWindow());
    }

    @Override
    public void onCreate() {
        super.onCreate();
        org.maplibre.android.MapLibre.getInstance(this);
        // Turning developer options off resets the shared colour-correction setting; whole-screen
        // monochrome puts itself back.
        getContentResolver().registerContentObserver(
                android.provider.Settings.Secure.getUriFor("accessibility_display_daltonizer_enabled"),
                false, new android.database.ContentObserver(
                        new android.os.Handler(android.os.Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange) {
                        ForegroundExtras.reapplyWholeScreenMonochrome(PlainApp.this);
                    }
                });
        Nav.install(this);
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                resumedActivities.incrementAndGet();
                dress(a);
            }
            @Override public void onActivityPaused(Activity a) { resumedActivities.decrementAndGet(); }
            // Runs inside super.onCreate(), so before the screen builds its views.
            @Override public void onActivityCreated(Activity a, Bundle b) { dress(a); }
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }
}
