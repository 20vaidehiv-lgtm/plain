package com.plainphone.app;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

/** The Stage drawing of the usage statistics {@link StatsPanel} loads. */
final class StageStatsView {

    private final Context context;
    private final StagePalette palette;
    private final LinearLayout column;

    private StageStatsView(Context context, StagePalette palette) {
        this.context = context;
        this.palette = palette;
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(13), dp(10), dp(13), dp(14));
    }

    /** The page; {@code snap} null while it loads. */
    static View build(Context context, StagePalette palette, StatsActivity.Range range,
                      StatsPanel.Snapshot snap, Consumer<StatsActivity.Range> pick) {
        StageStatsView v = new StageStatsView(context, palette);
        v.ranges(range, pick);
        if (snap != null) v.body(snap);
        else v.note("Loading…");
        return v.column;
    }

    private void ranges(StatsActivity.Range current, Consumer<StatsActivity.Range> pick) {
        LinearLayout strip = new LinearLayout(context);
        for (StatsActivity.Range range : StatsActivity.Range.values()) {
            boolean on = range == current;
            TextView t = StageViews.text(context, range.label, 12, on ? 0xFFFFFFFF : palette.ink, 700);
            t.setGravity(Gravity.CENTER);
            t.setBackground(StageViews.pressable(context, on ? StageUi.VIOLET : palette.soft, 0, 12));
            t.setOnClickListener(x -> pick.accept(range));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(30), 1f);
            p.leftMargin = p.rightMargin = dp(2);
            strip.addView(t, p);
        }
        column.addView(strip);
    }

    private void body(StatsPanel.Snapshot snap) {
        long total = 0;
        if (snap.hasUsageAccess && snap.allDaily != null) {
            for (UsageStore.DayTotal d : snap.allDaily) total += d.millis;
        } else if (snap.hasUsageAccess && snap.allApps != null) {
            for (AllAppsUsage.Entry e : snap.allApps) total += e.thisWeekMillis;
        } else {
            for (UsageStore.Entry e : snap.flaggedApps) total += e.millis;
        }
        TextView big = StageViews.text(context, StatsActivity.formatDuration(total), 30, palette.ink, 800);
        big.setPadding(0, dp(14), 0, dp(2));
        column.addView(big);
        note(snap.hasUsageAccess ? (snap.allDaily != null ? "All apps" : "Top apps today") : "Flagged apps");

        List<UsageStore.DayTotal> days = snap.allDaily != null ? snap.allDaily : snap.flaggedDaily;
        if (days != null) chart(days);

        heading("Flagged apps");
        if (snap.flaggedApps.isEmpty()) note("No usage");
        long most = 1;
        for (UsageStore.Entry e : snap.flaggedApps) most = Math.max(most, e.millis);
        for (UsageStore.Entry e : snap.flaggedApps) {
            bar(e.label, e.millis, most, StageViews.WARN,
                    e.opens + (e.opens == 1 ? " open" : " opens"));
        }

        heading("All apps");
        if (!snap.hasUsageAccess) {
            note("Needs \"Usage access\" permission, granted once in system settings.");
            TextView grant = StageViews.text(context, "Grant usage access", 13.5f, 0xFFFFFFFF, 700);
            grant.setGravity(Gravity.CENTER);
            grant.setBackground(StageViews.pressable(context, StageUi.VIOLET, 0, 13));
            grant.setOnClickListener(x -> context.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(StageViews.MATCH, dp(42));
            p.topMargin = dp(8);
            column.addView(grant, p);
            return;
        }
        if (snap.allApps.isEmpty()) note("No usage data yet");
        long top = 1;
        for (AllAppsUsage.Entry e : snap.allApps) top = Math.max(top, e.thisWeekMillis);
        for (AllAppsUsage.Entry e : snap.allApps) bar(e.label, e.thisWeekMillis, top, 0xFF4C8DFF, null);
    }

    /** One bar per day; tapping a bar names its value. */
    private void chart(List<UsageStore.DayTotal> days) {
        long most = 1;
        for (UsageStore.DayTotal d : days) most = Math.max(most, d.millis);
        TextView readout = StageViews.text(context, "Tap a bar for its value", 11.5f, palette.dim, 500);
        LinearLayout bars = new LinearLayout(context);
        bars.setGravity(Gravity.BOTTOM);
        for (UsageStore.DayTotal d : days) {
            LinearLayout slot = new LinearLayout(context);
            slot.setGravity(Gravity.BOTTOM);
            View b = new View(context);
            b.setBackground(StageUi.glass(context, 0xFFB5ADFB, 0x00000000, 3));
            slot.addView(b, new LinearLayout.LayoutParams(StageViews.MATCH,
                    Math.max(dp(3), Math.round(dp(84) * (d.millis / (float) most)))));
            slot.setContentDescription(d.label + " " + StatsActivity.formatDuration(d.millis));
            slot.setOnClickListener(x -> readout.setText(d.label + ": " + StatsActivity.formatDuration(d.millis)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, StageViews.MATCH, 1f);
            p.leftMargin = p.rightMargin = dp(days.size() > 10 ? 1 : 4);
            bars.addView(slot, p);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(StageViews.MATCH, dp(88));
        p.topMargin = dp(12);
        column.addView(bars, p);
        LinearLayout axis = new LinearLayout(context);
        axis.addView(StageViews.text(context, days.get(0).label, 10.5f, palette.dim, 500),
                new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f));
        axis.addView(StageViews.text(context, days.get(days.size() - 1).label, 10.5f, palette.dim, 500));
        axis.setPadding(0, dp(5), 0, dp(6));
        column.addView(axis);
        column.addView(readout);
    }

    private void bar(String label, long millis, long most, int colour, String extra) {
        LinearLayout line = new LinearLayout(context);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(7), 0, dp(7));
        line.addView(StageViews.line(context, label, 13, palette.ink, 600),
                new LinearLayout.LayoutParams(0, StageViews.WRAP, 1.1f));
        LinearLayout track = new LinearLayout(context);
        track.setBackground(StageUi.glass(context, palette.soft, 0, 3));
        View filled = new View(context);
        filled.setBackground(StageUi.glass(context, colour, 0, 3));
        track.addView(filled, new LinearLayout.LayoutParams(0, StageViews.MATCH, Math.max(millis, most / 50)));
        track.addView(new View(context), new LinearLayout.LayoutParams(0, StageViews.MATCH, most - millis));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(6), 1f);
        tp.leftMargin = tp.rightMargin = dp(8);
        line.addView(track, tp);
        TextView value = StageViews.line(context, StatsActivity.formatDuration(millis), 11, palette.dim, 600);
        value.setTypeface(StageUi.mono(context, 600));
        value.setGravity(Gravity.END);
        line.addView(value, new LinearLayout.LayoutParams(dp(66), StageViews.WRAP));
        if (extra != null) line.setContentDescription(label + ", " + extra);
        column.addView(line);
        if (extra != null) {
            TextView e = StageViews.text(context, extra, 10.5f, palette.dim, 500);
            e.setPadding(0, 0, 0, dp(3));
            column.addView(e);
        }
    }

    private void heading(String text) {
        TextView t = StageViews.text(context, text, 12, palette.dim, 700);
        t.setPadding(0, dp(15), 0, dp(4));
        column.addView(t);
    }

    private void note(String text) {
        TextView t = StageViews.text(context, text, 12, palette.dim, 500);
        t.setPadding(0, dp(2), 0, 0);
        column.addView(t);
    }

    private int dp(float v) {
        return StageViews.dp(context, v);
    }
}
