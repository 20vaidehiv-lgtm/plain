package com.plainphone.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

/** The background chores a home screen owes the app, whatever it looks like. */
final class HomeDuties {

    private static final long CONTENT_CATCH_UP_MS = 60L * 60 * 1000;

    private HomeDuties() {}

    /** Once per home screen creation: schedule the periodic jobs and catch up. */
    static void onCreate(Context context) {
        IndexScheduler.schedule(context);
        if (System.currentTimeMillis() - Config.getContentLastRun(context) > CONTENT_CATCH_UP_MS) {
            SearchJobs.startContentIndex(context);     // catch up on documents changed since the last run
        }
        DevSyncScheduler.schedule(context);
        Config.migrateArt(context);
    }

    /** Every time home comes to the front. */
    static void onResume(Activity home) {
        ForegroundExtras.reapplyWholeScreenMonochrome(home);
        ForegroundExtras.resumeIfIdle(home);   // Home is showing, so no banking app is
        ForegroundWatcher.sync(home);
        VaultJobs.resumeIfPending(home);
        ImportJobs.resumeIfPending(home);
    }

    static boolean onboardingComplete(Context context) {
        return context.getSharedPreferences("plain", Context.MODE_PRIVATE)
                .getBoolean("onboarding_complete", false);
    }

    static void startOnboarding(Activity home) {
        Intent intent = new Intent(home, OnboardingActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        home.startActivity(intent);
    }

    static boolean isDefaultHomeApp(Context context) {
        Intent homeIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolveInfo = context.getPackageManager()
                .resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
        return resolveInfo != null && context.getPackageName().equals(resolveInfo.activityInfo.packageName);
    }
}
