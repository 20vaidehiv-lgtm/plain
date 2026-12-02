package com.plainphone.app;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

/** A saved variable: a name and the text it stands for. */
public class AutoVarActivity extends Activity {

    /** The name of the variable to change; absent for a new one. */
    static final String EXTRA_NAME = "name";

    private String original;
    private EditText name;
    private EditText value;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        original = getIntent().getStringExtra(EXTRA_NAME);
        CloudUi.Page page = CloudUi.page(this, original == null ? "New variable" : "Variable");
        LinearLayout column = page.column;

        name = box("Name", 1);
        name.setText(original == null ? "" : original);
        column.addView(name, CloudUi.spaced(this, 4));
        value = box("Value: a line per item for a list, or rows like  name | message", 6);
        value.setText(original == null ? "" : AutoVars.all(this).get(original));
        column.addView(value, CloudUi.spaced(this, 8));
        column.addView(CloudUi.text(this,
                "Kept on this phone as plain text. Passwords and tokens do not belong here.",
                11.5f, CloudUi.dim(), false), CloudUi.spaced(this, 6));

        column.addView(CloudUi.pill(this, "Save", true, this::save), CloudUi.spaced(this, 10));
        if (original != null) {
            column.addView(CloudUi.pill(this, "Delete", false, () -> VaultUi.confirm(this,
                    "Delete " + original + "?", null, "Delete", () -> {
                        AutoVars.remove(this, original);
                        finish();
                    }, "Cancel", null)), CloudUi.spaced(this, 8));
        }
    }

    private EditText box(String hint, int lines) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(CloudUi.ink());
        e.setHintTextColor(CloudUi.dim());
        e.setInputType(InputType.TYPE_CLASS_TEXT | (lines > 1 ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        e.setMinLines(lines);
        e.setBackground(UiKit.rounded(this, Skin.pick(0xFF000000, 0x8C141A30), CloudUi.edge(), 1f, 12));
        int pad = CloudUi.dp(this, 12);
        e.setPadding(pad, pad, pad, pad);
        return e;
    }

    private void save() {
        String n = name.getText().toString().trim();
        String v = value.getText().toString();
        if (!AutoScript.validName(n)) {
            Toast.makeText(this, "A name starts with a letter and has letters, numbers and spaces", Toast.LENGTH_LONG).show();
            return;
        }
        if (v.trim().isEmpty()) {
            Toast.makeText(this, "Give it a value", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!AutoVars.put(this, n, v)) {
            Toast.makeText(this, "Could not save it", Toast.LENGTH_LONG).show();
            return;
        }
        if (original != null && !original.equals(n)) AutoVars.remove(this, original);
        finish();
    }
}
