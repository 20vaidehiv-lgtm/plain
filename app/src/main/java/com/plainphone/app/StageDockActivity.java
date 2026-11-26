package com.plainphone.app;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Choose what the Stage dock holds. New entries go to the right; the app library always stays. */
public class StageDockActivity extends Activity {

    private LinearLayout column;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        column = StageForm.screen(this, "Dock apps");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        column.removeAllViews();
        List<String> dock = StageStore.dock(this);
        StageForm.note(column, dock.size() + " of " + StageStore.DOCK_LIMIT
                + " places used. The app library always stays at the end.");

        List<String> pinned = new ArrayList<>();
        for (String entry : dock) if (entry.startsWith(StageStore.DOCK_APP)) pinned.add(entry);
        if (!pinned.isEmpty()) {
            StageForm.header(column, "Apps");
            for (String entry : pinned) toggle(entry, appName(entry.substring(StageStore.DOCK_APP.length())), true);
        }
        StageForm.note(column, "Hold an app in the app library to pin it.");

        StageForm.header(column, "Windows");
        for (StageKind kind : StageKind.values()) toggle(kind.id, kind.label, dock.contains(kind.id));
        toggle(StageStore.DOCK_SYNC, "Sync folders", dock.contains(StageStore.DOCK_SYNC));
    }

    private void toggle(String entry, String label, boolean on) {
        StageForm.row(column, label, null, on ? "On" : "Off", () -> {
            List<String> dock = StageStore.dock(this);
            if (!dock.remove(entry)) {
                if (dock.size() >= StageStore.DOCK_LIMIT) {
                    Toast.makeText(this, "The dock is full. Switch something off first.", Toast.LENGTH_SHORT).show();
                    return;
                }
                dock.add(entry);
            }
            StageStore.setDock(this, dock);
            render();
        });
    }

    private String appName(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }
}
