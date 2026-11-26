package com.plainphone.app;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The cards that float over the Stage home: the computer list under the menu bar, and the bottom
 * cards that ask which computer or what to do with a window. One at a time.
 */
final class StagePopups {

    private final FrameLayout host;
    private FrameLayout open;

    /** Told whenever a card opens or closes. */
    private Runnable changed = () -> {};

    StagePopups(FrameLayout host) {
        this.host = host;
    }

    void onChange(Runnable changed) {
        this.changed = changed;
    }

    boolean isOpen() {
        return open != null;
    }

    /** @return true when there was something to close. */
    boolean dismiss() {
        if (open == null) return false;
        host.removeView(open);
        open = null;
        changed.run();
        return true;
    }

    /** A dark frosted card sitting above the dock, with a heading. */
    Card bottom(String heading, String aside) {
        Context c = host.getContext();
        Card card = new Card(c, false);
        card.heading(heading, aside);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.WRAP, Gravity.BOTTOM);
        p.leftMargin = p.rightMargin = dp(11);
        p.bottomMargin = dp(86);
        p.topMargin = dp(44);
        show(card, p, 0x80080C1C);
        return card;
    }

    /** A dark card in the middle of the screen, led by a picture and a name: the menu of one thing. */
    Card center(View face, CharSequence name) {
        Context c = host.getContext();
        Card card = new Card(c, false);
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(9), dp(7), dp(9), dp(9));
        if (face != null) head.addView(face, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView title = StageViews.line(c, name, 15, 0xFFFFFFFF, 700);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f);
        if (face != null) tp.leftMargin = dp(11);
        head.addView(title, tp);
        card.rows.addView(head);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(260), StageViews.WRAP, Gravity.CENTER);
        p.topMargin = p.bottomMargin = dp(16);
        show(card, p, 0x9E080C1C);
        return card;
    }

    /** A light card dropping from the menu bar. */
    Card drop(String heading, int topPx) {
        Context c = host.getContext();
        Card card = new Card(c, true);
        card.heading(heading, null);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.WRAP, Gravity.TOP);
        p.leftMargin = p.rightMargin = dp(10);
        p.topMargin = topPx;
        p.bottomMargin = dp(16);
        show(card, p, 0x590A0E1E);
        return card;
    }

    private void show(Card card, FrameLayout.LayoutParams p, int dim) {
        dismiss();
        Context c = host.getContext();
        FrameLayout layer = new FrameLayout(c);
        layer.setBackgroundColor(dim);
        layer.setOnClickListener(v -> dismiss());
        ScrollView scroll = new ScrollView(c);
        scroll.setBackground(card.background());
        scroll.setClipToOutline(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(card.rows);
        card.rows.setClickable(true);   // taps between rows must not fall through to the scrim
        layer.addView(scroll, p);
        host.addView(layer, new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.MATCH));
        open = layer;
        changed.run();
        layer.setAlpha(0f);
        layer.animate().alpha(1f).setDuration(140).start();
    }

    /** The rows of an open card. Tapping a row closes the card and then runs its action. */
    final class Card {
        final LinearLayout rows;
        private final boolean light;
        private final int ink;
        private final int dim;

        private Card(Context c, boolean light) {
            this.light = light;
            this.ink = light ? 0xFF1B2030 : 0xFFFFFFFF;
            this.dim = light ? 0xFF6A7488 : 0xA6FFFFFF;
            rows = new LinearLayout(c);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setPadding(dp(9), dp(9), dp(9), dp(9));
        }

        private Drawable background() {
            return light ? StageUi.glass(host.getContext(), 0xF2FFFFFF, 0x40FFFFFF, 20)
                    : StageUi.glass(host.getContext(), 0xF21C2238, 0x38FFFFFF, 22);
        }

        private void heading(String heading, String aside) {
            Context c = host.getContext();
            LinearLayout line = new LinearLayout(c);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(9), dp(6), dp(9), dp(8));
            line.addView(StageViews.line(c, heading, 12.5f, dim, 700),
                    new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f));
            if (aside != null) line.addView(StageViews.line(c, aside, 11, dim, 500));
            rows.addView(line);
        }

        /** A computer: tile, name, address, state. */
        void computer(String name, String detail, String state, boolean connected, int[] colours, Runnable click) {
            Context c = host.getContext();
            LinearLayout row = row(click);
            row.addView(StageViews.tile(c, colours[0], colours[1], StageIcon.SERVER, 38));
            LinearLayout words = words(name, detail, ink);
            row.addView(words, wordsParams());
            row.addView(StageViews.dot(c, connected ? StageViews.LIVE : StageViews.OFFLINE, 8),
                    new LinearLayout.LayoutParams(dp(8), dp(8)));
            if (state != null) {
                TextView s = StageViews.line(c, state, 11, dim, 500);
                s.setTypeface(StageUi.mono(c, 500));
                s.setPadding(dp(6), 0, 0, 0);
                row.addView(s);
            }
            rows.addView(row);
        }

        /** A plain action with an icon. */
        void action(String icon, String label, String detail, boolean destructive, Runnable click) {
            Context c = host.getContext();
            LinearLayout row = row(click);
            int colour = destructive ? (light ? 0xFFD83A4A : 0xFFFF8A8A) : ink;
            row.addView(StageViews.icon(c, icon, colour, 2.1f, 18), new LinearLayout.LayoutParams(dp(18), dp(18)));
            row.addView(words(label, detail, colour), wordsParams());
            rows.addView(row);
        }

        /** A row led by a window kind's tile. */
        void window(StageKind kind, String detail, Runnable click) {
            Context c = host.getContext();
            LinearLayout row = row(click);
            row.addView(StageViews.tile(c, kind.top, kind.bottom, kind.icon, 32));
            row.addView(words(kind.label, detail, ink), wordsParams());
            rows.addView(row);
        }

        void divider() {
            View line = new View(host.getContext());
            line.setBackgroundColor(light ? 0x1F000000 : 0x24FFFFFF);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(StageViews.MATCH, 1);
            p.setMargins(dp(7), dp(7), dp(7), dp(7));
            rows.addView(line, p);
        }

        private LinearLayout row(Runnable click) {
            Context c = host.getContext();
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(46));
            row.setPadding(dp(9), dp(6), dp(9), dp(6));
            row.setBackground(StageViews.pressable(c, 0, 0, 13));
            row.setOnClickListener(v -> {
                dismiss();
                click.run();
            });
            return row;
        }

        private LinearLayout words(String label, String detail, int colour) {
            Context c = host.getContext();
            LinearLayout words = new LinearLayout(c);
            words.setOrientation(LinearLayout.VERTICAL);
            words.addView(StageViews.line(c, label, 15, colour, 700));
            if (detail != null) {
                TextView d = StageViews.line(c, detail, 11.5f, dim, 500);
                d.setPadding(0, dp(3), 0, 0);
                words.addView(d);
            }
            return words;
        }

        private LinearLayout.LayoutParams wordsParams() {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f);
            p.leftMargin = p.rightMargin = dp(11);
            return p;
        }
    }

    private int dp(float v) {
        return StageViews.dp(host.getContext(), v);
    }
}
