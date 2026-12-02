package com.plainphone.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A recorded flow: steps to repeat in other apps. Text in {braces} is an input, filled in when
 * the flow runs. Some steps open and close blocks (if, repeat, while) that hold other steps.
 */
final class AutoScript {

    enum Kind {
        /** Start an app from its first screen. */
        LAUNCH,
        TAP, LONG_TAP, TYPE, SCROLL_DOWN, SCROLL_UP,
        /** Pause for a number of milliseconds. */
        WAIT,
        /** Stop unless something showing exactly this text is on screen. */
        CHECK,
        /** Run the steps up to ELSE or END only if this text is (or is not) on screen. */
        IF_SEEN, IF_MISSING,
        /** The other half of an IF. */
        ELSE,
        /** Closes the nearest open block. */
        END,
        /** Run the steps up to END this many times. */
        REPEAT,
        /** Run the steps up to END again and again while this text is (or is not) on screen. */
        WHILE_SEEN, WHILE_MISSING,
        /** A JavaScript program in {@link Step#value}. */
        SCRIPT
    }

    static boolean opensBlock(Kind k) {
        return k == Kind.IF_SEEN || k == Kind.IF_MISSING || k == Kind.REPEAT
                || k == Kind.WHILE_SEEN || k == Kind.WHILE_MISSING;
    }

    static boolean isIf(Kind k) {
        return k == Kind.IF_SEEN || k == Kind.IF_MISSING;
    }

    static boolean isWhile(Kind k) {
        return k == Kind.WHILE_SEEN || k == Kind.WHILE_MISSING;
    }

    /** Steps that look at the screen and answer yes or no. */
    static boolean isCondition(Kind k) {
        return isIf(k) || isWhile(k);
    }

    /** Steps that are about the flow itself and never touch an app. */
    static boolean isStructure(Kind k) {
        return opensBlock(k) || k == Kind.ELSE || k == Kind.END;
    }

    /** What marks out one element on a screen. Any part may be empty. */
    static final class Target {
        String id = "", label = "", desc = "", cls = "";
        /** Where it was when recorded, to choose between equals; -1 if unknown. */
        int x = -1, y = -1;
        /** For scripts, not saved: a name that may be the element's text or its description. */
        String any = "";
    }

    static final class Step {
        Kind kind;
        String app = "";
        Target target = new Target();
        /**
         * TYPE: what to type. CHECK, IF, WHILE: what must be showing. WAIT: milliseconds.
         * REPEAT: how many times. SCRIPT: the program.
         */
        String value = "";

        Step(Kind kind, String app) {
            this.kind = kind;
            this.app = app == null ? "" : app;
        }
    }

    String id, name;
    final List<Step> steps = new ArrayList<>();
    /**
     * The inputs that take one value per run, separated by commas; empty for none. One name: its
     * field holds a value per line. Several: one field holds a row per line, a value for each
     * name in it, divided by "|".
     */
    String each = "";
    /** The word that runs this flow from search; empty for none. */
    String command = "";

    /** Key of the text holding the rows, in the values a run is started with. */
    static final String ROWS = "\n";

    /** Most runs one start may make. */
    static final int MAX_RUNS = 20;

    AutoScript(String id, String name) {
        this.id = id;
        this.name = name;
    }

    private static final Pattern INPUT = Pattern.compile("\\{([A-Za-z][A-Za-z0-9_ ]{0,30})\\}");
    private static final Pattern VARS_DOT = Pattern.compile("\\bvars\\.([A-Za-z][A-Za-z0-9_]{0,30})\\b");
    private static final Pattern VARS_INDEX =
            Pattern.compile("\\bvars\\[\\s*[\"']([A-Za-z][A-Za-z0-9_ ]{0,30})[\"']\\s*\\]");

    /** Whether a name can be an input or a saved variable. */
    static boolean validName(String name) {
        return name != null && INPUT.matcher("{" + name + "}").matches();
    }

    /** The names in {braces} anywhere in the steps, and the vars.name of scripts, in order of use. */
    List<String> inputs() {
        Set<String> out = new LinkedHashSet<>();
        for (Step s : steps) {
            if (s.kind == Kind.SCRIPT) {
                for (Pattern p : new Pattern[]{VARS_DOT, VARS_INDEX}) {
                    Matcher m = p.matcher(s.value);
                    while (m.find()) out.add(m.group(1));
                }
                continue;
            }
            for (String text : new String[]{s.value, s.target.label, s.target.desc}) {
                Matcher m = INPUT.matcher(text);
                while (m.find()) out.add(m.group(1));
            }
        }
        return new ArrayList<>(out);
    }

