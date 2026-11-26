package com.plainphone.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What Stage remembers: its windows, dock, last used computer and how it shows tips and art. */
final class StageStore {

    static final String ART_CARD = "card", ART_WALLPAPER = "wallpaper", ART_OFF = "off";
    /** Dock entries that are not windows. */
    static final String DOCK_SYNC = "sync", DOCK_APPS = "apps";

    private static final String DEFAULT_DOCK = "shell,screen,perf,web,sync";

    private StageStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("stage", Context.MODE_PRIVATE);
    }

    static StageModel load(Context c) {
        return StageModel.parse(prefs(c).getString("workspace", null));
    }

    static void save(Context c, StageModel model) {
        prefs(c).edit().putString("workspace", model.serialize()).apply();
    }

    /** The dock's entries, left to right. The app library tile always follows them. */
    static List<String> dock(Context c) {
        List<String> out = new ArrayList<>();
        for (String id : Arrays.asList(prefs(c).getString("dock", DEFAULT_DOCK).split(","))) {
            if (DOCK_SYNC.equals(id) || StageKind.of(id) != null) out.add(id);
        }
        return out;
    }

    static void setDock(Context c, List<String> ids) {
        prefs(c).edit().putString("dock", String.join(",", ids)).apply();
    }

    static String lastHost(Context c) {
        return prefs(c).getString("last_host", null);
    }

    static void setLastHost(Context c, String id) {
        prefs(c).edit().putString("last_host", id).apply();
    }

    static boolean glanceCard(Context c) {
        return prefs(c).getBoolean("glance", true);
    }

    static void setGlanceCard(Context c, boolean on) {
        prefs(c).edit().putBoolean("glance", on).apply();
    }

    /** Where the home art shows. Art switched off for the app as a whole stays off here. */
    static String artPlace(Context c) {
        if ("off".equals(Config.getArtMode(c))) return ART_OFF;
        return prefs(c).getString("art", ART_CARD);
    }

    static void setArtPlace(Context c, String place) {
        prefs(c).edit().putString("art", place).apply();
    }
}
