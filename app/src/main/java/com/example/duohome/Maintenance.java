package com.example.duohome;

import android.content.SharedPreferences;

import java.util.Calendar;

/**
 * 4.8.6-car: «الصيانة والوثائق». The car's odometer (the GPS adds each drive's distance, the driver corrects it), and
 * what falls due: by distance (the oil, rotating the tyres) or by date (the periodic inspection, the insurance, the
 * registration, the battery). Everything lives in the box's own preferences.
 */
final class Maintenance {
    static final String PREF_ODO = "mt_odo"; // the odometer in metres (a long: no float rounding over years)
    static final String PREF_REMINDED = "mt_reminded_day";

    /** One thing to look after. {@code everyKm > 0}: by distance; otherwise by date, renewed every {@code months}. */
    static final class Item {
        final String id;
        final String name;
        final int everyKm;
        final int months;

        Item(String id, String name, int everyKm, int months) {
            this.id = id;
            this.name = name;
            this.everyKm = everyKm;
            this.months = months;
        }

        boolean byKm() {
            return everyKm > 0;
        }
    }

    static final Item[] ITEMS = {
            new Item("oil", "تغيير الزيت", 5000, 0),
            new Item("inspection", "الفحص الدوري", 0, 12),
            new Item("insurance", "التأمين", 0, 12),
            new Item("registration", "الاستمارة", 0, 36),
            new Item("tyres", "الإطارات (تدوير)", 10000, 0),
            new Item("battery", "البطارية", 0, 6),
    };

    /** How near: a distance item within this, or a date item within this many days, shows as due soon. */
    static final int SOON_KM = 500;
    static final int SOON_DAYS = 30;

    private Maintenance() {
    }

    static double odometerKm(SharedPreferences p) {
        return p.getLong(PREF_ODO, 0L) / 1000.0;
    }

    static void setOdometerKm(SharedPreferences p, double km) {
        p.edit().putLong(PREF_ODO, Math.max(0L, Math.round(km * 1000.0))).apply();
    }

    static synchronized void addKm(SharedPreferences p, double km) {
        if (km <= 0 || km > 2000) return; // a broken fix never adds a trip to Mecca
        p.edit().putLong(PREF_ODO, p.getLong(PREF_ODO, 0L) + Math.round(km * 1000.0)).apply();
    }

    static int everyKm(SharedPreferences p, Item it) {
        return p.getInt("mt_" + it.id + "_every", it.everyKm);
    }

    static void setEveryKm(SharedPreferences p, Item it, int km) {
        p.edit().putInt("mt_" + it.id + "_every", km).apply();
    }

    /** The odometer at the last time (in km), or -1 when never recorded. */
    static double doneAtKm(SharedPreferences p, Item it) {
        long m = p.getLong("mt_" + it.id + "_km", -1L);
        return m < 0 ? -1 : m / 1000.0;
    }

    /** Done now, at the odometer as it reads. */
    static void doneNow(SharedPreferences p, Item it, long now) {
        SharedPreferences.Editor e = p.edit();
        if (it.byKm()) {
            e.putLong("mt_" + it.id + "_km", p.getLong(PREF_ODO, 0L));
        } else {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(now);
            c.add(Calendar.MONTH, it.months);
            e.putLong("mt_" + it.id + "_due", c.getTimeInMillis());
        }
        e.apply();
    }

    /** The date it falls due (ms), or 0 when not set. */
    static long due(SharedPreferences p, Item it) {
        return p.getLong("mt_" + it.id + "_due", 0L);
    }

    static void setDue(SharedPreferences p, Item it, long at) {
        p.edit().putLong("mt_" + it.id + "_due", at).apply();
    }

    static void clear(SharedPreferences p, Item it) {
        p.edit().remove("mt_" + it.id + "_due").remove("mt_" + it.id + "_km").apply();
    }

    static boolean known(SharedPreferences p, Item it) {
        return it.byKm() ? doneAtKm(p, it) >= 0 : due(p, it) > 0;
    }

    /** By distance: the km left (negative once past). */
    static double kmLeft(SharedPreferences p, Item it) {
        return doneAtKm(p, it) + everyKm(p, it) - odometerKm(p);
    }

    /** By date: whole days left (negative once past). */
    static long daysLeft(SharedPreferences p, Item it, long now) {
        return Math.floorDiv(due(p, it) - startOfDay(now), 86_400_000L);
    }

    /** How much of the interval is left, 0..1 (the bar under each item). */
    static float leftFraction(SharedPreferences p, Item it, long now) {
        if (!known(p, it)) return 0f;
        float f = it.byKm() ? (float) (kmLeft(p, it) / Math.max(1, everyKm(p, it)))
                : daysLeft(p, it, now) / (it.months * 30.44f);
        return Math.max(0f, Math.min(1f, f));
    }

    /** Past, or within the «soon» margin. */
    static boolean soon(SharedPreferences p, Item it, long now) {
        if (!known(p, it)) return false;
        return it.byKm() ? kmLeft(p, it) <= SOON_KM : daysLeft(p, it, now) <= SOON_DAYS;
    }

    /** The first item that needs a look today (past or within a week / 300 km), for the quiet reminder; null if none. */
    static Item urgent(SharedPreferences p, long now) {
        Item best = null;
        double bestScore = Double.MAX_VALUE;
        for (Item it : ITEMS) {
            if (!known(p, it)) continue;
            double score = it.byKm() ? kmLeft(p, it) / 300.0 : daysLeft(p, it, now) / 7.0;
            if (score <= 1.0 && score < bestScore) {
                best = it;
                bestScore = score;
            }
        }
        return best;
    }

    static long startOfDay(long at) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(at);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static String dayKey(long at) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(at);
        return c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
    }
}
