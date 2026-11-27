package com.plainphone.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import java.util.List;

/**
 * The stage itself: places each window by its {@link StageModel.Box}, leaving a gap between
 * neighbours. On a landscape screen the axes are exchanged, so windows stacked in portrait sit
 * side by side. Boxes passed in and out are always the portrait ones.
 */
final class StageTiles extends ViewGroup {

    private static final float GAP_DP = 8, SNAP_DP = 12, MIN_W_DP = 150, MIN_H_DP = 96;

    /** A child's place. */
    static final class At extends ViewGroup.LayoutParams {
        StageModel.Box box;

        At(StageModel.Box box) {
            super(0, 0);
            this.box = box;
        }
    }

    private boolean turned;
    /** While set, only this child shows, on the whole stage (the keyboard is up). */
    private View solo;

    StageTiles(Context c) {
        super(c);
    }

    void setTurned(boolean landscape) {
        turned = landscape;
    }

    void setSolo(View child) {
        if (solo == child) return;
        solo = child;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int wanted = solo == null || v == solo ? VISIBLE : INVISIBLE;
            if (v.getVisibility() != wanted) v.setVisibility(wanted);
        }
        requestLayout();
    }

    void put(View child, StageModel.Box box) {
        if (child.getParent() != this) {
            if (child.getParent() != null) ((ViewGroup) child.getParent()).removeView(child);
            addView(child, new At(box));
            child.setVisibility(solo == null || child == solo ? VISIBLE : INVISIBLE);
            return;
        }
        At at = (At) child.getLayoutParams();
        if (at.box.equals(box)) return;
        at.box = box;
        requestLayout();
    }

    /** Make the children's drawing order match {@code backToFront}. */
    void order(List<View> backToFront) {
        int offset = getChildCount() - backToFront.size();
        for (int i = 0; i < backToFront.size(); i++) {
            if (getChildAt(offset + i) != backToFront.get(i)) {
                for (View v : backToFront) if (v.getParent() == this) v.bringToFront();
                return;
            }
        }
    }

    /**
     * Where a window that started at {@code from} ends up after dragging by {@code dx, dy} pixels:
     * moving it when {@code grab} is 0, else resizing from the grabbed edges. Edges near the
     * stage's or another window's edge stick to it.
     */
    StageModel.Box drag(View child, StageModel.Box from, int grab, float dx, float dy) {
        float w = Math.max(1, getWidth()), h = Math.max(1, getHeight());
        StageModel.Box start = shownAs(from);
        float left = start.x * w, top = start.y * h, right = left + start.w * w, bottom = top + start.h * h;
        float minW = Math.min(dp(MIN_W_DP), w), minH = Math.min(dp(MIN_H_DP), h);
        if (grab == 0) {
            float width = right - left, height = bottom - top;
            left = clamp(left + dx, 0, w - width);
            top = clamp(top + dy, 0, h - height);
            left += stick(child, true, w, left, left + width);
            top += stick(child, false, h, top, top + height);
            right = left + width;
            bottom = top + height;
        } else {
            if ((grab & StageWindowView.LEFT) != 0) {
                left = clamp(left + dx, 0, right - minW);
                left += stick(child, true, w, left);
            }
            if ((grab & StageWindowView.RIGHT) != 0) {
                right = clamp(right + dx, left + minW, w);
                right += stick(child, true, w, right);
            }
            if ((grab & StageWindowView.TOP) != 0) {
                top = clamp(top + dy, 0, bottom - minH);
                top += stick(child, false, h, top);
            }
            if ((grab & StageWindowView.BOTTOM) != 0) {
                bottom = clamp(bottom + dy, top + minH, h);
                bottom += stick(child, false, h, bottom);
            }
        }
        return shownAs(new StageModel.Box(left / w, top / h, (right - left) / w, (bottom - top) / h));
    }

    /** The turn is its own inverse, so this converts either way. */
    private StageModel.Box shownAs(StageModel.Box box) {
        return turned ? box.turned() : box;
    }

    /** How far to shift so the nearest of {@code edges} meets a nearby edge; 0 when none is close. */
    private float stick(View moving, boolean horizontal, float size, float... edges) {
        float best = dp(SNAP_DP) + 1, shift = 0;
        for (float edge : edges) {
            for (float target : new float[]{0, size}) {
                if (Math.abs(target - edge) < best) {
                    best = Math.abs(target - edge);
                    shift = target - edge;
                }
            }
            for (int i = 0; i < getChildCount(); i++) {
                View other = getChildAt(i);
                if (other == moving || !(other instanceof StageWindowView)) continue;
                StageModel.Box b = shownAs(((At) other.getLayoutParams()).box);
                float start = (horizontal ? b.x : b.y) * size;
                float end = start + (horizontal ? b.w : b.h) * size;
                for (float target : new float[]{start, end}) {
                    if (Math.abs(target - edge) < best) {
                        best = Math.abs(target - edge);
                        shift = target - edge;
                    }
                }
            }
        }
        return shift;
    }

    private static float clamp(float v, float low, float high) {
        return Math.max(low, Math.min(Math.max(low, high), v));
    }

    /** The pixel rectangle of a box, with half a gap taken off each side that has a neighbour. */
    private int[] rect(StageModel.Box box, int w, int h) {
        StageModel.Box b = shownAs(box);
        int half = Math.round(dp(GAP_DP) / 2f);
        int left = Math.round(b.x * w) + (b.x > 0.001f ? half : 0);
        int top = Math.round(b.y * h) + (b.y > 0.001f ? half : 0);
        int right = Math.round((b.x + b.w) * w) - (b.x + b.w < 0.999f ? half : 0);
        int bottom = Math.round((b.y + b.h) * h) - (b.y + b.h < 0.999f ? half : 0);
        return new int[]{left, top, Math.max(left, right), Math.max(top, bottom)};
    }

    private int[] rectOf(View child, int w, int h) {
        return child == solo ? new int[]{0, 0, w, h} : rect(((At) child.getLayoutParams()).box, w, h);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(w, h);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            int[] r = rectOf(child, w, h);
            child.measure(MeasureSpec.makeMeasureSpec(r[2] - r[0], MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(r[3] - r[1], MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            int[] at = rectOf(child, r - l, b - t);
            child.layout(at[0], at[1], at[2], at[3]);
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
