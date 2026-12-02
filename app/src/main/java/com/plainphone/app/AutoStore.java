package com.plainphone.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** The recorded flows, kept in the app's own storage. */
final class AutoStore {

    private AutoStore() {}

    private static final String FILE = "automations.json";

    static synchronized List<AutoScript> all(Context c) {
        List<AutoScript> out = new ArrayList<>();
        try {
            byte[] bytes = Files.readAllBytes(new File(c.getFilesDir(), FILE).toPath());
            JSONArray a = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                try {
                    out.add(AutoScript.fromJson(a.getJSONObject(i)));
                } catch (JSONException ignored) {
                }
            }
        } catch (IOException | JSONException ignored) {
        }
        return out;
    }

    static AutoScript find(Context c, String id) {
        for (AutoScript s : all(c)) if (s.id.equals(id)) return s;
        return null;
    }

    static synchronized void save(Context c, AutoScript script) {
        List<AutoScript> list = all(c);
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(script.id)) {
                list.set(i, script);
                found = true;
            }
        }
        if (!found) list.add(script);
        write(c, list);
    }

    static synchronized void remove(Context c, String id) {
        List<AutoScript> list = all(c);
        list.removeIf(s -> s.id.equals(id));
        write(c, list);
    }

    private static void write(Context c, List<AutoScript> list) {
        try {
            JSONArray a = new JSONArray();
            for (AutoScript s : list) a.put(s.toJson());
            File target = new File(c.getFilesDir(), FILE);
            File fresh = new File(c.getFilesDir(), FILE + ".new");
            try (OutputStream out = new FileOutputStream(fresh)) {
                out.write(a.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!fresh.renameTo(target)) throw new IOException("could not replace " + FILE);
        } catch (IOException | JSONException e) {
            android.util.Log.w("Automation", "scripts not saved", e);
        }
    }
}
