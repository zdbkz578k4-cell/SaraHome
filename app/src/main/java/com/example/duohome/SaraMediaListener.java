package com.example.duohome;

import android.app.Notification;
import android.graphics.drawable.Icon;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Android lets an app follow the other apps' sound (Apple Music, Spotify, the phone over Bluetooth ...) only while the
 * user has allowed it to read notifications. This listener holds that permission for {@link NowPlaying}.
 *
 * 5.9.0-car: of all the notifications it reads one, the notice Google Maps shows while it guides, for the turn on the
 * start card ({@link GoogleMaps.Way}). Nothing of it is kept, and Android gives it no conversation at all (the manifest).
 */
public final class SaraMediaListener extends NotificationListenerService {
    /** Google's notice while it guides. */
    private String key;

    @Override
    public void onListenerConnected() {
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification s : all) onNotificationPosted(s);
        } catch (RuntimeException e) {
            Net.warn("google's notice", e); // the access was taken back meanwhile
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        if (!GoogleMaps.PKG.equals(s.getPackageName())) return;
        Notification n = s.getNotification();
        if (!Notification.CATEGORY_NAVIGATION.equals(n.category)) return;
        key = s.getKey();
        GoogleMaps.Way w = GoogleMaps.read(n.extras.getCharSequence(Notification.EXTRA_TITLE), n.extras.getCharSequence(Notification.EXTRA_TEXT),
                n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT));
        Icon arrow = n.getLargeIcon();
        if (w != null && arrow != null) w.arrow = arrow.loadDrawable(this);
        GoogleMaps.says(w);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification s) {
        if (s.getKey().equals(key)) onListenerDisconnected();
    }

    @Override
    public void onListenerDisconnected() {
        key = null;
        GoogleMaps.says(null);
    }
}
