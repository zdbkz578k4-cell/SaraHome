package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;

/**
 * Sara Home's font (4.6.2-car): IBM Plex Sans Arabic, bundled, across the whole launcher, every text a little larger
 * than written ({@link #size}). The fields keep their old "naskh" names: they are the bundled font, whatever it is.
 */
final class Fonts {
    static final String PREF = "font_style";
    static final String NASKH = "naskh";
    static final String SYSTEM = "system";

    private static Typeface naskh;
    private static Typeface naskhBold;
    private static boolean useNaskh = true;

    private Fonts() {
    }

    static String style(SharedPreferences prefs) {
        return NASKH;
    }

    /** Always loads bundled Arabic Naskh (Regular + Bold) across the entire launcher. */
    static void init(Context context) {
        useNaskh = true;
        if (naskh == null) {
            try {
                naskh = context.getResources().getFont(R.font.ui_regular);
            } catch (Exception e) {
                naskh = null;
            }
        }
        if (naskhBold == null) {
            try {
                naskhBold = context.getResources().getFont(R.font.ui_bold);
            } catch (Exception e) {
                naskhBold = naskh;
            }
        }
    }

    /** How much larger every text is drawn than its written size (1 = as written). */
    static float grow = 1.12f;

    /** A written size made clearer for the car: 12% larger, and never under 12.5. */
    static float size(float written) {
        if (grow <= 1f || written <= 0f) return written;
        return Math.max(written * grow, 12.5f);
    }

    static boolean naskh() {
        return naskhBold != null || naskh != null;
    }

    static Typeface base() {
        if (naskhBold != null) return naskhBold;
        return naskh != null ? naskh : Typeface.DEFAULT;
    }

    /** Returns crisp bundled Naskh Bold across the launcher (or Naskh Regular for <= 400). */
    static Typeface of(int weight) {
        if (weight >= 500 && naskhBold != null) {
            return naskhBold;
        }
        if (naskh != null) {
            return naskhBold != null && weight >= 450 ? naskhBold : naskh;
        }
        return weight >= 600 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }

    /** Always applies the Naskh theme so dialogs and system widgets use Naskh too. */
    static int theme(boolean settings) {
        if (!naskh()) {
            return settings ? R.style.SettingsTheme : R.style.AppTheme;
        }
        return settings ? R.style.SettingsTheme_Naskh : R.style.AppTheme_Naskh;
    }
}
