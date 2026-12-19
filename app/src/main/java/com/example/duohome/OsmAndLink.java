package com.example.duohome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.SystemClock;

/**
 * 5.4.0-car: the next turn from OsmAnd, through «جسر OsmAnd» (a small app of its own, bridge/osmand, GPLv3).
 *
 * The home never talks to OsmAnd itself: it binds the bridge while it shows, and the bridge sends back plain
 * messages (the next turn, how far, the street after it, the time and distance left). The card shows them on top
 * while OsmAnd guides; without the bridge, or without OsmAnd, nothing changes on the home.
 */
final class OsmAndLink {

    static final String BRIDGE = "com.example.duohome.osmandbridge";
    private static final String ACTION = BRIDGE + ".NAV";

    // The messages, the same numbers on both sides (bridge/osmand: BridgeService).
    private static final int MSG_WATCH = 1, MSG_STOP = 2, MSG_STATE = 10, MSG_TURN = 11;

    static final int NO_BRIDGE = 0, NO_OSMAND = 1, NOT_ALLOWED = 2, READY = 3;

    /** OsmAnd's turn kinds (net.osmand.router.TurnType). */
    static final int C = 1, TL = 2, TSLL = 3, TSHL = 4, TR = 5, TSLR = 6, TSHR = 7, KL = 8, KR = 9, TU = 10,
            TRU = 11, OFFR = 12, RNDB = 13, RNLB = 14;

    /** A turn shown longer than this after OsmAnd's last word is gone: OsmAnd no longer guides. */
    private static final long STALE_MS = 10_000L;

    static final class Turn {
        int distance;
        int type;
        int exit;
        int leftTime;
        int leftDistance;
        String street;
        long at;
    }

    interface Listener {
        void navChanged();
    }

    private final HomeActivity home;
    private final Listener listener;
    private Messenger bridge;
    private boolean bound;
    private int state = NO_BRIDGE;
    private String osmand;
    private Turn turn;

    private final Messenger replies = new Messenger(new Handler(Looper.getMainLooper(), this::reply));

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            bridge = new Messenger(service);
            send(MSG_WATCH);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            bridge = null;
            turn = null;
            setState(NO_BRIDGE);
        }
    };

    OsmAndLink(HomeActivity home, Listener listener) {
        this.home = home;
        this.listener = listener;
    }

    /** The home shows: the bridge is asked for OsmAnd's turns (when it is on the box). */
    void start() {
        if (bound) return;
        try {
            bound = home.bindService(new Intent(ACTION).setPackage(BRIDGE), connection, Context.BIND_AUTO_CREATE);
        } catch (SecurityException e) {
            bound = false;
        }
        if (!bound) setState(NO_BRIDGE);
    }

    /** The home leaves the screen: no more turns until it is back. */
    void stop() {
        if (!bound) return;
        send(MSG_STOP);
        try {
            home.unbindService(connection);
        } catch (Exception ignored) {
        }
        bound = false;
        bridge = null;
        turn = null;
    }

    int state() {
        return state;
    }

    /** OsmAnd's last turn while it guides; null when it does not. */
    Turn turn() {
        Turn demo = demo();
        if (demo != null) return demo;
        return turn != null && SystemClock.elapsedRealtime() - turn.at < STALE_MS ? turn : null;
    }

    /** OsmAnd asks the driver once whether the bridge may see its guidance. */
    void allow() {
        Intent i = new Intent().setClassName(BRIDGE, BRIDGE + ".AllowActivity").putExtra("osmand", osmand)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            home.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    /** OsmAnd itself, in front. */
    void openOsmAnd() {
        if (osmand == null) return;
        Intent i = home.getPackageManager().getLaunchIntentForPackage(osmand);
        if (i == null) return;
        try {
            home.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
        }
    }

    private void send(int what) {
        if (bridge == null) return;
        Message m = Message.obtain(null, what);
        m.replyTo = replies;
        try {
            bridge.send(m);
        } catch (RemoteException ignored) {
        }
    }

    private boolean reply(Message m) {
        Bundle b = m.getData();
        if (m.what == MSG_STATE) {
            osmand = b.getString("osmand");
            if (b.getInt("state") != READY) turn = null;
            setState(b.getInt("state"));
        } else if (m.what == MSG_TURN) {
            Turn t = new Turn();
            t.distance = b.getInt("distance");
            t.type = b.getInt("turn");
            t.exit = b.getInt("exit");
            t.leftTime = b.getInt("left_time");
            t.leftDistance = b.getInt("left_distance");
            t.street = b.getString("street");
            t.at = SystemClock.elapsedRealtime();
            turn = t;
            listener.navChanged();
        }
        return true;
    }

    private void setState(int s) {
        if (state == s) return;
        state = s;
        listener.navChanged();
    }

    /** The screenshot harness only: «nav_demo» = distance|turn|exit|time left|distance left|street. */
    private Turn demo() {
        String d = home.prefs.getString("nav_demo", null);
        if (d == null) return null;
        String[] p = d.split("\\|", -1);
        if (p.length < 6) return null;
        try {
            Turn t = new Turn();
            t.distance = Integer.parseInt(p[0]);
            t.type = Integer.parseInt(p[1]);
            t.exit = Integer.parseInt(p[2]);
            t.leftTime = Integer.parseInt(p[3]);
            t.leftDistance = Integer.parseInt(p[4]);
            t.street = p[5].isEmpty() ? null : p[5];
            t.at = SystemClock.elapsedRealtime();
            return t;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
