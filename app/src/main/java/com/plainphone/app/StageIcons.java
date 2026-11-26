package com.plainphone.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Installed apps' own icons, loaded off the main thread and kept for the life of the process. */
final class StageIcons {

    private static final Map<String, Drawable> cache = new HashMap<>();
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private StageIcons() {}

    /** Put {@code packageName}'s icon into {@code view}, now or as soon as it has loaded. */
    static void into(ImageView view, String packageName) {
        view.setTag(packageName);
        Drawable known = cache.get(packageName);
        if (known != null) {
            view.setImageDrawable(known);
            return;
        }
        Context app = view.getContext().getApplicationContext();
        worker.execute(() -> {
            Drawable loaded;
            try {
                loaded = app.getPackageManager().getApplicationIcon(packageName);
            } catch (PackageManager.NameNotFoundException e) {
                return;
            }
            main.post(() -> {
                cache.put(packageName, loaded);
                if (packageName.equals(view.getTag())) view.setImageDrawable(loaded);
            });
        });
    }

    /** An updated app may have a new icon. */
    static void forget() {
        cache.clear();
    }
}
