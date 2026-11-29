package com.plainphone.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Cloud: three tabs. Overview (is everything fine, and one card per account), Activity (what
 * happened, across all services) and Monitor (uptime checks and alerts).
 */
public class CloudActivity extends Activity {

    private static final int OVERVIEW = 0, ACTIVITY = 1, MONITOR = 2;
    private static final String STATE_TAB = "tab";
    /** How often the open page asks the services again. */
    private static final long POLL_MS = 90_000;
    private static final long SITE_STALE_MS = 60_000;
    private static final int RECENT = 4, FEED = 80, TICKS = 36;
    private static final int REQUEST_NOTIFY = 7;

    private int tab = OVERVIEW;
    private int feedFilter;
    private String chosenSite;
    private boolean checkingSites;

    private CloudUi.Page page;
    private final Handler poll = new Handler();
    private final Runnable changed = this::render;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            fetch(false);
            render();
            poll.postDelayed(this, POLL_MS);
        }
    };

    private static final class Attention {
        final DevAccount account;   // null for a watched site
        final CloudReport.Issue issue;

        Attention(DevAccount account, CloudReport.Issue issue) {
            this.account = account;
            this.issue = issue;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) tab = savedInstanceState.getInt(STATE_TAB, OVERVIEW);
        build();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_TAB, tab);
    }

    private void build() {
        String title = tab == ACTIVITY ? "Activity" : tab == MONITOR ? "Monitoring" : "Cloud";
        View add = CloudUi.button(this, StageIcon.PLUS, tab == MONITOR ? "Watch a site" : "Add account",
                () -> {
                    if (tab == MONITOR) addSite();
                    else startActivity(new Intent(this, CloudAddActivity.class));
                });
        View refresh = CloudUi.button(this, StageIcon.SYNC, "Refresh", () -> {
            fetch(true);
            checkSites(true);
        });
        page = CloudUi.page(this, title, add, refresh);
        View tabs = CloudUi.segments(this, new String[]{"Overview", "Activity", "Monitor"}, tab, this::show);
        LinearLayout.LayoutParams p = CloudUi.spaced(this, 4);
        p.leftMargin = p.rightMargin = p.bottomMargin = CloudUi.dp(this, 12);
        page.foot.addView(tabs, p);
    }

    private void show(int next) {
        if (next == tab) return;
        tab = next;
        build();
        render();
        if (tab == MONITOR) checkSites(false);
    }

    @Override
    public void onBackPressed() {
        if (tab != OVERVIEW) show(OVERVIEW);
        else super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        CloudStore.addListener(changed);
        CloudAlerts.schedule(this);
        poll.removeCallbacks(tick);
        tick.run();
        checkSites(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        poll.removeCallbacks(tick);
        CloudStore.removeListener(changed);
    }

    private void fetch(boolean force) {
        if (Lock.DEV.gateActive(this)) return;
        for (DevAccount a : DevAccount.all(this)) CloudStore.refresh(this, a, force);
    }

    /** Checks the watched sites if the last check is old, or {@code force}. */
    private void checkSites(boolean force) {
        if (checkingSites || Lock.DEV.gateActive(this)) return;
        long now = System.currentTimeMillis();
        boolean stale = false;
        for (CloudMonitors.Monitor m : CloudMonitors.all(this)) {
            stale |= m.samples.isEmpty() || now - m.samples.get(m.samples.size() - 1).time > SITE_STALE_MS;
        }
        if (!stale && !force) return;
        checkingSites = true;
        android.content.Context app = getApplicationContext();
        new Thread(() -> {
            List<CloudEvent> events = CloudMonitors.checkAll(app);
            CloudAlerts.post(app, events);
            NetIo.MAIN.post(() -> {
                checkingSites = false;
                if (!isDestroyed()) render();
            });
        }, "cloud-sites").start();
    }

    private void render() {
        LinearLayout column = page.column;
        column.removeAllViews();
        if (Lock.DEV.gateActive(this)) {
            CloudUi.gate(this, column);
            return;
        }
        if (Lock.DEV.isLocked(this)) Lock.DEV.keepUnlocked(this);
        if (tab == ACTIVITY) activity(column);
        else if (tab == MONITOR) monitor(column);
        else overview(column);
    }

    // ------------------------------------------------------------------ overview

    private void overview(LinearLayout column) {
        List<DevAccount> accounts = DevAccount.all(this);
        List<CloudMonitors.Monitor> sites = CloudMonitors.all(this);
        if (accounts.isEmpty() && sites.isEmpty()) {
            LinearLayout empty = CloudUi.card(this, false);
            empty.addView(CloudUi.row(this, null, "No accounts yet", "Tap to connect a service", null,
                    () -> startActivity(new Intent(this, CloudAddActivity.class))));
            column.addView(empty, CloudUi.match());
            return;
        }

        List<Attention> attention = new ArrayList<>();
        int bad = 0, warn = 0, unread = 0, waiting = 0;
        long oldest = Long.MAX_VALUE;
        for (DevAccount a : accounts) {
            CloudStore.Entry e = CloudStore.entry(a.id);
            if (e.error != null) {
                unread++;
                attention.add(new Attention(a, new CloudReport.Issue(CloudReport.Health.UNKNOWN,
                        name(a) + " not checked", e.error, null)));
            } else if (e.report == null) {
                waiting++;
            }
            if (e.report == null) continue;
            oldest = Math.min(oldest, e.at);
            for (CloudReport.Issue i : e.report.issues) attention.add(new Attention(a, i));
        }
        for (CloudMonitors.Monitor m : sites) {
            if (m.down()) {
                attention.add(new Attention(null, new CloudReport.Issue(CloudReport.Health.BAD,
                        m.name() + " is down", "uptime check", m.url)));
            }
        }
        for (Attention at : attention) {
            if (at.issue.health == CloudReport.Health.BAD) bad++;
            else if (at.issue.health == CloudReport.Health.WARN) warn++;
        }
        Collections.sort(attention, (x, y) -> y.issue.health.compareTo(x.issue.health));

        column.addView(banner(bad, warn, unread, waiting, oldest), CloudUi.match());

        if (!attention.isEmpty()) {
            column.addView(CloudUi.section(this, "Needs attention", null), CloudUi.match());
            LinearLayout card = CloudUi.card(this, false);
            for (int i = 0; i < attention.size(); i++) {
                Attention at = attention.get(i);
                if (i > 0) card.addView(CloudUi.rule(this));
                card.addView(CloudUi.row(this,
                        CloudUi.logo(this, at.account == null ? "uptime" : at.account.kind, 28),
                        at.issue.title, at.issue.detail, CloudUi.status(this, at.issue.health, 18),
                        () -> {
                            if (at.account == null) show(MONITOR);
                            else CloudUi.openService(this, at.account);
                        }));
            }
            column.addView(card, CloudUi.match());
        }

        if (!accounts.isEmpty()) {
            column.addView(CloudUi.section(this, "Services",
                    CloudUi.text(this, accounts.size() + " connected", 11.5f, CloudUi.dim(), false)),
                    CloudUi.match());
        }
        for (int i = 0; i < accounts.size(); i += 2) {
            LinearLayout pair = new LinearLayout(this);
            for (int j = i; j < i + 2; j++) {
                View cell = j < accounts.size() ? service(accounts.get(j)) : new View(this);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (j > i) p.leftMargin = CloudUi.dp(this, 7);
                pair.addView(cell, p);
            }
            column.addView(pair, CloudUi.spaced(this, i == 0 ? 0 : 7));
        }

        List<CloudEvent> events = CloudHistory.events(this);
        if (events.isEmpty()) return;
        TextView all = CloudUi.text(this, "See all", 12, CloudUi.stage() ? 0xFFBCB4FF : CloudUi.ink(), true);
        all.setOnClickListener(v -> show(ACTIVITY));
        column.addView(CloudUi.section(this, "Recent activity", all), CloudUi.match());
        LinearLayout card = CloudUi.card(this, false);
        for (int i = 0; i < events.size() && i < RECENT; i++) {
            if (i > 0) card.addView(CloudUi.rule(this));
            card.addView(CloudUi.eventRow(this, events.get(i)));
        }
        column.addView(card, CloudUi.match());
    }

    private static String name(DevAccount a) {
        return a.label.isEmpty() ? a.displayKind() : a.label;
    }

    private View banner(int bad, int warn, int unread, int waiting, long oldest) {
        CloudReport.Health health;
        String title;
        if (bad > 0 || warn > 0) {
            health = bad > 0 ? CloudReport.Health.BAD : CloudReport.Health.WARN;
            title = bad > 0 ? bad + " failing" + (warn > 0 ? ", " + warn + plural(warn, " warning") : "")
                    : warn + plural(warn, " warning");
        } else if (waiting > 0) {
            health = CloudReport.Health.UNKNOWN;
            title = "Checking…";
        } else if (unread > 0) {
            health = CloudReport.Health.UNKNOWN;
            title = unread + plural(unread, " account") + " not checked";
        } else {
            health = CloudReport.Health.OK;
            title = "Nothing needs attention";
        }
        String detail = oldest == Long.MAX_VALUE ? "" : "checked " + Fmt.age(oldest);
        LinearLayout card = CloudUi.card(this, health == CloudReport.Health.BAD);
        card.addView(CloudUi.row(this, CloudUi.status(this, health, 28), title, detail, null, null));
        return card;
    }

    private static String plural(int n, String word) {
        return n == 1 ? word : word + "s";
    }

    private View service(DevAccount a) {
        CloudStore.Entry e = CloudStore.entry(a.id);
        CloudReport r = e.report;
        CloudReport.Health health = r == null || e.error != null ? CloudReport.Health.UNKNOWN : r.health();
        LinearLayout card = CloudUi.card(this, false);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(CloudUi.logo(this, a.kind, 22));
        TextView title = CloudUi.line(this, a.displayKind(), 12.5f, CloudUi.ink(), true);
        title.setPadding(CloudUi.dp(this, 7), 0, CloudUi.dp(this, 4), 0);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(CloudUi.status(this, health, 15));
        card.addView(top, CloudUi.match());

        String value = r != null ? r.value : e.loading ? "…" : "-";
        card.addView(CloudUi.line(this, value, 22, CloudUi.ink(), true), CloudUi.spaced(this, 4));
        card.addView(CloudUi.line(this, r != null ? r.label : name(a), 11.5f, CloudUi.dim(), false));
        if (r != null && !r.label.isEmpty()) {
            card.addView(CloudUi.line(this, name(a), 10.5f, CloudUi.dim(), false));
        }
        if (r != null && r.trend != null && r.trend.length > 1) {
            LinearLayout.LayoutParams p = CloudUi.spaced(this, 6);
            p.height = CloudUi.dp(this, 22);
            card.addView(new CloudChart(this, r.trend, false), p);
        }
        card.setOnClickListener(v -> CloudUi.openService(this, a));
        return card;
    }

    // ------------------------------------------------------------------ activity

    private static final String[] FILTERS = {"All", "Problems", "Deploys", "Code", "Data"};

    private boolean passes(CloudEvent e) {
        switch (feedFilter) {
            case 1: return e.problem();
            case 2: return CloudReport.DEPLOY.equals(e.category);
            case 3: return CloudReport.CODE.equals(e.category) || CloudReport.ERROR.equals(e.category);
            case 4: return CloudReport.DATA.equals(e.category) || CloudReport.QUOTA.equals(e.category);
            default: return true;
        }
    }

    private void activity(LinearLayout column) {
        column.addView(CloudUi.chips(this, FILTERS, feedFilter, at -> {
            feedFilter = at;
            render();
        }), CloudUi.match());
        List<CloudEvent> events = CloudHistory.events(this);
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.US);
        String today = day.format(new Date());
        String yesterday = day.format(new Date(System.currentTimeMillis() - 24L * 3600 * 1000));
        String current = null;
        LinearLayout card = null;
        int shown = 0;
        for (CloudEvent e : events) {
            if (shown >= FEED) break;
            if (!passes(e)) continue;
            String d = day.format(new Date(e.time));
            if (!d.equals(current)) {
                current = d;
                String heading = d.equals(today) ? "Today" : d.equals(yesterday) ? "Yesterday"
                        : new SimpleDateFormat("EEEE d MMMM", Locale.US).format(new Date(e.time));
                column.addView(CloudUi.section(this, heading, null), CloudUi.match());
                card = CloudUi.card(this, false);
                column.addView(card, CloudUi.match());
            } else {
                card.addView(CloudUi.rule(this));
            }
            card.addView(CloudUi.eventRow(this, e));
            shown++;
        }
        if (shown == 0) {
            TextView none = CloudUi.text(this, events.isEmpty()
                    ? "Nothing yet. Events appear once your services have been read."
                    : "Nothing of this kind.", 13, CloudUi.dim(), false);
            none.setGravity(Gravity.CENTER);
            column.addView(none, CloudUi.spaced(this, 48));
        }
    }

    // ------------------------------------------------------------------ monitor

    private void addSite() {
        if (Lock.DEV.gateActive(this)) return;
        UiKit.textPrompt(this, "Address to watch (https)", "", "Watch", typed -> {
            String url = CloudMonitors.normalise(typed);
            if (url == null) {
                android.widget.Toast.makeText(this, "Enter an https address, such as example.com",
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            CloudMonitors.add(this, url);
            chosenSite = null;
            render();
            checkSites(true);
        });
    }

    private void monitor(LinearLayout column) {
        List<CloudMonitors.Monitor> sites = CloudMonitors.all(this);
        column.addView(CloudUi.section(this, "Uptime, last " + TICKS + " checks", checkingSites
                ? CloudUi.text(this, "Checking…", 11.5f, CloudUi.dim(), false) : null), CloudUi.match());
        LinearLayout card = CloudUi.card(this, false);
        if (sites.isEmpty()) {
            card.addView(CloudUi.row(this, null, "No sites watched",
                    "Tap to add one. Your phone requests it and notes the answer.", null, this::addSite));
        }
        CloudMonitors.Monitor chosen = null;
        for (CloudMonitors.Monitor m : sites) {
            if (chosen == null || m.id.equals(chosenSite)) chosen = m;
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            CloudReport.Health h = m.samples.isEmpty() ? CloudReport.Health.UNKNOWN
                    : m.down() ? CloudReport.Health.BAD
                    : m.samples.get(m.samples.size() - 1).up ? CloudReport.Health.OK : CloudReport.Health.WARN;
            String percent = m.samples.isEmpty() ? "not checked yet"
                    : String.format(Locale.US, "%.1f%% up", 100 * m.uptime());
            box.addView(CloudUi.row(this, CloudUi.status(this, h, 18), m.name(), percent, null, null));
            LinearLayout.LayoutParams p = CloudUi.match();
            p.height = CloudUi.dp(this, 18);
            p.bottomMargin = CloudUi.dp(this, 6);
            box.addView(new Ticks(this, m.samples), p);
            box.setOnClickListener(v -> {
                chosenSite = m.id;
                render();
            });
            box.setOnLongClickListener(v -> {
                VaultUi.confirm(this, "Stop watching " + m.name() + "?", "Its history is deleted.",
                        "Remove", () -> {
                            CloudMonitors.remove(this, m.id);
                            render();
                        }, "Cancel", null);
                return true;
            });
            card.addView(box, CloudUi.match());
        }
        column.addView(card, CloudUi.match());

        if (chosen != null && chosen.samples.size() > 1) response(column, chosen);
        if (chosen != null) {
            TextView hint = CloudUi.text(this, "Hold a site to stop watching it.", 11, CloudUi.dim(), false);
            column.addView(hint, CloudUi.spaced(this, 6));
        }
        alerts(column);
    }

    private void response(LinearLayout column, CloudMonitors.Monitor m) {
        int n = m.samples.size();
        double[] ms = new double[n];
        boolean[] failed = new boolean[n];
        String[] tips = new String[n];
        SimpleDateFormat clock = new SimpleDateFormat("EEE HH:mm", Locale.US);
        for (int i = 0; i < n; i++) {
            CloudMonitors.Sample s = m.samples.get(i);
            ms[i] = s.ms;
            failed[i] = !s.up;
            tips[i] = clock.format(new Date(s.time)) + ": " + (s.up ? s.ms + " ms" : "failed");
        }
        TextView readout = CloudUi.text(this, "touch for values", 11.5f, CloudUi.dim(), false);
        column.addView(CloudUi.section(this, m.name() + " response", readout), CloudUi.match());
        LinearLayout card = CloudUi.card(this, false);
        LinearLayout.LayoutParams p = CloudUi.match();
        p.height = CloudUi.dp(this, 84);
        card.addView(new CloudChart(this, ms, true).readout(readout, tips, failed), p);
        String foot = "latest " + Math.round(ms[n - 1]) + " ms"
                + (m.certDays >= 0 ? " · certificate expires in " + m.certDays + " days" : "");
        card.addView(CloudUi.text(this, foot, 11, CloudUi.dim(), false), CloudUi.spaced(this, 6));
        column.addView(card, CloudUi.match());
    }

    private void alerts(LinearLayout column) {
        boolean on = CloudAlerts.on(this);
        column.addView(CloudUi.section(this, "Alerts", null), CloudUi.match());
        LinearLayout card = CloudUi.card(this, false);
        card.addView(CloudUi.row(this, null, "Check in the background",
                "Notifies you when something changes", CloudUi.toggle(this, on), () -> {
                    if (!on) askToNotify();
                    CloudAlerts.setOn(this, !on);
                    render();
                }));
        if (on) {
            for (CloudAlerts.Rule rule : CloudAlerts.RULES) {
                boolean wanted = CloudAlerts.ruleOn(this, rule);
                card.addView(CloudUi.rule(this));
                card.addView(CloudUi.row(this, null, rule.title, rule.detail,
                        CloudUi.toggle(this, wanted), () -> {
                            CloudAlerts.setRule(this, rule, !wanted);
                            render();
                        }));
            }
        }
        column.addView(card, CloudUi.match());
        if (!on) return;
        column.addView(CloudUi.section(this, "Check every", null), CloudUi.match());
        String[] labels = new String[CloudAlerts.INTERVALS.length];
        int chosen = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = CloudAlerts.INTERVALS[i] + " min";
            if (CloudAlerts.INTERVALS[i] == CloudAlerts.minutes(this)) chosen = i;
        }
        column.addView(CloudUi.segments(this, labels, chosen, at -> {
            CloudAlerts.setMinutes(this, CloudAlerts.INTERVALS[at]);
            render();
        }), CloudUi.match());
        column.addView(CloudUi.text(this, "Android may delay checks to save battery.", 11, CloudUi.dim(), false),
                CloudUi.spaced(this, 6));
    }

    private void askToNotify() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFY);
        }
    }

    /** The last checks of one site, one tick each, oldest on the left; failures stand taller. */
    private static final class Ticks extends View {
        private final List<CloudMonitors.Sample> samples;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Ticks(android.content.Context c, List<CloudMonitors.Sample> samples) {
            super(c);
            this.samples = samples;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float unit = getResources().getDisplayMetrics().density;
            float step = getWidth() / (float) TICKS, gap = 2 * unit, h = getHeight();
            int from = Math.max(0, samples.size() - TICKS);
            for (int i = 0; i < TICKS; i++) {
                int at = samples.size() - TICKS + i;
                CloudMonitors.Sample s = at >= from && at >= 0 ? samples.get(at) : null;
                paint.setColor(s == null ? CloudUi.hair() : !s.up ? CloudUi.bad()
                        : Skin.pick(0xFF8A8A8A, 0xFF2FCB8E));
                float inset = s != null && !s.up ? 0 : 2 * unit;
                canvas.drawRoundRect(i * step, inset, (i + 1) * step - gap, h - inset, 2 * unit, 2 * unit, paint);
            }
        }
    }
}
