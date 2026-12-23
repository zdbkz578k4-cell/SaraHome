package com.example.duohome;

import android.service.notification.NotificationListenerService;

/**
 * Android lets an app follow the other apps' sound (Apple Music, Spotify, the phone over Bluetooth ...) only while the
 * user has allowed it to read notifications. This listener holds that permission for {@link NowPlaying}; it reads no
 * notification.
 */
public final class SaraMediaListener extends NotificationListenerService {
}
