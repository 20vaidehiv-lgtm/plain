package com.plainphone.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Records what the user does in other apps and plays it back. A service of its own, off until
 * the user turns it on, apart from the one that watches which app is open.
 *
 * <p>It never reads or types into password fields, keeps out of banking apps and the system's
 * settings and permission screens, and stops rather than guess.
 */
public class AutomationService extends AccessibilityService {

    private static AutomationService instance;

    /** How long to wait for an element before giving up. */
    private static final long FIND_MS = 10_000;
    private static final long LOOK_EVERY_MS = 400;
    private static final long RETYPE_MS = 3_000;
    private static final long STEP_PAUSE_MS = 700;
    /** Between repeats of a flow, so a list is worked through at a human pace. */
    private static final long REPEAT_PAUSE_MS = 4_000;
    static final int MAX_REPEATS = 20;
    private static final int MAX_NODES = 1500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private AutoRecorder recorder;
    private Player player;
    private LinearLayout bar;
    /** Covers the screen while waiting for the touch of "Add tap". */
    private android.view.View catcher;
    /** The app reports a press made for "Add tap" too; it is already recorded. */
    private long ignorePressesUntil;
    private TextView barText;
    private final Set<String> keyboards = new HashSet<>();

    static AutomationService running() {
        return instance;
    }

    boolean busy() {
        return recorder != null || player != null;
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        listen(false);
    }

