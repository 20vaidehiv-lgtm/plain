package com.plainphone.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Small views the Stage screens are assembled from. Sizes are in dp, text in sp. */
final class StageViews {

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static final int GLASS = 0x2EFFFFFF;
    static final int GLASS_EDGE = 0x38FFFFFF;
    static final int LIVE = 0xFF2FCB8E;
    static final int OFFLINE = 0xFF8A94A6;
    static final int WARN = 0xFFFFB347;

    private static final int[][] HOST_COLOURS = {
            {0xFF6D5EF5, 0xFF3B2DB8}, {0xFFFF9A4D, 0xFFE5571C}, {0xFF4CC9F0, 0xFF2A82B8}, {0xFF2FCB8E, 0xFF128F63}};

    private StageViews() {}

    static int dp(Context c, float v) {
        return UiKit.dp(c, v);
    }

    static TextView text(Context c, CharSequence s, float sp, int colour, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setTypeface(StageUi.font(c, weight));
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView line(Context c, CharSequence s, float sp, int colour, int weight) {
        TextView t = text(c, s, sp, colour, weight);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    static ImageView icon(Context c, String spec, int colour, float stroke, float sizeDp) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(new StageIcon(spec, colour, stroke));
        v.setLayoutParams(new ViewGroup.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    /** A touch target holding a centred icon. */
    static FrameLayout iconButton(Context c, String spec, int colour, float iconDp, String description, Runnable click) {
        FrameLayout b = new FrameLayout(c);
        ImageView i = icon(c, spec, colour, 2.1f, iconDp);
        b.addView(i, new FrameLayout.LayoutParams(dp(c, iconDp), dp(c, iconDp), Gravity.CENTER));
        b.setContentDescription(description);
        b.setOnClickListener(v -> click.run());
        return b;
    }

    /** The round frosted button of the menu bar. */
    static FrameLayout roundButton(Context c, String spec, String description, Runnable click) {
        FrameLayout b = iconButton(c, spec, 0xFFFFFFFF, 17, description, click);
        b.setBackground(pressable(c, GLASS, GLASS_EDGE, 17));
        return b;
    }

    static android.graphics.drawable.Drawable pressable(Context c, int fill, int edge, float radiusDp) {
        GradientDrawable shape = StageUi.glass(c, fill, edge, radiusDp);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(c, radiusDp));
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x40FFFFFF), shape, mask);
    }

    /** An app-like tile: a gradient rounded square with a white icon. */
    static FrameLayout tile(Context c, int top, int bottom, String iconSpec, float sizeDp) {
        FrameLayout t = new FrameLayout(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setCornerRadius(dp(c, sizeDp * 0.26f));
        t.setBackground(g);
        float inner = sizeDp * 0.5f;
        t.addView(icon(c, iconSpec, 0xFFFFFFFF, 2f, inner),
                new FrameLayout.LayoutParams(dp(c, inner), dp(c, inner), Gravity.CENTER));
        t.setLayoutParams(new ViewGroup.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return t;
    }

    /** {@link #tile} as a drawable, to sit beside a row's text. */
    static android.graphics.drawable.Drawable tileDrawable(Context c, int top, int bottom, String iconSpec,
                                                           float sizeDp) {
        GradientDrawable back = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        back.setCornerRadius(dp(c, sizeDp * 0.28f));
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{back, new StageIcon(iconSpec, 0xFFFFFFFF, 2f)});
        int size = dp(c, sizeDp);
        layers.setLayerSize(0, size, size);
        layers.setLayerSize(1, size / 2, size / 2);
        layers.setLayerGravity(1, Gravity.CENTER);
        layers.setBounds(0, 0, size, size);
        return layers;
    }

    static View dot(Context c, int colour, float sizeDp) {
        View v = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(colour);
        v.setBackground(g);
        v.setLayoutParams(new ViewGroup.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    // Computer state arrives often; touching a view only on a real change keeps the screen idle.

    static void setTextIfChanged(TextView view, CharSequence text) {
        if (!android.text.TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    static void setDotColour(View dot, int colour) {
        if (Integer.valueOf(colour).equals(dot.getTag())) return;
        dot.setTag(colour);
        ((GradientDrawable) dot.getBackground()).setColor(colour);
    }

    /** The tile colours of the {@code index}th paired computer. */
    static int[] hostColours(int index) {
        return HOST_COLOURS[Math.floorMod(index, HOST_COLOURS.length)];
    }
}
