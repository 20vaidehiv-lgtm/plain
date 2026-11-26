package com.plainphone.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class Config {

    private static final String PREFS = "config";

    private static final Set<String> DEFAULT_FLAGGED = new HashSet<>();
    static {
        DEFAULT_FLAGGED.add("com.instagram.android");
        DEFAULT_FLAGGED.add("com.zhiliaoapp.musically");
        DEFAULT_FLAGGED.add("com.google.android.youtube");
        DEFAULT_FLAGGED.add("com.twitter.android");
        DEFAULT_FLAGGED.add("com.whatsapp");
    }

    static int getWaitSeconds(Context context) {
        return prefs(context).getInt("wait_seconds", 10);
    }

    static void setWaitSeconds(Context context, int seconds) {
        prefs(context).edit().putInt("wait_seconds", seconds).apply();
    }

    static int getBudgetMinutes(Context context) {
        return prefs(context).getInt("budget_minutes", 5);
    }

    static void setBudgetMinutes(Context context, int minutes) {
        prefs(context).edit().putInt("budget_minutes", minutes).apply();
    }

    static int getLockoutMinutes(Context context) {
        return prefs(context).getInt("lockout_minutes", 15);
    }

    static void setLockoutMinutes(Context context, int minutes) {
        prefs(context).edit().putInt("lockout_minutes", minutes).apply();
    }

    static boolean isBudgetEnabled(Context context) {
        return prefs(context).getBoolean("budget_enabled", false);
    }

    static void setBudgetEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("budget_enabled", enabled).apply();
    }

    static boolean isLockoutEnabled(Context context) {
        return prefs(context).getBoolean("lockout_enabled", false);
    }

    static void setLockoutEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("lockout_enabled", enabled).apply();
    }

    static long getLockoutUntil(Context context, String packageName) {
        return prefs(context).getLong("lockout_until_" + packageName, 0L);
    }

    static void setLockoutUntil(Context context, String packageName, long untilEpochMillis) {
        prefs(context).edit().putLong("lockout_until_" + packageName, untilEpochMillis).apply();
    }

    static List<WebTarget> getWebTargets(Context context) {
        String stored = prefs(context).getString("web_targets", null);
        List<WebTarget> targets = new ArrayList<>();
        if (stored == null) return targets;
        try {
            JSONArray arr = new JSONArray(stored);
            for (int i = 0; i < arr.length(); i++) {
                targets.add(WebTarget.fromJson(arr.getJSONObject(i)));
            }
        } catch (JSONException e) {
            return new ArrayList<>();
        }
        return targets;
    }

    static void setWebTargets(Context context, List<WebTarget> targets) {
        JSONArray arr = new JSONArray();
        try {
            for (WebTarget target : targets) {
                arr.put(target.toJson());
            }
        } catch (JSONException e) {
            return;
        }
        prefs(context).edit().putString("web_targets", arr.toString()).apply();
    }

    static boolean isFileSearchEnabled(Context context) {
        return prefs(context).getBoolean("file_search_enabled", true);
    }

    static void setFileSearchEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("file_search_enabled", enabled).apply();
    }

    static boolean isContactSearchEnabled(Context context) {
        android.content.SharedPreferences p = prefs(context);
        // One-shot repair: an earlier build silently flipped this off when the
        // READ_CONTACTS prompt was denied. Undo that once.
        if (!p.getBoolean("contact_search_repair_v1", false)) {
            p.edit().putBoolean("contact_search_repair_v1", true)
                    .putBoolean("contact_search_enabled", true).apply();
        }
        return p.getBoolean("contact_search_enabled", true);
    }

    static void setContactSearchEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("contact_search_enabled", enabled).apply();
    }

    static String getSearchEngine(Context context) {
        return prefs(context).getString("search_engine", "https://duckduckgo.com/?q=%s");
    }

    static void setSearchEngine(Context context, String urlTemplate) {
        prefs(context).edit().putString("search_engine", urlTemplate).apply();
    }

    static boolean isWebSearchEnabled(Context context) {
        return prefs(context).getBoolean("web_search_enabled", true);
    }

    static void setWebSearchEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("web_search_enabled", enabled).apply();
    }

    static Set<String> getCollapsedSections(Context context) {
        Set<String> stored = prefs(context).getStringSet("collapsed_sections", null);
        return stored != null ? new HashSet<>(stored) : new HashSet<>();
    }

    static void setCollapsedSections(Context context, Set<String> sections) {
        prefs(context).edit().putStringSet("collapsed_sections", sections).apply();
    }

    static Set<String> getFlaggedPackages(Context context) {
        Set<String> stored = prefs(context).getStringSet("flagged_packages", null);
        return stored != null ? new HashSet<>(stored) : new HashSet<>(DEFAULT_FLAGGED);
    }

    static void setFlaggedPackages(Context context, Set<String> packages) {
        prefs(context).edit().putStringSet("flagged_packages", packages).apply();
    }

    static Set<String> getHiddenPackages(Context context) {
        Set<String> stored = prefs(context).getStringSet("hidden_packages", null);
        return stored != null ? new HashSet<>(stored) : new HashSet<>();
    }

    static void setHiddenPackages(Context context, Set<String> packages) {
        prefs(context).edit().putStringSet("hidden_packages", packages).apply();
    }

    static Set<String> getLockedPackages(Context context) {
        Set<String> stored = prefs(context).getStringSet("locked_packages", null);
        return stored != null ? new HashSet<>(stored) : new HashSet<>();
    }

    static void setLockedPackages(Context context, Set<String> packages) {
        prefs(context).edit().putStringSet("locked_packages", packages).apply();
    }

    static List<String> getPinnedPackages(Context context) {
        String stored = prefs(context).getString("pinned_packages", null);
        List<String> packages = new ArrayList<>();
        if (stored == null) return packages;
        try {
            JSONArray arr = new JSONArray(stored);
            for (int i = 0; i < arr.length(); i++) {
                packages.add(arr.getString(i));
            }
        } catch (JSONException e) {
            return new ArrayList<>();
        }
        return packages;
    }

    static void setPinnedPackages(Context context, List<String> packages) {
        JSONArray arr = new JSONArray();
        for (String pkg : packages) {
            arr.put(pkg);
        }
        prefs(context).edit().putString("pinned_packages", arr.toString()).apply();
    }

    static List<TimeBlock> getTimeBlocks(Context context) {
        String stored = prefs(context).getString("time_blocks", null);
        List<TimeBlock> blocks = new ArrayList<>();
        if (stored == null) return blocks;
        try {
            JSONArray arr = new JSONArray(stored);
            for (int i = 0; i < arr.length(); i++) {
                blocks.add(TimeBlock.fromJson(arr.getJSONObject(i)));
            }
        } catch (JSONException e) {
            return new ArrayList<>();
        }
        return blocks;
    }

    static void setTimeBlocks(Context context, List<TimeBlock> blocks) {
        JSONArray arr = new JSONArray();
        for (TimeBlock block : blocks) {
            arr.put(block.toJson());
        }
        prefs(context).edit().putString("time_blocks", arr.toString()).apply();
    }

    static List<Note> getNotes(Context context) {
        String stored = prefs(context).getString("notes", null);
        List<Note> notes = new ArrayList<>();
        if (stored == null) return notes;
        try {
            JSONArray arr = new JSONArray(stored);
            for (int i = 0; i < arr.length(); i++) {
                notes.add(Note.fromJson(arr.getJSONObject(i)));
            }
        } catch (JSONException e) {
            return new ArrayList<>();
        }
        return notes;
    }

    static void setNotes(Context context, List<Note> notes) {
        JSONArray arr = new JSONArray();
        for (Note note : notes) {
            arr.put(note.toJson());
        }
        prefs(context).edit().putString("notes", arr.toString()).apply();
    }

    // --- feature locks (see Lock enum): keys "<area>_locked" / "<area>_unlock_until" ---

    static boolean isLocked(Context context, String area) {
        return prefs(context).getBoolean(area + "_locked", false);
    }

    static void setLocked(Context context, String area, boolean locked) {
        prefs(context).edit().putBoolean(area + "_locked", locked).apply();
    }

    static long getUnlockUntil(Context context, String area) {
        return prefs(context).getLong(area + "_unlock_until", 0L);
    }

    static void setUnlockUntil(Context context, String area, long millis) {
        prefs(context).edit().putLong(area + "_unlock_until", millis).apply();
    }

    // --- re-lock timing: how long a PIN-unlocked lock stays open after you leave ---
    // "relock_seconds" is the global default; "relock_seconds_<id>" overrides it for
    // one lock (section area, or "applock"). See RelockTimeActivity for the offered values.

    static final int DEFAULT_RELOCK_SECONDS = 120;

    static int getRelockSeconds(Context context) {
        return prefs(context).getInt("relock_seconds", DEFAULT_RELOCK_SECONDS);
    }

    static void setRelockSeconds(Context context, int seconds) {
        prefs(context).edit().putInt("relock_seconds", seconds).apply();
    }

    static boolean hasRelockOverride(Context context, String id) {
        return prefs(context).contains("relock_seconds_" + id);
    }

    static int getRelockSeconds(Context context, String id) {
        return prefs(context).getInt("relock_seconds_" + id, getRelockSeconds(context));
    }

    static void setRelockSeconds(Context context, String id, int seconds) {
        prefs(context).edit().putInt("relock_seconds_" + id, seconds).apply();
    }

    static void clearRelock(Context context, String id) {
        prefs(context).edit().remove("relock_seconds_" + id).apply();
    }

    /** Grace window for the per-app App lock, in millis. */
    static long appGraceMs(Context context) {
        return getRelockSeconds(context, "applock") * 1000L;
    }

    static boolean isAppRecentlyUnlocked(Context context, String packageName) {
        return System.currentTimeMillis()
                < prefs(context).getLong("app_unlock_until_" + packageName, 0L);
    }

    /** Expire every per-app unlock grace window, so locked apps re-prompt at once. */
    static void clearAppUnlocks(Context context) {
        SharedPreferences prefs = prefs(context);
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("app_unlock_until_")) editor.remove(key);
        }
        editor.apply();
    }

    static void markAppUnlocked(Context context, String packageName) {
        if (packageName == null) return;
        long until = System.currentTimeMillis() + appGraceMs(context);
        String key = "app_unlock_until_" + packageName;
        if (until - prefs(context).getLong(key, 0L) > 5_000L) {
            prefs(context).edit().putLong(key, until).apply();
        }
    }

    static void clearAppUnlock(Context context, String packageName) {
        if (packageName == null) return;
        prefs(context).edit().remove("app_unlock_until_" + packageName).apply();
    }

    static String getNotesExportTree(Context context) {
        return prefs(context).getString("notes_export_tree", null);
    }

    static int getVaultNoteCount(Context context) {
        return prefs(context).getInt("vault_note_count", 0);
    }

    static void setVaultNoteCount(Context context, int count) {
        prefs(context).edit().putInt("vault_note_count", count).apply();
    }

    // --- voice recorder ---------------------------------------------------

    static List<Recording> getRecordings(Context context) {
        String stored = prefs(context).getString("recordings", null);
        List<Recording> out = new ArrayList<>();
        if (stored == null) return out;
        try {
            JSONArray arr = new JSONArray(stored);
            for (int i = 0; i < arr.length(); i++) {
                out.add(Recording.fromJson(arr.getJSONObject(i)));
            }
        } catch (JSONException e) {
            return new ArrayList<>();
        }
        return out;
    }

    static void setRecordings(Context context, List<Recording> recordings) {
        JSONArray arr = new JSONArray();
        for (Recording r : recordings) arr.put(r.toJson());
        prefs(context).edit().putString("recordings", arr.toString()).apply();
    }

    static String getRecorderFormat(Context context) {
        return prefs(context).getString("recorder_format", "m4a");
    }

    static void setRecorderFormat(Context context, String format) {
        prefs(context).edit().putString("recorder_format", format).apply();
    }

    static int getRecorderSampleRate(Context context) {
        return prefs(context).getInt("recorder_sample_rate", 44100);
    }

    static void setRecorderSampleRate(Context context, int rate) {
        prefs(context).edit().putInt("recorder_sample_rate", rate).apply();
    }

    static int getRecordingCount(Context context) {
        return prefs(context).getInt("recording_count", 0);
    }

    // Duration + waveform of vaulted recordings, keyed by vault docId (the audio
    // file carries no duration for PCM WAV / some m4a, has no capture-time
    // envelope, and the encrypted blob can't be inspected without decrypting).
    // { "<docId>": {"d": <durationMs>, "e": "<peaks csv>"} }.
    static JSONObject getVaultRecMeta(Context context) {
        String s = prefs(context).getString("vault_rec_meta", null);
        if (s == null) return new JSONObject();
        try {
            return new JSONObject(s);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static JSONObject vaultRecEntry(Context context, String docId) {
        Object v = getVaultRecMeta(context).opt(docId);
        if (v instanceof JSONObject) return (JSONObject) v;
        JSONObject o = new JSONObject();
        if (v instanceof Number) {                       // migrate the bare-long form
            try { o.put("d", ((Number) v).longValue()); } catch (JSONException ignored) {}
        }
        return o;
    }

    static long getVaultRecDuration(Context context, String docId) {
        return vaultRecEntry(context, docId).optLong("d", 0L);
    }

    static String getVaultRecEnvelope(Context context, String docId) {
        return vaultRecEntry(context, docId).optString("e", "");
    }

    /** Merge in whichever of duration / envelope is supplied (0 / null = leave). */
    static void setVaultRecMeta(Context context, String docId, long durationMs, String envelope) {
        if (docId == null) return;
        JSONObject root = getVaultRecMeta(context);
        JSONObject entry = vaultRecEntry(context, docId);
        try {
            if (durationMs > 0) entry.put("d", durationMs);
            if (envelope != null && !envelope.isEmpty()) entry.put("e", envelope);
            if (entry.length() == 0) return;
            root.put(docId, entry);
        } catch (JSONException ignored) {
            return;
        }
        prefs(context).edit().putString("vault_rec_meta", root.toString()).apply();
    }

    static void setVaultRecDuration(Context context, String docId, long durationMs) {
        setVaultRecMeta(context, docId, durationMs, null);
    }

    static void removeVaultRecDuration(Context context, String docId) {
        JSONObject root = getVaultRecMeta(context);
        if (!root.has(docId)) return;
        root.remove(docId);
        prefs(context).edit().putString("vault_rec_meta", root.toString()).apply();
    }

    static boolean isRecorderNoiseReduction(Context context) {
        return prefs(context).getBoolean("recorder_noise_reduction", true);
    }

    static void setRecorderNoiseReduction(Context context, boolean on) {
        prefs(context).edit().putBoolean("recorder_noise_reduction", on).apply();
    }

    /** Monotonic counter for auto-naming recordings ("Recording 1", "Recording 2", …). */
    static int getRecorderNextNumber(Context context) {
        return prefs(context).getInt("recorder_next_number", 1);
    }

    static void setRecorderNextNumber(Context context, int n) {
        prefs(context).edit().putInt("recorder_next_number", n).apply();
    }

    static void setRecordingCount(Context context, int count) {
        prefs(context).edit().putInt("recording_count", count).apply();
    }

    static void setNotesExportTree(Context context, String uriString) {
        if (uriString == null) {
            prefs(context).edit().remove("notes_export_tree").apply();
        } else {
            prefs(context).edit().putString("notes_export_tree", uriString).apply();
        }
    }

    static boolean isTipsEnabled(Context context) {
        return prefs(context).getBoolean("tips_enabled", true);
    }

    static void setTipsEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("tips_enabled", enabled).apply();
    }

    static boolean isQuotesEnabled(Context context) {
        return prefs(context).getBoolean("quotes_enabled", true);
    }

    static void setQuotesEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("quotes_enabled", enabled).apply();
    }

    /** Minutes between automatic tip/quote rotations; 0 = only advance on tap. */
    static int getTipRotateMinutes(Context context) {
        return prefs(context).getInt("tip_rotate_minutes", 5);
    }

    static void setTipRotateMinutes(Context context, int minutes) {
        prefs(context).edit().putInt("tip_rotate_minutes", minutes).apply();
    }

    static long getTipLastAdvance(Context context) {
        return prefs(context).getLong("tip_last_advance", 0L);
    }

    static void setTipLastAdvance(Context context, long millis) {
        prefs(context).edit().putLong("tip_last_advance", millis).apply();
    }

    static int getTipIndex(Context context) {
        return prefs(context).getInt("tip_index", 0);
    }

    static void setTipIndex(Context context, int index) {
        prefs(context).edit().putInt("tip_index", index).apply();
    }

    /** Null / absent → use the built-in defaults (see Tips). */
    static String getTipsText(Context context) {
        return prefs(context).getString("tips_text", null);
    }

    static void setTipsText(Context context, String text) {
        if (text == null) {
            prefs(context).edit().remove("tips_text").apply();
        } else {
            prefs(context).edit().putString("tips_text", text).apply();
        }
    }

    static String getQuotesText(Context context) {
        return prefs(context).getString("quotes_text", null);
    }

    static void setQuotesText(Context context, String text) {
        if (text == null) {
            prefs(context).edit().remove("quotes_text").apply();
        } else {
            prefs(context).edit().putString("quotes_text", text).apply();
        }
    }

    static String getTodosText(Context context) {
        return prefs(context).getString("todos", "");
    }

    static void setTodosText(Context context, String text) {
        prefs(context).edit().putString("todos", text).apply();
    }

    static String getTodosDoneText(Context context) {
        return prefs(context).getString("todos_done", "");
    }

    static void setTodosDoneText(Context context, String text) {
        prefs(context).edit().putString("todos_done", text).apply();
    }

    static String getTodoFileUri(Context context) {
        return prefs(context).getString("todo_file_uri", null);
    }

    static void setTodoFileUri(Context context, String uriString) {
        if (uriString == null) {
            prefs(context).edit().remove("todo_file_uri").apply();
        } else {
            prefs(context).edit().putString("todo_file_uri", uriString).apply();
        }
    }

    static boolean isTodosShowCompleted(Context context) {
        return prefs(context).getBoolean("todos_show_completed", true);
    }

    static void setTodosShowCompleted(Context context, boolean show) {
        prefs(context).edit().putBoolean("todos_show_completed", show).apply();
    }

    static String getAdhocBlockId(Context context) {
        return prefs(context).getString("adhoc_block_id", null);
    }

    static long getAdhocUntil(Context context) {
        return prefs(context).getLong("adhoc_until", 0L);
    }

    static void setAdhocSession(Context context, String blockId, long untilEpochMillis) {
        prefs(context).edit()
                .putString("adhoc_block_id", blockId)
                .putLong("adhoc_until", untilEpochMillis)
                .apply();
    }

    static void clearAdhocSession(Context context) {
        prefs(context).edit().remove("adhoc_block_id").remove("adhoc_until").apply();
    }

    static long getOverrideUntil(Context context, String blockId) {
        return prefs(context).getLong("override_until_" + blockId, 0L);
    }

    static void setOverrideUntil(Context context, String blockId, long untilEpochMillis) {
        prefs(context).edit().putLong("override_until_" + blockId, untilEpochMillis).apply();
    }

    static GifScene getGifScene(Context context) {
        String stored = prefs(context).getString("pixel_gif_scene", GifScene.CITY.name());
        try {
            return GifScene.valueOf(stored);
        } catch (IllegalArgumentException e) {
            return GifScene.CITY;
        }
    }

    static void setGifScene(Context context, GifScene scene) {
        prefs(context).edit().putString("pixel_gif_scene", scene.name()).apply();
    }

    static boolean isAccessWarnEnabled(Context context) {
        return prefs(context).getBoolean("access_warn_enabled", true);
    }

    static void setAccessWarnEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("access_warn_enabled", enabled).apply();
    }

    // --- home art: mode -----------------------------------------

    /** "off" | "on". "on" = show the current item in the selection (1 = static, 2+ = slideshow). */
    static String getArtMode(Context context) {
        migrateArt(context);
        return prefs(context).getString("art_mode", "on");
    }

    static void setArtMode(Context context, String mode) {
        prefs(context).edit().putString("art_mode", mode).apply();
    }

    // --- home art: per-scene crop + colour ("fx,fy,zoom,gray") --

    /** {@code {fx, fy, zoom, gray, quarterTurns}} (stored as "fx,fy,zoom,gray,turns"). */
    static float[] getSceneCrop(Context context, GifScene scene) {
        String v = prefs(context).getString("art_scene_crop_" + scene.name(), "0.5,0.5,1,1,0");
        String[] p = v.split(",");
        try {
            return new float[]{
                    Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]),
                    p.length > 3 ? Float.parseFloat(p[3]) : 1f,
                    p.length > 4 ? Float.parseFloat(p[4]) : 0f};
        } catch (Exception e) {
            return new float[]{0.5f, 0.5f, 1f, 1f, 0f};
        }
    }

    private static void putSceneCrop(Context context, GifScene scene, float[] c) {
        prefs(context).edit().putString("art_scene_crop_" + scene.name(),
                c[0] + "," + c[1] + "," + c[2] + "," + c[3] + "," + c[4]).apply();
    }

    static void setSceneCrop(Context context, GifScene scene, float fx, float fy, float zoom) {
        float[] c = getSceneCrop(context, scene);
        c[0] = fx; c[1] = fy; c[2] = zoom;
        putSceneCrop(context, scene, c);
    }

    static void setSceneGray(Context context, GifScene scene, boolean gray) {
        float[] c = getSceneCrop(context, scene);
        c[3] = gray ? 1 : 0;
        putSceneCrop(context, scene, c);
    }

    static void setSceneTurns(Context context, GifScene scene, int turns) {
        float[] c = getSceneCrop(context, scene);
        c[4] = Math.floorMod(turns, 4);
        putSceneCrop(context, scene, c);
    }

    // --- home art: gallery -------------------------------------

    static String getArtGalleryJson(Context context) {
        return prefs(context).getString("art_gallery", "[]");
    }

    static void setArtGalleryJson(Context context, String json) {
        prefs(context).edit().putString("art_gallery", json).apply();
    }

    static java.util.List<String> getArtSelected(Context context) {
        java.util.List<String> out = new ArrayList<>();
        for (String s : prefs(context).getString("art_gallery_selected", "").split(",")) {
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    static void setArtSelected(Context context, java.util.List<String> ids) {
        prefs(context).edit().putString("art_gallery_selected", String.join(",", ids)).apply();
    }

    // --- home art: slideshow ----------------------------------

    static int getArtSlideshowMinutes(Context context) {
        return prefs(context).getInt("art_slideshow_minutes", 5);
    }

    static void setArtSlideshowMinutes(Context context, int minutes) {
        prefs(context).edit().putInt("art_slideshow_minutes", minutes).apply();
    }

    static int getArtSlideIndex(Context context) {
        return prefs(context).getInt("art_slide_index", 0);
    }

    static void setArtSlideIndex(Context context, int index) {
        prefs(context).edit().putInt("art_slide_index", index).apply();
    }

    static long getArtSlideLastAdvance(Context context) {
        return prefs(context).getLong("art_slide_last_advance", 0L);
    }

    static void setArtSlideLastAdvance(Context context, long millis) {
        prefs(context).edit().putLong("art_slide_last_advance", millis).apply();
    }

    // --- home art: one-shot migration from the single-slot model ---

    static void migrateArt(Context context) {
        android.content.SharedPreferences p = prefs(context);
        if (p.getBoolean("art_migrated", false)) return;
        p.edit().putBoolean("art_migrated", true).apply();

        boolean enabled = p.getBoolean("pixel_art_enabled", true);
        String source = p.getString("art_source", "gif");
        float fx = p.getFloat("art_photo_focus_x", 0.5f);
        float fy = p.getFloat("art_photo_focus_y", 0.5f);
        float zoom = p.getFloat("art_photo_zoom", 1f);

        if (!enabled) {
            p.edit().putString("art_mode", "off").apply();
            return;
        }
        p.edit().putString("art_mode", "on").apply();

        if ("photo".equals(source)) {
            String uri = p.getString("art_photo_uri", null);
            if (uri != null) {
                ArtItem it = ArtGallery.addFromUri(context, android.net.Uri.parse(uri), false);
                if (it != null) {
                    it.fx = fx; it.fy = fy; it.zoom = zoom; it.gray = true;
                    ArtGallery.replace(context, it);
                    p.edit().putString("art_gallery_selected", it.id).apply();
                    return;
                }
            }
        } else if ("customgif".equals(source)) {
            java.io.File old = new java.io.File(context.getFilesDir(), "art_custom.gif");
            if (old.exists()) {
                ArtItem it = ArtGallery.addFromFile(context, old, true, fx, fy, zoom, true);
                old.delete();
                if (it != null) {
                    p.edit().putString("art_gallery_selected", it.id).apply();
                    return;
                }
            }
        }
        // Scenes had no crop before — a scene selection becomes "scene:<NAME>".
        try {
            GifScene s = GifScene.valueOf(p.getString("pixel_gif_scene", GifScene.CITY.name()));
            p.edit().putString("art_gallery_selected", "scene:" + s.name()).apply();
        } catch (Exception ignored) {
        }
    }

    static FontChoice getFontChoice(Context context) {
        String stored = prefs(context).getString("font_choice", FontChoice.CASCADIA_MONO.name());
        try {
            return FontChoice.valueOf(stored);
        } catch (IllegalArgumentException e) {
            return FontChoice.IBM_PLEX_MONO;
        }
    }

    static void setFontChoice(Context context, FontChoice font) {
        prefs(context).edit().putString("font_choice", font.name()).apply();
    }

    static boolean isVaultHiddenFromHome(Context context) {
        return prefs(context).getBoolean("vault_hidden_from_home", false);
    }

    static void setVaultHiddenFromHome(Context context, boolean hidden) {
        prefs(context).edit().putBoolean("vault_hidden_from_home", hidden).apply();
    }

    static java.util.List<HomeMode> getHomeModeOrder(Context context) {
        String stored = prefs(context).getString("home_mode_order", null);
        java.util.List<HomeMode> order = new java.util.ArrayList<>();
        if (stored != null) {
            for (String name : stored.split(",")) {
                try {
                    HomeMode mode = HomeMode.valueOf(name);
                    if (!order.contains(mode)) order.add(mode);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        for (HomeMode mode : HomeMode.values()) {
            if (!order.contains(mode)) order.add(mode);
        }
        // Chess is a launcher header, fixed beside the two related sections.
        order.remove(HomeMode.CHESS);
        int workspace = order.indexOf(HomeMode.WORKSPACE);
        order.add(workspace < 0 ? order.size() : workspace, HomeMode.CHESS);
        if (isVaultHiddenFromHome(context)) order.remove(HomeMode.VAULT);
        if (isDevHiddenFromHome(context)) order.remove(HomeMode.DEV);
        return order;
    }

    static void setHomeModeOrder(Context context, java.util.List<HomeMode> order) {
        StringBuilder sb = new StringBuilder();
        for (HomeMode mode : order) {
            if (sb.length() > 0) sb.append(',');
            sb.append(mode.name());
        }
        prefs(context).edit().putString("home_mode_order", sb.toString()).apply();
    }

    static HomeMode getHomeMode(Context context) {
        String stored = prefs(context).getString("home_mode", HomeMode.APPS.name());
        try {
            HomeMode mode = HomeMode.valueOf(stored);
            if (mode == HomeMode.VAULT && isVaultHiddenFromHome(context)) return HomeMode.APPS;
            if (mode == HomeMode.DEV && isDevHiddenFromHome(context)) return HomeMode.APPS;
            return mode;
        } catch (IllegalArgumentException e) {
            return HomeMode.APPS;
        }
    }

    static HomeStyle getHomeStyle(Context context) {
        return HomeStyle.parse(prefs(context).getString("home_style", null));
    }

    static void setHomeStyle(Context context, HomeStyle style) {
        prefs(context).edit().putString("home_style", style.name()).apply();
    }

    static int getStageUnsettledStarts(Context context) {
        return prefs(context).getInt("stage_unsettled_starts", 0);
    }

    /** Written synchronously: the next thing that happens may be the crash being counted. */
    static void setStageUnsettledStarts(Context context, int count) {
        prefs(context).edit().putInt("stage_unsettled_starts", count).commit();
    }

    static void setHomeMode(Context context, HomeMode mode) {
        prefs(context).edit().putString("home_mode", mode.name()).apply();
    }

    // --- Dev plugin ---------------------------------------------------------

    static boolean isDevHiddenFromHome(Context context) {
        return prefs(context).getBoolean("dev_hidden_from_home", false);
    }

    static void setDevHiddenFromHome(Context context, boolean hidden) {
        prefs(context).edit().putBoolean("dev_hidden_from_home", hidden).apply();
    }

    /** Default frame rate for the Dev screen mirror. */
    /** Shell text size (sp), set by pinching the terminal; kept for the next shell. */
    static float getDevTermFontSp(Context context) {
        return prefs(context).getFloat("dev_term_font", 16f);
    }

    static void setDevTermFontSp(Context context, float sp) {
        prefs(context).edit().putFloat("dev_term_font", sp).apply();
    }

    // --- dev key bar ------------------------------------------------

    /** Rows of keys showing at once under the shell / Screen panel; 0 = all of them. */
    static int getKeyBarRows(Context context) {
        return prefs(context).getInt("keybar_rows", 2);
    }

    static void setKeyBarRows(Context context, int rows) {
        prefs(context).edit().putInt("keybar_rows", Math.max(0, rows)).apply();
    }

    /** "small" | "medium" | "large". */
    static String getKeyBarSize(Context context) {
        return prefs(context).getString("keybar_size", "medium");
    }

    static void setKeyBarSize(Context context, String size) {
        prefs(context).edit().putString("keybar_size", size).apply();
    }

    static boolean isKeyBarLabels(Context context) {
        return prefs(context).getBoolean("keybar_labels", true);
    }

    static void setKeyBarLabels(Context context, boolean on) {
        prefs(context).edit().putBoolean("keybar_labels", on).apply();
    }

    // --- developer keyboard (system IME) ----------------------------

    /** Keyboard height as a percent of the default (75..130). Derived once from the old size setting. */
    static int getKbHeightPct(Context context) {
        SharedPreferences p = prefs(context);
        if (!p.contains("kb_height_pct")) {
            String size = p.getString("kb_size", "medium");
            int pct = size.equals("small") ? 86 : size.equals("large") ? 114 : 100;
            p.edit().putInt("kb_height_pct", pct).apply();
            return pct;
        }
        return Math.max(75, Math.min(130, p.getInt("kb_height_pct", 100)));
    }

    static void setKbHeightPct(Context context, int pct) {
        prefs(context).edit().putInt("kb_height_pct", Math.max(75, Math.min(130, pct))).apply();
    }

    // --- floating keyboard ---------------------------------------------

    /** Whether the keyboard floats (true) or sits docked at the bottom (false); kept across fields and apps. */
    static boolean isKbFloating(Context context) {
        return prefs(context).getBoolean("kb_floating", false);
    }

    static void setKbFloating(Context context, boolean on) {
        prefs(context).edit().putBoolean("kb_floating", on).apply();
    }

    /** Floating size, 0.55..1 of its normal size. */
    static float getKbFloatScale(Context context) {
        return Math.max(0.55f, Math.min(1f, prefs(context).getFloat("kb_float_scale", 0.8f)));
    }

    static void setKbFloatScale(Context context, float scale) {
        prefs(context).edit().putFloat("kb_float_scale", scale).apply();
    }

    /** Where the floating keyboard sits, as 0..1 of the room it has to move in (0.5, 1 = centred, at the bottom). */
    static float getKbFloatX(Context context) {
        return prefs(context).getFloat("kb_float_x", 0.5f);
    }

    static float getKbFloatY(Context context) {
        return prefs(context).getFloat("kb_float_y", 1f);
    }

    static void setKbFloatPos(Context context, float x, float y) {
        prefs(context).edit().putFloat("kb_float_x", x).putFloat("kb_float_y", y).apply();
    }

    /** The minimized bubble: on the right edge (true) or the left, and its height as 0..1 of the screen. */
    static boolean isKbBubbleRight(Context context) {
        return prefs(context).getBoolean("kb_bubble_right", true);
    }

    static float getKbBubbleY(Context context) {
        return prefs(context).getFloat("kb_bubble_y", 0.6f);
    }

    static void setKbBubble(Context context, boolean right, float y) {
        prefs(context).edit().putBoolean("kb_bubble_right", right).putFloat("kb_bubble_y", y).apply();
    }

    /**
     * Whether a floating keyboard that Android hides (its field lost focus) leaves a bubble on
     * screen (true) or just hides (false). The bubble needs the accessibility service.
     */
    static boolean isKbHideBubble(Context context) {
        return prefs(context).getBoolean("kb_hide_bubble", true);
    }

    static void setKbHideBubble(Context context, boolean on) {
        prefs(context).edit().putBoolean("kb_hide_bubble", on).apply();
    }

    /** Whether the floating keyboard turns see-through after a moment without touch. */
    static boolean isKbGhost(Context context) {
        return prefs(context).getBoolean("kb_ghost", true);
    }

    static void setKbGhost(Context context, boolean on) {
        prefs(context).edit().putBoolean("kb_ghost", on).apply();
    }

    static boolean isKbDevRow(Context context) {
        return prefs(context).getBoolean("kb_dev_row", true);
    }

    static void setKbDevRow(Context context, boolean on) {
        prefs(context).edit().putBoolean("kb_dev_row", on).apply();
    }

    static boolean isKbAutoPair(Context context) {
        return prefs(context).getBoolean("kb_auto_pair", false);
    }

    static void setKbAutoPair(Context context, boolean on) {
        prefs(context).edit().putBoolean("kb_auto_pair", on).apply();
    }

    // keyboard search scopes; Web also needs the home screen's web search switched on
    static boolean isKbSearchDevice(Context context) {
        return prefs(context).getBoolean("kb_search_device", true);
    }

    static boolean isKbSearchNotes(Context context) {
        return prefs(context).getBoolean("kb_search_notes", true);
    }

    static boolean isKbSearchWeb(Context context) {
        return prefs(context).getBoolean("kb_search_web", true) && isWebSearchEnabled(context);
    }

    static void setKbSearchScope(Context context, String scope, boolean on) {
        prefs(context).edit().putBoolean("kb_search_" + scope, on).apply();
    }

    static boolean isKbSearchAny(Context context) {
        return isKbSearchDevice(context) || isKbSearchNotes(context) || isKbSearchWeb(context);
    }

    /** The scope the keyboard's search panel was last on: device, notes or web. */
    static String getKbSearchScope(Context context) {
        return prefs(context).getString("kb_search_scope", "all");
    }

    static void setKbSearchLastScope(Context context, String scope) {
        prefs(context).edit().putString("kb_search_scope", scope).apply();
    }

    // ---- content search (see ContentIndexer)

    /** Stored in the folder set to mean "all of shared storage". */
    static final String CONTENT_ALL_STORAGE = "*";

    static boolean isContentSearchEnabled(Context context) {
        return prefs(context).getBoolean("content_search_enabled", false);
    }

    static void setContentSearchEnabled(Context context, boolean on) {
        prefs(context).edit().putBoolean("content_search_enabled", on).apply();
    }

    /** Top-level folders of shared storage to index, or {@link #CONTENT_ALL_STORAGE}. */
    static Set<String> getContentFolders(Context context) {
        Set<String> stored = prefs(context).getStringSet("content_folders", null);
        if (stored == null) return new HashSet<>(java.util.Arrays.asList("Documents", "Download"));     // never chosen: the usual places
        return new HashSet<>(stored);
    }

    static void setContentFolders(Context context, Set<String> folders) {
        prefs(context).edit().putStringSet("content_folders", new HashSet<>(folders)).apply();
    }

    /** Which kinds of file are read: the groups of {@link Extractors}. */
    static Set<String> getContentTypes(Context context) {
        Set<String> stored = prefs(context).getStringSet("content_types", null);
        return stored == null ? Extractors.allGroups() : new HashSet<>(stored);
    }

    static void setContentTypes(Context context, Set<String> types) {
        prefs(context).edit().putStringSet("content_types", new HashSet<>(types)).apply();
    }

    /** Keep reading documents when the battery is low (under 20 percent) and the phone is not charging. */
    static boolean isContentAllowLowBattery(Context context) {
        return prefs(context).getBoolean("content_allow_low_battery", false);
    }

    static void setContentAllowLowBattery(Context context, boolean on) {
        prefs(context).edit().putBoolean("content_allow_low_battery", on).apply();
    }

    /** Size limit of the content index in MB; 0 means no limit. */
    static int getContentMaxMb(Context context) {
        return prefs(context).getInt("content_max_mb", 1000);
    }

    static void setContentMaxMb(Context context, int mb) {
        prefs(context).edit().putInt("content_max_mb", mb).apply();
    }

    /** True when the last run stopped because the index reached its size limit. */
    static boolean isContentCapped(Context context) {
        return prefs(context).getBoolean("content_capped", false);
    }

    static void setContentCapped(Context context, boolean capped) {
        prefs(context).edit().putBoolean("content_capped", capped).apply();
    }

    /** True while the user has paused content indexing: no run starts until they resume. */
    static boolean isContentUserPaused(Context context) {
        return prefs(context).getBoolean("content_user_paused", false);
    }

    static void setContentUserPaused(Context context, boolean paused) {
        prefs(context).edit().putBoolean("content_user_paused", paused).apply();
    }

    /** Where the run the user paused stopped: files read, files in the run, and the file that was next. */
    static void setContentPausedAt(Context context, int done, int total, String next) {
        prefs(context).edit().putInt("content_paused_done", done).putInt("content_paused_total", total)
                .putString("content_paused_next", next == null ? "" : next).apply();
    }

    static int getContentPausedDone(Context context) {
        return prefs(context).getInt("content_paused_done", 0);
    }

    static int getContentPausedTotal(Context context) {
        return prefs(context).getInt("content_paused_total", 0);
    }

    static String getContentPausedNext(Context context) {
        return prefs(context).getString("content_paused_next", "");
    }

    static long getContentLastRun(Context context) {
        return prefs(context).getLong("content_last_run", 0L);
    }

    static void setContentLastRun(Context context, long millis) {
        prefs(context).edit().putLong("content_last_run", millis).apply();
    }

    // ---- keyboard languages (see Layouts / InputLang)

    /** Enabled input languages in globe-cycle order, as ids ("en,de,vi"). */
    static String getKbLangs(Context context) {
        return prefs(context).getString("kb_langs", "en");
    }

    static void setKbLangs(Context context, String csv) {
        prefs(context).edit().putString("kb_langs", csv).apply();
    }

    static String getKbLangCur(Context context) {
        return prefs(context).getString("kb_lang_cur", "en");
    }

    static void setKbLangCur(Context context, String id) {
        prefs(context).edit().putString("kb_lang_cur", id).apply();
    }

    /** Chosen layout name for a language, or null for its default. */
    static String getKbLayout(Context context, String lang) {
        return prefs(context).getString("kb_lay_" + lang, null);
    }

    static void setKbLayout(Context context, String lang, String layout) {
        prefs(context).edit().putString("kb_lay_" + lang, layout).apply();
    }

    static boolean isKbSpell(Context context) {
        return prefs(context).getBoolean("kb_spell", false);
    }

    static void setKbSpell(Context context, boolean on) {
        prefs(context).edit().putBoolean("kb_spell", on).apply();
    }

    static boolean isKbAutocorrect(Context context) {
        return prefs(context).getBoolean("kb_autocorrect", false);
    }

    static void setKbAutocorrect(Context context, boolean on) {
        prefs(context).edit().putBoolean("kb_autocorrect", on).apply();
    }

    /** Languages whose words are also suggested while typing a Latin language, as ids. */
    static String getKbMix(Context context) {
        return prefs(context).getString("kb_mix", "");
    }

    static void setKbMix(Context context, String csv) {
        prefs(context).edit().putString("kb_mix", csv).apply();
    }

    /** Number row on every layout that has room for it; on by default (the dev layout always had it). */
    static boolean isKbNumRow(Context context) {
        return prefs(context).getBoolean("kb_numrow", true);
    }

    static void setKbNumRow(Context context, boolean on) {
        prefs(context).edit().putBoolean("kb_numrow", on).apply();
    }

    static int getDevScreenFps(Context context) {
        return prefs(context).getInt("dev_screen_fps", 12);
    }

    static void setDevScreenFps(Context context, int fps) {
        prefs(context).edit().putInt("dev_screen_fps", Math.max(1, Math.min(60, fps))).apply();
    }

    /** Dev screen trackpad style: {@code "pad"} (dedicated pad below) or {@code "whole"} (the view is the pad). */
    static String getDevTrackpadStyle(Context context) {
        return prefs(context).getString("dev_trackpad_style", "pad");
    }

    static void setDevTrackpadStyle(Context context, String style) {
        prefs(context).edit().putString("dev_trackpad_style", style).apply();
    }

    /** Whether the Dev screen's minimap shows (auto-hiding) while you move or zoom; off = never. */
    static boolean getDevMinimap(Context context) {
        return prefs(context).getBoolean("dev_minimap", true);
    }

    static void setDevMinimap(Context context, boolean on) {
        prefs(context).edit().putBoolean("dev_minimap", on).apply();
    }

    /** Whether the special keys (Esc, Tab, Ctrl, the arrows ...) show above the keyboard on the Dev screen. */
    static boolean getDevSpecialKeys(Context context) {
        return prefs(context).getBoolean("dev_special_keys", true);
    }

    static void setDevSpecialKeys(Context context, boolean on) {
        prefs(context).edit().putBoolean("dev_special_keys", on).apply();
    }

    /** The last host the Dev section connected to, so the service can rebuild after a kill. */
    static String getDevLastHostId(Context context) {
        return prefs(context).getString("dev_last_host", null);
    }

    /** How many plies deep the background analysis (eval + variations) searches. */
    static int getChessEngineDepth(Context context) {
        return prefs(context).getInt("chess_engine_depth", 12);
    }

    static void setChessEngineDepth(Context context, int depth) {
        prefs(context).edit().putInt("chess_engine_depth", Math.max(4, Math.min(24, depth))).apply();
    }

    /** How many candidate lines (MultiPV) the analysis panel shows. */
    static int getChessAnalysisLines(Context context) {
        return prefs(context).getInt("chess_analysis_lines", 3);
    }

    static void setChessAnalysisLines(Context context, int lines) {
        prefs(context).edit().putInt("chess_analysis_lines", Math.max(1, Math.min(5, lines))).apply();
    }

    /** Whether the board draws its a-h / 1-8 edge labels. */
    static boolean getChessShowCoords(Context context) {
        return prefs(context).getBoolean("chess_show_coords", true);
    }

    static void setChessShowCoords(Context context, boolean show) {
        prefs(context).edit().putBoolean("chess_show_coords", show).apply();
    }

    /** Manual size override for the board (drag handle / pinch), relative to the auto-fit
     *  size — 1f means "no override, defer to auto-fit". */
    static float getChessBoardScale(Context context) {
        return prefs(context).getFloat("chess_board_scale", 1f);
    }

    static void setChessBoardScale(Context context, float scale) {
        prefs(context).edit().putFloat("chess_board_scale", Math.max(0.55f, Math.min(1f, scale))).apply();
    }

    /** How many lines of the imported-games library the puzzle generator has scanned through
     *  so far — kept here rather than on the {@link JobQueue.Job} itself, since that job gets
     *  cleared (not paused) every time a run ends, whether it finished or was stopped, and a
     *  job's own sidecar files are deleted along with it. Keyed by scope ("ALL" or a single
     *  PGN source label) so a scoped generation run and the whole-library run don't stomp on
     *  each other's resume point. */
    static final String CHESS_PUZZLEGEN_SCOPE_ALL = "ALL";

    static int getChessPuzzlegenCursor(Context context, String scopeKey) {
        return prefs(context).getInt("chess_puzzlegen_cursor_" + scopeKey, 0);
    }

    static void setChessPuzzlegenCursor(Context context, String scopeKey, int cursor) {
        prefs(context).edit().putInt("chess_puzzlegen_cursor_" + scopeKey, cursor).apply();
    }

    // --- puzzle generation on a computer (see ChessPcRunner) ---------------------

    static final String CHESS_GEN_TARGET_PHONE = "phone";

    /** "phone", or the id of the paired computer ({@link DevHost#id}) to generate on. */
    static String getChessGenTarget(Context context) {
        return prefs(context).getString("chess_gen_target", CHESS_GEN_TARGET_PHONE);
    }

    static void setChessGenTarget(Context context, String target) {
        prefs(context).edit().putString("chess_gen_target", target).apply();
    }

    /** Engine depth preset for generating on a computer: 0 fast, 1 balanced (default), 2 deep. */
    static int getChessPcDepth(Context context) {
        return Math.max(0, Math.min(2, prefs(context).getInt("chess_pc_depth", 1)));
    }

    static void setChessPcDepth(Context context, int preset) {
        prefs(context).edit().putInt("chess_pc_depth", preset).apply();
    }

    /** Use lichess's own (stricter) thresholds instead of the relaxed defaults. */
    static boolean getChessPcStrict(Context context) {
        return prefs(context).getBoolean("chess_pc_strict", false);
    }

    static void setChessPcStrict(Context context, boolean strict) {
        prefs(context).edit().putBoolean("chess_pc_strict", strict).apply();
    }

    /** Called after a PGN source is deleted from the library — line offsets across the whole
     *  file shift, so the ALL-scope cursor (and the deleted source's own, now-meaningless
     *  cursor) can no longer be trusted; both are cleared, forcing a from-scratch rescan next
     *  time. A scoped resume across "delete then regenerate" is intentionally not solved here. */
    static void clearChessPuzzlegenCursor(Context context, String scopeKey) {
        prefs(context).edit()
                .remove("chess_puzzlegen_cursor_" + scopeKey)
                .remove("chess_puzzlegen_cursor_" + CHESS_PUZZLEGEN_SCOPE_ALL)
                .apply();
    }

    /** Called alongside a PGN source rename — line positions within that source's own scoped
     *  cursor don't change (a rename touches no ordering, unlike a delete), so its progress
     *  just moves to the new key instead of being reset. */
    static void renameChessPuzzlegenCursor(Context context, String oldKey, String newKey) {
        int cursor = getChessPuzzlegenCursor(context, oldKey);
        android.content.SharedPreferences.Editor e = prefs(context).edit();
        e.remove("chess_puzzlegen_cursor_" + oldKey);
        if (cursor > 0) e.putInt("chess_puzzlegen_cursor_" + newKey, cursor);
        e.apply();
    }

    /** Whether the board keeps two independent sizes — one for the menu swiped up, one for
     *  swiped down — interpolating between them as the header drags, instead of one size
     *  applied uniformly regardless of header state. */
    static boolean getChessAutoResize(Context context) {
        return prefs(context).getBoolean("chess_auto_resize", false);
    }

    static void setChessAutoResize(Context context, boolean on) {
        prefs(context).edit().putBoolean("chess_auto_resize", on).apply();
    }

    /** User-picked board size (dp) for the header-swiped-up state, in auto-resize mode —
     *  {@code -1} means "no override yet, use the natural auto-fit size" (the 100% ceiling
     *  both states are capped at). */
    static int getChessSizeUpDp(Context context) {
        return prefs(context).getInt("chess_size_up_dp", -1);
    }

    static void setChessSizeUpDp(Context context, int dp) {
        prefs(context).edit().putInt("chess_size_up_dp", dp).apply();
    }

    /** Same as {@link #getChessSizeUpDp}, for the header-swiped-down state — {@code -1} means
     *  "use the default of 150% of that state's own natural auto-fit size, capped at the
     *  swiped-up ceiling". */
    static int getChessSizeDownDp(Context context) {
        return prefs(context).getInt("chess_size_down_dp", -1);
    }

    static void setChessSizeDownDp(Context context, int dp) {
        prefs(context).edit().putInt("chess_size_down_dp", dp).apply();
    }

    /** Whether solving a puzzle auto-advances to the next one in the queue a moment later. */
    static boolean getChessAutoNextPuzzle(Context context) {
        return prefs(context).getBoolean("chess_auto_next_puzzle", true);
    }

    static void setChessAutoNextPuzzle(Context context, boolean on) {
        prefs(context).edit().putBoolean("chess_auto_next_puzzle", on).apply();
    }

    /** Puzzle ids ever solved — backs the "Solved" badge on the puzzle-solving screen.
     *  Stored as one comma-joined string rather than a real set type since
     *  {@code SharedPreferences.getStringSet}'s mutation semantics are notoriously easy to
     *  get wrong (never mutate the returned set); a plain string is simpler to reason about
     *  at this size. */
    static boolean isChessPuzzleSolved(Context context, String puzzleId) {
        if (puzzleId == null) return false;
        String raw = prefs(context).getString("chess_solved_puzzle_ids", "");
        for (String id : raw.split(",")) if (id.equals(puzzleId)) return true;
        return false;
    }

    static void markChessPuzzleSolved(Context context, String puzzleId) {
        if (puzzleId == null || isChessPuzzleSolved(context, puzzleId)) return;
        String raw = prefs(context).getString("chess_solved_puzzle_ids", "");
        String next = raw.isEmpty() ? puzzleId : raw + "," + puzzleId;
        prefs(context).edit().putString("chess_solved_puzzle_ids", next).apply();
    }

    static void setDevLastHostId(Context context, String id) {
        prefs(context).edit().putString("dev_last_host", id).apply();
    }

    /** Dev hosts as an opaque JSON array of {@link DevHost} records (never the token). */
    static String getDevHostsJson(Context context) {
        return prefs(context).getString("dev_hosts", "[]");
    }

    static void setDevHostsJson(Context context, String json) {
        prefs(context).edit().putString("dev_hosts", json).apply();
    }

    /** Dev sync folder pairs as an opaque JSON array of {@link DevSyncPair} records,
     *  each carrying its own {@code host_id}. */
    static String getDevSyncPairsJson(Context context) {
        return prefs(context).getString("dev_sync_pairs", "[]");
    }

    static void setDevSyncPairsJson(Context context, String json) {
        prefs(context).edit().putString("dev_sync_pairs", json).apply();
    }

    /** Dev service accounts (GitHub/Vercel/Supabase) as an opaque JSON array of {@link DevAccount} records (never the token). */
    static String getDevAccountsJson(Context context) {
        return prefs(context).getString("dev_accounts", "[]");
    }

    static void setDevAccountsJson(Context context, String json) {
        prefs(context).edit().putString("dev_accounts", json).apply();
    }

    /** Absolute path of the vault directory, or null for the app-private default. */
    static String getVaultLocationPath(Context context) {
        return prefs(context).getString("vault_location_path", null);
    }

    static void setVaultLocationPath(Context context, String path) {
        if (path == null) {
            prefs(context).edit().remove("vault_location_path").apply();
        } else {
            prefs(context).edit().putString("vault_location_path", path).apply();
        }
    }

    /** One of "name" / "size" / "date". */
    static String getVaultSort(Context context) {
        return prefs(context).getString("vault_sort", "name");
    }

    static void setVaultSort(Context context, String sort) {
        prefs(context).edit().putString("vault_sort", sort).apply();
    }

    static boolean isVaultSortDesc(Context context) {
        return prefs(context).getBoolean("vault_sort_desc", false);
    }

    static void setVaultSortDesc(Context context, boolean desc) {
        prefs(context).edit().putBoolean("vault_sort_desc", desc).apply();
    }

    static int getVaultAutoLockSeconds(Context context) {
        return prefs(context).getInt("vault_autolock_seconds", 120);
    }

    static void setVaultAutoLockSeconds(Context context, int seconds) {
        prefs(context).edit().putInt("vault_autolock_seconds", seconds).apply();
    }

    static boolean isPinSet(Context context) {
        return prefs(context).getString("lock_pin_hash", null) != null;
    }

    static void setLockPin(Context context, String pin) {
        String salt = generateSalt();
        prefs(context).edit()
                .putString("lock_pin_salt", salt)
                .putString("lock_pin_hash", hashPin(pin, salt))
                .apply();
    }

    static boolean checkLockPin(Context context, String pin) {
        String salt = prefs(context).getString("lock_pin_salt", null);
        String storedHash = prefs(context).getString("lock_pin_hash", null);
        if (salt == null || storedHash == null) return false;
        return storedHash.equals(hashPin(pin, salt));
    }

    // --- per-lock PINs (fallback model) --------------------------------
    // A lock identified by <id> uses the master PIN above unless it has its own
    // custom PIN in "pin_hash_<id>" / "pin_salt_<id>". Section locks use their
    // Lock.area as the id; the per-app App lock uses "applock"; Settings uses
    // "settings".

    static boolean hasCustomPin(Context context, String id) {
        return prefs(context).getString("pin_hash_" + id, null) != null;
    }

    static void setCustomPin(Context context, String id, String pin) {
        String salt = generateSalt();
        prefs(context).edit()
                .putString("pin_salt_" + id, salt)
                .putString("pin_hash_" + id, hashPin(pin, salt))
                .apply();
    }

    static void clearCustomPin(Context context, String id) {
        prefs(context).edit()
                .remove("pin_salt_" + id)
                .remove("pin_hash_" + id)
                .apply();
    }

    /** True when this lock can prompt — it has a custom PIN, or a master PIN is set. */
    static boolean isPinSet(Context context, String id) {
        return hasCustomPin(context, id) || isPinSet(context);
    }

    /** Check {@code pin} against this lock's custom PIN, else the master PIN. */
    static boolean checkPin(Context context, String id, String pin) {
        if (hasCustomPin(context, id)) {
            String salt = prefs(context).getString("pin_salt_" + id, null);
            String storedHash = prefs(context).getString("pin_hash_" + id, null);
            if (salt == null || storedHash == null) return false;
            return storedHash.equals(hashPin(pin, salt));
        }
        return checkLockPin(context, pin);
    }

    // --- lock toggles ------------------------------------------------

    /** Global master switch. Off ⇒ no lock prompts anywhere; config is kept. */
    static boolean isLocksEnabled(Context context) {
        return prefs(context).getBoolean("locks_enabled", true);
    }

    static void setLocksEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("locks_enabled", enabled).apply();
    }

    /** Turning the master switch off wipes every lock setting — a clean reset. */
    static void wipeLockSettings(Context context) {
        SharedPreferences p = prefs(context);
        SharedPreferences.Editor e = p.edit();
        e.remove("lock_pin_hash").remove("lock_pin_salt")
                .remove("relock_seconds")
                .remove("applock_enabled").remove("settings_lock_enabled")
                .remove("locked_packages");
        for (String area : new String[]{"notes", "todos", "recorder", "apps", "search", "dev"}) {
            e.remove(area + "_locked").remove(area + "_unlock_until");
        }
        for (String key : p.getAll().keySet()) {
            if (key.startsWith("pin_hash_") || key.startsWith("pin_salt_")
                    || key.startsWith("relock_seconds_")
                    || key.startsWith("app_unlock_until_")) {
                e.remove(key);
            }
        }
        e.apply();
    }

    /** Settings gate. Absent ⇒ on whenever a master PIN exists (legacy behaviour). */
    static boolean isSettingsLockEnabled(Context context) {
        return prefs(context).getBoolean("settings_lock_enabled", isPinSet(context));
    }

    static void setSettingsLockEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("settings_lock_enabled", enabled).apply();
    }

    /** Per-app App lock. Absent ⇒ on whenever any app is in the locked list. */
    static boolean isApplockEnabled(Context context) {
        return prefs(context).getBoolean("applock_enabled", !getLockedPackages(context).isEmpty());
    }

    static void setApplockEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("applock_enabled", enabled).apply();
    }

    private static String generateSalt() {
        byte[] saltBytes = new byte[16];
        new java.security.SecureRandom().nextBytes(saltBytes);
        return android.util.Base64.encodeToString(saltBytes, android.util.Base64.NO_WRAP);
    }

    private static String hashPin(String pin, String salt) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            digest.update(salt.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] hashed = digest.digest(pin.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return android.util.Base64.encodeToString(hashed, android.util.Base64.NO_WRAP);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    // --- monitor mode (Noob = usage access, Nerd = accessibility) ---

    static final String MODE_NOOB = "noob";
    static final String MODE_NERD = "nerd";

    /**
     * Which foreground source drives the gates. Unset means an install from before modes existed:
     * it keeps working the way it did (Nerd) if the accessibility service is already on.
     */
    static String getMonitorMode(Context context) {
        String stored = prefs(context).getString("monitor_mode", null);
        if (stored == null) {
            stored = AppMonitorService.isEnabled(context) ? MODE_NERD : MODE_NOOB;
            prefs(context).edit().putString("monitor_mode", stored).apply();
        }
        return stored;
    }

    static boolean isNerdMode(Context context) {
        return MODE_NERD.equals(getMonitorMode(context));
    }

    static void setMonitorMode(Context context, String mode) {
        prefs(context).edit().putString("monitor_mode", mode).apply();
    }

    // --- nerd extras (need WRITE_SECURE_SETTINGS) ---

    static Set<String> getBankingPackages(Context context) {
        Set<String> stored = prefs(context).getStringSet("banking_packages", null);
        return stored != null ? new HashSet<>(stored) : new HashSet<>();
    }

    static void setBankingPackages(Context context, Set<String> packages) {
        prefs(context).edit().putStringSet("banking_packages", packages).apply();
    }

    static Set<String> getMonochromePackages(Context context) {
        Set<String> stored = prefs(context).getStringSet("monochrome_packages", null);
        return stored != null ? new HashSet<>(stored) : new HashSet<>();
    }

    static void setMonochromePackages(Context context, Set<String> packages) {
        prefs(context).edit().putStringSet("monochrome_packages", packages).apply();
    }

    static final String MONO_APPS = "apps";
    static final String MONO_ALL = "all";
    static final String MONO_OFF = "off";

    /** "all": greyscale the whole screen, always. "apps": only while a chosen app is open. "off": never. */
    static String getMonochromeMode(Context context) {
        return prefs(context).getString("monochrome_mode", MONO_APPS);
    }

    static String monochromeLabel(Context context) {
        String mode = Config.getMonochromeMode(context);
        if (Config.MONO_ALL.equals(mode)) return "Whole screen";
        if (Config.MONO_OFF.equals(mode)) return "Off";
        return String.valueOf(Config.getMonochromePackages(context).size());
    }

    static void setMonochromeMode(Context context, String mode) {
        prefs(context).edit().putString("monochrome_mode", mode).apply();
    }

    /** True while Plain has switched its own accessibility service off for a banking app. */
    static boolean isA11ySuspended(Context context) {
        return prefs(context).getBoolean("a11y_suspended", false);
    }

    static void setA11ySuspended(Context context, boolean suspended) {
        prefs(context).edit().putBoolean("a11y_suspended", suspended).apply();
    }

    /** "enabled,type" of the system colour correction from before monochrome was applied; null when idle. */
    static String getMonoSaved(Context context) {
        return prefs(context).getString("mono_saved", null);
    }

    static void setMonoSaved(Context context, String saved) {
        SharedPreferences.Editor edit = prefs(context).edit();
        if (saved == null) edit.remove("mono_saved"); else edit.putString("mono_saved", saved);
        edit.apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}

