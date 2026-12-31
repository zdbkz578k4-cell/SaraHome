package com.example.duohome;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;

/**
 * 4.12.1-tv: «الدوك الذكي».
 * <ul>
 *   <li>«تابع»: the app opened last comes first in the dock for six hours, and leads the hero when no match is near (HeroPick).</li>
 *   <li>The apps opened most at this time of day (morning, afternoon, evening, night) come next — only when the
 *       owner has not set an order by hand («نقل التطبيق»), which always wins.</li>
 *   <li>«جديد» or «محدّث» on an app installed or updated in the last three days.</li>
 * </ul>
 * Everything stays on the TV: a count per app and time of day in the preferences, nothing is sent anywhere.
 */
final class SmartDock {
    static final String PREF_ON = "tv_smart_dock";
    private static final String PREF_USAGE = "tv_app_usage";
    private static final String PREF_LAST_AT = "tv_last_launch_at";
    private static final String PREF_RECENT = "tv_recent_apps";
    static final long CONTINUE_MS = 6L * 60L * 60L * 1000L;
    static final long FRESH_MS = 3L * 24L * 60L * 60L * 1000L;

    private SmartDock() {
    }

    static boolean on(SharedPreferences prefs) {
        return prefs.getBoolean(PREF_ON, true);
    }

    /** 0 morning (5–12), 1 afternoon (12–17), 2 evening (17–22), 3 night (22–5). */
    static int part(long at) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(at);
        int h = c.get(Calendar.HOUR_OF_DAY);
        if (h >= 5 && h < 12) return 0;
        if (h >= 12 && h < 17) return 1;
        if (h >= 17 && h < 22) return 2;
        return 3;
    }

    /** Called when an app is opened from Sara Home. */
    static void record(SharedPreferences prefs, String key, long at) {
        if (key == null || key.isEmpty()) return;
        HashMap<String, int[]> usage = load(prefs);
        int[] counts = usage.get(key);
        if (counts == null) {
            counts = new int[4];
            usage.put(key, counts);
        }
        counts[part(at)]++;
        // Old habits fade: past 200 opens in one part of the day, every count is halved.
        if (counts[part(at)] > 200) {
            for (int[] c : usage.values()) for (int i = 0; i < 4; i++) c[i] /= 2;
        }
        prefs.edit().putString(PREF_USAGE, save(usage)).putLong(PREF_LAST_AT, at).apply();
    }

    /** The app to continue with, or null when the last one was opened more than six hours ago. */
    static String continueKey(SharedPreferences prefs, long now) {
        if (now - prefs.getLong(PREF_LAST_AT, 0L) > CONTINUE_MS) return null;
        String recent = prefs.getString(PREF_RECENT, "");
        int bar = recent.indexOf('|');
        String first = bar < 0 ? recent : recent.substring(0, bar);
        return first.isEmpty() ? null : first;
    }

    /** When the last app was opened from Sara Home (0: never). */
    static long lastAt(SharedPreferences prefs) {
        return prefs.getLong(PREF_LAST_AT, 0L);
    }

    /** 4.18.0-tv: the app opened most at this time of day, or null when none was opened in it yet. */
    static HomeActivity.AppEntry favourite(SharedPreferences prefs, List<HomeActivity.AppEntry> apps, long now) {
        HashMap<String, int[]> usage = load(prefs);
        int p = part(now);
        HomeActivity.AppEntry best = null;
        int most = 0;
        for (HomeActivity.AppEntry e : apps) {
            int n = count(usage, e, p);
            if (n > most) {
                most = n;
                best = e;
            }
        }
        return best;
    }

    /** Installed or updated in the last three days (the stamp is the app's file time). */
    static boolean fresh(HomeActivity.AppEntry entry, long now) {
        return entry != null && entry.stamp > 0 && now - entry.stamp < FRESH_MS && entry.stamp <= now + 60000L;
    }

    /**
     * The dock's order: the app to continue first; then, if {@code byUsage}, the apps opened most at this time of
     * day, the others keeping their order.
     */
    static List<HomeActivity.AppEntry> order(SharedPreferences prefs, List<HomeActivity.AppEntry> apps, long now, boolean byUsage) {
        ArrayList<HomeActivity.AppEntry> out = new ArrayList<>(apps);
        if (byUsage) {
            final HashMap<String, int[]> usage = load(prefs);
            final int p = part(now);
            final HashMap<HomeActivity.AppEntry, Integer> place = new HashMap<>();
            for (int i = 0; i < out.size(); i++) place.put(out.get(i), i);
            java.util.Collections.sort(out, (a, b) -> {
                int ca = count(usage, a, p);
                int cb = count(usage, b, p);
                if (ca != cb) return Integer.compare(cb, ca);
                return Integer.compare(place.get(a), place.get(b));
            });
        }
        String go = continueKey(prefs, now);
        if (go != null) {
            for (int i = 0; i < out.size(); i++) {
                HomeActivity.AppEntry e = out.get(i);
                if (go.equals(e.key) || go.equals(e.pkg)) {
                    out.remove(i);
                    out.add(0, e);
                    break;
                }
            }
        }
        return out;
    }

    private static int count(HashMap<String, int[]> usage, HomeActivity.AppEntry e, int part) {
        int[] c = usage.get(e.key);
        if (c == null) c = usage.get(e.pkg);
        return c == null ? 0 : c[part];
    }

    private static HashMap<String, int[]> load(SharedPreferences prefs) {
        HashMap<String, int[]> map = new HashMap<>();
        for (String row : prefs.getString(PREF_USAGE, "").split("\n")) {
            int eq = row.lastIndexOf('=');
            if (eq <= 0) continue;
            String[] f = row.substring(eq + 1).split(",");
            if (f.length != 4) continue;
            try {
                int[] c = new int[4];
                for (int i = 0; i < 4; i++) c[i] = Integer.parseInt(f[i]);
                map.put(row.substring(0, eq), c);
            } catch (NumberFormatException ignored) {
            }
        }
        return map;
    }

    private static String save(HashMap<String, int[]> usage) {
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, int[]> e : usage.entrySet()) {
            int[] c = e.getValue();
            if (c[0] + c[1] + c[2] + c[3] == 0) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getKey()).append('=').append(c[0]).append(',').append(c[1]).append(',').append(c[2]).append(',').append(c[3]);
        }
        return sb.toString();
    }
}
