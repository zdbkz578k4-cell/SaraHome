package com.example.duohome;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 4.8.6-car: the trip, followed while the car drives even when the maps app is in front of the home (the home's own
 * GPS listener stops then). Started by the home when the car starts moving or the board opens; it stops itself once
 * the car has stood still for three minutes, saving the place for «أين سيارتي؟» on the way.
 *
 * A location foreground service with a quiet notification: Android shows that the GPS is in use, as it must.
 */
public final class TripService extends Service implements LocationListener {
    static final String PREF_ON = "trip_on";
    static final String PREF_STATS = "trip_stats";
    static final String PREF_SPEED_ALERT = "speed_alert"; // km/h, 0 = off
    private static final String CHANNEL = "trip";
    private static final int NOTIFICATION_ID = 4712;
    private static final long PARK_AFTER_MS = 3L * 60_000L;

    interface Listener {
        void tripChanged();
    }

    private static TripService running;
    private static final List<Listener> listeners = new ArrayList<>();
    /** The figures, shared with the board; loaded from the prefs when the service is not running. */
    private static TripStats stats;

    private SharedPreferences prefs;
    private long savedAt;
    private boolean parkedSaved;
    private boolean alerted;
    private Location last;
    private double odoPending;
    private ToneGenerator tone;

    static boolean enabled(SharedPreferences p) {
        return p.getBoolean(PREF_ON, true);
    }

    static boolean permitted(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Starts the service from the home (in front): the only moment Android allows a location service to start. */
    static void start(Context context) {
        SharedPreferences p = context.getSharedPreferences("duo_home", 0);
        if (running != null || !enabled(p) || !permitted(context)) return;
        try {
            context.getApplicationContext().startForegroundService(new Intent(context.getApplicationContext(), TripService.class));
        } catch (Exception e) {
            Net.warn("trip service start", e);
        }
    }

    static boolean running() {
        return running != null;
    }

    static synchronized TripStats stats(Context context) {
        if (stats == null) {
            stats = new TripStats();
            stats.load(context.getSharedPreferences("duo_home", 0).getString(PREF_STATS, ""));
        }
        return stats;
    }

    static void listen(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    static void unlisten(Listener l) {
        listeners.remove(l);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        prefs = getSharedPreferences("duo_home", 0);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            Notification n = build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (Exception e) {
            Net.warn("trip service foreground", e);
            finish();
            return START_NOT_STICKY;
        }
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        try {
            if (lm == null || !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                finish();
                return START_NOT_STICKY;
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException e) {
            Net.warn("trip service gps", e);
            finish();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onLocationChanged(Location l) {
        TripStats s = stats(this);
        long now = System.currentTimeMillis();
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        String day = c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
        String month = c.get(Calendar.YEAR) + "-" + c.get(Calendar.MONTH);
        s.weekNow = weekKey(now);
        s.alertKmh = prefs.getInt(PREF_SPEED_ALERT, 0);
        s.onFix(l.getLatitude(), l.getLongitude(), now, l.hasSpeed() ? l.getSpeed() * 3.6f : -1f,
                l.hasAccuracy() ? l.getAccuracy() : 0f, day, month);
        last = l;
        odoPending += s.lastFixKm;
        speedAlert(s.nowKmh);

        long still = s.stillFor(now);
        if (still >= TripStats.STOP_AFTER_MS && !parkedSaved) {
            // Standing a minute: the place is kept already, in case the box loses power with the engine.
            Parking.save(prefs, l.getLatitude(), l.getLongitude(), l.hasAccuracy() ? l.getAccuracy() : 0f, now, true);
            parkedSaved = true;
        } else if (still == 0L) {
            parkedSaved = false;
        }
        if (now - savedAt > 15_000L) persist();
        for (Listener x : new ArrayList<>(listeners)) x.tripChanged();
        if (still >= PARK_AFTER_MS) finish(); // parked: the GPS rests until the next drive
    }

    /** 4.9.0-car: the calendar week of a time, weeks starting on Sunday. */
    static String weekKey(long at) {
        Calendar c = Calendar.getInstance();
        c.setFirstDayOfWeek(Calendar.SUNDAY);
        c.setMinimalDaysInFirstWeek(1);
        c.setTimeInMillis(at);
        return c.getWeekYear() + "-W" + c.get(Calendar.WEEK_OF_YEAR);
    }

    /** One short beep when the speed passes the chosen limit; again only after dropping 5 km/h under it. */
    private void speedAlert(float kmh) {
        int limit = prefs.getInt(PREF_SPEED_ALERT, 0);
        if (limit <= 0) return;
        if (!alerted && kmh > limit + 1) {
            alerted = true;
            try {
                if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70);
                tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 250);
            } catch (Exception e) {
                Net.warn("speed alert", e);
            }
        } else if (alerted && kmh < limit - 5) {
            alerted = false;
        }
    }

    static boolean overLimit(SharedPreferences p, float kmh) {
        int limit = p.getInt(PREF_SPEED_ALERT, 0);
        return limit > 0 && kmh > limit + 1;
    }

    private void persist() {
        savedAt = System.currentTimeMillis();
        prefs.edit().putString(PREF_STATS, stats(this).save()).apply();
        if (odoPending > 0) {
            Maintenance.addKm(prefs, odoPending); // 4.8.6-car: the car's odometer, for «الصيانة والوثائق»
            odoPending = 0;
        }
    }

    private void finish() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) lm.removeUpdates(this);
        } catch (Exception ignored) {
            // Nothing was registered.
        }
        if (prefs != null && stats != null) persist();
        if (running == this) running = null;
        try {
            stopForeground(Service.STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
            // Never reached the foreground.
        }
        stopSelf();
        for (Listener x : new ArrayList<>(listeners)) x.tripChanged();
    }

    @Override
    public void onDestroy() {
        if (running == this) finish();
        if (tone != null) tone.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification build() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, L10n.t("لوحة الرحلة"), NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent content = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(L10n.t("لوحة الرحلة"))
                .setContentText(L10n.t("تُحسب الرحلة ويُحفظ مكان الوقوف"))
                .setContentIntent(content)
                .setOngoing(true)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .build();
    }

    // Older Android versions call these; they were abstract before Android 11.
    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onProviderEnabled(String provider) { }
    @Override public void onProviderDisabled(String provider) { }
}
