package com.example.duohome;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 5.7.0-car: the way to a place touched on the home's map (the approved mockup «التنقل من الخلفية»).
 *
 * A touch asks the open routing service (OSRM, OpenStreetMap's roads, free and without a key) for the way and the map
 * draws it. «ابدأ», or driving off along it, starts the guidance: the next turn and what is left, a new way when the
 * car leaves the one drawn, and the end when it arrives. The service knows no traffic. The place is kept while the
 * guidance runs, so a home closed by the box for its memory takes it up again.
 */
final class NavGuide {
    static final int NONE = 0, ASKING = 1, READY = 2, GUIDING = 3, FAILED = 4, ARRIVED = 5;

    /** Tried in this order. The query is the same: both run OSRM on OpenStreetMap's roads. */
    static final String[] SERVERS = {
            "https://routing.openstreetmap.de/routed-car/route/v1/driving/",
            "https://router.project-osrm.org/route/v1/driving/"};
    /** Until then the second is asked first: the first gave no answer at all, and nobody waits for it at every question. */
    private static volatile long secondUntil;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final String PREF_TO = "nav_to";
    private static final long KEEP_MS = 3 * 3600_000L;
    /** This far off the line for this many places in a row: the car took another road. */
    private static final double OFF_ROUTE = 45;
    private static final int OFF_TIMES = 3;
    private static final double ARRIVED_AT = 30;
    /** Driving off along the way this far starts the guidance without «ابدأ». */
    private static final double SELF_START = 80;

    interface Listener {
        /** The state, the way or the place on it changed. */
        void guideChanged(boolean newWay);
    }

    private final HomeActivity home;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private int state = NONE;
    private double toLat, toLng;
    private double carLat, carLng;
    /** The way the car faced when the way was last asked for; below 0 when it was not known. */
    private double facing = -1;
    private String name;
    private Route route;
    private Route.Spot spot;
    private int off;
    private int asked;
    private long askedAt;
    private boolean waiting;
    private boolean resuming;
    /** The guidance begins with the way asked for now: «ابدأ هنا», or one that ran before. */
    private boolean restart;
    private long againAt;
    private int misses;

    private final Runnable forget = this::stop;

    NavGuide(HomeActivity home) {
        this.home = home;
        String kept = home.prefs.getString(PREF_TO, null);
        if (kept != null) {
            String[] p = kept.split("\\|", 4);
            try {
                if (System.currentTimeMillis() - Long.parseLong(p[0]) < KEEP_MS) {
                    toLat = Double.parseDouble(p[1]);
                    toLng = Double.parseDouble(p[2]);
                    name = p[3].isEmpty() ? null : p[3];
                    resuming = true;
                }
            } catch (RuntimeException ignored) {
            }
            if (!resuming) keep(false);
        }
    }

    void setListener(Listener l) {
        listener = l;
    }

    int state() {
        return state;
    }

    /** A place was chosen: the home makes room for the map. */
    boolean active() {
        return state != NONE;
    }

    Route route() {
        return route;
    }

    Route.Spot spot() {
        return spot;
    }

    double toLat() {
        return toLat;
    }

    double toLng() {
        return toLng;
    }

    /** The street the place is on, or null while it is not known. */
    String name() {
        return name;
    }

    // ---------------------------------------------------------------- the driver's choices

    /**
     * A place was chosen: the way to it from where the car is now. One found by its name has a {@code name} already, and
     * the guidance to it begins as soon as its way is there ({@code start}).
     */
    void to(double lat, double lng, String name, boolean start, double carLat, double carLng, double heading) {
        main.removeCallbacks(forget);
        toLat = lat;
        toLng = lng;
        this.name = name;
        route = null;
        spot = null;
        resuming = false;
        restart = start;
        misses = 0;
        state = ASKING;
        keep(false);
        ask(carLat, carLng, heading);
        tell(true);
    }

    /** Once more after a failure. */
    void again(double carLat, double carLng, double heading) {
        if (state != FAILED) return;
        state = ASKING;
        ask(carLat, carLng, heading);
        tell(false);
    }

    void start() {
        if (state != READY) return;
        state = GUIDING;
        off = 0;
        if (spot == null) spot = route.find(carLat, carLng, -1, null);
        keep(true);
        tell(false);
    }

    /** Cancelled, ended by hand, or arrived a moment ago: nothing is left on the map. */
    void stop() {
        main.removeCallbacks(forget);
        asked++;
        waiting = false;
        resuming = false;
        restart = false;
        if (state == NONE) return;
        state = NONE;
        route = null;
        spot = null;
        keep(false);
        tell(true);
    }

    // ---------------------------------------------------------------- the car moves

    /** The box's word on where the car is; {@code heading} below 0 when it is not known. */
    void moved(double lat, double lng, double heading) {
        carLat = lat;
        carLng = lng;
        if (resuming) {
            // The home was closed while it guided: the way is asked for again from here.
            resuming = false;
            state = ASKING;
            restart = true;
            ask(lat, lng, heading);
            tell(true);
            return;
        }
        if (route == null || (state != READY && state != GUIDING)) return;
        Route.Spot now = route.find(lat, lng, heading, spot);
        double straight = Route.metresBetween(lat, lng, toLat, toLng);
        if (state == READY) {
            if (now.off < OFF_ROUTE && now.gone > SELF_START && now.gone < 1500) {
                spot = now;
                start();
            }
            return;
        }
        if (now.off > OFF_ROUTE && straight > ARRIVED_AT) {
            off++;
            if (off >= OFF_TIMES && !waiting && SystemClock.elapsedRealtime() >= againAt) ask(lat, lng, heading);
            tell(false);
            return;
        }
        off = 0;
        spot = now;
        if (route.metres() - now.gone < ARRIVED_AT || straight < ARRIVED_AT) {
            state = ARRIVED;
            route = null;
            spot = null;
            keep(false);
            main.postDelayed(forget, 15_000L);
            tell(true);
            return;
        }
        tell(false);
    }

    /** The car is off the line and a new way is on its way. */
    boolean offRoute() {
        return state == GUIDING && off >= OFF_TIMES;
    }

    /** Metres driven on the way. */
    double gone() {
        return spot == null ? 0 : spot.gone;
    }

    /** The turn ahead while it guides, or null when only the place itself is left. */
    Route.Step next() {
        return state != GUIDING || route == null ? null : route.next(gone());
    }

    /** The guidance's word for the card's strip, as OsmAnd's; null while it does not guide. */
    OsmAndLink.Turn turn() {
        if (state != GUIDING || route == null) return null;
        double gone = gone();
        OsmAndLink.Turn t = new OsmAndLink.Turn();
        t.leftDistance = (int) Math.round(route.metres() - gone);
        t.leftTime = route.secondsLeft(gone);
        if (offRoute()) {
            t.type = OsmAndLink.OFFR;
            return t;
        }
        Route.Step next = next();
        if (next != null) {
            t.type = next.type;
            t.exit = next.exit;
            t.street = next.street;
            t.distance = (int) Math.round(next.at - gone);
        }
        return t;
    }

    // ---------------------------------------------------------------- the service

    static String[] servers() {
        return SystemClock.elapsedRealtime() < secondUntil ? new String[]{SERVERS[1], SERVERS[0]} : SERVERS;
    }

    /** Whether a question got no answer at all; an error of the server's, or «no way», is one. */
    static boolean silent(Exception e) {
        return e instanceof IOException && !String.valueOf(e.getMessage()).startsWith("HTTP ");
    }

    /** This one answered where the other was silent: it is the first one asked for ten minutes. */
    static void answers(String server) {
        secondUntil = server.equals(SERVERS[1]) ? SystemClock.elapsedRealtime() + 600_000L : 0;
    }

    private void ask(double lat, double lng, double heading) {
        final int mine = ++asked;
        askedAt = SystemClock.elapsedRealtime();
        waiting = true;
        facing = heading;
        carLat = lat;
        carLng = lng;
        final String way = String.format(Locale.US, "%.6f,%.6f;%.6f,%.6f?overview=false&steps=true&geometries=polyline6",
                lng, lat, toLng, toLat);
        final String bearing = heading >= 0
                ? String.format(Locale.US, "&bearings=%d,60;", Math.round(heading) % 360) : null;
        Net.run("route", () -> {
            Route r = null;
            boolean silent = false;
            for (String server : servers()) {
                // The way the car faces first (it cannot turn round on a highway); then from the nearest road.
                for (String to : bearing != null ? new String[]{way + bearing, way} : new String[]{way}) {
                    if (mine != asked) return;
                    try {
                        // Five seconds to connect: a silent server is waited for once at each of its addresses.
                        r = Route.parse(new String(Net.bytes(server + to, 5000, Net.READ_MS, MAX_BYTES), StandardCharsets.UTF_8));
                        break;
                    } catch (Exception e) {
                        Net.warn("route", e);
                        if (silent(e)) {
                            silent = true;
                            break; // the same server would only be waited for again
                        }
                    }
                }
                if (r != null) {
                    if (silent) answers(server);
                    break;
                }
            }
            final Route got = r;
            main.post(() -> answered(mine, got));
        });
    }

    private void answered(int which, Route r) {
        if (which != asked) return;
        waiting = false;
        if (r == null) {
            misses++;
            if (state == ASKING && misses == 1 && SystemClock.elapsedRealtime() - askedAt < 8_000L) {
                // The free service drops a request now and then: once more by itself before the driver is asked. Not after a
                // long wait for one that is silent.
                main.postDelayed(() -> {
                    if (which == asked && state == ASKING) ask(carLat, carLng, facing);
                }, 1500L);
                return;
            }
            againAt = SystemClock.elapsedRealtime() + Math.min(60_000L, 8_000L << Math.min(3, misses));
            if (state == ASKING) state = FAILED;
            tell(false);
            return;
        }
        misses = 0;
        againAt = SystemClock.elapsedRealtime() + 8_000L;
        route = r;
        spot = r.find(carLat, carLng, -1, null);
        off = 0;
        if (name == null) name = r.end;
        if (state == ASKING) state = READY;
        if (restart) {
            restart = false;
            start();
        }
        tell(true);
    }

    private void keep(boolean on) {
        home.prefs.edit().putString(PREF_TO, on ? System.currentTimeMillis() + "|" + toLat + "|" + toLng + "|"
                + (name == null ? "" : name) : null).apply();
    }

    private void tell(boolean newWay) {
        if (listener != null) listener.guideChanged(newWay);
    }
}
