package com.plainphone.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.ResolveInfo;
import android.text.Editable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Search everything, over the workspace. The phone-wide sources come from {@link SearchEngine};
 * computers, windows and map places are added here because only Stage can open them.
 */
@SuppressLint("ViewConstructor")
final class StageSearch extends FrameLayout implements SearchEngine.Host {

    interface Host {
        void openWindow(StageKind kind);
        void openOnComputer(StageKind kind, String hostId);
        void showPlace(Place place);
        void openSettings();
        void launchApp(ResolveInfo info);
        void resultMenu(String heading, List<ResultActions.Option> options);
        void closeOverlay();
    }

    private enum Filter {
        ALL("All"), APPS("Apps"), NOTES("Notes"), FILES("Files"), PEOPLE("People"),
        PLACES("Places"), SETTINGS("Settings"), DEV("Dev");

        final String label;

        Filter(String label) {
            this.label = label;
        }

        boolean shows(SearchResult.Kind kind) {
            switch (this) {
                case ALL: return true;
                case APPS: return kind == SearchResult.Kind.APP;
                case NOTES: return kind == SearchResult.Kind.NOTE || kind == SearchResult.Kind.TODO
                        || kind == SearchResult.Kind.RECORDING;
                case FILES: return kind == SearchResult.Kind.FILE || kind == SearchResult.Kind.CONTENT
                        || kind == SearchResult.Kind.VAULT;
                case PEOPLE: return kind == SearchResult.Kind.CONTACT;
                case SETTINGS: return kind == SearchResult.Kind.PLAIN || kind == SearchResult.Kind.SYSTEM;
                case DEV: return kind == SearchResult.Kind.DEV || kind == SearchResult.Kind.WORKSPACE;
                default: return false;
            }
        }
    }

    /** One line of the result list. */
    private static final class Row {
        final SearchResult result;
        /** The tile; null for an app, which shows its own icon. */
        final StageKind kind;
        final String icon;
        final int top;
        final int bottom;

        Row(SearchResult result, String icon, int top, int bottom) {
            this.result = result;
            this.kind = null;
            this.icon = icon;
            this.top = top;
            this.bottom = bottom;
        }
    }

