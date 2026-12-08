package com.example.duohome;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * 4.8.6-car: «يُشغَّل الآن». Android lets an app see the other apps' media sessions (Spotify, Anghami, YouTube Music,
 * the phone over Bluetooth ...) only while the user has allowed it to read notifications. This listener is that
 * permission's holder; {@link NowPlaying} asks the system for the sessions.
 * 4.10.0-car: «الجزيرة الحيّة» also shows the next turn of a navigation app (Google Maps, Waze): this listener reads
 * only those apps' ongoing guidance notification, keeps its two lines in memory (never on disk), and forgets them
 * when the guidance ends. Every other notification is ignored.
 */
public final class SaraMediaListener extends NotificationListenerService {
    private static final String[] NAV = {"com.google.android.apps.maps", "com.waze"};
    static volatile String navTitle = "", navText = "";
    static volatile long navAt;

    private static boolean nav(String pkg) {
        for (String n : NAV) if (n.equals(pkg)) return true;
        return false;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null || !nav(sbn.getPackageName()) || !sbn.isOngoing()) return;
            Bundle x = sbn.getNotification().extras;
            CharSequence t = x.getCharSequence(Notification.EXTRA_TITLE), s = x.getCharSequence(Notification.EXTRA_TEXT);
            navTitle = t == null ? "" : t.toString();
            navText = s == null ? "" : s.toString();
            navAt = System.currentTimeMillis();
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null && nav(sbn.getPackageName()) && sbn.isOngoing()) {
            navTitle = "";
            navText = "";
            navAt = 0;
        }
    }

    /** The current turn, or "" when no guidance is running (or none came for three minutes). */
    static String navigation() {
        if (navAt == 0 || System.currentTimeMillis() - navAt > 180000L || navTitle.isEmpty()) return "";
        return navTitle + (navText.isEmpty() ? "" : " · " + navText);
    }
}
