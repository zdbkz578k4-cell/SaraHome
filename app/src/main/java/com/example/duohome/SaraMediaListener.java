package com.example.duohome;

import android.service.notification.NotificationListenerService;

/**
 * 4.8.6-car: «يُشغَّل الآن». Android lets an app see the other apps' media sessions (Spotify, Anghami, YouTube Music,
 * the phone over Bluetooth ...) only while the user has allowed it to read notifications. This listener is that
 * permission's holder: it reads no notification and keeps nothing; {@link NowPlaying} asks the system for the sessions.
 */
public final class SaraMediaListener extends NotificationListenerService {
}
