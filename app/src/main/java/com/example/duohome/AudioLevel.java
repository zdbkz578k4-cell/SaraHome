package com.example.duohome;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;

/**
 * 5.2.0-car: how loud the sound plays now, for the home's light wave and the ticks round the dial. It reads the level of
 * the launcher's own player (the Quran and the radio) and, for an outside app, of the whole sound mix when the box
 * allows it. Android lets an app read this only with the «تسجيل الصوت» permission, though nothing is recorded and the
 * microphone is not used. Without the permission, or where the box gives nothing, {@link #level()} says so (below 0) and
 * the wave keeps its own gentle pulse.
 */
final class AudioLevel {
    /** The sound to read: the player's audio session, 0 for the whole mix, or below 0 for none. */
    interface Session {
        int id();
    }

    private static final long RETRY_MS = 4000L;
    /** About two seconds of frames with nothing at all: the box gives no reading for this sound. */
    private static final int SILENT_FRAMES = 48;

    private final Context context;
    private final Session session;
    private final Visualizer.MeasurementPeakRms rms = new Visualizer.MeasurementPeakRms();
    private Visualizer vis;
    private int attached = Integer.MIN_VALUE;
    private long failedAt;
    private float peak = 0.05f;
    private int silent;

    AudioLevel(Context context, Session session) {
        this.context = context.getApplicationContext();
        this.session = session;
    }

    static boolean permitted(Context context) {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** 0..1, measured against the loudest of the last moments; below 0 when there is no reading. */
    float level() {
        int id = session.id();
        if (id < 0) {
            release();
            return -1f;
        }
        if (id != attached || (vis == null && SystemClock.uptimeMillis() - failedAt > RETRY_MS)) {
            release();
            attach(id);
        }
        if (vis == null) return -1f;
        try {
            if (vis.getMeasurementPeakRms(rms) != Visualizer.SUCCESS) return -1f;
        } catch (Throwable t) {
            release();
            failedAt = SystemClock.uptimeMillis();
            attached = id;
            return -1f;
        }
        // Millibels: -9600 is silence, 0 the loudest.
        if (rms.mRms <= -9600) {
            return ++silent > SILENT_FRAMES ? -1f : 0f;
        }
        silent = 0;
        float lin = (float) Math.pow(10.0, rms.mRms / 2000.0);
        peak = Math.max(0.02f, Math.max(lin, peak * 0.996f));
        return Math.min(1f, lin / peak);
    }

    private void attach(int id) {
        attached = id;
        silent = 0;
        if (!permitted(context)) {
            failedAt = SystemClock.uptimeMillis();
            return;
        }
        try {
            Visualizer v = new Visualizer(id);
            v.setEnabled(false);
            v.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED);
            v.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS);
            v.setEnabled(true);
            vis = v;
        } catch (Throwable t) {
            vis = null;
            failedAt = SystemClock.uptimeMillis();
        }
    }

    void release() {
        if (vis != null) {
            try {
                vis.setEnabled(false);
            } catch (Throwable ignored) {
            }
            try {
                vis.release();
            } catch (Throwable ignored) {
            }
            vis = null;
        }
        attached = Integer.MIN_VALUE;
    }
}
