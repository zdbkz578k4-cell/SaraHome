package com.example.duohome;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

/**
 * 4.8.6-car: one look for every window over the home (lists, pickers, questions), following the backdrop: deep sea blue
 * and cyan by night, white, slate and blue by day.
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
    // 5.1.0-car: the home's own colours: white, slate and blue by day; deep sea blue and cyan by night.
    static final int DAY_PANEL = 0xFCFFFFFF;
    static final int DAY_INK = 0xFF0F172A;
    static final int DAY_SUB = 0xFF64748B;
    static final int DAY_BRONZE = 0xFF2563EB;
    static final int DAY_ANCHOR = 0xFF2563EB;
    static final int SEA_PANEL = 0xF70B2B42;
    static final int SEA_ACCENT = 0xFF67E8F9;

    private static boolean dark = true;
    private static long checkedAt;

    /** Reads the backdrop shown now; called as each menu opens (cheap, and at most once a second). */
    static boolean refresh(Context context) {
        long now = System.currentTimeMillis();
        if (now - checkedAt < 1000) return dark;
        checkedAt = now;
        try {
            SharedPreferences prefs = context.getSharedPreferences("duo_home", 0);
            dark = !CarBackdrops.now(prefs).light;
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

    /** Shows one of the system's own windows in the home's letters (their theme leaves the text in Android's) and colour. */
    static AlertDialog show(AlertDialog.Builder made) {
        AlertDialog box = made.show();
        letters(box.getWindow().getDecorView());
        Drawable ground = box.getWindow().getDecorView().getBackground();
        if (ground != null) ground.setTint(dark ? 0xFF0B2B42 : 0xFFFFFFFF);
        return box;
    }

    private static void letters(View v) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            t.setTypeface(Fonts.of(v instanceof Button || v.getId() != android.R.id.message ? 700 : 400));
            t.setTextAlignment(v instanceof Button ? View.TEXT_ALIGNMENT_CENTER : View.TEXT_ALIGNMENT_VIEW_START); // English lines under the Arabic ones
        } else if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) letters(((ViewGroup) v).getChildAt(i));
        }
    }

    /** Words written white on the night panel: ink on the day one (not for white on a coloured badge). */
    static int ink(int night) {
        return dark ? night : DAY_INK;
    }

    /** A menu colour, written in the night look: itself over a dark backdrop, its day partner over a light one. */
    static int c(int night) {
        if (dark) return sea(night);
        switch (night) {
            case 0xF5101829: return DAY_PANEL;          // the panel
            case 0xFF0D1322: return 0xFFF3F6FA;          // the settings' page
            case 0xFF182238: return 0xFFFFFFFF;          // the settings' cards
            case 0xFFF5F7FF: return DAY_INK;             // words
            case 0xFFEEF0F4: return DAY_INK;
            case 0xFFB0BDD6: return DAY_SUB;             // quiet words
            case 0xFF9C9CA3: return DAY_SUB;
            case 0xFF8F98AA: return DAY_SUB;
            case 0xFFC3CAD6: return DAY_SUB;
            case 0xFFAAB2C2: return DAY_SUB;
            case 0xFFD5DBE5: return 0xFF334155;
            case 0xFFDCE2EC: return 0xFF334155;
            case 0xFF9AA3B5: return DAY_SUB;
            case 0xFF8B93A3: return DAY_SUB;
            case 0xFF222B42: return 0xFFF1F5F9;          // a raised card inside the panel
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

    /** The night look: the old navy and gold turned into the home's deep sea blue and cyan. */
    private static int sea(int night) {
        switch (night) {
            case 0xF5101829: return SEA_PANEL;
            case 0xFF0D1322: return 0xFF082234;
            case 0xFF182238: return 0xFF0F3550;
            case 0xFF222B42: return 0xFF154666;
            case 0xFF0E111C:
            case 0xFF1B2233: return 0xFF0B2B42;
            case 0xFF141008: return 0xFF062330;     // dark words on an accent button
            case 0xFFFFE7A8:
            case 0xFFFFF0C2: return 0xFFCFFAFE;
            default:
                break;
        }
        int rgb = night & 0xFFFFFF;
        if (rgb == 0xFFD27A || rgb == 0xF0C66E || rgb == 0xE0C077 || rgb == 0xF5D07A) {
            return (night & 0xFF000000) | (SEA_ACCENT & 0xFFFFFF);
        }
        return night;
    }
}
