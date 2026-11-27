package com.plainphone.app;

import android.content.Context;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

import java.util.HashMap;
import java.util.Map;

/** The building blocks of the Stage look: wallpaper, frosted fills and its two typefaces. */
final class StageUi {

    static final int VIOLET = 0xFF6D5EF5;

    private StageUi() {}

    private static final Map<String, Typeface> fonts = new HashMap<>();

    /** Hanken Grotesk, for everything outside windows' monospace content. */
    static Typeface font(Context context, int weight) {
        return variable(context, "fonts/HankenGrotesk.ttf", weight);
    }

    static Typeface mono(Context context, int weight) {
        return variable(context, "fonts/JetBrainsMono.ttf", weight);
    }

    private static synchronized Typeface variable(Context context, String asset, int weight) {
        String key = asset + "@" + weight;
        Typeface face = fonts.get(key);
        if (face == null) {
            face = new Typeface.Builder(context.getAssets(), asset)
                    .setFontVariationSettings("'wght' " + weight).build();
            if (face == null) face = Typeface.DEFAULT;
            fonts.put(key, face);
        }
        return face;
    }

    /** A translucent rounded panel with a hairline edge. */
    static GradientDrawable glass(Context context, int fill, int edge, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setStroke(Math.max(1, UiKit.dp(context, 1)), edge);
        g.setCornerRadius(UiKit.dp(context, radiusDp));
        return g;
    }

    /** A text editor as a pale sheet: dark text on frosted white. */
    static void paper(android.widget.EditText editor) {
        Context c = editor.getContext();
        editor.setBackground(glass(c, 0xEBF4F5FB, 0x40FFFFFF, 15));
        editor.setTextColor(StagePalette.LIGHT.ink);
        editor.setHintTextColor(StagePalette.LIGHT.dim);
        int pad = UiKit.dp(c, 16);
        editor.setPadding(pad, pad, pad, pad);
    }

    /** Soften {@code v} while something floats over it. Android 12 and up; earlier, the dimming
     *  layer on its own does the job. */
    static void blur(android.view.View v, boolean on) {
        if (android.os.Build.VERSION.SDK_INT < 31 || v == null) return;
        float radius = 14f * v.getResources().getDisplayMetrics().density;
        v.setRenderEffect(on ? android.graphics.RenderEffect.createBlurEffect(radius, radius,
                Shader.TileMode.CLAMP) : null);
    }

    /** Let the window background show through the status and navigation bars. */
    static void clearBars(android.view.Window window) {
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
        window.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
    }

    /** Frame a terminal that fills a page: a dark rounded card, clear of the screen's edges. */
    static void terminalCard(android.view.View terminal, android.widget.LinearLayout.LayoutParams place) {
        Context c = terminal.getContext();
        terminal.setBackground(glass(c, 0xFF10141B, 0x40FFFFFF, 16));
        terminal.setClipToOutline(true);
        int side = UiKit.dp(c, 10);
        place.setMargins(side, UiKit.dp(c, 2), side, side);
    }

    /** Put a page's list on one frosted card. */
    static void listPage(android.view.View list) {
        Context c = list.getContext();
        list.setBackground(glass(c, 0x8C141A30, 0x38FFFFFF, 16));
        list.setClipToOutline(true);
        android.view.ViewGroup.LayoutParams p = list.getLayoutParams();
        if (p instanceof android.view.ViewGroup.MarginLayoutParams) {
            int side = UiKit.dp(c, 12);
            ((android.view.ViewGroup.MarginLayoutParams) p).setMargins(side, UiKit.dp(c, 4), side, side);
        }
    }

    /** The chosen wallpaper. */
    static Drawable wallpaper(Context context) {
        return StageWallpaper.current(context).drawable();
    }

    /** The chosen wallpaper's ground colour, for covers that have to be opaque. */
    static int base(Context context) {
        return StageWallpaper.current(context).base;
    }
}
