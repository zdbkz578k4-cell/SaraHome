package com.example.duohome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/**
 * 5.0.0-car: what is left of the backdrops: the design tokens (Metrics), the two themes of the new home (light by
 * day, sea blue by night) with the ink the pages read from them, and the Quran disc and the wave.
 */
final class CarBackdrops {
    static final String PREF_COLUMNS = "tv_grid_columns";
    static final String PREF_DAY_NIGHT_MODE = "tv_day_night_mode"; // auto | day | night
    /** What the quick menu's tile asked for, and the day or the night it was asked in (CarDeck.stretch). */
    static final String PREF_DAY_NIGHT_TAPPED = "tv_day_night_tapped";

    static final String DAY_ID = "sara_day";
    static final String NIGHT_ID = "sara_night";

    static final Theme DAY = new Theme(DAY_ID, "النهار", null, 0, true,
            new int[]{0xFFF3F6FA, 0xFFEEF2F7, 0xFFE9EEF4, 0xFFE6ECF3}, 0x332563EB, 0x22FB923C, 0x332563EB,
            0xFFE6ECF3, 0xFFDCE3EC,
            0xFF0F172A, 0xFF64748B, 0xFFE0700F,
            0xF2FFFFFF, 0xFFFFFFFF, 0x1A0F172A, 0xF2FFFFFF,
            0xFFFFFFFF, 0x1A0F172A, 0x0F0F172A,
            0x1F2563EB, 0xFF2563EB,
            0xFFFFFFFF, 0x1A0F172A, 0xFFE11D48);
    static final Theme NIGHT = new Theme(NIGHT_ID, "الليل", null, 0, false,
            new int[]{0xFF0B3B5C, 0xFF0C4A6E, 0xFF0D5E7E, 0xFF0E7490}, 0x3314B8A6, 0x22F97316, 0x3314B8A6,
            0xFF0C4A6E, 0xFF0B3B5C,
            0xFFFFFFFF, 0xCCFFFFFF, 0xFFFACC15,
            0xE60B3B5C, 0xF20B3B5C, 0x33FFFFFF, 0xCC0B3B5C,
            0x1FFFFFFF, 0x33FFFFFF, 0x14FFFFFF,
            0x33FACC15, 0xFFFACC15,
            0x260B3B5C, 0x33FFFFFF, 0xFFF43F5E);

    /** Light by day, sea blue by night (or as the settings fix it). */
    static String resolveThemeId(android.content.SharedPreferences prefs, long nowMs) {
        return CarDeck.isDay(prefs) ? DAY_ID : NIGHT_ID;
    }

    static Theme byId(String id) {
        return NIGHT_ID.equals(id) ? NIGHT : DAY;
    }

    static String name(Theme t) {
        return t == null ? "" : L10n.t(t.arabicName);
    }

    /** The plain backdrop behind the pages: the theme's four colours from top to bottom. */
    static Drawable createDrawable(Context context, Theme t, boolean thumbnail) {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, t.skyColors);
    }

    /** A frosted card: the tint over the backdrop with a hairline rim (no blur on the new home). */
    static Drawable createLiquidGlassDrawable(Context context, Theme t, int tintFill, int strokeColor, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(tintFill);
        d.setCornerRadius(radiusPx);
        if (strokeColor != Color.TRANSPARENT) d.setStroke(2, strokeColor);
        return d;
    }

    // ---------------------------------------------------------------- Design tokens (dp)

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

        /** For pictures of the card: draw the wave as it is at this moment, and hold it there. */
        private long frozenAt = -1L;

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
