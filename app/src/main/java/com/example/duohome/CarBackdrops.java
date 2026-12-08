package com.example.duohome;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import java.io.InputStream;
import android.view.View;

/**
 * Design system of the car home (it began as the TV edition's):
 * 1. Design tokens (Metrics): spacing rhythm, corner radii, hairline strokes, type scale and focus motion.
 * 2. Backdrops: procedural scenes (ScenicDrawable) and photos, each with matching ink and glass colours.
 * 3. The Quran card's disc and wave, and the match cards' backgrounds.
 */
final class CarBackdrops {
    static final String PREF_BG = "tv_backdrop_id";
    static final String PREF_COLUMNS = "tv_grid_columns";
    static final String CUSTOM_BG_ID = "custom_phone_bg";
    static final String CUSTOM_BG_FILE = "tv_custom_bg.jpg";
    static final String PREF_DAY_NIGHT_MODE = "tv_day_night_mode"; // manual | auto | day | night
    static final String PREF_DAY_BG = "tv_day_bg";
    static final String PREF_NIGHT_BG = "tv_night_bg";

    /** Bumped whenever a backdrop is chosen (or the photo changes), so the home redraws even when the id stays the same. */
    static final String PREF_BG_STAMP = "tv_bg_stamp";
    static final String NIGHT_DEFAULT_ID = "royal_obsidian";

    /** Where a chosen backdrop goes: the manual («دائمًا») choice, the day slot or the night slot. */
    static final int SLOT_ALWAYS = 0;
    static final int SLOT_DAY = 1;
    static final int SLOT_NIGHT = 2;

    /** manual | auto | day | night. Unset means auto, the same default everywhere (the settings used to show «يدوي»). */
    static String mode(android.content.SharedPreferences prefs) {
        String m = prefs.getString(PREF_DAY_NIGHT_MODE, "auto");
        return ("manual".equals(m) || "day".equals(m) || "night".equals(m)) ? m : "auto";
    }

    /** Fajr .. Maghrib by today's prayer times; 06:00 .. 18:00 when they are not known yet. */
    static boolean isDayNow(android.content.SharedPreferences prefs, long nowMs) {
        long[] times = null;
        try {
            times = Prayers.timesFor(prefs, nowMs);
        } catch (Exception ignored) {
        }
        if (times != null && times.length >= 5 && times[0] > 0 && times[4] > times[0]) {
            return nowMs >= times[0] && nowMs < times[4];
        }
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(nowMs);
        int h = c.get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 6 && h < 18;
    }

    /** The slot whose backdrop shows now. */
    static int activeSlot(android.content.SharedPreferences prefs, long nowMs) {
        String m = mode(prefs);
        if ("manual".equals(m)) return SLOT_ALWAYS;
        if ("day".equals(m)) return SLOT_DAY;
        if ("night".equals(m)) return SLOT_NIGHT;
        return isDayNow(prefs, nowMs) ? SLOT_DAY : SLOT_NIGHT;
    }

    static String slotId(android.content.SharedPreferences prefs, int slot) {
        if (slot == SLOT_DAY) return prefs.getString(PREF_DAY_BG, EDITORIAL_ID);
        if (slot == SLOT_NIGHT) return prefs.getString(PREF_NIGHT_BG, NIGHT_DEFAULT_ID);
        return prefs.getString(PREF_BG, THEMES[0].id);
    }

    /**
     * 4.8.1: saves a chosen backdrop where it will be seen. Until now the pickers wrote only PREF_BG, which
     * resolveThemeId() read in manual mode alone, and the car starts in auto mode: a choice did nothing.
     * The pickers use SLOT_ALWAYS, which also sets manual mode (the day/night slots stay for the quick toggle).
     */
    static void choose(android.content.SharedPreferences prefs, String id, int slot) {
        android.content.SharedPreferences.Editor e = prefs.edit();
        if (slot == SLOT_DAY) {
            e.putString(PREF_DAY_BG, id);
        } else if (slot == SLOT_NIGHT) {
            e.putString(PREF_NIGHT_BG, id);
        } else {
            e.putString(PREF_BG, id).putString(PREF_DAY_NIGHT_MODE, "manual");
        }
        e.putInt(PREF_BG_STAMP, prefs.getInt(PREF_BG_STAMP, 0) + 1).apply();
        invalidateGlassCache();
    }

    /** Something about the backdrops changed (mode, photo): the home draws them again when it comes back. */
    static void touch(android.content.SharedPreferences prefs) {
        prefs.edit().putInt(PREF_BG_STAMP, prefs.getInt(PREF_BG_STAMP, 0) + 1).apply();
        invalidateGlassCache();
    }

    /**
     * The backdrop shown: the one chosen (PREF_BG), always. 4.8.1 (owner's decision): no day/night split; a choice
     * applies at once and stays. Old installs in auto mode are moved once to manual with the backdrop they showed
     * ({@link #migrateToManual}), so nothing changes on upgrade.
     */
    static String resolveThemeId(android.content.SharedPreferences prefs, long nowMs) {
        skyPrefs = prefs;
        String id = prefs.getString(PREF_BG, THEMES[0].id);
        // 4.8.5-car: «سماء اليوم» resolves to the ten-minute step, so the home redraws as the sun moves.
        // «sky_at» (a time in ms) holds the sky at one moment: for the screenshot harness only, never set by the app.
        long at = prefs.getLong("sky_at", 0L);
        if (SkyDay.isLive(id)) return SkyDay.resolveLive(at > 0 ? at : nowMs);
        return SkyDay.isSky(id) ? SkyDay.resolve(at > 0 ? at : nowMs) : id;
    }

    /** The backdrop chosen in the pickers (not the resolved step of «سماء اليوم»). */
    static String chosenId(android.content.SharedPreferences prefs) {
        String id = prefs.getString(PREF_BG, THEMES[0].id);
        if (SkyDay.isLive(id)) return SkyDay.LIVE_ID;
        return SkyDay.isSky(id) ? SkyDay.ID : id;
    }

    /** The prefs «سماء اليوم» reads the car's place from (kept by resolveThemeId). */
    private static android.content.SharedPreferences skyPrefs;

    /**
     * 4.8.5-car: «سماء اليوم» at one ten-minute step: the day cards (warm editorial) or the night ones (royal obsidian)
     * with that step's sky behind them. The id carries the step, so the glass baked from the backdrop follows it.
     */
    private static Theme skyTheme(String id) {
        long when = SkyDay.timeOf(id);
        SkyDay.Look look;
        if (skyPrefs != null) {
            look = SkyDay.look(skyPrefs, when);
        } else {
            double[] sun = SkyDay.sun(24.7136, 46.6753, when); // Riyadh until the place is known
            look = new SkyDay.Look(SkyDay.colors(sun[0], sun[1], sun[2] < 0), sun[0]);
        }
        Theme base = byId(look.day ? EDITORIAL_ID : NIGHT_DEFAULT_ID);
        boolean live = SkyDay.isLive(id);
        String rid = live ? (id.startsWith(SkyDay.LIVE_PREFIX) ? id : SkyDay.resolveLive(when))
                : (id.startsWith(SkyDay.PREFIX) ? id : SkyDay.resolve(when));
        if (live && skyPrefs != null) SkyDay.carColor = skyPrefs.getInt(LiveScene.PREF_CAR, LiveScene.CAR_COLORS[0]);
        Theme t = new Theme(rid, live ? "سارة هوم الحيّة" : "سماء اليوم", null, base.style, base.light, look.colors,
                base.glowPrimary, base.glowSecondary, base.accentRibbon, base.groundFar, base.groundNear,
                base.textPrimary, base.textSecondary, base.gold, base.glassBg, base.glassBgStrong, base.glassBorder,
                base.trayBg, base.pillBg, base.pillBorder, base.prayerIdleBg, base.activePrayerBg,
                base.activePrayerBorder, base.matchCardBg, base.matchCardBorder, base.liveRed);
        t.sky = look;
        t.scene = live;
        return t;
    }

    /** Once: auto/day/night mode becomes manual, keeping the backdrop that the old rule showed at this moment. */
    static void migrateToManual(android.content.SharedPreferences prefs, long nowMs) {
        if (prefs.getBoolean("bg_manual_v481", false)) return;
        android.content.SharedPreferences.Editor e = prefs.edit().putBoolean("bg_manual_v481", true);
        if (!"manual".equals(mode(prefs))) {
            e.putString(PREF_BG, slotId(prefs, activeSlot(prefs, nowMs)));
        }
        e.putString(PREF_DAY_NIGHT_MODE, "manual").apply();
    }

    static final int STYLE_OCEAN_SUNSET = 0;
    static final int STYLE_ALULA_CANYON = 1;
    static final int STYLE_EMERALD_AURORA = 2;
    static final int STYLE_SARAWAT_PEAKS = 3;
    static final int STYLE_PEARL_DAYLIGHT = 4;
    static final int STYLE_ROYAL_WAVES = 5;
    /** 4.7.0-car: warm editorial minimalism. Alabaster canvas, one smoky taupe glow in the top-right corner. */
    static final int STYLE_WARM_EDITORIAL = 6;
    static final String EDITORIAL_ID = "warm_editorial";

