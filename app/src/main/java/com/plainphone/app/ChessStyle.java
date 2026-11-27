package com.plainphone.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/**
 * The boxes and type of the chess screens in either home style. They are written in Minimal's
 * terms (black fills, thin grey outlines, white for the chosen one); in Stage those become frosted
 * cards and violet.
 */
final class ChessStyle {

    private ChessStyle() {}

    private static final float RADIUS = 12;

    static Typeface font(Context c) {
        return Skin.cur().stage ? StageUi.font(c, 600) : Fonts.current(c);
    }

    /** The page behind everything: black, or clear so the wallpaper shows. */
    static int ground() {
        return Skin.pick(Color.BLACK, Color.TRANSPARENT);
    }

    /** Text on the chosen box. */
    static int onAccent() {
        return Skin.pick(Color.BLACK, Color.WHITE);
    }

    /** Stage: lay the first, back, forward and last move buttons out as four equal pills. */
    static void transport(android.view.ViewGroup row) {
        if (!Skin.cur().stage) return;
        Context c = row.getContext();
        int side = UiKit.dp(c, 10);
        row.setPadding(side, UiKit.dp(c, 8), side, UiKit.dp(c, 8));
        for (int i = 0; i < row.getChildCount(); i++) {
            android.widget.TextView button = (android.widget.TextView) row.getChildAt(i);
            button.setTranslationX(0);
            button.setGravity(android.view.Gravity.CENTER);
            button.setTypeface(StageUi.mono(c, 700));
            button.setTextSize(15);
            button.setBackground(StageViews.pressable(c, 0x8C141A30, 0x38FFFFFF, 12));
            android.widget.LinearLayout.LayoutParams p =
                    (android.widget.LinearLayout.LayoutParams) button.getLayoutParams();
            p.leftMargin = p.rightMargin = UiKit.dp(c, 3);
            button.setLayoutParams(p);
        }
    }

    /** What stands before a pickable row's name. */
    static String mark(boolean picked) {
        if (Skin.cur().stage) return picked ? "◉  " : "○  ";
        return picked ? "[x] " : "[ ] ";
    }

    /** Stage: the rows of a chess list on one card, clear of the screen's edges. */
    static void listCard(android.widget.ListView list) {
        if (!Skin.cur().stage) return;
        list.setBackground(StageCards.listCard(list));
        list.setClipToOutline(true);
        list.post(() -> {   // once the page has given the list its place
            if (!(list.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams)) return;
            int side = UiKit.dp(list.getContext(), 12);
            ((android.view.ViewGroup.MarginLayoutParams) list.getLayoutParams()).setMargins(side, 0, side, side);
            list.requestLayout();
        });
    }

    static Drawable box(Context c, int fill, int stroke, float strokeWidth, float radius) {
        if (!Skin.cur().stage) return UiKit.rounded(c, fill, stroke, strokeWidth, radius);
        if (fill == Color.BLACK && stroke == Color.WHITE) {   // somewhere to type: a clearer edge
            return UiKit.rounded(c, 0x8C141A30, 0x80FFFFFF, 2f, RADIUS);
        }
        if (fill == Color.WHITE) return UiKit.rounded(c, StageUi.VIOLET, 0, 0f, RADIUS);
        return UiKit.rounded(c, fill == Color.BLACK || fill == Color.TRANSPARENT ? 0x8C141A30 : fill,
                0x38FFFFFF, 1f, RADIUS);
    }

    static Drawable press(Context c, int fill, int pressed, int stroke, float strokeWidth, float radius) {
        if (!Skin.cur().stage) return UiKit.pressable(c, fill, pressed, stroke, strokeWidth, radius);
        if (fill == Color.TRANSPARENT) {   // a bare icon: only the press shows
            return UiKit.pressable(c, fill, 0x40FFFFFF, 0, 0f, radius);
        }
        return UiKit.pressable(c, fill == Color.WHITE ? StageUi.VIOLET : 0x8C141A30, StageUi.VIOLET,
                0x38FFFFFF, 1f, RADIUS);
    }
}
