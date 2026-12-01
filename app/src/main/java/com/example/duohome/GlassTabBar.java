package com.example.duohome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;

/**
 * 4.11.4-tv: the home's top buttons as a glass tab bar. A glass lens sits behind the button the remote is on and,
 * when the remote moves, its leading edge runs ahead and the trailing edge follows, so it stretches like a drop and
 * settles on the next button. Drawn behind the buttons, inside the bar; nothing is drawn in touch mode.
 */
final class GlassTabBar extends LinearLayout {
    private final GradientDrawable fill = new GradientDrawable();
    private final GradientDrawable shine = new GradientDrawable();
    private float lensL, lensR, alpha;
    private ValueAnimator anim;
    private View target;
    private long moveMs = 150L;

    GlassTabBar(Context c) {
        super(c);
        setWillNotDraw(false);
        fill.setShape(GradientDrawable.RECTANGLE);
        fill.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        shine.setShape(GradientDrawable.RECTANGLE);
        shine.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
    }

    /** The lens's glass (top → bottom), its rim and the light along its top edge. */
    void lensColors(int top, int bottom, int rim, int rimPx, int highlight) {
        fill.setColors(new int[]{top, bottom});
        fill.setStroke(rimPx, rim);
        shine.setColors(new int[]{highlight, highlight & 0x00FFFFFF});
        invalidate();
    }

    void setMoveMs(long ms) {
        moveMs = Math.max(0L, ms);
    }

    /** The remote moved onto {@code child} (or off the bar, {@code null}). */
    void focusOn(View child) {
        if (anim != null) anim.cancel();
        target = child;
        if (child == null) {
            // Leaving: fade, unless the next button takes it in the same moment (focus leaves A before reaching B).
            post(() -> {
                if (target == null) fadeTo(0f);
            });
            return;
        }
        final float toL = child.getLeft(), toR = child.getRight();
        if (toR <= toL) return; // not laid out yet: onLayout places it
        if (alpha < 0.05f || lensR <= lensL || moveMs == 0L) {
            lensL = toL;
            lensR = toR;
            fadeTo(1f);
            return;
        }
        final float fromL = lensL, fromR = lensR, fromA = alpha;
        final boolean towardRight = toL > fromL;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(Math.round(moveMs * 1.6f));
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float lead = ease(Math.min(1f, t * 1.45f));
            float trail = ease(Math.max(0f, (t - 0.22f) / 0.78f));
            if (towardRight) {
                lensR = fromR + (toR - fromR) * lead;
                lensL = fromL + (toL - fromL) * trail;
            } else {
                lensL = fromL + (toL - fromL) * lead;
                lensR = fromR + (toR - fromR) * trail;
            }
            alpha = fromA + (1f - fromA) * Math.min(1f, t * 2f);
            invalidate();
        });
        anim.start();
    }

    private void fadeTo(final float to) {
        if (anim != null) anim.cancel();
        final float from = alpha;
        if (moveMs == 0L) {
            alpha = to;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(moveMs);
        anim.addUpdateListener(a -> {
            alpha = from + (to - from) * (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    private static float ease(float x) {
        float r = 1f - x;
        return 1f - r * r * r;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        // A button changed width (its word, the language): the lens follows without a run.
        if (target != null && (anim == null || !anim.isRunning()) && target.getParent() == this) {
            lensL = target.getLeft();
            lensR = target.getRight();
            if (alpha < 0.05f) alpha = 1f;
            invalidate();
        }
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        if (alpha > 0.01f && lensR - lensL > 1f) {
            int top = getPaddingTop();
            int bottom = getHeight() - getPaddingBottom();
            float r = (bottom - top) / 2f;
            fill.setCornerRadius(r);
            fill.setBounds(Math.round(lensL), top, Math.round(lensR), bottom);
            fill.setAlpha(Math.round(255 * alpha));
            fill.draw(c);
            int inset = Math.max(2, Math.round(r * 0.35f));
            shine.setCornerRadius(r);
            shine.setBounds(Math.round(lensL) + inset, top + 2, Math.round(lensR) - inset, top + Math.round((bottom - top) * 0.45f));
            shine.setAlpha(Math.round(255 * alpha));
            shine.draw(c);
        }
        super.dispatchDraw(c);
    }
}
