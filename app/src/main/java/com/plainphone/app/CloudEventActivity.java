package com.plainphone.app;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** One event of the feed: what happened, its log, what can be done, and where to read more. */
public class CloudEventActivity extends Activity {

    static final String EXTRA_ID = "eventId";

    private CloudEvent event;
    private CloudUi.Page page;
    private CloudLogView log;
    private final Runnable changed = this::render;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        event = CloudHistory.event(this, getIntent().getStringExtra(EXTRA_ID));
        if (event == null) {
            finish();
            return;
        }
        page = CloudUi.page(this, "Event");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (event == null) return;
        CloudStore.addListener(changed);
        DevAccount a = DevAccount.find(this, event.accountId);
        if (a != null && !Lock.DEV.gateActive(this)) CloudStore.refresh(this, a, false);
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        CloudStore.removeListener(changed);
    }

    private void render() {
        LinearLayout column = page.column;
        column.removeAllViews();
        if (Lock.DEV.gateActive(this)) {
            CloudUi.gate(this, column);
            return;
        }
        if (Lock.DEV.isLocked(this)) Lock.DEV.keepUnlocked(this);
        DevAccount a = DevAccount.find(this, event.accountId);

        LinearLayout head = CloudUi.card(this, event.health == CloudReport.Health.BAD);
        head.addView(CloudUi.row(this, CloudUi.logo(this, event.service, 30), event.title,
                new SimpleDateFormat("d MMM HH:mm", Locale.US).format(new Date(event.time))
                        + (a == null ? "" : " · " + a.displayKind() + " " + a.label),
                CloudUi.status(this, event.health, 20), null));
        if (!event.detail.isEmpty()) {
            head.addView(CloudUi.text(this, event.detail, 12.5f, CloudUi.ink(), false), CloudUi.spaced(this, 4));
        }
        column.addView(head, CloudUi.match());

        CloudReport report = a == null ? null : CloudStore.entry(a.id).report;
        if (report != null && event.resource != null) {
            List<CloudReport.LogSource> sources = new ArrayList<>();
            for (CloudReport.LogSource s : report.logs) if (s.resource.equals(event.resource)) sources.add(s);
            if (!sources.isEmpty()) {
                column.addView(CloudUi.section(this, "Log", null), CloudUi.match());
                boolean fresh = log == null;
                if (fresh) log = new CloudLogView(this, a);
                column.addView(log, CloudUi.match());
                log.setSources(sources);
            }
            List<CloudReport.Action> actions = new ArrayList<>();
            for (CloudReport.Action x : report.actions) if (x.resource.equals(event.resource)) actions.add(x);
            CloudActions.add(this, column, a, actions);
        }

        LinearLayout links = CloudUi.card(this, false);
        if (a != null) {
            links.addView(CloudUi.row(this, null, "Open " + a.displayKind() + " page", "", null,
                    () -> CloudUi.openService(this, a)));
        }
        if (event.url != null) {
            if (links.getChildCount() > 0) links.addView(CloudUi.rule(this));
            links.addView(CloudUi.row(this, null, "Open in browser", event.url, null,
                    () -> CloudUi.open(this, event.url)));
        }
        if (links.getChildCount() > 0) column.addView(links, CloudUi.spaced(this, 12));
    }
}
