package com.plainphone.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Gives a plain settings column the Stage look without rebuilding the page: consecutive rows are
 * gathered onto frosted cards, section headers are reworded, and a "Label: value" row shows its
 * value (or a switch, for On and Off) on the right. Pages keep adding the same views they always
 * have.
 */
final class StageCards {

    private StageCards() {}

    private static final float HEADER_SPACING = 0.1f;

    static void install(LinearLayout column) {
        Context c = column.getContext();
        int side = dp(c, 12);
        column.setPadding(side, column.getPaddingTop(), side, dp(c, 24));
        column.setBackground(new Cards(column));
        column.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View child) { style(child); }
            @Override public void onChildViewRemoved(View parent, View child) {}
        });
        for (int i = 0; i < column.getChildCount(); i++) style(column.getChildAt(i));
    }

    private static boolean isHeader(View v) {
        return v instanceof TextView && ((TextView) v).getLetterSpacing() >= HEADER_SPACING;
    }

    /** Whether a child of the column belongs on a card. */
    private static boolean isRow(View v) {
        if (v.getVisibility() != View.VISIBLE || v.getHeight() == 0) return false;
        if (Boolean.FALSE.equals(v.getTag(R.id.stage_row))) return false;
        if (v instanceof Button || v instanceof EditText || v.getClass() == View.class) return false;
        if (v.getBackground() instanceof GradientDrawable) return false;   // already a box of its own
        return true;
    }

    /** The side padding pages give their own two-column rows. */
    private static final int PLAIN_ROW_PADDING = 48;

    static void style(View child) {
        if (Boolean.FALSE.equals(child.getTag(R.id.stage_row))) return;   // placed by the page
        if (child instanceof LinearLayout && child.getPaddingLeft() == PLAIN_ROW_PADDING) {
            Context c = child.getContext();
            child.setPadding(dp(c, 14), dp(c, 13), dp(c, 14), dp(c, 13));
            styleWords((LinearLayout) child);
            return;
        }
        if (!(child instanceof TextView) || child instanceof Button || child instanceof EditText) return;
        TextView t = (TextView) child;
        Context c = t.getContext();
        float sp = t.getTextSize() / c.getResources().getDisplayMetrics().scaledDensity;
        if (isHeader(t)) {
            t.setTag(R.id.stage_row, Boolean.FALSE);
            String text = t.getText().toString();
            if (!text.isEmpty() && text.equals(text.toUpperCase(java.util.Locale.ROOT))) {
                t.setText(text.charAt(0) + text.substring(1).toLowerCase(java.util.Locale.ROOT));
            }
            t.setTextColor(0x99FFFFFF);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            t.setTypeface(StageUi.font(c, 700));
            t.setPadding(dp(c, 6), dp(c, 18), dp(c, 6), dp(c, 8));
            t.setLetterSpacing(0f);
            return;
        }
        if (!t.isClickable() && sp < 15f) {   // a footnote under a card
            t.setTag(R.id.stage_row, Boolean.FALSE);
            t.setTextColor(0x99FFFFFF);
            t.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
            return;
        }
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTypeface(StageUi.font(c, 700));
        t.setPadding(dp(c, 14), dp(c, 15), dp(c, 14), dp(c, 15));
        t.setCompoundDrawablePadding(dp(c, 10));
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        splitValue(t);
        t.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int count) {}
            @Override public void onTextChanged(CharSequence s, int a, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                t.removeTextChangedListener(this);
                splitValue(t);
                t.addTextChangedListener(this);
            }
        });
    }

    /** Restyle the texts inside a row a page built itself: label, detail, value or switch. */
    private static void styleWords(ViewGroup row) {
        Context c = row.getContext();
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            if (v instanceof ViewGroup) {
                styleWords((ViewGroup) v);
                continue;
            }
            if (!(v instanceof TextView) || v instanceof Button || v instanceof EditText) continue;
            TextView t = (TextView) v;
            float sp = t.getTextSize() / c.getResources().getDisplayMetrics().scaledDensity;
            String text = t.getText().toString();
            if (sp >= 18f) {
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                t.setTypeface(StageUi.font(c, 700));
            } else if (sp >= 14f && ("On".equals(text) || "Off".equals(text))) {
                t.setText("");
                t.setContentDescription(text);
                t.setCompoundDrawablesWithIntrinsicBounds(null, null, new Value(c, text, false), null);
            } else if (sp >= 14f) {
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                t.setTypeface(StageUi.mono(c, 600));
            } else {
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                t.setTypeface(StageUi.font(c, 500));
            }
        }
    }

    /** Move the part after ": " to the right-hand end. */
    private static void splitValue(TextView t) {
        String text = t.getText().toString();
        int at = text.lastIndexOf(": ");
        String value = null;
        if (at > 0 && text.length() - at - 2 <= 24 && text.indexOf('\n') < 0) {
            value = text.substring(at + 2);
            t.setText(text.substring(0, at));
        }
        Drawable end = value != null || t.isClickable() ? new Value(t.getContext(), value, t.isClickable()) : null;
        t.setCompoundDrawablesWithIntrinsicBounds(t.getCompoundDrawables()[0], null, end, null);
    }

    /** The right-hand end of a row: a switch, or the value and a chevron. */
    static final class Value extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float unit;
        private final String text;
        private final Boolean on;
        private final boolean chevron;
        private final float textWidth;

        Value(Context c, String value, boolean clickable) {
            unit = c.getResources().getDisplayMetrics().density;
            on = "On".equals(value) ? Boolean.TRUE : "Off".equals(value) ? Boolean.FALSE : null;
            text = on == null ? value : null;
            chevron = on == null && clickable;
            paint.setTypeface(StageUi.mono(c, 600));
            paint.setTextSize(12.5f * c.getResources().getDisplayMetrics().scaledDensity);
            textWidth = text == null ? 0 : paint.measureText(text);
        }

        @Override public int getIntrinsicWidth() {
            if (on != null) return Math.round(42 * unit);
            return Math.round(textWidth + (chevron ? (text == null ? 8 : 18) * unit : 0));
        }

        @Override public int getIntrinsicHeight() { return Math.round(24 * unit); }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float mid = b.exactCenterY();
            if (on != null) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(on ? StageUi.VIOLET : 0x40FFFFFF);
                canvas.drawRoundRect(new RectF(b.left, mid - 12 * unit, b.left + 42 * unit, mid + 12 * unit),
                        12 * unit, 12 * unit, paint);
                paint.setColor(0xFFFFFFFF);
                canvas.drawCircle(b.left + (on ? 30 : 12) * unit, mid, 9 * unit, paint);
                return;
            }
            paint.setColor(0xB3FFFFFF);
            if (text != null) {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawText(text, b.left, mid - (paint.ascent() + paint.descent()) / 2f, paint);
            }
            if (chevron) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.8f * unit);
                paint.setStrokeCap(Paint.Cap.ROUND);
                float x = b.right - 6 * unit;
                canvas.drawLine(x, mid - 4.5f * unit, x + 4.5f * unit, mid, paint);
                canvas.drawLine(x + 4.5f * unit, mid, x, mid + 4.5f * unit, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Drawn behind a list: one card as tall as the rows showing. */
    static Drawable listCard(android.widget.ListView list) {
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override public void draw(Canvas canvas) {
                int count = list.getChildCount();
                if (count == 0) return;
                float unit = list.getResources().getDisplayMetrics().density;
                RectF box = new RectF(0, Math.max(0, list.getChildAt(0).getTop()),
                        list.getWidth(), Math.min(list.getHeight(), list.getChildAt(count - 1).getBottom()));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Skin.STAGE.card);
                canvas.drawRoundRect(box, 16 * unit, 16 * unit, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, unit));
                paint.setColor(Skin.STAGE.outline);
                canvas.drawRoundRect(box, 16 * unit, 16 * unit, paint);
            }

            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(ColorFilter filter) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /** Drawn behind the column: one card per run of rows, with a hairline between them. */
    private static final class Cards extends Drawable {
        private final LinearLayout column;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();

        Cards(LinearLayout column) {
            this.column = column;
        }

        @Override
        public void draw(Canvas canvas) {
            int count = column.getChildCount();
            int first = -1;
            for (int i = 0; i <= count; i++) {
                View v = i < count ? column.getChildAt(i) : null;
                if (v != null && v.getVisibility() == View.GONE) continue;
                boolean row = v != null && isRow(v);
                if (row && first < 0) first = i;
                if (!row && first >= 0) {
                    card(canvas, first, i);
                    first = -1;
                }
            }
        }

        private void card(Canvas canvas, int from, int to) {
            float unit = column.getResources().getDisplayMetrics().density;
            View top = column.getChildAt(from);
            View bottom = top;
            for (int i = from; i < to; i++) {
                if (column.getChildAt(i).getVisibility() != View.GONE) bottom = column.getChildAt(i);
            }
            box.set(column.getPaddingLeft(), top.getTop(),
                    column.getWidth() - column.getPaddingRight(), bottom.getBottom());
            float r = 16 * unit;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Skin.STAGE.card);
            canvas.drawRoundRect(box, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, unit));
            paint.setColor(Skin.STAGE.outline);
            canvas.drawRoundRect(box, r, r, paint);
            paint.setColor(Skin.STAGE.hair);
            for (int i = from + 1; i < to; i++) {
                View v = column.getChildAt(i);
                if (v.getVisibility() != View.GONE) {
                    canvas.drawLine(box.left + unit, v.getTop(), box.right - unit, v.getTop(), paint);
                }
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static int dp(Context c, float v) {
        return UiKit.dp(c, v);
    }
}