    /**
     * Asks for screen events only while recording or running. Left on, every change in every
     * app would be reported to Plain, on the same thread that serves its keyboard.
     */
    private void listen(boolean on) {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        int detail = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        info.eventTypes = on ? AccessibilityEvent.TYPE_VIEW_CLICKED
                | AccessibilityEvent.TYPE_VIEW_LONG_CLICKED
                | AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
                | AccessibilityEvent.TYPE_VIEW_SCROLLED
                | AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED : 0;
        info.flags = on ? info.flags | detail : info.flags & ~detail;
        setServiceInfo(info);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        recorder = null;
        player = null;
        main.removeCallbacksAndMessages(null);
        removeCatcher();
        lock(false);
        removeBar();
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() {}

    /** Apps that automation never records or touches. */
    static boolean offLimits(Context c, String app) {
        if (app.equals("com.android.settings") || app.equals("com.android.systemui")
                || app.contains("permissioncontroller") || app.contains("packageinstaller")
                || app.equals(c.getPackageName())) {
            return true;
        }
        return Config.getBankingPackages(c).contains(app) || MONEY.matcher(app).find();
    }

    /** Package names that look like money or sign-in apps, listed as banking apps or not. */
    private static final java.util.regex.Pattern MONEY = java.util.regex.Pattern.compile(
            "bank|wallet|momo|vnpay|zalopay|paypal|authenticator|\\.otp",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    private boolean isKeyboard(String app) {
        return keyboards.contains(app);
    }

    private void findKeyboards() {
        keyboards.clear();
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm == null) return;
        for (InputMethodInfo i : imm.getEnabledInputMethodList()) keyboards.add(i.getPackageName());
        // Plain's own screens are off limits anyway; its keyboard must not hide a recording.
        keyboards.add(getPackageName());
    }

    private Set<String> homeApps() {
        Set<String> out = new HashSet<>();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        homeScreens.clear();
        for (android.content.pm.ResolveInfo r : getPackageManager().queryIntentActivities(home, 0)) {
            out.add(r.activityInfo.packageName);
            homeScreens.add(r.activityInfo.packageName + "/" + r.activityInfo.name);
        }
        return out;
    }

    private Set<String> homes = new HashSet<>();
    /** "package/activity" of each home screen. */
    private final Set<String> homeScreens = new HashSet<>();

    // ------------------------------------------------------------------ recording

    void record(AutoScript script) {
        findKeyboards();
        homes = homeApps();
        recorder = new AutoRecorder(script);
        listen(true);
        recordingBar("Recording: 0 steps");
        performGlobalAction(GLOBAL_ACTION_HOME);
    }

    private void stopRecording() {
        AutoRecorder done = recorder;
        recorder = null;
        listen(false);
        removeCatcher();
        removeBar();
        if (done == null) return;
        if (done.script.steps.isEmpty()) {
            Toast.makeText(this, "Nothing was recorded", Toast.LENGTH_LONG).show();
            return;
        }
        AutoStore.save(this, done.script);
        startActivity(new Intent(this, AutoScriptActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(AutoScriptActivity.EXTRA_ID, done.script.id));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (recorder == null || event.getPackageName() == null) return;
        String app = event.getPackageName().toString();
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (homeScreens.contains(app + "/" + event.getClassName())) recorder.wentHome();
            else if (!isKeyboard(app)) recorder.changedScreen(event.getEventTime());
            return;
        }
        // The home screen is only the way into an app: the flow starts the app itself.
        if (isKeyboard(app) || homes.contains(app) || offLimits(this, app)) return;
        // Asked for only so that what is read of a screen stays current.
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;
        AccessibilityNodeInfo node = event.getSource();
        if (event.isPassword() || node != null && node.isPassword()) return;
        AutoScript.Kind kind;
        switch (event.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_CLICKED: kind = AutoScript.Kind.TAP; break;
            case AccessibilityEvent.TYPE_VIEW_LONG_CLICKED: kind = AutoScript.Kind.LONG_TAP; break;
            case AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED: kind = AutoScript.Kind.TYPE; break;
            case AccessibilityEvent.TYPE_VIEW_SCROLLED:
                int dy = android.os.Build.VERSION.SDK_INT >= 28 ? event.getScrollDeltaY() : 0;
                if (dy == 0) return;
                kind = dy > 0 ? AutoScript.Kind.SCROLL_DOWN : AutoScript.Kind.SCROLL_UP;
                break;
            default: return;
        }
        AutoScript.Step step = new AutoScript.Step(kind, app);
        boolean press = kind == AutoScript.Kind.TAP || kind == AutoScript.Kind.LONG_TAP;
        if (press && event.getEventTime() < ignorePressesUntil) return;
        if (node != null) {
            describe(node, step.target);
        } else if (press) {
            // What was pressed has already left the screen: the event still says what it was.
            if (!event.getText().isEmpty()) step.target.label = text(event.getText().get(0));
            step.target.desc = text(event.getContentDescription());
            step.target.cls = text(event.getClassName());
        } else {
            return;
        }
        long time = event.getEventTime();
        if (kind == AutoScript.Kind.TYPE) {
            // Text an app puts into a field by itself is not the user's typing.
            if (!node.isEditable() || !node.isFocused()) return;
            boolean hint = android.os.Build.VERSION.SDK_INT >= 26 && node.isShowingHintText();
            step.value = hint || node.getText() == null ? "" : node.getText().toString();
            step.target.label = "";
            recorder.type(step, time);
        } else if (press) {
            AutoScript.Target t = step.target;
            boolean field = node != null && node.isEditable();
            if (field) t.label = "";
            if (t.id.isEmpty() && t.label.isEmpty() && t.desc.isEmpty() && !field) {
                setBarText("Skipped a tap: that element has no name");
                return;
            }
            recorder.tap(step, time);
        } else {
            recorder.scroll(step, time);
        }
        setBarText("Recording: " + recorder.script.steps.size() + " steps");
    }

    /** The name, id and place of an element. */
    private static void describe(AccessibilityNodeInfo node, AutoScript.Target t) {
        t.id = text(node.getViewIdResourceName());
        // Apps that strip their ids give every element this same one, which marks out nothing.
        if (t.id.endsWith("(name removed)")) t.id = "";
        t.desc = text(node.getContentDescription());
        t.cls = text(node.getClassName());
        t.label = label(node, 0);
        // Icon buttons often name themselves only on something inside them.
        if (t.desc.isEmpty() && t.label.isEmpty() && node.isClickable()) t.desc = innerDesc(node, 0);
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        t.x = r.centerX();
        t.y = r.centerY();
    }

    private static String text(CharSequence s) {
        return s == null ? "" : s.toString();
    }

    /** What an element reads as: its own text, or the first text inside it (a list row's title). */
    private static String label(AccessibilityNodeInfo node, int depth) {
        if (node.isPassword()) return "";
        if (node.getText() != null && node.getText().length() > 0) {
            String s = node.getText().toString();
            return s.length() > 80 ? "" : s;
        }
        if (depth >= 4) return "";
        for (int i = 0; i < node.getChildCount() && i < 12; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            String s = label(child, depth + 1);
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    private void recordingBar(String words) {
        showBar(words, "Stop", this::stopRecording, "Add tap", this::addTap);
    }

    /**
     * For presses an app does not report: catches the next touch, notes what is there, and
     * presses it on the user's behalf.
     */
    private void addTap() {
        if (recorder == null || catcher != null) return;
        catcher = new android.view.View(this);
        catcher.setBackgroundColor(0x336D5EF5);
        catcher.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                int x = (int) e.getRawX(), y = (int) e.getRawY();
                removeCatcher();
                main.postDelayed(() -> tapAt(x, y), 250);
            }
            return true;
        });
        getSystemService(WindowManager.class).addView(catcher, new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT));
        // The bar goes back on top, so that Stop stays within reach.
        recordingBar("Tap the thing to record");
    }

    private void tapAt(int x, int y) {
        if (recorder == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        String app = root == null ? "" : text(root.getPackageName());
        if (root == null || offLimits(this, app) || homes.contains(app)) {
            setBarText("Nothing can be recorded there");
            return;
        }
        AccessibilityNodeInfo node = null;
        for (AccessibilityNodeInfo window : windowsOf(app, root)) {
            node = pressed(window, x, y);
            if (node != null) break;
        }
        if (node == null) {
            setBarText("Found nothing there");
            return;
        }
        AutoScript.Step step = new AutoScript.Step(AutoScript.Kind.TAP, app);
        describe(node, step.target);
        if (node.isEditable()) step.target.label = "";
        if (step.target.id.isEmpty() && step.target.label.isEmpty() && step.target.desc.isEmpty()
                && !node.isEditable()) {
            setBarText("Not recorded: that element has no name");
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        ignorePressesUntil = now + 800;
        recorder.tap(step, now);
        setBarText("Recording: " + recorder.script.steps.size() + " steps");
        // Where the finger was, so that the app decides what was hit, as it would have.
        touch(x, y, false);
    }

    /**
     * The app's windows, the one on top first: lists of suggestions and menus are windows of
     * their own, above the one called active.
     */
    private List<AccessibilityNodeInfo> windowsOf(String app, AccessibilityNodeInfo active) {
        List<android.view.accessibility.AccessibilityWindowInfo> windows = new ArrayList<>(getWindows());
        windows.sort((a, b) -> b.getLayer() - a.getLayer());
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        for (android.view.accessibility.AccessibilityWindowInfo w : windows) {
            if (w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root != null && app.equals(text(root.getPackageName()))) out.add(root);
        }
        if (out.isEmpty() && active != null) out.add(active);
        return out;
    }

    /**
     * What a finger at this point would press: the row or button around whatever is drawn there.
     * Rows of a list often take presses without saying so.
     */
    private static AccessibilityNodeInfo pressed(AccessibilityNodeInfo root, int x, int y) {
        AccessibilityNodeInfo top = under(root, x, y, 0);
        AccessibilityNodeInfo at = top;
        for (int up = 0; at != null && up < 6 && !at.isScrollable(); up++, at = at.getParent()) {
            if (at.isClickable() || at.isEditable() || at.getCollectionItemInfo() != null) return at;
            // Whatever sits directly in a list is one of its rows; the list is never the answer.
            AccessibilityNodeInfo around = at.getParent();
            if (around != null && around.isScrollable()) return at;
        }
        return top;
    }

    /**
     * The deepest element with something to it at a point, looking at what is drawn on top
     * first: things hidden underneath are still listed by apps.
     */
    private static AccessibilityNodeInfo under(AccessibilityNodeInfo n, int x, int y, int depth) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (depth > 60 || !n.isVisibleToUser() || n.isPassword() || !r.contains(x, y)) return null;
        List<AccessibilityNodeInfo> children = new ArrayList<>();
        for (int i = n.getChildCount() - 1; i >= 0; i--) {
            AccessibilityNodeInfo child = n.getChild(i);
            if (child != null) children.add(child);
        }
        // Stable, so that among equals the later one, drawn over the earlier, stays first.
        children.sort((a, b) -> b.getDrawingOrder() - a.getDrawingOrder());
        for (AccessibilityNodeInfo child : children) {
            AccessibilityNodeInfo found = under(child, x, y, depth + 1);
            if (found != null) return found;
        }
        return n.isClickable() || n.isEditable() || n.getText() != null
                || n.getContentDescription() != null ? n : null;
    }

    private void removeCatcher() {
        if (catcher == null) return;
        getSystemService(WindowManager.class).removeView(catcher);
        catcher = null;
    }

    private static String innerDesc(AccessibilityNodeInfo node, int depth) {
        if (depth >= 4) return "";
        for (int i = 0; i < node.getChildCount() && i < 12; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            // Something pressable inside is a button of its own, with its own name.
            if (child == null || child.isClickable() || child.isPassword()) continue;
            String s = text(child.getContentDescription());
            if (s.isEmpty()) s = innerDesc(child, depth + 1);
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    // ------------------------------------------------------------------ playing

    /** Caps that keep a flow from running away. */
    private static final int MAX_TURNS = 5_000;
    private static final int MAX_ROUNDS = 100;
    private static final long PASS_LIMIT_MS = 30 * 60_000L;
    /** How long to look before deciding that something is not on screen. */
    private static final long LOOK_FOR_MS = 1_500;
    /** Longest one command of a script may take. */
    private static final long SCRIPT_CALL_MS = 150_000;

    /**
     * Runs a script once per entry of {@code runs}.
     *
     * @param unlock locked apps the PIN was just entered for
     */
    void play(AutoScript script, List<Map<String, String>> runs, Set<String> unlock) {
        if (busy() || runs.isEmpty()) return;
        AutoScript.Blocks blocks = AutoScript.blocks(script.steps);
        if (blocks == null) {
            Toast.makeText(this, "A block of this flow is not closed", Toast.LENGTH_LONG).show();
            return;
        }
        AutoPass.open(unlock, android.os.SystemClock.elapsedRealtime());
        listen(true);
        player = new Player(script, blocks, runs);
        showBar("Starting " + script.name, "Stop", () -> finish("Stopped by you"));
        main.postDelayed(player, 300);
    }

    private void finish(String why) {
        Player p = player;
        player = null;
        removeBar();
        if (p != null) {
            main.removeCallbacks(p);
            p.abort();
        }
        // A run cut short does not leave a locked app open in front.
        lock(p == null || p.finished < p.runs.size());
        listen(false);
        String done = p == null ? "" : p.report(why);
        getSharedPreferences("automation", MODE_PRIVATE).edit().putString("last", done).apply();
        Toast.makeText(this, done, Toast.LENGTH_LONG).show();
    }

    /** Takes back the pass into locked apps. */
    private void lock(boolean leave) {
        Set<String> were = AutoPass.close();
        for (String app : were) Config.clearAppUnlock(this, app);
        AccessibilityNodeInfo root = leave && !were.isEmpty() ? getRootInActiveWindow() : null;
        if (root != null && were.contains(text(root.getPackageName()))) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    /** What one turn of a step came to. */
    private static final class Turn {
        static final int DONE = 0, AGAIN = 1, FAIL = 2;
        final int kind;
        /** After DONE: how long to leave the app alone before the next step. */
        final long pause;
        final String why;
        /** After DONE of a question: the answer. */
        final boolean yes;

        private Turn(int kind, long pause, String why, boolean yes) {
            this.kind = kind;
            this.pause = pause;
            this.why = why;
            this.yes = yes;
        }

        static Turn done(long pause) {
            return new Turn(DONE, pause, "", false);
        }

        static Turn answer(boolean yes) {
            return new Turn(DONE, 0, "", yes);
        }

        static Turn again() {
            return new Turn(AGAIN, 0, "", false);
        }

        static Turn fail(String why) {
            return new Turn(FAIL, 0, why, false);
        }
    }

    /** The elements of the screen as read just now. */
    private static final class Screen {
        final List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        final List<AutoMatcher.Seen> seen = new ArrayList<>();
        /** Set when the screen is not one to act on: try again, or give up. */
        Turn problem;
    }

    private static boolean same(String a, String b) {
        return a.trim().equalsIgnoreCase(b.trim());
    }

    /** Whether something that is not a field shows exactly this text. */
    private static boolean showing(List<AutoMatcher.Seen> seen, String want) {
        for (AutoMatcher.Seen x : seen) {
            if (!x.editable && (same(x.label, want) || same(x.desc, want))) return true;
        }
        return false;
    }

    /**
     * Reads the screen of {@code app} (any app when empty). Never acts on a screen other than the
     * app asked for, and never on a protected one.
     */
    private Screen look(String app, boolean late) {
        // Screens that redraw themselves can otherwise be read as they were a moment ago.
        if (android.os.Build.VERSION.SDK_INT >= 33) clearCache();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        String front = root == null ? "" : text(root.getPackageName());
        Screen sc = new Screen();
        boolean protectedScreen = offLimits(this, front)
                && !front.equals(getPackageName()) && !front.equals("com.android.systemui");
        if (!app.isEmpty() && !front.equals(app)) {
            if (protectedScreen) sc.problem = Turn.fail("a protected screen opened");
            else if (late) sc.problem = Turn.fail(appName(app) + " is not in front");
            else sc.problem = Turn.again();
            return sc;
        }
        if (protectedScreen) {
            sc.problem = Turn.fail("a protected screen opened");
            return sc;
        }
        for (AccessibilityNodeInfo window : windowsOf(front, root)) collect(window, sc.nodes, sc.seen);
        return sc;
    }

    private boolean setText(AccessibilityNodeInfo node, String words) {
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, words);
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    /** Replaces what a field holds by pasting. This takes over the clipboard. */
    private void pasteText(AccessibilityNodeInfo node, String words) {
        // Emptied first, so the paste cannot add to what is there.
        setText(node, "");
        android.content.ClipboardManager clip = getSystemService(android.content.ClipboardManager.class);
        clip.setPrimaryClip(android.content.ClipData.newPlainText("Plain automation", words));
        node.performAction(AccessibilityNodeInfo.ACTION_PASTE);
    }

    private Turn launch(String app) {
        if (offLimits(this, app)) return Turn.fail("that app is protected");
        Intent open = getPackageManager().getLaunchIntentForPackage(app);
        if (open == null) return Turn.fail(app + " is not installed");
        // From its first screen, so the steps start where they were recorded from.
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try {
            startActivity(open);
        } catch (Exception e) {
            return Turn.fail("could not open " + appName(app));
        }
        return Turn.done(2000);
    }

    /** Does one step, a little each time it is called, until it is done or cannot be. */
    private final class StepRunner {
        private final AutoScript.Step s;
        private final AutoScript.Step prior;
        private final Map<String, String> values;
        private long waitingSince;
        private boolean retyped;

        StepRunner(AutoScript.Step s, AutoScript.Step prior, Map<String, String> values) {
            this.s = s;
            this.prior = prior;
            this.values = values;
        }

        Turn turn() {
            if (s.kind == AutoScript.Kind.WAIT) {
                long ms = 1000;
                try {
                    ms = Math.min(60_000, Math.max(0, Long.parseLong(s.value.trim())));
                } catch (NumberFormatException ignored) {
                }
                return Turn.done(ms);
            }
            if (s.kind == AutoScript.Kind.LAUNCH) return launch(s.app);
            // An app may have been marked as a banking app since the flow was recorded.
            if (!s.app.isEmpty() && offLimits(AutomationService.this, s.app)) {
                return Turn.fail("that app is protected");
            }
            long now = System.currentTimeMillis();
            if (waitingSince == 0) waitingSince = now;
            boolean late = now - waitingSince > FIND_MS;
            Screen sc = look(s.app, late);
            if (sc.problem != null) return sc.problem;

            if (AutoScript.isCondition(s.kind)) return condition(sc, now - waitingSince);
            if (s.kind == AutoScript.Kind.CHECK) {
                String want = AutoScript.fill(s.value, values).trim();
                if (showing(sc.seen, want)) return Turn.done(STEP_PAUSE_MS);
                return late ? Turn.fail("\"" + want + "\" is not on screen") : Turn.again();
            }
            if (s.kind == AutoScript.Kind.SCROLL_DOWN || s.kind == AutoScript.Kind.SCROLL_UP) {
                return scroll(sc, late);
            }

            boolean typing = s.kind == AutoScript.Kind.TYPE;
            AutoMatcher.Result found = AutoMatcher.find(s.target, values, sc.seen, typing);
            if (found.index < 0) {
                // Some fields show no suggestions for text set from outside, only for an edit
                // such as a paste. Entering it once more that way brings them up.
                if (!typing && !found.unsure && !retyped && prior != null
                        && prior.kind == AutoScript.Kind.TYPE && now - waitingSince > RETYPE_MS) {
                    retyped = true;
                    AutoMatcher.Result field = AutoMatcher.find(prior.target, values, sc.seen, true);
                    if (field.index >= 0) {
                        pasteText(sc.nodes.get(field.index), AutoScript.fill(prior.value, values));
                        waitingSince = System.currentTimeMillis();
                    }
                    return Turn.again();
                }
                if (late) {
                    return Turn.fail((found.unsure ? "more than one thing matches " : "could not find ")
                            + Auto.targetName(s.target, values));
                }
                return Turn.again();
            }
            AccessibilityNodeInfo node = sc.nodes.get(found.index);
            boolean worked = typing ? setText(node, AutoScript.fill(s.value, values))
                    : press(node, s.kind == AutoScript.Kind.LONG_TAP);
            if (worked) return Turn.done(STEP_PAUSE_MS);
            return late ? Turn.fail("the app did not accept it") : Turn.again();
        }

        /** Answers an if or while: yes as soon as it is true, and no once it has not shown for a while. */
        private Turn condition(Screen sc, long waited) {
            String want = AutoScript.fill(s.value, values).trim();
            if (want.isEmpty()) return Turn.fail("nothing to look for");
            boolean wantShown = s.kind == AutoScript.Kind.IF_SEEN || s.kind == AutoScript.Kind.WHILE_SEEN;
            boolean here = showing(sc.seen, want);
            if (here) return Turn.answer(wantShown);
            return waited >= LOOK_FOR_MS ? Turn.answer(!wantShown) : Turn.again();
        }

        private Turn scroll(Screen sc, boolean late) {
            AccessibilityNodeInfo list = null;
            for (AccessibilityNodeInfo n : sc.nodes) {
                if (!n.isScrollable()) continue;
                if (list == null || text(n.getViewIdResourceName()).equals(s.target.id)) list = n;
            }
            if (list != null && list.performAction(s.kind == AutoScript.Kind.SCROLL_DOWN
                    ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
                return Turn.done(STEP_PAUSE_MS);
            }
            // Apps often scroll by themselves while being recorded. Going on is safe: the
            // next step still has to find its own element.
            return late ? Turn.done(STEP_PAUSE_MS) : Turn.again();
        }
    }

    /** One run through the script after another, one step per turn of the handler. */
    private final class Player implements Runnable {
        private final AutoScript script;
        private final AutoScript.Blocks blocks;
        private final List<Map<String, String>> runs;
        /** Loops being run: {step that opened it, times left (repeat) or times round (while)}. */
        private final java.util.ArrayDeque<int[]> frames = new java.util.ArrayDeque<>();
        private final List<String> log = new ArrayList<>();
        private int run, step, finished, turns;
        private long passStart = android.os.SystemClock.elapsedRealtime();
        private StepRunner current;
        private AutoJs.Run session;
        private ScriptApi api;

        Player(AutoScript script, AutoScript.Blocks blocks, List<Map<String, String>> runs) {
            this.script = script;
            this.blocks = blocks;
            this.runs = runs;
        }

        String report(String why) {
            StringBuilder out = new StringBuilder(why).append(" (").append(finished).append(" of ")
                    .append(runs.size()).append(" done)");
            int from = Math.max(0, log.size() - 8);
            for (int i = from; i < log.size() && out.length() < 700; i++) out.append('\n').append(log.get(i));
            return out.toString();
        }

        /** Ends what is running, for a flow that is being stopped. */
        void abort() {
            if (api != null) api.aborted = true;
            if (session != null) session.abort();
        }

        private void go(int to, long pause) {
            android.util.Log.d("AutoPlay", "run " + run + " step " + step + " -> " + to);
            step = to;
            current = null;
            if (++turns > MAX_TURNS) {
                stop("too many steps in one run");
                return;
            }
            main.postDelayed(this, pause);
        }

        private void stop(String why) {
            List<String> names = script.rowNames();
            String who = names.isEmpty() || runs.get(run).get(names.get(0)) == null ? ""
                    : " for " + runs.get(run).get(names.get(0));
            finish("Step " + (step + 1) + who + ": " + why);
        }

        private void endPass() {
            finished++;
            run++;
            step = 0;
            turns = 0;
            current = null;
            frames.clear();
            passStart = android.os.SystemClock.elapsedRealtime();
            if (run >= runs.size()) {
                finish("Finished " + script.name);
            } else {
                setBarText("Next in a moment (" + finished + " of " + runs.size() + ")");
                main.postDelayed(this, REPEAT_PAUSE_MS);
            }
        }

        @Override
        public void run() {
            if (player != this || session != null) return;
            AutoPass.renew(android.os.SystemClock.elapsedRealtime());
            if (android.os.SystemClock.elapsedRealtime() - passStart > PASS_LIMIT_MS) {
                stop("ran for too long");
                return;
            }
            if (step >= script.steps.size()) {
                endPass();
                return;
            }
            AutoScript.Step s = script.steps.get(step);
            Map<String, String> values = runs.get(run);
            setBarText((runs.size() > 1 ? (run + 1) + "/" + runs.size() + " · " : "")
                    + "step " + (step + 1) + " of " + script.steps.size());

            switch (s.kind) {
                case ELSE:
                    // Reached by running through the first half: the second half is skipped.
                    go(blocks.end[step], 0);
                    return;
                case END:
                    closeBlock(s);
                    return;
                case REPEAT:
                    startRepeat(s, values);
                    return;
                case SCRIPT:
                    startScript(s, values);
                    return;
                default:
                    break;
            }

            if (current == null) {
                current = new StepRunner(s, step > 0 ? script.steps.get(step - 1) : null, values);
            }
            Turn t = current.turn();
            if (t.kind == Turn.AGAIN) {
                main.postDelayed(this, LOOK_EVERY_MS);
            } else if (t.kind == Turn.FAIL) {
                stop(t.why);
            } else if (AutoScript.isCondition(s.kind)) {
                answered(s, t.yes);
            } else {
                go(step + 1, t.pause);
            }
        }

        private void closeBlock(AutoScript.Step end) {
            int open = blocks.opener[step];
            AutoScript.Kind kind = script.steps.get(open).kind;
            if (kind == AutoScript.Kind.REPEAT) {
                int[] f = frames.peek();
                if (f == null || f[0] != open) {
                    stop("a block went wrong");
                    return;
                }
                if (--f[1] > 0) {
                    go(open + 1, STEP_PAUSE_MS);
                } else {
                    frames.pop();
                    go(step + 1, 0);
                }
            } else if (AutoScript.isWhile(kind)) {
                // Look again: the condition decides whether it goes round once more.
                go(open, STEP_PAUSE_MS);
            } else {
                go(step + 1, 0);
            }
        }

        private void startRepeat(AutoScript.Step s, Map<String, String> values) {
            int n;
            try {
                n = Integer.parseInt(AutoScript.fill(s.value, values).trim());
            } catch (NumberFormatException e) {
                stop("repeat needs a number");
                return;
            }
            if (n > MAX_ROUNDS) {
                stop("repeat is limited to " + MAX_ROUNDS + " times");
                return;
            }
            if (n <= 0) {
                go(blocks.end[step] + 1, 0);
                return;
            }
            frames.push(new int[]{step, n});
            go(step + 1, 0);
        }

        private void answered(AutoScript.Step s, boolean yes) {
            if (AutoScript.isIf(s.kind)) {
                if (yes) go(step + 1, 0);
                else go(blocks.elseAt[step] >= 0 ? blocks.elseAt[step] + 1 : blocks.end[step], 0);
                return;
            }
            int[] top = frames.peek();
            if (yes) {
                if (top == null || top[0] != step) {
                    top = new int[]{step, 0};
                    frames.push(top);
                }
                if (++top[1] > MAX_ROUNDS) {
                    stop("a loop went round more than " + MAX_ROUNDS + " times");
                    return;
                }
                go(step + 1, 0);
            } else {
                if (top != null && top[0] == step) frames.pop();
                go(blocks.end[step] + 1, 0);
            }
        }

        private void startScript(AutoScript.Step s, Map<String, String> values) {
            String why = AutoJs.guard(s.value);
            if (why != null) {
                stop("script: " + why);
                return;
            }
            JSONObject init = new JSONObject();
            try {
                JSONObject vars = new JSONObject();
                for (Map.Entry<String, String> e : values.entrySet()) vars.put(e.getKey(), e.getValue());
                JSONObject saved = new JSONObject();
                for (Map.Entry<String, String> e : AutoVars.all(AutomationService.this).entrySet()) {
                    saved.put(e.getKey(), e.getValue());
                }
                init.put("vars", vars).put("saved", saved).put("run", run + 1).put("count", runs.size());
            } catch (org.json.JSONException e) {
                stop("script: " + e.getMessage());
                return;
            }
            api = new ScriptApi();
            AutoJs.Run handle = new AutoJs.Run();
            session = handle;
            setBarText("Script running");
            AutoJs.start(AutomationService.this, s.value, init, api, handle,
                    result -> main.post(() -> scriptDone(handle, result)));
        }

        private void scriptDone(AutoJs.Run handle, AutoJs.Result r) {
            if (player != this || session != handle) return;
            session = null;
            api = null;
            log.addAll(r.log);
            if (r.ok) go(step + 1, STEP_PAUSE_MS);
            else stop(r.message);
        }
    }

    /** What a script may ask for, done on the main thread through the same steps a flow uses. */
    private final class ScriptApi implements AutoJs.Api {
        volatile boolean aborted;
        /** The app the script opened; everything else is done in that one. */
        private String app = "";
        private final Map<String, String> none = new java.util.HashMap<>();

        @Override
        public Object call(String cmd, JSONObject a) throws Exception {
            if (aborted) throw new AutoJs.Failure("stopped");
            main.post(() -> setBarText("Script · " + cmd));
            switch (cmd) {
                case "open": return open(a.optString("app"));
                case "tap": return press(a.optString("t"), false);
                case "longTap": return press(a.optString("t"), true);
                case "type": return typeInto("", a.optString("t"));
                case "typeInto": return typeInto(a.optString("n"), a.optString("t"));
                case "seen": return seen(a.optString("t"));
                case "waitFor": return waitFor(a.optString("t"), a.optDouble("s", 10));
                case "read": return readScreen();
                case "scroll": return scroll(a.optString("d"));
                case "back": return back();
                case "sleep":
                    Thread.sleep((long) Math.min(60_000, Math.max(0, a.optDouble("ms", 0))));
                    return true;
                default: throw new AutoJs.Failure("there is no " + cmd + "()");
            }
        }

        private void needApp() throws AutoJs.Failure {
            if (app.isEmpty()) throw new AutoJs.Failure("call open(\"app name\") first");
        }

        /** Runs {@code turn} on the main thread until it is done, and waits for that. */
        private Turn drive(java.util.function.Supplier<Turn> turn) throws Exception {
            java.util.concurrent.CompletableFuture<Turn> f = new java.util.concurrent.CompletableFuture<>();
            java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
            Runnable[] loop = new Runnable[1];
            loop[0] = () -> {
                if (cancelled.get()) return;
                if (aborted) {
                    f.complete(Turn.fail("stopped"));
                    return;
                }
                AutoPass.renew(android.os.SystemClock.elapsedRealtime());
                Turn t;
                try {
                    t = turn.get();
                } catch (RuntimeException e) {
                    f.complete(Turn.fail("internal error: " + e));
                    return;
                }
                if (t.kind == Turn.AGAIN) main.postDelayed(loop[0], LOOK_EVERY_MS);
                else f.complete(t);
            };
            main.post(loop[0]);
            Turn t;
            try {
                t = f.get(SCRIPT_CALL_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                cancelled.set(true);
                throw new AutoJs.Failure("took too long");
            }
            if (t.kind == Turn.FAIL) throw new AutoJs.Failure(t.why);
            if (t.pause > 0) Thread.sleep(t.pause);
            return t;
        }

        private Object open(String name) throws Exception {
            String pkg = Auto.resolveApp(AutomationService.this, name);
            if (pkg == null) throw new AutoJs.Failure("there is no app called \"" + name + "\"");
            if (offLimits(AutomationService.this, pkg)) {
                throw new AutoJs.Failure(Auto.appName(AutomationService.this, pkg) + " is protected");
            }
            if (Config.isLocksEnabled(AutomationService.this) && Config.isApplockEnabled(AutomationService.this)
                    && Config.getLockedPackages(AutomationService.this).contains(pkg)
                    && !AutoPass.covers(pkg, android.os.SystemClock.elapsedRealtime())) {
                throw new AutoJs.Failure(Auto.appName(AutomationService.this, pkg)
                        + " is locked and the run was not unlocked for it");
            }
            AutoScript.Step open = new AutoScript.Step(AutoScript.Kind.LAUNCH, pkg);
            drive(new StepRunner(open, null, none)::turn);
            app = pkg;
            return true;
        }

        private Object press(String name, boolean hold) throws Exception {
            needApp();
            AutoScript.Step s = new AutoScript.Step(hold ? AutoScript.Kind.LONG_TAP : AutoScript.Kind.TAP, app);
            s.target.any = name.trim();
            if (s.target.any.isEmpty()) throw new AutoJs.Failure("tap() needs the text of what to press");
            drive(new StepRunner(s, null, none)::turn);
            return true;
        }

        private Object scroll(String direction) throws Exception {
            needApp();
            boolean up = direction.equalsIgnoreCase("up");
            AutoScript.Step s = new AutoScript.Step(
                    up ? AutoScript.Kind.SCROLL_UP : AutoScript.Kind.SCROLL_DOWN, app);
            drive(new StepRunner(s, null, none)::turn);
            return true;
        }

        private Object typeInto(String field, String words) throws Exception {
            needApp();
            long[] since = {0};
            drive(() -> {
                long now = System.currentTimeMillis();
                if (since[0] == 0) since[0] = now;
                boolean late = now - since[0] > FIND_MS;
                Screen sc = look(app, late);
                if (sc.problem != null) return sc.problem;
                int at = pickField(sc, field);
                if (at >= 0 && setText(sc.nodes.get(at), words)) return Turn.done(STEP_PAUSE_MS);
                if (!late) return Turn.again();
                return Turn.fail(field.isEmpty() ? "no single text field to type into; use typeInto(name, text)"
                        : "no field called \"" + field + "\"");
            });
            return true;
        }

        /** The field to type into: the one called {@code field}, or the only or focused one. */
        private int pickField(Screen sc, String field) {
            int only = -1, focused = -1, editable = 0, focusedCount = 0;
            for (int i = 0; i < sc.seen.size(); i++) {
                AutoMatcher.Seen x = sc.seen.get(i);
                if (!x.editable) continue;
                if (!field.isEmpty()) {
                    if (same(field, x.hint) || same(field, x.desc) || same(field, x.label)) return i;
                    continue;
                }
                editable++;
                only = i;
                if (sc.nodes.get(i).isFocused()) {
                    focused = i;
                    focusedCount++;
                }
            }
            if (!field.isEmpty()) return -1;
            if (editable == 1) return only;
            return focusedCount == 1 ? focused : -1;
        }

        private Object seen(String words) throws Exception {
            needApp();
            return drive(() -> {
                Screen sc = look(app, false);
                if (sc.problem != null) {
                    return sc.problem.kind == Turn.FAIL ? sc.problem : Turn.answer(false);
                }
                return Turn.answer(showing(sc.seen, words));
            }).yes;
        }

        private Object waitFor(String words, double seconds) throws Exception {
            needApp();
            long limit = (long) (Math.min(120, Math.max(1, seconds)) * 1000);
            long[] since = {0};
            return drive(() -> {
                long now = System.currentTimeMillis();
                if (since[0] == 0) since[0] = now;
                Screen sc = look(app, false);
                if (sc.problem != null && sc.problem.kind == Turn.FAIL) return sc.problem;
                if (sc.problem == null && showing(sc.seen, words)) return Turn.answer(true);
                return now - since[0] >= limit ? Turn.answer(false) : Turn.again();
            }).yes;
        }

        private Object readScreen() throws Exception {
            needApp();
            JSONArray[] out = new JSONArray[1];
            drive(() -> {
                Screen sc = look(app, false);
                if (sc.problem != null) return sc.problem.kind == Turn.FAIL ? sc.problem : Turn.answer(false);
                java.util.LinkedHashSet<String> words = new java.util.LinkedHashSet<>();
                for (AutoMatcher.Seen x : sc.seen) {
                    if (x.editable) continue;
                    for (String w : new String[]{x.label, x.desc}) {
                        if (!w.trim().isEmpty() && w.length() <= 100 && words.size() < 150) words.add(w.trim());
                    }
                }
                out[0] = new JSONArray(words);
                return Turn.done(0);
            });
            return out[0] == null ? new JSONArray() : out[0];
        }

        private Object back() throws Exception {
            needApp();
            drive(() -> {
                performGlobalAction(GLOBAL_ACTION_BACK);
                return Turn.done(600);
            });
            return true;
        }
    }

    private String appName(String app) {
        return Auto.appName(this, app);
    }

    /** The visible elements of the screen, with what the matcher needs to know about each. */
    private static void collect(AccessibilityNodeInfo root, List<AccessibilityNodeInfo> nodes,
                                List<AutoMatcher.Seen> seen) {
        if (root == null) return;
        List<AccessibilityNodeInfo> queue = new ArrayList<>();
        // For each queued element, the pressable thing around it.
        List<AutoMatcher.Seen> owners = new ArrayList<>();
        queue.add(root);
        owners.add(null);
        for (int i = 0; i < queue.size() && i < MAX_NODES; i++) {
            AccessibilityNodeInfo n = queue.get(i);
            AutoMatcher.Seen owner = owners.get(i);
            boolean presses = n.isClickable() || n.isLongClickable();
            boolean shown = n.isVisibleToUser() && !n.isPassword();
            AutoMatcher.Seen s = new AutoMatcher.Seen();
            if (shown) {
                AutoScript.Target t = new AutoScript.Target();
                describe(n, t);
                s.id = t.id;
                s.desc = t.desc;
                s.cls = t.cls;
                s.editable = n.isEditable();
                s.hint = text(n.getHintText());
                // Only things one can act on borrow the text inside them; others read as themselves.
                s.label = presses ? t.label : text(n.getText());
                s.x = t.x;
                s.y = t.y;
            }
            for (int c = 0; c < n.getChildCount(); c++) {
                AccessibilityNodeInfo child = n.getChild(c);
                if (child == null) continue;
                queue.add(child);
                owners.add(shown && presses ? s : owner);
            }
            if (!shown) continue;
            // The name a button took from inside it is one thing on screen, not two.
            if (!presses && !s.editable && owner != null
                    && (!s.label.isEmpty() && s.label.equals(owner.label)
                    || !s.desc.isEmpty() && s.desc.equals(owner.desc))) {
                continue;
            }
            nodes.add(n);
            seen.add(s);
        }
    }

    /** Presses an element, or the nearest thing around it that takes presses, or its spot. */
    private boolean press(AccessibilityNodeInfo node, boolean longPress) {
        int action = longPress ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK;
        AccessibilityNodeInfo at = node;
        // A list takes presses for its rows; pressing the list itself would not pick this one.
        for (int up = 0; at != null && up < 5 && !at.isScrollable(); up++, at = at.getParent()) {
            if ((longPress ? at.isLongClickable() : at.isClickable()) && at.performAction(action)) {
                return true;
            }
        }
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        return !r.isEmpty() && touch(r.centerX(), r.centerY(), longPress);
    }

    private boolean touch(int x, int y, boolean longPress) {
        Path path = new Path();
        path.moveTo(x, y);
        return dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, longPress ? 800 : 60))
                .build(), null, null);
    }

    // ------------------------------------------------------------------ the floating bar

    private void showBar(String words, String button, Runnable onButton) {
        showBar(words, button, onButton, null, null);
    }

    private void showBar(String words, String button, Runnable onButton, String extra, Runnable onExtra) {
        removeBar();
        float d = getResources().getDisplayMetrics().density;
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(UiKit.rounded(this, 0xF2101420, 0xFF6D5EF5, d, 22));
        bar.setPadding((int) (16 * d), (int) (6 * d), (int) (6 * d), (int) (6 * d));
        barText = new TextView(this);
        barText.setTextColor(0xFFFFFFFF);
        barText.setTextSize(13);
        barText.setText(words);
        barText.setMaxWidth((int) ((extra == null ? 220 : 150) * d));
        bar.addView(barText);
        if (extra != null) {
            TextView more = new TextView(this);
            more.setText(extra);
            more.setTextColor(0xFFFFFFFF);
            more.setTextSize(13);
            more.setPadding((int) (12 * d), (int) (9 * d), (int) (12 * d), (int) (9 * d));
            more.setBackground(UiKit.rounded(this, 0xFF6D5EF5, 0, 0f, 18));
            more.setOnClickListener(v -> onExtra.run());
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            mp.leftMargin = (int) (10 * d);
            bar.addView(more, mp);
        }
        TextView stop = new TextView(this);
        stop.setText(button);
        stop.setTextColor(0xFFFFFFFF);
        stop.setTextSize(13);
        stop.setPadding((int) (16 * d), (int) (9 * d), (int) (16 * d), (int) (9 * d));
        stop.setBackground(UiKit.rounded(this, 0xFFE5484D, 0, 0f, 18));
        stop.setOnClickListener(v -> onButton.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.leftMargin = (int) (12 * d);
        bar.addView(stop, p);
        WindowManager.LayoutParams at = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        at.y = (int) (36 * d);
        // Drag the words to move the bar off whatever it covers.
        barText.setOnTouchListener(new android.view.View.OnTouchListener() {
            private float from;
            private int was;

            @Override
            public boolean onTouch(android.view.View v, android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    from = e.getRawY();
                    was = at.y;
                } else if (bar != null) {
                    at.y = Math.max(0, (int) (was + e.getRawY() - from));
                    getSystemService(WindowManager.class).updateViewLayout(bar, at);
                }
                return true;
            }
        });
        getSystemService(WindowManager.class).addView(bar, at);
    }

    private void setBarText(String words) {
        if (barText != null) barText.setText(words);
    }

    private void removeBar() {
        if (bar == null) return;
        try {
            getSystemService(WindowManager.class).removeView(bar);
        } catch (IllegalArgumentException ignored) {
        }
        bar = null;
        barText = null;
    }
}
