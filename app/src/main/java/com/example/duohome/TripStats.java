package com.example.duohome;

/**
 * 4.8.6-car: «لوحة الرحلة». Distance, driving time, average and top speed, and stops, for the current trip, today
 * and this month, from GPS fixes. Pure Java (no Android), so its rules are tested off the device.
 *
 * Rules: a fix less precise than 50 m adds no distance; a jump faster than 250 km/h between two fixes is a GPS
 * error, not a drive; the car "moves" above 3 km/h. A stop is a standstill of a minute or more inside a trip; a
 * standstill of 30 minutes ends the trip, and the next movement starts a new one.
 */
final class TripStats {
    static final float MOVING_KMH = 3f;
    static final long STOP_AFTER_MS = 60_000L;
    static final long TRIP_GAP_MS = 30L * 60_000L;
    private static final float MAX_PLAUSIBLE_KMH = 250f;
    private static final float MAX_ACCURACY_M = 50f;

    static final class Period {
        double km;
        long movingMs;
        float maxKmh;
        int stops;
        long stoppedMs;
        long startedAt;
        /** 4.9.0-car: sudden braking (a drop of more than 11 km/h in a second, from above 30), time above the alert, the longest trip. */
        int brakes;
        long overMs;
        double longestKm;

        float averageKmh() {
            return movingMs < 60_000L ? 0f : (float) (km / (movingMs / 3_600_000.0));
        }

        void clear(long now) {
            km = 0;
            movingMs = 0;
            maxKmh = 0;
            stops = 0;
            stoppedMs = 0;
            startedAt = now;
            brakes = 0;
            overMs = 0;
            longestKm = 0;
        }

        void copy(Period o) {
            km = o.km;
            movingMs = o.movingMs;
            maxKmh = o.maxKmh;
            stops = o.stops;
            stoppedMs = o.stoppedMs;
            startedAt = o.startedAt;
            brakes = o.brakes;
            overMs = o.overMs;
            longestKm = o.longestKm;
        }

        /** 4.9.0-car: a calm-driving score out of 100: sudden braking per 100 km and minutes above the alert take from it. */
        int score() {
            if (km < 1) return -1;
            double per100 = brakes / km * 100.0;
            double over = overMs / 60_000.0;
            return (int) Math.round(Math.max(0, 100 - Math.min(45, per100 * 8) - Math.min(45, over * 1.5)));
        }

        String save() {
            return km + "," + movingMs + "," + maxKmh + "," + stops + "," + stoppedMs + "," + startedAt + "," + brakes + ","
                    + overMs + "," + longestKm;
        }

        void load(String s) {
            if (s == null || s.isEmpty()) return;
            try {
                String[] p = s.split(",");
                km = Double.parseDouble(p[0]);
                movingMs = Long.parseLong(p[1]);
                maxKmh = Float.parseFloat(p[2]);
                stops = Integer.parseInt(p[3]);
                stoppedMs = Long.parseLong(p[4]);
                startedAt = Long.parseLong(p[5]);
                if (p.length >= 9) {
                    brakes = Integer.parseInt(p[6]);
                    overMs = Long.parseLong(p[7]);
                    longestKm = Double.parseDouble(p[8]);
                }
            } catch (Exception e) {
                clear(0L);
            }
        }
    }

    final Period trip = new Period();
    final Period day = new Period();
    final Period month = new Period();
    final Period week = new Period();
    final Period lastWeek = new Period();
    String weekKey = "";
    /** Set by the caller before each fix: the calendar week of the fix, and the speed alert (0: off). */
    String weekNow = "";
    float alertKmh;
    private float prevKmh;
    private long prevAt;
    String dayKey = "";
    String monthKey = "";

    private double lastLat;
    private double lastLng;
    private long lastAt;
    private long lastMoveAt;
    private long stillSince;
    private boolean stopCounted;
    /** The speed of the last fix (km/h), for the board's big number. */
    float nowKmh;
    /** The distance the last fix added (0 when it added none): the car's odometer adds it up (Maintenance). */
    double lastFixKm;

