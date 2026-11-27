package com.plainphone.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pick the home style. A tap shows a small preview first; nothing changes until it is confirmed. */
public class HomeStyleActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout list = SettingsUi.scrollScreen(this, "Home style");
        HomeStyle current = Config.getHomeStyle(this);
        for (HomeStyle style : HomeStyle.values()) {
            boolean selected = style == current;
            list.addView(SettingsUi.row(this, style.label, selected ? "Current" : null, style.description,
                    false, v -> preview(style, selected)));
        }
    }

    private void preview(HomeStyle style, boolean current) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.dialogBackground(this));
        UiKit.clipRounded(this, card, UiKit.R_MD);
        card.setPadding(dp(18), dp(8), dp(18), dp(16));

        TextView title = text(style.label, 22, Skin.cur().ink);
        title.setPadding(0, dp(10), 0, dp(4));
        card.addView(title);
        TextView about = text(style.description, 13, Skin.cur().dim);
        about.setPadding(0, 0, 0, dp(14));
        card.addView(about);
        card.addView(phone(style), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(360)));

        FrameLayout scrim = UiKit.wrapScrim(this, card, 0.9f);
        AlertDialog dialog = new AlertDialog.Builder(this, R.style.Theme_PlainPhone_RoundedDialog)
                .setView(scrim).create();

        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, dp(16), 0, 0);
        buttons.addView(button("Cancel", false, dialog::dismiss), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        buttons.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        buttons.addView(button(current ? "Close" : "Use this style", true, () -> {
            dialog.dismiss();
            if (!current) apply(style);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(buttons);
        UiKit.finishCentered(dialog, scrim);
    }

    /** Switch and rebuild the home screen from scratch. */
    private void apply(HomeStyle style) {
        Config.setHomeStyle(this, style);
        Config.setStageUnsettledStarts(this, 0);
        HomeSwitch.requestClassic(false);
        startActivity(new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }

    /** A small drawing of the home screen in {@code style}. */
    private View phone(HomeStyle style) {
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(dp(14), dp(14), dp(14), dp(14));
        FrameLayout frame = new FrameLayout(this);
        frame.setPadding(dp(3), dp(3), dp(3), dp(3));
        GradientDrawable body = new GradientDrawable();
        body.setColor(0xFF000000);   // black in either style: it is a drawing of a phone
        body.setStroke(dp(3), 0xFF787880);
        body.setCornerRadius(dp(22));
        frame.setBackground(body);
        UiKit.clipRounded(this, frame, 22);

        if (style == HomeStyle.STAGE) {
            View ground = new View(this);
            ground.setBackground(StageUi.wallpaper(this));
            frame.addView(ground);
            LinearLayout rail = new LinearLayout(this);
            for (int i = 0; i < 4; i++) rail.addView(block(0x33FFFFFF, 10), spaced(0, dp(36), 1f));
            screen.addView(rail);
            screen.addView(block(0xF010141B, 12), tile(1.4f));
            screen.addView(block(0xE6F2F4FA, 12), tile(1f));
            LinearLayout dock = new LinearLayout(this);
            dock.setBackground(UiKit.rounded(this, 0x33FFFFFF, 0, 0f, 18));
            dock.setPadding(dp(4), dp(6), dp(4), dp(6));
            for (int colour : new int[]{0xFF262B33, 0xFF36A8FF, 0xFF1FD6B0, 0xFFFFA43A, StageUi.VIOLET}) {
                dock.addView(block(colour, 8), spaced(0, dp(28), 1f));
            }
            LinearLayout.LayoutParams dp8 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dp8.topMargin = dp(8);
            screen.addView(dock, dp8);
        } else {
            TextView search = text("Search", 14, 0xFF888888);
            screen.addView(search);
            screen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
            for (String app : new String[]{"Calculator", "Calendar", "Camera", "Clock", "Contacts"}) {
                TextView row = text(app, 18, 0xFFFFFFFF);
                row.setPadding(0, dp(9), 0, dp(9));
                screen.addView(row);
            }
        }
        frame.addView(screen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return frame;
    }

    private View block(int colour, float radius) {
        View v = new View(this);
        GradientDrawable g = UiKit.rounded(this, colour, 0, 0f, radius);
        v.setBackground(g);
        return v;
    }

    private LinearLayout.LayoutParams spaced(int width, int height, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, height, weight);
        p.leftMargin = p.rightMargin = dp(3);
        return p;
    }

    private LinearLayout.LayoutParams tile(float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, weight);
        p.topMargin = dp(8);
        return p;
    }

    private TextView button(String label, boolean primary, Runnable action) {
        Skin k = Skin.cur();
        TextView b = text(label, 15, primary ? k.onAccent : k.ink);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, dp(13), 0, dp(13));
        b.setBackground(UiKit.rounded(this, primary ? k.accent : k.card, primary ? k.accent : k.outline, 2f, UiKit.R_SM));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private TextView text(String s, float sp, int colour) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setTypeface(Fonts.current(this));
        return t;
    }

    private int dp(float v) {
        return UiKit.dp(this, v);
    }
}
