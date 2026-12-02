package com.plainphone.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Finds the element a recorded step meant among those on screen now. When unsure it finds
 * nothing: a flow that stops is better than one that taps the wrong thing.
 */
final class AutoMatcher {

    private AutoMatcher() {}

    /** An element on screen, as far as matching cares. */
    static final class Seen {
        String id = "", label = "", desc = "", cls = "", hint = "";
        boolean editable;
        int x, y;
    }

    static final class Result {
        /** Index of the element, or -1. */
        final int index;
        /** Several elements fit equally and nothing tells them apart. */
        final boolean unsure;

        private Result(int index, boolean unsure) {
            this.index = index;
            this.unsure = unsure;
        }
    }

    private static final Result NOTHING = new Result(-1, false);

    private static boolean same(String a, String b) {
        return a.trim().equalsIgnoreCase(b.trim());
    }

    /**
     * @param typing whether the step types into the element: a field's text changes, so its label
     *               says nothing then
     */
    static Result find(AutoScript.Target want, Map<String, String> values, List<Seen> screen,
                       boolean typing) {
        String label = typing ? "" : AutoScript.fill(want.label, values);
        String desc = AutoScript.fill(want.desc, values);
        String any = want.any;
        boolean named = AutoScript.hasInput(want.label) || AutoScript.hasInput(want.desc) || !any.isEmpty();
        List<Integer> best = new ArrayList<>();
        int top = 0, fitting = 0;
        for (int i = 0; i < screen.size(); i++) {
            Seen s = screen.get(i);
            if (typing && !s.editable) continue;
            boolean id = !want.id.isEmpty() && want.id.equals(s.id);
            // A message must never land in whatever other field happens to be showing.
            if (typing && !want.id.isEmpty() && !id) continue;
            // A name still sitting in the search box is not the row that carries it.
            if (!typing && s.editable && (!label.isEmpty() || !any.isEmpty())) continue;
            // What the element is called must still fit; an id alone is shared by every row of a list.
            if (!any.isEmpty()) {
                if (!same(any, s.label) && !same(any, s.desc)) continue;
            } else if (!label.isEmpty()) {
                if (!same(label, s.label)) continue;
            } else if (!desc.isEmpty()) {
                if (!same(desc, s.desc) && !(typing && id)) continue;
            } else if (!id && !typing) {
                continue;
            }
            int score = (id ? 8 : 0)
                    + (!any.isEmpty() ? 4 : 0)
                    + (!label.isEmpty() && same(label, s.label) ? 4 : 0)
                    + (!desc.isEmpty() && same(desc, s.desc) ? 3 : 0)
                    + (!want.cls.isEmpty() && want.cls.equals(s.cls) ? 1 : 0);
            fitting++;
            if (best.isEmpty() || score > top) {
                best.clear();
                top = score;
                best.add(i);
            } else if (score == top) {
                best.add(i);
            }
        }
        if (best.isEmpty()) return NOTHING;
        // Two things carry a name that was filled in (two people called the same): do not guess,
        // however much more one looks like what was recorded.
        if (named && fitting > 1) return new Result(-1, true);
        if (best.size() == 1) return new Result(best.get(0), false);
        if (want.x < 0) return new Result(-1, true);
        int nearest = -1;
        long distance = Long.MAX_VALUE;
        boolean tied = false;
        for (int i : best) {
            Seen s = screen.get(i);
            long dx = s.x - want.x, dy = s.y - want.y, d = dx * dx + dy * dy;
            if (d < distance) {
                distance = d;
                nearest = i;
                tied = false;
            } else if (d == distance) {
                tied = true;
            }
        }
        return tied ? new Result(-1, true) : new Result(nearest, false);
    }
}
