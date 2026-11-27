package com.plainphone.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The backgrounds Stage can sit on, all drawn in code. Positions are written for a 360 by 760
 * screen and stretched to whatever size they are given.
 */
enum StageWallpaper {
    CONTOUR("Contour", "Deep teal with map contour lines.", 0xFF0B1A1C),
    GRAPHITE("Graphite", "Near-black, one soft light and a fine dot grid.", 0xFF0D0E11),
    DUSK("Dusk ridges", "An evening sky over four hills.", 0xFF1B1530),
    AURORA("Aurora", "Blue, violet and teal glows on navy.", 0xFF0E1630);

    private static final float W = 360, H = 760;

    final String label;
    final String description;
    /** The darkest ground colour, for covers that have to be opaque. */
    final int base;

    StageWallpaper(String label, String description, int base) {
        this.label = label;
        this.description = description;
        this.base = base;
    }

    /** The stored name back to a wallpaper; anything unknown is the first. */
    static StageWallpaper parse(String stored) {
        for (StageWallpaper w : values()) if (w.name().equals(stored)) return w;
        return CONTOUR;
    }

    static StageWallpaper current(Context c) {
        return parse(c.getSharedPreferences("stage", Context.MODE_PRIVATE).getString("wallpaper", null));
    }

    static void choose(Context c, StageWallpaper wallpaper) {
        c.getSharedPreferences("stage", Context.MODE_PRIVATE).edit()
                .putString("wallpaper", wallpaper.name()).apply();
    }

    Drawable drawable() {
        return new Picture(this);
    }

    // --- drawing ------------------------------------------------------------