    /** Whether the text holds an input. */
    static boolean hasInput(String text) {
        return INPUT.matcher(text).find();
    }

    /** {@code text} with each {name} replaced; a name without a value is left as it is. */
    static String fill(String text, Map<String, String> values) {
        Matcher m = INPUT.matcher(text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String v = values.get(m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(v == null ? m.group() : v));
        }
        m.appendTail(out);
        return out.toString();
    }

    /**
     * Turns something typed while recording into an input: every step that typed it, or tapped an
     * element named after it, now uses {name}. Returns how many places changed.
     */
    int makeInput(String recorded, String name) {
        if (recorded == null || recorded.trim().isEmpty() || !validName(name)) {
            return 0;
        }
        int changed = 0;
        String input = "{" + name + "}";
        for (Step s : steps) {
            if ((s.kind == Kind.TYPE || s.kind == Kind.CHECK) && s.value.equals(recorded)) {
                s.value = input;
                changed++;
            }
            // Only a name that is the text, whole: part of a longer label is something else.
            if (s.target.label.trim().equalsIgnoreCase(recorded.trim())) {
                s.target.label = input;
                changed++;
            }
            if (s.target.desc.trim().equalsIgnoreCase(recorded.trim())) {
                s.target.desc = input;
                changed++;
            } else if (s.target.label.equals(input)
                    && s.target.desc.toLowerCase().contains(recorded.trim().toLowerCase())) {
                // "Name, online": a description of the one recorded, no use for anyone else.
                s.target.desc = "";
            }
        }
        return changed;
    }

    // ------------------------------------------------------------------ runs and rows

    /** The inputs that repeat the flow, in order: those of {@link #each} that the steps use. */
    List<String> rowNames() {
        List<String> used = inputs();
        List<String> out = new ArrayList<>();
        for (String n : each.split(",")) {
            n = n.trim();
            if (!n.isEmpty() && used.contains(n) && !out.contains(n)) out.add(n);
        }
        return out;
    }

    /** The cells of one line of rows. */
    static List<String> cells(String line) {
        List<String> out = new ArrayList<>();
        for (String cell : line.split("[|\\t]", -1)) out.add(cell.trim());
        return out;
    }

    /**
     * What is wrong with the rows, in words, or null. Only meaningful when several inputs take
     * a value per run.
     */
    String check(Map<String, String> values) {
        List<String> names = rowNames();
        if (names.size() < 2) return null;
        String text = values.get(ROWS);
        int n = 0;
        for (String line : (text == null ? "" : text).split("\\r?\\n")) {
            n++;
            if (line.trim().isEmpty()) continue;
            List<String> cells = cells(line);
            if (cells.size() != names.size()) {
                return "Line " + n + " needs " + names.size() + " values: " + String.join(" | ", names);
            }
            for (String c : cells) if (c.isEmpty()) return "Line " + n + " has an empty value";
        }
        return null;
    }

    /**
     * The values for each run: one run, or one per non-empty line of the {@link #each} input (or
     * per row, when several inputs take a value per run). Lines seen before are left out.
     */
    List<Map<String, String>> runs(Map<String, String> values) {
        List<Map<String, String>> out = new ArrayList<>();
        List<String> names = rowNames();
        Map<String, String> base = new LinkedHashMap<>(values);
        base.remove(ROWS);
        if (names.isEmpty()) {
            out.add(base);
            return out;
        }
        String list = values.get(names.size() == 1 ? names.get(0) : ROWS);
        Set<String> seen = new LinkedHashSet<>();
        for (String line : (list == null ? "" : list).split("\\r?\\n")) {
            if (!line.trim().isEmpty()) seen.add(line.trim());
        }
        for (String item : seen) {
            Map<String, String> one = new LinkedHashMap<>(base);
            if (names.size() == 1) {
                one.put(names.get(0), item);
            } else {
                List<String> cells = cells(item);
                if (cells.size() != names.size()) continue;
                for (int i = 0; i < names.size(); i++) one.put(names.get(i), cells.get(i));
            }
            out.add(one);
        }
        return out;
    }

