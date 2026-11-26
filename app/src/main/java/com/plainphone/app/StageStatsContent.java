package com.plainphone.app;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.TextView;

/** Screen-time statistics as a Stage window. Behind the app-list lock, as on the classic home. */
final class StageStatsContent implements PanelContent, StageLight {

    private Activity activity;
    private android.widget.FrameLayout root;
    private StatsPanel stats;
    private StagePalette palette = StagePalette.DARK;

    @Override
    public void useLightWindow() {
        palette = StagePalette.LIGHT;
    }

    @Override
    public View onCreate(Context ctx) {
        activity = (Activity) ctx;
        root = new android.widget.FrameLayout(ctx);
        return root;
    }

    @Override public String title() { return "Stats"; }

    @Override public String kind() { return "stats"; }

    @Override
    public void onShow() {
        if (root == null) return;
        if (Lock.APPS.gateActive(activity)) {
            showLocked();
            return;
        }
        if (stats == null) {
            stats = new StatsPanel(activity);
            stats.setPalette(palette);
            root.removeAllViews();
            root.addView(stats.view());
        }
        stats.render();
    }

    private void showLocked() {
        release();
        root.removeAllViews();
        TextView locked = new TextView(activity);
        locked.setText("App list is locked. Tap to unlock.");
        locked.setTextColor(palette.ink);
        locked.setTypeface(Fonts.current(activity));
        locked.setGravity(android.view.Gravity.CENTER);
        locked.setOnClickListener(v -> activity.startActivity(Lock.APPS.pinGate(activity)));
        root.addView(locked);
    }

    private void release() {
        if (stats != null) stats.shutdown();
        stats = null;
    }

    @Override public void onLeave() {}

    @Override public void onClose() { release(); }
}
