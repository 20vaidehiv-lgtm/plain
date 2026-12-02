package com.plainphone.app;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * Values saved under a name, for flows to start from: a list of people, a usual message. Kept in
 * the app's own storage as plain text, so nothing secret belongs in one.
 */
final class AutoVars {

    private AutoVars() {}

    private static final String FILE = "automation_vars.json";
    static final int MAX_VARIABLES = 200;
    static final int MAX_VALUE = 20_000;

    /** All saved variables, by name. */
    static synchronized Map<String, String> all(Context c) {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            byte[] bytes = Files.readAllBytes(new File(c.getFilesDir(), FILE).toPath());
            JSONObject o = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (Iterator<String> i = o.keys(); i.hasNext(); ) names.add(i.next());
            for (String name : names) out.put(name, o.optString(name));
        } catch (IOException | JSONException ignored) {
        }
        return out;
    }

    /** Saves a variable. Returns false when the name or value cannot be kept. */
    static synchronized boolean put(Context c, String name, String value) {
        if (!AutoScript.validName(name) || value == null || value.length() > MAX_VALUE) return false;
        Map<String, String> all = all(c);
        if (!all.containsKey(name) && all.size() >= MAX_VARIABLES) return false;
        all.put(name, value);
        return write(c, all);
    }

    static synchronized void remove(Context c, String name) {
        Map<String, String> all = all(c);
        if (all.remove(name) != null) write(c, all);
    }

    private static boolean write(Context c, Map<String, String> all) {
        try {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, String> e : all.entrySet()) o.put(e.getKey(), e.getValue());
            File target = new File(c.getFilesDir(), FILE);
            File fresh = new File(c.getFilesDir(), FILE + ".new");
            try (OutputStream out = new FileOutputStream(fresh)) {
                out.write(o.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!fresh.renameTo(target)) throw new IOException("could not replace " + FILE);
            return true;
        } catch (IOException | JSONException e) {
            android.util.Log.w("Automation", "variables not saved", e);
            return false;
        }
    }
}
