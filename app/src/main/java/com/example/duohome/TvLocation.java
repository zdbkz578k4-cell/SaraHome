package com.example.duohome;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

/**
 * 4.8.1-tv: where the TV is, so the prayer times and the weather need no chosen city (owner's note).
 * <p>
 * A TV has no GPS, but a Google TV / Android TV usually knows its place from the network (Wi-Fi) location provider.
 * Order: the system's network/fused location (needs ACCESS_COARSE_LOCATION) → the public IP's city (a coarse,
 * city-level guess from ipwho.is, HTTPS, no key, nothing about the user is sent beyond the request itself) → the
 * chosen city in the settings, which stays the last resort and the manual override («موقع الجهاز» off).
 * <p>
 * The fix is kept in the preferences ({@link #PREF_LAT}…) and read through {@link Places}; refreshed at most every
 * {@link #REFRESH_MS}.
 */
final class TvLocation {
    static final String PREF_USE = "tv_device_location";
    static final String PREF_LAT = "tv_fix_lat";
    static final String PREF_LNG = "tv_fix_lng";
    static final String PREF_AT = "tv_fix_at";
    static final String PREF_SOURCE = "tv_fix_source"; // "device" | "ip"
    static final String PREF_TZ = "tv_fix_tz";
    static final long REFRESH_MS = 6L * 60L * 60L * 1000L;
    /** 4.12.1-tv: the device's own fix (Wi-Fi / GPS) is asked again every ten minutes; the IP guess stays at six hours. */
    static final long DEVICE_REFRESH_MS = 10L * 60L * 1000L;
    private static final String IP_URL = "https://ipwho.is/?fields=success,latitude,longitude,timezone";

    private TvLocation() {
    }

    static boolean enabled(SharedPreferences prefs) {
        return prefs.getBoolean(PREF_USE, true);
    }

    static boolean hasFix(SharedPreferences prefs) {
        return enabled(prefs) && prefs.contains(PREF_LAT) && prefs.contains(PREF_LNG);
    }

    static double[] fix(SharedPreferences prefs) {
        return new double[]{Double.longBitsToDouble(prefs.getLong(PREF_LAT, 0L)),
                Double.longBitsToDouble(prefs.getLong(PREF_LNG, 0L))};
    }

    static boolean permitted(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Updates the fix when it is missing or old (or {@code force}), then runs {@code changed} on the main thread if
     * the place moved by more than {@link Places#MOVED_KM}. Safe to call often.
     */
    static void refresh(final Context context, final SharedPreferences prefs, boolean force, final Runnable changed) {
        if (!enabled(prefs)) return;
        long at = prefs.getLong(PREF_AT, 0L);
        final Context app = context.getApplicationContext();
        boolean device = permitted(app);
        long age = System.currentTimeMillis() - at;
        if (!force && hasFix(prefs) && age < (device ? DEVICE_REFRESH_MS : REFRESH_MS)) return;
        Location known = device ? lastKnown(app) : null;
        if (known != null) {
            store(prefs, known.getLatitude(), known.getLongitude(), "device", null, changed);
        }
        if (permitted(app)) {
            requestFresh(app, prefs, changed);
        }
        if (known == null && (force || !hasFix(prefs) || age >= REFRESH_MS)) {
            Net.IO.execute(() -> fromIp(prefs, changed));
        }
    }

    private static Location lastKnown(Context c) {
        try {
            LocationManager lm = c.getSystemService(LocationManager.class);
            if (lm == null) return null;
            Location best = null;
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            return best;
        } catch (SecurityException | IllegalArgumentException e) {
            Net.warn("SaraLocation", "last known", e);
            return null;
        }
    }

    private static void requestFresh(Context c, final SharedPreferences prefs, final Runnable changed) {
        try {
            LocationManager lm = c.getSystemService(LocationManager.class);
            if (lm == null) return;
            String provider = null;
            if (Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                provider = LocationManager.FUSED_PROVIDER;
            } else if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                provider = LocationManager.NETWORK_PROVIDER;
            }
            if (provider == null) return;
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(provider, null, c.getMainExecutor(), l -> {
                    if (l != null) store(prefs, l.getLatitude(), l.getLongitude(), "device", null, changed);
                });
            } else {
                lm.requestSingleUpdate(provider, new android.location.LocationListener() {
                    @Override
                    public void onLocationChanged(Location l) {
                        store(prefs, l.getLatitude(), l.getLongitude(), "device", null, changed);
                    }

                    @Override
                    public void onStatusChanged(String p, int s, android.os.Bundle b) {
                    }

                    @Override
                    public void onProviderEnabled(String p) {
                    }

                    @Override
                    public void onProviderDisabled(String p) {
                    }
                }, Looper.getMainLooper());
            }
        } catch (SecurityException | IllegalArgumentException e) {
            Net.warn("SaraLocation", "fresh fix", e);
        }
    }

    /** Worker thread. A device fix always wins over an IP guess, so the guess is only kept when no device fix is. */
    private static void fromIp(SharedPreferences prefs, Runnable changed) {
        try {
            JSONObject o = new JSONObject(Net.getText(IP_URL, 64 * 1024));
            if (!o.optBoolean("success", false)) return;
            double lat = o.getDouble("latitude");
            double lng = o.getDouble("longitude");
            JSONObject tz = o.optJSONObject("timezone");
            String zone = tz == null ? null : tz.optString("id", null);
            if ("device".equals(prefs.getString(PREF_SOURCE, ""))
                    && System.currentTimeMillis() - prefs.getLong(PREF_AT, 0L) < REFRESH_MS) {
                return;
            }
            new Handler(Looper.getMainLooper()).post(() -> store(prefs, lat, lng, "ip", zone, changed));
        } catch (Exception e) {
            Net.warn("SaraLocation", "ip city", e);
        }
    }

    private static void store(SharedPreferences prefs, double lat, double lng, String source, String zone, Runnable changed) {
        if (Double.isNaN(lat) || Double.isNaN(lng) || (lat == 0 && lng == 0)) return;
        boolean had = hasFix(prefs);
        double[] old = had ? fix(prefs) : null;
        SharedPreferences.Editor e = prefs.edit()
                .putLong(PREF_LAT, Double.doubleToRawLongBits(lat))
                .putLong(PREF_LNG, Double.doubleToRawLongBits(lng))
                .putLong(PREF_AT, System.currentTimeMillis())
                .putString(PREF_SOURCE, source);
        if (zone != null && !zone.isEmpty()) e.putString(PREF_TZ, zone); else e.remove(PREF_TZ);
        e.apply();
        boolean moved = old == null || Places.distanceKm(old[0], old[1], lat, lng) > Places.MOVED_KM;
        if (moved && changed != null) changed.run();
    }
}
