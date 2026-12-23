package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import java.io.File;
import java.net.SocketTimeoutException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * 5.6.0-car: Sara Home's line to the box itself («تطوير العلبة»), with the powers a computer has over a phone with
 * debugging on: no root, no change to the system. Two ways in, the same line after: wireless debugging (paired once
 * with six digits on the screen), or the port that one command from a computer opens («adb tcpip 5555»).
 * One line for the whole app, kept while the app lives; it is opened again by itself when it is needed.
 */
final class BoxLink {
    /** Never linked (or no longer known to the box); the line is being opened; open; linked before, closed now. */
    static final int NONE = 0, OPENING = 1, LIVE = 2, CLOSED = 3;
    static final int CABLE_PORT = 5555;
    private static final String TAG = "SaraHome";
    private static final String SECURE = "android.permission.WRITE_SECURE_SETTINGS";
    /** How long the line may rest before it is tried with an empty command first. */
    private static final long REST_MS = 15000;

    /** Work on the line, on its own thread; what it returns goes to the main thread. */
    interface Work<T> {
        T run(BoxLink box) throws Exception;
    }

    private static BoxLink one;

    static synchronized BoxLink get(Context c) {
        if (one == null) one = new BoxLink(c.getApplicationContext());
        return one;
    }

    final Context app;
    /** The page's own file: what was changed and how it was, never part of a backup (another box is not this one). */
    final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService line = Executors.newSingleThreadExecutor(r -> new Thread(r, "BoxLink"));
    private final List<Runnable> watchers = new CopyOnWriteArrayList<>();
    private AdbLink link; // the line's thread only
    private long used;
    private volatile int state;

    private BoxLink(Context app) {
        this.app = app;
        prefs = app.getSharedPreferences("box", 0);
        state = prefs.getBoolean("linked", false) ? CLOSED : NONE;
    }

    int state() {
        return state;
    }

    boolean linked() {
        return prefs.getBoolean("linked", false);
    }

    /** Called on the main thread whenever the state changes. */
    void watch(Runnable r) {
        watchers.add(r);
    }

    void unwatch(Runnable r) {
        watchers.remove(r);
    }

    private void set(int s) {
        if (state == s) return;
        state = s;
        main.post(() -> {
            for (Runnable r : watchers) r.run();
        });
    }

    // ---------------------------------------------------------------- what the box's settings say

    static boolean canWireless() {
        return Build.VERSION.SDK_INT >= 30;
    }

    boolean developer() {
        return global("development_settings_enabled");
    }

    boolean wirelessOn() {
        return global("adb_wifi_enabled");
    }

    boolean cableOn() {
        return global("adb_enabled");
    }

    private boolean global(String name) {
        try {
            return Settings.Global.getInt(app.getContentResolver(), name, 0) == 1;
        } catch (Exception e) {
            return false;
        }
    }