    // ------------------------------------------------------------------ blocks

    /** How the blocks of a flow nest. Arrays are indexed by step. */
    static final class Blocks {
        /** For an opener or an ELSE: its END. For an END: itself. */
        final int[] end;
        /** For an IF: its ELSE, or -1. */
        final int[] elseAt;
        /** For an ELSE or an END: what opened it. */
        final int[] opener;
        /** How many blocks the step is inside, for indenting. */
        final int[] depth;

        Blocks(int n) {
            end = new int[n];
            elseAt = new int[n];
            opener = new int[n];
            depth = new int[n];
            java.util.Arrays.fill(end, -1);
            java.util.Arrays.fill(elseAt, -1);
            java.util.Arrays.fill(opener, -1);
        }
    }

    /** The nesting of the steps' blocks, or null when a block is left open, closed twice or mixed up. */
    static Blocks blocks(List<Step> steps) {
        Blocks b = new Blocks(steps.size());
        java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
        for (int i = 0; i < steps.size(); i++) {
            Kind k = steps.get(i).kind;
            if (opensBlock(k)) {
                b.depth[i] = open.size();
                open.push(i);
            } else if (k == Kind.ELSE) {
                if (open.isEmpty() || !isIf(steps.get(open.peek()).kind) || b.elseAt[open.peek()] >= 0) return null;
                b.opener[i] = open.peek();
                b.elseAt[open.peek()] = i;
                b.depth[i] = open.size() - 1;
            } else if (k == Kind.END) {
                if (open.isEmpty()) return null;
                int o = open.pop();
                b.opener[i] = o;
                b.end[o] = i;
                b.end[i] = i;
                if (b.elseAt[o] >= 0) b.end[b.elseAt[o]] = i;
                b.depth[i] = open.size();
            } else {
                b.depth[i] = open.size();
            }
        }
        return open.isEmpty() ? b : null;
    }

    /** Whether every block is opened and closed properly. */
    boolean balanced() {
        return blocks(steps) != null;
    }

    /** Takes the block that step {@code at} belongs to out of the flow, leaving what was inside. */
    void removeBlock(int at) {
        Blocks b = blocks(steps);
        if (b == null) return;
        Kind k = steps.get(at).kind;
        int open = opensBlock(k) ? at : (k == Kind.ELSE || k == Kind.END) ? b.opener[at] : -1;
        if (open < 0) return;
        List<Integer> marks = new ArrayList<>();
        marks.add(open);
        if (b.elseAt[open] >= 0) marks.add(b.elseAt[open]);
        marks.add(b.end[open]);
        for (int i = marks.size() - 1; i >= 0; i--) steps.remove((int) marks.get(i));
    }

    // ------------------------------------------------------------------ storage

    JSONObject toJson() throws JSONException {
        JSONArray list = new JSONArray();
        for (Step s : steps) {
            Target t = s.target;
            list.put(new JSONObject().put("kind", s.kind.name()).put("app", s.app).put("value", s.value)
                    .put("id", t.id).put("label", t.label).put("desc", t.desc).put("cls", t.cls)
                    .put("x", t.x).put("y", t.y));
        }
        return new JSONObject().put("id", id).put("name", name).put("each", each).put("command", command)
                .put("steps", list);
    }

    static AutoScript fromJson(JSONObject o) throws JSONException {
        AutoScript script = new AutoScript(o.getString("id"), o.optString("name"));
        script.each = o.optString("each");
        script.command = o.optString("command");
        JSONArray list = o.optJSONArray("steps");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject j = list.getJSONObject(i);
            Kind kind;
            try {
                kind = Kind.valueOf(j.optString("kind"));
            } catch (IllegalArgumentException e) {
                // A script missing one of its steps must not run as if complete.
                throw new JSONException("unknown step");
            }
            Step s = new Step(kind, j.optString("app"));
            s.value = j.optString("value");
            s.target.id = j.optString("id");
            s.target.label = j.optString("label");
            s.target.desc = j.optString("desc");
            s.target.cls = j.optString("cls");
            s.target.x = j.optInt("x", -1);
            s.target.y = j.optInt("y", -1);
            script.steps.add(s);
        }
        if (!script.balanced()) throw new JSONException("blocks do not match");
        return script;
    }
}
