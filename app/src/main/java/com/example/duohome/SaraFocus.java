package com.example.duohome;

import android.graphics.drawable.Drawable;
import android.view.View;

import java.util.function.Predicate;

/**
 * One focus treatment for every focusable thing in Sara Home: when the focus comes from a remote, a keyboard or the
 * box's mouse remote (never from a touch), the view grows a little ({@link SaraTokens#FOCUS_SCALE}), lifts, and shows
 * a gold ring with a soft glow. With a finger the ring never shows; the ripple ({@link #touch}) answers instead.
 * When Android's animations are off, or the car is moving, the change is short and never overshoots (SaraMotion).
 */
final class SaraFocus {
    private SaraFocus() {
    }

    /** Called after the focus look has been applied (for a view's own extra work: scrolling into view, colours…). */
    interface OnChange {
        void changed(View v, boolean focused, boolean shown);
    }

    /**
     * Gives {@code target} the focus look.
     *
     * @param scale          the grown size (see the FOCUS_SCALE tokens)
     * @param ring           the foreground shown while focused (from {@link SaraGlass#focusRing}); null for none
     * @param elevationPx    the lift while focused
     * @param ownsForeground when it answers true the view's foreground is someone else's (e.g. the tile being moved)
     * @param after          extra work after each change; may be null
     */
    static void apply(View target, float scale, Drawable ring, float elevationPx, Predicate<View> ownsForeground,
                      OnChange after) {
        target.setOnFocusChangeListener((v, focused) -> {
            boolean shown = focused && !v.isInTouchMode();
            grow(v, shown ? scale : 1f, shown ? elevationPx : 0f);
            if (ring != null && (ownsForeground == null || !ownsForeground.test(v))) {
                v.setForeground(shown ? ring : null);
            }
            if (after != null) after.changed(v, focused, shown);
        });
    }

    /**
     * The scale and lift, with SaraMotion's spring when parked, its calm (≤200 ms, no overshoot) curve while the car
     * moves, and at once when animations are off.
     */
    static void grow(View v, float scale, float elevationPx) {
        // No cancel(): a new scale animation replaces only the running scale one, so an edge bounce (translation)
        // or a press squash started by someone else is left alone.
        if (SaraMotion.level() == SaraMotion.OFF) {
            v.setScaleX(scale);
            v.setScaleY(scale);
        } else {
            SaraMotion.Spring sp = SaraMotion.spatial(SaraMotion.EXPRESSIVE_DEFAULT);
            v.animate().scaleX(scale).scaleY(scale).setInterpolator(sp).setDuration(SaraMotion.cap(sp.durationMs)).start();
        }
        v.setElevation(elevationPx);
    }

    /**
     * The car's touch answer: the view's background becomes a ripple over its current face (clipped to the same
     * rounded corners). Call after the background is set; call again if the background is replaced.
     */
    static void touch(View v, boolean lightSurface, float radiusPx) {
        Drawable face = v.getBackground();
        v.setBackground(SaraGlass.ripple(face, SaraGlass.rippleFor(lightSurface), radiusPx));
    }
}
