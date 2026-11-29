package com.plainphone.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * A log reader over one or more sources: choose a source, filter by text or level, follow, copy.
 * Kept by its screen across re-draws so what was typed and read stays.
 */
@SuppressLint("ViewConstructor")
final class CloudLogView extends LinearLayout {

    private static final long FOLLOW_MS = 10_000;
    /** Lines drawn at most; the newest ones. */
    private static final int SHOWN = 200;

    private final Activity activity;
    private final DevAccount account;
    private List<CloudReport.LogSource> sources = new ArrayList<>();
    private int source;
    private List<CloudReport.LogLine> lines;
    private String error;
    private boolean loading, following;
    private int level;   // 0 all, 1 errors, 2 warnings
    private String filter = "";

    private final LinearLayout sourceRow, levelRow, body, buttons;
    private final Runnable follow = new Runnable() {
        @Override public void run() {
            load();
            postDelayed(this, FOLLOW_MS);
        }
    };

    CloudLogView(Activity activity, DevAccount account) {
        super(activity);
        this.activity = activity;
        this.account = account;
        setOrientation(VERTICAL);
        sourceRow = column();
        addView(sourceRow, CloudUi.match());

        EditText box = new EditText(activity);
        box.setHint("Filter lines");
        box.setSingleLine(true);
        box.setTextSize(13);
        box.setTextColor(CloudUi.ink());
        box.setHintTextColor(CloudUi.dim());
        box.setBackground(UiKit.rounded(activity, Skin.pick(0xFF000000, 0x8C141A30), CloudUi.edge(), 1f, 12));
        box.setPadding(CloudUi.dp(activity, 12), CloudUi.dp(activity, 9), CloudUi.dp(activity, 12),
                CloudUi.dp(activity, 9));
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                filter = s.toString().trim().toLowerCase(Locale.ROOT);
                draw();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        addView(box, CloudUi.spaced(activity, 8));

        levelRow = column();
        addView(levelRow, CloudUi.spaced(activity, 8));
        body = CloudUi.card(activity, false);
        addView(body, CloudUi.spaced(activity, 8));
        buttons = new LinearLayout(activity);
        addView(buttons, CloudUi.spaced(activity, 8));
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(getContext());
        l.setOrientation(VERTICAL);
        return l;
    }

    /** The sources on offer; keeps the one being read if it is still there. */
    void setSources(List<CloudReport.LogSource> fresh) {
        String reading = source < sources.size() ? key(sources.get(source)) : null;
        boolean first = sources.isEmpty();
        sources = new ArrayList<>(fresh);
        source = 0;
        for (int i = 0; i < sources.size(); i++) if (key(sources.get(i)).equals(reading)) source = i;
        draw();
        if (first && !sources.isEmpty()) load();
    }

    private static String key(CloudReport.LogSource s) {
        // The age in a name changes; the part before it and the resource do not.
        return s.resource + "|" + s.name.replaceFirst(" · [^·]*$", "");
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(follow);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(follow);
        if (following) post(follow);
    }

    private void load() {
        if (loading || source >= sources.size() || Lock.DEV.gateActive(activity)) return;
        CloudReport.LogSource from = sources.get(source);
        String token = account.token(activity);
        if (token == null) return;
        loading = true;
        draw();
        NetIo.POOL.execute(() -> {
            List<CloudReport.LogLine> read = null;
            String failed = null;
            try {
                read = from.fetch.read(token);
            } catch (Exception e) {
                failed = ServicePanel.friendly(e);
            }
            List<CloudReport.LogLine> got = read;
            String why = failed;
            NetIo.MAIN.post(() -> {
                loading = false;
                if (source < sources.size() && sources.get(source) != from
                        && !key(sources.get(source)).equals(key(from))) {
                    load();   // another source was chosen meanwhile
                    return;
                }
                error = why;
                if (got != null) lines = got;
                draw();
            });
        });
    }

    private List<CloudReport.LogLine> matching() {
        List<CloudReport.LogLine> out = new ArrayList<>();
        if (lines == null) return out;
        for (CloudReport.LogLine l : lines) {
            if (level == 1 && !"bad".equals(l.level)) continue;
            if (level == 2 && !"warn".equals(l.level)) continue;
            if (!filter.isEmpty() && !l.text.toLowerCase(Locale.ROOT).contains(filter)) continue;
            out.add(l);
        }
        return out;
    }

    private void draw() {
        sourceRow.removeAllViews();
        if (sources.size() > 1) {
            String[] names = new String[sources.size()];
            for (int i = 0; i < names.length; i++) names[i] = sources.get(i).name;
            sourceRow.addView(CloudUi.chips(activity, names, source, at -> {
                source = at;
                lines = null;
                error = null;
                draw();
                load();
            }), CloudUi.match());
        }

        int errors = 0, warnings = 0;
        if (lines != null) {
            for (CloudReport.LogLine l : lines) {
                if ("bad".equals(l.level)) errors++;
                if ("warn".equals(l.level)) warnings++;
            }
        }
        levelRow.removeAllViews();
        levelRow.addView(CloudUi.chips(activity,
                new String[]{"All", "Errors " + errors, "Warnings " + warnings}, level, at -> {
                    level = at;
                    draw();
                }), CloudUi.match());

        body.removeAllViews();
        List<CloudReport.LogLine> shown = matching();
        String note = error != null ? error : lines == null ? (loading ? "Reading…" : "Nothing read yet")
                : shown.isEmpty() ? "No lines match" : null;
        if (note != null) body.addView(CloudUi.text(activity, note, 12.5f,
                error != null ? CloudUi.bad() : CloudUi.dim(), false));
        SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", Locale.US);
        Typeface mono = CloudUi.stage() ? StageUi.mono(activity, 500) : Fonts.cascadiaMono(activity);
        for (int i = Math.max(0, shown.size() - SHOWN); i < shown.size(); i++) {
            CloudReport.LogLine l = shown.get(i);
            String when = l.time > 0 ? clock.format(new Date(l.time)) + "  " : "";
            int colour = "bad".equals(l.level) ? CloudUi.bad()
                    : "warn".equals(l.level) ? CloudUi.warn() : CloudUi.ink();
            TextView t = CloudUi.text(activity, when + l.text, 10.5f, colour, false);
            t.setTypeface(mono);
            t.setPadding(0, CloudUi.dp(activity, 3), 0, CloudUi.dp(activity, 3));
            body.addView(t);
        }

        buttons.removeAllViews();
        addButton(following ? "Following" : "Follow", following, () -> {
            following = !following;
            removeCallbacks(follow);
            if (following) post(follow);
            draw();
        });
        addButton(loading ? "Reading…" : "Refresh", false, this::load);
        addButton("Copy", false, () -> {
            StringBuilder all = new StringBuilder();
            for (CloudReport.LogLine l : matching()) {
                if (l.time > 0) all.append(clock.format(new Date(l.time))).append("  ");
                all.append(l.text).append('\n');
            }
            ClipboardManager board = activity.getSystemService(ClipboardManager.class);
            if (board != null) board.setPrimaryClip(ClipData.newPlainText("log", all.toString()));
            Toast.makeText(activity, "Copied", Toast.LENGTH_SHORT).show();
        });
    }

    private void addButton(String label, boolean main, Runnable click) {
        View b = CloudUi.pill(activity, label, main, click);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (buttons.getChildCount() > 0) p.leftMargin = CloudUi.dp(activity, 6);
        buttons.addView(b, p);
    }
}
