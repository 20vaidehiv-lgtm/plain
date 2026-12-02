package com.plainphone.app;

/** Turns the stream of things done on screen into tidy steps. */
final class AutoRecorder {

    final AutoScript script;
    private String app = "";
    /** What the latest TYPE step held before its last change, and when anything last happened. */
    private String before;
    private long typedAt, actedAt = -SETTLE_MS, tappedAt = -SETTLE_MS;

    /** How soon after an action a scroll is the app's own doing. */
    private static final long SETTLE_MS = 800;
    /** How soon before a tap a change of text is that tap's doing. */
    private static final long SAME_ACTION_MS = 500;

    AutoRecorder(AutoScript script) {
        this.script = script;
    }

    private AutoScript.Step last() {
        return script.steps.isEmpty() ? null : script.steps.get(script.steps.size() - 1);
    }

    /** An action in {@code step.app}. The first one in an app is preceded by starting that app. */
    private void enter(String next) {
        if (next.equals(app)) return;
        // Apps reached from the home screen are started by the flow; one opened from another app
        // is reached by the steps themselves.
        if (app.isEmpty()) script.steps.add(new AutoScript.Step(AutoScript.Kind.LAUNCH, next));
        app = next;
    }

    /** The user went to the home screen: whatever app comes next has to be started again. */
    void wentHome() {
        app = "";
    }

    /** Another screen appeared. */
    void changedScreen(long time) {
        actedAt = time;
    }

    /** A press. {@code time} is when it happened, in milliseconds, here and below. */
    void tap(AutoScript.Step step, long time) {
        AutoScript.Step last = last();
        // Pressing a suggestion rewrites the field before the press is reported: what was typed
        // is what has to be repeated. Only punctuation added counts, never a lost letter.
        if (last != null && last.kind == AutoScript.Kind.TYPE && before != null && !before.isEmpty()
                && time - typedAt < SAME_ACTION_MS && last.value.startsWith(before)
                && last.value.substring(before.length()).matches("[\\s,;]+")) {
            last.value = before;
        }
        before = null;
        actedAt = tappedAt = time;
        enter(step.app);
        script.steps.add(step);
    }

    /** The field now holds {@code step.value}. Keystrokes into one field make one step. */
    void type(AutoScript.Step step, long time) {
        AutoScript.Step last = last();
        boolean again = last != null && last.kind == AutoScript.Kind.TYPE && sameField(last, step);
        if (step.value.isEmpty() && !again) return;   // an app clearing its own field after sending
        if (!again && time - tappedAt < SAME_ACTION_MS && rewritten(step)) return;
        enter(step.app);
        typedAt = actedAt = time;
        before = again ? last.value : null;
        if (again) {
            last.value = step.value;
        } else {
            script.steps.add(step);
        }
    }

    /**
     * Whether this is the press rewriting a field (a suggestion turned into a chip): it is
     * emptied, or it is a field that was already typed into.
     */
    private boolean rewritten(AutoScript.Step step) {
        if (step.value.trim().isEmpty()) return true;
        for (AutoScript.Step earlier : script.steps) {
            if (earlier.kind == AutoScript.Kind.TYPE && sameField(earlier, step)) return true;
        }
        return false;
    }

    private static boolean sameField(AutoScript.Step a, AutoScript.Step b) {
        return a.app.equals(b.app) && a.target.id.equals(b.target.id)
                && (!a.target.id.isEmpty() || (a.target.cls.equals(b.target.cls)
                && Math.abs(a.target.y - b.target.y) < 200));
    }

    /** One scroll step for a run of scrolling the same way. */
    void scroll(AutoScript.Step step, long time) {
        // Lists move by themselves after a press or while typing.
        if (time - actedAt < SETTLE_MS) return;
        AutoScript.Step last = last();
        if (last != null && last.kind == step.kind && last.app.equals(step.app)
                && last.target.id.equals(step.target.id)) {
            return;
        }
        enter(step.app);
        script.steps.add(step);
    }
}
