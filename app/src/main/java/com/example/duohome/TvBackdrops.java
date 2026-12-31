package com.example.duohome;

import android.animation.AnimatorSet;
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
final class TvBackdrops {
    static final String PREF_TV_BG = "tv_backdrop_id";
    static final String PREF_TV_COLUMNS = "tv_grid_columns";
    static final String CUSTOM_BG_ID = "custom_phone_bg";
    static final String CUSTOM_BG_FILE = "tv_custom_bg.jpg";
    static final String PREF_DAY_NIGHT_MODE = "tv_day_night_mode"; // manual | auto | day | night
    static final String PREF_DAY_BG = "tv_day_bg";
    static final String PREF_NIGHT_BG = "tv_night_bg";

    /**
     * 4.13.0-tv: the background shown: the one chosen stays, the default otherwise (no day/night switch). Light or
     * dark, design B adapts to it ({@link WallTone}).
     */
    static String resolveThemeId(android.content.SharedPreferences prefs, long nowMs) {
        String id = prefs.getString(PREF_TV_BG, DEFAULT_ID);
        if (DAILY_ID.equals(id)) return dailyId(prefs, nowMs);
        if (SCENE_ID.equals(id)) return sceneId(prefs, nowMs);
        return byId(id).id;
    }

    /** Today's wallpaper of the library, whether or not «خلفية اليوم» is the choice. */
    static String dailyId(android.content.SharedPreferences prefs, long nowMs) {
        long[] times = prayers(prefs, nowMs);
        long fajr = times == null ? 0L : times[PrayerTimes.FAJR];
        return THEMES[dailyIndex(dailyDay(nowMs, fajr, Prayers.zone(prefs)), THEMES.length)].id;
    }

    private static long[] prayers(android.content.SharedPreferences prefs, long nowMs) {
        try {
            return Prayers.timesFor(prefs, nowMs);
        } catch (Exception e) {
            Quiet.log("TvBackdrops:times", e);
            return null;
        }
    }

    // ---------------------------------------------------------------- 4.18.0-tv: the sky that follows the day

    /** The choice «سماء سارة»: one place in three lights (night, dusk, day), by the prayer times of the owner's city. */
    static final String SCENE_ID = "sara_sky";
    static final int NIGHT = 0, DUSK = 1, DAY = 2;
    /** The warm light: from Fajr until this long after sunrise, and from this long before Maghrib until Isha. */
    static final long AFTER_SUNRISE_MS = 30 * 60_000L, BEFORE_MAGHRIB_MS = 60 * 60_000L;

    /** Pure: the light of a moment, from that day's {@code times} (PrayerTimes' order). */
    static int light(long[] times, long now) {
        if (now < times[PrayerTimes.FAJR] || now >= times[PrayerTimes.ISHA]) return NIGHT;
        return now >= times[PrayerTimes.SUNRISE] + AFTER_SUNRISE_MS && now < times[PrayerTimes.MAGHRIB] - BEFORE_MAGHRIB_MS
                ? DAY : DUSK;
    }

    static String sceneId(android.content.SharedPreferences prefs, long nowMs) {
        long[] times = prayers(prefs, nowMs);
        return SCENES[times == null || times.length <= PrayerTimes.ISHA ? NIGHT : light(times, nowMs)].id;
    }

    static boolean scene(android.content.SharedPreferences prefs) {
        return SCENE_ID.equals(prefs.getString(PREF_TV_BG, DEFAULT_ID));
    }

    static void pickScene(android.content.SharedPreferences prefs) {
        prefs.edit().putString(PREF_DAY_NIGHT_MODE, "manual").putString(PREF_TV_BG, SCENE_ID).apply();
        invalidateGlassCache();
    }

    /** The wallpaper changes by itself (each day, or with the light): it fades in slowly. */
    static boolean moves(android.content.SharedPreferences prefs) {
        return daily(prefs) || scene(prefs);
    }

    /** 4.16.0-tv: «خلفية اليوم»: a different wallpaper of the library each day, changing at Fajr. */
    static final String DAILY_ID = "daily";

    static void pickDaily(android.content.SharedPreferences prefs) {
        prefs.edit().putString(PREF_DAY_NIGHT_MODE, "manual").putString(PREF_TV_BG, DAILY_ID).apply();
        invalidateGlassCache();
    }

