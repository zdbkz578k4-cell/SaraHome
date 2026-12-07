package com.example.duohome;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.View;
import android.view.animation.PathInterpolator;

import java.util.WeakHashMap;

/**
 * [agent-tv-ui-research] TV motion & focus toolkit for Sara Home TV (framework Views only, minSdk 26).
 *
 * Not wired in yet. Typical use (e.g. in TvHome.focusGrow or a future SaraTvUi):
 * <pre>
 *   SaraTvMotion.Spec spec = SaraTvMotion.Spec.card(ctx);          // or .icon(ctx) / .wide(ctx)
 *   SaraTvMotion.attachFocus(tile, spec);                           // chains any existing focus listener
 *   // rows: use SaraTvMotion.KeylineHorizontalScrollView instead of HorizontalScrollView
 *   // or call SaraTvMotion.scrollToKeyline(hsv, focusedChild, keylinePx) from a focus listener.
 * </pre>
 * Reduce motion: honours Settings.Global.ANIMATOR_DURATION_SCALE ("Remove animations" sets it to 0):
 * scale/glow change instantly, tilt and ambient loops are disabled. Low-RAM devices
 * (ActivityManager.isLowRamDevice) get no tilt and a lighter glow. A FrameBudget watchdog can degrade
 * further at runtime when frames are being dropped.
 */
final class SaraTvMotion {

    private SaraTvMotion() { }

    // ------------------------------------------------------------------ easing tokens (M3 cubic-beziers)

