package com.example.duohome;

import android.content.SharedPreferences;

/** The home's two looks: light by day, deep sea blue by night; and what chooses between them. */
final class CarBackdrops {
    static final String PREF_DAY_NIGHT_MODE = "tv_day_night_mode"; // auto | day | night
    /** What the quick menu's tile asked for, and the day or the night it was asked in (CarDeck.stretch). */
    static final String PREF_DAY_NIGHT_TAPPED = "tv_day_night_tapped";

    static final Theme DAY = new Theme(true, 0xFFF3F6FA, 0xFFEEF2F7, 0xFFE9EEF4, 0xFFE6ECF3);
    static final Theme NIGHT = new Theme(false, 0xFF0B3B5C, 0xFF0C4A6E, 0xFF0D5E7E, 0xFF0E7490);

    private CarBackdrops() {
    }

    /** Light by day, sea blue by night (or as the settings fix it). */
    static Theme now(SharedPreferences prefs) {
        return CarDeck.isDay(prefs) ? DAY : NIGHT;
    }

    static final class Theme {
        final boolean light;
        /** The plain backdrop behind the pages, from top to bottom. */
        final int[] sky;

        Theme(boolean light, int... sky) {
            this.light = light;
            this.sky = sky;
        }
    }
}
