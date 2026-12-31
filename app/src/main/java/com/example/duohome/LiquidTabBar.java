package com.example.duohome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;

/**
 * 4.14.2-tv: the top bar's buttons («المصادر · الإعدادات») as a Liquid Glass tab bar, after the owner's reference
 * (liquidglassdesign.com, «Liquid Glass tab bar»): the buttons of one group share ONE piece of glass, a capsule
 * with a light rim on its upper edge; the button under the remote sits under a clear lens taller than the bar,
 * which magnifies its word like a loupe. When the remote moves along the bar the lens's leading edge runs ahead
 * and its trailing edge follows, so it stretches like a drop and settles on the next button. The words stay one
 * colour (monochrome on a colourful wallpaper). Nothing is drawn for the lens in touch mode.
 */
final class LiquidTabBar extends LinearLayout {
    private static final float MAGNIFY = 1.1f;
    private static final long MOVE_MS = 300L;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensShine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float over;
    private final float hair;
    private boolean light;
    private int restFill;
    private float lensL, lensR, alpha;
    private float fromL, fromR, toL, toR;
    private ValueAnimator move, fade;
    /** 4.14.3-tv (performance): the gradients are made once per size and tone, not on every frame of the lens. */
    private Shader rimShader, lensShader, shineShader;
    private int shaderH = -1;
    private boolean shaderLight;
    private final RectF in = new RectF();

    /**
     * @param padPx the glass around the buttons
     * @param overPx how far the lens stands out above and below the bar
     */
    LiquidTabBar(Context c, int padPx, float overPx, float hairPx) {
        super(c);
        setOrientation(HORIZONTAL);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        setPadding(padPx, padPx, padPx, padPx);
        over = overPx;
        hair = Math.max(1f, hairPx);
        rim.setStyle(Paint.Style.STROKE);
        lensRim.setStyle(Paint.Style.STROKE);
        lensShine.setStyle(Paint.Style.STROKE);
        setTone(false, 0x590A0F1E);
    }

    /** The glass on a light wallpaper (milky, ink words) or a dark one (smoky, white words); restFill is the capsule. */
    void setTone(boolean light, int restFill) {
        if (light != this.light) shaderH = -1;
        this.light = light;
        this.restFill = restFill;
        invalidate();
    }

    boolean light() {
        return light;
    }

    /** A button of the bar gained or lost the remote's focus (its own focus listener calls this). */
    void onTabFocus(View v, boolean focused) {
        boolean show = focused && !v.isInTouchMode();
        magnify(v, show);
        if (show) {
            lensTo(v);
        } else {
            post(() -> {
                if (findFocus() == null) fadeTo(0f);
            });
        }
    }

    private void magnify(View v, boolean on) {
        float s = on ? MAGNIFY : 1f;
        if (SaraTvMotion.reduceMotion(getContext())) {
            v.setScaleX(s);
            v.setScaleY(s);
        } else {
            v.animate().scaleX(s).scaleY(s).setDuration(220L).setInterpolator(new DecelerateInterpolator(1.6f)).start();
        }
    }

    private void lensTo(View v) {
        float l = v.getLeft();
        float rr = v.getRight();
        if (rr <= l) {
            post(() -> lensTo(v)); // not measured yet
            return;
        }
        boolean wasHidden = alpha < 0.05f;
        fadeTo(1f);
        if (move != null) move.cancel();
        if (wasHidden || SaraTvMotion.reduceMotion(getContext())) {
            lensL = l;
            lensR = rr;
            invalidate();
            return;
        }
        fromL = lensL;
        fromR = lensR;
        toL = l;
        toR = rr;
        final boolean right = toL > fromL; // the edge on the side it moves to leads
        move = ValueAnimator.ofFloat(0f, 1f);
        move.setDuration(MOVE_MS);
        move.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float lead = ease(Math.min(1f, t * 1.6f));
            float trail = ease(t);
            lensL = fromL + (toL - fromL) * (right ? trail : lead);
            lensR = fromR + (toR - fromR) * (right ? lead : trail);
            invalidate();
        });
        move.start();
    }

    private static float ease(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }

    private void fadeTo(float target) {
        if (fade != null) fade.cancel();
        if (SaraTvMotion.reduceMotion(getContext())) {
            alpha = target;
            invalidate();
            return;
        }
        fade = ValueAnimator.ofFloat(alpha, target);
        fade.setDuration(180L);
        fade.addUpdateListener(a -> {
            alpha = (float) a.getAnimatedValue();
            invalidate();
        });
        fade.start();
    }

    private void shaders(int h) {
        shaderH = h;
        shaderLight = light;
        rimShader = new LinearGradient(0, 0, 0, h,
                light ? new int[]{0xE6FFFFFF, 0x33FFFFFF, 0x1A000000} : new int[]{0x8CFFFFFF, 0x1FFFFFFF, 0x26FFFFFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        float top = getPaddingTop() - over;
        float bottom = h - getPaddingBottom() + over;
        lensShader = new LinearGradient(0, top, 0, bottom,
                light ? new int[]{0xCCFFFFFF, 0x99FFFFFF} : new int[]{0x47FFFFFF, 0x1AFFFFFF}, null, Shader.TileMode.CLAMP);
        float st = top + hair * 2.5f;
        shineShader = new LinearGradient(0, st, 0, (top + bottom) / 2f,
                new int[]{0xCCFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float rad = h / 2f;
        if (shaderH != (int) h || shaderLight != light) shaders((int) h);
        // the shared glass: one capsule for the group, a light rim brighter on its upper edge
        // (4.18.0-tv: none of it with no fill, when the icons stand alone in the sky; the lens stays)
        if (restFill != 0) {
            r.set(0, 0, w, h);
            fill.setShader(null);
            fill.setColor(restFill);
            c.drawRoundRect(r, rad, rad, fill);
            r.inset(hair / 2f, hair / 2f);
            rim.setStrokeWidth(hair);
            rim.setShader(rimShader);
            c.drawRoundRect(r, rad - hair / 2f, rad - hair / 2f, rim);
        }
        // the lens: clear glass taller than the bar, a bright rim and a shine along its top
        if (alpha > 0.01f && lensR > lensL) {
            int a = Math.round(255 * alpha);
            float top = getPaddingTop() - over;
            float bottom = h - getPaddingBottom() + over;
            float lr = (bottom - top) / 2f;
            float grow = (MAGNIFY - 1f) * (lensR - lensL) / 2f; // the lens follows the magnified word
            r.set(lensL - grow - over, top, lensR + grow + over, bottom);
            lensFill.setShader(lensShader);
            lensFill.setAlpha(a);
            c.drawRoundRect(r, lr, lr, lensFill);
            lensRim.setStrokeWidth(hair * 2f);
            lensRim.setColor(Ds.accent(light)); // 4.18.0-tv: gold marks the focus here too
            lensRim.setAlpha(a);
            c.drawRoundRect(r, lr, lr, lensRim);
            // the shine: a thin bright arc just inside the upper rim
            in.set(r);
            in.inset(hair * 2.5f, hair * 2.5f);
            lensShine.setStrokeWidth(hair);
            lensShine.setShader(shineShader);
            lensShine.setAlpha(a);
            c.drawRoundRect(in, lr - hair * 2.5f, lr - hair * 2.5f, lensShine);
        }
        super.dispatchDraw(c);
    }
}
