package com.plainphone.app;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Search from the keyboard: files, text inside documents and contacts (Device), notes and to-dos
 * (Notes), and the web. The query is typed in the keyboard's compose bar; a tap on a result inserts
 * it into the app's field.
 */
final class SearchPanel extends LinearLayout {

    /** How many results the strip above the keys shows at once while typing; more scroll. */
    static final float LIVE_ROWS = 2.5f;   // the half row shows there is more to scroll to
    private static final int ROW_DP = 46;

    private static final KeyboardSearch.Scope[] SCOPES = KeyboardSearch.Scope.values();
    private static final String[] NAMES = {"All", "Device", "Notes", "Web"};

    private final KeyboardRoot.Host host;
    private final ComposeSession.Starter composer;
    private final Runnable endCompose;
    private final LinearLayout pinBox;
    private final TextView pinTitle, pinDots;
    private Lock pinFor;
    private Runnable pinThen;
    private final StringBuilder pin = new StringBuilder();
    private int pinFails;
    private long pinBlockedUntil;
    private final KeyboardSearch engine = new KeyboardSearch();
    private final TextView queryBar;
    private final LinearLayout chips;
    private final LinearLayout list;
    private final ScrollView scroll;
    private final TextView off;
    private final LinearLayout strip;
    private final ScrollView stripScroll;

    private KeyboardSearch.Scope scope = KeyboardSearch.Scope.ALL;
    private String query = "";
    private List<KbHit> hits = new ArrayList<>();
    private boolean indexing, secure, noLearning;
    /** Typing in the compose bar shows the strip above the keys; otherwise the panel's list is what shows. */
    private boolean typing, listFresh, stripFresh;
    private final Runnable rerun = this::run;

