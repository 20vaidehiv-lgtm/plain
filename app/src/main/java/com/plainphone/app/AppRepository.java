package com.plainphone.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The launchable apps as a home screen shows them: loading, labels, search rows, launching
 * through the gates, and the long-press actions. Shared by every home style.
 */
final class AppRepository {

    /** Opens one app; usually {@link #launch} bound to the calling screen. */
    interface Launcher {
        void launch(ResolveInfo info);
    }

    private final Context context;
    private final PackageManager pm;
    private List<ResolveInfo> apps = new ArrayList<>();

    AppRepository(Context context) {
        this.context = context;
        this.pm = context.getPackageManager();
    }

    /** Every launchable app except Plain itself and the hidden ones, by name. Safe off the main thread. */
    List<ResolveInfo> load() {
        labels.clear();
        folded.clear();
        Intent intent = new Intent(Intent.ACTION_MAIN, null);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);

        Set<String> hiddenPackages = Config.getHiddenPackages(context);
        List<ResolveInfo> deduped = new ArrayList<>();
        Set<String> seenPackages = new HashSet<>();
        for (ResolveInfo info : resolved) {
            if (info.activityInfo.packageName.equals(context.getPackageName())) continue;
            if (hiddenPackages.contains(info.activityInfo.packageName)) continue;
            if (seenPackages.add(info.activityInfo.packageName)) {
                deduped.add(info);
            }
        }

        Collections.sort(deduped, new Comparator<ResolveInfo>() {
            @Override
            public int compare(ResolveInfo a, ResolveInfo b) {
                return label(a).toString().compareToIgnoreCase(label(b).toString());
            }
        });
        return deduped;
    }

    /** Replace the list the rows are built from (main thread). */
    void set(List<ResolveInfo> loaded) {
        apps = loaded;
    }

    List<ResolveInfo> all() {
        return apps;
    }

    /** App names, read once each: loading a label goes through the package manager, and every key asked for all. */
    private final java.util.Map<String, String> labels = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, String> folded = new java.util.concurrent.ConcurrentHashMap<>();

    CharSequence label(ResolveInfo info) {
        String pkg = info.activityInfo.packageName;
        String name = labels.get(pkg);
        if (name == null) {
            name = info.activityInfo.applicationInfo.loadLabel(pm).toString();
            labels.put(pkg, name);
        }
        return name;
    }

    private String foldedLabel(ResolveInfo info) {
        String pkg = info.activityInfo.packageName;
        String f = folded.get(pkg);
        if (f == null) {
            f = TextMatch.fold(label(info).toString());
            folded.put(pkg, f);
        }
        return f;
    }

    /** One row per app matching the query; with no query, pinned apps come first. Empty while the app list is locked. */
    List<SearchResult> results(TextMatch.Query query, Launcher launcher) {
        List<SearchResult> results = new ArrayList<>();
        if (Lock.APPS.gateActive(context)) return results;

        List<String> pinnedOrder = Config.getPinnedPackages(context);

        for (ResolveInfo info : apps) {
            String label = label(info).toString();
            int score = TextMatch.score(foldedLabel(info), 0L, query);
            if (score == TextMatch.NO_MATCH) continue;

            int pinnedAt = pinnedOrder.indexOf(info.activityInfo.packageName);
            int rank = query.empty
                    ? (pinnedAt >= 0 ? pinnedAt : pinnedOrder.size())
                    : score;

            results.add(new SearchResult(SearchResult.Kind.APP, label, null, rank,
                    () -> launcher.launch(info), info));
        }
        return results;
    }

    /** Open an app, going through whatever gate stands in front of it. */
    void launch(Activity host, ResolveInfo info) {
        String pkg = info.activityInfo.packageName;
        if (GatedLaunch.gate(host, pkg, label(info))) return;

        Intent launchIntent = pm.getLaunchIntentForPackage(pkg);
        if (launchIntent != null) {
            ForegroundExtras.beforeLaunch(host, pkg);
            ForegroundExtras.afterA11yOff(host, () -> host.startActivity(launchIntent));
        }
    }

    /** The long-press actions for one app; {@code changed} runs after an action that alters the list. */
    List<ResultActions.Option> options(Activity host, ResolveInfo info, Runnable changed) {
        String pkg = info.activityInfo.packageName;
        CharSequence label = label(info);

        int appFlags = info.activityInfo.applicationInfo.flags;
        boolean uninstallable = (appFlags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0
                || (appFlags & android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        boolean pinned = Config.getPinnedPackages(host).contains(pkg);

        List<ResultActions.Option> options = new ArrayList<>();
        options.add(new ResultActions.Option(null, pinned ? "Unpin app" : "Pin app", null, () -> {
            List<String> pinnedPackages = Config.getPinnedPackages(host);
            if (pinned) {
                pinnedPackages.remove(pkg);
            } else {
                pinnedPackages.add(pkg);
            }
            Config.setPinnedPackages(host, pinnedPackages);
            changed.run();
        }));
        options.add(new ResultActions.Option(null, "App info", null, () ->
                host.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + pkg)))));
        if (uninstallable) {
            options.add(new ResultActions.Option(null, "Uninstall", null, () ->
                    host.startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)))));
        }
        options.add(new ResultActions.Option(null, "Flag app", null, () -> {
            Set<String> flagged = Config.getFlaggedPackages(host);
            flagged.add(pkg);
            Config.setFlaggedPackages(host, flagged);
            android.widget.Toast.makeText(host, label + " flagged",
                    android.widget.Toast.LENGTH_SHORT).show();
        }));
        return options;
    }
}
