package com.plainphone.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The card under the rail: the tip, quote or warning of the moment, beside the home art. */
@SuppressLint("ViewConstructor")
final class StageGlance extends LinearLayout {

    private final Runnable openArt;
    /** Closed with the cross: stays closed until reopened from the add menu, or the app restarts. */
    private static boolean dismissed;

    static boolean isClosed() {
        return dismissed;
    }

    static void reopen() {
        dismissed = false;
    }

    StageGlance(Context c, Runnable openArt) {
        super(c);
        this.openArt = openArt;
        setGravity(Gravity.CENTER_VERTICAL);
    }

    /** Rebuild from the current tip and art. Hides itself when there is neither. */
    void refresh() {
        Context c = getContext();
        removeAllViews();
        Tips.Entry tip = !dismissed && StageStore.glanceCard(c) ? Tips.current(c) : null;
        View art = !dismissed && StageStore.ART_CARD.equals(StageStore.artPlace(c)) ? ArtKit.homeArt(c) : null;
        if (tip == null && art == null) {
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        boolean warning = tip != null && tip.kind == Tips.Kind.WARNING;
        setBackground(StageUi.glass(c, 0x8C141A30, warning ? 0x88FFB347 : 0x33FFFFFF, 17));
        setPadding(dp(6), dp(6), dp(4), dp(6));

        if (art != null) {
            FrameLayout frame = new FrameLayout(c);
            frame.setBackground(StageUi.glass(c, 0x33000000, 0x40FFFFFF, 12));
            frame.setClipToOutline(true);
            frame.addView(art, new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.MATCH));
            // The art view keeps its own gestures, so the tap goes on a layer above it.
            View tap = new View(c);
            tap.setContentDescription("Home art");
            tap.setOnClickListener(v -> openArt.run());
            frame.addView(tap, new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.MATCH));
            addView(frame, tip != null ? new LayoutParams(dp(54), dp(54)) : new LayoutParams(0, dp(86), 1f));
        }
        if (tip == null) {
            addClose();
            return;
        }

        LinearLayout words = new LinearLayout(c);
        words.setOrientation(VERTICAL);
        words.addView(StageViews.line(c, sentenceCase(tip.kicker()), 11,
                warning ? StageViews.WARN : 0xFFC9C2FF, 700));
        TextView body = StageViews.text(c, tip.text, 13, 0xFFFFFFFF, 500);
        body.setMaxLines(2);
        body.setEllipsize(android.text.TextUtils.TruncateAt.END);
        body.setPadding(0, dp(3), 0, 0);
        words.addView(body);
        words.setMinimumHeight(dp(54));
        words.setGravity(Gravity.CENTER_VERTICAL);
        words.setOnClickListener(v -> {
            if (warning) {
                c.startActivity(new android.content.Intent(Config.isNerdMode(c)
                        ? android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
                        : android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
                return;
            }
            Tips.advance(c);
            refresh();
        });
        LayoutParams wp = new LayoutParams(0, StageViews.WRAP, 1f);
        wp.leftMargin = dp(10);
        addView(words, wp);

        addClose();
    }

    /** The cross closes the whole card, picture and text. */
    private void addClose() {
        FrameLayout close = StageViews.iconButton(getContext(), StageIcon.CLOSE, 0x8CFFFFFF, 11, "Hide the card", () -> {
            dismissed = true;
            refresh();
        });
        LayoutParams xp = new LayoutParams(dp(28), dp(28));
        xp.gravity = Gravity.TOP;
        addView(close, xp);
    }

    private static String sentenceCase(String upper) {
        return upper.isEmpty() ? upper : upper.charAt(0) + upper.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    private int dp(float v) {
        return StageViews.dp(getContext(), v);
    }
}
