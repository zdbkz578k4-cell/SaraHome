package com.example.duohome;

import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.widget.TextView;

/**
 * 4.17.0-tv: the home's design tokens (designs A and B), from the owner's six rules.
 * <ul>
 *   <li>Spacing on an 8-unit grid: {@link #S1} 8, {@link #S2} 16, {@link #S3} 24, {@link #S4} 32, {@link #S6} 48;
 *       one screen margin ({@link #MARGIN}).</li>
 *   <li>Four text styles, one font, two weights (400 and 700), line height 1.2–1.5.</li>
 *   <li>Semantic colours: surface, primary text, secondary text, border, one accent (gold) kept to the
 *       one thing under the remote (4.18.0-tv: nothing at rest is filled or ringed in gold). Google's four colours stay as the owner's identity (the brand,
 *       the wave, the cover's ring); they are not tokens here.</li>
 *   <li>Content cards are solid; glass is for the floating layer only (top bar, controls, dock, sheets).</li>
 * </ul>
 * Units are the home's 960×540 units (TvHome.px).
 */
final class Ds {
    private Ds() {
    }

    // ---- spacing (units)
    static final float S1 = 8f, S2 = 16f, S3 = 24f, S4 = 32f, S6 = 48f;
    static final float MARGIN = S6;
    /** The smallest place the remote can land on (the rule's 44, on the grid). */
    static final float TARGET = 48f;
    /** The icon grid and its line. */
    static final float ICON = 24f;
    static final float ICON_LINE = 1.5f;

    // ---- type: size (units), line height, weight
    static final float TITLE = 40f, HEADLINE = 24f, BODY = 16f, CAPTION = 14f;
    static final float TITLE_LH = 1.2f, HEADLINE_LH = 1.3f, BODY_LH = 1.5f, CAPTION_LH = 1.43f;
    static final int REGULAR = 400, BOLD = 700;

    enum Type {
        TITLE(Ds.TITLE, TITLE_LH, BOLD), HEADLINE(Ds.HEADLINE, HEADLINE_LH, BOLD),
        BODY(Ds.BODY, BODY_LH, REGULAR), CAPTION(Ds.CAPTION, CAPTION_LH, REGULAR);
        final float size;
        final float lineHeight;
        final int weight;

        Type(float size, float lineHeight, int weight) {
            this.size = size;
            this.lineHeight = lineHeight;
            this.weight = weight;
        }
    }

    /** Pure: the two weights; 500 reads as regular, 600 as bold. */
    static int weight(int asked) {
        return asked >= 600 ? BOLD : REGULAR;
    }

    // ---- colours, dark (the default: words on a dark place) and light
    static final int SURFACE = 0xF2171A21, SURFACE_LIGHT = 0xF5FFFFFF;
    static final int TEXT = 0xFFF2F3F5, TEXT_LIGHT = 0xFF15171C;
    static final int TEXT2 = 0xFFC9CEDA, TEXT2_LIGHT = 0xFF434853;
    static final int BORDER = 0xFF2B303B, BORDER_LIGHT = 0xFFDDE0E6;
    static final int ACCENT = 0xFFE8C47A, ACCENT_LIGHT = 0xFF8A5B14;
    /** Words on the accent. */
    static final int ON_ACCENT = 0xFF17130A;

    static int surface(boolean light) {
        return light ? SURFACE_LIGHT : SURFACE;
    }

    static int text(boolean light) {
        return light ? TEXT_LIGHT : TEXT;
    }

    static int text2(boolean light) {
        return light ? TEXT2_LIGHT : TEXT2;
    }

    static int border(boolean light) {
        return light ? BORDER_LIGHT : BORDER;
    }

    static int accent(boolean light) {
        return light ? ACCENT_LIGHT : ACCENT;
    }

    // ---- radii: concentric (an inner corner = the outer one less the padding between)
    static final float R_CARD = 16f, R_DOCK = 32f, R_PILL = 24f;

    /** Pure: the inner radius for a box {@code padding} inside one of {@code outer}, never under 4. */
    static float inner(float outer, float padding) {
        return Math.max(4f, outer - padding);
    }

    /** Pure: the WCAG contrast ratio of two opaque colours. */
    static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    static double luminance(int c) {
        return 0.2126 * lin((c >> 16) & 0xFF) + 0.7152 * lin((c >> 8) & 0xFF) + 0.0722 * lin(c & 0xFF);
    }

    private static double lin(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    /** Pure: is {@code u} on the 8-unit grid (or 4, for the half step inside a part)? */
    static boolean onGrid(float u) {
        return u % 4f == 0f;
    }

    // ---- applying

    /** A text view in one of the four styles. */
    static TextView text(TvHome tv, String value, Type type, int color) {
        TextView t = tv.text(value, type.size, color, type.weight);
        lineHeight(t, type);
        return t;
    }

    /**
     * The style's line height, never below the font's own: IBM Plex Sans Arabic's natural line is 1.51 of its size
     * (ascent 1.09 + descent 0.42), so a tighter line would cut the hamzas and the dots under the letters. In
     * practice the Arabic lines stay at 1.5 (the rule's upper end).
     */
    private static void lineHeight(TextView t, Type type) {
        if (Build.VERSION.SDK_INT < 28) return;
        int natural = t.getPaint().getFontMetricsInt(null);
        int wanted = Math.round(t.getTextSize() * type.lineHeight);
        if (wanted > natural) t.setLineHeight(wanted);
    }

    /** A solid card: the surface, a 1-unit border, no shadow. */
    static GradientDrawable card(TvHome tv, boolean light, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(surface(light));
        d.setStroke(Math.max(1, tv.px(1)), border(light));
        d.setCornerRadius(tv.px(radius));
        return d;
    }

    // ---- the remote's ring: outside the thing it marks, with a gap, so it reads over any picture (4.18.0-tv; the
    // idea is from Afnon, MIT, github.com/egyjs/afnon-android-tv-launcher)
    static final float RING = 3f, RING_GAP = 3f;
    /** Between two tiles of the dock (4.18.0-tv: 12; it was 8, inside a glass tray). */
    static final float TILE_GAP = 12f;
    /** A narrower gap than the cards', so the ring of one tile stays clear of the next. */
    static final float RING_TILE = 2.5f, RING_TILE_GAP = 2f;

    /** Pure: half of what a thing {@code width} wide takes past its own side when it grows to {@code scale} in a ring. */
    static float reach(float width, float scale, float gap, float ring) {
        return width * (scale - 1f) / 2f + (gap + ring) * scale;
    }

    /** The ring for a foreground ({@link Soft#ring}); the view must not clip to its own outline, nor its parents. */
    static android.graphics.drawable.Drawable ring(TvHome tv, int color, float radiusPx) {
        int out = tv.px(RING_GAP + RING);
        GradientDrawable d = new GradientDrawable();
        d.setColor(android.graphics.Color.TRANSPARENT);
        d.setCornerRadius(radiusPx + out);
        d.setStroke(Math.max(2, tv.px(RING)), color);
        return new android.graphics.drawable.InsetDrawable(d, -out);
    }
}
