package com.plainphone.app;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** The catalogue of services, and the form that connects one. */
public class CloudAddActivity extends Activity {

    private static final int COLUMNS = 3;

    private CloudUi.Page page;
    private CloudService chosen;
    private boolean checking;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // A token is typed here: keep it out of screenshots and the recents preview.
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        page = CloudUi.page(this, "Add service");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    public void onBackPressed() {
        if (chosen != null) {
            chosen = null;
            render();
        } else {
            super.onBackPressed();
        }
    }

    private void render() {
        LinearLayout column = page.column;
        column.removeAllViews();
        if (Lock.DEV.gateActive(this)) {
            CloudUi.gate(this, column);
            return;
        }
        if (Lock.DEV.isLocked(this)) Lock.DEV.keepUnlocked(this);
        if (chosen == null) catalogue(column);
        else form(column, chosen);
    }

    private void catalogue(LinearLayout column) {
        for (String group : new String[]{CloudService.HOSTING, CloudService.DATA_GROUP, CloudService.CODE_GROUP}) {
            column.addView(CloudUi.section(this, group, null), CloudUi.match());
            List<CloudService> in = new ArrayList<>();
            for (CloudService s : CloudService.all()) if (s.group.equals(group)) in.add(s);
            LinearLayout row = null;
            for (int i = 0; i < in.size() || i % COLUMNS != 0; i++) {
                if (i % COLUMNS == 0) {
                    row = new LinearLayout(this);
                    column.addView(row, CloudUi.spaced(this, i == 0 ? 0 : 7));
                }
                View cell = i < in.size() ? tile(in.get(i)) : new View(this);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (i % COLUMNS > 0) p.leftMargin = CloudUi.dp(this, 7);
                row.addView(cell, p);
            }
        }
        column.addView(CloudUi.text(this, "To watch a website's uptime, use the Monitor tab: no account needed.",
                11.5f, CloudUi.dim(), false), CloudUi.spaced(this, 14));
    }

    private View tile(CloudService s) {
        LinearLayout tile = CloudUi.card(this, false);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.addView(CloudUi.logo(this, s.kind, 36));
        TextView name = CloudUi.line(this, s.name, 12, CloudUi.ink(), true);
        name.setGravity(Gravity.CENTER);
        tile.addView(name, CloudUi.spaced(this, 6));
        tile.setOnClickListener(v -> {
            chosen = s;
            render();
        });
        return tile;
    }

    private EditText field(String hint, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setTextColor(CloudUi.ink());
        e.setHintTextColor(CloudUi.dim());
        e.setTextSize(15);
        e.setBackground(UiKit.rounded(this, Skin.pick(0xFF000000, 0x8C141A30), CloudUi.edge(), 1f, 12));
        e.setPadding(CloudUi.dp(this, 12), CloudUi.dp(this, 12), CloudUi.dp(this, 12), CloudUi.dp(this, 12));
        if (secret) e.setTypeface(android.graphics.Typeface.DEFAULT);   // round password dots
        return e;
    }

    private void form(LinearLayout column, CloudService s) {
        LinearLayout head = CloudUi.card(this, false);
        head.addView(CloudUi.row(this, CloudUi.logo(this, s.kind, 32), s.name, s.group, null, null));
        column.addView(head, CloudUi.match());
        column.addView(CloudUi.text(this, s.tokenHelp, 12.5f, CloudUi.dim(), false), CloudUi.spaced(this, 12));
        EditText extra = s.extraLabel == null ? null : field(s.extraLabel, false);
        if (extra != null) column.addView(extra, CloudUi.spaced(this, 10));
        EditText token = field(s.tokenLabel, true);
        column.addView(token, CloudUi.spaced(this, 10));
        column.addView(CloudUi.pill(this, checking ? "Checking…" : "Connect", true, () -> connect(s,
                token.getText().toString().trim(),
                extra == null ? "" : extra.getText().toString().trim())), CloudUi.spaced(this, 12));
        column.addView(CloudUi.text(this, "Stored encrypted on this phone and sent only to " + s.name
                + ". Nothing is changed there unless you tap an action and confirm it.",
                11.5f, CloudUi.dim(), false), CloudUi.spaced(this, 12));
    }

    private void connect(CloudService s, String token, String extra) {
        if (checking) return;
        boolean needsExtra = s.extraLabel != null && !s.extraLabel.contains("empty");
        if (token.isEmpty() || (needsExtra && extra.isEmpty())) {
            Toast.makeText(this, token.isEmpty() ? "Paste the " + s.tokenLabel.toLowerCase(java.util.Locale.ROOT)
                    : "Enter the " + s.extraLabel.toLowerCase(java.util.Locale.ROOT), Toast.LENGTH_SHORT).show();
            return;
        }
        checking = true;
        Toast.makeText(this, "Checking…", Toast.LENGTH_SHORT).show();
        String secret = s.secret(token, extra);
        NetIo.POOL.execute(() -> {
            CloudService.Found found = null;
            String error = null;
            try {
                found = s.connect(secret, extra);
            } catch (Exception e) {
                error = e instanceof Http.HttpException && ((Http.HttpException) e).status == 404
                        ? "Not found for this token." : ServicePanel.friendly(e);
            }
            CloudService.Found result = found;
            String why = error;
            NetIo.MAIN.post(() -> {
                checking = false;
                if (isDestroyed()) return;
                if (result == null) {
                    Toast.makeText(this, why, Toast.LENGTH_LONG).show();
                    return;
                }
                new DevAccount(DevAccount.newId(), s.kind, result.label, result.base).save(this, secret);
                Toast.makeText(this, s.name + " connected", Toast.LENGTH_SHORT).show();
                finish();
            });
        });
    }
}
