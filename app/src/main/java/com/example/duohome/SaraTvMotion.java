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
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

import java.lang.ref.WeakReference;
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
    /** M3 "standard": scrolling, cross-fades. */
    static final TimeInterpolator EASE_STANDARD = new PathInterpolator(0.2f, 0f, 0f, 1f);

    // Durations (ms, before the system animator scale which ValueAnimator applies by itself).
    static final long DUR_FOCUS_IN = 180L;
    static final long DUR_FOCUS_OUT = 130L;
    static final long DUR_PRESS = 90L;
    static final long DUR_SCROLL = 220L;
    static final long DUR_SCROLL_REPEAT = 90L;   // key held down / fast repeat
    static final long REPEAT_WINDOW_MS = 140L;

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
    /** Calm spring for tilt settle / large panels. */
    static final Spring SPRING_CALM = new Spring(0.9f, 260f);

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

        /** Wide cards with a lot of text (Quran, radio, news, prayer). Small scale keeps text crisp. */
        static Spec wide(Context c) {
            Spec s = new Spec(c);
            s.scale = 1.04f;
            s.liftDp = 6f;
            s.radiusDp = 22f;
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
    private static WeakReference<View> lastFocused = new WeakReference<>(null);
    private static final int[] TMP_A = new int[2];
    private static final int[] TMP_B = new int[2];

    /**
     * Installs scale + lift + glow ring (+ optional entry tilt) on a focusable view.
     * Any previously set OnFocusChangeListener is kept and called first.
     */
    static void attachFocus(final View v, final Spec spec) {
        v.setFocusable(true);
        final FocusRing ring = new FocusRing(spec);
        v.setForeground(ring);
        if (Build.VERSION.SDK_INT >= 28) {
            v.setOutlineSpotShadowColor(spec.glowColor);    // coloured "glow" shadow when lifted
            v.setOutlineAmbientShadowColor(spec.glowColor2);
        }
        if (spec.tiltDeg > 0f) v.setCameraDistance(v.getResources().getDisplayMetrics().density * 9000f);
        final View.OnFocusChangeListener prev = v.getOnFocusChangeListener();
        v.setOnFocusChangeListener((view, focused) -> {
            if (prev != null) prev.onFocusChange(view, focused);
            boolean show = focused && !view.isInTouchMode();
            float tiltFrom = 0f;
            if (show && spec.tiltDeg > 0f) tiltFrom = entryTilt(view, spec.tiltDeg);
            animateFocus(view, ring, spec, show, tiltFrom);
            if (focused) lastFocused = new WeakReference<>(view);
        });
    }

    /** Tilt in degrees (rotationY) based on where focus came from; settles back to 0. RTL-safe (geometry based). */
    private static float entryTilt(View v, float maxDeg) {
        View from = lastFocused.get();
        if (from == null || from == v || !from.isAttachedToWindow()) return 0f;
        from.getLocationInWindow(TMP_A);
        v.getLocationInWindow(TMP_B);
        float dx = (TMP_B[0] + v.getWidth() / 2f) - (TMP_A[0] + from.getWidth() / 2f);
        if (Math.abs(dx) < v.getWidth() / 4f) return 0f;  // vertical move: no tilt
        return dx > 0 ? -maxDeg : maxDeg;                 // lean back toward where we came from
    }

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

    /** Short "press" dip for OK/DPAD_CENTER: call from the click listener before acting. */
    static void pressPulse(final View v) {
        if (reduceMotion(v.getContext())) return;
        final float base = v.getScaleX();
        v.animate().cancel();
        v.animate().scaleX(base * 0.96f).scaleY(base * 0.96f).setDuration(DUR_PRESS).setInterpolator(EASE_STANDARD)
                .withEndAction(() -> v.animate().scaleX(base).scaleY(base).setDuration(DUR_PRESS * 2)
                        .setInterpolator(EASE_IN_FOCUS).start())
                .start();
    }

    // ------------------------------------------------------------------ row scrolling

    private static final WeakHashMap<View, ValueAnimator> SCROLLS = new WeakHashMap<>();
    private static final WeakHashMap<View, long[]> LAST_SCROLL = new WeakHashMap<>();

    /**
     * Keeps the focused item at a fixed keyline (Google TV style: focus stays, content moves).
     * keylinePx is measured from the reading-start edge (right edge in RTL). Pass -1 to centre.
     */
    static void scrollToKeyline(final HorizontalScrollView hsv, View child, int keylinePx) {
        if (hsv.getChildCount() == 0) return;
        View content = hsv.getChildAt(0);
        Rect r = new Rect();
        child.getDrawingRect(r);
        ((ViewGroup) content).offsetDescendantRectToMyCoords(child, r);
        int viewport = hsv.getWidth() - hsv.getPaddingLeft() - hsv.getPaddingRight();
        boolean rtl = hsv.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int target;
        if (keylinePx < 0) target = r.centerX() - viewport / 2;
        else if (rtl) target = r.right - (viewport - keylinePx);
        else target = r.left - keylinePx;
        int max = Math.max(0, content.getWidth() - viewport);
        animateScroll(hsv, Math.max(0, Math.min(max, target)), true);
    }

    /** Vertical counterpart: brings a row to a top keyline inside a ScrollView. */
    static void scrollRowToKeyline(final ScrollView sv, View row, int topKeylinePx) {
        if (sv.getChildCount() == 0) return;
        View content = sv.getChildAt(0);
        Rect r = new Rect();
        row.getDrawingRect(r);
        ((ViewGroup) content).offsetDescendantRectToMyCoords(row, r);
        int viewport = sv.getHeight() - sv.getPaddingTop() - sv.getPaddingBottom();
        int max = Math.max(0, content.getHeight() - viewport);
        animateScroll(sv, Math.max(0, Math.min(max, r.top - topKeylinePx)), false);
    }

    private static void animateScroll(final View scroller, final int target, final boolean horizontal) {
        final int from = horizontal ? scroller.getScrollX() : scroller.getScrollY();
        if (from == target) return;
        ValueAnimator old = SCROLLS.remove(scroller);
        if (old != null) old.cancel();
        if (reduceMotion(scroller.getContext())) {
            if (horizontal) scroller.scrollTo(target, scroller.getScrollY()); else scroller.scrollTo(scroller.getScrollX(), target);
            return;
        }
        long now = SystemClock.uptimeMillis();
        long[] last = LAST_SCROLL.get(scroller);
        if (last == null) { last = new long[]{0L}; LAST_SCROLL.put(scroller, last); }
        boolean repeat = now - last[0] < REPEAT_WINDOW_MS;   // D-pad held: keep up, don't lag behind
        last[0] = now;
        ValueAnimator a = ValueAnimator.ofInt(from, target);
        a.setDuration(repeat ? DUR_SCROLL_REPEAT : DUR_SCROLL);
        a.setInterpolator(repeat ? new android.view.animation.LinearInterpolator() : EASE_STANDARD);
        a.addUpdateListener(an -> {
            int val = (int) an.getAnimatedValue();
            if (horizontal) scroller.scrollTo(val, scroller.getScrollY()); else scroller.scrollTo(scroller.getScrollX(), val);
        });
        SCROLLS.put(scroller, a);
        a.start();
    }

    /** Drop-in HorizontalScrollView whose focus scrolling is animated to a keyline instead of the default jump. */
    static class KeylineHorizontalScrollView extends HorizontalScrollView {
        int keylinePx = -1;

        KeylineHorizontalScrollView(Context c) {
            super(c);
            setHorizontalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
            setClipToPadding(false);   // focused card can grow into the padding (safe-area margin)
        }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
            return 0;   // we scroll ourselves in requestChildFocus
        }

        @Override
        public void requestChildFocus(View child, View focused) {
            super.requestChildFocus(child, focused);
            View target = focused != null ? focused : child;
            if (!isInTouchMode()) scrollToKeyline(this, target, keylinePx);
        }
    }

    /** Vertical ScrollView that brings each focused row to a top keyline. */
    static class KeylineScrollView extends ScrollView {
        int topKeylinePx;

        KeylineScrollView(Context c, int topKeylinePx) {
            super(c);
            this.topKeylinePx = topKeylinePx;
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
        }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
            return 0;
        }

        @Override
        public void requestChildFocus(View child, View focused) {
            super.requestChildFocus(child, focused);
            if (isInTouchMode() || focused == null) return;
            View row = focused;   // climb to the direct row (child of our content)
            View content = getChildCount() > 0 ? getChildAt(0) : null;
            while (row.getParent() instanceof View && row.getParent() != content && row.getParent() != this) {
                row = (View) row.getParent();
            }
            scrollRowToKeyline(this, row, topKeylinePx);
        }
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
