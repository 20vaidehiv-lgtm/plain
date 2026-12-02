package com.plainphone.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowManager;

/** Asks for the app lock PIN before a flow may open locked apps. */
public class AutoUnlockActivity extends Activity {

    private PinPromptView pad;
    private boolean accepted;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        pad = new PinPromptView(this, new PinPromptView.Listener() {
            @Override
            public void onPin(String pin) {
                if (accepted) return;
                if (pin.length() >= 4 && Config.checkPin(AutoUnlockActivity.this, "applock", pin)) {
                    accepted = true;
                    setResult(RESULT_OK);
                    finish();
                } else if (pin.length() >= 6) {
                    pad.reject();
                }
            }

            @Override
            public void onCancel() {
                finish();
            }
        });
        setContentView(pad);
    }
}
