package com.plainphone.app;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.IntConsumer;

/**
 * Controls for Stage settings pages. Pages add them to the column from {@link #screen}, where
 * {@link StageCards} draws the cards: headers and the free-standing controls break a card, rows
 * join one.
 */
final class StageForm {

    private StageForm() {}

    /** A "back, title" screen with an empty card column. */
    static LinearLayout screen(android.app.Activity a, String title) {
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(column);
        UiKit.screen(a, title, scroll);
        return column;
    }

    /** Keep {@code v} off the cards, with space above it. */
    static <T extends View> T loose(T v, int heightPx, int topMarginDp) {
        v.setTag(R.id.stage_row, Boolean.FALSE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(StageViews.MATCH, heightPx);
        p.topMargin = UiKit.dp(v.getContext(), topMarginDp);
        v.setLayoutParams(p);
        return v;
    }

    static void header(LinearLayout column, String text) {
        Context c = column.getContext();
        TextView h = new TextView(c);
        h.setText(text);
        h.setLetterSpacing(0.15f);   // how StageCards recognises a header
        column.addView(h);
    }

    static void note(LinearLayout column, String text) {
        TextView n = new TextView(column.getContext());
        n.setText(text);
        n.setTextSize(12.5f);
        n.setTypeface(StageUi.font(column.getContext(), 500));
        column.addView(n);
    }

    /** A tappable row: label, optional detail under it, optional value at the right. */
    static LinearLayout row(LinearLayout column, String label, String detail, String value, Runnable click) {
        Context c = column.getContext();
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(48, 36, 48, 36);   // the padding StageCards restyles
        row.setBackground(PlainDialog.rowBackground());
        if (click != null) row.setOnClickListener(v -> click.run());
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(c, label, 20, 0xFFFFFFFF));
        if (detail != null) {
            TextView d = text(c, detail, 13, 0xA6FFFFFF);
            d.setPadding(0, UiKit.dp(c, 3), 0, 0);
            words.addView(d);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f));
        if (value != null) {
            TextView v = text(c, value, 16, 0xB3FFFFFF);
            v.setPadding(UiKit.dp(c, 12), 0, 0, 0);
            row.addView(v);
        }
        if (click != null && !"On".equals(value) && !"Off".equals(value)) {
            android.widget.ImageView more = StageViews.icon(c, StageIcon.CHEVRON_RIGHT, 0xB3FFFFFF, 2.2f, 15);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(UiKit.dp(c, 15), UiKit.dp(c, 15));
            p.leftMargin = UiKit.dp(c, 6);
            row.addView(more, p);
        }
        column.addView(row);
        return row;
    }

    /** One choice out of a few, as a pill strip. */
    static View segmented(LinearLayout column, String[] labels, int selected, IntConsumer pick) {
        Context c = column.getContext();
        LinearLayout strip = new LinearLayout(c);
        strip.setBackground(StageUi.glass(c, 0x24FFFFFF, 0x1FFFFFFF, 15));
        int pad = UiKit.dp(c, 3);
        strip.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < labels.length; i++) {
            int at = i;
            TextView t = text(c, labels[i], 13.5f, 0xFFFFFFFF);
            t.setTypeface(StageUi.font(c, 700));
            t.setGravity(Gravity.CENTER);
            t.setBackground(StageViews.pressable(c, i == selected ? StageUi.VIOLET : 0, 0, 12));
            t.setOnClickListener(v -> pick.accept(at));
            strip.addView(t, new LinearLayout.LayoutParams(0, UiKit.dp(c, 36), 1f));
        }
        column.addView(loose(strip, StageViews.WRAP, 8));
        return strip;
    }

    /** A card of its own: label, minus, value, plus. Tapping the value runs {@code open}. */
    static void stepper(LinearLayout column, String label, String value, Runnable less, Runnable more,
                        Runnable open) {
        Context c = column.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(StageUi.glass(c, Skin.STAGE.card, Skin.STAGE.outline, 16));
        box.setPadding(UiKit.dp(c, 14), 0, UiKit.dp(c, 10), 0);
        TextView name = text(c, label, 16, 0xFFFFFFFF);
        name.setTypeface(StageUi.font(c, 700));
        box.addView(name, new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f));
        box.addView(step(c, "−", "Earlier", less), new LinearLayout.LayoutParams(UiKit.dp(c, 34), UiKit.dp(c, 34)));
        TextView shown = text(c, value, 21, 0xFFFFFFFF);
        shown.setTypeface(StageUi.mono(c, 700));
        shown.setGravity(Gravity.CENTER);
        shown.setMinWidth(UiKit.dp(c, 92));
        shown.setOnClickListener(v -> open.run());
        box.addView(shown, new LinearLayout.LayoutParams(StageViews.WRAP, StageViews.MATCH));
        box.addView(step(c, "+", "Later", more), new LinearLayout.LayoutParams(UiKit.dp(c, 34), UiKit.dp(c, 34)));
        column.addView(loose(box, UiKit.dp(c, 58), 8));
    }

    static TextView step(Context c, String sign, String description, Runnable run) {
        TextView b = text(c, sign, 20, 0xFFFFFFFF);
        b.setTypeface(StageUi.font(c, 700));
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(description);
        b.setBackground(StageViews.pressable(c, StageViews.GLASS, 0, 11));
        b.setOnClickListener(v -> run.run());
        return b;
    }

    /** The full-width button of a page: violet for the main action, glass otherwise. */
    static TextView button(LinearLayout column, String label, boolean primary, Runnable run) {
        Context c = column.getContext();
        TextView b = text(c, label, 15, 0xFFFFFFFF);
        b.setTypeface(StageUi.font(c, 700));
        b.setGravity(Gravity.CENTER);
        b.setBackground(StageViews.pressable(c, primary ? StageUi.VIOLET : StageViews.GLASS,
                primary ? StageUi.VIOLET : StageViews.GLASS_EDGE, 15));
        b.setOnClickListener(v -> run.run());
        column.addView(loose(b, UiKit.dp(c, 48), 12));
        return b;
    }

    private static TextView text(Context c, String s, float sp, int colour) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setTypeface(StageUi.font(c, 500));
        t.setIncludeFontPadding(false);
        return t;
    }
}