    SearchPanel(Context ctx, KeyboardRoot.Host host, ComposeSession.Starter composer, Runnable endCompose) {
        super(ctx);
        this.host = host;
        this.composer = composer;
        this.endCompose = endCompose;
        setOrientation(VERTICAL);

        queryBar = new TextView(ctx);
        queryBar.setTextSize(13);
        queryBar.setTypeface(PanelKit.font(ctx));
        queryBar.setSingleLine(true);
        queryBar.setEllipsize(android.text.TextUtils.TruncateAt.END);
        queryBar.setGravity(Gravity.CENTER_VERTICAL);
        queryBar.setMinHeight(PanelKit.dp(ctx, 36));
        queryBar.setPadding(PanelKit.dp(ctx, 12), 0, PanelKit.dp(ctx, 12), 0);
        queryBar.setBackground(UiKit.rounded(ctx, PanelKit.KEY, PanelKit.LINE, 1f, 9));
        queryBar.setOnClickListener(v -> composer.start(session, query));
        LayoutParams qLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qLp.bottomMargin = PanelKit.dp(ctx, 4);
        addView(queryBar, qLp);

        chips = new LinearLayout(ctx);
        LayoutParams cLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = PanelKit.dp(ctx, 4);
        addView(chips, cLp);

        scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(ctx);
        list.setOrientation(VERTICAL);
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        pinBox = new LinearLayout(ctx);
        pinBox.setOrientation(VERTICAL);
        pinBox.setVisibility(GONE);
        pinTitle = new TextView(ctx);
        pinTitle.setTextSize(12);
        pinTitle.setGravity(Gravity.CENTER);
        pinTitle.setTextColor(PanelKit.DIM);
        pinTitle.setTypeface(PanelKit.font(ctx));
        pinBox.addView(pinTitle, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pinDots = new TextView(ctx);
        pinDots.setTextSize(20);
        pinDots.setGravity(Gravity.CENTER);
        pinDots.setTextColor(android.graphics.Color.WHITE);
        pinDots.setTypeface(PanelKit.font(ctx));
        pinDots.setPadding(0, PanelKit.dp(ctx, 4), 0, PanelKit.dp(ctx, 4));
        pinBox.addView(pinDots, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        String[][] pad = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"x", "0", "ok"}};
        for (String[] keys : pad) {
            LinearLayout r = new LinearLayout(ctx);
            for (String k : keys) {
                TextView key = PanelKit.chip(ctx, k.equals("x") ? "\u2190" : k.equals("ok") ? "OK" : k, k.equals("ok"), v -> pinKey(k));
                key.setTextSize(16);
                key.setGravity(Gravity.CENTER);
                LayoutParams kp = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                kp.setMargins(PanelKit.dp(ctx, 3), PanelKit.dp(ctx, 3), PanelKit.dp(ctx, 3), PanelKit.dp(ctx, 3));
                r.addView(key, kp);
            }
            pinBox.addView(r, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        addView(pinBox, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        off = new TextView(ctx);
        off.setText("Search is off in password fields");
        off.setTextSize(12);
        off.setGravity(Gravity.CENTER);
        off.setTextColor(PanelKit.DIM);
        off.setTypeface(PanelKit.font(ctx));
        off.setVisibility(GONE);
        addView(off, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        strip = new LinearLayout(ctx);
        strip.setOrientation(VERTICAL);
        strip.setPadding(PanelKit.dp(ctx, 6), 0, PanelKit.dp(ctx, 6), 0);
        stripScroll = new ScrollView(ctx);   // always LIVE_ROWS tall, so the keyboard does not change height while typing
        stripScroll.setVerticalScrollBarEnabled(false);
        stripScroll.addView(strip, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        stripScroll.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(PanelKit.dp(ctx, ROW_DP) * LIVE_ROWS)));
        growOnScroll(scroll, list, false);
        growOnScroll(stripScroll, strip, true);
    }

    /** The kind of field the keyboard is in; search does nothing in a password field. */
    void setField(boolean secure, boolean noLearning) {
        this.secure = secure;
        this.noLearning = noLearning;
    }

    /** Called each time the panel is shown: a fresh, empty search on the scope used last. */
    void refresh() {
        Context ctx = getContext();
        query = "";
        hits = new ArrayList<>();
        typing = false;
        scope = lastScope(ctx);
        hidePin();
        boolean blocked = secure;
        queryBar.setVisibility(blocked ? GONE : VISIBLE);
        chips.setVisibility(blocked ? GONE : VISIBLE);
        scroll.setVisibility(blocked ? GONE : VISIBLE);
        off.setVisibility(blocked ? VISIBLE : GONE);
        if (blocked) return;
        drawQuery();
        drawChips();
        run();
    }

    void release() {
        hidePin();
        engine.cancel();
        removeCallbacks(rerun);
    }

    boolean canGoBack() {
        return pinFor != null || (!query.isEmpty() && !secure);
    }

    void goBack() {
        if (pinFor != null) {
            hidePin();
            return;
        }
        query = "";
        drawQuery();
        run();
    }

    // --------------------------------------------------------------- scopes

    private static boolean enabled(Context ctx, KeyboardSearch.Scope s) {
        switch (s) {
            case ALL: return (Config.isKbSearchDevice(ctx) ? 1 : 0) + (Config.isKbSearchNotes(ctx) ? 1 : 0)
                    + (Config.isKbSearchWeb(ctx) ? 1 : 0) >= 2;
            case DEVICE: return Config.isKbSearchDevice(ctx);
            case NOTES: return Config.isKbSearchNotes(ctx);
            default: return Config.isKbSearchWeb(ctx);
        }
    }

    private static KeyboardSearch.Scope lastScope(Context ctx) {
        String saved = Config.getKbSearchScope(ctx);
        KeyboardSearch.Scope first = null;
        for (KeyboardSearch.Scope s : SCOPES) {
            if (!enabled(ctx, s)) continue;
            if (first == null) first = s;
            if (s.name().equalsIgnoreCase(saved)) return s;
        }
        return first == null ? KeyboardSearch.Scope.DEVICE : first;
    }

    private void drawChips() {
        Context ctx = getContext();
        chips.removeAllViews();
        for (KeyboardSearch.Scope s : SCOPES) {
            if (!enabled(ctx, s)) continue;
            boolean on = s == scope;
            String label = NAMES[s.ordinal()];
            if (on && !query.isEmpty()) {
                int n = 0;
                for (KbHit h : hits) if (counted(h)) n++;
                if (n > 0) label += " " + n;
            }
            TextView chip = PanelKit.chipSmall(ctx, label, on, v -> {
                scope = s;
                Config.setKbSearchLastScope(ctx, s.name().toLowerCase());
                hits = new ArrayList<>();
                drawChips();
                run();
            });
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = PanelKit.dp(ctx, 4);
            chips.addView(chip, lp);
        }
    }

    private static boolean counted(KbHit h) {
        return h.kind != KbHit.Kind.PERMISSION && h.kind != KbHit.Kind.LOCKED && h.kind != KbHit.Kind.HINT;
    }

    // -------------------------------------------------------------- compose

    private final ComposeSession session = new ComposeSession() {
        @Override
        public String hint() {
            return "Search apps, files, notes, web";
        }

        @Override
        public void onChange(String text) {
            typing = true;
            if (text.equals(query) && !hits.isEmpty()) {
                if (!stripFresh) render();     // typing has just begun: the strip has not been drawn yet
                return;
            }
            query = text;
            drawQuery();
            run();
        }

        @Override
        public void onDone(String text) {
            typing = false;
            query = text;
            drawQuery();
            drawChips();
            render();
        }

        @Override
        public View strip() {
            return stripScroll;
        }
    };

    private void drawQuery() {
        if (query.isEmpty()) {
            queryBar.setText("Search apps, files, notes, web");
            queryBar.setTextColor(PanelKit.DIM);
        } else {
            queryBar.setText(query);
            queryBar.setTextColor(android.graphics.Color.WHITE);
        }
    }

    // -------------------------------------------------------------- results

    private void run() {
        removeCallbacks(rerun);
        if (secure) return;
        final String asked = query;
        engine.search(getContext(), scope, asked, (found, building, partial) -> {
            if (!asked.equals(query)) return;
            hits = found;
            indexing = building;
            if (!typing) drawChips();      // the chips are hidden while typing; Done draws them
            render();
            if (building && !partial) postDelayed(rerun, 1500);
        });
    }

    /**
     * Draws the results where they are being looked at: the strip while typing, the list otherwise.
     * Drawing both for every result set doubled the views made on each key.
     */
    /** What the last drawing showed, so that the same answer arriving twice is not drawn twice. */
    private String drawnKey = "";

    private String keyOf() {
        StringBuilder k = new StringBuilder(typing ? "s|" : "l|").append(scope).append(query).append('|').append(indexing);
        for (KbHit h : hits) k.append('|').append(h.kind).append(h.title).append('/').append(h.subtitle);
        return k.toString();
    }

    private void render() {
        String key = keyOf();
        if (key.equals(drawnKey) && (typing ? stripFresh : listFresh)) return;
        drawnKey = key;
        listFresh = false;
        stripFresh = false;
        if (typing) renderStrip();
        else renderList();
    }

    /**
     * Rows are made a few at a time, the first batch at once and the rest as the list is scrolled toward
     * them. Making all of 20 to 30 rows took 55 to 150 ms on the thread that draws the keys, right after
     * the first letters of a search, which match the most.
     */
    private static final int FIRST_STRIP = 4, FIRST_LIST = 10, MORE = 6;
    private List<Object> listItems = new ArrayList<>();   // a section name (String) or a KbHit
    private List<KbHit> stripItems = new ArrayList<>();
    private int listShown, stripShown;
    private TextMatch.Query shownQuery = TextMatch.prepare("");

    private void renderList() {
        Context ctx = getContext();
        list.removeAllViews();
        shownQuery = TextMatch.prepare(query);
        listItems = new ArrayList<>();
        String lastSection = null;
        for (KbHit h : hits) {
            if (h.section != null && !h.section.equals(lastSection)) {
                listItems.add(h.section);
                lastSection = h.section;
            }
            listItems.add(h);
        }
        listShown = 0;
        if (listItems.isEmpty()) list.addView(note(ctx, emptyText()));
        else addListItems(FIRST_LIST);
        listFresh = true;
    }

    private void addListItems(int n) {
        Context ctx = getContext();
        for (int k = 0; k < n && listShown < listItems.size(); k++, listShown++) {
            Object item = listItems.get(listShown);
            if (item instanceof String) {
                TextView label = PanelKit.caption(ctx, (String) item);
                label.setPadding(PanelKit.dp(ctx, 4), PanelKit.dp(ctx, 6), 0, PanelKit.dp(ctx, 2));
                list.addView(label);
            } else {
                int at = 0;
                for (int i = 0; i < listShown; i++) if (listItems.get(i) instanceof KbHit) at++;
                list.addView(rowFor(listRowViews, at, (KbHit) item, shownQuery));
            }
        }
    }

    private void renderStrip() {
        Context ctx = getContext();
        strip.removeAllViews();
        shownQuery = TextMatch.prepare(query);
        stripItems = new ArrayList<>();
        for (KbHit h : hits) if (counted(h)) stripItems.add(h);
        stripShown = 0;
        if (stripItems.isEmpty()) {
            strip.addView(note(ctx, query.isEmpty() ? emptyText() : indexing ? "Indexing files..." : "Nothing found"));
        } else {
            addStripItems(FIRST_STRIP);
        }
        stripScroll.scrollTo(0, 0);
        stripFresh = true;
    }

    private void addStripItems(int n) {
        Context ctx = getContext();
        for (int k = 0; k < n && stripShown < stripItems.size(); k++, stripShown++) {
            strip.addView(rowFor(stripRowViews, stripShown, stripItems.get(stripShown), shownQuery));
        }
    }

    /** Makes more rows when the view is scrolled to within two rows of the last one made. */
    private void growOnScroll(ScrollView view, LinearLayout content, boolean isStrip) {
        view.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            boolean more = isStrip ? stripShown < stripItems.size() : listShown < listItems.size();
            if (!more || y + v.getHeight() < content.getHeight() - PanelKit.dp(getContext(), ROW_DP * 2)) return;
            if (isStrip) addStripItems(MORE);
            else addListItems(MORE);
        });
    }

    private String emptyText() {
        if (query.isEmpty()) {
            switch (scope) {
                case ALL: return "Type to search apps, commands, notes, files and contacts";
                case DEVICE: return "Type to search files, text inside documents and contacts";
                case NOTES: return "Type to search notes and to-dos";
                default: return "Type to search the web";
            }
        }
        return indexing ? "Indexing files..." : "Nothing found";
    }

    private TextView note(Context ctx, String text) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(12);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(PanelKit.DIM);
        t.setTypeface(PanelKit.font(ctx));
        t.setPadding(PanelKit.dp(ctx, 12), PanelKit.dp(ctx, 14), PanelKit.dp(ctx, 12), PanelKit.dp(ctx, 14));
        return t;
    }

