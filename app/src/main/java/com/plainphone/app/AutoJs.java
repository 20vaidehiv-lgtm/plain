package com.plainphone.app;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs the JavaScript of a script step. QuickJS runs as a program of its own; this talks to it
 * over its input and output, one line of JSON each way (see assets/automation/bridge.js), and
 * does what it asks through an {@link Api}. The script reaches nothing but that API.
 *
 * <p>The script is the user's own code. It runs with Plain's own rights, so it is never run without
 * the user pressing Run, and what is checked before it runs is a guard against accidents, not a
 * wall against a hostile script.
 */
final class AutoJs {

    private AutoJs() {}

    /** What a script may do. Called off the main thread, one call at a time. */
    interface Api {
        /** The command's answer: null, a Boolean, a Number, a String or a JSONArray. */
        Object call(String command, JSONObject args) throws Exception;
    }

    /** A command that could not be done; the script gets an error with this message. */
    static final class Failure extends Exception {
        Failure(String message) {
            super(message);
        }
    }

    static final class Result {
        final boolean ok;
        final String message;
        final List<String> log;

        Result(boolean ok, String message, List<String> log) {
            this.ok = ok;
            this.message = message;
            this.log = log;
        }
    }

    /** A run in progress, for ending it from outside. */
    static final class Run {
        private volatile boolean aborted;
        private volatile boolean abortedByTime;
        private volatile Process process;

        void abort() {
            aborted = true;
            Process p = process;
            if (p != null) p.destroyForcibly();
        }
    }

    /** Longest a whole script may run, and most things it may ask for. */
    static final long LIMIT_MS = 10 * 60_000L;
    static final int MAX_COMMANDS = 3_000;
    static final int MAX_SOURCE = 20_000;
    private static final int MAX_LOG_LINES = 60;
    private static final int MAX_LINE = 300;

    // ------------------------------------------------------------------ before it runs

    private static final Pattern FORBIDDEN = Pattern.compile(
            "\\b(import|require|eval|Function|globalThis|std|os|constructor|prototype|__proto__"
                    + "|Reflect|Proxy|WebAssembly|Worker|SharedArrayBuffer|Atomics|XMLHttpRequest|fetch)\\b");

    /**
     * Why the source may not run, or null. Keeps a script from reaching QuickJS's own file and
     * system modules by accident, for instance when pasted from somewhere else.
     */
    static String guard(String source) {
        if (source == null || source.trim().isEmpty()) return "the script is empty";
        if (source.length() > MAX_SOURCE) return "the script is longer than " + MAX_SOURCE + " characters";
        Matcher m = FORBIDDEN.matcher(source);
        if (m.find()) return "scripts may not use \"" + m.group(1) + "\"";
        return null;
    }

    private static final Pattern OPENS = Pattern.compile("\\bopen\\(\\s*([\"'])(.+?)\\1\\s*\\)");

    /** The apps a script names to open, as written, so they can be unlocked before it runs. */
    static List<String> openedApps(String source) {
        List<String> out = new ArrayList<>();
        Matcher m = OPENS.matcher(source == null ? "" : source);
        while (m.find()) if (!out.contains(m.group(2))) out.add(m.group(2));
        return out;
    }

    // ------------------------------------------------------------------ running

