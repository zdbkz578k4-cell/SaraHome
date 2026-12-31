package com.example.duohome;

/**
 * 4.18.0-tv: where the home stands each minute, in units from its place: a small loop, one step of 1 unit (2 pixels
 * at 1080p) a minute, never past 2. Pure, so the build's tests cover it.
 */
final class Drift {
    private static final int[] X = {0, 1, 2, 2, 2, 2, 2, 1, 0, -1, -2, -2, -2, -2, -2, -1};
    private static final int[] Y = {-2, -2, -2, -1, 0, 1, 2, 2, 2, 2, 2, 1, 0, -1, -2, -2};
    static final int STEPS = X.length;

    private Drift() {
    }

    static int x(long minute) {
        return X[(int) Math.floorMod(minute, (long) STEPS)];
    }

    static int y(long minute) {
        return Y[(int) Math.floorMod(minute, (long) STEPS)];
    }
}