    private static int iconFor(KbHit h) {
        if (h.kind == KbHit.Kind.RESULT && h.from != null) {
            switch (h.from) {
                case APP: return KeyIcons.BOX;
                case ACTION: return KeyIcons.ENTER;
                case PLAIN: return KeyIcons.SLIDERS;
                case SYSTEM: return KeyIcons.GEAR;
                case RECORDING: return KeyIcons.CLOCK;
                default: return KeyIcons.SEARCH;
            }
        }
        return iconFor(h.kind);
    }

    private static int iconFor(KbHit.Kind kind) {
        switch (kind) {
            case FILE: return KeyIcons.FILE;
            case CONTENT: return KeyIcons.LINES;
            case CONTACT: return KeyIcons.PEOPLE;
            case PLUGIN: return KeyIcons.SLIDERS;
            case NOTE: return KeyIcons.NOTE;
            case TODO: return KeyIcons.CHECKLIST;
            case RECENT: return KeyIcons.CLOCK;
            case LOCKED: return KeyIcons.PIN;
            case PERMISSION: return KeyIcons.GEAR;
            default: return KeyIcons.GLOBE;
        }
    }

    /** One row of results. Made once and filled in again for each result, since making a row is what cost most. */
    private final class RowView extends LinearLayout {
        private KbHit hit;
        private final PanelKit.IconView icon;
        private final TextView title, sub;
        private final View slash, clip, arrow;

