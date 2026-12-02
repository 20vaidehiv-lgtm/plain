package com.plainphone.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** The app library: Plain's own windows, recent apps and every installed app, with a search box. */
@SuppressLint("ViewConstructor")
final class StageLibrary extends FrameLayout {

    interface Host {
        void openWindow(StageKind kind);
        void openSettings();
        void launchApp(ResolveInfo info);
        void appMenu(ResolveInfo info);
        void closeOverlay();
        void openFloatingWindows();
        void openSandbox();
        void openCloud();
        void openAutomation();
        void lockAll();
        void openClassicList();
    }

    private static final int COLUMNS = 4;
    private static final StageKind[] PLAIN = {StageKind.MAP, StageKind.NOTES, StageKind.TODO, StageKind.VAULT,
            StageKind.CHESS, StageKind.STATS, StageKind.RECORDER, StageKind.ART};

    private final Activity activity;
    private final AppRepository apps;
    private final Host host;
    private final EditText search;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final LinearLayout letters;
    /** The first cell of each initial letter in the "All apps" grid. */
    private final java.util.LinkedHashMap<String, View> letterRows = new java.util.LinkedHashMap<>();
    private final List<ResolveInfo> shown = new ArrayList<>();

    StageLibrary(Activity activity, AppRepository apps, Host host) {
        super(activity);
        this.activity = activity;
        this.apps = apps;
        this.host = host;
        setBackgroundColor(0x8C080C1C);
        setOnClickListener(v -> host.closeOverlay());

        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xF2181E34);
        float r = dp(28);
        back.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        back.setStroke(dp(1), 0x33FFFFFF);
        sheet.setBackground(back);
        sheet.setPadding(dp(14), dp(8), dp(14), 0);
        LayoutParams sp = new LayoutParams(StageViews.MATCH, StageViews.MATCH);
        sp.topMargin = dp(44);
        addView(sheet, sp);

