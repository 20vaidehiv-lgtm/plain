package com.plainphone.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * What the Stage workspace is showing: free windows on the stage (each with its place, ordered
 * back to front), the rail of parked windows, which window has focus, and which computer each
 * window talks to. A window is identified by its kind, so there is at most one of each.
 *
 * <p>A window that fills the stage parks all the others in the rail.
 */
final class StageModel {

    /** A window's place, as fractions of the stage. */
    static final class Box {
        final float x, y, w, h;

        Box(float x, float y, float w, float h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        /** Whether this covers so much of the stage that it counts as filling it. */
        boolean fills() {
            return w >= FILLS_AT && h >= FILLS_AT;
        }

        boolean overlaps(Box o) {
            return x < o.x + o.w - EDGE && o.x < x + w - EDGE && y < o.y + o.h - EDGE && o.y < y + h - EDGE;
        }

        /** The same place with the axes exchanged: how a landscape screen shows it. */
        Box turned() {
            return new Box(y, x, h, w);
        }

        /** Sized within the limits and wholly on the stage. */
        Box clamped() {
            float cw = Math.max(MIN_W, Math.min(1f, w));
            float ch = Math.max(MIN_H, Math.min(1f, h));
            return new Box(Math.max(0f, Math.min(1f - cw, x)), Math.max(0f, Math.min(1f - ch, y)), cw, ch);
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Box)) return false;
            Box o = (Box) other;
            return Math.abs(x - o.x) < EDGE && Math.abs(y - o.y) < EDGE
                    && Math.abs(w - o.w) < EDGE && Math.abs(h - o.h) < EDGE;
        }

        @Override public int hashCode() {
            return 0;   // equality is approximate
        }

