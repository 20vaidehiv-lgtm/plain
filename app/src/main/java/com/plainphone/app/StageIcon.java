package com.plainphone.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.List;

/**
 * Stroke icons on a 24-unit grid (lucide style), drawn from the same SVG path data the
 * Stage mockup uses. Spec items are separated by '|': {@code P:<path d>}, {@code R:x,y,w,h,r},
 * {@code C:cx,cy,r}.
 */
final class StageIcon extends Drawable {

    static final String TERMINAL = "P:M4 6l6 6-6 6M12 18h8";
    static final String MONITOR = "R:3,4,18,12,2|P:M8 20h8M12 16v4";
    static final String PULSE = "P:M3 12h4l3-8 4 16 3-8h4";
    static final String BARS = "P:M4 20h16M7 16v-5M12 16V5M17 16V8";
    static final String GLOBE = "C:12,12,9|P:M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18";
    static final String SYNC = "P:M20 7a8 8 0 00-14-2M4 4v4h4M4 17a8 8 0 0014 2M20 20v-4h-4";
    static final String PLUS = "P:M12 5v14M5 12h14";
    static final String MINUS = "P:M5 12h14";
    static final String CHEVRON_DOWN = "P:M6 9l6 6 6-6";
    static final String KEYBOARD = "R:2.5,6,19,12,2.5|P:M6.5 10h.01M10 10h.01M14 10h.01M17.5 10h.01M8 14h8";
    static final String COMMAND = "P:M9 9V6a3 3 0 10-3 3h12a3 3 0 10-3-3v12a3 3 0 103-3H6a3 3 0 103 3z";
    static final String LAYOUT = "R:3,4,18,16,2|P:M12 4v16";
    static final String LAYOUT_STACK = "R:3,4,18,16,2|P:M3 12h18";
    static final String LAYOUT_SINGLE = "R:3,4,18,16,2";
    static final String ARROW_LEFT = "P:M19 12H5M11 6l-6 6 6 6";
    static final String BACK = "P:M20 12H4.5M11 5.5L4.5 12l6.5 6.5";
    static final String FULLSCREEN = "P:M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5";
    static final String FULLSCREEN_EXIT = "P:M9 4v5H4M20 9h-5V4M15 20v-5h5M4 15h5v5";
    static final String ARROW_DOWN = "P:M12 5v14M6 13l6 6 6-6";
    static final String ARROW_UP = "P:M12 19V5M6 11l6-6 6 6";
    static final String ALERT = "P:M12 4L2.5 20h19zM12 10v4.5M12 17.5h.01";
    static final String CROSS_CIRCLE = "C:12,12,9|P:M9 9l6 6M15 9l-6 6";
    static final String MINUS_CIRCLE = "C:12,12,9|P:M8 12h8";
    static final String PLAY = "P:M7 5l12 7-12 7z";
    static final String CLOUD = "P:M7 18a4 4 0 01-.5-7.97A6 6 0 0118 9.5a4.25 4.25 0 01-.5 8.5z";
    static final String SERVER = "R:3,4,18,7,2|R:3,13,18,7,2|P:M7 7.5h.01M7 16.5h.01";
    static final String CHECK = "P:M5 12l5 5L20 7";
    static final String PENCIL = "P:M4 20h4L19 9l-4-4L4 16z|P:M13 7l4 4";
    static final String CHECK_CIRCLE = "C:12,12,9|P:M8 12l3 3 5-6";
    static final String LOCK = "R:5,11,14,10,2|P:M8 11V8a4 4 0 018 0v3";
    static final String PAWN = "C:12,7,3|P:M9 11h6M10 11l-1 8M14 11l1 8M7 21h10";
    static final String MIC = "R:9,3,6,11,3|P:M5 11a7 7 0 0014 0M12 18v3";
    static final String FILE = "P:M6 3h8l4 4v14H6z|P:M14 3v4h4";
    static final String FILE_CODE = "P:M6 3h8l4 4v14H6z|P:M14 3v4h4M10 12l-2 2 2 2M14 12l2 2-2 2";
    static final String IMAGE = "R:3,4,18,16,2|C:9,10,1.6|P:M4 18l5-5 4 4 3-3 4 4";
    static final String CHIP = "R:7,7,10,10,1.5|P:M10 3v4M14 3v4M10 17v4M14 17v4M3 10h4M3 14h4M17 10h4M17 14h4";

