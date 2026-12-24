package com.example.duohome;

import android.os.Build;
import android.os.SystemClock;

/**
 * The time as the internet tells it, whatever the box's own clock says (5.7.1-car: day and night go by it). The weather
 * service's answer carries it; before the first answer it is the network time Android itself keeps (Android 13 and
 * later); with neither, the box's clock.
 */
final class NetClock {
    /** The service's time less the time since the box was switched on, which no change of its clock moves; 0: not heard yet. */
    private static volatile long base;

    private NetClock() {
    }

    static void hear(long time) {
        if (time > 0L) base = time - SystemClock.elapsedRealtime();
    }

    static boolean heard() {
        return base != 0L;
    }

    /** The internet's time, or 0 while it is not known. */
    static long known() {
        if (base != 0L) return base + SystemClock.elapsedRealtime();
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                return SystemClock.currentNetworkTimeClock().millis();
            } catch (java.time.DateTimeException notYet) {
                return 0L;
            }
        }
        return 0L;
    }

    static long now() {
        long known = known();
        return known != 0L ? known : System.currentTimeMillis();
    }
}
