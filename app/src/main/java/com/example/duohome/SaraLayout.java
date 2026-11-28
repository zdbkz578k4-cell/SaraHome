package com.example.duohome;

import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/**
 * Layout helpers that are right-to-left by construction: every margin and padding here is start/end, never
 * left/right, so the same code lays out Arabic from the right and any other language from the left. Plus the two
 * size floors of the system: the touch target (larger while the car moves) and the TV's overscan-safe margins.
 */
final class SaraLayout {
    private SaraLayout() {
    }

    // ---------------------------------------------------------------- start / end

    /** Margins by start, top, end, bottom (pixels). */
    static <T extends ViewGroup.MarginLayoutParams> T margins(T lp, int start, int top, int end, int bottom) {
        lp.setMarginStart(start);
        lp.topMargin = top;
        lp.setMarginEnd(end);
        lp.bottomMargin = bottom;
        return lp;
    }

    /** Padding by start, top, end, bottom (pixels). */
    static void padding(View v, int start, int top, int end, int bottom) {
        v.setPaddingRelative(start, top, end, bottom);
    }

    /** A LinearLayout child with a start margin (the gap before it, in reading order) unless it is the first. */
    static LinearLayout.LayoutParams inRow(int width, int height, boolean first, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, height);
        if (!first) lp.setMarginStart(gap);
        return lp;
    }

    // ---------------------------------------------------------------- touch targets

    static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    /**
     * A touch target of {@code designPx} (already scaled by the screen), never under 48 dp, and never under 64 dp
     * while the car moves (Car app quality UX-1).
     */
    static int touch(Context c, int designPx, boolean driving) {
        float floorDp = driving ? SaraTokens.TOUCH_DRIVE_DP : SaraTokens.TOUCH_MIN_DP;
        return Math.max(designPx, Math.round(floorDp * density(c)));
    }

    /** The gap between touch targets: never under 24 dp while driving (Car app quality UX-2). */
    static int touchGap(Context c, int designPx, boolean driving) {
        if (!driving) return designPx;
        return Math.max(designPx, Math.round(SaraTokens.TOUCH_DRIVE_GAP_DP * density(c)));
    }

    // ---------------------------------------------------------------- TV

    static boolean isTv(Context c) {
        try {
            UiModeManager ui = (UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
            return ui != null && ui.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * The overscan-safe margins of a TV: 5% of the width at the sides and of the height at the top and bottom
     * (48 x 27 dp on the 960 x 540 dp canvas). Returns {sides, topBottom} in pixels; zeros when not a TV.
     */
    static int[] tvSafe(Context c) {
        if (!isTv(c)) return new int[]{0, 0};
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        return new int[]{Math.round(dm.widthPixels * 0.05f), Math.round(dm.heightPixels * 0.05f)};
    }
}
