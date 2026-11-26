package com.plainphone.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The Stage look of the screens that stand between the user and something: a glass card. */
final class StageGate {

    /** The countdown ring, with room for a picture in the middle. */
    @SuppressLint("ViewConstructor")
    static final class Ring extends FrameLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float left = 1f;

        Ring(Context c) {
            super(c);
            setWillNotDraw(false);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(StageViews.dp(c, 6));
        }

        /** How much of the wait remains, from 1 down to 0. */
        void setRemaining(float fraction) {
            left = Math.max(0f, Math.min(1f, fraction));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float inset = paint.getStrokeWidth() / 2f;
            box.set(inset, inset, getWidth() - inset, getHeight() - inset);
            paint.setColor(0x33FFFFFF);
            c.drawOval(box, paint);
            paint.setColor(StageViews.WARN);
            c.drawArc(box, -90, 360 * left, false, paint);
        }
    }

    private final Activity activity;
    private final LinearLayout card;

    /** Fill the screen with an empty card; add to it top to bottom. */
    StageGate(Activity activity) {
        this.activity = activity;
        ScrollView screen = new ScrollView(activity);
        screen.setFillViewport(true);
        screen.setBackgroundColor(0x6B080C1C);
        FrameLayout centre = new FrameLayout(activity);
        card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(StageUi.glass(activity, 0xD91C2238, 0x38FFFFFF, 28));
        int pad = dp(24);
        card.setPadding(pad, dp(30), pad, pad);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.WRAP, Gravity.CENTER);
        p.setMargins(dp(30), dp(40), dp(30), dp(40));
        centre.addView(card, p);
        screen.addView(centre);
        activity.setContentView(screen);
    }

    /** A ring around the app's icon (or around a lock when no app is named). */
    Ring ring(String packageName) {
        Ring ring = new Ring(activity);
        View face;
        if (packageName != null) {
            ImageView icon = new ImageView(activity);
            StageIcons.into(icon, packageName);
            face = icon;
        } else {
            face = StageViews.tile(activity, 0xFF6D5EF5, 0xFF3B2DB8, StageIcon.LOCK, 56);
        }
        ring.addView(face, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER));
        card.addView(ring, new LinearLayout.LayoutParams(dp(104), dp(104)));
        return ring;
    }

    TextView title(CharSequence text) {
        return line(text, 21, 0xFFFFFFFF, 800, 18);
    }

    TextView body(CharSequence text) {
        return line(text, 14, 0xCCFFFFFF, 500, 8);
    }

    /** The big seconds count. */
    TextView count() {
        return line("", 52, 0xFFFFFFFF, 800, 14);
    }

    TextView hint(CharSequence text) {
        return line(text, 11.5f, 0x99FFFFFF, 500, 14);
    }

    TextView button(String label, boolean primary, Runnable action) {
        TextView b = StageViews.text(activity, label, 15, 0xFFFFFFFF, 700);
        b.setGravity(Gravity.CENTER);
        b.setBackground(StageViews.pressable(activity, primary ? StageUi.VIOLET : StageViews.GLASS,
                primary ? StageUi.VIOLET : StageViews.GLASS_EDGE, 15));
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(StageViews.MATCH, dp(48));
        p.topMargin = dp(12);
        card.addView(b, p);
        return b;
    }

    private TextView line(CharSequence text, float sp, int colour, int weight, int topDp) {
        TextView t = StageViews.text(activity, text, sp, colour, weight);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(StageViews.MATCH, StageViews.WRAP);
        p.topMargin = dp(topDp);
        card.addView(t, p);
        return t;
    }

    private int dp(float v) {
        return StageViews.dp(activity, v);
    }
}