        View grab = new View(activity);
        grab.setBackground(StageUi.glass(activity, 0x59FFFFFF, 0, 3));
        grab.setOnClickListener(v -> host.closeOverlay());
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(40), dp(5));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.bottomMargin = dp(12);
        sheet.addView(grab, gp);

        LinearLayout box = new LinearLayout(activity);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(StageUi.glass(activity, 0x24FFFFFF, 0x30FFFFFF, 15));
        box.setPadding(dp(14), 0, dp(6), 0);
        box.addView(StageViews.icon(activity, StageIcon.SEARCH, 0xFFFFFFFF, 2f, 17),
                new LinearLayout.LayoutParams(dp(17), dp(17)));
        search = new EditText(activity);
        search.setBackground(null);
        search.setSingleLine(true);
        search.setHint("Search apps");
        search.setHintTextColor(0x8CFFFFFF);
        search.setTextColor(0xFFFFFFFF);
        search.setTextSize(15);
        search.setTypeface(StageUi.font(activity, 600));
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setOnEditorActionListener((v, action, event) -> {
            if (!shown.isEmpty()) host.launchApp(shown.get(0));
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                render();
                scroll.scrollTo(0, 0);
            }
        });
        box.addView(search, new LinearLayout.LayoutParams(0, StageViews.MATCH, 1f));
        sheet.addView(box, new LinearLayout.LayoutParams(StageViews.MATCH, dp(44)));

        FrameLayout body = new FrameLayout(activity);
        scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, dp(16), dp(12));
        scroll.addView(content);
        body.addView(scroll, new LayoutParams(StageViews.MATCH, StageViews.MATCH));
        letters = new LinearLayout(activity);
        letters.setOrientation(LinearLayout.VERTICAL);
        letters.setGravity(Gravity.CENTER_HORIZONTAL);
        letters.setOnTouchListener((v, ev) -> jumpToLetter(ev));
        body.addView(letters, new LayoutParams(dp(14), StageViews.WRAP, Gravity.END | Gravity.CENTER_VERTICAL));
        sheet.addView(body, new LinearLayout.LayoutParams(StageViews.MATCH, 0, 1f));

        TextView foot = StageViews.line(activity, "Flagged apps wait " + Config.getWaitSeconds(activity)
                + " s · hold an app for options", 11, 0xA6FFFFFF, 600);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(8), 0, dp(8));
        sheet.addView(foot);

        render();
    }

    /** Redraw from the current query and app list. */
    void render() {
        content.removeAllViews();
        letterRows.clear();
        letters.removeAllViews();
        shown.clear();
        TextMatch.Query query = TextMatch.prepare(search.getText().toString());

        List<View> plain = new ArrayList<>();
        for (StageKind k : PLAIN) {
            if (TextMatch.score(k.label, query) == TextMatch.NO_MATCH) continue;
            plain.add(plainCell(k.label, k.top, k.bottom, k.icon, () -> host.openWindow(k)));
        }
        if (TextMatch.score("Settings", query) != TextMatch.NO_MATCH) {
            plain.add(plainCell("Settings", 0xFF8A94A6, 0xFF4B5565, StageIcon.LAYOUT, host::openSettings));
        }
        extra(plain, query, "Windows", 0xFF4CC9F0, 0xFF2A82B8, StageIcon.LAYOUT, host::openFloatingWindows);
        extra(plain, query, "Cloud", 0xFF6FA8FF, 0xFF3B5BDB, StageIcon.CLOUD, host::openCloud);
        extra(plain, query, "Automation", 0xFFFF8A5C, 0xFFD9542B, StageIcon.PLAY, host::openAutomation);
        extra(plain, query, "Sandbox", 0xFF2B3440, 0xFF0F141B, StageIcon.FILE_CODE, host::openSandbox);
        extra(plain, query, "Lock all", 0xFFFF6B6B, 0xFFD83A4A, StageIcon.LOCK, host::lockAll);
        extra(plain, query, "Classic list", 0xFF3A3F4B, 0xFF16181D, StageIcon.LAYOUT_SINGLE, host::openClassicList);
        if (!plain.isEmpty()) {
            content.addView(heading("Plain", null));
            grid(plain);
        }

        if (Lock.APPS.gateActive(activity)) {
            content.addView(heading("Apps", null));
            TextView locked = StageViews.text(activity, "The app list is locked. Tap to unlock.", 14, 0xFFFFFFFF, 600);
            locked.setGravity(Gravity.CENTER);
            locked.setPadding(dp(12), dp(22), dp(12), dp(22));
            locked.setBackground(StageViews.pressable(activity, StageViews.GLASS, StageViews.GLASS_EDGE, 14));
            locked.setOnClickListener(v -> activity.startActivity(Lock.APPS.pinGate(activity)));
            content.addView(locked);
            return;
        }
        if (Lock.APPS.isLocked(activity)) Lock.APPS.keepUnlocked(activity);

        Set<String> flagged = Config.getFlaggedPackages(activity);
        if (query.empty) {
            List<View> recent = new ArrayList<>();
            for (String pkg : StageStore.recents(activity)) {
                ResolveInfo info = find(pkg);
                if (info != null && recent.size() < COLUMNS) recent.add(appCell(info, flagged));
            }
            if (!recent.isEmpty()) {
                content.addView(heading("Recent", null));
                grid(recent);
            }
            shown.addAll(apps.all());
        } else {
            List<SearchResult> matches = apps.results(query, host::launchApp);
            Collections.sort(matches, (a, b) -> Integer.compare(a.score, b.score));
            for (SearchResult match : matches) shown.add((ResolveInfo) match.payload);
        }

        if (shown.isEmpty()) {
            if (plain.isEmpty()) {
                TextView none = StageViews.text(activity, apps.all().isEmpty() ? "Loading apps…" : "No app matches",
                        13, 0x99FFFFFF, 600);
                none.setGravity(Gravity.CENTER);
                none.setPadding(0, dp(34), 0, dp(34));
                content.addView(none);
            }
            return;
        }
        content.addView(heading(query.empty ? "All apps" : "Apps", String.valueOf(shown.size())));
        List<View> cells = new ArrayList<>();
        for (ResolveInfo info : shown) cells.add(appCell(info, flagged));
        grid(cells);
        if (query.empty) {
            for (int i = 0; i < shown.size(); i++) {
                String label = apps.label(shown.get(i)).toString();
                String letter = label.isEmpty() ? "#" : label.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
                if (!Character.isLetter(letter.charAt(0))) letter = "#";
                if (!letterRows.containsKey(letter)) letterRows.put(letter, cells.get(i));
            }
            for (String letter : letterRows.keySet()) {
                TextView t = StageViews.text(activity, letter, 10, 0x99FFFFFF, 700);
                t.setGravity(Gravity.CENTER);
                t.setPadding(0, dp(1.5f), 0, dp(1.5f));
                letters.addView(t);
            }
        }
    }

    private void extra(List<View> plain, TextMatch.Query query, String label, int top, int bottom,
                       String icon, Runnable run) {
        if (TextMatch.score(label, query) != TextMatch.NO_MATCH) {
            plain.add(plainCell(label, top, bottom, icon, run));
        }
    }

    private boolean jumpToLetter(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_CANCEL || letters.getHeight() == 0) return true;
        int count = letterRows.size();
        if (count == 0) return true;
        int index = Math.max(0, Math.min(count - 1, (int) (ev.getY() / letters.getHeight() * count)));
        int i = 0;
        for (View cell : letterRows.values()) {
            if (i++ == index) {
                View row = (View) cell.getParent();
                scroll.scrollTo(0, row.getTop());
                break;
            }
        }
        return true;
    }

    private ResolveInfo find(String pkg) {
        for (ResolveInfo info : apps.all()) {
            if (info.activityInfo.packageName.equals(pkg)) return info;
        }
        return null;
    }

    private View heading(String text, String aside) {
        LinearLayout line = new LinearLayout(activity);
        line.setPadding(dp(2), dp(15), dp(2), dp(10));
        line.addView(StageViews.line(activity, text, 12, 0x8CFFFFFF, 700),
                new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f));
        if (aside != null) line.addView(StageViews.line(activity, aside, 12, 0x8CFFFFFF, 600));
        return line;
    }

    private void grid(List<View> cells) {
        LinearLayout row = null;
        for (int i = 0; i < cells.size(); i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(activity);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(StageViews.MATCH, StageViews.WRAP);
                if (i > 0) p.topMargin = dp(14);
                content.addView(row, p);
            }
            row.addView(cells.get(i), new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f));
        }
        for (int i = cells.size(); row != null && i % COLUMNS != 0; i++) {
            row.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
        }
    }

    private View plainCell(String label, int top, int bottom, String icon, Runnable click) {
        return cell(StageViews.tile(activity, top, bottom, icon, 54), label, click);
    }

    private View appCell(ResolveInfo info, Set<String> flagged) {
        String pkg = info.activityInfo.packageName;
        FrameLayout face = new FrameLayout(activity);
        ImageView icon = new ImageView(activity);
        StageIcons.into(icon, pkg);
        face.addView(icon, new LayoutParams(dp(50), dp(50), Gravity.CENTER));
        if (flagged.contains(pkg)) {
            View mark = StageViews.dot(activity, StageViews.WARN, 13);
            ((GradientDrawable) mark.getBackground()).setStroke(dp(2), 0xFF1B2240);
            face.addView(mark, new LayoutParams(dp(13), dp(13), Gravity.TOP | Gravity.END));
        }
        face.setLayoutParams(new LayoutParams(dp(54), dp(54)));
        View cell = cell(face, apps.label(info), () -> host.launchApp(info));
        cell.setOnLongClickListener(v -> {
            host.appMenu(info);
            return true;
        });
        return cell;
    }

    private View cell(View face, CharSequence label, Runnable click) {
        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.addView(face, new LinearLayout.LayoutParams(dp(54), dp(54)));
        TextView name = StageViews.line(activity, label, 11.5f, 0xF0FFFFFF, 600);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(2), dp(6), dp(2), dp(2));
        cell.addView(name, new LinearLayout.LayoutParams(StageViews.MATCH, StageViews.WRAP));
        cell.setBackground(StageViews.pressable(activity, 0, 0, 14));
        cell.setOnClickListener(v -> click.run());
        return cell;
    }

    private int dp(float v) {
        return StageViews.dp(getContext(), v);
    }
}