    boolean onWifi() {
        try {
            ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- work

    /**
     * Runs {@code work} on the line, opening it first when it is closed. {@code done} gets its answer on the main
     * thread, or null when the box could not be reached or the work failed.
     */
    <T> void run(Work<T> work, Consumer<T> done) {
        line.execute(() -> {
            T answer = null;
            try {
                if (ready()) answer = work.run(this);
            } catch (Exception e) {
                Log.w(TAG, "box: " + e);
            }
            final T a = answer;
            main.post(() -> done.accept(a));
        });
    }

    /** Opens the line (at the page's opening): {@code done} is told whether it is open. */
    void open(Consumer<Boolean> done) {
        run(b -> true, ok -> done.accept(ok != null));
    }

    /** One command, from inside a {@link Work}. A line that died while it rested is opened again once. */
    AdbLink.Result sh(String command, int waitMs) throws Exception {
        for (int attempt = 0; ; attempt++) {
            try {
                AdbLink.Result r = link.run(command, waitMs);
                used = System.currentTimeMillis();
                return r;
            } catch (SocketTimeoutException slow) {
                hangUp(); // its late answer must not be taken for the next command's
                throw slow;
            } catch (Exception dead) {
                hangUp();
                if (attempt > 0 || !ready()) throw dead;
            }
        }
    }

    AdbLink.Result sh(String command) throws Exception {
        return sh(command, 15000);
    }

    private void hangUp() {
        if (link != null) link.close();
        link = null;
        set(linked() ? CLOSED : NONE);
    }

    private AdbKey key() throws Exception {
        return AdbKey.load(new File(app.getFilesDir(), "box.key"));
    }

    /** Whether the line is open now, opening it when the box was linked before. */
    private boolean ready() {
        if (link != null) {
            if (System.currentTimeMillis() - used < REST_MS) return true;
            try {
                link.run("true", 3000);
                used = System.currentTimeMillis();
                return true;
            } catch (Exception dead) {
                hangUp();
            }
        }
        if (!linked()) return false;
        set(OPENING);
        try {
            AdbKey key = key();
            // The way it was linked comes first; the other one may be open too.
            boolean cable = prefs.getBoolean("cable", false);
            Boolean got = cable ? through(key, CABLE_PORT) : through(key, prefs.getInt("port", 0));
            if (got == null) got = wireless(key);
            if (got == null && !cable) got = through(key, CABLE_PORT);
            if (got == Boolean.TRUE) return true;
            boolean refused = got != null;
            if (refused) {
                Log.i(TAG, "box: the key is no longer known here");
                prefs.edit().putBoolean("linked", false).apply();
            }
        } catch (Exception e) {
            Log.w(TAG, "box: " + e);
        }
        hangUp();
        return false;
    }

    /** One port: linked; refused (the key is not known here); or null, when the debugging service is not on it. */
    private Boolean through(AdbKey key, int port) {
        if (port <= 0 || !BoxFinder.isOpen(port)) return null;
        try {
            return taken(new AdbLink(key, port, false));
        } catch (AdbLink.NotPaired e) {
            return false;
        } catch (Exception e) {
            return null; // another program's port by now
        }
    }

    /** The port of wireless debugging, wherever it is today: Android's announcement, or else every open port. */
    private Boolean wireless(AdbKey key) {
        boolean woke = canWireless() && wake();
        if (!canWireless() || !woke && !wirelessOn()) return null;
        Boolean got = through(key, BoxFinder.await(app, BoxFinder.CONNECT, woke ? 8000 : 4000));
        if (got != null) return got;
        for (int p : BoxFinder.openPorts()) {
            got = through(key, p);
            if (got != null) return got;
        }
        return null;
    }

    private boolean taken(AdbLink l) {
        link = l;
        used = System.currentTimeMillis();
        prefs.edit().putInt("port", l.port).putBoolean("linked", true).apply();
        Log.i(TAG, "box: linked on " + l.port);
        set(LIVE);
        return true;
    }

    /** Android turns wireless debugging off at each start: once linked, Sara Home may turn it on again by itself. */
    private boolean wake() {
        if (wirelessOn() || !onWifi() || app.checkSelfPermission(SECURE) != PackageManager.PERMISSION_GRANTED) return false;
        try {
            return Settings.Global.putInt(app.getContentResolver(), "adb_wifi_enabled", 1);
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- linking and unlinking

    static final int OK = 0, WRONG_CODE = 1, NOT_FOUND = 2;

    /** Pairs with the six digits on the screen; {@code port} is 0 when the box's announcement was not heard. */
    void pair(String code, int port, Consumer<Integer> done) {
        line.execute(() -> {
            int answer = NOT_FOUND;
            set(OPENING);
            try {
                AdbKey key = key();
                List<Integer> ports = port > 0 ? Collections.singletonList(port) : BoxFinder.openPorts();
                for (int p : ports) {
                    try {
                        AdbPairing.pair(key, p, code);
                        answer = OK;
                        break;
                    } catch (AdbPairing.WrongCode e) {
                        answer = WRONG_CODE;
                        break;
                    } catch (Exception e) {
                        Log.i(TAG, "box: pairing on " + p + ": " + e);
                    }
                }
                if (answer == OK) {
                    prefs.edit().putBoolean("linked", true).putBoolean("cable", false).remove("port").apply();
                    if (ready()) keepOpen();
                    else answer = NOT_FOUND;
                }
            } catch (Exception e) {
                Log.w(TAG, "box: " + e);
            }
            if (answer != OK) hangUp();
            final int a = answer;
            main.post(() -> done.accept(a));
        });
    }

    /** The computer's way: Android asks on the screen whether Sara Home may, and the line waits for the answer. */
    void cable(Consumer<Boolean> done) {
        line.execute(() -> {
            boolean ok = false;
            set(OPENING);
            try {
                ok = taken(new AdbLink(key(), CABLE_PORT, true));
                prefs.edit().putBoolean("cable", true).apply();
                keepOpen();
            } catch (Exception e) {
                Log.w(TAG, "box: " + e);
                hangUp();
            }
            final boolean o = ok;
            main.post(() -> done.accept(o));
        });
    }

    /** What lets the line be opened again after a restart, without the settings. */
    private void keepOpen() {
        try {
            sh("pm grant " + app.getPackageName() + " " + SECURE);
        } catch (Exception e) {
            Log.w(TAG, "box: " + e);
        }
    }

    /** «إلغاء الربط»: gives the permission back, turns wireless debugging off, and forgets the key. */
    void forget(Runnable done) {
        line.execute(() -> {
            try {
                if (link != null) sh("(sleep 1; pm revoke " + app.getPackageName() + " " + SECURE
                        + "; settings put global adb_wifi_enabled 0) >/dev/null 2>&1 &");
            } catch (Exception ignored) {
            }
            new File(app.getFilesDir(), "box.key").delete();
            prefs.edit().putBoolean("linked", false).remove("port").apply();
            hangUp();
            main.post(done);
        });
    }
}
