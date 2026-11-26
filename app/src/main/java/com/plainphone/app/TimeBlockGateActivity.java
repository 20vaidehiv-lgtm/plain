package com.plainphone.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class TimeBlockGateActivity extends Activity {

    private int generation;   // which gate this screen belongs to, see ForegroundExtras
    private boolean onward;   // handed on to the override flow, so accessibility stays as it is

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String packageName = getIntent().getStringExtra("package");
        String blockId = getIntent().getStringExtra("blockId");
        generation = ForegroundExtras.gateGeneration();
        boolean over = getIntent().getBooleanExtra("over", false)
                || getIntent().getBooleanExtra("engine", false);   // the blocked page is right underneath

        TimeBlock block = TimeBlock.findById(Config.getTimeBlocks(this), blockId);
        String name = block != null ? block.name : "a time block";
        String endTime = block != null ? TimeBlockRules.formatEndTime(this, block) : "";

        Runnable override = () -> {
            Intent intent = new Intent(this, TimeBlockOverridePinActivity.class);
            intent.putExtra("package", packageName);
            intent.putExtra("blockId", blockId);
            onward = true;
            startActivity(intent);
            finish();
        };
        Runnable close = () -> {
            if (over) NoobBackend.goHome(this);
            finish();
        };

        if (Skin.cur().stage) {
            StageGate gate = new StageGate(this);
            gate.ring(packageName).setRemaining(0f);
            gate.title("Unavailable during " + name);
            gate.body(endTime.isEmpty() ? "Time block" : "Until " + endTime);
            gate.button("Close", true, close);
            gate.button("Override", false, override);
            return;
        }

        Typeface georgia = Fonts.current(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Skin.cur().bg);
        root.setPadding(48, 48, 48, 48);

        TextView text = new TextView(this);
        text.setTextColor(Color.WHITE);
        text.setTextSize(24);
        text.setGravity(Gravity.CENTER);
        text.setTypeface(georgia);
        text.setText("Unavailable during " + name + " until " + endTime);
        root.addView(text);

        Button overrideButton = new Button(this);
        overrideButton.setText("Override");
        UiKit.style(this, overrideButton);
        overrideButton.setOnClickListener(v -> override.run());
        LinearLayout.LayoutParams overrideParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        overrideParams.topMargin = 48;
        root.addView(overrideButton, overrideParams);

        Button closeButton = new Button(this);
        closeButton.setText("Close");
        UiKit.style(this, closeButton);
        closeButton.setOnClickListener(v -> close.run());
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        closeParams.topMargin = 24;
        root.addView(closeButton, closeParams);

        setContentView(root);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (!onward) ForegroundExtras.gateClosedWithoutOpening(this, generation);
    }
}

