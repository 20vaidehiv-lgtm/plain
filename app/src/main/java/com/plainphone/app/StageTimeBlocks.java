package com.plainphone.app;

import android.app.Activity;
import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

/** The Stage layout of the time block list and editor. The rules and friction are the pages' own. */
final class StageTimeBlocks {

    private static final String[] DAYS = {"S", "M", "T", "W", "T", "F", "S"};
    private static final int STEP_MINUTES = 15;

    private StageTimeBlocks() {}

    /** Fill {@code column} with the blocks, enabled ones first. */
    static void list(Activity a, LinearLayout column, Runnable add) {
        column.removeAllViews();
        List<TimeBlock> blocks = Config.getTimeBlocks(a);
        group(a, column, blocks, true, "Active");
        group(a, column, blocks, false, "Disabled");
        if (blocks.isEmpty()) StageForm.note(column, "A time block keeps chosen apps closed between two times.");
        StageForm.button(column, "New time block", true, add);
    }

    private static void group(Activity a, LinearLayout column, List<TimeBlock> blocks, boolean enabled, String name) {
        boolean first = true;
        for (TimeBlock block : blocks) {
            if (block.enabled != enabled) continue;
            if (first) StageForm.header(column, name);
            first = false;
            String detail = (block.mode == TimeBlock.Mode.BLACKOUT ? "Blackout, " : "Allow-only, ")
                    + block.packages.size() + (block.packages.size() == 1 ? " app" : " apps")
                    + (TimeBlockRules.isActiveNow(block, Calendar.getInstance()) ? " · on now" : "");
            View row = StageForm.row(column, block.name, detail,
                    TimeBlock.formatTime(block.startMinute) + " to " + TimeBlock.formatTime(block.endMinute),
                    () -> open(a, TimeBlockEditActivity.class, block.id));
            row.setOnLongClickListener(v -> {
                open(a, SessionLengthActivity.class, block.id);
                return true;
            });
        }
    }

    interface Editor {
        /** Change the stored block and, when {@code redraw}, rebuild the page. */
        void update(java.util.function.Consumer<TimeBlock> change, boolean redraw);
    }

    static void editor(Activity a, LinearLayout column, TimeBlock block, Editor editor) {
        column.removeAllViews();
        String id = block.id;

        EditText name = new EditText(a);
        name.setText(block.name);
        name.setSingleLine(true);
        name.setHint("Name");
        name.setTextSize(17);
        name.setTextColor(0xFFFFFFFF);
        name.setHintTextColor(0x80FFFFFF);
        name.setTypeface(StageUi.font(a, 700));
        name.setBackground(StageUi.glass(a, Skin.STAGE.card, Skin.STAGE.outline, 16));
        name.setPadding(UiKit.dp(a, 14), 0, UiKit.dp(a, 14), 0);
        name.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) {}
            @Override public void afterTextChanged(Editable s) {
                editor.update(b -> b.name = s.toString(), false);
            }
        });
        column.addView(StageForm.loose(name, UiKit.dp(a, 50), 4));

        boolean blackout = block.mode == TimeBlock.Mode.BLACKOUT;
        StageForm.segmented(column, new String[]{"Blackout", "Allow-only"}, blackout ? 0 : 1,
                i -> editor.update(b -> b.mode = i == 0 ? TimeBlock.Mode.BLACKOUT : TimeBlock.Mode.ALLOW_ONLY, true));
        StageForm.note(column, blackout ? "Blocks the apps you choose." : "Blocks everything except the apps you choose.");

        StageForm.stepper(column, "Start", TimeBlock.formatTime(block.startMinute),
                () -> editor.update(b -> b.startMinute = shift(b.startMinute, -STEP_MINUTES), true),
                () -> editor.update(b -> b.startMinute = shift(b.startMinute, STEP_MINUTES), true),
                () -> open(a, TimeBlockStartTimeActivity.class, id));
        StageForm.stepper(column, "End", TimeBlock.formatTime(block.endMinute),
                () -> editor.update(b -> b.endMinute = shift(b.endMinute, -STEP_MINUTES), true),
                () -> editor.update(b -> b.endMinute = shift(b.endMinute, STEP_MINUTES), true),
                () -> open(a, TimeBlockEndTimeActivity.class, id));

        LinearLayout days = new LinearLayout(a);
        for (int i = 0; i < DAYS.length; i++) {
            int bit = i;
            boolean on = (block.daysMask & (1 << bit)) != 0;
            TextView day = StageViews.text(a, DAYS[i], 14, 0xFFFFFFFF, 700);
            day.setGravity(Gravity.CENTER);
            day.setBackground(StageViews.pressable(a, on ? StageUi.VIOLET : 0x1FFFFFFF,
                    on ? StageUi.VIOLET : 0x38FFFFFF, 20));
            day.setOnClickListener(v -> editor.update(b -> b.daysMask ^= 1 << bit, true));
            LinearLayout cell = new LinearLayout(a);
            cell.setGravity(Gravity.CENTER);
            cell.addView(day, new LinearLayout.LayoutParams(UiKit.dp(a, 40), UiKit.dp(a, 40)));
            days.addView(cell, new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f));
        }
        column.addView(StageForm.loose(days, StageViews.WRAP, 10));

        StageForm.header(column, "Block");
        StageForm.row(column, "Apps", null, String.valueOf(block.packages.size()),
                () -> open(a, TimeBlockAppsActivity.class, id));
        StageForm.row(column, "Enabled", null, block.enabled ? "On" : "Off", () -> {
            if (block.enabled && TimeBlockRules.isActiveNow(block, Calendar.getInstance())) {
                open(a, TimeBlockDisableActivity.class, id);   // switching off a running block takes effort
            } else {
                editor.update(b -> b.enabled = !b.enabled, true);
            }
        });
        StageForm.row(column, "Start now", "Run it for a set time", null,
                () -> open(a, SessionLengthActivity.class, id));

        TextView delete = StageForm.button(column, "Delete block", false, () -> a.startActivity(
                new Intent(a, TimeBlockDeleteActivity.class).putExtra("blockId", id).putExtra("label", block.name)));
        delete.setTextColor(0xFFFF8A8A);
    }

    private static int shift(int minute, int by) {
        return Math.floorMod(minute + by, 24 * 60);
    }

    private static void open(Activity a, Class<?> screen, String blockId) {
        a.startActivity(new Intent(a, screen).putExtra("blockId", blockId));
    }
}
