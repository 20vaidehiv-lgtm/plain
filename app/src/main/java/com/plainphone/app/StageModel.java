package com.plainphone.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the Stage workspace is showing: two window slots (either may be empty), the rail of parked
 * windows, which window has focus, the layout, and which computer each window talks to. A window
 * is identified by its kind, so there is at most one of each.
 */
final class StageModel {

    static final int SLOTS = 2;
    static final int STACKED = 0, SIDE_BY_SIDE = 1, SINGLE = 2;

    final String[] slots = new String[SLOTS];
    final List<String> rail = new ArrayList<>();
    /** Kind to paired computer id, for windows that need one. */
    final Map<String, String> hosts = new LinkedHashMap<>();
    /** Kind to the token its content restores itself from. */
    final Map<String, String> extras = new LinkedHashMap<>();
    String focus;
    int layout = STACKED;

    int slotOf(String kind) {
        for (int i = 0; i < SLOTS; i++) if (kind.equals(slots[i])) return i;
        return -1;
    }

    /**
     * Put {@code kind} on the stage and focus it. It goes to {@code wanted} when that is a slot
     * number, else to the first empty slot, else it takes the place of the window that does not have
     * focus, which moves to the rail.
     */
    void open(String kind, int wanted) {
        rail.remove(kind);
        if (slotOf(kind) >= 0) {
            focus = kind;
            return;
        }
        int target = wanted >= 0 && wanted < SLOTS ? wanted : emptySlot();
        if (target < 0) target = focus != null && slotOf(focus) == 0 ? 1 : 0;
        if (slots[target] != null) park(slots[target]);
        slots[target] = kind;
        focus = kind;
    }

    void open(String kind) {
        open(kind, -1);
    }

    /** Move a window to the rail; its slot stays empty. */
    void minimize(String kind) {
        int at = slotOf(kind);
        if (at < 0) return;
        slots[at] = null;
        park(kind);
        if (kind.equals(focus)) focus = otherThan(kind);
    }

    /** Remove a window altogether, forgetting its computer and saved state. */
    void close(String kind) {
        int at = slotOf(kind);
        if (at >= 0) slots[at] = null;
        rail.remove(kind);
        hosts.remove(kind);
        extras.remove(kind);
        if (kind.equals(focus)) focus = otherThan(kind);
    }

    void focus(String kind) {
        if (slotOf(kind) >= 0) focus = kind;
    }

    void cycleLayout() {
        layout = (layout + 1) % 3;
    }

    /** The slots that are drawn: both, or in the single layout the focused one. */
    List<Integer> visibleSlots() {
        List<Integer> out = new ArrayList<>();
        if (layout != SINGLE) {
            for (int i = 0; i < SLOTS; i++) out.add(i);
            return out;
        }
        int at = focus == null ? -1 : slotOf(focus);
        if (at < 0) for (int i = SLOTS - 1; i >= 0; i--) if (slots[i] != null) at = i;
        out.add(at < 0 ? 0 : at);
        return out;
    }

    /** What the rail shows: parked windows, then any window the single layout is hiding. */
    List<String> railItems() {
        List<String> out = new ArrayList<>(rail);
        List<Integer> shown = visibleSlots();
        for (int i = 0; i < SLOTS; i++) if (slots[i] != null && !shown.contains(i)) out.add(slots[i]);
        return out;
    }

    /** Windows that exist, on the stage or parked. */
    List<String> windows() {
        List<String> out = new ArrayList<>();
        for (String slot : slots) if (slot != null) out.add(slot);
        out.addAll(rail);
        return out;
    }

    private int emptySlot() {
        for (int i = 0; i < SLOTS; i++) if (slots[i] == null) return i;
        return -1;
    }

    private void park(String kind) {
        rail.remove(kind);
        rail.add(kind);
    }

    private String otherThan(String kind) {
        for (String slot : slots) if (slot != null && !slot.equals(kind)) return slot;
        return null;
    }

    // --- persistence ------------------------------------------------------------

    String serialize() {
        StringBuilder b = new StringBuilder();
        b.append("layout\t").append(layout).append('\n');
        if (focus != null) b.append("focus\t").append(focus).append('\n');
        for (int i = 0; i < SLOTS; i++) if (slots[i] != null) b.append("slot\t").append(i).append('\t').append(slots[i]).append('\n');
        for (String kind : rail) b.append("rail\t").append(kind).append('\n');
        for (Map.Entry<String, String> e : hosts.entrySet()) b.append("host\t").append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        for (Map.Entry<String, String> e : extras.entrySet()) {
            b.append("extra\t").append(e.getKey()).append('\t').append(e.getValue().replace('\n', ' ').replace('\t', ' ')).append('\n');
        }
        return b.toString();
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
                case "slot":
                    if (f.length > 2 && !f[2].isEmpty() && ("0".equals(f[1]) || "1".equals(f[1]))
                            && m.slotOf(f[2]) < 0) m.slots[Integer.parseInt(f[1])] = f[2];
                    break;
                case "rail": if (m.slotOf(f[1]) < 0 && !m.rail.contains(f[1])) m.rail.add(f[1]); break;
                case "host": if (f.length > 2) m.hosts.put(f[1], f[2]); break;
                case "extra": if (f.length > 2) m.extras.put(f[1], f[2]); break;
                default: break;
            }
        }
        if (m.focus != null && m.slotOf(m.focus) < 0) m.focus = m.otherThan(m.focus);
        return m;
    }
}