    /**
     * Starts a script on a thread of its own and reports how it ended on that thread.
     *
     * @param init what the script starts with: {vars, saved, run, count}
     */
    static void start(Context ctx, String source, JSONObject init, Api api, Run run,
                      java.util.function.Consumer<Result> done) {
        String why = guard(source);
        if (why != null) {
            done.accept(new Result(false, "Script: " + why, new ArrayList<>()));
            return;
        }
        Thread t = new Thread(() -> {
            Result r;
            try {
                File dir = new File(ctx.getFilesDir(), "automation");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no work folder");
                File bridge = new File(dir, "bridge.js");
                File script = new File(dir, "script.js");
                try (InputStream in = ctx.getAssets().open("automation/bridge.js")) {
                    java.nio.file.Files.copy(in, bridge.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                java.nio.file.Files.write(script.toPath(), source.getBytes(StandardCharsets.UTF_8));
                r = execute(command(ctx, bridge, script), dir, init, api, run, LIMIT_MS);
            } catch (IOException | RuntimeException e) {
                r = new Result(false, "Script could not start: " + e.getMessage(), new ArrayList<>());
            }
            done.accept(r);
        }, "automation-script");
        t.setDaemon(true);
        t.start();
    }

    /** `exec` keeps one process, so ending it ends everything. */
    static List<String> command(Context ctx, File bridge, File script) {
        List<String> cmd = new ArrayList<>();
        cmd.add("sh");
        cmd.add("-c");
        cmd.add("exec \"$0\" \"$@\"");
        cmd.add(ctx.getApplicationInfo().nativeLibraryDir + "/libqjs.so");
        cmd.add("-m");
        cmd.add(bridge.getPath());
        cmd.add(script.getPath());
        return cmd;
    }

    /** Runs the command, which must speak the bridge's protocol, until the script ends. Blocking. */
    static Result execute(List<String> command, File dir, JSONObject init, Api api, Run run, long limitMs) {
        List<String> log = new ArrayList<>();
        Process process;
        try {
            process = new ProcessBuilder(command).directory(dir).start();
        } catch (IOException e) {
            return new Result(false, "Script could not start: " + e.getMessage(), log);
        }
        run.process = process;
        if (run.aborted) process.destroyForcibly();

        StringBuilder errors = new StringBuilder();
        Thread reader = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (errors.length() < 600) errors.append(line).append(' ');
                }
            } catch (IOException ignored) {
            }
        }, "automation-script-errors");
        reader.setDaemon(true);
        reader.start();

        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(limitMs);
                run.abortedByTime = true;
                process.destroyForcibly();
            } catch (InterruptedException ignored) {
            }
        }, "automation-script-limit");
        watchdog.setDaemon(true);
        watchdog.start();

        String stopped = null;
        String error = null;
        boolean finished = false;
        int commands = 0;
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            OutputStream out = process.getOutputStream();
            write(out, init);
            String line;
            while ((line = in.readLine()) != null) {
                JSONObject o;
                try {
                    o = new JSONObject(line);
                } catch (JSONException e) {
                    addLog(log, line);   // something printed past the bridge
                    continue;
                }
                if (o.has("done")) {
                    finished = true;
                    error = o.has("error") ? o.optString("error") : null;
                    break;
                }
                String c = o.optString("c");
                JSONObject a = o.optJSONObject("a") == null ? new JSONObject() : o.optJSONObject("a");
                if (++commands > MAX_COMMANDS) {
                    stopped = "the script asked for too much (" + MAX_COMMANDS + " commands)";
                    break;
                }
                if (c.equals("log")) {
                    addLog(log, a.optString("m"));
                    write(out, new JSONObject().put("ok", true));
                    continue;
                }
                if (c.equals("stop")) {
                    stopped = a.optString("m").isEmpty() ? "the script stopped the flow" : a.optString("m");
                    break;
                }
                JSONObject reply = new JSONObject();
                try {
                    Object v = api.call(c, a);
                    reply.put("ok", true).put("v", v == null ? JSONObject.NULL : v);
                } catch (Failure f) {
                    reply.put("ok", false).put("why", String.valueOf(f.getMessage()));
                } catch (InterruptedException e) {
                    stopped = "stopped";
                    break;
                } catch (Exception e) {
                    reply.put("ok", false).put("why", "internal error: " + e);
                }
                write(out, reply);
            }
        } catch (IOException | JSONException e) {
            if (!run.aborted && !run.abortedByTime) error = "lost the script: " + e.getMessage();
        } finally {
            watchdog.interrupt();
            process.destroyForcibly();
            try {
                process.waitFor();
                reader.join(500);
            } catch (InterruptedException ignored) {
            }
        }

        if (run.aborted) return new Result(false, "Stopped by you", log);
        if (run.abortedByTime) return new Result(false, "Script ran longer than " + limitMs / 1000 + " s", log);
        if (stopped != null) return new Result(false, "Script: " + stopped, log);
        if (error != null) return new Result(false, "Script: " + error, log);
        if (!finished) {
            String why = errors.toString().trim();
            return new Result(false, "Script ended early" + (why.isEmpty() ? "" : ": " + why), log);
        }
        return new Result(true, "", log);
    }

    private static void write(OutputStream out, JSONObject o) throws IOException {
        out.write((o.toString() + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static void addLog(List<String> log, String line) {
        if (log.size() >= MAX_LOG_LINES) return;
        log.add(line.length() > MAX_LINE ? line.substring(0, MAX_LINE) + "…" : line);
    }
}
