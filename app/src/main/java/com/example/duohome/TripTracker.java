package com.example.duohome;

import android.content.SharedPreferences;
import java.util.Calendar;

/**
 * The travel companion's memory of the day: where the day started, whether a journey is on (farther than 50 km from
 * there), how long the driving has gone on without a rest, and how far the road has been. It only hears positions
 * while the home screen shows (Android stops them for a launcher behind Google Maps), so a gap is judged by the
 * distance covered in it: hardly any movement over twenty minutes was a rest, over forty-five an arrival.
 * Kept in the launcher's settings under "trip_" (left out of backups).
 */
final class TripTracker {
    static final int DUA = 1;
    static final int PRAYER = 2;
    static final int REST = 3;
    static final int ARRIVAL = 4;

    interface Moments {
        /** kind is one of the constants above; values give the detail (city, prayer index and time, minutes and km). */
        void moment(int kind, long a, long b, String text);
    }

    /** 4.9.0-car: the rest reminder after this many minutes behind the wheel, on any drive (0: off). */
    static final String PREF_REST_MIN = "rest_after_min";
    static final int[] REST_CHOICES = {0, 60, 90, 120, 180};
    private static final double JOURNEY_KM = 50.0;
    private static final long REST_AFTER_MS = 2L * 3600000L;
    private static final long REST_GAP_MS = 20L * 60000L;
    private static final long ARRIVAL_GAP_MS = 45L * 60000L;
    private static final long PRAYER_AHEAD_MS = 20L * 60000L;

    private final SharedPreferences prefs;
    private final Moments moments;

    TripTracker(SharedPreferences prefs, Moments moments) {
        this.prefs = prefs;
        this.moments = moments;
    }

    boolean journeyOn() {
        return prefs.getBoolean("trip_on", false);
    }

    /** One position: its place, its time, and whether the car moves now (above 15 km/h). */
    void onFix(double lat, double lng, long now, boolean moving, boolean companionOn) {
        SharedPreferences.Editor e = prefs.edit();
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        String day = c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
        if (!day.equals(prefs.getString("trip_day", "")) && !journeyOn()) {
            // A new day starts where the car is (a journey on at midnight carries on).
            e.putString("trip_day", day).putFloat("trip_start_lat", (float) lat).putFloat("trip_start_lng", (float) lng)
                    .putLong("trip_drive_since", 0L).putLong("trip_moving_at", 0L);
        }
        double startLat = prefs.getFloat("trip_start_lat", (float) lat);
        double startLng = prefs.getFloat("trip_start_lng", (float) lng);
        long lastAt = prefs.getLong("trip_last_at", 0L);
        double lastLat = prefs.getFloat("trip_last_lat", (float) lat);
        double lastLng = prefs.getFloat("trip_last_lng", (float) lng);
        long driveSince = prefs.getLong("trip_drive_since", 0L);
        long movingAt = prefs.getLong("trip_moving_at", 0L);
        boolean on = journeyOn();
        double km = prefs.getFloat("trip_km", 0f);

        if (lastAt > 0L && now > lastAt) {
            double step = Places.distanceKm(lastLat, lastLng, lat, lng);
            long gap = now - lastAt;
            if (on) km += step;
            boolean stoodStill = step < 2.0;
            if (gap >= REST_GAP_MS && stoodStill) {
                // Nobody drove in the gap: a rest; a long one in a journey is the arrival.
                driveSince = 0L;
                if (on && gap >= ARRIVAL_GAP_MS) {
                    arrive(e, lastAt, km, lat, lng, companionOn);
                    on = false;
                    km = 0;
                    movingAt = 0L;
                }
            } else if (gap >= REST_GAP_MS && driveSince == 0L) {
                driveSince = lastAt; // it drove through the gap
            }
        }
        if (moving) {
            if (driveSince == 0L) driveSince = now;
            movingAt = now;
        } else if (movingAt > 0L) {
            long still = now - movingAt;
            if (still >= REST_GAP_MS) driveSince = 0L;
            if (on && still >= ARRIVAL_GAP_MS) {
                arrive(e, movingAt, km, lat, lng, companionOn);
                on = false;
                km = 0;
                movingAt = 0L;
            }
        }
        e.putLong("trip_last_at", now).putFloat("trip_last_lat", (float) lat).putFloat("trip_last_lng", (float) lng)
                .putLong("trip_drive_since", driveSince).putLong("trip_moving_at", movingAt);

        double fromStart = Places.distanceKm(startLat, startLng, lat, lng);
        if (!on && fromStart > JOURNEY_KM && moving) {
            on = true;
            km = fromStart;
            e.putBoolean("trip_on", true).putLong("trip_from", driveSince > 0L ? driveSince : now).putLong("trip_rest_shown", 0L);
            if (companionOn) moments.moment(DUA, 0L, 0L, "");
        }
        e.putFloat("trip_km", (float) km);
        e.apply();

        // 4.9.0-car: on any drive, not only a journey. Two hours (by default) behind the wheel without a rest: one
        // reminder, then another an hour later if it goes on («ذكّرني بعد ٣٠ دقيقة» brings it closer).
        long restAfter = prefs.getInt(PREF_REST_MIN, (int) (REST_AFTER_MS / 60000L)) * 60000L;
        if (restAfter > 0L && driveSince > 0L && now - driveSince >= restAfter
                && now - prefs.getLong("trip_rest_shown", 0L) >= 3600000L) {
            prefs.edit().putLong("trip_rest_shown", now).apply();
            moments.moment(REST, (now - driveSince) / 60000L, 0L, "");
        }
        if (!on || !companionOn) return;
        // Twenty minutes before each prayer on the road.
        long[] next = Prayers.next(prefs, now);
        long left = next[1] - now;
        String key = day + "_" + next[0];
        if (left > 0L && left <= PRAYER_AHEAD_MS && !key.equals(prefs.getString("trip_prayer_shown", ""))) {
            prefs.edit().putString("trip_prayer_shown", key).apply();
            moments.moment(PRAYER, next[0], next[1], "");
        }
    }

    /** The reminder comes again in half an hour. */
    void restLater() {
        prefs.edit().putLong("trip_rest_shown", System.currentTimeMillis() - 30L * 60000L).apply();
    }

    private void arrive(SharedPreferences.Editor e, long stoppedAt, double km, double lat, double lng, boolean companionOn) {
        long from = prefs.getLong("trip_from", stoppedAt);
        e.putBoolean("trip_on", false).putFloat("trip_km", 0f).putLong("trip_drive_since", 0L)
                .putFloat("trip_start_lat", (float) lat).putFloat("trip_start_lng", (float) lng);
        if (companionOn) moments.moment(ARRIVAL, Math.max(0L, (stoppedAt - from) / 60000L), Math.round(km), "");
    }
}
