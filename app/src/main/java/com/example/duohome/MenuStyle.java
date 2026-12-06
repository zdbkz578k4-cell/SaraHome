package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;

/**
 * 4.8.6-car: one look for every menu (lists, pickers, the library, the settings), following the backdrop: the night
 * panel (navy glass and gold) over a dark backdrop, the day panel (warm paper, ink and bronze) over a light one, and
 * Naskh (Noto Naskh Arabic) for their words.
 *
 * The menus were written with the night colours as literals; {@link #c} turns each of them into its day partner when
 * the backdrop is light, so a menu keeps one source of colours and both looks stay in step.
 */
final class MenuStyle {
    private MenuStyle() {
    }

    // ---- Sizes shared by the menus (in the menu's own dp: dpx() in the home, dp() in the settings).
    static final float TITLE = 18f;
    static final float ROW = 16f;
    static final float SMALL = 13.5f;
    /** A row is never shorter than this: a finger in a moving car. */
    static final int ROW_MIN_H = 56;
    static final int ROW_PAD_H = 18;
    static final int ROW_PAD_V = 12;
    static final int ROW_GAP = 8;
    static final int ROW_RADIUS = 16;
    static final int PANEL_RADIUS = 24;
    static final int PANEL_PAD = 22;

    // ---- The day panel's own colours (warm editorial: paper, ink, bronze; black is the anchor of the chosen row).
    static final int DAY_PANEL = 0xF8FBFAF6;
    static final int DAY_INK = 0xFF1C1B18;
    static final int DAY_SUB = 0xFF5E5A52;
    static final int DAY_BRONZE = 0xFF8A5A2E;
    static final int DAY_ANCHOR = 0xFF070705;

    private static boolean dark = true;
    private static long checkedAt;
    private static Typeface regular;
    private static Typeface bold;

    /** Reads the backdrop shown now; called as each menu opens (cheap, and at most once a second). */
    static boolean refresh(Context context) {
        long now = System.currentTimeMillis();
        if (now - checkedAt < 1000) return dark;
        checkedAt = now;
        try {
            SharedPreferences prefs = context.getSharedPreferences("duo_home", 0);
            dark = !CarBackdrops.byId(CarBackdrops.resolveThemeId(prefs, now)).light;
        } catch (Exception e) {
            dark = true;
        }
        return dark;
    }

    /** The home tells the menus at once when the backdrop changes (no wait for the one-second check). */
    static void setDark(boolean isDark) {
        dark = isDark;
        checkedAt = System.currentTimeMillis();
    }

    static boolean dark() {
        return dark;
    }

    /** The theme for the system's own AlertDialog lists. */
    static int dialogTheme(Context context) {
        return refresh(context) ? R.style.MenuDialog_Dark : R.style.MenuDialog_Light;
    }

    static Typeface font(Context context, int weight) {
        if (regular == null) {
            try {
                regular = context.getResources().getFont(R.font.naskh_regular);
                bold = context.getResources().getFont(R.font.naskh_bold);
            } catch (Exception e) {
                return Fonts.of(weight);
            }
        }
        return weight >= 600 ? bold : regular;
    }

    /** Words written white on the night panel: ink on the day one (not for white on a coloured badge). */
    static int ink(int night) {
        return dark ? night : DAY_INK;
    }

    /** A menu colour, written in the night look: itself over a dark backdrop, its day partner over a light one. */
    static int c(int night) {
        if (dark) return night;
        switch (night) {
            case 0xF5101829: return DAY_PANEL;          // the panel
            case 0xFF0D1322: return 0xFFF3F1EC;          // the settings' page
            case 0xFF182238: return 0xFFFFFFFF;          // the settings' cards
            case 0xFFF5F7FF: return DAY_INK;             // words
            case 0xFFEEF0F4: return DAY_INK;
            case 0xFFB0BDD6: return DAY_SUB;             // quiet words
            case 0xFF9C9CA3: return DAY_SUB;
            case 0xFF8F98AA: return DAY_SUB;
            case 0xFFC3CAD6: return DAY_SUB;
            case 0xFFAAB2C2: return DAY_SUB;
            case 0xFFD5DBE5: return 0xFF3A3731;
            case 0xFFDCE2EC: return 0xFF3A3731;
            case 0xFF9AA3B5: return DAY_SUB;
            case 0xFF8B93A3: return DAY_SUB;
            case 0xFF222B42: return 0xFFFFFFFF;          // a raised card inside the panel
            case 0xFFFFE7A8: return 0xFFFFFFFF;          // a focused title (black anchor below)
            case 0xFF0E111C: return 0xFFFFFFFF;
            case 0xFFF5D07A: return DAY_BRONZE;
            case 0xFFFFF0C2: return 0xFFFFFFFF;          // words on the focused row (black anchor below)
            case 0x3DFFD27A: return DAY_ANCHOR;          // the focused row
            case 0xFFFFD27A: return DAY_BRONZE;          // gold: titles, the chosen row
            case 0xFFF0C66E: return DAY_BRONZE;
            case 0xFF141008: return 0xFFFFFFFF;          // dark words on a gold button: white on bronze
            case 0xFF1B2233: return 0xFFFFFFFF;
            default:
                break;
        }
        int a = night >>> 24;
        int rgb = night & 0xFFFFFF;
        if (a < 0xFF && rgb == 0xFFFFFF) {
            // A white veil over the navy becomes an ink veil over the paper, a little lighter.
            return (Math.max(0x0A, a * 3 / 4) << 24) | (DAY_INK & 0xFFFFFF);
        }
        if (a < 0xFF && (rgb == 0xFFD27A || rgb == 0xF0C66E || rgb == 0xE0C077)) {
            return (Math.min(0xFF, a + 0x08) << 24) | (DAY_BRONZE & 0xFFFFFF);
        }
        return night;
    }
}