    /** M3 "emphasized decelerate": focus gained, elements entering. */
    static final TimeInterpolator EASE_IN_FOCUS = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    /** M3 "emphasized accelerate": focus lost, elements leaving. */
    static final TimeInterpolator EASE_OUT_FOCUS = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);

    // Durations (ms, before the system animator scale which ValueAnimator applies by itself).
    static final long DUR_FOCUS_IN = 180L;
    static final long DUR_FOCUS_OUT = 130L;

    // ------------------------------------------------------------------ environment / policy

    /** System animator duration scale (developer option or accessibility "Remove animations"). */
    static float animatorScale(Context c) {
        try {
            return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (Throwable t) {
            return 1f;
        }
    }

    /** True when the user disabled animations: no decorative motion at all. */
    static boolean reduceMotion(Context c) {
        return animatorScale(c) == 0f || !ValueAnimator.areAnimatorsEnabled();
    }

    static boolean lowRam(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        return am != null && am.isLowRamDevice();
    }

    /** Decorative effects (tilt, ambient drift, animated glow) allowed right now. */
    static boolean richMotion(Context c) {
        return !reduceMotion(c) && !lowRam(c) && !FrameBudget.degraded;
    }

    // ------------------------------------------------------------------ hand-written spring

    /**
     * Damped spring (mass 1) as a TimeInterpolator, so it can drive a normal ValueAnimator.
     * Use {@link #durationMs()} as the animator duration. dampingRatio < 1 gives a small overshoot.
     * Compose M3 tokens (approx.): standard spatial 0.9/700, expressive spatial 0.8/380, effects 1.0/1600.
     */
    static final class Spring implements TimeInterpolator {
        final float zeta;
        final float omega;
        final long durationMs;

        Spring(float dampingRatio, float stiffness) {
            zeta = Math.max(0.1f, dampingRatio);
            omega = (float) Math.sqrt(Math.max(1f, stiffness));
            double settle = -Math.log(0.002) / (Math.min(zeta, 1f) * omega); // seconds to ~0.2 %
            durationMs = Math.max(100L, Math.min(900L, Math.round(settle * 1000.0)));
        }

        long durationMs() {
            return durationMs;
        }

        @Override
        public float getInterpolation(float input) {
            if (input >= 1f) return 1f;
            double t = input * durationMs / 1000.0;
            if (zeta < 1f) {
                double wd = omega * Math.sqrt(1.0 - zeta * zeta);
                double env = Math.exp(-zeta * omega * t);
                return (float) (1.0 - env * (Math.cos(wd * t) + (zeta * omega / wd) * Math.sin(wd * t)));
            }
            return (float) (1.0 - Math.exp(-omega * t) * (1.0 + omega * t));
        }
    }

    /** Focus spring: quick, ~1.5 % overshoot, ~0.3 s settle. */
    static final Spring SPRING_FOCUS = new Spring(0.82f, 520f);

    // ------------------------------------------------------------------ focus spec

    static final class Spec {
        float scale = 1.06f;
        float liftDp = 8f;            // translationZ on focus
        int glowColor = 0xFFFF7A6B;   // coral
        int glowColor2 = 0xFF4C6FFF;  // cobalt (gradient end of the ring)
        float ringDp = 2.5f;          // focus ring stroke
        float radiusDp = 18f;         // must match the card's corner radius
        float tiltDeg = 0f;           // 0 = no parallax tilt; 2..4 is plenty on TV
        boolean useSpring = true;
        float density;

        Spec(Context c) {
            density = c.getResources().getDisplayMetrics().density;
            boolean rich = richMotion(c);
            if (!rich) {
                tiltDeg = 0f;
                useSpring = !reduceMotion(c);
            }
            if (lowRam(c)) liftDp = 4f;
        }

        /** Poster / content cards in home rows. */
        static Spec card(Context c) {
            Spec s = new Spec(c);
            s.scale = 1.08f;
            s.tiltDeg = richMotion(c) ? 3f : 0f;
            return s;
        }

        /** App icons in the app grid. */
        static Spec icon(Context c) {
            Spec s = new Spec(c);
            s.scale = 1.10f;
            s.radiusDp = 20f;
            s.liftDp = 10f;
            return s;
        }

        /** Buttons / chips: no scale growth beyond 1.05, ring does the work. */
        static Spec button(Context c) {
            Spec s = new Spec(c);
            s.scale = 1.05f;
            s.liftDp = 4f;
            s.radiusDp = 999f;
            return s;
        }

        int px(float dp) {
            return Math.round(dp * density);
        }
    }

    // ------------------------------------------------------------------ focus ring drawable (foreground)

    /** Gradient coral to cobalt ring + soft inner edge glow, alpha driven by focus level 0..1. */
    static final class FocusRing extends Drawable {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Spec spec;
        private float level;

        FocusRing(Spec spec) {
            this.spec = spec;
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(spec.px(spec.ringDp));
            halo.setStyle(Paint.Style.STROKE);
            halo.setStrokeWidth(spec.px(spec.ringDp) * 3.2f);
        }

        void setLevel01(float l) {
            level = Math.max(0f, Math.min(1f, l));
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            ring.setShader(new android.graphics.LinearGradient(b.right, b.top, b.left, b.bottom,
                    spec.glowColor, spec.glowColor2, android.graphics.Shader.TileMode.CLAMP));
            halo.setShader(ring.getShader());
        }

        @Override
        public void draw(Canvas c) {
            if (level <= 0.01f) return;
            Rect b = getBounds();
            float inset = ring.getStrokeWidth() / 2f;
            float rad = Math.min(spec.px(spec.radiusDp), Math.min(b.width(), b.height()) / 2f);
            halo.setAlpha(Math.round(46 * level));
            r.set(b.left + halo.getStrokeWidth() / 2f, b.top + halo.getStrokeWidth() / 2f,
                    b.right - halo.getStrokeWidth() / 2f, b.bottom - halo.getStrokeWidth() / 2f);
            c.drawRoundRect(r, rad, rad, halo);
            ring.setAlpha(Math.round(255 * level));
            r.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            c.drawRoundRect(r, rad, rad, ring);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ------------------------------------------------------------------ focus animator

    private static final WeakHashMap<View, ValueAnimator> RUNNING = new WeakHashMap<>();
    private static final WeakHashMap<View, float[]> LEVEL = new WeakHashMap<>();

    static void animateFocus(final View v, final FocusRing ring, final Spec spec, final boolean on, final float tiltFrom) {
        ValueAnimator old = RUNNING.remove(v);
        if (old != null) old.cancel();
        float[] lv = LEVEL.get(v);
        if (lv == null) { lv = new float[]{0f}; LEVEL.put(v, lv); }
        final float[] level = lv;
        final float start = level[0];
        final float end = on ? 1f : 0f;
        final float liftPx = spec.px(spec.liftDp);
        final Drawable bg = v.getBackground();

        if (reduceMotion(v.getContext())) {
            level[0] = end;
            apply(v, ring, bg, spec, end, liftPx, 0f);
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        if (on && spec.useSpring) {
            a.setDuration(SPRING_FOCUS.durationMs());
            a.setInterpolator(SPRING_FOCUS);
        } else {
            a.setDuration(on ? DUR_FOCUS_IN : DUR_FOCUS_OUT);
            a.setInterpolator(on ? EASE_IN_FOCUS : EASE_OUT_FOCUS);
        }
        a.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            float l = start + (end - start) * f;           // may overshoot slightly with the spring
            level[0] = Math.max(0f, Math.min(1f, l));
            float tilt = tiltFrom * (1f - Math.min(1f, f));
            apply(v, ring, bg, spec, l, liftPx, tilt);
        });
        RUNNING.put(v, a);
        a.start();
    }

    private static void apply(View v, FocusRing ring, Drawable bg, Spec spec, float l, float liftPx, float tilt) {
        float s = 1f + (spec.scale - 1f) * l;
        v.setScaleX(s);
        v.setScaleY(s);
        v.setTranslationZ(liftPx * Math.max(0f, l));
        v.setRotationY(tilt);
        ring.setLevel01(l);
        if (bg instanceof SaraTvGlass.GlassDrawable) ((SaraTvGlass.GlassDrawable) bg).setFocusLevel(l);
    }

    // ------------------------------------------------------------------ frame budget watchdog

    /**
     * Counts slow frames while animations run. If more than 25 % of frames in a 2 s window take
     * longer than 1.5 x the vsync interval, sets {@link #degraded}: richMotion() then returns false
     * (no tilt, no ambient drift) for the rest of the process. Samples at most 20 s per start().
     * Call start() from onResume, stop() from onPause.
     */
    static final class FrameBudget implements Choreographer.FrameCallback {
        static volatile boolean degraded;
        private static FrameBudget instance;
        private long lastNs;
        private long windowStartNs;
        private int frames;
        private int slow;
        private int windows;
        private boolean running;
        private final long budgetNs;

        private FrameBudget(Context c) {
            float hz = 60f;
            try {
                android.view.Display d = ((android.hardware.display.DisplayManager)
                        c.getSystemService(Context.DISPLAY_SERVICE)).getDisplay(android.view.Display.DEFAULT_DISPLAY);
                if (d != null && d.getRefreshRate() > 20f) hz = d.getRefreshRate();
            } catch (Throwable ignored) { }
            budgetNs = (long) (1_000_000_000L / hz * 1.5f);
        }

        static void start(Context c) {
            if (instance == null) instance = new FrameBudget(c.getApplicationContext());
            if (instance.running || degraded) return;
            instance.running = true;
            instance.lastNs = 0L;
            instance.windows = 0;
            Choreographer.getInstance().postFrameCallback(instance);
        }

        static void stop() {
            if (instance != null && instance.running) {
                instance.running = false;
                Choreographer.getInstance().removeFrameCallback(instance);
            }
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running) return;
            if (lastNs != 0L) {
                long dt = frameTimeNanos - lastNs;
                if (dt < 250_000_000L) {        // ignore idle gaps (nothing animating)
                    frames++;
                    if (dt > budgetNs) slow++;
                }
            } else {
                windowStartNs = frameTimeNanos;
            }
            lastNs = frameTimeNanos;
            if (frameTimeNanos - windowStartNs > 2_000_000_000L) {
                if (frames > 30 && slow * 4 > frames) {
                    degraded = true;
                    stop();
                    return;
                }
                frames = 0;
                slow = 0;
                windowStartNs = frameTimeNanos;
                if (++windows >= 10) {          // 20 s sampled: stop waking every vsync (power)
                    stop();
                    return;
                }
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    /** Helper for docs/tests: colour with alpha. */
    static int withAlpha(int color, float a) {
        return Color.argb(Math.round(255 * Math.max(0f, Math.min(1f, a))), Color.red(color), Color.green(color), Color.blue(color));
    }
}
