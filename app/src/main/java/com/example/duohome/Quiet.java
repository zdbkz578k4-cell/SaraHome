package com.example.duohome;

import android.util.Log;

import java.util.HashMap;

/**
 * 4.14.1-tv: where an error is caught and the home carries on (a player that is already released, a dialog already
 * gone, a TV without a feature), it is still written to the log, so a fault can be traced («adb logcat -s SaraQuiet»)
 * instead of vanishing. Each place is logged its first three times, then every hundredth, so a repeating one cannot
 * flood the log.
 */
final class Quiet {
    private static final String TAG = "SaraQuiet";
    private static final HashMap<String, Integer> COUNTS = new HashMap<>();

    private Quiet() {
    }

    static void log(String where, Throwable error) {
        int n;
        synchronized (COUNTS) {
            Integer seen = COUNTS.get(where);
            n = seen == null ? 1 : seen + 1;
            COUNTS.put(where, n);
        }
        if (n > 3 && n % 100 != 0) return;
        try {
            Log.w(TAG, where + (n > 3 ? " (×" + n + ")" : "") + ": "
                    + (error == null ? "?" : error.getClass().getSimpleName() + " " + error.getMessage()));
        } catch (Throwable ignoredToo) {
            // Log itself is not there (a plain-Java test): nothing to do.
        }
    }
}
