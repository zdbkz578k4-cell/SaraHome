package com.example.duohome;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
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

        /** Kept for the pages that ask: no drawn scene any more. */
        final boolean scene = false;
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