        @Override public String toString() {
            return x + "," + y + " " + w + "x" + h;
        }
    }

    static final float MIN_W = 0.3f, MIN_H = 0.15f;
    private static final float FILLS_AT = 0.92f;
    private static final float EDGE = 0.001f;
    private static final float TOP_SHARE = 0.575f;
    private static final float ROOMY_W = 0.45f, ROOMY_H = 0.3f;

    static final Box FULL = new Box(0, 0, 1, 1);
    static final Box TOP = new Box(0, 0, 1, TOP_SHARE);
    static final Box BOTTOM = new Box(0, TOP_SHARE, 1, 1 - TOP_SHARE);

    static final int STACKED = 0, SIDE_BY_SIDE = 1, SINGLE = 2;

    /** Windows on the stage and their places, back to front. */
    private final LinkedHashMap<String, Box> stage = new LinkedHashMap<>();
    final List<String> rail = new ArrayList<>();
    /** Where a window was before it was parked or made to fill the stage. */
    private final Map<String, Box> last = new LinkedHashMap<>();
    /** Windows the single arrangement parked, to bring back with the next one. */
    private final List<String> parkedByLayout = new ArrayList<>();
    /** Kind to paired computer id, for windows that need one. */
    final Map<String, String> hosts = new LinkedHashMap<>();
    /** Kind to the token its content restores itself from. */
    final Map<String, String> extras = new LinkedHashMap<>();
    String focus;
    int layout = STACKED;

    /** The kinds on the stage, back to front. */
    List<String> shown() {
        return new ArrayList<>(stage.keySet());
    }

    boolean onStage(String kind) {
        return stage.containsKey(kind);
    }

    Box box(String kind) {
        return stage.get(kind);
    }

    boolean fills(String kind) {
        Box b = stage.get(kind);
        return b != null && b.fills();
    }

    /** Windows that exist, on the stage or parked. */
    List<String> windows() {
        List<String> out = shown();
        out.addAll(rail);
        return out;
    }

    /**
     * Bring {@code kind} to the stage and focus it. It goes to {@code wanted} when given; else back
     * where it was if that is free, else into the largest free area, else on top of the others.
     * A window that was filling the stage gives up the lower part first.
     */
    void open(String kind, Box wanted) {
        if (stage.containsKey(kind)) {
            focus(kind);
            return;
        }
        rail.remove(kind);
        parkedByLayout.remove(kind);
        for (Map.Entry<String, Box> e : stage.entrySet()) {
            if (e.getValue().fills()) e.setValue(TOP);
        }
        Box at = wanted != null ? wanted.clamped() : choose(kind);
        stage.put(kind, at);
        focus = kind;
        if (at.fills()) takeStage(kind);
    }

    void open(String kind) {
        open(kind, null);
    }

    private Box choose(String kind) {
        Box before = last.get(kind);
        if (stage.isEmpty()) return before != null ? before : TOP;
        if (before != null && isFree(before)) return before;
        Box free = freeBox();
        // A sliver is not worth moving into: better where it was, on top of the others.
        if (free != null && free.h >= ROOMY_H && free.w >= ROOMY_W) return free;
        if (before != null) return before;
        float step = 0.05f * (stage.size() % 4);
        return new Box(0.08f + step, 0.2f + step, 0.84f, 0.55f).clamped();
    }

    private boolean isFree(Box b) {
        for (Box taken : stage.values()) if (b.overlaps(taken)) return false;
        return true;
    }

    /** The largest area no window covers that is big enough for one, or null. */
    Box freeBox() {
        if (stage.isEmpty()) return FULL;
        TreeSet<Float> xs = new TreeSet<>();
        TreeSet<Float> ys = new TreeSet<>();
        Collections.addAll(xs, 0f, 1f);
        Collections.addAll(ys, 0f, 1f);
        for (Box b : stage.values()) {
            Collections.addAll(xs, b.x, Math.min(1f, b.x + b.w));
            Collections.addAll(ys, b.y, Math.min(1f, b.y + b.h));
        }
        Box best = null;
        for (float left : xs) {
            for (float right : xs.tailSet(left, false)) {
                if (right - left < MIN_W) continue;
                for (float top : ys) {
                    for (float bottom : ys.tailSet(top, false)) {
                        if (bottom - top < MIN_H) continue;
                        Box b = new Box(left, top, right - left, bottom - top);
                        if ((best == null || b.w * b.h > best.w * best.h) && isFree(b)) best = b;
                    }
                }
            }
        }
        return best;
    }

    /** Put a window where the user dragged it. Filling the stage parks the others. */
    void place(String kind, Box to) {
        Box from = stage.get(kind);
        if (from == null) return;
        Box at = to.clamped();
        if (at.fills()) {
            if (!from.fills()) last.put(kind, from);
            at = FULL;
        }
        stage.put(kind, at);
        focus(kind);
        if (at.fills()) takeStage(kind);
    }

    /** Fill the stage with this window, or put it back if it already does. */
    void maximize(String kind) {
        Box now = stage.get(kind);
        if (now == null) return;
        if (!now.fills()) {
            place(kind, FULL);
            return;
        }
        Box before = last.get(kind);
        stage.put(kind, before != null && !before.fills() ? before : TOP);
        focus(kind);
    }

    private void takeStage(String kind) {
        for (String other : shown()) if (!other.equals(kind)) park(other);
        focus = kind;
    }

    /** Move a window to the rail. */
    void minimize(String kind) {
        if (!stage.containsKey(kind)) return;
        parkedByLayout.remove(kind);
        park(kind);
    }

    private void park(String kind) {
        Box was = stage.remove(kind);
        if (was != null && !was.fills()) last.put(kind, was);
        rail.remove(kind);
        rail.add(kind);
        if (kind.equals(focus)) focus = topmost();
    }

    /** Remove a window altogether, forgetting its place, computer and saved state. */
    void close(String kind) {
        stage.remove(kind);
        rail.remove(kind);
        parkedByLayout.remove(kind);
        last.remove(kind);
        hosts.remove(kind);
        extras.remove(kind);
        if (kind.equals(focus)) focus = topmost();
    }

    /** Focus a window on the stage and raise it above the rest. */
    void focus(String kind) {
        Box b = stage.remove(kind);
        if (b == null) return;
        stage.put(kind, b);
        focus = kind;
    }

    private String topmost() {
        String top = null;
        for (String kind : stage.keySet()) top = kind;
        return top;
    }

    /** Tidy the windows into the next arrangement: stacked, side by side, or one filling the stage. */
    void cycleLayout() {
        arrange((layout + 1) % 3);
    }

    void arrange(int next) {
        layout = next;
        if (next == SINGLE) {
            if (focus == null) return;
            List<String> others = shown();
            others.remove(focus);
            maximize(focus);
            if (!fills(focus)) maximize(focus);   // it already filled the stage
            parkedByLayout.clear();
            parkedByLayout.addAll(others);
            return;
        }
        for (String kind : parkedByLayout) {
            if (rail.remove(kind)) stage.put(kind, TOP);
        }
        parkedByLayout.clear();
        // Keep the order the eye sees: top to bottom, then left to right.
        List<String> order = shown();
        Collections.sort(order, (a, b) -> {
            Box p = stage.get(a), q = stage.get(b);
            int rows = Float.compare(p.y, q.y);
            return rows != 0 ? rows : Float.compare(p.x, q.x);
        });
        int n = order.size();
        for (int i = 0; i < n; i++) stage.put(order.get(i), tile(i, n, next));
        if (focus != null) focus(focus);
        else focus = topmost();
    }

    private static Box tile(int i, int n, int arrangement) {
        if (n == 1) return TOP;
        if (n == 2) {
            if (arrangement == STACKED) return i == 0 ? TOP : BOTTOM;
            return new Box(i * 0.5f, 0, 0.5f, 1);
        }
        if (arrangement == STACKED && n <= 4) return new Box(0, i / (float) n, 1, 1f / n);
        // A grid two wide; an odd last window takes the whole row.
        int rows = (n + 1) / 2;
        boolean alone = i == n - 1 && n % 2 == 1;
        return new Box(alone ? 0 : (i % 2) * 0.5f, (i / 2) / (float) rows, alone ? 1 : 0.5f, 1f / rows);
    }

    // --- persistence ------------------------------------------------------------

    String serialize() {
        StringBuilder b = new StringBuilder();
        b.append("layout\t").append(layout).append('\n');
        if (focus != null) b.append("focus\t").append(focus).append('\n');
        for (Map.Entry<String, Box> e : stage.entrySet()) write(b, "win", e.getKey(), e.getValue());
        for (String kind : rail) b.append("rail\t").append(kind).append('\n');
        for (Map.Entry<String, Box> e : last.entrySet()) write(b, "last", e.getKey(), e.getValue());
        for (Map.Entry<String, String> e : hosts.entrySet()) b.append("host\t").append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        for (Map.Entry<String, String> e : extras.entrySet()) {
            b.append("extra\t").append(e.getKey()).append('\t').append(e.getValue().replace('\n', ' ').replace('\t', ' ')).append('\n');
        }
        return b.toString();
    }

    private static void write(StringBuilder b, String tag, String kind, Box at) {
        b.append(tag).append('\t').append(kind).append('\t').append(at.x).append('\t').append(at.y)
                .append('\t').append(at.w).append('\t').append(at.h).append('\n');
    }

    /** The box in fields 2 to 5, or null when they are not four numbers. */
    private static Box read(String[] f) {
        if (f.length < 6) return null;
        try {
            Box b = new Box(Float.parseFloat(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4]),
                    Float.parseFloat(f[5]));
            return Float.isNaN(b.x + b.y + b.w + b.h) ? null : b.clamped();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The model stored by {@link #serialize}; lines it does not understand are skipped. */
    static StageModel parse(String text) {
        StageModel m = new StageModel();
        if (text == null) return m;
        for (String line : text.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 2 || f[1].isEmpty()) continue;
            switch (f[0]) {
                case "layout":
                    m.layout = "1".equals(f[1]) ? SIDE_BY_SIDE : "2".equals(f[1]) ? SINGLE : STACKED;
                    break;
                case "focus": m.focus = f[1]; break;
                case "win": {
                    Box b = read(f);
                    if (b != null && !m.rail.contains(f[1])) m.stage.put(f[1], b);
                    break;
                }
                case "slot":   // the earlier two-slot layout
                    if (f.length > 2 && !f[2].isEmpty() && ("0".equals(f[1]) || "1".equals(f[1]))
                            && !m.rail.contains(f[2])) m.stage.put(f[2], "0".equals(f[1]) ? TOP : BOTTOM);
                    break;
                case "rail": if (!m.stage.containsKey(f[1]) && !m.rail.contains(f[1])) m.rail.add(f[1]); break;
                case "last": {
                    Box b = read(f);
                    if (b != null) m.last.put(f[1], b);
                    break;
                }
                case "host": if (f.length > 2) m.hosts.put(f[1], f[2]); break;
                case "extra": if (f.length > 2) m.extras.put(f[1], f[2]); break;
                default: break;
            }
        }
        if (m.focus == null || !m.stage.containsKey(m.focus)) m.focus = m.topmost();
        else m.focus(m.focus);
        return m;
    }
}
