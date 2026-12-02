package com.plainphone.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.List;

/** The recorded flows, and the way to record a new one. */
public class AutomationActivity extends Activity {

    private CloudUi.Page page;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        page = CloudUi.page(this, "Automation",
                CloudUi.button(this, StageIcon.PLUS, "Record a flow", this::record));
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private boolean enabled() {
        String on = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        String me = new ComponentName(this, AutomationService.class).flattenToString();
        String shortName = new ComponentName(this, AutomationService.class).flattenToShortString();
        return on != null && (on.contains(me) || on.contains(shortName));
    }

    private void record() {
        AutomationService service = AutomationService.running();
        if (service == null) {
            openSettings();
            return;
        }
        if (service.busy()) return;
        UiKit.textPrompt(this, "Name of the flow", "", "Record", name -> {
            String n = name == null || name.trim().isEmpty() ? "Flow" : name.trim();
            service.record(new AutoScript(DevAccount.newId(), n));
        });
    }

    /** Asks for a command word and an app, and makes the word open it. */
    private void chooseApp(String existing) {
        java.util.function.Consumer<String> ask = word -> UiKit.textPrompt(this, "App name", "", "Save", name -> {
            String pkg = Auto.resolveApp(this, name);
            if (pkg == null) {
                Toast.makeText(this, "No single app is called \"" + name + "\"", Toast.LENGTH_LONG).show();
                return;
            }
            AutoCommands.putAlias(this, word, pkg);
            render();
        });
        if (existing != null) {
            ask.accept(existing);
            return;
        }
        UiKit.textPrompt(this, "Command (one word)", "", "Next", word -> {
            String name = AutoCommands.asName(word);
            String why = AutoCommands.refuse(this, name == null ? word.trim() : name, null);
            if (name == null || why != null) {
                Toast.makeText(this, why == null ? "Not a command" : why, Toast.LENGTH_LONG).show();
                return;
            }
            ask.accept(name);
        });
    }

    /** A flow that is a script and nothing else. */
    private void newScript() {
        UiKit.textPrompt(this, "Name of the script", "", "Create", name -> {
            AutoScript s = new AutoScript(DevAccount.newId(), name == null || name.trim().isEmpty() ? "Script" : name.trim());
            AutoScript.Step step = new AutoScript.Step(AutoScript.Kind.SCRIPT, "");
            step.value = AutoCodeActivity.EXAMPLE;
            s.steps.add(step);
            AutoStore.save(this, s);
            startActivity(new Intent(this, AutoScriptActivity.class)
                    .putExtra(AutoScriptActivity.EXTRA_ID, s.id));
        });
    }

    private void openSettings() {
        VaultUi.confirm(this, "Turn on Plain automation?",
                "It lets Plain read the screen and press things, only while you record or run a flow. "
                        + "It skips password fields and banking apps. In Android's list choose "
                        + "\"Plain automation\".",
                "Open settings",
                () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)),
                "Cancel", null);
    }

    private void render() {
        LinearLayout column = page.column;
        column.removeAllViews();
        if (AutomationService.running() == null) {
            LinearLayout card = CloudUi.card(this, false);
            card.addView(CloudUi.row(this,
                    CloudUi.status(this, CloudReport.Health.WARN, 24),
                    enabled() ? "Automation is starting" : "Automation is off",
                    "Tap to turn it on in Android settings", null, this::openSettings));
            column.addView(card, CloudUi.match());
        }
        List<AutoScript> scripts = AutoStore.all(this);
        column.addView(CloudUi.section(this, "Flows", null), CloudUi.match());
        LinearLayout card = CloudUi.card(this, false);
        for (int i = 0; i < scripts.size(); i++) {
            AutoScript s = scripts.get(i);
            if (i > 0) card.addView(CloudUi.rule(this));
            String inputs = s.inputs().isEmpty() ? "" : " · asks for " + String.join(", ", s.inputs());
            card.addView(CloudUi.row(this, null, s.name, s.steps.size() + " steps" + inputs, null,
                    () -> startActivity(new Intent(this, AutoScriptActivity.class)
                            .putExtra(AutoScriptActivity.EXTRA_ID, s.id))));
        }
        if (scripts.isEmpty()) {
            card.addView(CloudUi.row(this, null, "Record your first flow",
                    "Name it, do the steps in any app, then tap Stop", null, this::record));
        }
        column.addView(card, CloudUi.match());
        column.addView(CloudUi.pill(this, "New script", false, this::newScript), CloudUi.spaced(this, 8));

        column.addView(CloudUi.section(this, "Commands",
                CloudUi.text(this, "typed in search", 11.5f, CloudUi.dim(), false)), CloudUi.match());
        LinearLayout commands = CloudUi.card(this, false);
        int c = 0;
        for (java.util.Map.Entry<String, String> e : AutoCommands.aliases(this).entrySet()) {
            if (c++ > 0) commands.addView(CloudUi.rule(this));
            String pkg = e.getValue();
            commands.addView(CloudUi.row(this, null, e.getKey(), "Opens " + Auto.appName(this, pkg), null,
                    () -> VaultUi.menu(this, e.getKey(), new String[]{"Change the app", "Remove"},
                            new VaultUi.Choice[]{() -> chooseApp(e.getKey()), () -> {
                                AutoCommands.removeAlias(this, e.getKey());
                                render();
                            }})));
        }
        for (AutoScript s : scripts) {
            if (s.command.isEmpty()) continue;
            if (c++ > 0) commands.addView(CloudUi.rule(this));
            commands.addView(CloudUi.row(this, null, s.command, "Runs " + s.name, null,
                    () -> startActivity(new Intent(this, AutoScriptActivity.class)
                            .putExtra(AutoScriptActivity.EXTRA_ID, s.id))));
        }
        if (c == 0) {
            commands.addView(CloudUi.row(this, null, "No commands yet",
                    "Give an app or a flow a short word, then type it in search", null, null));
        }
        column.addView(commands, CloudUi.match());
        column.addView(CloudUi.pill(this, "New app command", false, () -> chooseApp(null)), CloudUi.spaced(this, 8));

        column.addView(CloudUi.section(this, "Variables",
                CloudUi.text(this, "saved values", 11.5f, CloudUi.dim(), false)), CloudUi.match());
        LinearLayout vars = CloudUi.card(this, false);
        int n = 0;
        for (java.util.Map.Entry<String, String> v : AutoVars.all(this).entrySet()) {
            if (n++ > 0) vars.addView(CloudUi.rule(this));
            String shown = v.getValue().replace('\n', ' ');
            vars.addView(CloudUi.row(this, null, v.getKey(),
                    shown.length() > 70 ? shown.substring(0, 70) + "…" : shown, null,
                    () -> startActivity(new Intent(this, AutoVarActivity.class)
                            .putExtra(AutoVarActivity.EXTRA_NAME, v.getKey()))));
        }
        if (n == 0) {
            vars.addView(CloudUi.row(this, null, "No variables yet",
                    "Save a list of names or a usual message, and use it in any flow", null, null));
        }
        column.addView(vars, CloudUi.match());
        column.addView(CloudUi.pill(this, "New variable", false,
                () -> startActivity(new Intent(this, AutoVarActivity.class))), CloudUi.spaced(this, 8));
        String last = getSharedPreferences("automation", MODE_PRIVATE).getString("last", "");
        if (!last.isEmpty()) {
            column.addView(CloudUi.section(this, "Last run", null), CloudUi.match());
            LinearLayout box = CloudUi.card(this, false);
            box.addView(CloudUi.text(this, last, 13, CloudUi.ink(), false));
            column.addView(box, CloudUi.match());
        }
    }
}
