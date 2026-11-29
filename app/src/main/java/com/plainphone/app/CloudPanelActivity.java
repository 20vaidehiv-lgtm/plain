package com.plainphone.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The page of one cloud account: its numbers, charts, lists and actions; its own activity; and its
 * logs where the service has them. (Workspace windows keep the compact list in
 * {@link ServicePanel}.)
 */
public class CloudPanelActivity extends Activity {

    static final String EXTRA_KIND = "kind";
    static final String EXTRA_ACCOUNT_ID = "accountId";

    private static final long POLL_MS = 60_000;
    private static final int METRICS = 0, ACTIVITY = 1, LOGS = 2;

    private String accountId;
    private CloudUi.Page page;
    private int view = METRICS;
    private CloudLogView logs;
    private final Handler poll = new Handler();
    private final Runnable changed = this::changed;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            fetch(false);
            changed();
            poll.postDelayed(this, POLL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        accountId = getIntent().getStringExtra(EXTRA_ACCOUNT_ID);
        DevAccount a = DevAccount.find(this, accountId);
        if (a == null) {
            finish();
            return;
        }
        if (savedInstanceState != null) view = savedInstanceState.getInt("view", METRICS);
        String title = a.label.isEmpty() ? a.displayKind() : a.displayKind() + " · " + a.label;
        page = CloudUi.page(this, title, CloudUi.button(this, StageIcon.SYNC, "Refresh", () -> fetch(true)));
        setTaskDescription(new ActivityManager.TaskDescription(title));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("view", view);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (page == null) return;
        CloudStore.addListener(changed);
        poll.removeCallbacks(tick);
        render();
        tick.run();
    }

    @Override
    protected void onPause() {
        super.onPause();
        poll.removeCallbacks(tick);
        CloudStore.removeListener(changed);
    }

    private void fetch(boolean force) {
        DevAccount a = DevAccount.find(this, accountId);
        if (a != null && !Lock.DEV.gateActive(this)) CloudStore.refresh(this, a, force);
    }

    /** New data. The log reader stays as it is, so typing in it is not interrupted. */
    private void changed() {
        if (view == LOGS && logs != null && logs.getParent() != null && !Lock.DEV.gateActive(this)) {
            CloudReport r = CloudStore.entry(accountId).report;
            if (r != null) logs.setSources(r.logs);
            return;
        }
        render();
    }

