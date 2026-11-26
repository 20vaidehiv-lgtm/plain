package com.plainphone.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The frame of one window: title bar, optional computer chip, minimise, and the content below. */
@SuppressLint("ViewConstructor")
final class StageWindowView extends LinearLayout {

    interface Listener {
        void onFocusWindow();
        void onMinimize();
        void onTitleHeld();
        void onHostChip();
    }

    private static final int BODY = 0xFF10141B, BAR = 0xFF171D27, BAR_INK = 0xFFD8E0F0, BAR_ICON = 0xFF9FB0CF;
    private static final float RADIUS = 16;

    private final StageKind kind;
    private final Listener listener;
    private final TextView title;
    private final TextView subtitle;
    private final LinearLayout hostChip;
    private final View hostDot;
    private final TextView hostName;

    StageWindowView(Context c, StageKind kind, PanelContent content, View body, Listener listener) {
        super(c);
        this.kind = kind;
        this.listener = listener;
        setOrientation(VERTICAL);
        GradientDrawable back = new GradientDrawable();
        boolean light = kind.light();
        int barInk = light ? StagePalette.LIGHT.ink : BAR_INK;
        int barIcon = light ? 0xFF5B6478 : BAR_ICON;
        back.setColor(light ? 0xE6F4F5FB : BODY);
        back.setCornerRadius(dp(RADIUS));
        setBackground(back);
        setClipToOutline(true);
        // The border is drawn over the content, which runs to the edges.
        setPadding(0, 0, 0, 0);

        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(light ? 0x99FFFFFF : BAR);
        bar.setPadding(dp(11), 0, dp(2), 0);

        View glyph = StageViews.icon(c, kind.icon, barIcon, 2f, 15);
        bar.addView(glyph, new LayoutParams(dp(15), dp(15)));

        title = StageViews.line(c, kind.label, 13.5f, barInk, 700);
        LayoutParams tp = new LayoutParams(StageViews.WRAP, StageViews.WRAP);
        tp.leftMargin = dp(7);
        bar.addView(title, tp);

        subtitle = StageViews.line(c, "", 11.5f, light ? StagePalette.LIGHT.dim : 0x99D8E0F0, 500);
        LayoutParams sp = new LayoutParams(0, StageViews.WRAP, 1f);
        sp.leftMargin = dp(7);

        hostChip = new LinearLayout(c);
        hostChip.setGravity(Gravity.CENTER_VERTICAL);
        hostChip.setBackground(StageViews.pressable(c, 0x38788296, 0, 10));
        hostChip.setPadding(dp(8), 0, dp(6), 0);
        hostDot = StageViews.dot(c, StageViews.OFFLINE, 6);
        hostChip.addView(hostDot, new LayoutParams(dp(6), dp(6)));
        hostName = StageViews.line(c, "", 11, BAR_INK, 600);
        hostName.setMaxWidth(dp(96));
        LayoutParams np = new LayoutParams(StageViews.WRAP, StageViews.WRAP);
        np.leftMargin = np.rightMargin = dp(4);
        hostChip.addView(hostName, np);
        hostChip.addView(StageViews.icon(c, StageIcon.CHEVRON_DOWN, BAR_INK, 3f, 9), new LayoutParams(dp(9), dp(9)));
        hostChip.setOnClickListener(v -> listener.onHostChip());
        hostChip.setVisibility(GONE);
        LayoutParams cp = new LayoutParams(StageViews.WRAP, dp(21));
        cp.leftMargin = dp(8);
        bar.addView(hostChip, cp);
        bar.addView(subtitle, sp);

        View[] extra = content.titleButtons(c);
        if (extra != null) {
            for (View button : extra) {
                if (button.getParent() != null) ((ViewGroup) button.getParent()).removeView(button);
                button.setMinimumWidth(dp(34));
                bar.addView(button, new LayoutParams(StageViews.WRAP, StageViews.MATCH));
            }
        }
        FrameLayout minimize = StageViews.iconButton(c, StageIcon.MINUS, barIcon, 15,
                "Minimise " + kind.label, listener::onMinimize);
        bar.addView(minimize, new LayoutParams(dp(40), StageViews.MATCH));
        bar.setOnLongClickListener(v -> {
            listener.onTitleHeld();
            return true;
        });
        addView(bar, new LayoutParams(StageViews.MATCH, dp(36)));

        if (body.getParent() != null) ((ViewGroup) body.getParent()).removeView(body);
        FrameLayout holder = new FrameLayout(c);
        holder.addView(body, new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.MATCH));
        addView(holder, new LayoutParams(StageViews.MATCH, 0, 1f));

        if (light) {
            if (content instanceof StageLight) ((StageLight) content).useLightWindow();
            lighten(body);
        }
        setFocusedWindow(false);
    }

    /** Tell every view that can draw for a pale window to do so. */
    private static void lighten(View v) {
        if (v instanceof StageLight) ((StageLight) v).useLightWindow();
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) lighten(group.getChildAt(i));
        }
    }

    /** The content's own title, shown after the window's name when it says something more. */
    void setTitle(String contentTitle, String hostLabel) {
        String detail = contentTitle == null ? "" : contentTitle;
        if (hostLabel != null && detail.startsWith(hostLabel)) detail = detail.substring(hostLabel.length());
        detail = detail.replaceFirst("^[\\s·:|-]+", "");
        if (detail.equalsIgnoreCase(kind.label) || detail.equalsIgnoreCase(kind.id)) detail = "";
        StageViews.setTextIfChanged(subtitle, detail);
    }

    /** Show which computer the window talks to; null hides the chip. */
    void setHost(String label, boolean connected) {
        int wanted = label == null ? GONE : VISIBLE;
        if (hostChip.getVisibility() != wanted) hostChip.setVisibility(wanted);
        if (label == null) return;
        StageViews.setTextIfChanged(hostName, label);
        StageViews.setDotColour(hostDot, connected ? StageViews.LIVE : StageViews.OFFLINE);
    }

    void setFocusedWindow(boolean focused) {
        GradientDrawable border = new GradientDrawable();
        border.setColor(0);
        border.setCornerRadius(dp(RADIUS));
        border.setStroke(dp(focused ? 1.6f : 1f), focused ? StageUi.VIOLET : 0x40FFFFFF);
        setForeground(border);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) listener.onFocusWindow();
        return false;
    }

    private int dp(float v) {
        return StageViews.dp(getContext(), v);
    }
}
