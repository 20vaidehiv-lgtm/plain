package com.plainphone.app;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.List;

/** The buttons that change a service. Each one asks before it runs. */
final class CloudActions {

    private CloudActions() {}

    /** Adds a heading and one button per action to {@code column}; nothing if there are none. */
    static void add(Activity a, LinearLayout column, DevAccount account, List<CloudReport.Action> actions) {
        if (actions.isEmpty()) return;
        column.addView(CloudUi.section(a, "Actions", null), CloudUi.match());
        for (CloudReport.Action action : actions) {
            View button = CloudUi.pill(a, action.label, false, () -> ask(a, account, action));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.bottomMargin = CloudUi.dp(a, 6);
            column.addView(button, p);
        }
    }

    private static void ask(Activity a, DevAccount account, CloudReport.Action action) {
        if (Lock.DEV.gateActive(a)) {
            a.startActivity(Lock.DEV.pinGate(a));
            return;
        }
        VaultUi.confirm(a, action.label + "?", action.question, "Do it",
                () -> run(a, account, action), "Cancel", null);
    }

    private static void run(Activity a, DevAccount account, CloudReport.Action action) {
        String token = account.token(a);
        if (token == null) return;
        Toast.makeText(a, "Sending…", Toast.LENGTH_SHORT).show();
        android.content.Context app = a.getApplicationContext();
        NetIo.POOL.execute(() -> {
            String result;
            try {
                action.call.run(token);
                result = "Done: " + action.label;
            } catch (Exception e) {
                result = failure(e);
            }
            String words = result;
            NetIo.MAIN.post(() -> {
                Toast.makeText(app, words, Toast.LENGTH_LONG).show();
                CloudStore.refresh(app, account, true);
            });
        });
    }

    private static String failure(Exception e) {
        if (e instanceof Http.HttpException) {
            int status = ((Http.HttpException) e).status;
            if (status == 401 || status == 403) return "This token is not allowed to do that (" + status + ").";
        }
        return ServicePanel.friendly(e);
    }
}
