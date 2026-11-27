package com.plainphone.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

import java.util.HashMap;
import java.util.Map;

/** The building blocks of the Stage look: wallpaper, frosted fills and its two typefaces. */
final class StageUi {

    static final int BASE = 0xFF0E1630;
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

    static Drawable wallpaper() {
        return new Wallpaper();
    }

    /**
     * The aurora: three soft elliptical glows over a navy base. Positions and sizes are fractions
     * of the screen, taken from the mockup.
     */
    private static final class Wallpaper extends Drawable {
        // colour, centre x, centre y, radius x, radius y (fractions), drawn in this order
        private static final float[][] GLOWS = {
                {0.35f, 1.00f, 0.90f, 0.65f},
                {0.95f, 0.28f, 0.80f, 0.55f},
                {0.15f, 0.08f, 0.90f, 0.55f}};
        private static final int[] COLOURS = {0xFF12C2A5, 0xFFB46BFF, 0xFF5B8CFF};
        private static final float FADE = 0.62f;

        private final Paint[] paints = new Paint[GLOWS.length];

        @Override
        protected void onBoundsChange(Rect bounds) {
            for (int i = 0; i < GLOWS.length; i++) {
                float rx = Math.max(1f, bounds.width() * GLOWS[i][2] * FADE);
                float ry = Math.max(1f, bounds.height() * GLOWS[i][3] * FADE);
                float cx = bounds.left + bounds.width() * GLOWS[i][0];
                float cy = bounds.top + bounds.height() * GLOWS[i][1];
                RadialGradient glow = new RadialGradient(0, 0, 1f, COLOURS[i], COLOURS[i] & 0x00FFFFFF,
                        Shader.TileMode.CLAMP);
                Matrix place = new Matrix();
                place.setScale(rx, ry);
                place.postTranslate(cx, cy);
                glow.setLocalMatrix(place);
                paints[i] = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
                paints[i].setShader(glow);
            }
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            canvas.drawColor(BASE);
            for (Paint paint : paints) if (paint != null) canvas.drawRect(b, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
