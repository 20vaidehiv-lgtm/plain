package com.plainphone.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

/**
 * One series, as bars or as a line over a faint fill, on a scale from zero. With a readout set,
 * touching a point writes its tip there; without one it is a small trend sketch.
 */
@SuppressLint("ViewConstructor")
final class CloudChart extends View {

    private final double[] values;
    private final boolean bars;
    private boolean[] bad;
    private String[] tips;
    private TextView readout;
    private int touched = -1;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final float unit;

    CloudChart(Context c, double[] values, boolean bars) {
        super(c);
        this.values = values;
        this.bars = bars;
        this.unit = c.getResources().getDisplayMetrics().density;
    }

    CloudChart readout(TextView into, String[] tips, boolean[] bad) {
        this.readout = into;
        this.tips = tips;
        this.bad = bad;
        return this;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int n = values.length;
        if (n == 0) return;
        float w = getWidth(), h = getHeight();
        double max = 0;
        for (double v : values) max = Math.max(max, v);
        if (max <= 0) max = 1;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(CloudUi.hair());
        canvas.drawRect(0, h - unit, w, h, paint);
        if (bars || n == 1) {
            float step = w / n, gap = Math.min(2 * unit, step / 4);
            float round = CloudUi.stage() ? 3 * unit : unit;
            for (int i = 0; i < n; i++) {
                // A day with nothing keeps a sliver, so the days can still be counted.
                float tall = Math.max(2 * unit, (float) (values[i] / max) * (h - 4 * unit));
                paint.setColor(bad != null && bad[i] ? CloudUi.bad() : CloudUi.data());
                paint.setAlpha(touched < 0 || touched == i ? 255 : 120);
                box.set(i * step + gap / 2, h - tall, (i + 1) * step - gap / 2, h);
                canvas.drawRoundRect(box, round, round, paint);
            }
            paint.setAlpha(255);
            return;
        }
        float inset = 2 * unit;
        path.rewind();
        for (int i = 0; i < n; i++) {
            float x = x(i, w), y = h - inset - (float) (values[i] / max) * (h - 3 * inset);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        Path fill = new Path(path);
        fill.lineTo(x(n - 1, w), h);
        fill.lineTo(x(0, w), h);
        fill.close();
        paint.setColor(CloudUi.data());
        paint.setAlpha(34);
        canvas.drawPath(fill, paint);
        paint.setAlpha(255);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * unit);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        if (touched >= 0) {
            canvas.drawCircle(x(touched, w), h - inset - (float) (values[touched] / max) * (h - 3 * inset),
                    4 * unit, paint);
        }
    }

    private float x(int i, float width) {
        float inset = 2 * unit;
        return inset + (width - 2 * inset) * i / Math.max(1, values.length - 1);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (readout == null || tips == null || values.length == 0 || getWidth() == 0) return false;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            // Sliding sideways reads along the chart; up and down still scrolls the page.
            int at = Math.max(0, Math.min(values.length - 1, (int) (e.getX() / getWidth() * values.length)));
            if (at != touched) {
                touched = at;
                readout.setText(tips[at]);
                invalidate();
            }
        }
        return true;
    }
}
