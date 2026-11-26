package com.plainphone.app;

import android.app.Activity;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/**
 * The Stage layout of a number setting: the value large, preset pills, plus and minus, Done.
 * Tapping the number types any value in range.
 */
final class StagePicker {

    /** What the picker shows and changes; the page supplies its own limits and storage. */
    static final class Setting {
        String title;
        String unit;
        int min;
        int max;
        int step;
        int[] presets;
        java.util.function.IntSupplier value;
        java.util.function.IntFunction<String> presetLabel;
        IntConsumer save;
        /** A "use the default" row, or null. */
        String topRow;
        java.util.function.BooleanSupplier topRowOn;
        Runnable onTopRow;
    }

    private StagePicker() {}

    static void show(Activity a, Setting s) {
        draw(a, StageForm.screen(a, s.title), s);
    }

    private static void draw(Activity a, LinearLayout column, Setting s) {
        column.removeAllViews();
        Runnable redraw = () -> draw(a, column, s);
        int value = s.value.getAsInt();

        LinearLayout big = new LinearLayout(a);
        big.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        TextView number = StageViews.text(a, String.valueOf(value), 64, 0xFFFFFFFF, 800);
        number.setTypeface(StageUi.mono(a, 800));
        big.addView(number);
        if (!s.unit.isEmpty()) {
            TextView unit = StageViews.text(a, " " + s.unit, 15, 0xB3FFFFFF, 600);
            unit.setPadding(0, 0, 0, UiKit.dp(a, 8));
            big.addView(unit);
        }
        big.setContentDescription("Type a value");
        big.setOnClickListener(v -> type(a, s, redraw));
        column.addView(StageForm.loose(big, StageViews.WRAP, 26));
        StageForm.note(column, s.min + " to " + s.max + (s.unit.isEmpty() ? "" : " " + s.unit)
                + " · tap the number to type");

        if (s.presets.length > 0) {
            FlowLayout chips = new FlowLayout(a, UiKit.dp(a, 8), UiKit.dp(a, 8));
            for (int preset : s.presets) {
                boolean on = preset == value;
                TextView chip = StageViews.text(a, s.presetLabel.apply(preset), 13, 0xFFFFFFFF, 700);
                chip.setPadding(UiKit.dp(a, 15), UiKit.dp(a, 10), UiKit.dp(a, 15), UiKit.dp(a, 10));
                chip.setBackground(StageViews.pressable(a, on ? StageUi.VIOLET : 0x1FFFFFFF,
                        on ? StageUi.VIOLET : 0x38FFFFFF, 18));
                chip.setOnClickListener(v -> {
                    s.save.accept(preset);
                    redraw.run();
                });
                chips.addView(chip);
            }
            column.addView(StageForm.loose(chips, StageViews.WRAP, 8));
        }

        StageForm.stepper(column, "Fine tune", String.valueOf(value),
                () -> nudge(s, -s.step, redraw), () -> nudge(s, s.step, redraw), () -> type(a, s, redraw));

        if (s.topRow != null) {
            TextView top = StageForm.button(column, s.topRow, s.topRowOn.getAsBoolean(), () -> {
                s.onTopRow.run();
                redraw.run();
            });
            top.setSingleLine(true);
        }
        StageForm.button(column, "Done", true, a::finish);
    }

    private static void nudge(Setting s, int by, Runnable redraw) {
        s.save.accept(Math.max(s.min, Math.min(s.max, s.value.getAsInt() + by)));
        redraw.run();
    }

    private static void type(Activity a, Setting s, Runnable redraw) {
        UiKit.textPrompt(a, s.title, String.valueOf(s.value.getAsInt()), "Save", typed -> {
            try {
                s.save.accept(Math.max(s.min, Math.min(s.max, Integer.parseInt(typed.trim()))));
                redraw.run();
            } catch (NumberFormatException ignored) {
            }
        });
    }
}