    /** Rendered pictures by wallpaper and size: contour lines are too many to trace every frame. */
    private static final Map<String, Bitmap> rendered = new LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > 6;
        }
    };

    private static synchronized Bitmap render(StageWallpaper which, int width, int height) {
        String key = which.name() + " " + width + "x" + height;
        Bitmap picture = rendered.get(key);
        if (picture == null) {
            picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            which.paint(new Canvas(picture), width, height);
            rendered.put(key, picture);
        }
        return picture;
    }

    private static final class Picture extends Drawable {
        private final StageWallpaper which;
        private final Paint copy = new Paint(Paint.FILTER_BITMAP_FLAG);
        private Bitmap picture;

        Picture(StageWallpaper which) {
            this.which = which;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            picture = bounds.isEmpty() ? null : render(which, bounds.width(), bounds.height());
        }

        @Override
        public void draw(Canvas canvas) {
            if (picture != null) canvas.drawBitmap(picture, getBounds().left, getBounds().top, copy);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private void paint(Canvas c, int width, int height) {
        c.drawColor(base);
        float sx = width / W, sy = height / H;
        switch (this) {
            case CONTOUR: contour(c, sx, sy); break;
            case GRAPHITE: graphite(c, sx, sy); break;
            case DUSK: dusk(c, sx, sy); break;
            case AURORA: aurora(c, width, height); break;
        }
    }

    private static Paint smooth() {
        return new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    }

    /** A soft round light: {@code colour} at the centre fading to nothing at {@code r}. */
    private static void light(Canvas c, float sx, float sy, float cx, float cy, float r, int colour) {
        Paint p = smooth();
        RadialGradient glow = new RadialGradient(cx, cy, r, colour, colour & 0x00FFFFFF, Shader.TileMode.CLAMP);
        Matrix stretch = new Matrix();
        stretch.setScale(sx, sy);
        glow.setLocalMatrix(stretch);
        p.setShader(glow);
        c.drawRect(0, 0, W * sx, H * sy, p);
    }

    private static void vertical(Canvas c, float width, float height, int[] colours, float[] stops) {
        Paint p = smooth();
        p.setShader(new LinearGradient(0, 0, 0, height, colours, stops, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, width, height, p);
    }

    private static void contour(Canvas c, float sx, float sy) {
        light(c, sx, sy, 300, 120, 460, 0xBF1C4A47);
        float unit = Math.min(sx, sy);
        float[][] hills = {{60, 170, 1.7f}, {330, 520, 0.4f}, {80, 760, 3.1f}};
        Paint line = smooth();
        line.setStyle(Paint.Style.STROKE);
        Path path = new Path();
        for (float[] hill : hills) {
            for (int i = 1; i <= 17; i++) {
                double r = i * 17, seed = hill[2];
                path.rewind();
                for (int k = 0; k <= 120; k++) {
                    double t = k / 120.0 * Math.PI * 2;
                    double wobble = 1 + 0.17 * Math.sin(3 * t + seed + i * 0.17)
                            + 0.09 * Math.sin(5 * t - seed * 2 + i * 0.11) + 0.05 * Math.sin(2 * t + i * 0.3);
                    float x = (float) (hill[0] + Math.cos(t) * r * wobble) * sx;
                    float y = (float) (hill[1] + Math.sin(t) * r * wobble * 0.86) * sy;
                    if (k == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                boolean major = i % 5 == 0;
                float alpha = (major ? 0.36f : 0.17f) * Math.max(0, 1 - i / 19f);
                line.setColor(Math.round(alpha * 255) << 24 | 0x7FE3C8);
                line.setStrokeWidth((major ? 1.5f : 1f) * unit);
                c.drawPath(path, line);
            }
        }
    }

    private static void graphite(Canvas c, float sx, float sy) {
        light(c, sx, sy, 180, -60, 560, 0xD93A3F4E);
        float unit = Math.min(sx, sy);
        Paint dot = smooth();
        dot.setColor(0x1CFFFFFF);
        float step = 18 * unit;
        for (float y = 1.5f * unit; y < H * sy; y += step) {
            for (float x = 1.5f * unit; x < W * sx; x += step) c.drawCircle(x, y, 1.05f * unit, dot);
        }
        vertical(c, W * sx, H * sy, new int[]{0x000D0E11, 0x400D0E11, 0xBF0D0E11}, new float[]{0f, 0.7f, 1f});
    }

    private static void dusk(Canvas c, float sx, float sy) {
        vertical(c, W * sx, H * sy,
                new int[]{0xFF15142B, 0xFF2E2250, 0xFF6D3A63, 0xFFC4685A, 0xFFC4685A},
                new float[]{0f, 0.42f, 0.64f, 0.77f, 1f});
        float unit = Math.min(sx, sy);
        Paint sun = smooth();
        float cx = 262 * sx, cy = 535 * sy;
        sun.setShader(new RadialGradient(cx, cy, 150 * unit, 0x8CFFB070, 0x00FFB070, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, 150 * unit, sun);
        sun.setShader(null);
        sun.setColor(0xE6FFC784);
        c.drawCircle(cx, cy, 42 * unit, sun);
        ridge(c, sx, sy, 572, 30, 0.4, 0xFF6E3C5E);
        ridge(c, sx, sy, 622, 32, 2.1, 0xFF4A2C4E);
        ridge(c, sx, sy, 670, 28, 4.4, 0xFF2F2040);
        ridge(c, sx, sy, 718, 24, 1.3, 0xFF1B1530);
    }

    private static void ridge(Canvas c, float sx, float sy, double base, double amp, double phase, int colour) {
        Path path = new Path();
        path.moveTo(0, H * sy);
        for (int x = 0; x <= W; x += 6) {
            double y = base - amp * (Math.sin(x / 58.0 + phase) * 0.62 + Math.sin(x / 23.0 + phase * 2.3) * 0.2
                    + Math.sin(x / 117.0 + phase * 0.7) * 0.5);
            path.lineTo(x * sx, (float) y * sy);
        }
        path.lineTo(W * sx, H * sy);
        path.close();
        Paint p = smooth();
        p.setColor(colour);
        c.drawPath(path, p);
    }

    private static void aurora(Canvas c, int width, int height) {
        // colour, centre x, centre y, radius x, radius y (fractions of the screen), drawn in this order
        int[] colours = {0xFF12C2A5, 0xFFB46BFF, 0xFF5B8CFF};
        float[][] glows = {{0.35f, 1.00f, 0.90f, 0.65f}, {0.95f, 0.28f, 0.80f, 0.55f}, {0.15f, 0.08f, 0.90f, 0.55f}};
        for (int i = 0; i < glows.length; i++) {
            RadialGradient glow = new RadialGradient(0, 0, 1f, colours[i], colours[i] & 0x00FFFFFF,
                    Shader.TileMode.CLAMP);
            Matrix place = new Matrix();
            place.setScale(Math.max(1f, width * glows[i][2] * 0.62f), Math.max(1f, height * glows[i][3] * 0.62f));
            place.postTranslate(width * glows[i][0], height * glows[i][1]);
            glow.setLocalMatrix(place);
            Paint p = smooth();
            p.setShader(glow);
            c.drawRect(0, 0, width, height, p);
        }
    }
}
