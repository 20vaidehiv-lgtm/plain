package com.plainphone.app;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

/** Writes or changes the JavaScript of a script step. */
public class AutoCodeActivity extends Activity {

    /** Index of the script step in the flow, or -1 for a new one at the end. */
    static final String EXTRA_STEP = "step";

    static final String EXAMPLE = ""
            + "// vars.to and vars.message are asked for when the flow runs.\n"
            + "open(\"Messages\");\n"
            + "tap(\"Start chat\");\n"
            + "type(vars.to);\n"
            + "if (waitFor(vars.to, 8)) {\n"
            + "  tap(vars.to);\n"
            + "  typeInto(\"Message\", vars.message);\n"
            + "  tap(\"Send\");\n"
            + "} else {\n"
            + "  log(\"not found: \" + vars.to);\n"
            + "}\n";

    private static final String HELP = ""
            + "open(\"App\")   tap(\"text\")   longTap(\"text\")\n"
            + "type(\"text\")   typeInto(\"field\", \"text\")\n"
            + "seen(\"text\")   waitFor(\"text\", seconds)   read()\n"
            + "scroll(\"down\")   back()   sleep(ms)   log(...)   stop(\"why\")\n"
            + "vars.name   saved.name   run   count\n"
            + "Plain's own screens, banking apps and password fields stay off limits.";

    private AutoScript script;
    private int at;
    private EditText code;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        script = AutoStore.find(this, getIntent().getStringExtra(AutoScriptActivity.EXTRA_ID));
        at = getIntent().getIntExtra(EXTRA_STEP, -1);
        if (script == null) {
            finish();
            return;
        }
        boolean existing = at >= 0 && at < script.steps.size()
                && script.steps.get(at).kind == AutoScript.Kind.SCRIPT;
        CloudUi.Page page = CloudUi.page(this, "Script");
        LinearLayout column = page.column;

        column.addView(CloudUi.text(this, HELP, 11.5f, CloudUi.dim(), false), CloudUi.match());
        column.addView(CloudUi.text(this,
                "Runs only when you press Run, and with Plain's own rights: run only scripts you wrote or "
                        + "read. Words that reach outside the script (import, eval, std, os…) are refused.",
                11.5f, CloudUi.dim(), false), CloudUi.spaced(this, 6));

        code = new EditText(this);
        code.setText(existing ? script.steps.get(at).value : EXAMPLE);
        code.setTextSize(13);
        code.setTypeface(Typeface.MONOSPACE);
        code.setTextColor(CloudUi.ink());
        code.setHintTextColor(CloudUi.dim());
        code.setGravity(Gravity.TOP | Gravity.START);
        code.setHorizontallyScrolling(false);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        code.setMinLines(14);
        code.setBackground(UiKit.rounded(this, Skin.pick(0xFF000000, 0x8C141A30), CloudUi.edge(), 1f, 12));
        int pad = CloudUi.dp(this, 12);
        code.setPadding(pad, pad, pad, pad);
        column.addView(code, CloudUi.spaced(this, 10));

        column.addView(CloudUi.pill(this, "Save", true, this::save), CloudUi.spaced(this, 10));
        if (existing) {
            column.addView(CloudUi.pill(this, "Put the example back", false,
                    () -> code.setText(EXAMPLE)), CloudUi.spaced(this, 8));
        }
    }

    private void save() {
        String source = code.getText().toString();
        String why = AutoJs.guard(source);
        if (why != null) {
            Toast.makeText(this, "Not saved: " + why, Toast.LENGTH_LONG).show();
            return;
        }
        AutoScript.Step s;
        if (at >= 0 && at < script.steps.size() && script.steps.get(at).kind == AutoScript.Kind.SCRIPT) {
            s = script.steps.get(at);
        } else {
            s = new AutoScript.Step(AutoScript.Kind.SCRIPT, "");
            script.steps.add(at >= 0 && at <= script.steps.size() ? at : script.steps.size(), s);
        }
        s.value = source;
        AutoStore.save(this, script);
        finish();
    }
}
