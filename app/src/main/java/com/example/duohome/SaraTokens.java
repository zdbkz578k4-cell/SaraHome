package com.example.duohome;

/**
 * Sara Home's design tokens (UI/UX pass, 4.8.x): one place for the identity's colours, the spacing scale, the radii,
 * the Arabic type scale and the motion budget. Values are in dp/sp "design units"; the screens multiply them by their
 * own scale ({@code TvHome.px}, {@code SettingsActivity.dp}), so a token means the same thing on the car's wide screen,
 * a 9:16 phone and a 16:9 TV.
 *
 * <p>Rules that go with the tokens (see UIUX_SYSTEM_AR.md):
 * <ul>
 *   <li>Never add letter spacing to Arabic: the letters join.</li>
 *   <li>Start/end only, never left/right (see {@link SaraLayout}).</li>
 *   <li>While the car moves: no overshoot, nothing longer than {@link SaraMotion#CALM_MAX_MS}, targets of at least
 *       {@link #TOUCH_DRIVE_DP}.</li>
 * </ul>
 *
 * <p>Motion itself (curves, springs, the calm level while driving) lives in {@link SaraMotion}; the glass drawables
 * and the ambient backdrop in {@link SaraGlass}. This class only names the values they share.
 */
final class SaraTokens {
    private SaraTokens() {
    }

    // ================================================================ Colour: the identity

    /** The identity gradient, top to bottom: deep ink-purple to plum. */
    static final int BG_TOP = 0xFF120F2B;
    static final int BG_MID = 0xFF22163D;
    static final int BG_BOTTOM = 0xFF3A1A4F;
    static final int[] BG_GRADIENT = {BG_TOP, BG_MID, BG_BOTTOM};

    /** The two ambient glows. Only ever as soft radial light behind the cards, never as fills for text. */
    static final int CORAL = 0xFFFF7A66;
    static final int COBALT = 0xFF3D6BFF;
    static final int GLOW_CORAL = 0x59FF7A66;   // 35%
    static final int GLOW_COBALT = 0x4D3D6BFF;  // 30%

    /** The Quran / focus gold, kept from the earlier editions (one value instead of FFD27A, FFD884, F0C66E…). */
    static final int GOLD = 0xFFF0C66E;
    static final int GOLD_BRIGHT = 0xFFFFD884;
    static final int GOLD_INK = 0xFF1B2233;     // text on a gold fill

    // ---------------------------------------------------------------- Text on dark

    static final int TEXT_PRIMARY = 0xFFFFFFFF;
    static final int TEXT_SECONDARY = 0xB8FFFFFF;  // 72%: 4.5:1+ on every surface below
    static final int TEXT_TERTIARY = 0x8CFFFFFF;   // 55%: captions only, never decision-critical
    static final int TEXT_DISABLED = 0x52FFFFFF;   // 32%

    // ---------------------------------------------------------------- States

    static final int SUCCESS = 0xFF4CC38A;
    static final int WARNING = 0xFFFFB547;
    static final int DANGER = 0xFFFF6B76;
    static final int LIVE = 0xFFFF5263;

    // ---------------------------------------------------------------- Glass (fills over the gradient)

    static final int GLASS_SUBTLE = 0x14FFFFFF;    // 8%: rows, idle chips
    static final int GLASS = 0x1FFFFFFF;           // 12%: cards
    static final int GLASS_STRONG = 0x2EFFFFFF;    // 18%: hero / pressed
    static final int GLASS_RIM = 0x29FFFFFF;       // the 1 px edge
    static final int GLASS_HIGHLIGHT = 0x47FFFFFF; // the inner light along the top edge
    /** Dialogs and pop-up panels: nearly opaque, so text never sits on a busy picture. */
    static final int SURFACE_DIALOG = 0xF5181331;
    static final int SURFACE_DIALOG_RIM = 0x55FFD27A;
    /** Settings groups (solid, on the gradient). */
    static final int SURFACE_GROUP = 0xFF1D1638;
    static final int DIVIDER = 0x22FFFFFF;

    // ---------------------------------------------------------------- Focus (TV remote, keyboard, the box's mouse remote)

    static final int FOCUS_RING_DARK = GOLD_BRIGHT;
    static final int FOCUS_RING_LIGHT = 0xFFB8862B;
    static final int FOCUS_RING_EDITORIAL = 0xFF070705;
    static final int FOCUS_FILL = 0x3DFFD27A;
    static final int FOCUS_TEXT = 0xFFFFE7A8;

    // ---------------------------------------------------------------- Theme-aware small surfaces (the home's themes)

