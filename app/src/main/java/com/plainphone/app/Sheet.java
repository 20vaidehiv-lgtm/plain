package com.plainphone.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.IntConsumer;

/**
 * A centered popup: a panel that fades in over a dimmed screen, for pick-lists and confirmations. It is
 * an overlay inside the Activity's content, not a dialog window; tapping outside closes it, and so does
 * Back when the Activity calls {@link #dismissTop}. One sheet per Activity: opening another replaces it.
 */
final class Sheet {

    private static final Map<Activity, Sheet> OPEN = new WeakHashMap<>();
    private static int panel() { return Skin.cur().surface; }
    private static int edge() { return Skin.cur().outline; }
    private static int dim() { return Skin.pick(0xFF808080, Skin.cur().dim); }
    private static int faint() { return Skin.pick(0xFF666666, 0x80FFFFFF); }

    private final Activity activity;
    private final ViewGroup host;
    private final FrameLayout overlay;
    private final LinearLayout panel;
    private final LinearLayout body;
    private final Typeface typeface;
    private boolean closing;
    private Runnable onClose;

    private Sheet(Activity activity, String title, String subtitle) {
        this.activity = activity;
        this.typeface = Fonts.current(activity);
        this.host = activity.findViewById(android.R.id.content);

        overlay = new FrameLayout(activity);
        View scrim = new View(activity);
        scrim.setBackgroundColor(0xA0000000);
        scrim.setOnClickListener(v -> dismiss());
        overlay.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(UiKit.dialogBackground(activity));
        UiKit.clipRounded(activity, panel, UiKit.R_MD);            // rows must not paint over the rounded border
        panel.setClickable(true);                                  // taps on the panel must not reach the scrim
        panel.setPadding(2, UiKit.dp(activity, 20), 2, UiKit.dp(activity, 16));

        View grab = new View(activity);
        GradientDrawable grabDrawable = new GradientDrawable();
        grabDrawable.setColor(Skin.pick(0xFF333333, Skin.cur().outline));
        grabDrawable.setCornerRadius(UiKit.dp(activity, 2));
        grab.setBackground(grabDrawable);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(UiKit.dp(activity, 36), UiKit.dp(activity, 4));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.bottomMargin = UiKit.dp(activity, 12);
        // centered popup: no grab handle

        if (title != null && !title.isEmpty()) {
            TextView t = text(title, 18, Skin.cur().ink);
            t.setPadding(48, 0, 48, subtitle == null || subtitle.isEmpty() ? UiKit.dp(activity, 8) : 0);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            panel.addView(t);
        }
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = text(subtitle, 13, dim());
            s.setPadding(48, UiKit.dp(activity, 4), 48, UiKit.dp(activity, 8));
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            panel.addView(s);
        }

        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new CappedScroll(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lp.leftMargin = lp.rightMargin = UiKit.dp(activity, 24);
        overlay.addView(panel, lp);
    }

    /** Open a sheet (replacing any open one). Fill it with {@link #setContent}. */
    static Sheet show(Activity activity, String title, String subtitle) {
        Sheet old = OPEN.get(activity);
        if (old != null) old.remove();
        Sheet sheet = new Sheet(activity, title, subtitle);
        OPEN.put(activity, sheet);
        blurBelow(sheet.host, true);
        sheet.host.addView(sheet.overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sheet.panel.setAlpha(0f);
        sheet.panel.post(() -> {
            sheet.panel.setScaleX(0.92f);
            sheet.panel.setScaleY(0.92f);
            sheet.panel.setAlpha(0f);
            sheet.panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        });
        return sheet;
    }

    /** In Stage, soften the screen under the sheet. */
    private static void blurBelow(android.view.ViewGroup host, boolean on) {
        if (!Skin.cur().stage) return;
        for (int i = 0; i < host.getChildCount(); i++) StageUi.blur(host.getChildAt(i), on);
    }

    /** True when a sheet was open and has been closed (call from the Activity's onBackPressed). */
    static boolean dismissTop(Activity activity) {
        Sheet s = OPEN.get(activity);
        if (s == null) return false;
        s.dismiss();
        return true;
    }

    static boolean isOpen(Activity activity) {
        return OPEN.containsKey(activity);
    }

    /** Replace what the sheet shows below its title (the sheet stays put, so lists can redraw on a tap). */
    void setContent(View... views) {
        body.removeAllViews();
        for (View v : views) body.addView(v);
    }

    /** Called once when the sheet closes, however it closes. */
    void onClose(Runnable r) {
        onClose = r;
    }

    void dismiss() {
        if (closing) return;
        closing = true;
        panel.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).setDuration(120).withEndAction(this::remove).start();
    }

    private void remove() {
        closing = true;
        if (OPEN.get(activity) == this) OPEN.remove(activity);
        if (overlay.getParent() != null) host.removeView(overlay);
        blurBelow(host, false);
        if (onClose != null) {
            Runnable r = onClose;
            onClose = null;
            r.run();
        }
    }

