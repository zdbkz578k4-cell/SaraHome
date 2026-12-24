package com.example.duohome;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Typeface;

/** Sara Home's letters (4.6.2-car): IBM Plex Sans Arabic, bundled, across the whole launcher. */
final class Fonts {
    private static Typeface regular = Typeface.DEFAULT, bold = Typeface.DEFAULT_BOLD;

    private Fonts() {
    }

    static void init(Context context) {
        try {
            regular = context.getResources().getFont(R.font.ui_regular);
            bold = context.getResources().getFont(R.font.ui_bold);
        } catch (Resources.NotFoundException e) {
            Net.warn("letters", e); // the box's own letters do
        }
    }

    /** A written size made clearer for the car: 12% larger, and never under 12.5. */
    static float size(float written) {
        return written <= 0f ? written : Math.max(written * 1.12f, 12.5f);
    }

    static Typeface of(int weight) {
        return weight >= 450 ? bold : regular;
    }
}
