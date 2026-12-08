package com.example.duohome;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

import java.util.WeakHashMap;

/**
 * 4.15.0-tv: «واجهة ناعمة». The focus look (a pill turning white, a card's white rim and shadow, the gold ring) used
 * to switch in the first frame while only the size moved; here it fades with the size. One curve and two durations
 * for the whole home, and windows that open and close with a short fade and grow. With the TV's animations off
 * everything switches at once, as before.
 */
final class Soft {
    /** Fast start, long gentle settle (the Material «emphasized decelerate» curve), for focus in and windows. */
    static PathInterpolator ease() {
        return Curve.EASE;
    }

    /**
     * 4.16.0-tv: a growing focus settles like a spring (Material 3 Expressive): it passes its size a little, then
     * comes back, instead of only slowing down. Shrinking back keeps {@link #ease()}.
     */
    static android.animation.TimeInterpolator spring() {
        return Curve.SPRING;
    }

    /** Made on first use (the JVM tests read the timings without Android's classes). */
    private static final class Curve {
        static final PathInterpolator EASE = new PathInterpolator(0.2f, 0f, 0f, 1f);
        static final ArgbEvaluator ARGB = new ArgbEvaluator();
        static final android.animation.TimeInterpolator SPRING = Soft::springAt;
    }

    /** The spring's damping ratio: 0.6 passes the target by about a tenth of the way, once. */
    static final double SPRING_DAMPING = 0.6;
    /** Its speed, chosen so it is at rest (within 0.1 %) by the end of {@link #SPRING_MS}. */
    static final double SPRING_OMEGA = 12.0;
    static final long SPRING_MS = 260L;

    /** Pure: where a damped spring released at 0 towards 1 is at time {@code t} (0 to 1 of its duration). */
    static float springAt(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        double z = SPRING_DAMPING;
        double wd = SPRING_OMEGA * Math.sqrt(1 - z * z);
        double e = Math.exp(-z * SPRING_OMEGA * t);
        return (float) (1 - e * (Math.cos(wd * t) + z / Math.sqrt(1 - z * z) * Math.sin(wd * t)));
    }

    /** The duration and curve of a size change: the spring growing, the gentle curve shrinking. */
    static long growMs(Context c, boolean in) {
        return still(c) ? 0L : in ? SPRING_MS : OUT_MS;
    }

    static android.animation.TimeInterpolator growCurve(boolean in) {
        return in ? spring() : ease();
    }

    static final long IN_MS = 180L;
    static final long OUT_MS = 130L;
    static final long WINDOW_IN_MS = 200L;
    static final long WINDOW_OUT_MS = 120L;

    private static final WeakHashMap<TextView, ValueAnimator> TEXT = new WeakHashMap<>();

    private Soft() {
    }

    static boolean still(Context c) {
        return SaraTvMotion.reduceMotion(c);
    }

    static long ms(Context c, boolean in) {
        return still(c) ? 0L : in ? IN_MS : OUT_MS;
    }

    /** Pure: the duration of a focus change, for the tests. */
    static long duration(boolean in, boolean reduceMotion) {
        return reduceMotion ? 0L : in ? IN_MS : OUT_MS;
    }

    /**
     * Sets {@code next} as the background, fading from the one shown now when the view is on screen. The two are
     * drawn through an alpha layer each (not their own setAlpha, which most of the home's drawings do not keep),
     * for the length of the fade only; then the view holds {@code next} itself again.
     */
    static void background(final View v, final Drawable next, boolean in) {
        background(v, next, ms(v.getContext(), in));
    }

    /** 4.16.0-tv: the day's wallpaper comes in slowly (two seconds), at Fajr. */
    static final long WALLPAPER_MS = 2000L;

    static void background(final View v, final Drawable next, long duration) {
        Drawable now = v.getBackground();
        if (now instanceof Fade) now = ((Fade) now).to; // a fade still running: start from where it is heading
        long ms = still(v.getContext()) ? 0L : duration;
        if (now == null || next == null || now == next || ms == 0L || !v.isAttachedToWindow() || v.getWidth() == 0) {
            v.setBackground(next);
            return;
        }
        final Fade fade = new Fade(now, next);
        v.setBackground(fade);
        run(fade, ms, () -> {
            if (v.getBackground() == fade) v.setBackground(next); // settle on the plain drawable
        });
    }