        RowView(Context ctx) {
            super(ctx);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(PanelKit.dp(ctx, 6), PanelKit.dp(ctx, 3), PanelKit.dp(ctx, 2), PanelKit.dp(ctx, 3));
            setMinimumHeight(PanelKit.dp(ctx, ROW_DP));
            setBackground(UiKit.pressable(ctx, 0x00000000, PanelKit.DOWN, 0x00000000, 0f, 9));
            setOnClickListener(v -> tap(hit));

            icon = new PanelKit.IconView(ctx, KeyIcons.GLOBE);
            icon.setIconScale(0.4f);
            addView(icon, new LayoutParams(PanelKit.dp(ctx, 28), PanelKit.dp(ctx, 28)));

            LinearLayout text = new LinearLayout(ctx);
            text.setOrientation(VERTICAL);
            text.setPadding(PanelKit.dp(ctx, 6), 0, PanelKit.dp(ctx, 4), 0);
            title = new TextView(ctx);
            title.setTextSize(13);
            title.setTextColor(PanelKit.FG);
            title.setTypeface(PanelKit.font(ctx));
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            text.addView(title);
            sub = new TextView(ctx);
            sub.setTextSize(10.5f);
            sub.setTextColor(PanelKit.DIM);
            sub.setTypeface(PanelKit.font(ctx));
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            text.addView(sub);
            addView(text, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            slash = PanelKit.chipSmall(ctx, "/", false, v -> host.insertText(hit.file.getAbsolutePath()));
            addView(slash, buttonLp(ctx));
            clip = button(ctx, KeyIcons.PAPERCLIP, v -> host.attachFile(hit.file));
            addView(clip, buttonLp(ctx));
            arrow = button(ctx, KeyIcons.RIGHT, v -> openHit(hit));
            addView(arrow, buttonLp(ctx));
        }

        RowView bind(KbHit h, TextMatch.Query q) {
            hit = h;
            icon.setKind(iconFor(h));
            title.setText(q.empty ? h.title : Highlight.apply(h.title, q));
            boolean hasSub = h.subtitle != null && !h.subtitle.isEmpty();
            sub.setVisibility(hasSub ? VISIBLE : GONE);
            if (hasSub) sub.setText(q.empty ? h.subtitle : Highlight.apply(h.subtitle, q));
            boolean file = h.file != null;
            slash.setVisibility(file ? VISIBLE : GONE);
            clip.setVisibility(file ? VISIBLE : GONE);
            arrow.setVisibility(file || h.open != null ? VISIBLE : GONE);
            return this;
        }
    }

