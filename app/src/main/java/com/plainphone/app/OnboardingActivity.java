package com.plainphone.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class OnboardingActivity extends Activity {

    private static final int STEP_COUNT = 4;
    private static final String STEP_KEY = "step";

    private int step = 0;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            step = savedInstanceState.getInt(STEP_KEY, 0);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Skin.cur().bg);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(48, 64, 48, 64);
        scroll.addView(content);

        if (Skin.cur().stage) scroll.setFitsSystemWindows(true);
        setContentView(scroll);
        renderStep();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        outState.putInt(STEP_KEY, step);
    }

    private void renderStep() {
        content.removeAllViews();
        boolean stage = Skin.cur().stage;
        Typeface georgia = Fonts.current(this);

        if (stage) content.addView(progress());

        TextView title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(24);
        title.setTypeface(georgia);
        title.setPadding(0, 0, 0, 32);
        content.addView(title);
        if (stage) {
            title.setTextSize(28);
            title.setTypeface(StageUi.font(this, 800));
        }

        TextView body = new TextView(this);
        body.setTextColor(Color.WHITE);
        body.setTextSize(16);
        body.setTypeface(georgia);
        body.setPadding(0, 0, 0, 48);
        content.addView(body);
        if (stage) {
            body.setTextColor(0xCCFFFFFF);
            body.setLineSpacing(0f, 1.2f);
        }

        switch (step) {
            case 0:
                title.setText("Welcome to Plain");
                body.setText("Plain turns your phone into a dumb-ass brick"
                        + "\n\nSetup takes a few steps");
                addButton("Next", v -> nextStep());
                break;
            case 1:
                title.setText("1. Set as your Home app");
                body.setText("Tap below, choose Plain");
                addButton("Open Home app settings",
                        v -> startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)));
                addButton("Next", v -> nextStep());
                break;
            case 2:
                if (Config.isNerdMode(this)) {
                    title.setText("2. Enable the accessibility service");
                    body.setText("Nerd mode: Accessibility service with full-fledged features. "
                            + "May getting blocked by some apps");
                    addButton("Open Accessibility settings",
                            v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
                    addLink("← Back", v -> {
                        Config.setMonitorMode(this, Config.MODE_NOOB);
                        renderStep();
                    });
                } else {
                    title.setText("2. Allow usage access");
                    body.setVisibility(View.GONE);
                    addButton("Open usage access",
                            v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
                    addLink("Want full-fledged features? Nerd mode >", v -> {
                        Config.setMonitorMode(this, Config.MODE_NERD);
                        renderStep();
                    });
                }
                addButton("Next", v -> nextStep());
                break;
            case 3:
                title.setText("3. Everything else is optional");
                body.setText("Plain works from here. Search on the home screen can also look through "
                        + "your files, contacts, and the web - each of those asks for its own "
                        + "permission the first time you actually use it, not now.\n\n"
                        + "Settings → Permissions → App access lists everything Plain can see or "
                        + "control, and what each one is for, whenever you want to check.");
                addButton("Done", v -> finishOnboarding());
                break;
            default:
                break;
        }

        if (step > 0) {
            addButton("Back", v -> previousStep());
        }
    }

    private void addButton(String label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        UiKit.style(this, button);
        button.setOnClickListener(listener);
        boolean stage = Skin.cur().stage;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                stage ? LinearLayout.LayoutParams.MATCH_PARENT : LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = 24;
        if (stage) {
            boolean main = "Next".equals(label) || "Done".equals(label);
            button.setTypeface(StageUi.font(this, 700));
            button.setStateListAnimator(null);
            button.setBackground(StageViews.pressable(this, main ? StageUi.VIOLET : StageViews.GLASS,
                    main ? StageUi.VIOLET : StageViews.GLASS_EDGE, 15));
        }
        content.addView(button, params);
    }

    /** Stage: one bar per step, filled up to the current one. */
    private View progress() {
        LinearLayout bars = new LinearLayout(this);
        for (int i = 0; i < STEP_COUNT; i++) {
            View bar = new View(this);
            bar.setBackground(StageUi.glass(this, i <= step ? 0xFF8B7BFF : 0x40FFFFFF, 0, 2));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, UiKit.dp(this, 4), 1f);
            p.leftMargin = p.rightMargin = UiKit.dp(this, 3);
            bars.addView(bar, p);
        }
        bars.setPadding(0, UiKit.dp(this, 24), 0, UiKit.dp(this, 22));
        return bars;
    }

    private void addLink(String label, View.OnClickListener listener) {
        TextView link = new TextView(this);
        link.setText(label);
        link.setTextColor(Color.GRAY);
        link.setTextSize(14);
        link.setTypeface(Fonts.current(this));
        link.setPaintFlags(link.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        link.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = 32;
        params.bottomMargin = 8;
        content.addView(link, params);
    }

    private void nextStep() {
        step = Math.min(step + 1, STEP_COUNT - 1);
        renderStep();
    }

    private void previousStep() {
        step = Math.max(step - 1, 0);
        renderStep();
    }

    private void finishOnboarding() {
        SharedPreferences prefs = getSharedPreferences("plain", Context.MODE_PRIVATE);
        prefs.edit().putBoolean("onboarding_complete", true).apply();
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}