    /**
     * One GPS fix. {@code kmh} is the fix's own speed when it has one (else &lt; 0: worked out from the distance);
     * {@code dayKey}/{@code monthKey} name the calendar day and month of {@code at} (the caller's time zone).
     */
    void onFix(double lat, double lng, long at, float kmh, float accuracyM, String dayKey, String monthKey) {
        lastFixKm = 0;
        if (!dayKey.equals(this.dayKey)) {
            this.dayKey = dayKey;
            day.clear(at);
        }
        if (!monthKey.equals(this.monthKey)) {
            this.monthKey = monthKey;
            month.clear(at);
        }
        if (!weekNow.isEmpty() && !weekNow.equals(weekKey)) {
            if (!weekKey.isEmpty()) lastWeek.copy(week);
            weekKey = weekNow;
            week.clear(at);
        }
        if (lastAt == 0L || at <= lastAt) {
            remember(lat, lng, at);
            nowKmh = Math.max(0f, kmh);
            return;
        }
        long dt = at - lastAt;
        double km = distanceKm(lastLat, lastLng, lat, lng);
        float derived = (float) (km / (dt / 3_600_000.0));
        float speed = kmh >= 0f ? kmh : derived;
        if (derived > MAX_PLAUSIBLE_KMH) {
            // A jump: keep the new place, count nothing between.
            remember(lat, lng, at);
            nowKmh = 0f;
            return;
        }
        nowKmh = speed;
        boolean braked = prevAt != 0L && at - prevAt <= 3_000L && prevKmh > 30f
                && (prevKmh - speed) / ((at - prevAt) / 1000f) > 11f;
        prevKmh = speed;
        prevAt = at;
        boolean moving = speed > MOVING_KMH;
        if (moving) {
            if (lastMoveAt == 0L || at - lastMoveAt >= TRIP_GAP_MS) trip.clear(at); // a new trip after a long stand
            if (stillSince != 0L && stopCounted) {
                long stood = at - stillSince;
                trip.stoppedMs += stood;
                day.stoppedMs += stood;
                month.stoppedMs += stood;
                week.stoppedMs += stood;
            }
            stillSince = 0L;
            stopCounted = false;
            lastMoveAt = at;
            boolean precise = accuracyM <= MAX_ACCURACY_M;
            long moveMs = Math.min(dt, 10_000L); // a gap in the fixes is not counted as driving time
            if (precise) lastFixKm = km;
            for (Period p : new Period[]{trip, day, month, week}) {
                if (precise) p.km += km;
                p.movingMs += moveMs;
                if (speed > p.maxKmh) p.maxKmh = speed;
                if (alertKmh > 0f && speed > alertKmh + 1f) p.overMs += moveMs;
                if (p != trip && trip.km > p.longestKm) p.longestKm = trip.km;
            }
        }
        if (braked) {
            for (Period p : new Period[]{trip, day, month, week}) p.brakes++;
        }
        if (!moving) {
            if (stillSince == 0L) stillSince = at;
            if (!stopCounted && lastMoveAt != 0L && at - stillSince >= STOP_AFTER_MS && at - lastMoveAt < TRIP_GAP_MS) {
                stopCounted = true;
                trip.stops++;
                day.stops++;
                month.stops++;
                week.stops++;
            }
        }
        remember(lat, lng, at);
    }

    private void remember(double lat, double lng, long at) {
        lastLat = lat;
        lastLng = lng;
        lastAt = at;
    }

    /** The car has stood still for {@code ms} (0 while it moves). */
    long stillFor(long now) {
        return stillSince == 0L ? 0L : Math.max(0L, now - stillSince);
    }

    boolean tripOver(long now) {
        return lastMoveAt == 0L || now - lastMoveAt >= TRIP_GAP_MS;
    }

    static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371.0088;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * r * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    String save() {
        return trip.save() + ";" + day.save() + ";" + month.save() + ";" + dayKey + ";" + monthKey + ";"
                + lastMoveAt + ";" + lastLat + ";" + lastLng + ";" + lastAt + ";" + week.save() + ";" + lastWeek.save() + ";" + weekKey;
    }

    void load(String s) {
        if (s == null || s.isEmpty()) return;
        String[] p = s.split(";", -1);
        if (p.length < 9) return;
        trip.load(p[0]);
        day.load(p[1]);
        month.load(p[2]);
        dayKey = p[3];
        monthKey = p[4];
        try {
            lastMoveAt = Long.parseLong(p[5]);
            lastLat = Double.parseDouble(p[6]);
            lastLng = Double.parseDouble(p[7]);
            lastAt = Long.parseLong(p[8]);
        } catch (Exception e) {
            lastAt = 0L;
        }
        if (p.length >= 12) {
            week.load(p[9]);
            lastWeek.load(p[10]);
            weekKey = p[11];
        }
    }
}
