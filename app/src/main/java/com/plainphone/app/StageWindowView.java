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

/**
 * The frame of one window: title bar, optional computer chip, maximise, full screen, minimise and
 * close, and the content below. A narrow window drops maximise from its bar. Drag the title bar to move, any edge or corner to resize; double-tap the bar to maximise,
 * hold it for the window menu. A tap near an edge still reaches what is under it.
 */
@SuppressLint({"ViewConstructor", "ClickableViewAccessibility"})
final class StageWindowView extends LinearLayout {

    interface Listener {
        void onFocusWindow();
        void onMinimize();
        void onMaximize();
        void onFullscreen();
        void onClose();
        /** The window is being dragged: {@code grab} 0 moves it, else it names the edges held. */
        void onDrag(int grab, float dx, float dy);
        void onDragEnd();
        void onTitleHeld();
        void onHostChip();
    }

    private static final int BODY = 0xFF10141B, BAR = 0xFF171D27, BAR_INK = 0xFFD8E0F0, BAR_ICON = 0xFF9FB0CF;
    private static final float RADIUS = 16;
    /** How far in from a side or the bottom, from the top, and from a corner a resize can start. */
    private static final float EDGE_DP = 12, TOP_EDGE_DP = 10, CORNER_DP = 24;
    static final int LEFT = 1, RIGHT = 2, BOTTOM = 4, TOP = 8;

    private final StageKind kind;
    private final Listener listener;
    private final TextView title;
    private final TextView subtitle;
    private final LinearLayout hostChip;
    private final View hostDot;
    private final TextView hostName;
    private final ImageViewHolder maximizeIcon = new ImageViewHolder();
    private final View maximize;
    private final ImageViewHolder fullscreenIcon = new ImageViewHolder();
    private final java.util.List<View> extras = new java.util.ArrayList<>();
    /** The window's outline: its fill shows only as the ring around {@link #card}. */
    private final GradientDrawable back = new GradientDrawable();
    /** The title bar and content, held inside the ring. */
    private final LinearLayout card;
    private final GradientDrawable cardBack = new GradientDrawable();
    /** Covering the whole screen: no corners, border or resizing. */
    private boolean fullscreen;
    private boolean focusedWindow;

    private float downX, downY;
    private long lastBarTap;
    private boolean barDragging;
    private boolean barHeld;
    /** The edges under the finger when it went down, 0 for none; and whether it is resizing. */
    private int grab;
    private boolean resizing;
    private final Runnable hold = new Runnable() {
        @Override public void run() {
            barHeld = true;
            listener.onTitleHeld();
        }
    };

    private static final class ImageViewHolder {
        android.widget.ImageView view;
    }