    static final String GRID = "R:4,4,6,6,1.5|R:14,4,6,6,1.5|R:4,14,6,6,1.5|R:14,14,6,6,1.5";
    static final String POWER = "P:M12 3v9M6.5 7a8 8 0 1011 0";
    static final String SEARCH = "C:11,11,7|P:M21 21l-4.3-4.3";
    static final String CLOSE = "P:M6 6l12 12M18 6L6 18";
    static final String CHEVRON_LEFT = "P:M15 6l-6 6 6 6";
    static final String CHEVRON_RIGHT = "P:M9 6l6 6-6 6";

    private final List<Object[]> ops = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float strokeUnits;
    private final Path scratch = new Path();

    StageIcon(String spec, int color, float strokeUnits) {
        this.strokeUnits = strokeUnits;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        for (String item : spec.split("\\|")) {
            char kind = item.charAt(0);
            String body = item.substring(2);
            if (kind == 'P') {
                ops.add(new Object[]{'P', parsePath(body)});
            } else {
                String[] f = body.split(",");
                float[] v = new float[f.length];
                for (int i = 0; i < f.length; i++) v[i] = Float.parseFloat(f[i]);
                ops.add(new Object[]{kind, v});
            }
        }
    }

    void setColor(int color) {
        paint.setColor(color);
        invalidateSelf();
    }

    @Override
    public void draw(Canvas c) {
        android.graphics.Rect b = getBounds();
        float sc = Math.min(b.width(), b.height()) / 24f;
        c.save();
        c.translate(b.left, b.top);
        c.scale(sc, sc);
        paint.setStrokeWidth(strokeUnits);
        for (Object[] op : ops) {
            char k = (Character) op[0];
            if (k == 'P') {
                c.drawPath((Path) op[1], paint);
            } else if (k == 'R') {
                float[] v = (float[]) op[1];
                c.drawRoundRect(new RectF(v[0], v[1], v[0] + v[2], v[1] + v[3]), v[4], v[4], paint);
            } else {
                float[] v = (float[]) op[1];
                c.drawCircle(v[0], v[1], v[2], paint);
            }
        }
        c.restore();
    }