    private final List<RowView> stripRowViews = new ArrayList<>(), listRowViews = new ArrayList<>();

    private RowView rowFor(List<RowView> pool, int at, KbHit h, TextMatch.Query q) {
        while (pool.size() <= at) pool.add(new RowView(getContext()));
        return pool.get(at).bind(h, q);
    }

    private static LayoutParams buttonLp(Context ctx) {
        LayoutParams lp = new LayoutParams(PanelKit.dp(ctx, 30), PanelKit.dp(ctx, 30));
        lp.leftMargin = PanelKit.dp(ctx, 2);
        return lp;
    }

    private static View button(Context ctx, int kind, View.OnClickListener click) {
        PanelKit.IconView b = new PanelKit.IconView(ctx, kind);
        b.setBackground(UiKit.pressable(ctx, PanelKit.KEY, PanelKit.DOWN, PanelKit.LINE, 1f, 9));
        b.setOnClickListener(click);
        return b;
    }

    // -------------------------------------------------------------- actions

    private void tap(KbHit h) {
        if (h.kind == KbHit.Kind.LOCKED && h.lock != null) {
            showPin(h.lock, this::run);
        } else if (h.kind == KbHit.Kind.PLUGIN && h.lock != null) {
            showPin(h.lock, () -> host.openHit(h));
        } else if (h.kind == KbHit.Kind.PERMISSION) {
            host.requestAccess(h.access);
        } else if (h.insert != null) {
            host.insertText(h.insert);
        } else {
            openHit(h);
        }
    }

    // ------------------------------------------------------------- unlock from the keyboard

    /** Ask for the PIN of a locked section on the keyboard's own pad, so it never reaches the app's field. */
    private void showPin(Lock lock, Runnable then) {
        endCompose.run();                       // leave the typing view; the pad takes the panel
        pinFor = lock;
        pinThen = then;
        pin.setLength(0);
        pinTitle.setText(lock.frictionLabel + " (Back to cancel)");
        drawPin();
        queryBar.setVisibility(GONE);
        chips.setVisibility(GONE);
        scroll.setVisibility(GONE);
        pinBox.setVisibility(VISIBLE);
    }

    private void hidePin() {
        pinFor = null;
        pinThen = null;
        pin.setLength(0);
        pinBox.setVisibility(GONE);
        if (secure) return;
        queryBar.setVisibility(VISIBLE);
        chips.setVisibility(VISIBLE);
        scroll.setVisibility(VISIBLE);
    }

    private void drawPin() {
        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < pin.length(); i++) dots.append("\u25CF ");
        pinDots.setText(pin.length() == 0 ? "\u2013" : dots.toString().trim());
    }

    private void pinKey(String k) {
        if (pinFor == null) return;
        if (System.currentTimeMillis() < pinBlockedUntil) return;
        if (k.equals("x")) {
            if (pin.length() > 0) pin.setLength(pin.length() - 1);
        } else if (k.equals("ok")) {
            submitPin();
            return;
        } else if (pin.length() < 8) {
            pin.append(k);
        }
        drawPin();
    }

    private void submitPin() {
        Context ctx = getContext();
        Lock lock = pinFor;
        if (lock == null || pin.length() < 4) return;
        if (Config.checkPin(ctx, lock.area, pin.toString())) {
            pinFails = 0;
            lock.keepUnlocked(ctx);
            Runnable then = pinThen;
            hidePin();
            if (then != null) then.run();       // reopen the results, or open the plugin
            return;
        }
        pin.setLength(0);
        if (++pinFails >= 5) {                  // slow down guessing on a pad anyone holding the phone can reach
            pinFails = 0;
            pinBlockedUntil = System.currentTimeMillis() + 30_000L;
            pinTitle.setText("Too many tries. Wait 30 s");
            pinDots.setText("\u2013");
        } else {
            pinTitle.setText("Wrong PIN. " + lock.frictionLabel);
            drawPin();
        }
    }

    private void openHit(KbHit h) {
        if (h.kind == KbHit.Kind.WEB && !secure && !noLearning && !query.trim().isEmpty()) {
            KeyboardSearch.saveRecent(getContext(), query);
        }
        host.openHit(h);
    }
}