    private void render() {
        if (page == null) return;
        LinearLayout column = page.column;
        column.removeAllViews();
        if (Lock.DEV.gateActive(this)) {
            CloudUi.gate(this, column);
            return;
        }
        if (Lock.DEV.isLocked(this)) Lock.DEV.keepUnlocked(this);
        DevAccount a = DevAccount.find(this, accountId);
        if (a == null) {
            finish();
            return;
        }
        CloudStore.Entry e = CloudStore.entry(a.id);
        CloudReport r = e.report;

        boolean hasLogs = r != null && !r.logs.isEmpty();
        if (view == LOGS && r != null && !hasLogs) view = METRICS;
        String[] names = hasLogs ? new String[]{"Metrics", "Activity", "Logs"}
                : new String[]{"Metrics", "Activity"};
        column.addView(CloudUi.segments(this, names, Math.min(view, names.length - 1), at -> {
            view = at;
            render();
            page.scroll.scrollTo(0, 0);
        }), CloudUi.match());

        if (e.error != null) {
            LinearLayout card = CloudUi.card(this, true);
            card.addView(CloudUi.row(this, CloudUi.status(this, CloudReport.Health.UNKNOWN, 24), e.error,
                    r == null ? "Tap to try again" : "Showing what was read " + Fmt.age(e.at), null,
                    () -> fetch(true)));
            column.addView(card, CloudUi.spaced(this, 8));
        }
        if (view == ACTIVITY) {
            activity(column);
            return;
        }
        if (r == null) {
            if (e.loading) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(CloudUi.dp(this, 28),
                        CloudUi.dp(this, 28));
                p.gravity = Gravity.CENTER_HORIZONTAL;
                p.topMargin = CloudUi.dp(this, 80);
                column.addView(UiKit.spinner(this), p);
            }
            return;
        }
        if (view == LOGS) {
            if (logs == null) logs = new CloudLogView(this, a);
            column.addView(logs, CloudUi.spaced(this, 8));
            logs.setSources(r.logs);
            return;
        }
        metrics(column, a, e, r);
    }

    private void activity(LinearLayout column) {
        List<CloudEvent> mine = new ArrayList<>();
        for (CloudEvent event : CloudHistory.events(this)) {
            if (event.accountId.equals(accountId) && mine.size() < 60) mine.add(event);
        }
        if (mine.isEmpty()) {
            TextView none = CloudUi.text(this, "No events in the last 30 days.", 13, CloudUi.dim(), false);
            none.setGravity(Gravity.CENTER);
            column.addView(none, CloudUi.spaced(this, 48));
            return;
        }
        LinearLayout card = CloudUi.card(this, false);
        for (int i = 0; i < mine.size(); i++) {
            if (i > 0) card.addView(CloudUi.rule(this));
            card.addView(CloudUi.eventRow(this, mine.get(i)));
        }
        column.addView(card, CloudUi.spaced(this, 10));
    }

    private void metrics(LinearLayout column, DevAccount a, CloudStore.Entry e, CloudReport r) {
        if (!r.kpis.isEmpty()) column.addView(kpis(r), CloudUi.spaced(this, 8));

        if (!r.issues.isEmpty()) {
            column.addView(CloudUi.section(this, "Needs attention", null), CloudUi.match());
            LinearLayout card = CloudUi.card(this, r.health() == CloudReport.Health.BAD);
            for (int i = 0; i < r.issues.size(); i++) {
                CloudReport.Issue issue = r.issues.get(i);
                if (i > 0) card.addView(CloudUi.rule(this));
                card.addView(CloudUi.row(this, CloudUi.status(this, issue.health, 20), issue.title,
                        issue.detail, null,
                        issue.url == null ? null : () -> CloudUi.open(this, issue.url)));
            }
            column.addView(card, CloudUi.match());
        }

        if (!r.meters.isEmpty()) {
            column.addView(CloudUi.section(this, "Usage", null), CloudUi.match());
            LinearLayout card = CloudUi.card(this, false);
            for (CloudReport.Meter m : r.meters) card.addView(meter(m), CloudUi.match());
            column.addView(card, CloudUi.match());
        }

        for (CloudReport.Chart chart : r.charts) addChart(column, chart);

        if (r.heatmap != null) addHeatmap(column, r);

        for (ServiceData.Section s : r.sections) {
            if (s.rows.isEmpty()) continue;
            column.addView(CloudUi.section(this, s.header, null), CloudUi.match());
            LinearLayout card = CloudUi.card(this, false);
            for (int i = 0; i < s.rows.size(); i++) {
                ServiceData.Row row = s.rows.get(i);
                if (i > 0) card.addView(CloudUi.rule(this));
                View end = row.ok == null ? null : CloudUi.status(this,
                        row.ok ? CloudReport.Health.OK : CloudReport.Health.BAD, 17);
                card.addView(CloudUi.row(this, null, row.title, row.subtitle, end,
                        row.url == null ? null : () -> CloudUi.open(this, row.url)));
            }
            column.addView(card, CloudUi.match());
        }

        CloudActions.add(this, column, a, r.actions);

        TextView checked = CloudUi.text(this, e.loading ? "Checking…" : "Checked " + Fmt.age(e.at),
                11.5f, CloudUi.dim(), false);
        checked.setGravity(Gravity.CENTER);
        column.addView(checked, CloudUi.spaced(this, 12));
    }

    private View kpis(CloudReport r) {
        LinearLayout row = new LinearLayout(this);
        int n = Math.min(4, r.kpis.size());
        for (int i = 0; i < n; i++) {
            CloudReport.Kpi k = r.kpis.get(i);
            LinearLayout card = CloudUi.card(this, false);
            card.setPadding(CloudUi.dp(this, 9), CloudUi.dp(this, 7), CloudUi.dp(this, 9), CloudUi.dp(this, 7));
            card.addView(CloudUi.line(this, k.label, 10.5f, CloudUi.dim(), false));
            card.addView(CloudUi.line(this, k.value, 17, CloudUi.ink(), true));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) p.leftMargin = CloudUi.dp(this, 6);
            row.addView(card, p);
        }
        return row;
    }

    private View meter(CloudReport.Meter m) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, CloudUi.dp(this, 5), 0, CloudUi.dp(this, 5));
        boolean full = m.part >= CloudReport.NEARLY_FULL;
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(CloudUi.line(this, m.label, 12.5f, CloudUi.ink(), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (full) {
            View icon = CloudUi.status(this, CloudReport.Health.WARN, 14);
            ((LinearLayout.LayoutParams) icon.getLayoutParams()).rightMargin = CloudUi.dp(this, 5);
            head.addView(icon);
        }
        head.addView(CloudUi.line(this, m.value, 12.5f, full ? CloudUi.warn() : CloudUi.ink(), true));
        box.addView(head, CloudUi.match());
        LinearLayout track = new LinearLayout(this);
        track.setBackground(UiKit.rounded(this, CloudUi.hair(), 0, 0f, 3));
        View used = new View(this);
        used.setBackground(UiKit.rounded(this, full ? CloudUi.warn() : CloudUi.data(), 0, 0f, 3));
        track.addView(used, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT,
                (float) m.part));
        track.addView(new View(this), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT,
                (float) (1 - m.part)));
        LinearLayout.LayoutParams p = CloudUi.spaced(this, 5);
        p.height = CloudUi.dp(this, 6);
        box.addView(track, p);
        return box;
    }

    private void addChart(LinearLayout column, CloudReport.Chart chart) {
        TextView readout = CloudUi.text(this, "touch for values", 11.5f, CloudUi.dim(), false);
        column.addView(CloudUi.section(this, chart.title, readout), CloudUi.match());
        LinearLayout card = CloudUi.card(this, false);
        LinearLayout.LayoutParams p = CloudUi.match();
        p.height = CloudUi.dp(this, 84);
        card.addView(new CloudChart(this, chart.values, chart.bars)
                .readout(readout, chart.tips, chart.bad), p);
        LinearLayout axis = new LinearLayout(this);
        axis.addView(CloudUi.text(this, chart.from, 10.5f, CloudUi.dim(), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        axis.addView(CloudUi.text(this, chart.to, 10.5f, CloudUi.dim(), false));
        card.addView(axis, CloudUi.spaced(this, 4));
        column.addView(card, CloudUi.match());
    }

    private void addHeatmap(LinearLayout column, CloudReport r) {
        column.addView(CloudUi.section(this, "Last year", CloudUi.text(this,
                r.heatmapTotal + " contributions", 11.5f, CloudUi.dim(), false)), CloudUi.match());
        LinearLayout card = CloudUi.card(this, false);
        ContributionGraphView graph = new ContributionGraphView(this);
        graph.setData(r.heatmap);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(graph);
        card.addView(scroll, CloudUi.match());
        column.addView(card, CloudUi.match());
        scroll.post(() -> scroll.scrollTo(graph.getWidth(), 0));
    }
}
