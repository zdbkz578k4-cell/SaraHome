package com.example.duohome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/**
 * What another app plays (Apple Music, Spotify, the phone over Bluetooth ...), read from Android's media sessions.
 * 5.7.0-car: the dial no longer shows it. It serves the steering wheel's buttons while such a sound is heard, the
 * video (which gives the sound back to whom it took it from) and «تنظيف الذاكرة» (an app that plays is left alone).
 *
 * Several can be active at once: the one playing is followed, then the one followed before, then the newest.
 */
final class NowPlaying {
    interface Listener {
        void nowPlayingChanged();
    }

    private final Context context;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaSessionManager manager;
    private final List<MediaController> sessions = new ArrayList<>();
    private MediaController current;
    private boolean started;

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = this::onSessions;

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            if (state != null && state.getState() == PlaybackState.STATE_PLAYING) pickPlaying();
            listener.nowPlayingChanged();
        }

        @Override
        public void onSessionDestroyed() {
            refresh();
        }
    };

    NowPlaying(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    static ComponentName component(Context context) {
        return new ComponentName(context, SaraMediaListener.class);
    }

    /** Has the user allowed Sara Home to see the other apps' media (Settings ▸ notification access)? */
    static boolean permitted(Context context) {
        try {
            String all = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
            if (all == null) return false;
            ComponentName c = component(context);
            return all.contains(c.flattenToString()) || all.contains(c.flattenToShortString());
        } catch (Exception e) {
            return false;
        }
    }

    /** The system page where that access is given (this app's own switch where Android has one). */
    static Intent grantIntent(Context context) {
        Intent i;
        if (Build.VERSION.SDK_INT >= 30) {
            i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString());
            if (i.resolveActivity(context.getPackageManager()) != null) return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        if (i.resolveActivity(context.getPackageManager()) != null) return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** On the home's resume: follow the sessions while the home is in front. */
    void start() {
        if (started || !permitted(context)) {
            listener.nowPlayingChanged();
            return;
        }
        try {
            manager = (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (manager == null) return;
            manager.addOnActiveSessionsChangedListener(sessionsChanged, component(context), handler);
            started = true;
            onSessions(manager.getActiveSessions(component(context)));
        } catch (Exception e) {
            // The access was taken back between the check and the call.
            Net.warn("now playing start", e);
            started = false;
            listener.nowPlayingChanged();
        }
    }

    void stop() {
        if (!started) return;
        try {
            if (manager != null) manager.removeOnActiveSessionsChangedListener(sessionsChanged);
        } catch (Exception e) {
            Net.warn("now playing stop", e);
        }
        follow(null);
        sessions.clear();
        started = false;
    }

    private void refresh() {
        if (!started || manager == null) return;
        try {
            onSessions(manager.getActiveSessions(component(context)));
        } catch (Exception e) {
            Net.warn("now playing refresh", e);
        }
    }

    private void onSessions(List<MediaController> list) {
        sessions.clear();
        if (list != null) {
            String own = context.getPackageName();
            for (MediaController c : list) {
                if (c != null && !own.equals(c.getPackageName())) sessions.add(c);
            }
        }
        MediaController next = null;
        for (MediaController c : sessions) {
            if (current != null && c.getSessionToken().equals(current.getSessionToken())) next = c;
        }
        if (next == null || !isPlaying(next)) {
            for (MediaController c : sessions) {
                if (isPlaying(c)) {
                    next = c;
                    break;
                }
            }
        }
        if (next == null && !sessions.isEmpty()) next = sessions.get(0); // the system lists the newest first
        follow(next);
        listener.nowPlayingChanged();
    }

    /** A source that starts playing comes to the front (the user just started it). */
    private void pickPlaying() {
        if (current != null && isPlaying(current)) return;
        for (MediaController c : sessions) {
            if (isPlaying(c)) {
                follow(c);
                return;
            }
        }
    }

    private void follow(MediaController next) {
        if (current == next) return;
        if (current != null) {
            try {
                current.unregisterCallback(callback);
            } catch (Exception ignored) {
                // A session already gone: nothing to unregister.
            }
        }
        current = next;
        if (current != null) current.registerCallback(callback, handler);
    }

    /** Every app with a sound of its own now, playing or paused. */
    List<String> activeSources() {
        List<String> out = new ArrayList<>();
        for (MediaController c : sessions) {
            if (!out.contains(c.getPackageName())) out.add(c.getPackageName());
        }
        return out;
    }

    boolean has() {
        return current != null && current.getMetadata() != null;
    }

    private static boolean isPlaying(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    boolean playing() {
        return current != null && isPlaying(current);
    }

    void playPause() {
        if (current == null) return;
        try {
            if (playing()) {
                current.getTransportControls().pause();
            } else {
                current.getTransportControls().play();
            }
        } catch (Exception e) {
            Net.warn("now playing play/pause", e);
        }
    }

    void next() {
        try {
            if (current != null) current.getTransportControls().skipToNext();
        } catch (Exception e) {
            Net.warn("now playing next", e);
        }
    }

    void previous() {
        try {
            if (current != null) current.getTransportControls().skipToPrevious();
        } catch (Exception e) {
            Net.warn("now playing previous", e);
        }
    }
}
