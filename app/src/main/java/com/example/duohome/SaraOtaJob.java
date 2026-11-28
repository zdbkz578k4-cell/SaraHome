package com.example.duohome;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** [agent-tv-features] Daily OTA check for the TV edition (scheduled by TvUpdater.scheduleDaily, unmetered network). */
public class SaraOtaJob extends JobService {
    private volatile Thread worker;

    @Override
    public boolean onStartJob(final JobParameters params) {
        worker = new Thread(() -> {
            try {
                TvUpdater.backgroundCheck(getApplicationContext());
            } finally {
                jobFinished(params, false);
            }
        }, "SaraOtaJob");
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread t = worker;
        if (t != null) t.interrupt();
        return true; // retry later with back-off
    }
}
