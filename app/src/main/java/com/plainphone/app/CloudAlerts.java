package com.plainphone.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Which cloud problems are worth a notification, the notification itself, and the background
 * check that looks for them. Off until the user turns it on.
 */
final class CloudAlerts {

    private CloudAlerts() {}

    private static final String CHANNEL = "cloud";
    private static final int JOB = 72_001;

    /** Android runs periodic work no more often than this. */
    static final int[] INTERVALS = {15, 30, 60};

    static final class Rule {
        final String key, title, detail;
        final boolean defaultOn;

        private Rule(String key, String title, String detail, boolean defaultOn) {
            this.key = key;
            this.title = title;
            this.detail = detail;
            this.defaultOn = defaultOn;
        }
    }

    static final Rule SITE = new Rule("site", "Site down",
            CloudMonitors.FAILS_FOR_DOWN + " failed checks in a row, and when it is back", true);
    static final Rule DEPLOY = new Rule("deploy", "Deploy or build failed", "Any watched project", true);
    static final Rule QUOTA = new Rule("quota", "Quota nearly full", "Over 80%", true);
    static final Rule OTHER = new Rule("other", "Other new problems", "Errors, paused projects", false);
    static final Rule[] RULES = {SITE, DEPLOY, QUOTA, OTHER};

    static Rule ruleFor(String category) {
        if (CloudReport.UPTIME.equals(category)) return SITE;
        if (CloudReport.DEPLOY.equals(category)) return DEPLOY;
        if (CloudReport.QUOTA.equals(category)) return QUOTA;
        return OTHER;
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean("alerts", false);
    }

    static void setOn(Context c, boolean on) {
        prefs(c).edit().putBoolean("alerts", on).apply();
        schedule(c);
    }

    static boolean ruleOn(Context c, Rule r) {
        return prefs(c).getBoolean("rule_" + r.key, r.defaultOn);
    }

    static void setRule(Context c, Rule r, boolean on) {
        prefs(c).edit().putBoolean("rule_" + r.key, on).apply();
    }

    static int minutes(Context c) {
        return prefs(c).getInt("minutes", INTERVALS[0]);
    }

    static void setMinutes(Context c, int minutes) {
        prefs(c).edit().putInt("minutes", minutes).apply();
        schedule(c);
    }

    /** Starts, re-times or stops the background check to match the settings. */
    static void schedule(Context c) {
        JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs == null) return;
        if (!on(c)) {
            jobs.cancel(JOB);
            return;
        }
        long period = minutes(c) * 60_000L;
        JobInfo pending = jobs.getPendingJob(JOB);
        // Re-scheduling restarts the wait, so leave a job that already has the right period.
        if (pending != null && pending.getIntervalMillis() == period) return;
        jobs.schedule(new JobInfo.Builder(JOB, new ComponentName(c, CloudCheckJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(period)
                .setPersisted(true)
                .build());
    }

    /** Posts one notification for each of {@code events} whose rule is on. */
    static void post(Context c, List<CloudEvent> events) {
        if (!on(c)) return;
        List<CloudEvent> wanted = new ArrayList<>();
        for (CloudEvent e : events) if (ruleOn(c, ruleFor(e.category))) wanted.add(e);
        if (wanted.isEmpty()) return;
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (manager == null) return;
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Cloud alerts",
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        // While the Dev section is lockable, names stay off the lock screen and the shade.
        boolean hide = Lock.DEV.isLocked(c);
        PendingIntent open = PendingIntent.getActivity(c, 0,
                new Intent(c, CloudActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        for (CloudEvent e : wanted) {
            Notification n = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle(hide ? "Cloud: something changed" : e.title)
                    .setContentText(hide ? "Open Cloud to see it" : e.detail)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build();
            try {
                manager.notify(CHANNEL, (e.accountId + e.title).hashCode(), n);
            } catch (SecurityException ignored) {
                // Notification permission was taken away.
            }
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("cloud", Context.MODE_PRIVATE);
    }
}