    StageWindowView(Context c, StageKind kind, PanelContent content, View body, Listener listener) {
        super(c);
        this.kind = kind;
        this.listener = listener;
        setOrientation(VERTICAL);
        boolean light = kind.light();
        int barInk = light ? StagePalette.LIGHT.ink : BAR_INK;
        int barIcon = light ? 0xFF5B6478 : BAR_ICON;
        back.setCornerRadius(dp(RADIUS));
        setBackground(back);
        setClipToOutline(true);
        setElevation(dp(7));   // the same for all, so the order of the children still decides what is on top
        // The border is a ring of this view's own fill. Drawn as a stroke over content that runs to
        // the edge, the pale body showed through the smoothed pixels at the corners.
        card = new LinearLayout(c);
        card.setOrientation(VERTICAL);
        // Opaque: windows can lie over one another.
        cardBack.setColor(light ? 0xFFEDEFF7 : BODY);
        card.setBackground(cardBack);
        card.setClipToOutline(true);
        addView(card, new LayoutParams(StageViews.MATCH, StageViews.MATCH));

        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(light ? 0x99FFFFFF : BAR);
        bar.setPadding(dp(11), 0, dp(2), 0);

        // The name takes what the buttons leave, so they stay on the bar however narrow it gets.
        LinearLayout names = new LinearLayout(c);
        names.setGravity(Gravity.CENTER_VERTICAL);
        View glyph = StageViews.icon(c, kind.icon, barIcon, 2f, 15);
        names.addView(glyph, new LayoutParams(dp(15), dp(15)));

        title = StageViews.line(c, kind.label, 13.5f, barInk, 700);
        LayoutParams tp = new LayoutParams(StageViews.WRAP, StageViews.WRAP);
        tp.leftMargin = dp(7);
        names.addView(title, tp);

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
        names.addView(hostChip, cp);
        names.addView(subtitle, sp);
        bar.addView(names, new LayoutParams(0, StageViews.MATCH, 1f));

        View[] extra = content.titleButtons(c);
        if (extra != null) {
            for (View button : extra) {
                if (button.getParent() != null) ((ViewGroup) button.getParent()).removeView(button);
                button.setMinimumWidth(dp(34));
                bar.addView(button, new LayoutParams(StageViews.WRAP, StageViews.MATCH));
                extras.add(button);
            }
        }
        FrameLayout maximize = StageViews.iconButton(c, StageIcon.LAYOUT_SINGLE, barIcon, 13,
                "Maximise " + kind.label, listener::onMaximize);
        maximizeIcon.view = (android.widget.ImageView) maximize.getChildAt(0);
        this.maximize = maximize;
        bar.addView(maximize, new LayoutParams(dp(30), StageViews.MATCH));
        FrameLayout full = StageViews.iconButton(c, StageIcon.FULLSCREEN, barIcon, 13,
                "Full screen " + kind.label, listener::onFullscreen);
        fullscreenIcon.view = (android.widget.ImageView) full.getChildAt(0);
        bar.addView(full, new LayoutParams(dp(30), StageViews.MATCH));
        FrameLayout minimize = StageViews.iconButton(c, StageIcon.MINUS, barIcon, 15,
                "Minimise " + kind.label, listener::onMinimize);
        bar.addView(minimize, new LayoutParams(dp(30), StageViews.MATCH));
        FrameLayout close = StageViews.iconButton(c, StageIcon.CLOSE, barIcon, 13,
                "Close " + kind.label, listener::onClose);
        bar.addView(close, new LayoutParams(dp(30), StageViews.MATCH));
        bar.setOnTouchListener(this::onBarTouch);
        card.addView(bar, new LayoutParams(StageViews.MATCH, dp(36)));

        if (body.getParent() != null) ((ViewGroup) body.getParent()).removeView(body);
        FrameLayout holder = new FrameLayout(c);
        holder.addView(body, new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.MATCH));
        card.addView(holder, new LayoutParams(StageViews.MATCH, 0, 1f));