    @Override public void setAlpha(int a) { paint.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    // --- tiny SVG path parser (M L H V C S Q A Z, absolute + relative) ---------------

    private static Path parsePath(String d) {
        Path p = new Path();
        int[] pos = {0};
        char cmd = 0;
        float cx = 0, cy = 0, sx = 0, sy = 0, lcx = 0, lcy = 0;
        char prev = 0;
        int n = d.length();
        while (true) {
            skip(d, pos);
            if (pos[0] >= n) break;
            char ch = d.charAt(pos[0]);
            if (Character.isLetter(ch)) { cmd = ch; pos[0]++; }
            else if (cmd == 'M') cmd = 'L';
            else if (cmd == 'm') cmd = 'l';
            boolean rel = Character.isLowerCase(cmd);
            switch (Character.toUpperCase(cmd)) {
                case 'M': {
                    float x = num(d, pos), y = num(d, pos);
                    if (rel) { x += cx; y += cy; }
                    p.moveTo(x, y); cx = sx = x; cy = sy = y;
                    break;
                }
                case 'L': {
                    float x = num(d, pos), y = num(d, pos);
                    if (rel) { x += cx; y += cy; }
                    p.lineTo(x, y); cx = x; cy = y;
                    break;
                }
                case 'H': {
                    float x = num(d, pos); if (rel) x += cx;
                    p.lineTo(x, cy); cx = x;
                    break;
                }
                case 'V': {
                    float y = num(d, pos); if (rel) y += cy;
                    p.lineTo(cx, y); cy = y;
                    break;
                }
                case 'C': {
                    float x1 = num(d, pos), y1 = num(d, pos), x2 = num(d, pos), y2 = num(d, pos),
                            x = num(d, pos), y = num(d, pos);
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                    p.cubicTo(x1, y1, x2, y2, x, y);
                    lcx = x2; lcy = y2; cx = x; cy = y;
                    break;
                }
                case 'S': {
                    float x2 = num(d, pos), y2 = num(d, pos), x = num(d, pos), y = num(d, pos);
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                    char pu = Character.toUpperCase(prev);
                    float x1 = (pu == 'C' || pu == 'S') ? 2 * cx - lcx : cx;
                    float y1 = (pu == 'C' || pu == 'S') ? 2 * cy - lcy : cy;
                    p.cubicTo(x1, y1, x2, y2, x, y);
                    lcx = x2; lcy = y2; cx = x; cy = y;
                    break;
                }
                case 'Q': {
                    float x1 = num(d, pos), y1 = num(d, pos), x = num(d, pos), y = num(d, pos);
                    if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                    p.quadTo(x1, y1, x, y); cx = x; cy = y;
                    break;
                }
                case 'A': {
                    float rx = num(d, pos), ry = num(d, pos), rot = num(d, pos);
                    int large = (int) flag(d, pos), sweep = (int) flag(d, pos);
                    float x = num(d, pos), y = num(d, pos);
                    if (rel) { x += cx; y += cy; }
                    arc(p, cx, cy, rx, ry, rot, large != 0, sweep != 0, x, y);
                    cx = x; cy = y;
                    break;
                }
                case 'Z': {
                    p.close(); cx = sx; cy = sy;
                    break;
                }
                default:
                    return p;
            }
            prev = cmd;
        }
        return p;
    }

    private static void skip(String d, int[] pos) {
        while (pos[0] < d.length() && (d.charAt(pos[0]) == ' ' || d.charAt(pos[0]) == ',')) pos[0]++;
    }

    private static float flag(String d, int[] pos) {
        skip(d, pos);
        return d.charAt(pos[0]++) == '1' ? 1 : 0;
    }

    private static float num(String d, int[] pos) {
        skip(d, pos);
        int s = pos[0], i = s;
        int n = d.length();
        if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++;
        boolean dot = false;
        while (i < n) {
            char c = d.charAt(i);
            if (c >= '0' && c <= '9') i++;
            else if (c == '.' && !dot) { dot = true; i++; }
            else break;
        }
        pos[0] = i;
        return Float.parseFloat(d.substring(s, i));
    }

    /** SVG endpoint arc -> Path.arcTo via the centre parameterisation. */
    private static void arc(Path p, float x0, float y0, float rx, float ry, float rotDeg,
                            boolean large, boolean sweep, float x, float y) {
        if (rx == 0 || ry == 0 || (x0 == x && y0 == y)) { p.lineTo(x, y); return; }
        rx = Math.abs(rx); ry = Math.abs(ry);
        double phi = Math.toRadians(rotDeg), cp = Math.cos(phi), sp = Math.sin(phi);
        double dx = (x0 - x) / 2.0, dy = (y0 - y) / 2.0;
        double x1 = cp * dx + sp * dy, y1 = -sp * dx + cp * dy;
        double lam = (x1 * x1) / (rx * rx) + (y1 * y1) / (ry * ry);
        if (lam > 1) { double s = Math.sqrt(lam); rx *= s; ry *= s; }
        double num = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1;
        double den = rx * rx * y1 * y1 + ry * ry * x1 * x1;
        double co = Math.sqrt(Math.max(0, num / den)) * (large == sweep ? -1 : 1);
        double cxp = co * rx * y1 / ry, cyp = -co * ry * x1 / rx;
        double cx = cp * cxp - sp * cyp + (x0 + x) / 2.0, cy = sp * cxp + cp * cyp + (y0 + y) / 2.0;
        double th1 = Math.atan2((y1 - cyp) / ry, (x1 - cxp) / rx);
        double th2 = Math.atan2((-y1 - cyp) / ry, (-x1 - cxp) / rx);
        double dth = th2 - th1;
        if (sweep && dth < 0) dth += 2 * Math.PI;
        else if (!sweep && dth > 0) dth -= 2 * Math.PI;
        // Ellipse arcs with rotation are not used by the icon set; rotation is ignored by arcTo.
        RectF oval = new RectF((float) (cx - rx), (float) (cy - ry), (float) (cx + rx), (float) (cy + ry));
        p.arcTo(oval, (float) Math.toDegrees(th1), (float) Math.toDegrees(dth), false);
    }
}