    /** What is still to be drawn: a section name or a Row. The first rows are drawn at once, the rest a few per frame. */
    private final List<Object> pending = new ArrayList<>();
    private static final int FIRST_ITEMS = 9, MORE_ITEMS = 8;
    private final Runnable drainer = () -> drain(MORE_ITEMS);
    private boolean renderQueued;
    private long renderedAt;
    private final Runnable renderLater = () -> {
        renderQueued = false;
        if (!this.closed) render();
    };
    private Filter chipsFor;
    /** Places are searched off the main thread: there are many thousands of them. */
    private final java.util.concurrent.ExecutorService placePool = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "stage-places");
        t.setDaemon(true);
        return t;
    });
    private String placesKey = "";
    private List<Row> placesRows = new ArrayList<>();
    private int placesToken;

    private final Activity activity;
    private final AppRepository apps;
    private final Host host;
    private final SearchEngine engine;
    private final EditText input;
    private final FlowLayout chips;
    private final ScrollView scroll;
    private final LinearLayout results;
    private Filter filter = Filter.ALL;
    private SearchResult first;
    private boolean closed;

    StageSearch(Activity activity, AppRepository apps, Host host) {
        super(activity);
        this.activity = activity;
        this.apps = apps;
        this.host = host;
        this.engine = new SearchEngine(this);
        setBackgroundColor(0x8C080C1C);
        setOnClickListener(v -> host.closeOverlay());

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setBackground(StageUi.glass(activity, 0xF21C2238, 0x38FFFFFF, 22));
        card.setPadding(dp(10), dp(6), dp(10), dp(8));
        LayoutParams cp = new LayoutParams(StageViews.MATCH, StageViews.MATCH);
        cp.setMargins(dp(10), dp(44), dp(10), dp(10));
        addView(card, cp);

        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(8), 0, 0, 0);
        line.addView(StageViews.icon(activity, StageIcon.SEARCH, 0xFFFFFFFF, 2f, 19),
                new LinearLayout.LayoutParams(dp(19), dp(19)));
        input = new EditText(activity);
        input.setBackground(null);
        input.setSingleLine(true);
        input.setHint("Search everything");
        input.setHintTextColor(0x80FFFFFF);
        input.setTextColor(0xFFFFFFFF);
        input.setTextSize(18);
        input.setTypeface(StageUi.font(activity, 600));
        input.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setOnEditorActionListener((v, action, event) -> {
            if (first != null && !first.guarded) activate(first);
            return true;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                engine.setQuery(s.toString());
                // Keys that arrive faster than a result set can be drawn (holding backspace) share one drawing.
                if (android.os.SystemClock.uptimeMillis() - renderedAt >= 60) render();
                else queueRender();
                scroll.scrollTo(0, 0);
                if (!Lock.SEARCH.gateActive(activity)) engine.scheduleDeviceSearch();
            }
        });
        line.addView(input, new LinearLayout.LayoutParams(0, StageViews.MATCH, 1f));
        line.addView(StageViews.iconButton(activity, StageIcon.CLOSE, 0xB3FFFFFF, 14, "Close search",
                host::closeOverlay), new LinearLayout.LayoutParams(dp(42), StageViews.MATCH));
        card.addView(line, new LinearLayout.LayoutParams(StageViews.MATCH, dp(48)));
        card.addView(rule());

        chips = new FlowLayout(activity, dp(6), dp(6));
        chips.setPadding(dp(2), dp(9), 0, dp(4));
        card.addView(chips);

        scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        results = new LinearLayout(activity);
        results.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(results);
        card.addView(scroll, new LinearLayout.LayoutParams(StageViews.MATCH, 0, 1f));

        render();
        input.post(() -> {
            input.requestFocus();
            InputMethodManager ime = (InputMethodManager) activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
            if (ime != null) ime.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    void close() {
        closed = true;
        engine.close();
        placePool.shutdownNow();
        removeCallbacks(renderLater);
        results.removeCallbacks(drainer);
    }

    private void queueRender() {
        if (closed || renderQueued) return;
        renderQueued = true;
        postOnAnimation(renderLater);
    }

    /** A permission prompt was answered: ask the device sources again. */
    void permissionsChanged() {
        engine.invalidate();
        render();
        engine.scheduleDeviceSearch();
    }

    // --- SearchEngine.Host ----------------------------------------------------

    @Override public Context context() { return activity; }

    @Override public List<SearchResult> appResults(TextMatch.Query query) {
        return apps.results(query, host::launchApp);
    }

    @Override public void refresh() { queueRender(); }

    @Override public void onDeviceResults() { queueRender(); }

    // --- drawing --------------------------------------------------------------

    void render() {
        renderedAt = android.os.SystemClock.uptimeMillis();
        results.removeCallbacks(drainer);
        pending.clear();
        renderChips();
        results.removeAllViews();
        first = null;
        if (Lock.SEARCH.gateActive(activity)) {
            pending.add(new Row(new SearchResult(SearchResult.Kind.PLAIN, "Search is locked", "Tap to unlock", 0,
                    () -> activity.startActivity(Lock.SEARCH.pinGate(activity))),
                    StageIcon.LOCK, 0xFF6D5EF5, 0xFF3B2DB8));
            drain(FIRST_ITEMS);
            return;
        }
        if (Lock.SEARCH.isLocked(activity)) Lock.SEARCH.keepUnlocked(activity);
        if (engine.key().isEmpty()) renderSuggestions();
        else renderMatches();
        drain(FIRST_ITEMS);
    }

    /** Draws up to {@code n} of what is waiting, and the rest on the next frames. */
    private void drain(int n) {
        for (int k = 0; k < n && !pending.isEmpty(); k++) {
            Object item = pending.remove(0);
            if (item instanceof String) {
                TextView h = StageViews.line(activity, (String) item, 12, 0x8CFFFFFF, 700);
                h.setPadding(dp(9), dp(11), dp(9), dp(5));
                results.addView(h);
            } else {
                add((Row) item);
            }
        }
        if (!pending.isEmpty()) results.postOnAnimation(drainer);
    }

    private void renderChips() {
        if (chipsFor == filter && chips.getChildCount() > 0) return;
        chipsFor = filter;
        chips.removeAllViews();
        for (Filter f : Filter.values()) {
            boolean on = f == filter;
            TextView chip = StageViews.text(activity, f.label, 12, 0xFFFFFFFF, 700);
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            chip.setBackground(StageViews.pressable(activity, on ? StageUi.VIOLET : 0,
                    on ? StageUi.VIOLET : 0x47FFFFFF, 14));
            chip.setOnClickListener(v -> {
                filter = f;
                render();
                scroll.scrollTo(0, 0);
            });
            chips.addView(chip);
        }
    }

    private void renderSuggestions() {
        List<Row> rows = new ArrayList<>();
        if (filter == Filter.ALL || filter == Filter.SETTINGS) {
            rows.add(new Row(new SearchResult(SearchResult.Kind.PLAIN, "Plain settings",
                    "Home style, computers, apps", 0, host::openSettings), StageIcon.LAYOUT, 0xFF8A94A6, 0xFF4B5565));
        }
        if (filter == Filter.ALL || filter == Filter.DEV) {
            for (DevHost h : DevHost.all(activity)) {
                rows.add(computerRow(h, StageKind.SHELL));
                rows.add(computerRow(h, StageKind.SCREEN));
            }
        }
        if (filter == Filter.ALL || filter == Filter.PLACES) {
            rows.add(windowRow(StageKind.MAP, "Map, compass, offline areas"));
        }
        section("Suggested", rows);
        if ((filter == Filter.ALL || filter == Filter.APPS) && !Lock.APPS.gateActive(activity)) {
            List<Row> recent = new ArrayList<>();
            for (String pkg : StageStore.recents(activity)) {
                for (ResolveInfo info : apps.all()) {
                    if (!info.activityInfo.packageName.equals(pkg) || recent.size() >= 4) continue;
                    recent.add(new Row(new SearchResult(SearchResult.Kind.APP, apps.label(info).toString(), "App", 0,
                            () -> host.launchApp(info), info), null, 0, 0));
                }
            }
            section("Recent apps", recent);
        }
        if (pending.isEmpty()) note("Type to search");
    }

    private void renderMatches() {
        List<Row> prompts = new ArrayList<>();
        for (Map.Entry<SearchResult.Kind, List<SearchResult>> group : engine.search().entrySet()) {
            List<Row> rows = new ArrayList<>();
            for (SearchResult r : group.getValue()) {
                // "Best match" mixes kinds, so filter on the row's own.
                if (!filter.shows(r.kind)) continue;
                // Offers of more access are not matches: they go to the end.
                if (r.prompt) prompts.add(row(r));
                else rows.add(row(r));
            }
            section(group.getKey().header, rows);
        }
        addDevMatches();
        addPlaces();
        section("Search more", prompts);
        if (pending.isEmpty()) note("Nothing found");
    }

    private void addDevMatches() {
        if (filter != Filter.ALL && filter != Filter.DEV) return;
        TextMatch.Query query = engine.query();
        if (query.empty) return;
        List<Row> rows = new ArrayList<>();
        for (DevHost h : DevHost.all(activity)) {
            for (StageKind k : new StageKind[]{StageKind.SHELL, StageKind.SCREEN, StageKind.PERF}) {
                if (TextMatch.score(k.label + " " + h.label, query) != TextMatch.NO_MATCH
                        || TextMatch.score(h.label, query) != TextMatch.NO_MATCH) {
                    rows.add(computerRow(h, k));
                }
            }
        }
        section("Computers", rows);
        List<Row> windows = new ArrayList<>();
        for (StageKind k : StageKind.values()) {
            if (!k.needsHost() && TextMatch.score(k.label, query) != TextMatch.NO_MATCH) {
                windows.add(windowRow(k, "Window"));
            }
        }
        section("Windows", windows);
    }

    private void addPlaces() {
        if (filter != Filter.ALL && filter != Filter.PLACES) return;
        TextMatch.Query query = engine.query();
        // Two letters match thousands of place names and say nothing: wait for a third.
        if (query.empty || engine.key().length() < 3) return;
        if (!PlaceIndex.isLoaded()) {
            List<MapArea> areas = MapAreas.all(activity);
            if (!areas.isEmpty()) PlaceIndex.ensureLoaded(activity, areas, () -> {
                if (!this.closed) render();
            });
            return;
        }
        String key = engine.key() + "|" + filter;
        if (key.equals(placesKey)) {
            section("Places", placesRows);
            return;
        }
        int token = ++placesToken;
        int limit = filter == Filter.PLACES ? 25 : 4;
        if (closed) return;
        placePool.execute(() -> {
            if (token != placesToken) return;       // the words changed again while this waited
            List<Place> found = PlaceIndex.search(query, limit);
            post(() -> {
                if (closed || token != placesToken) return;
                List<Row> rows = new ArrayList<>();
                for (Place place : found) {
                    rows.add(new Row(new SearchResult(SearchResult.Kind.WORKSPACE, place.name,
                            place.kind.isEmpty() ? "Place on the map" : place.kind.replace('_', ' '), 0,
                            () -> host.showPlace(place)), StageKind.MAP.icon, StageKind.MAP.top, StageKind.MAP.bottom));
                }
                placesRows = rows;
                placesKey = key;
                if (!rows.isEmpty()) render();      // something to add; nothing to redraw otherwise
            });
        });
    }

    private Row computerRow(DevHost h, StageKind kind) {
        String title = kind == StageKind.SHELL ? "Shell on " + h.label
                : kind == StageKind.SCREEN ? "Screen of " + h.label : "Processes on " + h.label;
        return new Row(new SearchResult(SearchResult.Kind.DEV, title, h.address(), 0,
                () -> host.openOnComputer(kind, h.id)), kind.icon, kind.top, kind.bottom);
    }

    private Row windowRow(StageKind kind, String detail) {
        return new Row(new SearchResult(SearchResult.Kind.WORKSPACE, kind.label, detail, 0,
                () -> host.openWindow(kind)), kind.icon, kind.top, kind.bottom);
    }

    private static Row row(SearchResult r) {
        switch (r.kind) {
            case APP:
                return r.payload instanceof ResolveInfo ? new Row(r, null, 0, 0)
                        : new Row(r, StageIcon.GRID, 0xFF8A94A6, 0xFF4B5565);
            case NOTE: return of(r, StageKind.NOTES);
            case TODO: return of(r, StageKind.TODO);
            case RECORDING: return of(r, StageKind.RECORDER);
            case VAULT: return of(r, StageKind.VAULT);
            case DEV: return of(r, StageKind.SHELL);
            case WEB: return of(r, StageKind.WEB);
            case FILE:
            case CONTENT: return new Row(r, StageIcon.FILE, 0xFFFFD25A, 0xFFF0A100);
            case CONTACT: return new Row(r, StageIcon.CHIP, 0xFF9AA7C7, 0xFF5B6A9A);
            case PLAIN:
            case SYSTEM: return new Row(r, StageIcon.LAYOUT, 0xFF8A94A6, 0xFF4B5565);
            default: return new Row(r, StageIcon.COMMAND, 0xFF2B3440, 0xFF0F141B);
        }
    }

    private static Row of(SearchResult r, StageKind kind) {
        return new Row(r, kind.icon, kind.top, kind.bottom);
    }

    private void section(String heading, List<Row> rows) {
        if (rows.isEmpty()) return;
        pending.add(heading);
        pending.addAll(rows);
    }

    private void add(Row row) {
        SearchResult r = row.result;
        boolean lead = first == null;
        if (lead) first = r;

        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(48));
        line.setPadding(dp(9), dp(6), dp(9), dp(6));
        line.setBackground(StageViews.pressable(activity,
                lead && !engine.key().isEmpty() ? 0x8C6D5EF5 : 0, 0, 13));

        if (row.icon == null) {
            ImageView icon = new ImageView(activity);
            StageIcons.into(icon, ((ResolveInfo) r.payload).activityInfo.packageName);
            line.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
        } else {
            line.addView(StageViews.tile(activity, row.top, row.bottom, row.icon, 34));
        }

        LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView title = StageViews.line(activity, marked(r.title), 15, r.strike ? 0x80FFFFFF : 0xFFFFFFFF, 700);
        if (r.strike) title.setPaintFlags(title.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        words.addView(title);
        if (r.subtitle != null && !r.subtitle.isEmpty()) {
            TextView sub = StageViews.text(activity, r.subtitle, 12, 0xB3FFFFFF, 500);
            sub.setMaxLines(r.kind == SearchResult.Kind.CONTENT ? 2 : 1);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sub.setPadding(0, dp(3), 0, 0);
            words.addView(sub);
        }
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f);
        wp.leftMargin = dp(11);
        line.addView(words, wp);
        if (r.actionLabel != null) line.addView(inline(r.actionLabel, () -> { r.runAction(); render(); }));
        if (r.actionLabel2 != null) line.addView(inline(r.actionLabel2, () -> { r.runAction2(); render(); }));

        line.setOnClickListener(v -> activate(r));
        line.setOnLongClickListener(v -> {
            List<ResultActions.Option> options = ResultActions.forResult(activity, r);
            if (options.isEmpty()) return false;
            host.resultMenu(r.title, options);
            return true;
        });
        results.addView(line);
    }

    private View inline(String label, Runnable run) {
        TextView t = StageViews.text(activity, label, 12.5f, 0xFFFFFFFF, 700);
        t.setPadding(dp(10), dp(8), dp(10), dp(8));
        t.setBackground(StageViews.pressable(activity, StageViews.GLASS, StageViews.GLASS_EDGE, 12));
        t.setOnClickListener(v -> run.run());
        return t;
    }

    /** The title with the typed words picked out. */
    private CharSequence marked(String title) {
        String typed = engine.query().folded;
        if (typed == null || typed.isEmpty()) return title;
        String folded = TextMatch.fold(title);
        int at = folded.indexOf(typed);
        if (at < 0 || folded.length() != title.length()) return title;
        SpannableString s = new SpannableString(title);
        s.setSpan(new ForegroundColorSpan(0xFFC9C2FF), at, at + typed.length(), 0);
        s.setSpan(new UnderlineSpan(), at, at + typed.length(), 0);
        return s;
    }

    private void activate(SearchResult r) {
        // A ticked to-do stays in the list; everything else leaves search.
        boolean stays = r.kind == SearchResult.Kind.TODO;
        if (!stays) host.closeOverlay();
        engine.activate(r);
    }

    private void note(String text) {
        TextView t = StageViews.text(activity, text, 13, 0x99FFFFFF, 600);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(30), 0, dp(30));
        results.addView(t);
    }

    private View rule() {
        View v = new View(activity);
        v.setBackgroundColor(0x24FFFFFF);
        v.setLayoutParams(new LinearLayout.LayoutParams(StageViews.MATCH, 1));
        return v;
    }

    private int dp(float v) {
        return StageViews.dp(getContext(), v);
    }
}