        if (light) {
            if (content instanceof StageLight) ((StageLight) content).useLightWindow();
            lighten(body);
        }
        setFocusedWindow(false);
    }

    /** Tell every view that can draw for a pale window to do so. */
    static void lighten(View v) {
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

    /** Whether the window fills the stage; its maximise button then restores it. */
    void setFilling(boolean filling) {
        int wanted = filling ? 1 : 0;
        if (Integer.valueOf(wanted).equals(maximizeIcon.view.getTag())) return;
        maximizeIcon.view.setTag(wanted);
        maximizeIcon.view.setImageDrawable(new StageIcon(filling ? StageIcon.LAYOUT_STACK : StageIcon.LAYOUT_SINGLE,
                kind.light() ? 0xFF5B6478 : BAR_ICON, 2.1f));
    }

    void setFullscreen(boolean on) {
        if (on == fullscreen) return;
        fullscreen = on;
        back.setCornerRadius(on ? 0 : dp(RADIUS));
        invalidateOutline();
        fullscreenIcon.view.setImageDrawable(new StageIcon(on ? StageIcon.FULLSCREEN_EXIT : StageIcon.FULLSCREEN,
                kind.light() ? 0xFF5B6478 : BAR_ICON, 2.1f));
        ((View) fullscreenIcon.view.getParent()).setContentDescription(
                (on ? "Leave full screen " : "Full screen ") + kind.label);
        setFocusedWindow(focusedWindow);
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float width = MeasureSpec.getSize(widthSpec) / getResources().getDisplayMetrics().density;
        show(maximize, !fullscreen && width >= 250);
        for (View extra : extras) show(extra, width >= 220);
        super.onMeasure(widthSpec, heightSpec);
    }

    private static void show(View v, boolean shown) {
        int wanted = shown ? VISIBLE : GONE;
        if (v.getVisibility() != wanted) v.setVisibility(wanted);
    }

    void setFocusedWindow(boolean focused) {
        focusedWindow = focused;
        int ring = fullscreen ? 0 : dp(1.6f);
        back.setColor(focused ? StageUi.VIOLET : kind.light() ? 0xFFD3D7E4 : 0xFF4B515C);
        cardBack.setCornerRadius(fullscreen ? 0 : dp(RADIUS) - ring);
        if (getPaddingLeft() != ring) setPadding(ring, ring, ring, ring);
        card.invalidateOutline();
    }

    // --- gestures ---------------------------------------------------------------

    private boolean onBarTouch(View bar, MotionEvent e) {
        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                barDragging = barHeld = false;
                postDelayed(hold, android.view.ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (barHeld) return true;
                if (!barDragging && Math.hypot(dx, dy) > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    barDragging = true;
                    removeCallbacks(hold);
                }
                if (barDragging) listener.onDrag(0, dx, dy);
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(hold);
                if (barDragging) {
                    listener.onDragEnd();
                } else if (!barHeld) {
                    if (e.getEventTime() - lastBarTap < android.view.ViewConfiguration.getDoubleTapTimeout()) {
                        lastBarTap = 0;
                        listener.onMaximize();
                    } else {
                        lastBarTap = e.getEventTime();
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(hold);
                if (barDragging) listener.onDragEnd();
                return true;
            default:
                return true;
        }
    }

    private int edgesAt(float x, float y) {
        if (fullscreen) return 0;
        float corner = dp(CORNER_DP), edge = dp(EDGE_DP);
        boolean nearLeft = x <= corner, nearRight = x >= getWidth() - corner;
        if (y <= corner && (nearLeft || nearRight)) return TOP | (nearLeft ? LEFT : RIGHT);
        if (y >= getHeight() - corner && (nearLeft || nearRight)) return BOTTOM | (nearLeft ? LEFT : RIGHT);
        if (x <= edge) return LEFT;
        if (x >= getWidth() - edge) return RIGHT;
        if (y >= getHeight() - edge) return BOTTOM;
        return y <= dp(TOP_EDGE_DP) ? TOP : 0;
    }

    /**
     * Whether the finger has now moved far enough to be resizing. On a plain edge it has to pull
     * across that edge; moving along it is left to the content, so lists still scroll there.
     */
    private boolean startsResize(MotionEvent e) {
        if (grab == 0) return false;
        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
        if (Math.hypot(dx, dy) <= android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
            return false;
        }
        boolean sideways = (grab & (LEFT | RIGHT)) != 0;
        boolean corner = sideways && (grab & (TOP | BOTTOM)) != 0;
        boolean across = sideways ? Math.abs(dx) > Math.abs(dy) : Math.abs(dy) >= Math.abs(dx);
        if (!corner && !across) {
            grab = 0;
            return false;
        }
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            listener.onFocusWindow();
            grab = edgesAt(e.getX(), e.getY());
            resizing = false;
            downX = e.getRawX();
            downY = e.getRawY();
            return false;   // a tap here belongs to the content
        }
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && startsResize(e)) {
            resizing = true;
            return true;
        }
        return false;
    }

    /** Content that claims the gesture at once (a map, a web page) must not shut out the edges. */
    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        if (disallow && grab != 0) return;
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return grab != 0;   // nothing under the finger took it
            case MotionEvent.ACTION_MOVE:
                if (!resizing) resizing = startsResize(e);
                if (resizing) listener.onDrag(grab, e.getRawX() - downX, e.getRawY() - downY);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (resizing) listener.onDragEnd();
                resizing = false;
                grab = 0;
                return true;
            default:
                return true;
        }
    }

    private int dp(float v) {
        return StageViews.dp(getContext(), v);
    }
}
