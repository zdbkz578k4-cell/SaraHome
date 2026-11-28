package com.example.duohome;

import android.app.job.JobParameters;
import android.app.job.JobService;

/**
 * The daily update check (OtaUpdater.schedule: once a day, unmetered network, persisted across reboots).
 * It only checks, downloads and verifies; installing waits for the home screen and a standing car.
 */
public final class OtaJobService extends JobService {
    private volatile Thread worker;

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (!OtaUpdater.prefs(this).getBoolean(OtaUpdater.PREF_AUTO, false)) return false;
        worker = new Thread(() -> {
            OtaUpdater.backgroundCheck(getApplicationContext(), true);
            jobFinished(params, false);
        }, "OtaJob");
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread t = worker;
        if (t != null) t.interrupt();
        return true;   // try again later
    }
}
