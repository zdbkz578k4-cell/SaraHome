package com.example.duohome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * حركة سارة — Sara Home motion system, framework Views only (minSdk 26, no AndroidX).
 *
 * <p>Three motion levels:
 * <ul>
 * <li>{@link #FULL}: parked. Material 3 Expressive springs (small overshoot), ambient loops allowed.</li>
 * <li>{@link #CALM}: the car is moving. Critically damped (no overshoot), every motion capped at {@link #CALM_MAX_MS},
 *     no looping or decorative motion (Android for Cars: "motion should be used sparingly"; car app quality SA-1).</li>
 * <li>{@link #OFF}: the user removed animations (Settings.Global.ANIMATOR_DURATION_SCALE == 0) — end states only.</li>
 * </ul>
 *
 * <p>Note: ValueAnimator / ViewPropertyAnimator already multiply durations by ANIMATOR_DURATION_SCALE, so this class
 * reads the scale only to detect OFF; it never scales twice.
 *
 * <p>Not wired anywhere yet. Wiring (see docs/agents/car-ui-research.md):
 * <pre>
 *   SaraMotion.watch(context);                       // HomeActivity.onCreate (main thread)
 *   SaraMotion.setDriving(driveScreen.moving());     // whenever the drive reading changes
 *   SaraMotion.attachPress(card);                    // touch cards
 *   SaraMotion.enter(view, SaraMotion.EDGE_BOTTOM, 0);
 * </pre>
 */
final class SaraMotion {
    private SaraMotion() {
    }

    static final int FULL = 2, CALM = 1, OFF = 0;
    /** Upper bound for any single motion while driving (glance budget: the eye must not be pulled for long). */
    static final long CALM_MAX_MS = 200;

    static final int EDGE_START = 0, EDGE_END = 1, EDGE_TOP = 2, EDGE_BOTTOM = 3;

    // ---- Easings (Material 3 tokens, cubic-bezier) -----------------------------------------------------------
    /** Standard: speeds up quickly, slows down gradually. For small on-screen changes. */
    static final TimeInterpolator STANDARD = new PathInterpolator(0.2f, 0f, 0f, 1f);
    /** Emphasized decelerate: elements entering the screen. */
    static final TimeInterpolator ENTER = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    /** Emphasized accelerate: elements leaving the screen (always shorter than the enter). */
    static final TimeInterpolator EXIT = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);

    // ---- Springs (Material 3 MotionScheme values; dampingRatio / stiffness, mass 1) -------------------------
    static final Spring EXPRESSIVE_FAST = new Spring(0.6f, 800f);     // press release, toggles
    static final Spring EXPRESSIVE_DEFAULT = new Spring(0.8f, 380f);  // cards entering, focus
    static final Spring EXPRESSIVE_SLOW = new Spring(0.8f, 200f);     // large panels
    static final Spring STANDARD_FAST = new Spring(0.9f, 1400f);
    static final Spring STANDARD_DEFAULT = new Spring(0.9f, 700f);
    static final Spring EFFECTS_FAST = new Spring(1f, 3800f);         // alpha / colour, no overshoot
    static final Spring EFFECTS_DEFAULT = new Spring(1f, 1600f);

    private static volatile float durationScale = 1f;
    private static volatile boolean driving;
    private static boolean watching;
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private static final Map<View, Animator> loops = new WeakHashMap<>();

    // ---- Level --------------------------------------------------------------------------------------------

    /** Reads the system animation scale once and keeps following it. Call on the main thread. */
    static void watch(Context context) {
        if (watching || context == null) return;
        watching = true;
        final ContentResolver cr = context.getApplicationContext().getContentResolver();
        durationScale = readScale(cr);
        cr.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false,
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange) {
                        durationScale = readScale(cr);
                        changed();
                    }
                });
    }

    private static float readScale(ContentResolver cr) {
        try {
            return Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (Exception e) {
            return 1f;
        }
    }

    /** Drive-mode flag: true while the car is moving (DriveScreen.moving()). Stops ambient loops at once. */
    static void setDriving(boolean moving) {
        if (driving == moving) return;
        driving = moving;
        changed();
    }

    static boolean driving() {
        return driving;
    }

    static int level() {
        if (durationScale == 0f || !ValueAnimator.areAnimatorsEnabled()) return OFF;
        return driving ? CALM : FULL;
    }

    /** Called (main thread) when the level may have changed. */
    static void addListener(Runnable r) {
        if (r != null) listeners.add(r);
    }

    static void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private static void changed() {
        if (level() != FULL) stopLoops();
        for (Runnable r : listeners) r.run();
    }

    /** The spring to use for a spatial motion at the current level. */
    static Spring spatial(Spring wanted) {
        return level() == FULL ? wanted : EFFECTS_FAST;
    }

    static long cap(long ms) {
        int l = level();
        if (l == OFF) return 0;
        return l == CALM ? Math.min(ms, CALM_MAX_MS) : ms;
    }

    // ---- Spring interpolator ------------------------------------------------------------------------------

    /**
     * A damped spring (mass 1) from 0 to 1 sampled as a TimeInterpolator, with the duration it needs to settle.
     * Unlike a real physics spring it does not keep velocity when a motion is interrupted; for short UI motions
     * that difference is not visible.
     */
    static final class Spring implements TimeInterpolator {
        final float damping, stiffness;
        final long durationMs;
        private final double w;

        Spring(float dampingRatio, float stiffness) {
            this.damping = dampingRatio;
            this.stiffness = stiffness;
            this.w = Math.sqrt(stiffness);
            this.durationMs = settle();
        }

        private long settle() {
            // Last millisecond at which the spring is more than 0.2% away from rest (max 1.2 s).
            long last = 0;
            for (int ms = 1; ms <= 1200; ms++) {
                if (Math.abs(1 - at(ms / 1000.0)) > 0.002) last = ms;
            }
            return Math.max(60, last);
        }

        double at(double t) {
            double z = damping;
            if (z < 1) {
                double wd = w * Math.sqrt(1 - z * z);
                return 1 - Math.exp(-z * w * t) * (Math.cos(wd * t) + (z * w / wd) * Math.sin(wd * t));
            }
            if (z == 1) return 1 - Math.exp(-w * t) * (1 + w * t);
            double s = Math.sqrt(z * z - 1), r1 = -w * (z - s), r2 = -w * (z + s);
            return 1 - (r2 * Math.exp(r1 * t) - r1 * Math.exp(r2 * t)) / (r2 - r1);
        }

        @Override
        public float getInterpolation(float input) {
            if (input >= 1f) return 1f;
            if (input <= 0f) return 0f;
            return (float) at(input * durationMs / 1000.0);
        }
    }

    // ---- Press / focus ------------------------------------------------------------------------------------

    /** Press-in to 0.96, spring back on release. Call from your own touch handling. */
    static void press(View v, boolean down) {
        if (v == null) return;
        float target = down ? 0.96f : 1f;
        if (level() == OFF) {
            v.setScaleX(target);
            v.setScaleY(target);
            return;
        }
        Spring s = down ? EFFECTS_FAST : spatial(EXPRESSIVE_FAST);
        v.animate().cancel();
        v.animate().scaleX(target).scaleY(target).setInterpolator(s).setDuration(cap(down ? 90 : s.durationMs)).start();
    }

    /**
     * Installs a non-consuming touch listener that calls {@link #press}. Replaces any OnTouchListener already on the
     * view (framework Views keep only one), so use it on plain cards that only have an OnClickListener.
     */
    static void attachPress(View v) {
        if (v == null) return;
        v.setOnTouchListener((view, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) press(view, true);
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) press(view, false);
            return false;
        });
    }

    /** D-pad / remote focus: grow to 1.06 and lift. Also fine on touch for selected state. */
    static void focus(View v, boolean focused) {
        if (v == null) return;
        float s = focused ? 1.06f : 1f;
        float z = focused ? v.getResources().getDisplayMetrics().density * 6f : 0f;
        if (level() == OFF) {
            v.setScaleX(s);
            v.setScaleY(s);
            v.setTranslationZ(z);
            return;
        }
        Spring sp = spatial(EXPRESSIVE_DEFAULT);
        v.animate().cancel();
        v.animate().scaleX(s).scaleY(s).translationZ(z).setInterpolator(sp).setDuration(cap(sp.durationMs)).start();
    }

    /** A focus listener that animates and then forwards to {@code next} (may be null), so listeners can chain. */
    static View.OnFocusChangeListener focusListener(final View.OnFocusChangeListener next) {
        return (v, has) -> {
            focus(v, has);
            if (next != null) next.onFocusChange(v, has);
        };
    }

    // ---- Enter / exit -------------------------------------------------------------------------------------

    /** 4.10.0-car: where the screen was last touched (HomeActivity records it), so pages grow from the finger. */
    static float touchX = -1f, touchY = -1f;

    /** 4.10.0-car: a full page springs open from the last touch point (a plain fade when calm or driving). */
    static void openFrom(View page) {
        if (page == null || level() == OFF) return;
        page.setAlpha(0f);
        if (level() == FULL && !driving() && touchX >= 0) {
            page.setPivotX(touchX);
            page.setPivotY(touchY);
            page.setScaleX(0.86f);
            page.setScaleY(0.86f);
        }
        Spring sp = spatial(EXPRESSIVE_DEFAULT);
        page.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(sp).setDuration(cap(sp.durationMs)).start();
    }

    /** Slides and fades a view in from an edge (EDGE_START/END respect RTL). */
    static void enter(View v, int edge, long delayMs) {
        if (v == null) return;
        v.animate().cancel();
        v.setVisibility(View.VISIBLE);
        if (level() == OFF) {
            v.setAlpha(1f);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            return;
        }
        float d = v.getResources().getDisplayMetrics().density * (level() == CALM ? 8f : 24f);
        boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float dx = 0, dy = 0;
        if (edge == EDGE_START) dx = rtl ? d : -d;
        else if (edge == EDGE_END) dx = rtl ? -d : d;
        else if (edge == EDGE_TOP) dy = -d;
        else dy = d;
        v.setAlpha(0f);
        v.setTranslationX(dx);
        v.setTranslationY(dy);
        Spring sp = spatial(EXPRESSIVE_DEFAULT);
        v.animate().alpha(1f).translationX(0f).translationY(0f).setStartDelay(level() == CALM ? 0 : delayMs)
                .setInterpolator(sp).setDuration(cap(sp.durationMs)).start();
    }

    /** Enters the visible children one after another, 40 ms apart; only the first 6 are staggered. */
    static void enterChildren(ViewGroup g, int edge) {
        if (g == null) return;
        int n = g.getChildCount();
        for (int i = 0; i < n; i++) enter(g.getChildAt(i), edge, Math.min(i, 5) * 40L);
    }

    /** Fades and slides out (shorter than the enter), then sets {@code endVisibility} and runs {@code end}. */
    static void exit(final View v, int edge, final int endVisibility, final Runnable end) {
        if (v == null) return;
        v.animate().cancel();
        if (level() == OFF) {
            v.setVisibility(endVisibility);
            if (end != null) end.run();
            return;
        }
        float d = v.getResources().getDisplayMetrics().density * (level() == CALM ? 8f : 16f);
        boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float dx = 0, dy = 0;
        if (edge == EDGE_START) dx = rtl ? d : -d;
        else if (edge == EDGE_END) dx = rtl ? -d : d;
        else if (edge == EDGE_TOP) dy = -d;
        else dy = d;
        v.animate().alpha(0f).translationX(dx).translationY(dy).setStartDelay(0).setInterpolator(EXIT)
                .setDuration(cap(150)).withEndAction(() -> {
                    v.setVisibility(endVisibility);
                    v.setAlpha(1f);
                    v.setTranslationX(0f);
                    v.setTranslationY(0f);
                    if (end != null) end.run();
                }).start();
    }

    /** Cross-fades content of the same level (tabs, next surah): out 90 ms, swap, in 150 ms. */
    static void swap(final View v, final Runnable change) {
        if (v == null) return;
        if (level() == OFF) {
            if (change != null) change.run();
            return;
        }
        v.animate().cancel();
        v.animate().alpha(0f).setDuration(cap(90)).setInterpolator(EXIT).withEndAction(() -> {
            if (change != null) change.run();
            v.animate().alpha(1f).setDuration(cap(150)).setInterpolator(ENTER).start();
        }).start();
    }

    // ---- Ambient glow -------------------------------------------------------------------------------------

    /**
     * A slow breathing alpha loop (0.55..0.9, 2.8 s) for a glow layer. Only runs at FULL; at CALM/OFF the glow
     * stays still at 0.75. Stops itself when the view is detached or the car starts moving.
     */
    static void glowPulse(final View glow) {
        if (glow == null) return;
        stopLoop(glow);
        if (level() != FULL) {
            glow.setAlpha(0.75f);
            return;
        }
        ObjectAnimator a = ObjectAnimator.ofFloat(glow, View.ALPHA, 0.55f, 0.9f);
        a.setDuration(2800);
        a.setInterpolator(STANDARD);
        a.setRepeatMode(ValueAnimator.REVERSE);
        a.setRepeatCount(ValueAnimator.INFINITE);
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationCancel(Animator animation) {
                glow.setAlpha(0.75f);
            }
        });
        synchronized (loops) {
            loops.put(glow, a);
        }
        glow.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                stopLoop(v);
                v.removeOnAttachStateChangeListener(this);
            }
        });
        a.start();
    }

    static void stopLoop(View v) {
        Animator a;
        synchronized (loops) {
            a = loops.remove(v);
        }
        if (a != null) a.cancel();
    }

    static void stopLoops() {
        ArrayList<Animator> all;
        synchronized (loops) {
            all = new ArrayList<>(loops.values());
            loops.clear();
        }
        for (Animator a : all) a.cancel();
    }

    // ---- Haptics ------------------------------------------------------------------------------------------

    /** A light confirm tick on supported hardware (many head units have no vibrator: harmless no-op). */
    static void tick(View v) {
        if (v == null) return;
        v.performHapticFeedback(Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.CONFIRM
                : HapticFeedbackConstants.VIRTUAL_KEY);
    }
}