    /** The pill/ring fill used across the home's cards: warm bronze on light themes, white glass on dark ones. */
    static int chipFill(boolean light) {
        return light ? 0x249A6A1E : 0x29FFFFFF;
    }

    /** A hairline divider inside a card. */
    static int divider(boolean light) {
        return light ? 0x24000000 : 0x2EFFFFFF;
    }

    /** The dim part of a bar or the dots (unfilled). */
    static int trackDim(boolean light) {
        return light ? 0x33000000 : 0x40FFFFFF;
    }

    static int focusRing(boolean light, boolean editorial) {
        return editorial ? FOCUS_RING_EDITORIAL : (light ? FOCUS_RING_LIGHT : FOCUS_RING_DARK);
    }

    // ================================================================ Spacing scale (dp)

    static final float SP_1 = 4f;
    static final float SP_2 = 8f;
    static final float SP_3 = 12f;
    static final float SP_4 = 16f;
    static final float SP_5 = 24f;
    static final float SP_6 = 32f;
    static final float SP_7 = 48f;

    /** Card inner padding and the gutter between the home's three columns. */
    static final float CARD_PAD = SP_3;
    static final float GUTTER = SP_3;

    // ================================================================ Radii (dp)

    static final float R_SM = 12f;    // chips, small rings, list rows
    static final float R_MD = 20f;    // buttons, prayer cells, dialogs' inner rows
    static final float R_LG = 28f;    // the home's cards, dialogs
    static final float R_PILL = 999f; // pills (any height)

    // ================================================================ Stroke / elevation (dp)

    static final float STROKE_HAIRLINE = 1f;
    static final float STROKE_FOCUS = 2.5f;
    static final float ELEVATION_REST = 0f;
    static final float ELEVATION_CARD = 5f;
    static final float ELEVATION_FOCUS = 10f;
    static final float ELEVATION_OVERLAY = 18f;

    // ================================================================ Touch and focus targets (real dp, not design units)

    /** Parked / TV: Material's minimum. */
    static final float TOUCH_MIN_DP = 48f;
    /**
     * While the car moves: Car app quality UX-1/UX-2 (64 dp, 24 dp apart), the value DriveScreen already uses.
     * Android Automotive's own sizing page asks for 76 dp / 23 dp: {@link #TOUCH_PRIMARY_DRIVE_DP} for the one main
     * control of a screen (play).
     */
    static final float TOUCH_DRIVE_DP = 64f;
    static final float TOUCH_DRIVE_GAP_DP = 24f;
    static final float TOUCH_PRIMARY_DRIVE_DP = 76f;

    /** Focus scale: one value for tiles and cards (Android TV's guide offers 1.025 / 1.05 / 1.1). */
    static final float FOCUS_SCALE = 1.06f;
    static final float FOCUS_SCALE_SMALL = 1.10f; // icons and round buttons, which are small
    static final float FOCUS_SCALE_LARGE = 1.035f; // whole cards, which are large

    // ================================================================ Type scale (sp, before Fonts.size's 12%)

    /** The clock and the next prayer's time: the "big confident numbers". */
    static final float TYPE_DISPLAY = 30f;
    /** The brand. */
    static final float TYPE_HEADLINE = 22f;
    /** Every card's section title (القرآن الكريم، المباريات، مواقيت الصلاة). */
    static final float TYPE_TITLE = 18f;
    static final float TYPE_BODY_LARGE = 15f;
    static final float TYPE_BODY = 13.5f;
    static final float TYPE_LABEL = 12.5f;
    static final float TYPE_CAPTION = 11.5f;
    /** Nothing smaller than this, on any screen. */
    static final float TYPE_MIN = 10f;

    static final int WEIGHT_REGULAR = 400;
    static final int WEIGHT_MEDIUM = 600;
    static final int WEIGHT_BOLD = 700;

    /** Arabic needs taller lines than Latin (the dots and the marks above and below). */
    static final float LINE_SPACING_MULT = 1.15f;

    // ================================================================ Motion (durations only; curves are SaraMotion's)

    static final long MOTION_FAST_MS = 120L;   // press, colour
    static final long MOTION_FOCUS_MS = 150L;  // focus ring / scale on a TV remote (TvBackdrops.Metrics)
    static final long MOTION_MEDIUM_MS = 220L; // a card's content changing
    static final long MOTION_SLOW_MS = 320L;   // a panel entering (parked / TV only)

    // ================================================================ Helpers

    static int withAlpha(int color, float alpha) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        return (a << 24) | (color & 0x00FFFFFF);
    }
}
