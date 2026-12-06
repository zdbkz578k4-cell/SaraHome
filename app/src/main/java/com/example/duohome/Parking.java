package com.example.duohome;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;

import java.util.Locale;

/**
 * 4.8.6-car: «أين سيارتي؟». Where the car was left: saved by {@link TripService} when the car has stood still after a
 * drive (and refreshed while it stands, in case the box loses power at once), or by hand («احفظ هنا الآن»), with an
 * optional note («الدور B2»). The page shows it as a QR code the phone scans before the driver walks away.
 */
final class Parking {
    private static final String LAT = "park_lat";
    private static final String LNG = "park_lng";
    private static final String AT = "park_at";
    private static final String ACC = "park_acc";
    private static final String NOTE = "park_note";
    private static final String AUTO = "park_auto";

    private Parking() {
    }

    static boolean has(SharedPreferences p) {
        return p.getLong(AT, 0L) > 0L;
    }

    static double lat(SharedPreferences p) {
        return Double.longBitsToDouble(p.getLong(LAT, 0L));
    }

    static double lng(SharedPreferences p) {
        return Double.longBitsToDouble(p.getLong(LNG, 0L));
    }

    static long at(SharedPreferences p) {
        return p.getLong(AT, 0L);
    }

    static float accuracy(SharedPreferences p) {
        return p.getFloat(ACC, 0f);
    }

    static boolean auto(SharedPreferences p) {
        return p.getBoolean(AUTO, true);
    }

    static String note(SharedPreferences p) {
        return p.getString(NOTE, "");
    }

    static void setNote(SharedPreferences p, String note) {
        p.edit().putString(NOTE, note == null ? "" : note.trim()).apply();
    }

    /** Saves a place; a place more than 40 m from the last one starts without the old note. */
    static void save(SharedPreferences p, double lat, double lng, float accuracy, long at, boolean auto) {
        SharedPreferences.Editor e = p.edit();
        if (has(p) && TripStats.distanceKm(lat(p), lng(p), lat, lng) > 0.04) e.putString(NOTE, "");
        e.putLong(LAT, Double.doubleToRawLongBits(lat))
                .putLong(LNG, Double.doubleToRawLongBits(lng))
                .putFloat(ACC, accuracy)
                .putLong(AT, at)
                .putBoolean(AUTO, auto)
                .apply();
    }

    /** The freshest place Android knows (GPS, the network, or what another app asked for). */
    static Location lastKnown(Context context) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        Location best = null;
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (SecurityException | IllegalArgumentException e) {
                // A provider this box does not have.
            }
        }
        return best;
    }

    /** «احفظ هنا الآن»: false when no place is known yet (no fix in the last ten minutes). */
    static boolean saveHere(Context context, SharedPreferences p) {
        Location l = lastKnown(context);
        if (l == null || System.currentTimeMillis() - l.getTime() > 10L * 60_000L) return false;
        save(p, l.getLatitude(), l.getLongitude(), l.hasAccuracy() ? l.getAccuracy() : 0f, System.currentTimeMillis(), false);
        return true;
    }

    /** The link the QR code carries: it opens the place in the phone's maps (Google Maps, or the browser). */
    static String link(SharedPreferences p) {
        return String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", lat(p), lng(p));
    }

    /** Metres from the car to where the box is now, or -1 when unknown (no recent fix). */
    static int metresFromHere(Context context, SharedPreferences p) {
        Location l = lastKnown(context);
        if (l == null || !has(p) || System.currentTimeMillis() - l.getTime() > 5L * 60_000L) return -1;
        return (int) Math.round(TripStats.distanceKm(lat(p), lng(p), l.getLatitude(), l.getLongitude()) * 1000);
    }

    /** Opens the place in the maps on this screen (the pin, to check it or share it). */
    static void openInMaps(Context context, SharedPreferences p) {
        String q = String.format(Locale.US, "%.6f,%.6f", lat(p), lng(p));
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + q + "?q=" + q + "(" + Uri.encode(L10n.t("سيارتي")) + ")"));
        try {
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link(p))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e2) {
                Net.warn("parking maps", e2);
            }
        }
    }
}
