package com.plainphone.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Search everything, for whichever home screen is asking: apps, actions, notes, to-dos, recordings,
 * settings, web, files, file contents, contacts and the vault. The slow device sources run off the
 * main thread and report back through {@link Host#onDeviceResults}.
 */
final class SearchEngine {

    private static final long DEVICE_SEARCH_DEBOUNCE_MS = 180;

    interface Host {
        /**
         * Where the search runs. The rows are made from this, and run from it only when it is an Activity:
         * the keyboard builds rows from a service and opens them in an invisible Activity.
         */
        Context context();

        /** Rows for the installed apps matching {@code query}. */
        List<SearchResult> appResults(TextMatch.Query query);

        /** A row changed what is stored (a to-do was ticked): run the search again. */
        void refresh();

        /** Files, contacts or file contents arrived for the current query. */
        void onDeviceResults();
    }

    /** The phone-wide sources that only open something; what the keyboard borrows from here. */
    static final java.util.Set<SearchResult.Kind> OPENERS = java.util.Collections.unmodifiableSet(
            java.util.EnumSet.of(SearchResult.Kind.APP, SearchResult.Kind.ACTION, SearchResult.Kind.RECORDING,
                    SearchResult.Kind.PLAIN, SearchResult.Kind.SYSTEM));

    private final Host host;
    /** The kinds this engine asks, or null for all. */
    private final java.util.Set<SearchResult.Kind> only;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private String key = "";
    private TextMatch.Query query = TextMatch.prepare("");
    private ParsedQuery parsed = QueryParser.parse("");

    private String deviceKey = "";
    private List<SearchResult> deviceFiles = new ArrayList<>();
    private List<SearchResult> deviceContacts = new ArrayList<>();
    private List<SearchResult> deviceContent = new ArrayList<>();
    private Runnable pendingDeviceSearch;
    private int deviceSearchToken;

    SearchEngine(Host host) {
        this(host, null);
    }

    SearchEngine(Host host, java.util.Set<SearchResult.Kind> only) {
        this.host = host;
        this.only = only;
    }

    void setQuery(String text) {
        parsed = QueryParser.parse(text);
        query = parsed.core;
        key = TextMatch.fold(text);     // operators included: it keys the cached file / contact results
    }

    /** The folded query text including operators; empty when nothing is typed. */
    String key() {
        return key;
    }

    /** The words to match, without operators. */
    TextMatch.Query query() {
        return query;
    }

    /** Forget the cached device results so the next {@link #scheduleDeviceSearch} runs again. */
    void invalidate() {
        deviceKey = "";
    }

    /** The groups for the current query, in display order. */
    Map<SearchResult.Kind, List<SearchResult>> search() {
        Context a = host.context();
        return SearchGroups.build(parsed, this::resultsFor,
                results -> PickStore.apply(a, results, query.folded));
    }

    /** Remember what the user picked from search, then run it. */
    void activate(SearchResult result) {
        PickStore.record(host.context(), result, query.folded);
        result.activate();
    }

    void scheduleDeviceSearch() {
        String needle = key;
        if (pendingDeviceSearch != null) handler.removeCallbacks(pendingDeviceSearch);
        if (needle.isEmpty() || needle.equals(deviceKey)) return;

        final Context a = host.context();
        final int token = ++deviceSearchToken;
        TextMatch.Query words = query;
        ParsedQuery typed = parsed;
        pendingDeviceSearch = () -> new Thread(() -> {
            List<SearchResult> files = typed.wants(SearchResult.Kind.FILE)
                    ? DeviceSearch.files(a, typed) : new ArrayList<SearchResult>();
            List<SearchResult> contacts = typed.wants(SearchResult.Kind.CONTACT)
                    ? DeviceSearch.contacts(a, words) : new ArrayList<SearchResult>();
            List<SearchResult> content = typed.wants(SearchResult.Kind.CONTENT) && Config.isContentSearchEnabled(a)
                    && FileIndex.canWalk(a) ? ContentSearch.search(a, typed, 10) : new ArrayList<SearchResult>();
            handler.post(() -> {
                if (token != deviceSearchToken) return;
                deviceKey = needle;
                deviceFiles = files;
                deviceContacts = contacts;
                deviceContent = content;
                host.onDeviceResults();
            });
        }).start();
        handler.postDelayed(pendingDeviceSearch, DEVICE_SEARCH_DEBOUNCE_MS);
    }

    /** Drop the pending device search; the screen is going away. */
    void close() {
        handler.removeCallbacksAndMessages(null);
    }

    private List<SearchResult> resultsFor(SearchResult.Kind kind) {
        if (only != null && !only.contains(kind)) return new ArrayList<>();
        Context a = host.context();
        switch (kind) {
            case APP: return host.appResults(query);
            case ACTION: return QuickActions.results(a, parsed);
            case NOTE: return noteResults(a);
            case TODO: return todoResults(a);
            case RECORDING: return recordingResults(a);
            case PLAIN: return SearchTargets.plain(a, query);
            case SYSTEM: return SearchTargets.system(a, query);
            case WEB: return webResults(a);
            case FILE: return fileResults(a);
            case CONTENT: return contentResults(a);
            case CONTACT: return contactResults(a);
            case VAULT: return vaultResults(a);
            default: return new ArrayList<>();
        }
    }

    // --- phone sections -----------------------------------------------------

    private List<SearchResult> noteResults(Context a) {
        if (Lock.NOTES.gateActive(a)) return new ArrayList<>();
        List<SearchResult> results = new ArrayList<>();
        List<Note> all = new ArrayList<>(Config.getNotes(a));
        all.addAll(Notes.vaultNotes(a));
        for (Note note : all) {
            int score = TextMatch.score(note.text, query);
            if (score == TextMatch.NO_MATCH) continue;
            results.add(new SearchResult(SearchResult.Kind.NOTE, note.title(), note.preview(), score,
                    () -> DeviceSearch.inActivity(a, act -> openNote(act, note.id)), note));
        }
        return results;
    }

    /** Open a note in its editor, or in the vault viewer when it lives in the vault. */
    static void openNote(Activity a, String id) {
        if (Notes.isVaulted(id)) {
            a.startActivity(new Intent(a, VaultTextViewerActivity.class)
                    .putExtra("docId", Notes.docIdOf(id))
                    .putExtra("name", Notes.vaultNoteName(a, id)));
            return;
        }
        if (Lock.NOTES.isLocked(a)) Lock.NOTES.keepUnlocked(a);
        Intent intent = new Intent(a, NoteEditActivity.class);
        intent.putExtra("noteId", id);
        a.startActivity(intent);
    }

    private List<SearchResult> todoResults(Context a) {
        List<SearchResult> results = new ArrayList<>();
        if (Lock.TODOS.gateActive(a)) return results;
        List<Todo> todos = Todos.load(a);
        boolean showCompleted = Config.isTodosShowCompleted(a);
        for (int i = 0; i < todos.size(); i++) {
            Todo todo = todos.get(i);
            if (todo.done && !showCompleted) continue;
            int score = TextMatch.score(todo.description, query);
            if (score == TextMatch.NO_MATCH) continue;
            results.add(todoRow(a, new Todos.Item(todo, i), score));
        }
        return results;
    }

    private SearchResult todoRow(Context a, Todos.Item item, int rank) {
        Todo todo = item.todo;
        int index = item.index;
        SearchResult result = new SearchResult(SearchResult.Kind.TODO,
                todoTitle(todo), todoSubtitle(todo), rank, () -> {
            Todos.toggleDone(a, index);
            host.refresh();
        }, item);
        return result.withStrike(todo.done);
    }

    private static String todoTitle(Todo todo) {
        String text = todo.displayText();
        if (todo.priority != 0 && !todo.done) text = "(" + todo.priority + ") " + text;
        return text;
    }

    private static String todoSubtitle(Todo todo) {
        List<String> tags = new ArrayList<>();
        for (String p : todo.projects()) tags.add("+" + p);
        for (String c : todo.contexts()) tags.add("@" + c);
        if (!tags.isEmpty()) return android.text.TextUtils.join(" ", tags);
        String due = todo.dueDate();
        return due != null ? "due " + due : null;
    }

    private List<SearchResult> recordingResults(Context a) {
        List<SearchResult> results = new ArrayList<>();
        if (Lock.RECORDER.gateActive(a)) return results;
        for (Recording r : Recorder.orderedAll(a)) {
            int score = TextMatch.score(r.displayName(), query);
            if (score == TextMatch.NO_MATCH) continue;
            results.add(new SearchResult(SearchResult.Kind.RECORDING, r.displayName(),
                    r.subtitle(), score, () -> DeviceSearch.inActivity(a, act -> openRecording(act, r.id)), r));
        }
        return results;
    }

    private static void openRecording(Activity a, String id) {
        if (Lock.RECORDER.isLocked(a)) Lock.RECORDER.keepUnlocked(a);
        Intent intent = new Intent(a, RecordingPlayerActivity.class);
        if (Recorder.isVaulted(id)) {
            String name = Recorder.vaultRecordingName(a, id);
            int dot = name.lastIndexOf('.');
            intent.putExtra("docId", Recorder.docIdOf(id));
            intent.putExtra("name", dot > 0 ? name.substring(0, dot) : name);
            intent.putExtra("format", dot >= 0 ? name.substring(dot + 1).toLowerCase() : "m4a");
        } else {
            intent.putExtra("recId", id);
        }
        a.startActivity(intent);
    }

    // --- device and web -----------------------------------------------------

    private List<SearchResult> fileResults(Context a) {
        if (!Config.isFileSearchEnabled(a)) return new ArrayList<>();

        boolean fullAccess = FileIndex.canWalk(a);
        if (!fullAccess && !DeviceSearch.canSearchFiles(a)) {

            SearchResult ask = new SearchResult(SearchResult.Kind.FILE, "Search files on this phone",
                    "Tap to allow access", 0,
                    () -> DeviceSearch.inActivity(a, DeviceSearch::requestFullFileAccess));
            return singleRow(ask.prompt());
        }

        List<SearchResult> results = key.equals(deviceKey)
                ? new ArrayList<>(deviceFiles)
                : new ArrayList<>();

        if (fullAccess) {

            if (results.isEmpty() && FileIndex.isScanning()) {
                results.add(new SearchResult(SearchResult.Kind.FILE, "Indexing files…",
                        "Searching again in a moment will find them", 0, () -> {}));
            }
        } else {

            results.add(new SearchResult(SearchResult.Kind.FILE,
                    "Search folders and all files", "Tap to allow full file access",
                    Integer.MAX_VALUE, () -> DeviceSearch.inActivity(a, DeviceSearch::requestAllFilesAccess)).prompt());
        }
        return results;
    }

    /** Rows for "Inside files": the matches found by the background search, or what is stopping it. */
    private List<SearchResult> contentResults(Context a) {
        if (!Config.isContentSearchEnabled(a)) return new ArrayList<>();
        if (!FileIndex.canWalk(a)) {
            return singleRow(new SearchResult(SearchResult.Kind.CONTENT, "Search inside files",
                    "Tap to allow access to your files", 0,
                    () -> DeviceSearch.inActivity(a, DeviceSearch::requestAllFilesAccess))
                    .prompt());
        }
        List<SearchResult> results = key.equals(deviceKey) ? new ArrayList<>(deviceContent) : new ArrayList<>();
        if (results.isEmpty() && ContentIndexer.isRunning()) {
            results.add(new SearchResult(SearchResult.Kind.CONTENT, "Reading documents…",
                    "Search again in a moment to include them", 0, () -> {}));
        }
        return results;
    }

    private List<SearchResult> contactResults(Context a) {
        if (!Config.isContactSearchEnabled(a)) return new ArrayList<>();
        if (!DeviceSearch.canSearchContacts(a)) {
            return singleRow(new SearchResult(SearchResult.Kind.CONTACT, "Search your contacts",
                    "Tap to allow access", 0, () -> DeviceSearch.inActivity(a, act -> act.requestPermissions(
                    new String[]{android.Manifest.permission.READ_CONTACTS},
                    DeviceSearch.REQUEST_CONTACTS))).prompt());
        }
        return key.equals(deviceKey) ? deviceContacts : new ArrayList<>();
    }

    private List<SearchResult> vaultResults(Context a) {
        List<SearchResult> results = new ArrayList<>();
        if (key.isEmpty() || Config.isVaultHiddenFromHome(a)
                || !VaultSession.get().isUnlocked()
                || !VaultFormat.exists(VaultSession.vaultRoot(a))) {
            return results;
        }
        for (VaultStore.Entry entry : VaultStore.searchAll(a, key)) {
            int score = TextMatch.score(entry.name, query);
            if (score == TextMatch.NO_MATCH) continue;
            String docId = entry.docId;
            boolean isDir = entry.isDir;
            results.add(new SearchResult(SearchResult.Kind.VAULT, entry.name,
                    isDir ? "folder" : entry.mimeType, score, () -> {
                Intent intent = new Intent(a, VaultActivity.class);
                intent.putExtra("startDocId", isDir ? docId
                        : docId.substring(0, docId.lastIndexOf('/')));
                DeviceSearch.inActivity(a, act -> act.startActivity(intent));
            }));
        }
        return results;
    }

    private List<SearchResult> webResults(Context a) {
        if (!Config.isWebSearchEnabled(a)) return new ArrayList<>();
        return a instanceof Activity ? WebSearch.results((Activity) a, query) : new ArrayList<>();
    }

    private static List<SearchResult> singleRow(SearchResult result) {
        List<SearchResult> only = new ArrayList<>();
        only.add(result);
        return only;
    }
}
