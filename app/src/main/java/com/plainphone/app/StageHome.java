package com.plainphone.app;

import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The Stage home screen. It lives inside {@link MainActivity}, the launcher activity, so pressing
 * Home never stacks or rebuilds it.
 */
final class StageHome {

    private final MainActivity activity;

    StageHome(MainActivity activity) {
        this.activity = activity;
    }

    void create() {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setFitsSystemWindows(true);
        int pad = UiKit.dp(activity, 24);
        root.setPadding(pad, pad, pad, pad);

        TextView title = text("Stage", 34);
        title.setTypeface(StageUi.font(activity, 800));
        root.addView(title);
        TextView note = text("The workspace is not built yet.", 14);
        note.setTextColor(Skin.cur().dim);
        note.setPadding(0, UiKit.dp(activity, 6), 0, UiKit.dp(activity, 28));
        root.addView(note);

        root.addView(button("Settings", () ->
                activity.startActivity(new Intent(activity, SettingsGateActivity.class))));
        root.addView(button("Classic list", () -> {
            HomeSwitch.requestClassic(true);
            activity.recreate();
        }));
        activity.setContentView(root);
    }

    /** Home came to the front. */
    void resume() {}

    void pause() {}

    /** Home was pressed while already on screen: return to the base view. */
    void homePressed() {
        Sheet.dismissTop(activity);
    }

    /** Back closes whatever is on top; the home screen itself is the floor. */
    void back() {
        Sheet.dismissTop(activity);
    }

    void destroy() {}

    private TextView text(String s, float sp) {
        TextView t = new TextView(activity);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Skin.cur().ink);
        t.setTypeface(Fonts.current(activity));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private View button(String label, Runnable action) {
        TextView b = text(label, 16);
        b.setPadding(0, UiKit.dp(activity, 14), 0, UiKit.dp(activity, 14));
        b.setBackground(StageUi.glass(activity, Skin.cur().card, Skin.cur().outline, UiKit.R_MD));
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = UiKit.dp(activity, 10);
        b.setLayoutParams(p);
        return b;
    }
}