    static boolean daily(android.content.SharedPreferences prefs) {
        return DAILY_ID.equals(prefs.getString(PREF_TV_BG, DEFAULT_ID));
    }

    /** Pure: the day the wallpaper belongs to: today's local date from Fajr on, yesterday's before it. */
    static long dailyDay(long nowMs, long fajrTodayMs, java.util.TimeZone zone) {
        long day = Math.floorDiv(nowMs + zone.getOffset(nowMs), 86400000L);
        return fajrTodayMs > 0L && nowMs < fajrTodayMs ? day - 1 : day;
    }

    /** Pure: the wallpaper of a day: every one in turn, five apart, so two days running are seldom alike. */
    static int dailyIndex(long day, int count) {
        int stride = 5;
        while (gcd(stride, count) != 1) stride++;
        return (int) Math.floorMod(day * stride, (long) count);
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    /** A background is chosen once and shows at once and stays. */
    static void pick(android.content.SharedPreferences prefs, Theme t) {
        prefs.edit().putString(PREF_DAY_NIGHT_MODE, "manual").putString(PREF_TV_BG, t.id).apply();
        invalidateGlassCache();
    }

    static final int STYLE_OCEAN_SUNSET = 0;
    static final int STYLE_ALULA_CANYON = 1;
    static final int STYLE_EMERALD_AURORA = 2;
    static final int STYLE_SARAWAT_PEAKS = 3;
    static final int STYLE_PEARL_DAYLIGHT = 4;
    static final int STYLE_ROYAL_WAVES = 5;
    static final int STYLE_SARA_IDENTITY = 40; // glows only, drawn by the shared sky/glow pass
    /** 4.7.0-car: warm editorial minimalism. Alabaster canvas, one smoky taupe glow in the top-right corner. */
    static final int STYLE_WARM_EDITORIAL = 6;
    /** 4.18.0-tv: the default is the sky that follows the day (it was «ليل قوقل», which stays in the library). */
    static final String DEFAULT_ID = SCENE_ID;

    static boolean isEditorial(Theme t) {
        return t != null && t.style == STYLE_WARM_EDITORIAL;
    }

    // ---------------------------------------------------------------- Design tokens (dp)

    static final class Metrics {

        static final float R_CARD = Ds.R_CARD; // 4.17.0-tv: 16, concentric inside the dock's 32
        static final float R_PILL = 12f;

        static final float STROKE_HAIRLINE = 1f;
        static final float STROKE_FOCUS = 2.5f;
        static final float SCALE_TILE = 1.05f; // 4.18.0-tv: the ring stands outside the tile, 12 between two (it was 1.055)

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

        int focusStroke() {
            return Math.max(2, px(STROKE_FOCUS));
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

        void animateFocus(View v, float targetScale, float elevationDp) {
            ObjectAnimator sx = ObjectAnimator.ofFloat(v, "scaleX", targetScale);
            ObjectAnimator sy = ObjectAnimator.ofFloat(v, "scaleY", targetScale);
            AnimatorSet set = new AnimatorSet();
            // 4.8.2: a fast start then settle (the 4.8.0 spring took ~330 ms and focus trailed the remote).
            // 4.15.0-tv: the home's one curve (Soft): 180 ms in, 130 ms out; the shadow grows with the size.
            // "Remove animations" still jumps to the end.
            boolean in = targetScale > 1f;
            set.playTogether(sx, sy, ObjectAnimator.ofFloat(v, "elevation", px(elevationDp)));
            // 4.16.0-tv: growing settles like a spring; shrinking keeps the gentle curve.
            set.setDuration(Soft.growMs(v.getContext(), in));
            set.setInterpolator(Soft.growCurve(in));
            set.start();
        }
    }

    // ---------------------------------------------------------------- Adaptive Backdrop Themes

    static final class Theme {
        final String id;
        final String arabicName;

        /** The name in the interface language (4.14.2-tv: worked out when shown, so a language change needs no restart). */
        String name() {
            return Lang.t(arabicName);
        }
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
        /** 4.18.0-tv: the soft shade behind the clock and behind the top icons of a sky picture (0: a plain wallpaper). */
        int clockShade, iconShade;

        /** A sky of «سماء سارة»: made for white words, whatever its measured light. */
        boolean sky() {
            return clockShade != 0;
        }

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
    }

    /**
     * 4.13.0-tv: a design-B wallpaper — dark, quiet where the hero's words and the chips sit, its light wave low
     * behind the glass dock. {@code accent} tints the few accents the home still takes from the theme.
     */
    private static Theme wave(String id, String arabicName, String assetPath, int[] sky, int accent) {
        return new Theme(
                id, arabicName, assetPath, STYLE_SARAWAT_PEAKS, false,
                sky, (accent & 0x00FFFFFF) | 0x55000000, 0x334285F4, 0x22FFFFFF, 0xCC121826, 0xF0090D16,
                Color.WHITE, 0xD9E8EAF0, accent,
                0x700B101C, 0x8C0E1424, 0x33FFFFFF, 0x62080C16,
                0x24FFFFFF, 0x38FFFFFF, 0x1AFFFFFF,
                (accent & 0x00FFFFFF) | 0x4C000000, (accent & 0x00FFFFFF) | 0xE6000000,
                0x780C1220, 0x33FFFFFF, 0xFFFF5C6C
        );
    }

    /**
     * 4.13.0-tv: a light design-B wallpaper. The stage measures every wallpaper ({@link WallTone}) and gives each part
     * dark words where it is light; these two show it.
     */
    private static Theme waveLight(String id, String arabicName, String assetPath, int[] sky, int accent) {
        return new Theme(
                id, arabicName, assetPath, STYLE_PEARL_DAYLIGHT, true,
                sky, 0x80FFFFFF, 0x334285F4, 0x50FFFFFF, 0x45B0854F, 0x668C6030,
                0xFF0C0F17, 0xFF2B3040, accent,
                0xCCFFFFFF, 0xE6FFFFFF, 0x1F000000, 0xB8FFFFFF,
                0xB8FFFFFF, 0x33000000, 0x99FFFFFF,
                (accent & 0x00FFFFFF) | 0x33000000, (accent & 0x00FFFFFF) | 0xCC000000,
                0xD8FFFFFF, 0x1F000000, 0xFFD92638
        );
    }

    /**
     * 4.18.0-tv: «سماء سارة»: the pictures were made for this home with an image model (Nano Banana, 1 January 2027);
     * the empty sky is where the clock stands. In the order of {@link #NIGHT}, {@link #DUSK}, {@link #DAY}.
     */
    static final Theme[] SCENES = {
            sky("sara_night", "سماء سارة: الليل", new int[]{0xFF0A1024, 0xFF101A34, 0xFF0E1526, 0xFF0A0910}, 0x66050919, 0),
            sky("sara_dusk", "سماء سارة: الغروب", new int[]{0xFF2A2350, 0xFF6A3F5C, 0xFF3A2230, 0xFF0A0910}, 0x551A163A, 0),
            sky("sara_day", "سماء سارة: النهار", new int[]{0xFF2F78B0, 0xFF7FB2CF, 0xFF6A5A48, 0xFF0A0910}, 0x800A2C4C, 0xB3123A5C)
    };

    private static Theme sky(String id, String arabicName, int[] sky, int clockShade, int iconShade) {
        Theme t = wave(id, arabicName, "tv_bg/" + id + ".jpg", sky, Ds.ACCENT);
        t.clockShade = clockShade;
        t.iconShade = iconShade;
        return t;
    }

    /** 4.13.0-tv: design B's wallpapers (the old photos, patterns and drawn themes were removed). */
    static final Theme[] THEMES = {
            wave("b_google_night", "ليل قوقل", "tv_bg/b_google_night.jpg",
                    new int[]{0xFF0E121E, 0xFF0C0F18, 0xFF0A0C14, 0xFF090B12}, 0xFF8AB4F8),
            wave("b_deep_blue", "العمق الأزرق", "tv_bg/b_deep_blue.jpg",
                    new int[]{0xFF0A1228, 0xFF09101F, 0xFF070B17, 0xFF060914}, 0xFF8AB4F8),
            wave("b_dusk", "شفق دافئ", "tv_bg/b_dusk.jpg",
                    new int[]{0xFF1A0E1A, 0xFF150C15, 0xFF0F0A10, 0xFF0A080E}, 0xFFFDD663),
            wave("b_emerald", "زمرد هادئ", "tv_bg/b_emerald.jpg",
                    new int[]{0xFF081A18, 0xFF07150F, 0xFF06100F, 0xFF050C0D}, 0xFF81C995),
            wave("b_light_lines", "خطوط الضوء", "tv_bg/b_light_lines.jpg",
                    new int[]{0xFF0C0E16, 0xFF0B0D14, 0xFF090B11, 0xFF08090E}, 0xFF8AB4F8),
            wave("b_aurora", "شفق الألوان الأربعة", "tv_bg/b_aurora.jpg",
                    new int[]{0xFF0B0D16, 0xFF0A0C13, 0xFF08090F, 0xFF07080D}, 0xFFF28B82),
            waveLight("b_morning", "صباح قوقل (فاتح)", "tv_bg/b_morning.jpg",
                    new int[]{0xFFF7F8FB, 0xFFF0F2F7, 0xFFE9EDF4, 0xFFE4E9F1}, 0xFF1A73E8),
            waveLight("b_sand", "رمل الصباح (فاتح)", "tv_bg/b_sand.jpg",
                    new int[]{0xFFF8F3EA, 0xFFF2EADD, 0xFFECE2D1, 0xFFE6DAC6}, 0xFFB06000),
            // Photographs (Unsplash License: free to use, no attribution needed), cropped to 1920x1080. Some are light
            // above and dark below; WallTone gives each part of the home the words its own patch of the photo needs.
            wave("p_peaks_stars", "قمم تحت النجوم", "tv_bg/p_peaks_stars.jpg",
                    new int[]{0xFF203C69, 0xFF7877A5, 0xFF626D85, 0xFF0C1A27}, 0xFFC58AF9),
            wave("p_earth_night", "الأرض ليلًا", "tv_bg/p_earth_night.jpg",
                    new int[]{0xFF010101, 0xFF1C222E, 0xFF282B35, 0xFF0D1522}, 0xFF8AB4F8),
            wave("p_red_ridges", "جبال الغروب", "tv_bg/p_red_ridges.jpg",
                    new int[]{0xFF445169, 0xFF1E192B, 0xFF161224, 0xFF040810}, 0xFFF28B82),
            waveLight("p_dunes", "كثبان الصحراء", "tv_bg/p_dunes.jpg",
                    new int[]{0xFF91969E, 0xFFC7C5B7, 0xFFA87E5F, 0xFFA67450}, 0xFFB06000),
            waveLight("p_misty_valley", "وادي الضباب", "tv_bg/p_misty_valley.jpg",
                    new int[]{0xFFCCD5DA, 0xFF92A7B4, 0xFF47626F, 0xFF636C6D}, 0xFF1E8E3E),
            waveLight("p_sunrise_beach", "شاطئ الشروق", "tv_bg/p_sunrise_beach.jpg",
                    new int[]{0xFFBBC6C4, 0xFFBCBBB1, 0xFFA7AFA7, 0xFFC8B8AF}, 0xFF1A73E8)
    };

    private static final Theme CUSTOM_THEME = wave(CUSTOM_BG_ID, "خلفية مخصصة", null,
            new int[]{0xFF0E121E, 0xFF0C0F18, 0xFF0A0C14, 0xFF090B12}, 0xFF8AB4F8);
    private static String cachedGlassKey;
    private static Bitmap cachedGlassBmp;

    static void invalidateGlassCache() {
        cachedGlassKey = null;
        cachedGlassBmp = null;
    }

    static Theme byId(String id) {
        if (CUSTOM_BG_ID.equals(id)) return CUSTOM_THEME;
        if (id != null) {
            for (Theme t : THEMES) {
                if (t.id.equals(id)) return t;
            }
            for (Theme t : SCENES) {
                if (t.id.equals(id)) return t;
            }
        }
        return THEMES[0];
    }

    static Drawable createDrawable(final Theme t) {
        return new ScenicDrawable(t);
    }

    static Drawable createDrawable(Context context, final Theme t, boolean thumbnail) {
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
        if (context != null && t.assetPath != null) {
            Bitmap bmp = decodeAsset(context, t.assetPath, thumbnail ? 4 : 1);
            if (bmp != null) {
                if (t.sky() && !thumbnail) {
                    return new SkyDrawable(bmp, t, context.getResources().getConfiguration().getLayoutDirection()
                            == View.LAYOUT_DIRECTION_RTL);
                }
                return new PhotoBackdropDrawable(bmp, thumbnail, t.light);
            }
        }
        return new ScenicDrawable(t);
    }

    /**
     * Pre-Baked Liquid Glass (Aerial TV technique):
     * Renders the active backdrop once into a 320x180 bitmap, applies a fast 2-pass box blur (~4ms),
     * and caches it statically (~230 KB RAM) so every glass card draws via BitmapShader at 60fps.
     */
    static Bitmap getPreBakedGlassBitmap(Context context, Theme t) {
        if (context == null || t == null) return null;
        String key = t.id;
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

            paint.setShader(new LinearGradient(0, rect.top, 0, rect.top + h * 0.42f,
                    light ? 0x48FFFFFF : 0x22FFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP));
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

    private static void fastBoxBlur(Bitmap bmp, int radius) {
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

    static Bitmap decodeAsset(Context context, String path, int sampleSize) {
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
     * 4.18.0-tv: a sky picture with its three shades: rising from the bottom under the dock's names, behind the clock at
     * the reading side, and (by day) behind the top icons at the other side.
     */
    private static final class SkyDrawable extends Drawable {
        private final Bitmap bmp;
        private final Theme theme;
        private final boolean rtl;
        private final Paint picture = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect src = new Rect();
        private Shader ground, clock, icons;
        private int alpha = 255;

        SkyDrawable(Bitmap bmp, Theme theme, boolean rtl) {
            this.bmp = bmp;
            this.theme = theme;
            this.rtl = rtl;
        }

        @Override
        protected void onBoundsChange(Rect b) {
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float scale = Math.max(w / (float) bmp.getWidth(), h / (float) bmp.getHeight());
            int cw = Math.min(bmp.getWidth(), Math.round(w / scale)), ch = Math.min(bmp.getHeight(), Math.round(h / scale));
            int sx = (bmp.getWidth() - cw) / 2, sy = (bmp.getHeight() - ch) / 2;
            src.set(sx, sy, sx + cw, sy + ch);
            ground = new LinearGradient(0, h, 0, h * 0.46f, Soft.fade(0xE60A0910), null, Shader.TileMode.CLAMP);
            clock = spot(theme.clockShade, rtl ? w : 0, h * 0.24f, w * 0.547f, h * 0.593f);
            icons = theme.iconShade == 0 ? null : spot(theme.iconShade, rtl ? 0 : w, 0, w * 0.396f, h * 0.278f);
        }

        /** An oval light of {@code color} fading to nothing. */
        private static Shader spot(int color, float cx, float cy, float rx, float ry) {
            RadialGradient g = new RadialGradient(0, 0, 1f, Soft.fade(color), null, Shader.TileMode.CLAMP);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(rx, ry);
            m.postTranslate(cx, cy);
            g.setLocalMatrix(m);
            return g;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty() || bmp.isRecycled()) return;
            canvas.drawBitmap(bmp, src, b, picture);
            for (Shader s : new Shader[]{ground, clock, icons}) {
                if (s == null) continue;
                shade.setShader(s);
                canvas.drawRect(b, shade);
            }
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            picture.setAlpha(a);
            shade.setAlpha(a);
        }

        @Override public int getAlpha() { return alpha; }
        @Override public void setColorFilter(ColorFilter cf) { picture.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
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
                    : theme.style == STYLE_ROYAL_WAVES ? w * 0.75f
                    : theme.style == STYLE_SARA_IDENTITY ? w * 0.86f : w * 0.58f;
            float gy = theme.style == STYLE_OCEAN_SUNSET ? h * 0.56f
                    : theme.style == STYLE_ALULA_CANYON ? h * 0.24f
                    : theme.style == STYLE_PEARL_DAYLIGHT ? h * 0.16f
                    : theme.style == STYLE_SARA_IDENTITY ? h * 0.10f : h * 0.36f;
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
                case STYLE_SARA_IDENTITY:
                    break; // the canvas and its glows are the whole picture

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
            paint.setColor(0x66F5D07A);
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
        public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override
        public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
        @Override
        public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ---------------------------------------------------------------- 5 Selectable Quran Player Styles

    // ---------------------------------------------------------------- 5 Architecturally Distinct Match Card Styles

}
