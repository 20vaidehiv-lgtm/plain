package com.plainphone.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Short commands for search: one word that opens an app ("gpt" for ChatGPT) or runs a flow, with
 * what follows the word filling the flow's inputs ("gpt reply with works"). Typing never runs
 * anything: a command is a row to pick, and a flow still asks before it runs.
 */
final class AutoCommands {

    private AutoCommands() {}

    static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_-]{0,19}");
    /** Words search already uses. */
    private static final String[] RESERVED = {"todo", "note"};
    private static final String FILE = "automation_commands.json";

    // ------------------------------------------------------------------ names

    /** The command a typed word is, or null when it cannot be one. */
    static String asName(String word) {
        String w = word == null ? "" : word.trim().toLowerCase(Locale.ROOT);
        return NAME.matcher(w).matches() ? w : null;
    }

    /** Why a name cannot be used for a command, or null when it can. */
    static String refuse(Context c, String name, String exceptFlowId) {
        if (name == null || !NAME.matcher(name).matches()) {
            return "Use lower case letters, numbers, - and _, starting with a letter";
        }
        for (String r : RESERVED) if (r.equals(name)) return "\"" + name + "\" is already a search word";
        if (aliases(c).containsKey(name)) return "\"" + name + "\" already opens an app";
        for (AutoScript s : flows(c)) {
            if (name.equals(s.command) && !s.id.equals(exceptFlowId)) {
                return "\"" + name + "\" already runs " + s.name;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ app commands

    private static long aliasStamp = -1;
    private static Map<String, String> aliasCache = new TreeMap<>();

    /** Command to package name, by command. Search asks on every key, so the file is read when it changes. */
    static synchronized Map<String, String> aliases(Context c) {
        File file = new File(c.getFilesDir(), FILE);
        long stamp = file.lastModified() * 31 + file.length();
        if (stamp != aliasStamp) {
            aliasCache = readAliases(c);
            aliasStamp = stamp;
        }
        return new TreeMap<>(aliasCache);
    }

    private static Map<String, String> readAliases(Context c) {
        Map<String, String> out = new TreeMap<>();
        try {
            byte[] bytes = Files.readAllBytes(new File(c.getFilesDir(), FILE).toPath());
            JSONObject o = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String k = i.next();
                if (NAME.matcher(k).matches()) out.put(k, o.optString(k));
            }
        } catch (IOException | JSONException ignored) {
        }
        return out;
    }

    static synchronized boolean putAlias(Context c, String name, String pkg) {
        if (!NAME.matcher(name).matches() || pkg == null || pkg.isEmpty()) return false;
        Map<String, String> all = aliases(c);
        all.put(name, pkg);
        return write(c, all);
    }

    static synchronized void removeAlias(Context c, String name) {
        Map<String, String> all = aliases(c);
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
            android.util.Log.w("Automation", "commands not saved", e);
            return false;
        }
    }

    // ------------------------------------------------------------------ flow commands

    private static long stamp = -1;
    private static List<AutoScript> cached = new ArrayList<>();

    /** The flows, read again only when the file has changed: search asks on every key. */
    private static synchronized List<AutoScript> flows(Context c) {
        File f = new File(c.getFilesDir(), "automations.json");
        long now = f.lastModified() * 31 + f.length();
        if (now != stamp) {
            cached = AutoStore.all(c);
            stamp = now;
        }
        return cached;
    }

    static AutoScript flowFor(Context c, String name) {
        for (AutoScript s : flows(c)) if (name.equals(s.command)) return s;
        return null;
    }

    // ------------------------------------------------------------------ search rows

    /** The rows for what is typed: nothing unless its first word is a command. */
    static List<SearchResult> results(Context a, String typed) {
        List<SearchResult> out = new ArrayList<>();
        String raw = typed == null ? "" : typed.trim();
        if (raw.isEmpty()) return out;
        int space = firstSpace(raw);
        String word = asName(space < 0 ? raw : raw.substring(0, space));
        String rest = space < 0 ? "" : raw.substring(space).trim();
        if (word == null) return out;

        AutoScript flow = flowFor(a, word);
        if (flow != null) {
            String detail = flow.inputs().isEmpty() ? "Flow" : "Flow · asks for " + String.join(", ", flow.inputs());
            out.add(new SearchResult(SearchResult.Kind.ACTION,
                    "Run " + flow.name + (rest.isEmpty() ? "" : ": " + rest), detail, 0,
                    () -> DeviceSearch.inActivity(a, act -> runFlow(act, flow, rest))));
        }
        if (!rest.isEmpty()) return out;
        for (Map.Entry<String, String> e : aliases(a).entrySet()) {
            boolean exact = e.getKey().equals(word);
            if (!exact && !e.getKey().startsWith(word)) continue;
            ResolveInfo info = launcher(a, e.getValue());
            if (info == null) continue;
            String label = info.loadLabel(a.getPackageManager()).toString();
            out.add(new SearchResult(SearchResult.Kind.ACTION, "Open " + label, "Command " + e.getKey(),
                    exact ? 0 : 1, () -> DeviceSearch.inActivity(a, act -> new AppRepository(a).launch(act, info))));
        }
        return out;
    }

    private static int firstSpace(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isWhitespace(s.charAt(i))) return i;
        return -1;
    }

    private static ResolveInfo launcher(Context c, String pkg) {
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
        List<ResolveInfo> found = c.getPackageManager().queryIntentActivities(main, 0);
        return found.isEmpty() ? null : found.get(0);
    }

    /** Opens the flow with the typed values in its inputs; it asks before it runs. */
    private static void runFlow(Activity a, AutoScript flow, String args) {
        a.startActivity(new Intent(a, AutoScriptActivity.class)
                .putExtra(AutoScriptActivity.EXTRA_ID, flow.id)
                .putExtra(AutoScriptActivity.EXTRA_ARGS, args)
                .putExtra(AutoScriptActivity.EXTRA_RUN, !args.isEmpty() || flow.inputs().isEmpty()));
    }

    // ------------------------------------------------------------------ what follows the command

    /** The values the words after a command stand for, or why they cannot. */
    static final class Args {
        /** Input name to text; the rows go under {@link AutoScript#ROWS}. */
        final Map<String, String> values = new LinkedHashMap<>();
        String error;
    }

    private static String saved(Map<String, String> saved, String name) {
        for (Map.Entry<String, String> e : saved.entrySet()) {
            if (e.getKey().equalsIgnoreCase(name)) return e.getValue();
        }
        return null;
    }

    /** "@team" for a saved variable called team, else the text itself. */
    private static String expand(String cell, Map<String, String> saved) {
        String c = cell.trim();
        if (c.startsWith("@") && c.length() > 1) {
            String v = saved(saved, c.substring(1));
            if (v != null) return v;
        }
        return c;
    }

    /**
     * Fits the text after a command to the flow's inputs. Several values are divided by "|", in the
     * order the inputs are used. A flow that runs once per row takes rows divided by ";". A list
     * input takes names divided by commas. "@name" stands for a saved variable.
     */
    static Args args(AutoScript s, String text, Map<String, String> saved) {
        Args out = new Args();
        String args = text == null ? "" : text.trim();
        if (args.isEmpty()) return out;
        List<String> inputs = s.inputs();
        List<String> rowNames = s.rowNames();
        if (inputs.isEmpty()) {
            out.error = "This flow takes no values";
            return out;
        }
        if (rowNames.size() > 1) {
            StringBuilder rows = new StringBuilder();
            for (String part : args.split(";")) {
                String p = part.trim();
                if (p.isEmpty()) continue;
                if (p.startsWith("@") && saved(saved, p.substring(1)) != null) {
                    rows.append(saved(saved, p.substring(1)).trim()).append('\n');
                    continue;
                }
                List<String> cells = new ArrayList<>();
                for (String cell : p.split("\\|", -1)) cells.add(expand(cell, saved));
                rows.append(String.join(" | ", cells)).append('\n');
            }
            out.values.put(AutoScript.ROWS, rows.toString().trim());
            return out;
        }
        String[] cells = inputs.size() == 1 ? new String[]{args} : args.split("\\|", -1);
        if (cells.length > inputs.size()) {
            out.error = "This flow takes " + inputs.size() + " value" + (inputs.size() == 1 ? "" : "s")
                    + ": " + String.join(" | ", inputs);
            return out;
        }
        for (int i = 0; i < cells.length; i++) {
            String name = inputs.get(i);
            String value = expand(cells[i], saved);
            if (rowNames.size() == 1 && rowNames.get(0).equals(name) && value.equals(cells[i].trim())) {
                // A list: names divided by commas, one per line.
                List<String> items = new ArrayList<>();
                for (String item : value.split(",")) if (!item.trim().isEmpty()) items.add(item.trim());
                value = String.join("\n", items);
            }
            if (!value.trim().isEmpty()) out.values.put(name, value);
        }
        return out;
    }
}
