package com.plainphone.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One flow: fill in its inputs and run it, or edit its steps. */
public class AutoScriptActivity extends Activity {

    static final String EXTRA_ID = "scriptId";
    /** What was typed after the command in search, and whether to go straight to the run. */
    static final String EXTRA_ARGS = "args";
    static final String EXTRA_RUN = "autorun";
    private boolean argsApplied;
    private static final int ASK_PIN = 1;

    private AutoScript script;
    private CloudUi.Page page;
    /** Input fields by input name; the rows field is under {@link AutoScript#ROWS}. */
    private final Map<String, EditText> fields = new LinkedHashMap<>();
    /** What was typed into the inputs, kept while the page is drawn again. */
    private final Map<String, String> typed = new LinkedHashMap<>();
    private final Set<String> prefilled = new LinkedHashSet<>();

    /** The run waiting for the PIN. Lost if Android drops this screen, and then nothing runs. */
    private List<Map<String, String>> waiting;
    private Set<String> waitingFor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        script = AutoStore.find(this, getIntent().getStringExtra(EXTRA_ID));
        if (script == null) {
            finish();
            return;
        }
        page = CloudUi.page(this, script.name,
                CloudUi.button(this, StageIcon.PENCIL, "Rename", () -> UiKit.textPrompt(this, "Rename",
                        script.name, "Save", name -> {
                            if (name == null || name.trim().isEmpty()) return;
                            script.name = name.trim();
                            AutoStore.save(this, script);
                            recreate();
                        })));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The script editor saves into the stored flow.
        if (script != null) {
            AutoScript fresh = AutoStore.find(this, script.id);
            if (fresh != null) script = fresh;
            render();
            if (!argsApplied) {
                argsApplied = true;
                applyArgs();
            }
        }
    }

    /** Puts what came after a search command into the inputs, and goes on to the run if asked. */
    private void applyArgs() {
        String args = getIntent().getStringExtra(EXTRA_ARGS);
        boolean go = getIntent().getBooleanExtra(EXTRA_RUN, false);
        if (args != null && !args.trim().isEmpty()) {
            AutoCommands.Args parsed = AutoCommands.args(script, args, AutoVars.all(this));
            if (parsed.error != null) {
                Toast.makeText(this, parsed.error, Toast.LENGTH_LONG).show();
                go = false;
            }
            for (Map.Entry<String, String> v : parsed.values.entrySet()) {
                // The field itself, because drawing the page again keeps what the fields hold.
                EditText box = fields.get(v.getKey());
                if (box != null) box.setText(v.getValue());
                typed.put(v.getKey(), v.getValue());
            }
        }
        if (go) page.column.post(this::run);
    }

    private void commandMenu() {
        if (script.command.isEmpty()) {
            setCommand();
            return;
        }
        VaultUi.menu(this, "Command " + script.command, new String[]{"Change it", "Remove it"},
                new VaultUi.Choice[]{this::setCommand, () -> {
                    script.command = "";
                    changed();
                }});
    }

    private void setCommand() {
        UiKit.textPrompt(this, "Command (one word)", script.command, "Save", word -> {
            String name = AutoCommands.asName(word);
            String why = AutoCommands.refuse(this, name == null ? word.trim() : name, script.id);
            if (name == null || why != null) {
                Toast.makeText(this, why == null ? "Not a command" : why, Toast.LENGTH_LONG).show();
                return;
            }
            script.command = name;
            changed();
        });
    }

    private void keepTyped() {
        for (Map.Entry<String, EditText> f : fields.entrySet()) {
            typed.put(f.getKey(), f.getValue().getText().toString());
        }
    }

    private void changed() {
        AutoStore.save(this, script);
        render();
    }

    private EditText field(String key, String hint, int lines) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setText(typed.containsKey(key) ? typed.get(key) : "");
        field.setTextSize(15);
        field.setTextColor(CloudUi.ink());
        field.setHintTextColor(CloudUi.dim());
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setMinLines(lines);
        field.setBackground(UiKit.rounded(this, Skin.pick(0xFF000000, 0x8C141A30), CloudUi.edge(), 1f, 12));
        int pad = CloudUi.dp(this, 12);
        field.setPadding(pad, pad, pad, pad);
        fields.put(key, field);
        return field;
    }

    private TextView link(String words, Runnable click) {
        TextView t = CloudUi.text(this, words, 11.5f, CloudUi.dim(), false);
        t.setPadding(CloudUi.dp(this, 4), CloudUi.dp(this, 4), CloudUi.dp(this, 10), CloudUi.dp(this, 8));
        t.setOnClickListener(v -> click.run());
        return t;
    }

    /** Small links under a field: take its text from a saved variable, or save it as one. */
    private View savedLinks(String key, String defaultName, TextView toggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        if (toggle != null) row.addView(toggle);
        row.addView(link("Use saved", () -> chooseSaved(key)));
        row.addView(link("Save as variable", () -> saveAs(key, defaultName)));
        return row;
    }

    private void chooseSaved(String key) {
        keepTyped();
        Map<String, String> saved = AutoVars.all(this);
        if (saved.isEmpty()) {
            Toast.makeText(this, "Nothing saved yet: add variables on the Automation page", Toast.LENGTH_LONG).show();
            return;
        }
        List<String> names = new ArrayList<>(saved.keySet());
        String[] labels = names.toArray(new String[0]);
        String[] details = new String[labels.length];
        VaultUi.Choice[] choices = new VaultUi.Choice[labels.length];
        for (int i = 0; i < labels.length; i++) {
            String value = saved.get(labels[i]).replace('\n', ' ');
            details[i] = value.length() > 60 ? value.substring(0, 60) + "…" : value;
            final String name = labels[i];
            choices[i] = () -> {
                // The field itself, because drawing the page again keeps what the fields hold.
                EditText box = fields.get(key);
                if (box != null) box.setText(saved.get(name));
                typed.put(key, saved.get(name));
            };
        }
        VaultUi.menu(this, "Use a saved variable", labels, details, choices);
    }

    private void saveAs(String key, String defaultName) {
        keepTyped();
        String value = typed.get(key) == null ? "" : typed.get(key);
        if (value.trim().isEmpty()) {
            Toast.makeText(this, "Type something first", Toast.LENGTH_SHORT).show();
            return;
        }
        UiKit.textPrompt(this, "Name of the variable", defaultName, "Save", name -> {
            boolean ok = AutoVars.put(this, name.trim(), value);
            Toast.makeText(this, ok ? "Saved as " + name.trim() : "Use letters, numbers and spaces",
                    Toast.LENGTH_SHORT).show();
        });
    }

    /** Puts an input into the rows, or takes it out. */
    private void toggleEach(String name) {
        keepTyped();
        List<String> names = script.rowNames();
        if (names.contains(name)) names.remove(name);
        else names.add(name);
        script.each = String.join(",", names);
        typed.remove(AutoScript.ROWS);
        changed();
    }

    private void render() {
        keepTyped();
        fields.clear();
        LinearLayout column = page.column;
        column.removeAllViews();

        List<String> inputs = script.inputs();
        List<String> rowNames = script.rowNames();
        boolean table = rowNames.size() > 1;
        Map<String, String> saved = AutoVars.all(this);
        LinearLayout commandCard = CloudUi.card(this, false);
        commandCard.addView(CloudUi.row(this, null, "Command",
                script.command.isEmpty() ? "none: set one to run this from search"
                        : script.command + " · type it in search, then what to fill in",
                null, this::commandMenu));
        column.addView(commandCard, CloudUi.match());
        if (!inputs.isEmpty()) column.addView(CloudUi.section(this, "Inputs", null), CloudUi.match());

        if (table) {
            String hint = String.join(" | ", rowNames) + ": one row per line, the flow runs once for each";
            column.addView(field(AutoScript.ROWS, hint, 4), CloudUi.spaced(this, 4));
            TextView words = link("Runs once per row (tap to change)", () -> rowsMenu(rowNames));
            column.addView(savedLinks(AutoScript.ROWS, String.join("_", rowNames), words));
        }
        for (String name : inputs) {
            if (table && rowNames.contains(name)) continue;
            boolean list = rowNames.size() == 1 && rowNames.get(0).equals(name);
            if (!typed.containsKey(name) && !prefilled.contains(name) && saved.containsKey(name)) {
                typed.put(name, saved.get(name));
            }
            prefilled.add(name);
            column.addView(field(name, list ? name + ": one per line, the flow runs once for each" : name,
                    list ? 3 : 1), CloudUi.spaced(this, 4));
            String words = list ? "Runs once per line (tap to stop that)"
                    : rowNames.isEmpty() ? "Tap to run once per line of this"
                    : "Tap to make this part of the rows";
            column.addView(savedLinks(name, name, link(words, () -> toggleEach(name))));
        }

        column.addView(CloudUi.pill(this, "Run", true, this::run), CloudUi.spaced(this, 8));

        column.addView(CloudUi.section(this, "Steps",
                CloudUi.text(this, "tap to change", 11.5f, CloudUi.dim(), false)), CloudUi.match());
        LinearLayout card = CloudUi.card(this, false);
        AutoScript.Blocks blocks = AutoScript.blocks(script.steps);
        for (int i = 0; i < script.steps.size(); i++) {
            final int at = i;
            AutoScript.Step s = script.steps.get(i);
            if (i > 0) card.addView(CloudUi.rule(this));
            int depth = blocks == null ? 0 : blocks.depth[i];
            String indent = "";
            for (int d = 0; d < depth; d++) indent += "      ";
            boolean quiet = s.kind == AutoScript.Kind.LAUNCH || s.app.isEmpty()
                    || AutoScript.isStructure(s.kind) || s.kind == AutoScript.Kind.SCRIPT;
            LinearLayout row = CloudUi.row(this, null, indent + (i + 1) + ". " + Auto.describe(this, s),
                    quiet ? "" : indent + Auto.appName(this, s.app), null, () -> stepMenu(at));
            card.addView(row);
        }
        column.addView(card, CloudUi.match());
        column.addView(CloudUi.pill(this, "Add a script", false, () -> editScript(-1)), CloudUi.spaced(this, 8));
        column.addView(CloudUi.pill(this, "Delete flow", false, () -> VaultUi.confirm(this,
                "Delete " + script.name + "?", null, "Delete", () -> {
                    AutoStore.remove(this, script.id);
                    finish();
                }, "Cancel", null)), CloudUi.spaced(this, 12));
    }

    private void rowsMenu(List<String> rowNames) {
        List<String> labels = new ArrayList<>();
        List<VaultUi.Choice> choices = new ArrayList<>();
        for (String n : rowNames) {
            labels.add("Take " + n + " out of the rows");
            choices.add(() -> toggleEach(n));
        }
        labels.add("Stop repeating");
        choices.add(() -> {
            script.each = "";
            typed.remove(AutoScript.ROWS);
            changed();
        });
        VaultUi.menu(this, "Rows", labels.toArray(new String[0]), choices.toArray(new VaultUi.Choice[0]));
    }

    // ------------------------------------------------------------------ steps

    private void editScript(int at) {
        Intent i = new Intent(this, AutoCodeActivity.class).putExtra(EXTRA_ID, script.id)
                .putExtra(AutoCodeActivity.EXTRA_STEP, at);
        startActivity(i);
    }

    private void stepMenu(int at) {
        AutoScript.Step s = script.steps.get(at);
        List<String> labels = new ArrayList<>();
        List<VaultUi.Choice> choices = new ArrayList<>();
        AutoScript.Kind k = s.kind;

        if (k == AutoScript.Kind.SCRIPT) {
            labels.add("Edit script");
            choices.add(() -> editScript(at));
        }
        boolean plain = !AutoScript.isStructure(k) && k != AutoScript.Kind.SCRIPT;
        String recorded = k == AutoScript.Kind.TYPE || k == AutoScript.Kind.CHECK
                ? s.value : !s.target.label.isEmpty() ? s.target.label : s.target.desc;
        if (plain && !recorded.isEmpty() && !AutoScript.hasInput(recorded)) {
            labels.add("Ask for this when running");
            choices.add(() -> UiKit.textPrompt(this, "Name the input", "", "Use", name -> {
                if (script.makeInput(recorded, name == null ? "" : name.trim()) == 0) {
                    Toast.makeText(this, "Use letters, numbers and spaces", Toast.LENGTH_LONG).show();
                }
                changed();
            }));
        }
        if (k == AutoScript.Kind.TYPE || k == AutoScript.Kind.CHECK || k == AutoScript.Kind.WAIT
                || AutoScript.opensBlock(k)) {
            labels.add(k == AutoScript.Kind.REPEAT ? "Change the number" : "Edit value");
            choices.add(() -> UiKit.textPrompt(this, k == AutoScript.Kind.REPEAT ? "How many times" : "Value",
                    s.value, "Save", value -> {
                        s.value = value == null ? "" : value;
                        changed();
                    }));
        }
        if (AutoScript.isIf(k)) {
            AutoScript.Blocks b = AutoScript.blocks(script.steps);
            if (b != null && b.elseAt[at] < 0) {
                labels.add("Add an \"otherwise\" part");
                choices.add(() -> {
                    script.steps.add(b.end[at], new AutoScript.Step(AutoScript.Kind.ELSE, s.app));
                    changed();
                });
            }
        }
        if (!AutoScript.isStructure(k)) {
            labels.add("Add a check before this");
            choices.add(() -> UiKit.textPrompt(this, "Text that must be showing", "", "Add", value -> {
                if (value == null || value.trim().isEmpty()) return;
                AutoScript.Step check = new AutoScript.Step(AutoScript.Kind.CHECK, s.app);
                check.value = value.trim();
                script.steps.add(at, check);
                changed();
            }));
            labels.add("Add a pause before this");
            choices.add(() -> {
                AutoScript.Step wait = new AutoScript.Step(AutoScript.Kind.WAIT, "");
                wait.value = "2000";
                script.steps.add(at, wait);
                changed();
            });
            labels.add("Add a script before this");
            choices.add(() -> editScript(at));
            labels.add("Put this inside…");
            choices.add(() -> wrapMenu(at));
        }
        if (!AutoScript.isStructure(k)) {
            labels.add("Move up");
            choices.add(() -> move(at, -1));
            labels.add("Move down");
            choices.add(() -> move(at, 1));
        }
        if (AutoScript.isStructure(k)) {
            labels.add("Remove this block, keep its steps");
            choices.add(() -> {
                script.removeBlock(at);
                changed();
            });
        } else {
            labels.add("Delete step");
            choices.add(() -> {
                script.steps.remove(at);
                changed();
            });
        }
        VaultUi.menu(this, Auto.describe(this, s), labels.toArray(new String[0]),
                choices.toArray(new VaultUi.Choice[0]));
    }

    /** Swaps a step with its neighbour, unless that would break a block. */
    private void move(int at, int by) {
        int to = at + by;
        if (to < 0 || to >= script.steps.size()) return;
        java.util.Collections.swap(script.steps, at, to);
        if (!script.balanced()) {
            java.util.Collections.swap(script.steps, at, to);
            Toast.makeText(this, "That would break a block", Toast.LENGTH_SHORT).show();
            return;
        }
        changed();
    }

    private void wrapMenu(int at) {
        AutoScript.Step s = script.steps.get(at);
        String[] labels = {
                "If something is showing", "If something is not showing", "Repeat a number of times",
                "While something is showing", "Until something is showing"};
        AutoScript.Kind[] kinds = {
                AutoScript.Kind.IF_SEEN, AutoScript.Kind.IF_MISSING, AutoScript.Kind.REPEAT,
                AutoScript.Kind.WHILE_SEEN, AutoScript.Kind.WHILE_MISSING};
        VaultUi.Choice[] choices = new VaultUi.Choice[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final AutoScript.Kind kind = kinds[i];
            choices[i] = () -> UiKit.textPrompt(this,
                    kind == AutoScript.Kind.REPEAT ? "How many times" : "The text to look for",
                    kind == AutoScript.Kind.REPEAT ? "3" : "", "Add", value -> {
                        if (value == null || value.trim().isEmpty()) return;
                        AutoScript.Step open = new AutoScript.Step(kind, s.app);
                        open.value = value.trim();
                        script.steps.add(at + 1, new AutoScript.Step(AutoScript.Kind.END, s.app));
                        script.steps.add(at, open);
                        changed();
                    });
        }
        VaultUi.menu(this, "Put this step inside", labels, choices);
    }

    // ------------------------------------------------------------------ running

    /** The apps of this flow that are behind the app lock. */
    private Set<String> lockedApps() {
        Set<String> out = new LinkedHashSet<>();
        if (!Config.isLocksEnabled(this) || !Config.isApplockEnabled(this)) return out;
        Set<String> locked = Config.getLockedPackages(this);
        for (AutoScript.Step s : script.steps) {
            if (locked.contains(s.app)) out.add(s.app);
            if (s.kind == AutoScript.Kind.SCRIPT) {
                for (String name : AutoJs.openedApps(s.value)) {
                    String pkg = Auto.resolveApp(this, name);
                    if (pkg != null && locked.contains(pkg)) out.add(pkg);
                }
            }
        }
        return out;
    }

    private void run() {
        keepTyped();
        AutomationService service = AutomationService.running();
        if (service == null) {
            Toast.makeText(this, "Turn automation on first", Toast.LENGTH_LONG).show();
            return;
        }
        if (service.busy() || script.steps.isEmpty()) return;
        if (!script.balanced()) {
            Toast.makeText(this, "A block of this flow is not closed", Toast.LENGTH_LONG).show();
            return;
        }
        Map<String, String> values = new LinkedHashMap<>(typed);
        List<String> rowNames = script.rowNames();
        boolean table = rowNames.size() > 1;
        for (String name : script.inputs()) {
            if (table && rowNames.contains(name)) continue;
            String v = values.get(name);
            if (v == null || v.trim().isEmpty()) {
                Toast.makeText(this, "Fill in " + name, Toast.LENGTH_SHORT).show();
                return;
            }
        }
        if (table) {
            String rows = values.get(AutoScript.ROWS);
            if (rows == null || rows.trim().isEmpty()) {
                Toast.makeText(this, "Fill in the rows", Toast.LENGTH_SHORT).show();
                return;
            }
            String why = script.check(values);
            if (why != null) {
                Toast.makeText(this, why, Toast.LENGTH_LONG).show();
                return;
            }
        }
        List<Map<String, String>> runs = script.runs(values);
        if (runs.isEmpty()) {
            Toast.makeText(this, "Nothing to run", Toast.LENGTH_SHORT).show();
            return;
        }
        if (runs.size() > AutomationService.MAX_REPEATS) {
            Toast.makeText(this, "At most " + AutomationService.MAX_REPEATS + " at a time", Toast.LENGTH_LONG).show();
            return;
        }
        // Say exactly what is about to happen: what gets sent cannot be taken back.
        StringBuilder what = new StringBuilder();
        for (String name : script.inputs()) {
            if (table && rowNames.contains(name)) continue;
            if (rowNames.size() == 1 && rowNames.get(0).equals(name)) {
                List<String> items = new ArrayList<>();
                for (Map<String, String> r : runs) items.add(r.get(name));
                what.append(name).append(" (").append(items.size()).append("): ")
                        .append(String.join(", ", items)).append('\n');
            } else {
                what.append(name).append(": ").append(values.get(name)).append('\n');
            }
        }
        if (table) {
            what.append(String.join(" | ", rowNames)).append(" (").append(runs.size()).append("):\n");
            for (int i = 0; i < runs.size() && i < 8; i++) {
                List<String> cells = new ArrayList<>();
                for (String n : rowNames) cells.add(runs.get(i).get(n));
                what.append(String.join(" | ", cells)).append('\n');
            }
            if (runs.size() > 8) what.append("… and ").append(runs.size() - 8).append(" more\n");
        }
        boolean hasScript = false;
        for (AutoScript.Step s : script.steps) hasScript |= s.kind == AutoScript.Kind.SCRIPT;
        if (hasScript) what.append("Runs your script\n");
        Set<String> locked = lockedApps();
        if (!locked.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (String app : locked) names.add(Auto.appName(this, app));
            what.append("\nAsks your PIN to open ").append(String.join(", ", names));
        }
        VaultUi.confirm(this, "Run " + script.name + "?", what.toString().trim(), "Run", () -> {
            if (locked.isEmpty()) {
                start(runs, locked);
            } else {
                waiting = runs;
                waitingFor = locked;
                startActivityForResult(new Intent(this, AutoUnlockActivity.class), ASK_PIN);
            }
        }, "Cancel", null);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ASK_PIN && result == RESULT_OK && waiting != null) start(waiting, waitingFor);
        waiting = null;
        waitingFor = null;
    }

    private void start(List<Map<String, String>> runs, Set<String> unlock) {
        AutomationService service = AutomationService.running();
        if (service == null || service.busy()) return;
        moveTaskToBack(true);
        service.play(script, runs, unlock);
    }
}
