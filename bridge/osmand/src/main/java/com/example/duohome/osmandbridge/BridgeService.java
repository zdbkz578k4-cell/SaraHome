/*
 * «جسر OsmAnd» — OsmAnd bridge for Sara Home.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version. It is distributed WITHOUT ANY WARRANTY; see the GNU General Public License
 * (bridge/LICENSE) for more details.
 */
package com.example.duohome.osmandbridge;

import android.app.Service;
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
import android.util.Log;
import android.view.KeyEvent;

import net.osmand.aidlapi.IOsmAndAidlCallback;
import net.osmand.aidlapi.IOsmAndAidlInterface;
import net.osmand.aidlapi.gpx.AGpxBitmap;
import net.osmand.aidlapi.info.AppInfoParams;
import net.osmand.aidlapi.logcat.OnLogcatMessageParams;
import net.osmand.aidlapi.navigation.ADirectionInfo;
import net.osmand.aidlapi.navigation.ANavigationUpdateParams;
import net.osmand.aidlapi.navigation.OnVoiceNavigationParams;
import net.osmand.aidlapi.search.SearchResult;

import java.util.List;

/**
 * Bound by Sara Home while its home shows. It binds OsmAnd's AIDL service, asks for its navigation updates and
 * passes each one on to the home as a plain message (a Bundle):
 *
 * <ul>
 * <li>MSG_STATE: «state» = 1 no OsmAnd on the box, 2 OsmAnd has not allowed this app yet, 3 ready;
 *     «osmand» = OsmAnd's package.</li>
 * <li>MSG_TURN: «distance» to the next turn (m), «turn» (OsmAnd's TurnType), «exit» (roundabouts), «street»,
 *     «left_time» (s) and «left_distance» (m) to the destination.</li>
 * </ul>
 */
public final class BridgeService extends Service {

    private static final String TAG = "OsmAndBridge";
    private static final String OSMAND_SERVICE = "net.osmand.aidl.OsmandAidlServiceV2";
    /** OsmAnd+, OsmAnd, and its nightly build, in that order. */
    static final String[] OSMAND = {"net.osmand.plus", "net.osmand", "net.osmand.dev"};

    private static final int MSG_WATCH = 1, MSG_STOP = 2, MSG_STATE = 10, MSG_TURN = 11;
    private static final int NO_OSMAND = 1, NOT_ALLOWED = 2, READY = 3;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Messenger inbox = new Messenger(new Handler(Looper.getMainLooper(), this::handle));
    private Messenger home;
    private IOsmAndAidlInterface osmand;
    private String osmandPack;
    private boolean bound;
    private long callbackId = -1;
    private long appInfoAt;
    private int leftTime, leftDistance;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            osmand = IOsmAndAidlInterface.Stub.asInterface(service);
            subscribe();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            osmand = null;
            callbackId = -1;
            state(NO_OSMAND);
        }
    };

    private final IOsmAndAidlCallback.Stub callback = new IOsmAndAidlCallback.Stub() {
        @Override
        public void updateNavigationInfo(ADirectionInfo info) {
            if (info != null) main.post(() -> turn(info));
        }

        @Override
        public void onSearchComplete(List<SearchResult> resultSet) {
        }

        @Override
        public void onUpdate() {
        }

        @Override
        public void onAppInitialized() {
        }

        @Override
        public void onGpxBitmapCreated(AGpxBitmap bitmap) {
        }

        @Override
        public void onContextMenuButtonClicked(int buttonId, String pointId, String layerId) {
        }

        @Override
        public void onVoiceRouterNotify(OnVoiceNavigationParams params) {
        }

        @Override
        public void onKeyEvent(KeyEvent params) {
        }

        @Override
        public void onLogcatMessage(OnLogcatMessageParams params) {
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return inbox.getBinder();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        stopWatching();
        return false;
    }

    @Override
    public void onDestroy() {
        stopWatching();
        super.onDestroy();
    }

    private boolean handle(Message m) {
        if (m.what == MSG_WATCH) {
            home = m.replyTo;
            if (osmand != null) subscribe();
            else connect();
        } else if (m.what == MSG_STOP) {
            stopWatching();
        }
        return true;
    }

    private void connect() {
        if (bound) return;
        for (String pack : OSMAND) {
            Intent i = new Intent(OSMAND_SERVICE).setPackage(pack);
            try {
                if (bindService(i, connection, Context.BIND_AUTO_CREATE)) {
                    bound = true;
                    osmandPack = pack;
                    return;
                }
                unbindService(connection);
            } catch (Exception ignored) {
            }
        }
        state(NO_OSMAND);
    }

    private void subscribe() {
        if (osmand == null || callbackId >= 0) return;
        try {
            ANavigationUpdateParams p = new ANavigationUpdateParams();
            p.setSubscribeToUpdates(true);
            long id = osmand.registerForNavigationUpdates(p, callback);
            if (id >= 0) {
                callbackId = id;
                state(READY);
            } else {
                // OsmAnd answers -1 while the driver has not allowed this app (OsmAnd → Plugins).
                state(NOT_ALLOWED);
            }
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "subscribe", e);
            state(NOT_ALLOWED);
        }
    }

    private void stopWatching() {
        if (osmand != null && callbackId >= 0) {
            try {
                ANavigationUpdateParams p = new ANavigationUpdateParams();
                p.setSubscribeToUpdates(false);
                p.setCallbackId(callbackId);
                osmand.registerForNavigationUpdates(p, callback);
            } catch (RemoteException | RuntimeException ignored) {
            }
        }
        callbackId = -1;
        if (bound) {
            try {
                unbindService(connection);
            } catch (Exception ignored) {
            }
        }
        bound = false;
        osmand = null;
        home = null;
    }

    private void turn(ADirectionInfo info) {
        int time = info.getLeftTime(), distance = info.getLeftDistance();
        if (time <= 0 && distance <= 0) {
            // OsmAnd before December 2026 sends only the turn: what is left comes from its app info, now and then.
            refreshAppInfo();
            time = leftTime;
            distance = leftDistance;
        }
        Bundle b = new Bundle();
        b.putInt("distance", info.getDistanceTo());
        b.putInt("turn", info.getTurnType());
        b.putInt("exit", info.getExitNumber());
        b.putString("street", info.getStreetName());
        b.putInt("left_time", time);
        b.putInt("left_distance", distance);
        send(MSG_TURN, b);
    }

    private void refreshAppInfo() {
        long now = System.currentTimeMillis();
        if (osmand == null || now - appInfoAt < 5000L) return;
        appInfoAt = now;
        try {
            AppInfoParams info = osmand.getAppInfo();
            if (info != null) {
                leftTime = Math.max(0, info.getLeftTime());
                leftDistance = Math.max(0, info.getLeftDistance());
            }
        } catch (RemoteException | RuntimeException ignored) {
        }
    }

    private void state(int s) {
        Bundle b = new Bundle();
        b.putInt("state", s);
        b.putString("osmand", s == NO_OSMAND ? null : osmandPack);
        send(MSG_STATE, b);
    }

    private void send(int what, Bundle data) {
        if (home == null) return;
        Message m = Message.obtain(null, what);
        m.setData(data);
        try {
            home.send(m);
        } catch (RemoteException e) {
            home = null;
        }
    }
}
