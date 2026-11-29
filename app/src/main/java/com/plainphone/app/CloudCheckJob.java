package com.plainphone.app;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * The periodic background check: every account and watched site, once, with notifications for
 * what changed. (Named apart from the app's own {@code JobService}.)
 */
public class CloudCheckJob extends JobService {

    private volatile Thread worker;

    @Override
    public boolean onStartJob(JobParameters params) {
        Context app = getApplicationContext();
        if (!CloudAlerts.on(app)) return false;
        worker = new Thread(() -> {
            run(app);
            if (!Thread.currentThread().isInterrupted()) jobFinished(params, false);
        }, "cloud-check");
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread t = worker;
        if (t != null) t.interrupt();
        return false;   // the next period tries again
    }

    private static void run(Context app) {
        List<CloudEvent> changed = new ArrayList<>(CloudMonitors.checkAll(app));
        for (DevAccount a : DevAccount.all(app)) {
            if (Thread.currentThread().isInterrupted()) return;
            CloudService service = CloudService.of(a.kind);
            String token = a.token(app);
            if (service == null || token == null) continue;
            try {
                CloudHistory.Changes c =
                        CloudHistory.record(app, a.id, a.kind, service.report(app, a, token));
                changed.addAll(c.started);
            } catch (Exception ignored) {
                // Not read this time; its open problems stay as they were.
            }
        }
        CloudAlerts.post(app, changed);
    }
}
