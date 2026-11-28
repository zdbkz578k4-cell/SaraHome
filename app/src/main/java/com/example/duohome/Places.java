package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.TimeZone;

/**
 * Where things are worked out for, in the TV edition: one chosen city (Riyadh by default) for the prayer times,
 * the weather, the alerts and the Qibla. A TV has no GPS and the TV edition asks for no location permission; the
 * car edition's GPS following (and its «إلى أين؟») stayed in the car project.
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

    /** The prayer times' place. */
    static double[] latLng(SharedPreferences prefs) {
        PrayerTimes.City city = city(prefs);
        return new double[]{city.lat, city.lng};
    }

    /** The weather's, the alerts' and the Qibla's place: on TV the same city. */
    static double[] here(SharedPreferences prefs) {
        return latLng(prefs);
    }

    /** The listed cities are Saudi: their prayer times are in Riyadh's time zone. */
    static TimeZone zone(SharedPreferences prefs) {
        return TimeZone.getTimeZone("Asia/Riyadh");
    }

    /** The prayer times' place, by name. */
    static String name(Context context, SharedPreferences prefs) {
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

    /** The country for the prayer method: the listed cities are all in Saudi Arabia. */
    static String country(SharedPreferences prefs) {
        return "SA";
    }
}