    private static void run(final Fade fade, long ms, final Runnable settle) {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(ms);
        a.setInterpolator(ease());
        a.addUpdateListener(an -> fade.set((float) an.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                settle.run();
            }
        });
        a.start();
    }

    /** An ImageView's picture (a button's icon changing colour) fading to {@code next}. */
    static void image(final android.widget.ImageView iv, final Drawable next, boolean in) {
        Drawable now = iv.getDrawable();
        if (now instanceof Fade) now = ((Fade) now).to;
        long ms = ms(iv.getContext(), in);
        if (now == null || next == null || ms == 0L || !iv.isAttachedToWindow()) {
            iv.setImageDrawable(next);
            return;
        }
        final Fade fade = new Fade(now, next);
        iv.setImageDrawable(fade);
        run(fade, ms, () -> {
            if (iv.getDrawable() == fade) iv.setImageDrawable(next);
        });
    }

    /** A TextView's start icon fading to {@code next} (bounds set by the caller or the drawing itself). */
    static void startIcon(final TextView t, final Drawable next, boolean in) {
        Drawable now = t.getCompoundDrawablesRelative()[0];
        if (now instanceof Fade) now = ((Fade) now).to;
        long ms = ms(t.getContext(), in);
        if (now == null || next == null || ms == 0L || !t.isAttachedToWindow()) {
            t.setCompoundDrawablesRelative(next, null, null, null);
            return;
        }
        final Fade fade = new Fade(now, next);
        fade.setBounds(next.getBounds());
        t.setCompoundDrawablesRelative(fade, null, null, null);
        run(fade, ms, () -> {
            if (t.getCompoundDrawablesRelative()[0] == fade) t.setCompoundDrawablesRelative(next, null, null, null);
        });
    }

    /** Two backgrounds, the second showing over the first by {@link #set}. */
    static final class Fade extends Drawable implements Drawable.Callback {
        final Drawable from;
        final Drawable to;
        private float p;

        Fade(Drawable from, Drawable to) {
            this.from = from;
            this.to = to;
            from.setCallback(this);
            to.setCallback(this);
        }

        void set(float p) {
            this.p = p;
            invalidateSelf();
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            from.setBounds(b);
            to.setBounds(b);
        }

        @Override public void draw(android.graphics.Canvas c) {
            int out = Math.round(255 * (1f - p));
            int inn = Math.round(255 * p);
            if (out > 0) {
                int k = c.saveLayerAlpha(null, out);
                from.draw(c);
                c.restoreToCount(k);
            }
            if (inn > 0) {
                int k = c.saveLayerAlpha(null, inn);
                to.draw(c);
                c.restoreToCount(k);
            }
        }

        @Override public int getIntrinsicWidth() { return to.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return to.getIntrinsicHeight(); }
        @Override public boolean getPadding(android.graphics.Rect pad) { return to.getPadding(pad); }
        @Override public void getOutline(android.graphics.Outline o) { to.getOutline(o); }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public void invalidateDrawable(Drawable who) { invalidateSelf(); }
        @Override public void scheduleDrawable(Drawable who, Runnable what, long when) { scheduleSelf(what, when); }
        @Override public void unscheduleDrawable(Drawable who, Runnable what) { unscheduleSelf(what); }
    }

    /** Fades a TextView's colour to {@code to}. */
    static void textColor(final TextView t, final int to, boolean in) {
        ValueAnimator old = TEXT.remove(t);
        if (old != null) old.cancel();
        final int from = t.getCurrentTextColor();
        long ms = ms(t.getContext(), in);
        if (from == to || ms == 0L || !t.isAttachedToWindow()) {
            t.setTextColor(to);
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(ms);
        a.setInterpolator(ease());
        a.addUpdateListener(an -> t.setTextColor((Integer) Curve.ARGB.evaluate((float) an.getAnimatedValue(), from, to)));
        TEXT.put(t, a);
        a.start();
    }

    private static final WeakHashMap<View, ValueAnimator> RINGS = new WeakHashMap<>();

    /** Fades a focus ring drawn as the view's foreground in, or out and away (a quick back-and-forth included). */
    static void ring(final View v, final Drawable ring, final boolean show) {
        ValueAnimator old = RINGS.remove(v);
        boolean wasMoving = old != null;
        if (old != null) old.cancel();
        Drawable shown = v.getForeground();
        final Drawable now = show ? ring : shown;
        long ms = ms(v.getContext(), show);
        if (now == null || ms == 0L || !v.isAttachedToWindow()) {
            if (now != null) now.setAlpha(255);
            v.setForeground(show ? ring : null);
            return;
        }
        if (show && shown != null && !wasMoving) { // already shown (a restyle while focused): swap in place
            ring.setAlpha(255);
            v.setForeground(ring);
            return;
        }
        int from = shown != null ? shown.getAlpha() : 0;
        if (show) {
            ring.setAlpha(from);
            v.setForeground(ring);
        }
        ValueAnimator a = ValueAnimator.ofInt(from, show ? 255 : 0);
        a.setDuration(ms);
        a.setInterpolator(ease());
        a.addUpdateListener(an -> {
            if (v.getForeground() == now) now.setAlpha((Integer) an.getAnimatedValue());
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(android.animation.Animator an) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(android.animation.Animator an) {
                if (RINGS.get(v) == an) RINGS.remove(v);
                if (!cancelled && !show && v.getForeground() == now) {
                    v.setForeground(null);
                    now.setAlpha(255);
                }
            }
        });
        RINGS.put(v, a);
        a.start();
    }

    /** Grows (or shrinks back) a focused view, its shadow with it. */
    static void grow(View v, float to, float liftPx) {
        boolean in = to > 1f;
        v.animate().scaleX(to).scaleY(to).translationZ(in ? liftPx : 0f)
                .setDuration(growMs(v.getContext(), in)).setInterpolator(growCurve(in)).start();
    }

    /** A rounded outline whose radius can move (the tile's clip follows {@link #morph}). */
    static final class Round extends android.view.ViewOutlineProvider {
        /** The radius at rest (the tile's own), and the one drawn now. */
        final float rest;
        float radius;

        Round(float radius) {
            this.rest = radius;
            this.radius = radius;
        }

        @Override public void getOutline(View v, android.graphics.Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
        }
    }

    /** 4.16.0-tv: how much rounder a focused tile's corners get (14 to 24). */
    static final float MORPH = 24f / 14f;

    private static final WeakHashMap<View, ValueAnimator> MORPHS = new WeakHashMap<>();

    /**
     * 4.16.0-tv: a focused tile's corners grow rounder with its size, its ring with them, so the focus shows in the
     * shape too and not only in colour. The view's outline must be a {@link Round}.
     */
    static void morph(final View v, final android.graphics.drawable.GradientDrawable ring, boolean in) {
        if (!(v.getOutlineProvider() instanceof Round)) return;
        final Round round = (Round) v.getOutlineProvider();
        final float rest = round.rest; // back to the tile's own corners, whatever the ring was made with
        ValueAnimator old = MORPHS.remove(v);
        if (old != null) old.cancel();
        float to = in ? rest * MORPH : rest;
        long ms = growMs(v.getContext(), in);
        if (ms == 0L || !v.isAttachedToWindow()) {
            round.radius = to;
            if (ring != null) ring.setCornerRadius(to);
            v.invalidateOutline();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(round.radius, to);
        a.setDuration(ms);
        a.setInterpolator(ease()); // corners do not bounce: only the size springs
        a.addUpdateListener(an -> {
            round.radius = (Float) an.getAnimatedValue();
            if (ring != null) ring.setCornerRadius(round.radius);
            v.invalidateOutline();
        });
        MORPHS.put(v, a);
        a.start();
    }

    /** 4.16.0-tv: the light's crossing, once, when a tile takes the focus (tvOS 26's glass). */
    static final long SWEEP_MS = 420L;

    /**
     * A band of light crossing the view once from the start side, drawn in its overlay (over its content, inside
     * its rounded clip) and removed at the end. Nothing is drawn while the tile rests.
     */
    static void sweep(final View v) {
        if (still(v.getContext()) || !v.isAttachedToWindow() || v.getWidth() == 0) return;
        final Sweep band = new Sweep(v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
        band.setBounds(0, 0, v.getWidth(), v.getHeight());
        v.getOverlay().add(band);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(SWEEP_MS);
        a.setInterpolator(ease());
        a.addUpdateListener(an -> band.set((float) an.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                v.getOverlay().remove(band);
            }
        });
        a.start();
    }

    /** Pure: the band's left edge, as a share of the width, at {@code p} (it starts and ends off the view). */
    static float sweepAt(float p, boolean fromRight) {
        float x = -0.6f + 1.8f * p; // from -0.6 (the band, 0.6 wide, wholly before the view) to 1.2 (wholly past)
        return fromRight ? 1f - 0.6f - x : x;
    }

    private static final class Sweep extends Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final boolean fromRight;
        private float p;

        Sweep(boolean fromRight) {
            this.fromRight = fromRight;
        }

        void set(float p) {
            this.p = p;
            invalidateSelf();
        }

        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float x0 = b.left + sweepAt(p, fromRight) * w;
            float band = 0.6f * w;
            float fade = 1f - Math.max(0f, (p - 0.75f) / 0.25f); // the last quarter fades, so it never pops away
            int peak = Math.round(0x50 * fade) << 24 | 0xFFFFFF;
            paint.setShader(new android.graphics.LinearGradient(x0, b.top, x0 + band, b.top + b.height() * 0.35f,
                    new int[]{0x00FFFFFF, peak, 0x00FFFFFF}, null, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(b, paint);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /**
     * A window (the home's own dialogs) that opens with a fade and a grow from 94 % and closes with a short fade,
     * the same on every TV instead of the maker's window animation.
     */
    static AlertDialog dialog(Context c, View content) {
        SoftDialog d = new SoftDialog(c, content);
        d.setView(content);
        return d;
    }

    private static final class SoftDialog extends AlertDialog {
        private final View content;
        private boolean leaving;

        SoftDialog(Context c, View content) {
            super(c);
            this.content = content;
        }

        @Override
        public void show() {
            leaving = false;
            boolean moving = !still(getContext());
            if (moving && getWindow() != null) {
                // The window is made first: its theme writes the maker's window animation while it is made, so
                // clearing it before would not hold. Every home window is transparent (the panel is the content);
                // set here, before showing, so the theme's own dialog plate cannot flash for a frame.
                create();
                getWindow().setWindowAnimations(0);
                getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            }
            if (moving) {
                content.setAlpha(0f);
                content.setScaleX(0.94f);
                content.setScaleY(0.94f);
                content.setTranslationY(content.getResources().getDisplayMetrics().density * 8f);
            }
            super.show();
            if (moving) {
                content.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                        .setDuration(WINDOW_IN_MS).setInterpolator(ease()).start();
            }
        }

        @Override
        public void dismiss() {
            Context c = getContext();
            Activity owner = c instanceof Activity ? (Activity) c : null;
            boolean gone = owner != null && (owner.isFinishing() || owner.isDestroyed());
            if (leaving) return;
            if (!isShowing() || gone || still(c) || !content.isAttachedToWindow()) {
                super.dismiss();
                return;
            }
            leaving = true;
            content.animate().cancel();
            content.animate().alpha(0f).scaleX(0.97f).scaleY(0.97f).setDuration(WINDOW_OUT_MS)
                    .setInterpolator(ease()).withEndAction(() -> {
                        leaving = false;
                        try {
                            super.dismiss();
                        } catch (Exception quiet) {
                            Quiet.log("Soft:dismiss", quiet);
                        }
                    }).start();
        }
    }
}
