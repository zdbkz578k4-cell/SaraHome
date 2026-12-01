package com.example.duohome;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.KeyEvent;
import android.view.View;

/**
 * The 10-foot focus look of the TV edition, in the project's identity: the focused view grows a little
 * (1.05–1.08) and wears a ring — a soft cobalt glow outside, a coral line inside — so it reads from the sofa on
 * the purple backdrop and on the light themes alike. Also the remote's equivalents of touch gestures.
 */
final class TvFocus {
    static final int CORAL = 0xFFFF8A73;
    static final int COBALT = 0xFF4F7BFF;
    /** The usual focus scale on TV; small controls may use up to {@link #SCALE_MAX}. */
    static final float SCALE = 1.06f;
    static final float SCALE_MAX = 1.08f;

    private TvFocus() {
    }

    /** The home's theme is light (set by TvHome): the 4.7 gold ring is darker gold on a light theme. */
    static boolean lightTheme;

    /**
     * The focus ring. 4.9.0 (TV_LOOK off): the 4.7 home's ring, a gold line (dark gold on a light theme) following
     * the corner radius. TV_LOOK: a cobalt glow band outside and a coral line on the edge.
     */
    static Drawable ring(View v, float radiusPx) {
        return ring(v, radiusPx, false);
    }

    /** 4.11.4-tv: {@code onDark} — a window that stays dark whatever the home's theme (the radio page) wears the bright gold. */
    static Drawable ring(View v, float radiusPx, boolean onDark) {
        float d = v.getResources().getDisplayMetrics().density;
        if (!Edition.TV_LOOK) {
            GradientDrawable gold = new GradientDrawable();
            gold.setColor(onDark ? 0x1AFFD884 : Color.TRANSPARENT);
            gold.setCornerRadius(radiusPx);
            gold.setStroke(Math.max(2, Math.round(2.5f * d)), lightTheme && !onDark ? 0xFFB8862B : 0xFFFFD884);
            return gold;
        }
        GradientDrawable glow = new GradientDrawable();
        glow.setColor(Color.TRANSPARENT);
        glow.setCornerRadius(radiusPx);
        glow.setStroke(Math.max(3, Math.round(4f * d)), (COBALT & 0x00FFFFFF) | 0x8C000000);
        GradientDrawable line = new GradientDrawable();
        line.setColor(0x14FFFFFF);
        line.setCornerRadius(Math.max(0f, radiusPx - 2f * d));
        line.setStroke(Math.max(2, Math.round(2f * d)), CORAL);
        LayerDrawable both = new LayerDrawable(new Drawable[]{glow, line});
        int inset = Math.round(2f * d);
        both.setLayerInset(1, inset, inset, inset, inset);
        return both;
    }

    /**
     * Makes {@code v} reachable and visibly focused with the remote, keeping any focus listener it already has.
     * Touch mode (a mouse or a touch screen) shows no ring, as Android does.
     */
    static void decorate(final View v, final float radiusPx, final float scale) {
        decorate(v, radiusPx, scale, false);
    }

    static void decorate(final View v, final float radiusPx, final float scale, final boolean onDark) {
        v.setFocusable(true);
        final float grown = Math.max(1f, Math.min(SCALE_MAX, scale));
        final View.OnFocusChangeListener before = v.getOnFocusChangeListener();
        v.setOnFocusChangeListener((view, focused) -> {
            if (before != null) before.onFocusChange(view, focused);
            boolean show = focused && !view.isInTouchMode();
            // 4.8.2: the 4.7 timing (150 ms, fast start then settle) both ways; none when animations are off.
            android.view.ViewPropertyAnimator a = view.animate().scaleX(show ? grown : 1f).scaleY(show ? grown : 1f);
            a.setDuration(SaraTvMotion.reduceMotion(view.getContext()) ? 0L : TvBackdrops.Metrics.FOCUS_ANIM_MS)
                    .setInterpolator(TvBackdrops.Metrics.FOCUS_EASE);
            a.start();
            // The ring is made at focus time, so it follows a day/night switch.
            view.setForeground(show ? ring(view, radiusPx, onDark) : null);
            if (Edition.TV_LOOK) view.setTranslationZ(show ? 6f * view.getResources().getDisplayMetrics().density : 0f);
        });
    }

    static void decorate(View v, float radiusPx) {
        decorate(v, radiusPx, SCALE);
    }

    /**
     * The remote's long press: the MENU key (and holding OK, which Android already turns into a long click on a
     * long-clickable view) opens what a long touch opens. For views inside dialogs, whose keys never reach
     * HomeActivity.
     */
    static void menuIsLongPress(final View v) {
        v.setOnKeyListener((view, code, e) -> {
            if (code != KeyEvent.KEYCODE_MENU) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) view.performLongClick();
            return true;
        });
    }
}
