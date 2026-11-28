package com.example.duohome;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Sara Home's buttons, in three kinds, as pills or round icon buttons:
 * <ul>
 *   <li>{@link #PRIMARY}: one per screen at most, gold fill and dark ink (play, save).</li>
 *   <li>{@link #SECONDARY}: glass chip with a rim (switchers, the news chip, next/previous).</li>
 *   <li>{@link #GHOST}: only a rim (cancel, «إلغاء»).</li>
 * </ul>
 * Each gets the ripple for touch and the focus ring for the remote.
 */
final class SaraButton {
    static final int PRIMARY = 0;
    static final int SECONDARY = 1;
    static final int GHOST = 2;

    private SaraButton() {
    }

    /** The face of a button of this kind (no ripple). */
    static Drawable face(int kind, boolean light, int rim, float radiusPx, int hairlinePx) {
        switch (kind) {
            case PRIMARY:
                return SaraGlass.surface(SaraTokens.GOLD, SaraTokens.GOLD, radiusPx, hairlinePx);
            case GHOST:
                return SaraGlass.surface(Color.TRANSPARENT, rim, radiusPx, hairlinePx);
            case SECONDARY:
            default:
                return SaraGlass.surface(SaraTokens.chipFill(light), rim, radiusPx, hairlinePx);
        }
    }

    /** The text colour on a button of this kind. */
    static int ink(int kind, int themeText) {
        return kind == PRIMARY ? SaraTokens.GOLD_INK : themeText;
    }

    /** Styles an existing TextView as a pill button of {@code kind}. */
    static void pill(TextView t, int kind, boolean light, int rim, int themeText, int hairlinePx) {
        t.setGravity(Gravity.CENTER);
        t.setTextColor(ink(kind, themeText));
        Drawable f = face(kind, light, rim, 9999f, hairlinePx);
        t.setBackground(SaraGlass.ripple(f, SaraGlass.rippleFor(light || kind == PRIMARY), 9999f));
        t.setClickable(true);
        t.setFocusable(true);
    }

    /** A round (or rounded) icon button; the glyph sits centred at {@code iconPx}. */
    static FrameLayout icon(Context c, Drawable glyph, int iconPx, int kind, boolean light, int rim, float radiusPx,
                            int hairlinePx, String description, View.OnClickListener click) {
        FrameLayout b = new FrameLayout(c);
        b.setId(View.generateViewId());
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription(description);
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(glyph);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(iv, new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));
        Drawable f = face(kind, light, rim, radiusPx, hairlinePx);
        b.setBackground(SaraGlass.ripple(f, SaraGlass.rippleFor(light || kind == PRIMARY), radiusPx));
        b.setOnClickListener(click);
        return b;
    }
}
