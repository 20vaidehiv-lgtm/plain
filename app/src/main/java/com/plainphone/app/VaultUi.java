package com.plainphone.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Shared plainphone-style popups for the vault screens (black box, mono, no chrome). */
final class VaultUi {

    private VaultUi() {}

    interface Choice {
        void run();
    }

    static void confirm(Activity host, String title, String message,
                        String okLabel, Choice onOk, String cancelLabel, Choice onCancel) {
        Typeface font = Fonts.current(host);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiKit.dialogBackground(host));
        UiKit.clipRounded(host, box, UiKit.R_MD);
        // Inset so the full-bleed option rows don't paint over the box border
        // (bottom inset clears the rounded-corner arc too).
        box.setPadding(2, 24, 2, UiKit.dp(host, UiKit.R_MD));

        box.addView(titleRow(host, font, title));

        if (message != null) {
            TextView body = new TextView(host);
            body.setText(message);
            body.setTextColor(Color.GRAY);
            body.setTextSize(14);
            body.setTypeface(font);
            body.setPadding(48, 0, 48, 16);
            box.addView(body);
        }

        android.widget.FrameLayout scrim = UiKit.wrapScrim(host, box, 0.85f);
        AlertDialog dialog = new AlertDialog.Builder(host, R.style.Theme_PlainPhone_RoundedDialog)
                .setView(scrim).create();

        box.addView(option(host, font, okLabel, () -> {
            dialog.dismiss();
            if (onOk != null) onOk.run();
        }));
        box.addView(option(host, font, cancelLabel, () -> {
            dialog.dismiss();
            if (onCancel != null) onCancel.run();
        }));

        UiKit.finishCentered(dialog, scrim);
    }

    /** A plain option menu: title + one row per label, no message body. */
    static void menu(Activity host, String title, String[] labels, Choice[] choices) {
        menu(host, title, labels, null, choices);
    }

    /** Same, with an optional smaller grey line under each label ({@code details} may be null). */
    static void menu(Activity host, String title, String[] labels, String[] details,
                     Choice[] choices) {
        Typeface font = Fonts.current(host);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiKit.dialogBackground(host));
        UiKit.clipRounded(host, box, UiKit.R_MD);
        box.setPadding(2, 24, 2, UiKit.dp(host, UiKit.R_MD));

        box.addView(titleRow(host, font, title));

        android.widget.FrameLayout scrim = UiKit.wrapScrim(host, box, 0.85f);
        AlertDialog dialog = new AlertDialog.Builder(host, R.style.Theme_PlainPhone_RoundedDialog)
                .setView(scrim).create();

        for (int i = 0; i < labels.length; i++) {
            Choice c = choices[i];
            TextView row = option(host, font, labels[i], () -> {
                dialog.dismiss();
                if (c != null) c.run();
            });
            if (details != null && details[i] != null) {
                android.text.SpannableStringBuilder text =
                        new android.text.SpannableStringBuilder(labels[i]).append('\n');
                int from = text.length();
                text.append(details[i]);
                text.setSpan(new android.text.style.RelativeSizeSpan(0.65f), from, text.length(), 0);
                text.setSpan(new android.text.style.ForegroundColorSpan(Color.GRAY), from, text.length(), 0);
                row.setText(text);
            }
            box.addView(row);
        }

        UiKit.finishCentered(dialog, scrim);
    }

    /**
     * "N task(s) still running" dialog: a scrollable list of {@code lines} (capped
     * at ~3 rows) above {@code labels.length} option buttons. Used by
     * {@link PluginLock} for both the single-plugin and "Lock all" cases.
     */
    static void tasksDialog(Activity host, String title, List<String> lines,
                            String[] labels, Choice[] choices) {
        Typeface font = Fonts.current(host);
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(UiKit.dialogBackground(host));
        UiKit.clipRounded(host, box, UiKit.R_MD);
        // Inset so the full-bleed option rows don't paint over the box border
        // (bottom inset clears the rounded-corner arc too).
        box.setPadding(2, 24, 2, UiKit.dp(host, UiKit.R_MD));

        box.addView(titleRow(host, font, title));

        TextView list = new TextView(host);
        list.setText(android.text.TextUtils.join("\n", lines));
        list.setTextColor(Color.GRAY);
        list.setTextSize(14);
        list.setTypeface(font);
        list.setPadding(48, 0, 48, 16);

        int maxH = (int) (host.getResources().getDisplayMetrics().density * 84);
        BoundedScrollView scroller = new BoundedScrollView(host, maxH);
        scroller.addView(list);
        box.addView(scroller);

        android.widget.FrameLayout scrim = UiKit.wrapScrim(host, box, 0.85f);
        AlertDialog dialog = new AlertDialog.Builder(host, R.style.Theme_PlainPhone_RoundedDialog)
                .setView(scrim).create();

        for (int i = 0; i < labels.length; i++) {
            Choice c = choices[i];
            box.addView(option(host, font, labels[i], () -> {
                dialog.dismiss();
                if (c != null) c.run();
            }));
        }

        UiKit.finishCentered(dialog, scrim);
    }

    private static class BoundedScrollView extends ScrollView {
        private final int maxHeight;

        BoundedScrollView(Context context, int maxHeight) {
            super(context);
            this.maxHeight = maxHeight;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec,
                    MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST));
        }
    }

    private static TextView titleRow(Activity host, Typeface font, String title) {
        return UiKit.dialogTitle(host, title);
    }

    private static TextView option(Activity host, Typeface font, String label, Choice onClick) {
        TextView view = new TextView(host);
        view.setText(label);
        view.setTextColor(Color.WHITE);
        view.setTextSize(20);
        view.setTypeface(font);
        view.setPadding(48, 28, 48, 28);
        view.setGravity(Gravity.START);
        StateListDrawable rb = new StateListDrawable();
        rb.addState(new int[]{android.R.attr.state_pressed}, UiKit.pressedFill());
        rb.setEnterFadeDuration(120);
        rb.setExitFadeDuration(120);
        rb.addState(new int[]{}, new ColorDrawable(Skin.cur().bg));
        view.setBackground(rb);
        view.setOnClickListener(v -> onClick.run());
        return view;
    }
}
