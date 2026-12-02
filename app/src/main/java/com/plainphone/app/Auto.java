package com.plainphone.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.Map;

/** Words for steps and apps, shared by the automation screens and the service. */
final class Auto {

    private Auto() {}

    static String appName(Context c, String app) {
        PackageManager pm = c.getPackageManager();
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return app;
        }
    }

    private static int lines(String text) {
        int n = text.isEmpty() ? 0 : 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') n++;
        return n;
    }

    /**
     * The installed app a name stands for: a package name, or the label of exactly one app that
     * can be opened. Null when there is none or more than one.
     */
    static String resolveApp(Context c, String name) {
        PackageManager pm = c.getPackageManager();
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return null;
        if (pm.getLaunchIntentForPackage(n) != null) return n;
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        String found = null;
        for (ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            if (!r.loadLabel(pm).toString().trim().equalsIgnoreCase(n)) continue;
            String pkg = r.activityInfo.packageName;
            if (found != null && !found.equals(pkg)) return null;
            found = pkg;
        }
        return found;
    }

    static String targetName(AutoScript.Target t, Map<String, String> values) {
        String name = !t.label.isEmpty() ? t.label : !t.desc.isEmpty() ? t.desc : t.any;
        if (values != null) name = AutoScript.fill(name, values);
        if (!name.isEmpty()) return "\"" + name + "\"";
        if (!t.id.isEmpty()) return t.id.substring(t.id.indexOf('/') + 1).replace('_', ' ');
        return t.cls.substring(t.cls.lastIndexOf('.') + 1);
    }

    static String describe(Context c, AutoScript.Step s) {
        switch (s.kind) {
            case LAUNCH: return "Open " + appName(c, s.app);
            case TAP: return "Tap " + targetName(s.target, null);
            case LONG_TAP: return "Hold " + targetName(s.target, null);
            case TYPE: return "Type \"" + s.value + "\"";
            case SCROLL_DOWN: return "Scroll down";
            case SCROLL_UP: return "Scroll up";
            case WAIT: return "Wait " + s.value + " ms";
            case CHECK: return "Check \"" + s.value + "\" is showing";
            case IF_SEEN: return "If \"" + s.value + "\" is showing";
            case IF_MISSING: return "If \"" + s.value + "\" is not showing";
            case ELSE: return "Otherwise";
            case END: return "End";
            case REPEAT: return "Repeat " + s.value + " times";
            case WHILE_SEEN: return "While \"" + s.value + "\" is showing";
            case WHILE_MISSING: return "Until \"" + s.value + "\" is showing";
            case SCRIPT: return "Script (" + lines(s.value) + " lines)";
            default: return s.kind.name();
        }
    }
}