    // ---------------------------------------------------------------- building blocks

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(typeface);
        return t;
    }

    private static Drawable panelBackground(Context c) {
        GradientDrawable box = new GradientDrawable();
        box.setColor(panel());
        box.setStroke(1, edge());
        float r = UiKit.dp(c, UiKit.R_LG);
        box.setCornerRadius(r);
        return box;
    }

    private static Drawable rowBackground() {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed}, UiKit.pressedFill());
        d.setEnterFadeDuration(120);
        d.setExitFadeDuration(120);
        d.addState(new int[]{}, new ColorDrawable(panel()));
        return d;
    }

    /** One tappable row: an optional icon, the label, an optional dim detail on the right. */
    View optionRow(String icon, String label, String detail, Runnable click) {
        LinearLayout row = baseRow();
        if (icon != null) {
            ImageView iv = new ImageView(activity);
            iv.setImageDrawable(MiniIcons.byName(icon, UiKit.dp(activity, 22), Skin.pick(0xFF9A9A9A, Skin.cur().dim)));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(UiKit.dp(activity, 22), UiKit.dp(activity, 22));
            ip.rightMargin = UiKit.dp(activity, 16);
            row.addView(iv, ip);
        }
        TextView l = text(label, 18, Skin.cur().ink);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (detail != null && !detail.isEmpty()) {
            TextView d = text(detail, 13, faint());
            d.setSingleLine(true);
            d.setEllipsize(TextUtils.TruncateAt.START);
            d.setPadding(UiKit.dp(activity, 12), 0, 0, 0);
            row.addView(d);
        }
        row.setOnClickListener(v -> click.run());
        return row;
    }

    /** A check box (or radio button) row; {@code click} should flip the state and redraw. */
    View checkRow(String label, String note, boolean checked, boolean radio, boolean dimmed, Runnable click) {
        LinearLayout row = baseRow();
        row.addView(new CheckView(activity, checked, radio));
        TextView l = text(label, 18, Skin.cur().ink);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = UiKit.dp(activity, 16);
        row.addView(l, lp);
        if (note != null && !note.isEmpty()) {
            TextView n = text(note, 13, faint());
            n.setSingleLine(true);
            row.addView(n);
        }
        row.setAlpha(dimmed ? 0.4f : 1f);
        row.setOnClickListener(v -> click.run());
        return row;
    }

    /** A row of pill tabs (storage volumes); {@code counts[i] > 0} adds a small badge. */
    View tabs(String[] labels, int[] counts, int selected, IntConsumer pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(activity);
        row.setPadding(48, UiKit.dp(activity, 4), 48, UiKit.dp(activity, 10));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            boolean on = i == selected;
            TextView t = text(labels[i] + (counts[i] > 0 ? "  " + counts[i] : ""), 14, on ? Skin.cur().onAccent : Skin.pick(0xFFB5B5B5, Skin.cur().ink));
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(UiKit.dp(activity, 14), 0, UiKit.dp(activity, 14), 0);
            t.setBackground(on ? UiKit.rounded(activity, Skin.cur().accent, Skin.cur().accent, 1f, 17)
                    : UiKit.pressable(activity, Skin.cur().bg, Skin.cur().press, edge(), 1f, 17));
            t.setOnClickListener(v -> pick.accept(index));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, UiKit.dp(activity, 34));
            lp.rightMargin = UiKit.dp(activity, 6);
            row.addView(t, lp);
        }
        scroll.addView(row);
        return scroll;
    }

    /** Buttons side by side. {@code styles}: 0 plain, 1 white (main action), 2 red (destructive). */
    View buttons(String[] labels, int[] styles, Runnable[] actions) {
        LinearLayout row = new LinearLayout(activity);
        row.setPadding(48, UiKit.dp(activity, 12), 48, 0);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            int style = styles[i];
            TextView b = text(labels[i], 16, style == 1 ? Skin.cur().onAccent : style == 2 ? 0xFFE5484D : Skin.pick(0xFFE8E8E8, Skin.cur().ink));
            b.setGravity(Gravity.CENTER);
            b.setBackground(style == 1 ? UiKit.rounded(activity, Skin.cur().accent, Skin.cur().accent, 1f, 12)
                    : UiKit.pressable(activity, Skin.cur().bg, Skin.cur().press, style == 2 ? 0xFF3A1C1E : edge(), 1f, 12));
            b.setOnClickListener(v -> actions[index].run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiKit.dp(activity, 46), 1f);
            if (i > 0) lp.leftMargin = UiKit.dp(activity, 8);
            row.addView(b, lp);
        }
        return row;
    }

    private LinearLayout baseRow() {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(48, UiKit.dp(activity, 14), 48, UiKit.dp(activity, 14));
        row.setBackground(rowBackground());
        return row;
    }

    /** A scroll view that never grows taller than about two thirds of the screen. */
    private static final class CappedScroll extends ScrollView {
        CappedScroll(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.62f);
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
        }
    }
}