    static boolean isEditorial(Theme t) {
        return t != null && t.style == STYLE_WARM_EDITORIAL;
    }

    // ---------------------------------------------------------------- Design tokens (dp)

    static final class Metrics {

        static final float R_CARD = 14f;
        static final float R_PILL = 12f;

        static final float STROKE_HAIRLINE = 1f;

        private final float unitPx;

        Metrics(Context context, float scale) {
            float density = context.getResources().getDisplayMetrics().density;
            this.unitPx = scale * density;
        }

        int px(float dp) {
            return Math.round(dp * unitPx);
        }

        int hairline() {
            return Math.max(1, px(STROKE_HAIRLINE));
        }

        GradientDrawable surface(int fill, int stroke, float radiusDp) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(fill);
            d.setCornerRadius(px(radiusDp));
            if (stroke != Color.TRANSPARENT) {
                d.setStroke(hairline(), stroke);
            }
            return d;
        }
    }

    // ---------------------------------------------------------------- Adaptive Backdrop Themes

    static final class Theme {
        final String id;
        final String arabicName;
        final String assetPath;
        final int style;
        final boolean light;
        final int[] skyColors;
        final int glowPrimary;
        final int glowSecondary;
        final int accentRibbon;
        final int groundFar;
        final int groundNear;

        final int textPrimary;
        final int textSecondary;
        final int gold;
        final int glassBg;
        final int glassBgStrong;
        final int glassBorder;
        final int trayBg;
        final int pillBg;
        final int pillBorder;
        final int prayerIdleBg;
        final int activePrayerBg;
        final int activePrayerBorder;
        final int matchCardBg;
        final int matchCardBorder;
        final int liveRed;

        Theme(String id, String arabicName, String assetPath, int style, boolean light,
              int[] skyColors, int glowPrimary, int glowSecondary, int accentRibbon,
              int groundFar, int groundNear,
              int textPrimary, int textSecondary, int gold,
              int glassBg, int glassBgStrong, int glassBorder, int trayBg,
              int pillBg, int pillBorder, int prayerIdleBg,
              int activePrayerBg, int activePrayerBorder,
              int matchCardBg, int matchCardBorder, int liveRed) {
            this.id = id;
            this.arabicName = arabicName;
            this.assetPath = assetPath;
            this.style = style;
            this.light = light;
            this.skyColors = skyColors;
            this.glowPrimary = glowPrimary;
            this.glowSecondary = glowSecondary;
            this.accentRibbon = accentRibbon;
            this.groundFar = groundFar;
            this.groundNear = groundNear;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.gold = gold;
            this.glassBg = glassBg;
            this.glassBgStrong = glassBgStrong;
            this.glassBorder = glassBorder;
            this.trayBg = trayBg;
            this.pillBg = pillBg;
            this.pillBorder = pillBorder;
            this.prayerIdleBg = prayerIdleBg;
            this.activePrayerBg = activePrayerBg;
            this.activePrayerBorder = activePrayerBorder;
            this.matchCardBg = matchCardBg;
            this.matchCardBorder = matchCardBorder;
            this.liveRed = liveRed;
        }

        /** 4.8.5-car: set on «سماء اليوم» themes only: the sky drawn behind the cards. */
        SkyDay.Look sky;
        /** 4.10.0-car: «سارة هوم الحيّة»: the desert and the car drawn under that sky. */
        boolean scene;
    }

    private static Theme creamPhoto(String id, String arabicName, String assetPath) {
        return new Theme(
                id, arabicName, assetPath, STYLE_PEARL_DAYLIGHT, true,
                new int[]{0xFFFDF9F0, 0xFFF5EAD6, 0xFFE8D6B8, 0xFFDCC39C},
                0xB3FFFFFF, 0x55FFD68A, 0x50FFFFFF, 0x45B0854F, 0x668C6030,
                0xFF000000, 0xFF141414, 0xFF8A4F00,
                0xCCFFFDF8, 0xE6FFFBF2, 0xCCD8C3A3, 0xB8FFFDF8,
                0xB8FFFFFF, 0xCCD6BC96, 0x99FFF9EE,
                0x4FD99B29, 0xCCB8760E,
                0xD8FFFDF8, 0xCCD8C3A3, 0xFFD92638
        );
    }

    private static Theme saudiPhoto(String id, String arabicName, String assetPath, int gold) {
        return new Theme(
                id, arabicName, assetPath, STYLE_SARAWAT_PEAKS, false,
                new int[]{0xFF0E1420, 0xFF1B2436, 0xFF283245, 0xFF0A0E16},
                0x66FFD27A, 0x3364B5F6, 0x22FFFFFF, 0xCC121826, 0xF0090D16,
                Color.WHITE, 0xE8F2F5FA, gold,
                0x700B101C, 0x8C0E1424, 0x38FFFFFF, 0x62080C16,
                0x2BFFFFFF, 0x3DFFFFFF, 0x22FFFFFF,
                0x52FFD27A, 0xE6FFD27A,
                0x780C1220, 0x36FFFFFF, 0xFFFF5C6C
        );
    }

    static final Theme[] THEMES = {
            // 4.7.0-car: Warm editorial (the new default day theme)
            new Theme(
                    EDITORIAL_ID, "التحريري الدافئ (أساسي)", null, STYLE_WARM_EDITORIAL, true,
                    new int[]{0xFFF1F2ED, 0xFFF1F2ED, 0xFFEFF0EB, 0xFFECEDE7},
                    0xFF867C78, 0x00F1F2ED, Color.TRANSPARENT,
                    Color.TRANSPARENT, Color.TRANSPARENT,
                    0xFF020100, 0xFF5F605B, 0xFF865D45,
                    0xFFFCFCFC, 0xFFFCFCFC, 0x12070705, 0xB8FCFCFC,
                    0xFFE4E5E0, 0x00000000, 0xFFEBE9E5,
                    0xFF070705, 0x1F070705,
                    0xFFFCFCFC, 0x12070705, 0xFFC0392B
            ),
            // 0–3: Signature Creamy Adaptive Wallpapers (Cream Silk = Default Foundation)
            creamPhoto("cream_silk", "الحرير الكريمي الفاخر (أساسي)", "tv_bg/cream_silk.jpg"),
            creamPhoto("cream_alula_dawn", "فجر العلا الكريمي", "tv_bg/cream_alula_dawn.jpg"),
            creamPhoto("cream_diriyah", "أقواس الدرعية الكريمية", "tv_bg/cream_diriyah.jpg"),
            creamPhoto("cream_pearl_gold", "لؤلؤ الخليج الذهبي", "tv_bg/cream_pearl_gold.jpg"),
            // 4–7: Real 1920x1080 Saudi Arabia Photography
            saudiPhoto("saudi_neom_sunset", "غروب نيوم الذهبي", "tv_bg/saudi_neom_sunset.jpg", 0xFFFFDC85),
            saudiPhoto("saudi_riyadh_tower", "برج المملكة · الرياض", "tv_bg/saudi_riyadh_tower.jpg", 0xFFFFD89B),
            saudiPhoto("saudi_neom_stars", "ليلة نجوم نيوم", "tv_bg/saudi_neom_stars.jpg", 0xFFF5D080),
            saudiPhoto("saudi_hail_dunes", "جبال ورمال حائل", "tv_bg/saudi_hail_dunes.jpg", 0xFFFFDE8A),
            // 8: Royal Obsidian Night
            new Theme(
                    "royal_obsidian", "الموجة الملكية الداكنة", null, STYLE_ROYAL_WAVES, false,
                    new int[]{0xFF070B17, 0xFF0F1D3D, 0xFF172D5C, 0xFF060912},
                    0x664DA6FF, 0x55F5C96B, 0x4DF5C96B,
                    0xAA0B142B, 0xEE050914,
                    0xFFF8F9FC, 0xDCE1EAFA, 0xFFF5D07A,
                    0x660A1124, 0x820D1730, 0x32FFFFFF, 0x57070D1C,
                    0x24FFFFFF, 0x34FFFFFF, 0x1AFFFFFF,
                    0x48F5D07A, 0xE6F5D07A,
                    0x6E0B1328, 0x30FFFFFF, 0xFFFF5263
            ),
            // 4.8.1-car: the identity family, drawn in code and baked once (IdentityBackdrops). Appended: the
            // themes above and the default choice are as they were.
            identity("sara_identity", "هوية سارة", IdentityBackdrops.STYLE_SARA,
                    new int[]{0xFF120F2B, 0xFF1E1540, 0xFF2C1848, 0xFF3A1A4F}, 0xFFFFB4A2, 0x140F2E),
            identity("sara_deep_night", "ليل سارة العميق", IdentityBackdrops.STYLE_SARA_NIGHT,
                    new int[]{0xFF07061A, 0xFF0D0B26, 0xFF150F33, 0xFF1C1238}, 0xFFF5D07A, 0x0A0818),
            identity("sara_calm_day", "نهار سارة الهادئ", IdentityBackdrops.STYLE_SARA_DAY,
                    new int[]{0xFF2B2456, 0xFF3B3068, 0xFF4E3B76, 0xFF5A4078}, 0xFFFFC9A8, 0x221A44),
            identity("midnight_cobalt", "كوبالت منتصف الليل", IdentityBackdrops.STYLE_COBALT,
                    new int[]{0xFF080C24, 0xFF0E1638, 0xFF15204F, 0xFF1A1F4A}, 0xFF9FB4FF, 0x0A1030),
            identity("desert_dusk", "غسق الصحراء", IdentityBackdrops.STYLE_DUSK,
                    new int[]{0xFF140C2A, 0xFF2A1238, 0xFF4A1E3E, 0xFF5E2A3C}, 0xFFFFB08A, 0x1A0D24),
            identity("emerald_night", "ليل زمردي", IdentityBackdrops.STYLE_EMERALD,
                    new int[]{0xFF04121A, 0xFF071E24, 0xFF0B2A2E, 0xFF0F2F33}, 0xFF8FE3C4, 0x061A1E),
            identity("najdi_geometric", "نقوش نجدية", IdentityBackdrops.STYLE_NAJDI,
                    new int[]{0xFF150F2C, 0xFF22163E, 0xFF2E1A48, 0xFF2A1440}, 0xFFFFC7A0, 0x140F2C),
            identity("girih_stars", "نجوم هندسية", IdentityBackdrops.STYLE_GIRIH,
                    new int[]{0xFF0C0A24, 0xFF161038, 0xFF1F1446, 0xFF181040}, 0xFFE9C9FF, 0x0E0A26),
            // 4.10.0-car: «سارة هوم الحيّة»: «سماء اليوم» over a drawn desert with the car. Its name in the pickers only.
            new Theme(
                    SkyDay.LIVE_ID, "سارة هوم الحيّة", null, STYLE_ROYAL_WAVES, false,
                    new int[]{0xFF2D7FD3, 0xFF5FA4E8, 0xFFA9CFF3, 0xFFE9F4FD},
                    0x664DA6FF, 0x55F5C96B, 0x4DF5C96B,
                    0xAA0B142B, 0xEE050914,
                    0xFFF8F9FC, 0xDCE1EAFA, 0xFFF5D07A,
                    0x660A1124, 0x820D1730, 0x32FFFFFF, 0x57070D1C,
                    0x24FFFFFF, 0x34FFFFFF, 0x1AFFFFFF,
                    0x48F5D07A, 0xE6F5D07A,
                    0x6E0B1328, 0x30FFFFFF, 0xFFFF5263
            ),
            // 4.8.5-car: «سماء اليوم», the sky following the sun. This entry is only its name in the pickers:
            // byId() builds the real theme for the moment (skyTheme), so its colours below are never drawn.
            new Theme(
                    SkyDay.ID, "سماء اليوم", null, STYLE_ROYAL_WAVES, false,
                    new int[]{0xFF2D7FD3, 0xFF5FA4E8, 0xFFA9CFF3, 0xFFE9F4FD},
                    0x664DA6FF, 0x55F5C96B, 0x4DF5C96B,
                    0xAA0B142B, 0xEE050914,
                    0xFFF8F9FC, 0xDCE1EAFA, 0xFFF5D07A,
                    0x660A1124, 0x820D1730, 0x32FFFFFF, 0x57070D1C,
                    0x24FFFFFF, 0x34FFFFFF, 0x1AFFFFFF,
                    0x48F5D07A, 0xE6F5D07A,
                    0x6E0B1328, 0x30FFFFFF, 0xFFFF5263
            )
    };

    /** A dark identity theme: white type, glass tinted with the scene's own colour, the accent for highlights. */
    private static Theme identity(String id, String arabicName, int style, int[] sky, int accent, int tintRgb) {
        int tint = tintRgb & 0x00FFFFFF;
        int acc = accent & 0x00FFFFFF;
        return new Theme(
                id, arabicName, null, style, false,
                sky, 0x553D5AFE, 0x55FF7A6B, 0x33FF7A6B,
                0xAA0B0A1E, 0xEE07061A,
                0xFFF8F9FC, 0xDCE6E2F5, accent,
                0x66000000 | tint, 0x82000000 | tint, 0x30FFFFFF, 0x57000000 | tint,
                0x24FFFFFF, 0x34FFFFFF, 0x1AFFFFFF,
                0x48000000 | acc, 0xE6000000 | acc,
                0x6E000000 | tint, 0x30FFFFFF, 0xFFFF5263
        );
    }

    private static final Theme CUSTOM_THEME = saudiPhoto(CUSTOM_BG_ID, "خلفية مخصصة", null, 0xFFFFDC85);
    private static String cachedGlassKey;
    private static Bitmap cachedGlassBmp;

    static void invalidateGlassCache() {
        cachedGlassKey = null;
        cachedGlassBmp = null;
    }

    static Theme byId(String id) {
        if (CUSTOM_BG_ID.equals(id)) return CUSTOM_THEME;
        if (SkyDay.isSky(id) || SkyDay.isLive(id)) return skyTheme(id);
        if (id != null) {
            for (Theme t : THEMES) {
                if (t.id.equals(id)) return t;
            }
        }
        return THEMES[0];
    }

    /** The photo wallpaper (tv_custom_bg.jpg, from the picker or a restored backup), when there is one. */
    static boolean hasCustomPhoto(Context context) {
        java.io.File f = new java.io.File(context.getFilesDir(), CUSTOM_BG_FILE);
        return f.exists() && f.length() > 100;
    }

    static Theme customTheme() {
        return CUSTOM_THEME;
    }

    /** The theme's name as shown in the pickers. */
    static String name(Theme t) {
        return t == null ? "" : L10n.t(t.arabicName);
    }

    static Drawable createDrawable(final Theme t) {
        if (t.sky != null) return new SkyDay.SkyDrawable(t.sky, t.scene);
        if (SkyDay.LIVE_ID.equals(t.id)) return new SkyDay.SkyDrawable(byId(SkyDay.LIVE_ID).sky, true);
        if (SkyDay.ID.equals(t.id)) return new SkyDay.SkyDrawable(byId(SkyDay.ID).sky);
        if (IdentityBackdrops.handles(t.style)) return IdentityBackdrops.create(t);
        return new ScenicDrawable(t);
    }

    static Drawable createDrawable(Context context, final Theme t, boolean thumbnail) {
        if (t.sky != null) return new SkyDay.SkyDrawable(t.sky, t.scene);
        if (SkyDay.LIVE_ID.equals(t.id)) return new SkyDay.SkyDrawable(byId(SkyDay.LIVE_ID).sky, true);
        if (SkyDay.ID.equals(t.id)) return new SkyDay.SkyDrawable(byId(SkyDay.ID).sky); // the picker's entry: now
        if (context != null && CUSTOM_BG_ID.equals(t.id)) {
            java.io.File customFile = new java.io.File(context.getFilesDir(), CUSTOM_BG_FILE);
            if (customFile.exists() && customFile.length() > 100) {
                // Read the size first, then decode no larger than the screen needs (1920x1080; a quarter for the
                // picker's thumbnail). A 48-megapixel phone photo decoded in full needed about 96 MB.
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(customFile.getAbsolutePath(), bounds);
                int maxW = thumbnail ? 480 : 1920;
                int maxH = thumbnail ? 270 : 1080;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 1;
                while (bounds.outWidth / (opts.inSampleSize * 2) >= maxW && bounds.outHeight / (opts.inSampleSize * 2) >= maxH) {
                    opts.inSampleSize *= 2;
                }
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap bmp = null;
                try {
                    bmp = BitmapFactory.decodeFile(customFile.getAbsolutePath(), opts);
                } catch (OutOfMemoryError ignored) {
                }
                if (bmp != null) return new PhotoBackdropDrawable(bmp, thumbnail, false);
            }
            return createDrawable(context, THEMES[0], thumbnail);
        }
        if (IdentityBackdrops.handles(t.style)) {
            return IdentityBackdrops.create(t);
        }
        if (context != null && t.assetPath != null) {
            Bitmap bmp = decodeAsset(context, t.assetPath, thumbnail ? 4 : 1);
            if (bmp != null) {
                return new PhotoBackdropDrawable(bmp, thumbnail, t.light);
            }
        }
        return new ScenicDrawable(t);
    }

    /**
     * Pre-Baked Liquid Glass (the Aerial technique):
     * Renders the active backdrop once into a 320x180 bitmap, applies a fast 2-pass box blur (~4ms),
     * and caches it statically (~230 KB RAM) so every glass card draws via BitmapShader at 60fps.
     */
    static Bitmap getPreBakedGlassBitmap(Context context, Theme t) {
        if (context == null || t == null) return null;
        String key = t.id;
        if (CUSTOM_BG_ID.equals(t.id)) {
            // The photo can change while its id stays the same: the cache follows the file too.
            java.io.File f = new java.io.File(context.getFilesDir(), CUSTOM_BG_FILE);
            key = key + ":" + f.lastModified() + ":" + f.length();
        }
        if (key.equals(cachedGlassKey) && cachedGlassBmp != null && !cachedGlassBmp.isRecycled()) {
            return cachedGlassBmp;
        }
        try {
            final int w = 320, h = 180;
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Drawable bg = createDrawable(context, t, true);
            bg.setBounds(0, 0, w, h);
            bg.draw(c);
            fastBoxBlur(bmp, 9);
            fastBoxBlur(bmp, 7);
            cachedGlassKey = key;
            cachedGlassBmp = bmp;
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Drawable createLiquidGlassDrawable(Context context, Theme t, int tintFill, int strokeColor, float radiusPx) {
        Bitmap baked = getPreBakedGlassBitmap(context, t);
        if (baked == null) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(tintFill);
            d.setCornerRadius(radiusPx);
            if (strokeColor != Color.TRANSPARENT) d.setStroke(2, strokeColor);
            return d;
        }
        return new LiquidGlassDrawable(baked, tintFill, strokeColor, radiusPx, t.light);
    }

    private static final class LiquidGlassDrawable extends Drawable {
        private final Bitmap baked;
        private final int tintFill;
        private final int strokeColor;
        private final float radius;
        private final boolean light;
        private final Paint imgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final android.graphics.Matrix matrix = new android.graphics.Matrix();
        private final android.graphics.BitmapShader shader;
        private int lastW = -1, lastH = -1;
        private Shader sheen;
        private float sheenTop = Float.NaN;
        private int sheenH = -1;

        LiquidGlassDrawable(Bitmap baked, int tintFill, int strokeColor, float radius, boolean light) {
            this.baked = baked;
            this.tintFill = tintFill;
            this.strokeColor = strokeColor;
            this.radius = radius;
            this.light = light;
            this.shader = new android.graphics.BitmapShader(baked, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            this.imgPaint.setShader(shader);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            rect.set(b.left + 1f, b.top + 1f, b.right - 1f, b.bottom - 1f);
            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                matrix.reset();
                matrix.setScale((float) w / baked.getWidth(), (float) h / baked.getHeight());
                shader.setLocalMatrix(matrix);
            }
            imgPaint.setAlpha(light ? 165 : 195);
            canvas.drawRoundRect(rect, radius, radius, imgPaint);

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(tintFill);
            canvas.drawRoundRect(rect, radius, radius, paint);

            if (sheen == null || sheenTop != rect.top || sheenH != h) {
                // 4.8.4-car: made when the size changes, not on every frame.
                sheenTop = rect.top;
                sheenH = h;
                sheen = new LinearGradient(0, rect.top, 0, rect.top + h * 0.42f,
                        light ? 0x48FFFFFF : 0x22FFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP);
            }
            paint.setShader(sheen);
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);

            if (strokeColor != Color.TRANSPARENT) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.6f);
                paint.setColor(strokeColor);
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
        }

        @Override public void setAlpha(int alpha) { imgPaint.setAlpha(alpha); paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { imgPaint.setColorFilter(cf); paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static void fastBoxBlur(Bitmap bmp, int radius) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int[] pix = new int[w * h];
        int[] tmp = new int[w * h];
        bmp.getPixels(pix, 0, w, 0, 0, w, h);
        int div = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int c = pix[row + Math.max(0, Math.min(w - 1, i))];
                rSum += (c >> 16) & 0xFF;
                gSum += (c >> 8) & 0xFF;
                bSum += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                tmp[row + x] = 0xFF000000 | ((rSum / div) << 16) | ((gSum / div) << 8) | (bSum / div);
                int add = pix[row + Math.min(w - 1, x + radius + 1)];
                int sub = pix[row + Math.max(0, x - radius)];
                rSum += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
                gSum += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
                bSum += (add & 0xFF) - (sub & 0xFF);
            }
        }
        for (int x = 0; x < w; x++) {
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -radius; i <= radius; i++) {
                int c = tmp[Math.max(0, Math.min(h - 1, i)) * w + x];
                rSum += (c >> 16) & 0xFF;
                gSum += (c >> 8) & 0xFF;
                bSum += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                pix[y * w + x] = 0xFF000000 | ((rSum / div) << 16) | ((gSum / div) << 8) | (bSum / div);
                int add = tmp[Math.min(h - 1, y + radius + 1) * w + x];
                int sub = tmp[Math.max(0, y - radius) * w + x];
                rSum += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
                gSum += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
                bSum += (add & 0xFF) - (sub & 0xFF);
            }
        }
        bmp.setPixels(pix, 0, w, 0, 0, w, h);
    }

    private static Bitmap decodeAsset(Context context, String path, int sampleSize) {
        try (InputStream in = context.getAssets().open(path)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = Math.max(1, sampleSize);
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Center-cropped real Saudi photography with a soft vertical scrim that keeps text readable. */
    private static final class PhotoBackdropDrawable extends Drawable {
        private final Bitmap bmp;
        private final boolean thumbnail;
        private final boolean light;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Rect src = new Rect();
        private Shader scrim;
        private int lastH = -1;

        PhotoBackdropDrawable(Bitmap bmp, boolean thumbnail, boolean light) {
            this.bmp = bmp;
            this.thumbnail = thumbnail;
            this.light = light;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect dst = getBounds();
            int dw = dst.width();
            int dh = dst.height();
            if (dw <= 0 || dh <= 0 || bmp.isRecycled()) return;
            int bw = bmp.getWidth();
            int bh = bmp.getHeight();
            float scale = Math.max((float) dw / bw, (float) dh / bh);
            int cw = Math.round(dw / scale);
            int ch = Math.round(dh / scale);
            int sx = Math.max(0, (bw - cw) / 2);
            int sy = Math.max(0, (bh - ch) / 2);
            src.set(sx, sy, Math.min(bw, sx + cw), Math.min(bh, sy + ch));
            canvas.drawBitmap(bmp, src, dst, paint);
            if (!thumbnail) {
                if (dh != lastH) {
                    lastH = dh;
                    scrim = light
                            ? new LinearGradient(0, 0, 0, dh,
                                    new int[]{0x14FFFDF8, 0x00FFFDF8, 0x18F5E8D0},
                                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP)
                            : new LinearGradient(0, 0, 0, dh,
                                    new int[]{0x66090D16, 0x33090D16, 0x80070A12},
                                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP);
                }
                paint.setShader(scrim);
                canvas.drawRect(dst, paint);
                paint.setShader(null);
            }
        }

        @Override
        public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override
        public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
        @Override
        public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /**
     * 4.7.0-car: the featured card of the warm editorial theme. A diagonal mesh: espresso umber and terracotta at the
     * top-left, caramel amber in the middle, burnished gold and champagne at the bottom-right; a 1px light rim.
     */
    static final class MeshHeroDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float radius;
        private int lastW = -1, lastH = -1;
        private Shader base, umber, amber, gold, champagne, sheen, floor;
        private int alpha = 255;

        MeshHeroDrawable(float radius) {
            this.radius = radius;
        }

        private void ensure(int w, int h) {
            if (w == lastW && h == lastH) return;
            lastW = w;
            lastH = h;
            float m = Math.max(w, h);
            base = new LinearGradient(0, 0, w, h,
                    new int[]{0xFF564940, 0xFF865D45, 0xFFB1804C, 0xFFC6A36E, 0xFFD6BF90},
                    new float[]{0f, 0.30f, 0.58f, 0.82f, 1f}, Shader.TileMode.CLAMP);
            umber = new RadialGradient(w * 0.05f, h * 0.02f, m * 0.62f,
                    new int[]{0xE6564940, 0x00564940}, null, Shader.TileMode.CLAMP);
            amber = new RadialGradient(w * 0.52f, h * 0.50f, m * 0.48f,
                    new int[]{0x8CB1804C, 0x00B1804C}, null, Shader.TileMode.CLAMP);
            gold = new RadialGradient(w * 0.86f, h * 0.84f, m * 0.50f,
                    new int[]{0xB3C6A36E, 0x00C6A36E}, null, Shader.TileMode.CLAMP);
            champagne = new RadialGradient(w * 1.0f, h * 1.0f, m * 0.42f,
                    new int[]{0xE6D6BF90, 0x00D6BF90}, null, Shader.TileMode.CLAMP);
            sheen = new LinearGradient(0, 0, 0, h * 0.45f, 0x1FFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            // 4.8.4-car: the champagne corner lifted the card's foot so far that its white tools faded into it;
            // a soft umber floor under the last third keeps them readable.
            floor = new LinearGradient(0, h * 0.62f, 0, h, 0x00564940, 0x66564940, Shader.TileMode.CLAMP);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            ensure(w, h);
            rect.set(b);
            int save = canvas.save();
            canvas.translate(b.left, b.top);
            rect.offsetTo(0, 0);
            paint.setStyle(Paint.Style.FILL);
            // 4.8.4-car: the rim below leaves the paint at 25% alpha; reset it, or every draw after the first showed the
            // bronze at a quarter of its strength (the hero card turned grey-beige after any relayout).
            paint.setColor(Color.BLACK);
            paint.setAlpha(alpha);
            for (Shader sh : new Shader[]{base, umber, amber, gold, champagne, sheen, floor}) {
                paint.setShader(sh);
                canvas.drawRoundRect(rect, radius, radius, paint);
            }
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            paint.setColor(0x40FFFFFF);
            paint.setAlpha(Math.round(0x40 * alpha / 255f));
            rect.inset(0.75f, 0.75f);
            canvas.drawRoundRect(rect, radius, radius, paint);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Renders 6 genuinely distinct 4K scenic compositions based on theme.style. */
    private static final class ScenicDrawable extends Drawable {
        private final Theme theme;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path p1 = new Path();
        private final Path p2 = new Path();
        private final RectF oval = new RectF();
        private int lastW = -1;
        private int lastH = -1;
        private Shader skyShader;
        private Shader glow1;
        private Shader glow2;
        private Shader ribbonShader;
        private int baseAlpha = 255;

        private static final float[][] STARS = {
                {0.07f, 0.10f, 1.5f, 0.70f}, {0.14f, 0.18f, 1.1f, 0.45f}, {0.21f, 0.08f, 1.8f, 0.80f},
                {0.29f, 0.14f, 1.2f, 0.55f}, {0.36f, 0.09f, 1.4f, 0.65f}, {0.45f, 0.17f, 1.1f, 0.40f},
                {0.54f, 0.07f, 1.7f, 0.75f}, {0.62f, 0.15f, 1.2f, 0.50f}, {0.71f, 0.09f, 1.6f, 0.70f},
                {0.80f, 0.16f, 1.3f, 0.55f}, {0.88f, 0.08f, 1.8f, 0.78f}, {0.94f, 0.20f, 1.1f, 0.45f},
                {0.12f, 0.28f, 1.1f, 0.35f}, {0.42f, 0.26f, 1.2f, 0.38f}, {0.75f, 0.27f, 1.3f, 0.40f}
        };

        ScenicDrawable(Theme theme) {
            this.theme = theme;
        }

        private void ensureShaders(int w, int h) {
            if (w == lastW && h == lastH) return;
            lastW = w;
            lastH = h;
            skyShader = new LinearGradient(0, 0, w * 0.12f, h,
                    theme.skyColors, new float[]{0f, 0.36f, 0.68f, 1f}, Shader.TileMode.CLAMP);

            float gx = theme.style == STYLE_ALULA_CANYON ? w * 0.22f
                    : theme.style == STYLE_EMERALD_AURORA ? w * 0.68f
                    : theme.style == STYLE_ROYAL_WAVES ? w * 0.75f : w * 0.58f;
            float gy = theme.style == STYLE_OCEAN_SUNSET ? h * 0.56f
                    : theme.style == STYLE_ALULA_CANYON ? h * 0.24f
                    : theme.style == STYLE_PEARL_DAYLIGHT ? h * 0.16f : h * 0.36f;
            float gr = Math.max(w, h) * 0.64f;
            if (theme.style == STYLE_WARM_EDITORIAL) {
                // A wide, soft glow anchored in the top-right corner: espresso taupe, dusty mauve clay, then the canvas.
                float er = Math.max(w, h) * 0.58f;
                glow1 = new RadialGradient(w * 0.97f, -h * 0.06f, er,
                        new int[]{0xE6867C78, 0xB3B8A6A3, 0x80D8CAC7, 0x33E6DDD9, 0x00F1F2ED},
                        new float[]{0f, 0.26f, 0.50f, 0.74f, 1f}, Shader.TileMode.CLAMP);
                glow2 = new RadialGradient(w * 0.80f, h * 0.10f, Math.max(w, h) * 0.30f,
                        new int[]{0x33B8A6A3, 0x00F1F2ED}, new float[]{0f, 1f}, Shader.TileMode.CLAMP);
                ribbonShader = null;
                return;
            }
            glow1 = new RadialGradient(gx, gy, gr,
                    new int[]{theme.glowPrimary, (theme.glowPrimary & 0x00FFFFFF) | 0x26000000, Color.TRANSPARENT},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);

            glow2 = new RadialGradient(w - gx * 0.8f, h * 0.28f, Math.max(w, h) * 0.50f,
                    new int[]{theme.glowSecondary, Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP);

            ribbonShader = new LinearGradient(0, h * 0.15f, w, h * 0.75f,
                    new int[]{Color.TRANSPARENT, theme.accentRibbon, Color.TRANSPARENT},
                    new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            ensureShaders(w, h);

            // 4.8.4-car: the scenes below leave the paint at a low alpha (stars, reflections); reset it, or every draw
            // after the first laid the sky down at that alpha and the night themes turned grey.
            paint.setColor(Color.BLACK);
            paint.setAlpha(baseAlpha);
            paint.setStyle(Paint.Style.FILL);
            // Base sky + ambient dual radial lighting
            paint.setShader(skyShader);
            canvas.drawRect(b, paint);
            paint.setShader(glow1);
            canvas.drawRect(b, paint);
            paint.setShader(glow2);
            canvas.drawRect(b, paint);
            paint.setShader(null);

            switch (theme.style) {
                case STYLE_OCEAN_SUNSET:
                    drawOceanSunset(canvas, w, h);
                    break;
                case STYLE_ALULA_CANYON:
                    drawAlulaCanyon(canvas, w, h);
                    break;
                case STYLE_EMERALD_AURORA:
                    drawEmeraldAurora(canvas, w, h);
                    break;
                case STYLE_SARAWAT_PEAKS:
                    drawSarawatPeaks(canvas, w, h);
                    break;
                case STYLE_PEARL_DAYLIGHT:
                    drawPearlDaylight(canvas, w, h);
                    break;
                case STYLE_WARM_EDITORIAL:
                    break; // the canvas and its glow are the whole picture

                case STYLE_ROYAL_WAVES:
                default:
                    drawRoyalWaves(canvas, w, h);
                    break;
            }
        }

        private void drawOceanSunset(Canvas c, int w, int h) {
            float horizonY = h * 0.64f;
            // Warm glowing setting sun disc
            paint.setShader(new RadialGradient(w * 0.58f, horizonY - h * 0.04f, h * 0.22f,
                    new int[]{0xE6FFF7D6, 0x80FFB86C, Color.TRANSPARENT}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(w * 0.58f, horizonY - h * 0.04f, h * 0.22f, paint);
            paint.setShader(null);

            // Deep reflective ocean plane
            paint.setShader(new LinearGradient(0, horizonY, 0, h,
                    new int[]{0xDD1A3759, 0xF00B1C33, 0xFF050D1A}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, horizonY, w, h, paint);
            paint.setShader(null);

            // Shimmering golden sunlight reflections on water
            paint.setColor(0x55FFD88A);
            for (int i = 0; i < 9; i++) {
                float frac = i / 8f;
                float ry = horizonY + h * (0.025f + frac * 0.28f);
                float rw = w * (0.22f - frac * 0.14f);
                float rh = Math.max(2f, h * (0.005f + frac * 0.004f));
                oval.set(w * 0.58f - rw * 0.5f, ry, w * 0.58f + rw * 0.5f, ry + rh);
                c.drawRoundRect(oval, rh, rh, paint);
            }

            // Distant coastal silhouette on edges
            p1.reset();
            p1.moveTo(0, horizonY + h * 0.02f);
            p1.cubicTo(w * 0.14f, horizonY - h * 0.05f, w * 0.26f, horizonY + h * 0.01f, w * 0.36f, horizonY + h * 0.02f);
            p1.lineTo(0, horizonY + h * 0.02f);
            p1.close();
            paint.setColor(theme.groundFar);
            c.drawPath(p1, paint);
        }

        private void drawAlulaCanyon(Canvas c, int w, int h) {
            drawStars(c, w, h);
            // Luminous golden crescent moon (top-left atmospheric sky)
            float mx = w * 0.22f;
            float my = h * 0.24f;
            float mr = Math.min(w, h) * 0.055f;
            paint.setColor(0xE6FFF4D2);
            c.drawCircle(mx, my, mr, paint);
            paint.setColor(theme.skyColors[1]);
            c.drawCircle(mx + mr * 0.38f, my - mr * 0.14f, mr * 0.88f, paint);

            // Sculpted AlUla sandstone canyon mesas (flat-topped rock pillars)
            p1.reset();
            p1.moveTo(0, h * 0.72f);
            p1.lineTo(w * 0.12f, h * 0.58f);
            p1.lineTo(w * 0.24f, h * 0.58f);
            p1.lineTo(w * 0.30f, h * 0.74f);
            p1.lineTo(w * 0.66f, h * 0.76f);
            p1.lineTo(w * 0.74f, h * 0.54f);
            p1.lineTo(w * 0.90f, h * 0.55f);
            p1.lineTo(w, h * 0.68f);
            p1.lineTo(w, h);
            p1.lineTo(0, h);
            p1.close();
            paint.setColor(theme.groundFar);
            c.drawPath(p1, paint);

            // Sweeping foreground desert dune
            p2.reset();
            p2.moveTo(0, h * 0.84f);
            p2.cubicTo(w * 0.32f, h * 0.76f, w * 0.64f, h * 0.90f, w, h * 0.80f);
            p2.lineTo(w, h);
            p2.lineTo(0, h);
            p2.close();
            paint.setColor(theme.groundNear);
            c.drawPath(p2, paint);
        }

        private void drawEmeraldAurora(Canvas c, int w, int h) {
            drawStars(c, w, h);
            // Sweeping glowing emerald aurora curtains
            paint.setShader(ribbonShader);
            p1.reset();
            p1.moveTo(0, h * 0.38f);
            p1.cubicTo(w * 0.24f, h * 0.14f, w * 0.56f, h * 0.44f, w, h * 0.18f);
            p1.lineTo(w, h * 0.44f);
            p1.cubicTo(w * 0.58f, h * 0.64f, w * 0.26f, h * 0.34f, 0, h * 0.56f);
            p1.close();
            c.drawPath(p1, paint);

            p2.reset();
            p2.moveTo(0, h * 0.22f);
            p2.cubicTo(w * 0.34f, h * 0.42f, w * 0.72f, h * 0.14f, w, h * 0.34f);
            p2.lineTo(w, h * 0.46f);
            p2.cubicTo(w * 0.70f, h * 0.28f, w * 0.34f, h * 0.54f, 0, h * 0.36f);
            p2.close();
            c.drawPath(p2, paint);
            paint.setShader(null);

            // Tranquil emerald valley ridge
            p1.reset();
            p1.moveTo(0, h * 0.82f);
            p1.cubicTo(w * 0.30f, h * 0.72f, w * 0.65f, h * 0.88f, w, h * 0.76f);
            p1.lineTo(w, h);
            p1.lineTo(0, h);
            p1.close();
            paint.setColor(theme.groundNear);
            c.drawPath(p1, paint);
        }

        private void drawSarawatPeaks(Canvas c, int w, int h) {
            // Sharp dramatic mountain peaks
            p1.reset();
            p1.moveTo(0, h * 0.78f);
            p1.lineTo(w * 0.18f, h * 0.58f);
            p1.lineTo(w * 0.32f, h * 0.70f);
            p1.lineTo(w * 0.53f, h * 0.44f);
            p1.lineTo(w * 0.68f, h * 0.66f);
            p1.lineTo(w * 0.84f, h * 0.54f);
            p1.lineTo(w, h * 0.72f);
            p1.lineTo(w, h);
            p1.lineTo(0, h);
            p1.close();
            paint.setShader(new LinearGradient(0, h * 0.44f, 0, h, theme.groundFar, theme.groundNear, Shader.TileMode.CLAMP));
            c.drawPath(p1, paint);
            paint.setShader(null);

            // Soft golden mist band across valley
            paint.setShader(ribbonShader);
            c.drawRect(0, h * 0.62f, w, h * 0.84f, paint);
            paint.setShader(null);

            p2.reset();
            p2.moveTo(0, h * 0.86f);
            p2.lineTo(w * 0.28f, h * 0.74f);
            p2.lineTo(w * 0.62f, h * 0.84f);
            p2.lineTo(w * 0.90f, h * 0.73f);
            p2.lineTo(w, h * 0.80f);
            p2.lineTo(w, h);
            p2.lineTo(0, h);
            p2.close();
            paint.setColor(theme.groundNear);
            c.drawPath(p2, paint);
        }

        private void drawPearlDaylight(Canvas c, int w, int h) {
            // Soft sunlit concentric silk arcs
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, h * 0.004f));
            paint.setColor(0x45FFFFFF);
            float cx = w * 0.78f;
            float cy = h * 0.14f;
            for (int i = 1; i <= 4; i++) {
                c.drawCircle(cx, cy, Math.max(w, h) * (0.14f * i), paint);
            }
            paint.setStyle(Paint.Style.FILL);

            // Soft champagne dunes at bottom
            p1.reset();
            p1.moveTo(0, h * 0.78f);
            p1.cubicTo(w * 0.28f, h * 0.68f, w * 0.62f, h * 0.84f, w, h * 0.72f);
            p1.lineTo(w, h);
            p1.lineTo(0, h);
            p1.close();
            paint.setColor(theme.groundFar);
            c.drawPath(p1, paint);

            p2.reset();
            p2.moveTo(0, h * 0.88f);
            p2.cubicTo(w * 0.35f, h * 0.80f, w * 0.72f, h * 0.92f, w, h * 0.84f);
            p2.lineTo(w, h);
            p2.lineTo(0, h);
            p2.close();
            paint.setColor(theme.groundNear);
            c.drawPath(p2, paint);
        }

        private void drawRoyalWaves(Canvas c, int w, int h) {
            drawStars(c, w, h);
            // Flowing metallic gold & royal-blue silk ribbons
            paint.setShader(ribbonShader);
            p1.reset();
            p1.moveTo(0, h * 0.62f);
            p1.cubicTo(w * 0.25f, h * 0.38f, w * 0.60f, h * 0.74f, w, h * 0.36f);
            p1.lineTo(w, h * 0.44f);
            p1.cubicTo(w * 0.60f, h * 0.82f, w * 0.25f, h * 0.46f, 0, h * 0.70f);
            p1.close();
            c.drawPath(p1, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, h * 0.003f));
            paint.setShader(null);
            // 4.8.4-car: softer (was 0x66): the bright hairline crossing behind the cards read as a glitch.
            paint.setColor(0x38F5D07A);
            p2.reset();
            p2.moveTo(0, h * 0.64f);
            p2.cubicTo(w * 0.25f, h * 0.40f, w * 0.60f, h * 0.76f, w, h * 0.38f);
            c.drawPath(p2, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawStars(Canvas c, int w, int h) {
            for (float[] s : STARS) {
                int a = Math.round(s[3] * 255f);
                paint.setColor((a << 24) | 0x00FFF8E7);
                c.drawCircle(w * s[0], h * s[1], s[2], paint);
            }
        }

        @Override
        public void setAlpha(int alpha) { baseAlpha = alpha; invalidateSelf(); }
        @Override
        public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
        @Override
        public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ---------------------------------------------------------------- 5 Selectable Quran Player Styles

    // ---------------------------------------------------------------- 5 Architecturally Distinct Match Card Styles

    static int vividClubColor(int rgb, boolean top) {
        float[] hsv = new float[3];
        Color.RGBToHSV((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, hsv);
        if (hsv[1] < 0.28f || hsv[2] < 0.18f) {
            // Preserve authentic black / charcoal / white club kits (e.g., Al Shabab, Juventus, Real Madrid)
            if (hsv[2] > 0.78f) {
                hsv[0] = 42f;
                hsv[1] = 0.08f;
                hsv[2] = top ? 0.86f : 0.56f;
            } else {
                hsv[0] = 0f;
                hsv[1] = 0f;
                hsv[2] = top ? 0.24f : 0.09f;
            }
            return Color.HSVToColor(255, hsv);
        }
        hsv[1] = Math.min(0.95f, Math.max(0.68f, hsv[1] * 1.18f));
        hsv[2] = top ? Math.min(0.86f, Math.max(0.56f, hsv[2] * 1.18f))
                     : Math.min(0.54f, Math.max(0.28f, hsv[2] * 0.82f));
        return Color.HSVToColor(255, hsv);
    }

    static Drawable createMatchCardBg(String styleId, int homeCol, int awayCol, boolean live, boolean hilal, boolean rtl, float radiusPx, int strokePx) {
        return new MatchCardDrawable(styleId == null ? "clash" : styleId, homeCol, awayCol, live, hilal, rtl, radiusPx, Math.max(1, strokePx));
    }

    private static final class MatchCardDrawable extends Drawable {
        private final String styleId;
        private final int homeCol;
        private final int awayCol;
        private final boolean live;
        private final boolean hilal;
        private final boolean rtl;
        private final float radius;
        private final int stroke;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path clip = new Path();
        private final Path poly = new Path();
        private int alpha = 255;

        MatchCardDrawable(String styleId, int homeCol, int awayCol, boolean live, boolean hilal, boolean rtl, float radius, int stroke) {
            this.styleId = styleId;
            this.homeCol = homeCol & 0x00FFFFFF;
            this.awayCol = awayCol & 0x00FFFFFF;
            this.live = live;
            this.hilal = hilal;
            this.rtl = rtl;
            this.radius = radius;
            this.stroke = stroke;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            float half = stroke * 0.5f;
            rect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);
            clip.reset();
            clip.addRoundRect(rect, radius, radius, Path.Direction.CW);

            int rightCol = rtl ? homeCol : awayCol;
            int leftCol = rtl ? awayCol : homeCol;
            // 4.8.4-car: the border below leaves the paint at 33% alpha; reset it, or every draw after the first laid
            // the club colours down at a third of their strength (the pastel, washed-out match cards).
            paint.setColor(Color.BLACK);
            paint.setAlpha(alpha);

            canvas.save();
            canvas.clipPath(clip);

            if ("scorebug".equals(styleId)) {
                // 2. Broadcast Scorebug: Deep broadcast slate + dark header strip
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xEB111827);
                canvas.drawRect(rect, paint);
                paint.setColor(0xF5080D16);
                canvas.drawRect(rect.left, rect.top, rect.right, rect.top + h * 0.28f, paint);
                paint.setColor(0x22FFFFFF);
                canvas.drawRect(rect.left, rect.top + h * 0.28f, rect.right, rect.top + h * 0.28f + 1.5f, paint);
            } else if ("glass".equals(styleId)) {
                // 3. Versus Glass Glow: Dark frosted glass + twin radial team-color halos
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(new LinearGradient(0, 0, 0, h, 0xCC121A2C, 0xD90A0F1C, Shader.TileMode.CLAMP));
                canvas.drawRect(rect, paint);
                float haloR = Math.max(w * 0.34f, h * 0.65f);
                paint.setShader(new RadialGradient(w * 0.78f, h * 0.56f, haloR,
                        new int[]{(0x8C << 24) | rightCol, (0x26 << 24) | rightCol, Color.TRANSPARENT},
                        new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(rect, paint);
                paint.setShader(new RadialGradient(w * 0.22f, h * 0.56f, haloR,
                        new int[]{(0x8C << 24) | leftCol, (0x26 << 24) | leftCol, Color.TRANSPARENT},
                        new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(rect, paint);
                paint.setShader(new LinearGradient(0, 0, 0, h * 0.35f, 0x24FFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP));
                canvas.drawRect(rect.left, rect.top, rect.right, rect.top + h * 0.35f, paint);
                paint.setShader(null);
            } else if ("poster".equals(styleId)) {
                // 4. Stadium Poster: Vivid dual-team backdrop + dark frosted lower dock bar
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(new LinearGradient(0, 0, w, 0,
                        new int[]{(0xCC << 24) | leftCol, 0xD9101624, (0xCC << 24) | rightCol},
                        new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(rect, paint);
                paint.setShader(new LinearGradient(0, 0, 0, h,
                        new int[]{0x22FFFFFF, 0x38080D16, 0xB8070B14},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(rect, paint);
                paint.setShader(null);
                // Frosted lower bar
                float barTop = rect.top + h * 0.56f;
                paint.setColor(0xDE090E18);
                canvas.drawRect(rect.left, barTop, rect.right, rect.bottom, paint);
                paint.setColor(0x38FFFFFF);
                canvas.drawRect(rect.left, barTop, rect.right, barTop + 1.5f, paint);
            } else if ("led".equals(styleId)) {
                // 5. LED Stadium Scoreboard: Matte charcoal body + dual top color strips
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xF210131B);
                canvas.drawRect(rect, paint);
                float barH = Math.max(3.5f, h * 0.045f);
                float gap = Math.max(6f, w * 0.03f);
                paint.setColor((0xFF << 24) | leftCol);
                canvas.drawRect(rect.left + 8f, rect.top + 3f, w * 0.5f - gap * 0.5f, rect.top + 3f + barH, paint);
                paint.setColor((0xFF << 24) | rightCol);
                canvas.drawRect(w * 0.5f + gap * 0.5f, rect.top + 3f, rect.right - 8f, rect.top + 3f + barH, paint);
                // Subtle bottom progress track
                float trackY = rect.bottom - Math.max(5f, h * 0.055f);
                paint.setColor(0x28FFFFFF);
                canvas.drawRect(rect.left + 14f, trackY, rect.right - 14f, trackY + 2.5f, paint);
                if (live) {
                    paint.setColor(0xFFFFD27A);
                    canvas.drawRect(rect.left + 14f, trackY, rect.left + 14f + (w - 28f) * 0.65f, trackY + 2.5f, paint);
                }
            } else {
                // 1. Vivid Diagonal Clash Ticket: full-saturation jewel-tone club colors + glossy sheen (no muddy wash!)
                float slant = h * 0.30f;
                float cx = w * 0.50f;
                int lTop = vividClubColor(leftCol, true);
                int lBot = vividClubColor(leftCol, false);
                int rTop = vividClubColor(rightCol, true);
                int rBot = vividClubColor(rightCol, false);
                // Left polygon
                poly.reset();
                poly.moveTo(rect.left, rect.top);
                poly.lineTo(cx + slant * 0.5f, rect.top);
                poly.lineTo(cx - slant * 0.5f, rect.bottom);
                poly.lineTo(rect.left, rect.bottom);
                poly.close();
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(new LinearGradient(rect.left, rect.top, cx, rect.bottom, lTop, lBot, Shader.TileMode.CLAMP));
                canvas.drawPath(poly, paint);
                // Right polygon
                poly.reset();
                poly.moveTo(cx + slant * 0.5f, rect.top);
                poly.lineTo(rect.right, rect.top);
                poly.lineTo(rect.right, rect.bottom);
                poly.lineTo(cx - slant * 0.5f, rect.bottom);
                poly.close();
                paint.setShader(new LinearGradient(cx, rect.top, rect.right, rect.bottom, rTop, rBot, Shader.TileMode.CLAMP));
                canvas.drawPath(poly, paint);
                // Subtle top specular glass gleam (keeps colors vibrant!)
                paint.setShader(new LinearGradient(0, rect.top, 0, rect.top + h * 0.36f, 0x30FFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP));
                canvas.drawRect(rect.left, rect.top, rect.right, rect.top + h * 0.36f, paint);
                paint.setShader(null);
                // Crisp luminous diagonal seam
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(2.2f, h * 0.022f));
                paint.setColor(0xE6FFFFFF);
                canvas.drawLine(cx + slant * 0.5f, rect.top, cx - slant * 0.5f, rect.bottom, paint);
            }

            canvas.restore();

            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            int borderCol = live ? 0xE6FF4D5E : (hilal ? 0xCC38BDF8 : 0x55FFFFFF);
            paint.setColor(borderCol);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }

        @Override
        public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
        @Override
        public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
        @Override
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * Luxury Rotating 12-Point Islamic Geometric Rosette Disc (Classic Disc Quran Player).
     * Gently rotates at 60fps via hardware-accelerated View.ROTATION while playing,
     * and adapts its brushed gold/amber palette automatically to light and dark wallpapers.
     */
    static final class RosetteDiscView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path starPath = new Path();
        private ObjectAnimator spinAnim;
        private boolean lightTheme = true;
        private int accentColor = 0xFFB88428;

        RosetteDiscView(Context ctx) {
            super(ctx);
            stroke.setStyle(Paint.Style.STROKE);
        }

        void setThemeColors(boolean light, int goldAccent) {
            this.lightTheme = light;
            this.accentColor = goldAccent;
            invalidate();
        }

        void setSpinning(boolean playing) {
            if (playing) {
                if (spinAnim == null) {
                    spinAnim = ObjectAnimator.ofFloat(this, View.ROTATION, getRotation(), getRotation() + 360f);
                    spinAnim.setDuration(24_000L);
                    spinAnim.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                    spinAnim.setInterpolator(new android.view.animation.LinearInterpolator());
                    spinAnim.start();
                } else if (spinAnim.isPaused()) {
                    spinAnim.resume();
                } else if (!spinAnim.isRunning()) {
                    spinAnim.start();
                }
            } else if (spinAnim != null && spinAnim.isRunning()) {
                spinAnim.pause();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (spinAnim != null) {
                spinAnim.cancel();
                spinAnim = null;
            }
            super.onDetachedFromWindow();
        }

        /** 0 = the Quran star, 1 = the radio dial; any value between is a frame of the change. */
        private float morph = 0f;

        interface OnMorph {
            void onMorph(float m);
        }

        /** Told every frame of the change, so the card's words can fade with it. */
        OnMorph morphListener;

        float morph() {
            return morph;
        }

        void setMorph(float m) {
            morph = Math.max(0f, Math.min(1f, m));
            invalidate();
            if (morphListener != null) morphListener.onMorph(morph);
        }

        private android.animation.ValueAnimator morphAnim;

        /** Star (false) or dial (true): once, 0.45 s, from wherever the shape is now; then it rests. */
        void showDial(boolean dial, boolean animate) {
            float to = dial ? 1f : 0f;
            if (morphAnim != null) morphAnim.cancel();
            if (!animate || morph == to) {
                setMorph(to);
                return;
            }
            morphAnim = android.animation.ValueAnimator.ofFloat(morph, to);
            morphAnim.setDuration(Math.round(450 * Math.abs(to - morph)));
            morphAnim.setInterpolator(new android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f));
            morphAnim.addUpdateListener(a -> setMorph((float) a.getAnimatedValue()));
            morphAnim.start();
        }

        private static int mix(int a, int b, float t) {
            int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                    | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
        }

        private static int alpha(int color, float a) {
            return ((int) ((color >>> 24) * Math.max(0f, Math.min(1f, a))) << 24) | (color & 0x00FFFFFF);
        }

        /**
         * A 12-petal outline sampled finely: the valleys rise toward the tips as the morph grows, so the star rounds
         * itself into the dial's circle instead of vanishing and being replaced.
         */
        private void buildPetals(float cx, float cy, float outerR, float innerR) {
            starPath.reset();
            int steps = 288;
            for (int i = 0; i < steps; i++) {
                double a = (Math.PI * 2.0 * i) / steps - Math.PI / 2.0;
                double phase = ((double) i * 24 / steps) % 2.0; // 0 at a tip, 1 at a valley
                double tri = phase <= 1.0 ? phase : 2.0 - phase;
                float rad = (float) (outerR - (outerR - innerR) * tri);
                float x = cx + (float) Math.cos(a) * rad;
                float y = cy + (float) Math.sin(a) * rad;
                if (i == 0) starPath.moveTo(x, y);
                else starPath.lineTo(x, y);
            }
            starPath.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float m = morph;
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float r = Math.min(w, h) * 0.48f;
            int rgb = accentColor & 0x00FFFFFF;

            fill.setShader(new RadialGradient(cx, cy, r * 1.04f,
                    new int[]{(lightTheme ? 0x38000000 : 0x48000000) | rgb, 0x00000000},
                    new float[]{0.35f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r * 1.04f, fill);
            fill.setShader(null);

            // The outer ring: petals that round into the dial's edge.
            buildPetals(cx, cy, r * 0.96f, r * (0.80f + 0.16f * m));
            fill.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r,
                    lightTheme ? new int[]{0xFFE6C88C, 0xFFC59642, 0xFF9A6A1E}
                               : new int[]{0xFFFFE599, 0xFFD4A243, 0xFF8A5E19},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            fill.setAlpha(255);
            canvas.drawPath(starPath, fill);
            if (m > 0f) {
                // The dial's metal: a sweep of light round the face, laid over the star's gold as the morph grows.
                android.graphics.SweepGradient sweep = new android.graphics.SweepGradient(cx, cy,
                        new int[]{0xFFF7DC96, 0xFFD9A445, 0xFFB58226, 0xFFE7BF6A, 0xFFF7DC96}, null);
                android.graphics.Matrix rot = new android.graphics.Matrix();
                rot.setRotate(200f, cx, cy);
                sweep.setLocalMatrix(rot);
                fill.setShader(sweep);
                fill.setAlpha((int) (255 * m));
                canvas.drawPath(starPath, fill);
                fill.setAlpha(255);
            }
            fill.setShader(null);

            stroke.setStrokeWidth(Math.max(1.5f, r * 0.025f));
            stroke.setColor(lightTheme ? 0xCC7A5012 : 0xCCFFF3C4);
            canvas.drawPath(starPath, stroke);

            // The inner lattice of the star fades away.
            if (m < 1f) {
                canvas.save();
                canvas.rotate(15f, cx, cy);
                buildStarPath(cx, cy, r * 0.82f, r * 0.62f, 12);
                stroke.setStrokeWidth(Math.max(1.2f, r * 0.022f));
                stroke.setColor(alpha(lightTheme ? 0x99FFF8E7 : 0x8824190C, 1f - m));
                canvas.drawPath(starPath, stroke);
                canvas.restore();
            }

            // Circles: the outer one fades; the inner one stays as the rim round the button.
            int ringColor = lightTheme ? 0xB3FFF5DC : 0x99FFE599;
            stroke.setStrokeWidth(Math.max(1.1f, r * 0.018f));
            stroke.setColor(alpha(ringColor, 1f - m));
            canvas.drawCircle(cx, cy, r * 0.72f, stroke);
            stroke.setColor(ringColor);
            canvas.drawCircle(cx, cy, r * 0.56f, stroke);

            // The twelve spokes slide out to the edge and become the dial's long marks (both every 30 degrees).
            int tick = 0xA03C280A;
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setColor(mix(ringColor, tick, m));
            stroke.setStrokeWidth(Math.max(1.1f, r * (0.018f + 0.012f * m)));
            float s0 = r * (0.48f + 0.30f * m), s1 = r * (0.86f + 0.04f * m);
            for (int i = 0; i < 12; i++) {
                double a = (Math.PI * 2.0 * i) / 12.0;
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                canvas.drawLine(cx + cos * s0, cy + sin * s0, cx + cos * s1, cy + sin * s1, stroke);
            }
            // The short marks between them come in during the second half.
            float late = Math.max(0f, (m - 0.4f) / 0.6f);
            if (late > 0f) {
                stroke.setColor(alpha(tick, late));
                stroke.setStrokeWidth(Math.max(1f, r * 0.02f));
                for (int i = 0; i < 36; i++) {
                    if (i % 3 == 0) continue;
                    double a = (Math.PI * 2.0 * i) / 36.0;
                    float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                    canvas.drawLine(cx + cos * r * 0.84f, cy + sin * r * 0.84f, cx + cos * r * 0.90f, cy + sin * r * 0.90f, stroke);
                }
            }
            stroke.setStrokeCap(Paint.Cap.BUTT);
        }

        private void buildStarPath(float cx, float cy, float outerR, float innerR, int points) {
            starPath.reset();
            int total = points * 2;
            for (int i = 0; i < total; i++) {
                double a = (Math.PI * i) / points - Math.PI / 2.0;
                float rad = (i % 2 == 0) ? outerR : innerR;
                float x = cx + (float) Math.cos(a) * rad;
                float y = cy + (float) Math.sin(a) * rad;
                if (i == 0) starPath.moveTo(x, y);
                else starPath.lineTo(x, y);
            }
            starPath.close();
        }
    }
    /**
     * The sound wave under the disc: gold bars, tallest in the middle, that breathe while something plays and settle to
     * a quiet line when it stops. Drawn, not measured: reading the real sound would need the microphone permission.
     */
    static final class WaveView extends View {
        private static final int BARS = 31;
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean playing;
        private float amp = 0.08f;
        private long last;
        private int gold = 0xFFF0C66E;

        WaveView(Context ctx) {
            super(ctx);
            bar.setStrokeCap(Paint.Cap.ROUND);
        }

        void setThemeColors(boolean light, int gold) {
            this.gold = gold;
            invalidate();
        }

        void setPlaying(boolean on) {
            if (playing == on) return;
            playing = on;
            last = 0L;
            postInvalidateOnAnimation();
        }

        /** For pictures of the card: draw the wave as it is at this moment, and hold it there. */
        private long frozenAt = -1L;

        void freezeAt(long millis, float amplitude) {
            frozenAt = millis;
            amp = amplitude;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (frozenAt >= 0L) {
                drawBars(canvas, w, h, frozenAt / 1000.0);
                return;
            }
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
            float dt = last == 0L ? 0f : Math.min(0.1f, (now - last) / 1000f);
            last = now;
            float target = playing ? 1f : 0.08f;
            amp += (target - amp) * Math.min(1f, dt * 7f); // eases in a third of a second
            drawBars(canvas, w, h, now / 1000.0);
            if (playing || Math.abs(amp - target) > 0.005f) postInvalidateOnAnimation();
            else last = 0L;
        }

        private void drawBars(Canvas canvas, int w, int h, double t) {
            float step = w / (float) BARS;
            float bw = Math.max(2f, step * 0.46f);
            bar.setStrokeWidth(bw);
            float mid = h / 2f;
            for (int i = 0; i < BARS; i++) {
                double env = Math.pow(Math.sin(Math.PI * (i + 0.5) / BARS), 0.9);
                // Slow, long waves that travel across the bars: smooth at sixty frames, never a flicker.
                double lvl = 0.5 + 0.5 * (0.60 * Math.sin(t * 1.6 + i * 0.36) + 0.28 * Math.sin(t * 2.5 - i * 0.58)
                        + 0.12 * Math.sin(t * 3.7 + i * 0.95));
                float half = (float) (Math.max(bw * 0.5, (h * 0.5 - bw * 0.5) * env * (0.18 + 0.82 * lvl) * amp));
                float x = step * (i + 0.5f);
                int a = (int) (110 + 145 * env);
                bar.setColor((a << 24) | (gold & 0x00FFFFFF));
                canvas.drawLine(x, mid - half, x, mid + half, bar);
            }
        }
    }
}
