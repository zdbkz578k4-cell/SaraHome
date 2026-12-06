package com.example.duohome;

import android.content.Context;
import android.graphics.Bitmap;

/**
 * 4.13.0-tv: how light the wallpaper is where each part of design B sits, measured on the wallpaper itself (the
 * blurred 320×180 copy the glass already keeps), so a photo of the owner's phone is read as well as the built-in
 * wallpapers. Each part picks dark words on a light place and white words on a dark one, and a place between the
 * two gets a stronger veil under its words instead of a weak contrast.
 */
final class WallTone {
    /** Relative luminance (0 black … 1 white) above which a place is light: dark words read better there. */
    static final float LIGHT_ABOVE = 0.30f;

    /** The top of the screen: the top bar and the hero (the player's words; a match always has its dark backdrop). */
    final float hero;
    /** The band of the three chips. */
    final float chips;
    /** The band of the dock. */
    final float dock;

    private WallTone(float hero, float chips, float dock) {
        this.hero = hero;
        this.chips = chips;
        this.dock = dock;
    }

    boolean heroLight() { return hero > LIGHT_ABOVE; }
    boolean chipsLight() { return chips > LIGHT_ABOVE; }
    boolean dockLight() { return dock > LIGHT_ABOVE; }

    /**
     * How much a dark veil must add under white words on a place this light (0 on a dark place, up to 1 just under
     * the line where dark words take over): mid-grey photos get the strongest veil.
     */
    static float veil(float lum) {
        if (lum > LIGHT_ABOVE) return 0f;
        return Math.max(0f, Math.min(1f, (lum - 0.06f) / (LIGHT_ABOVE - 0.06f)));
    }

    /** A light veil's share under dark words on a light place that is not quite white. */
    static float lightVeil(float lum) {
        if (lum <= LIGHT_ABOVE) return 0f;
        return Math.max(0f, Math.min(1f, (0.75f - lum) / (0.75f - LIGHT_ABOVE)));
    }

    static WallTone of(Context context, TvBackdrops.Theme theme) {
        Bitmap b = TvBackdrops.getPreBakedGlassBitmap(context, theme);
        if (b == null || b.isRecycled()) {
            float guess = theme != null && theme.light ? 0.8f : 0.03f;
            return new WallTone(guess, guess, guess);
        }
        // Design B's bands in its 540-unit height: top bar and hero 0–310, chips 318–382, dock 404–510.
        return new WallTone(band(b, 0f, 0.58f), band(b, 0.58f, 0.71f), band(b, 0.74f, 0.95f));
    }

    /** The mean relative luminance of a band of rows (averaged in linear light, as the eye adds light). */
    private static float band(Bitmap b, float from, float to) {
        int w = b.getWidth();
        int h = b.getHeight();
        int y0 = Math.max(0, Math.round(h * from));
        int y1 = Math.min(h, Math.max(y0 + 1, Math.round(h * to)));
        int[] row = new int[w];
        double r = 0, g = 0, bl = 0;
        int n = 0;
        for (int y = y0; y < y1; y += 2) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x += 2) {
                int c = row[x];
                r += LINEAR[(c >> 16) & 0xFF];
                g += LINEAR[(c >> 8) & 0xFF];
                bl += LINEAR[c & 0xFF];
                n++;
            }
        }
        if (n == 0) return 0f;
        return (float) ((0.2126 * r + 0.7152 * g + 0.0722 * bl) / n);
    }

    private static final float[] LINEAR = new float[256];

    static {
        for (int i = 0; i < 256; i++) {
            double s = i / 255.0;
            LINEAR[i] = (float) (s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4));
        }
    }
}
