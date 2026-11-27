package com.plainphone.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * The little picture of a parked window in the rail: a sketch of what that kind of window looks
 * like, not a snapshot (terminals, mirrors and web pages cannot be captured reliably).
 */
final class StageThumb extends Drawable {

    private final StageKind kind;
    private final float unit;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final StageIcon icon;

    StageThumb(Context c, StageKind kind) {
        this.kind = kind;
        this.unit = c.getResources().getDisplayMetrics().density;
        this.icon = new StageIcon(kind.icon, 0xFFFFFFFF, 2f);
    }

    @Override
    public void draw(Canvas c) {
        android.graphics.Rect b = getBounds();
        float w = b.width(), h = b.height();
        // The sketches are laid out for a 24 dp tall picture; centre them in a taller one.
        float drop = (h / unit - 24) / 2;
        switch (kind) {
            case WEB:
                fill(c, 0, 0, w, h, 0xFFFFFFFF, 5);
                bar(c, 4, drop + 2, w - 8 * unit, 0xFFFF9A4D);
                bar(c, 4, drop + 8, w - 8 * unit, 0xFFCDD3DF);
                bar(c, 4, drop + 14, w - 8 * unit, 0xFFCDD3DF);
                bar(c, 4, drop + 20, (w - 8 * unit) * 0.6f, 0xFFCDD3DF);
                break;
            case NOTES:
            case TODO:
                fill(c, 0, 0, w, h, kind == StageKind.NOTES ? 0xFFFFD25A : 0xFFF4F6FB, 5);
                int ink = kind == StageKind.NOTES ? 0x99A67C00 : 0xFFB9C1D3;
                bar(c, 5, drop + 4, w - 10 * unit, ink);
                bar(c, 5, drop + 10.5f, w - 10 * unit, ink);
                bar(c, 5, drop + 17, (w - 10 * unit) * 0.55f, ink);
                break;
            case SCREEN:
                gradient(c, 0xFF2753D6, 0xFF6D5EF5);
                fill(c, 4 * unit, 4 * unit, w * 0.4f, h * 0.38f, 0xD9FFFFFF, 2);
                fill(c, w * 0.56f, h * 0.5f, w * 0.36f, h * 0.26f, 0xFF10141B, 2);
                break;
            case SHELL:
                fill(c, 0, 0, w, h, 0xFF10141B, 5);
                bar(c, 5, drop + 4, w * 0.5f, 0xFF4FD08A);
                bar(c, 5, drop + 10.5f, w * 0.64f, 0xFF3A465C);
                bar(c, 5, drop + 17, w * 0.34f, 0xFF3A465C);
                break;
            default:
                gradient(c, kind.top, kind.bottom);
                int size = Math.round(16 * unit);
                int left = Math.round((w - size) / 2f), top = Math.round((h - size) / 2f);
                icon.setBounds(left, top, left + size, top + size);
                icon.draw(c);
                break;
        }
    }

    private void fill(Canvas c, float x, float y, float w, float h, int colour, float radiusDp) {
        paint.setShader(null);
        paint.setColor(colour);
        box.set(x, y, x + w, y + h);
        c.drawRoundRect(box, radiusDp * unit, radiusDp * unit, paint);
    }

    private void bar(Canvas c, float xDp, float yDp, float width, int colour) {
        fill(c, xDp * unit, yDp * unit, width, 3.5f * unit, colour, 2);
    }

    private void gradient(Canvas c, int from, int to) {
        android.graphics.Rect b = getBounds();
        paint.setColor(0xFF000000);
        paint.setShader(new LinearGradient(0, 0, b.width(), b.height(), from, to, Shader.TileMode.CLAMP));
        box.set(0, 0, b.width(), b.height());
        c.drawRoundRect(box, 5 * unit, 5 * unit, paint);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
