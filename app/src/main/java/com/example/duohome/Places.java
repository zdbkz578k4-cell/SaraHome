package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.TimeZone;

/**
 * Where things are worked out for, in the TV edition. 4.8.1-tv: the device's own place first ({@link TvLocation}:
 * network location, else the IP's city), so no city has to be chosen; the chosen city (Riyadh by default) is the
 * fallback, and the only place when «موقع الجهاز» is turned off in the settings. The car's «إلى أين؟» stays in the
 * car project.
 * <p>
 * The two GPS preference keys are kept as names only, so a backup made by the car edition restores cleanly and
 * the city choice can still turn them off; they are never read as "on" here.
 */
final class Places {
    static final String GPS = "gps";
    static final String PREF_WEATHER_GPS = "weather_gps";
    static final String PREF_PRAYER_GPS = "prayer_gps";
    /** Moved this far (km) since the weather was fetched: fetch it again for the new place. */
    static final double MOVED_KM = 2.0;

    private Places() {
    }

    /** The chosen city. An old "use my location" choice (from a car backup) falls back to Riyadh. */
    static PrayerTimes.City city(SharedPreferences prefs) {
        String id = prefs.getString("prayer_city", "riyadh");
        return PrayerTimes.city(GPS.equals(id) ? "riyadh" : id);
    }

    /** The device's place is known and in use (4.8.1-tv). */
    static boolean hasFix(SharedPreferences prefs) {
        return TvLocation.hasFix(prefs);
    }

    /** The prayer times' place: the device's, else the chosen city's. */
    static double[] latLng(SharedPreferences prefs) {
        if (hasFix(prefs)) return TvLocation.fix(prefs);
        PrayerTimes.City city = city(prefs);
        return new double[]{city.lat, city.lng};
    }

    /** The listed city nearest the device (within 60 km), for names, the method and the time zone; null if none. */
    static PrayerTimes.City fixCity(SharedPreferences prefs) {
        if (!hasFix(prefs)) return null;
        double[] f = TvLocation.fix(prefs);
        return nearestCity(f[0], f[1], 60);
    }

    /** The weather's, the alerts' and the Qibla's place: on TV the same city. */
    static double[] here(SharedPreferences prefs) {
        return latLng(prefs);
    }

    /** The chosen city's own time zone (tv-audit added non-Saudi cities). */
    static TimeZone zone(SharedPreferences prefs) {
        if (hasFix(prefs)) {
            String tz = prefs.getString(TvLocation.PREF_TZ, null);
            if (tz != null) return TimeZone.getTimeZone(tz);
            PrayerTimes.City near = fixCity(prefs);
            return near != null ? TimeZone.getTimeZone(near.zone) : TimeZone.getDefault();
        }
        return TimeZone.getTimeZone(city(prefs).zone);
    }

    /** The prayer times' place, by name. */
    static String name(Context context, SharedPreferences prefs) {
        if (hasFix(prefs)) {
            PrayerTimes.City near = fixCity(prefs);
            return near != null ? near.name : Lang.t("موقع الجهاز");
        }
        return city(prefs).name;
    }

    /** The name of the place the weather is for. */
    static String hereName(Context context, SharedPreferences prefs) {
        return name(context, prefs);
    }

    static PrayerTimes.City nearestCity(double lat, double lng, double withinKm) {
        PrayerTimes.City best = null;
        double bestKm = withinKm;
        for (PrayerTimes.City city : PrayerTimes.CITIES) {
            double km = distanceKm(lat, lng, city.lat, city.lng);
            if (km <= bestKm) {
                best = city;
                bestKm = km;
            }
        }
        return best;
    }

    static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = p2 - p1;
        double dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /** The country for the prayer method: the nearest listed city's (within 400 km of the device), else the chosen city's. */
    static String country(SharedPreferences prefs) {
        if (hasFix(prefs)) {
            double[] f = TvLocation.fix(prefs);
            PrayerTimes.City near = nearestCity(f[0], f[1], 400);
            if (near != null) return near.country;
        }
        return city(prefs).country;
    }
}
