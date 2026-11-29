package com.example.duohome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.session.MediaSession;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * The «mediaPlayback» foreground service that keeps the Quran and the radio heard while another app (the map, a
 * phone app) is in front of the launcher.
 *
 * Why: from Android 17 (and for apps targeting API 37 in particular) the audio framework silences playback and
 * refuses audio focus to an app that has no visible activity and no foreground service with "while-in-use"
 * capability. The service is started while the launcher is visible (the driver presses play) or from a media key,
 * both of which give that capability, and it lives only while the sound is live: playing, buffering, held by a call or
 * a navigation prompt, or reconnecting after a tunnel. A pause by the driver, a permanent focus loss or the end of
 * playback stops it.
 *
 * It holds no player: {@link QuranTvPlayer} keeps the MediaPlayer and the {@link MediaSession}; this class only shows
 * the media notification tied to that session (the system's media controls and the car's now-playing come from the
 * session itself). It is never stopped with stopService(): it stops itself after startForeground(), so a quick
 * play-then-stop cannot trip the "did not call startForeground in time" rule.
 */
public final class SaraMediaService extends Service {
    private static final String CHANNEL = "playback";
    private static final int NOTIFICATION_ID = 4711;

    /** What the player wants now; read by the service each time it starts. */
    private static boolean wanted;
    private static String title = "";
    private static String text = "";
    private static MediaSession.Token token;
    private static SaraMediaService running;
    /** A play asked for by a media key while the service was still starting: run once it is in the foreground. */
    private static Runnable pendingAction;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private boolean inForeground;

    /**
     * Runs {@code action} (a play or resume from the steering wheel or the car's media screen) once the service is in
     * the foreground, so the audio focus asked for inside it is not refused in the background (Android 17). Runs it at
     * once when the service already is, or when it cannot be started, or after two seconds at the latest.
     */
    static void runWhenForeground(Context context, MediaSession.Token sessionToken, String nowTitle, String nowText,
                                  final Runnable action) {
        if (running != null && running.inForeground) {
            action.run();
            return;
        }
        pendingAction = action;
        sync(context, true, sessionToken, nowTitle, nowText);
        if (!wanted) { // could not be started: try anyway (the launcher may be visible)
            pendingAction = null;
            action.run();
            return;
        }
        MAIN.postDelayed(() -> {
            if (pendingAction == action) {
                pendingAction = null;
                action.run();
            }
        }, 2000L);
    }

    /**
     * Keeps the service in step with the player: {@code live} starts it (once) or refreshes its notification, and
     * {@code !live} stops it. Safe to call on every state change; it does nothing when nothing changed.
     */
    static void sync(Context context, boolean live, MediaSession.Token sessionToken, String nowTitle, String nowText) {
        title = nowTitle == null ? "" : nowTitle;
        text = nowText == null ? "" : nowText;
        token = sessionToken;
        if (live) {
            boolean alreadyWanted = wanted;
            wanted = true;
            if (running != null) {
                running.refresh();
            } else if (!alreadyWanted) {
                try {
                    context.getApplicationContext().startForegroundService(
                            new Intent(context.getApplicationContext(), SaraMediaService.class));
                } catch (Exception e) {
                    // ForegroundServiceStartNotAllowedException (Android 12+) when started from the background with
                    // no exemption: the sound then plays only while the launcher is visible.
                    wanted = false;
                }
            }
        } else {
            wanted = false;
            if (running != null) running.finish();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        running = this;
        // startForeground() first, always: the system demands it within seconds of startForegroundService().
        try {
            Notification n = build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (Exception e) {
            // Android 14+ refuses the start outside the allowed situations: give up quietly.
            wanted = false;
            stopSelf();
            runPending();
            return START_NOT_STICKY;
        }
        inForeground = true;
        runPending();
        if (!wanted) finish();
        // Not sticky: after the process dies there is no player to keep alive, so nothing should come back on its own.
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (running == this) running = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static void runPending() {
        Runnable a = pendingAction;
        pendingAction = null;
        if (a != null) {
            try { a.run(); } catch (Exception ignored) {}
        }
    }

    private void refresh() {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIFICATION_ID, build());
        } catch (Exception ignored) {
        }
    }

    private void finish() {
        try {
            inForeground = false;
            stopForeground(Service.STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
        }
        // Forgotten at once, so the next play starts the service again instead of refreshing one that is going.
        if (running == this) running = null;
        stopSelf();
    }

    private Notification build() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, L10n.t("التشغيل (القرآن والإذاعة)"), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.MediaStyle style = new Notification.MediaStyle();
        if (token != null) style.setMediaSession(token);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(content)
                .setStyle(style)
                .setOngoing(true)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .build();
    }
}
