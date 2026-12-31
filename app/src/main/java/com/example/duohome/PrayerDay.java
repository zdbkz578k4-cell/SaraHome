package com.example.duohome;

/**
 * 4.18.0-tv: the prayer card's day: which prayer's time it is now, and the names of Friday and Ramadan. Pure, so the
 * build's tests cover it. The idea of the three states (now, next, past) and the day's names is from Afnon
 * (MIT, github.com/egyjs/afnon-android-tv-launcher); the code here is our own.
 */
final class PrayerDay {
    private PrayerDay() {
    }

    /**
     * The prayer whose time it is, from today's {@code times} (PrayerTimes' order): Isha until Fajr, and none (-1)
     * between sunrise and Dhuhr, when Fajr's time has ended.
     */
    static int current(long[] times, long now) {
        if (now < times[PrayerTimes.FAJR]) return PrayerTimes.ISHA;
        int at = PrayerTimes.FAJR;
        for (int i = 1; i < times.length; i++) if (times[i] <= now) at = i;
        return at == PrayerTimes.SUNRISE ? -1 : at;
    }

    /** Dhuhr on a Friday is «الجمعة»; Maghrib in Ramadan is «الإفطار»; null: the prayer's own name. */
    static String special(int prayer, boolean friday, boolean ramadan) {
        if (prayer == PrayerTimes.DHUHR && friday) return Lang.EN ? "Jumuah" : "الجمعة";
        if (prayer == PrayerTimes.MAGHRIB && ramadan) return Lang.EN ? "Iftar" : "الإفطار";
        return null;
    }

    static boolean friday(long at, java.util.TimeZone zone) {
        java.util.Calendar c = java.util.Calendar.getInstance(zone);
        c.setTimeInMillis(at);
        return c.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.FRIDAY;
    }
}
