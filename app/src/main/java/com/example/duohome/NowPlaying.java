package com.example.duohome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/**
 * 4.8.6-car: «يُشغَّل الآن». What another app or source plays (Spotify, Anghami, YouTube Music, the phone over
 * Bluetooth, a USB or FM player ...), read from Android's media sessions, with its controls.
 *
 * Several sources can be active at once: the one chosen last stays (PREF_SOURCE), else the one playing, else the
 * newest. Sara Home's own player is left out (the Quran card shows it). Nothing starts by itself.
 */
final class NowPlaying {
    interface Listener {
        void nowPlayingChanged();
    }

    static final String PREF_SOURCE = "np_source";
    /** The Bluetooth stack's own session: what the phone streams to the box. */
    private static final String[] BLUETOOTH = {"com.android.bluetooth", "com.google.android.bluetooth"};

    /**
     * Players with a known name and a fixed place at the top of «المصادر» (only those installed are shown). Every other
     * audio app on the box is found as well ({@link #installedPlayers}); this list only names and orders the common ones.
     */
    static final String[][] KNOWN = {
            // Music
            {"com.spotify.music", "Spotify"},
            {"com.anghami", "أنغامي"},
            {"com.google.android.apps.youtube.music", "YouTube Music"},
            {"com.apple.android.music", "Apple Music"},
            {"deezer.android.app", "Deezer"},
            {"com.soundcloud.android", "SoundCloud"},
            {"com.amazon.mp3", "Amazon Music"},
            {"com.aspiro.tidal", "TIDAL"},
            {"com.google.android.youtube", "YouTube"},
            // Podcasts, audiobooks and radio
            {"au.com.shiftyjelly.pocketcasts", "Pocket Casts"},
            {"fm.castbox.audiobook.radio.podcast", "Castbox"},
            {"com.bambuna.podcastaddict", "Podcast Addict"},
            {"com.audible.application", "Audible"},
            {"grit.storytel.app", "Storytel"},
            {"tunein.player", "TuneIn"},
            // Files on the box or a USB stick
            {"org.videolan.vlc", "VLC"},
            {"com.maxmpz.audioplayer", "Poweramp"},
            {"com.sec.android.app.music", "Samsung Music"},
    };

    private final Context context;
    private final SharedPreferences prefs;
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
        public void onMetadataChanged(MediaMetadata metadata) {
            listener.nowPlayingChanged();
        }

        @Override
        public void onSessionDestroyed() {
            refresh();
        }
    };

    NowPlaying(Context context, SharedPreferences prefs, Listener listener) {
        this.context = context;
        this.prefs = prefs;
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

    boolean started() {
        return started;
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
        String chosen = prefs.getString(PREF_SOURCE, "");
        for (MediaController c : sessions) {
            if (c.getPackageName().equals(chosen)) next = c;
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

    /** The user picked a source in «المصادر»: it stays the one shown while it lives. */
    void choose(String pkg) {
        prefs.edit().putString(PREF_SOURCE, pkg).apply();
        for (MediaController c : sessions) {
            if (c.getPackageName().equals(pkg)) {
                follow(c);
                break;
            }
        }
        listener.nowPlayingChanged();
    }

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

    String source() {
        return current != null ? current.getPackageName() : null;
    }

    static boolean isBluetooth(String pkg) {
        for (String b : BLUETOOTH) {
            if (b.equals(pkg)) return true;
        }
        return false;
    }

    /** A source's name for the chip: «بلوتوث (الجوال)», or the app's own name. */
    String label(String pkg) {
        if (pkg == null) return "";
        if (isBluetooth(pkg)) return L10n.t("بلوتوث (الجوال)");
        for (String[] k : KNOWN) {
            if (k[0].equals(pkg)) return L10n.t(k[1]);
        }
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(ai));
        } catch (Exception e) {
            return pkg;
        }
    }

    private static boolean isPlaying(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    boolean playing() {
        return current != null && isPlaying(current);
    }

    private String text(String key) {
        MediaMetadata m = current != null ? current.getMetadata() : null;
        if (m == null) return "";
        CharSequence v = m.getText(key);
        return v == null ? "" : v.toString().trim();
    }

    String title() {
        String t = text(MediaMetadata.METADATA_KEY_TITLE);
        return t.isEmpty() ? text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) : t;
    }

    String artist() {
        String a = text(MediaMetadata.METADATA_KEY_ARTIST);
        if (a.isEmpty()) a = text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (a.isEmpty()) a = text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        String album = text(MediaMetadata.METADATA_KEY_ALBUM);
        if (!album.isEmpty() && !album.equals(a)) a = a.isEmpty() ? album : a + " · " + album;
        return a;
    }

    Bitmap art() {
        MediaMetadata m = current != null ? current.getMetadata() : null;
        if (m == null) return null;
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        return b;
    }

    long duration() {
        MediaMetadata m = current != null ? current.getMetadata() : null;
        return m == null ? 0L : Math.max(0L, m.getLong(MediaMetadata.METADATA_KEY_DURATION));
    }

    /** Where the track is now: the last reported position moved on by the time since, at the playing speed. */
    long position() {
        PlaybackState s = current != null ? current.getPlaybackState() : null;
        if (s == null || s.getPosition() < 0) return -1L;
        long pos = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING) {
            pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        }
        long d = duration();
        return d > 0 ? Math.min(pos, d) : pos;
    }

    private boolean can(long action) {
        PlaybackState s = current != null ? current.getPlaybackState() : null;
        return s == null || (s.getActions() & action) != 0;
    }

    boolean canSkip() {
        return can(PlaybackState.ACTION_SKIP_TO_NEXT);
    }

    boolean canSeek() {
        PlaybackState s = current != null ? current.getPlaybackState() : null;
        return s != null && (s.getActions() & PlaybackState.ACTION_SEEK_TO) != 0 && duration() > 0;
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

    void seek(long ms) {
        try {
            if (current != null) current.getTransportControls().seekTo(Math.max(0L, ms));
        } catch (Exception e) {
            Net.warn("now playing seek", e);
        }
    }

    /**
     * 4.8.6-car: «شغّل»: asks an app that is not playing to play, the way a play button on the wheel does, so its last
     * album or episode starts without leaving the home. If no session of it shows within three seconds (the app
     * does not take the button, or needs its screen first), its screen opens instead.
     */
    void resume(String pkg) {
        long now = android.os.SystemClock.uptimeMillis();
        try {
            for (int action : new int[]{android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP}) {
                Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg);
                i.putExtra(Intent.EXTRA_KEY_EVENT, new android.view.KeyEvent(now, now, action,
                        android.view.KeyEvent.KEYCODE_MEDIA_PLAY, 0));
                context.sendBroadcast(i);
            }
        } catch (Exception e) {
            Net.warn("now playing resume " + pkg, e);
        }
        handler.postDelayed(() -> {
            if (!activeSources().contains(pkg)) openSource(pkg);
            else choose(pkg);
        }, 3000L);
    }

    /** Opens the source's own app (a Bluetooth stream has none: the Bluetooth settings instead). */
    void openSource(String pkg) {
        try {
            Intent i;
            if (isBluetooth(pkg)) {
                i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            } else {
                i = context.getPackageManager().getLaunchIntentForPackage(pkg);
            }
            if (i != null) context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Net.warn("now playing open " + pkg, e);
        }
    }

    /**
     * 4.8.6-car: every audio app installed on the box, not only the known ones: what declares itself a media player the
     * way Android Auto finds them (a MediaBrowserService), what answers the media buttons, and what sits in the
     * «Music» category. The known players come first in their order; the rest follow by name. Only apps that can be
     * opened are offered; Sara Home itself and the Bluetooth stack (offered on its own row) are left out.
     */
    List<String> installedPlayers() {
        PackageManager pm = context.getPackageManager();
        java.util.LinkedHashSet<String> found = new java.util.LinkedHashSet<>();
        for (String[] k : KNOWN) {
            try {
                pm.getApplicationInfo(k[0], 0);
                found.add(k[0]);
            } catch (Exception ignored) {
                // Not installed: not offered.
            }
        }
        java.util.TreeMap<String, String> others = new java.util.TreeMap<>(); // label -> package, sorted by name
        java.util.Set<String> seen = new java.util.HashSet<>(found);
        try {
            for (android.content.pm.ResolveInfo r : pm.queryIntentServices(new Intent("android.media.browse.MediaBrowserService"), 0)) {
                if (r.serviceInfo != null) addPlayer(pm, r.serviceInfo.packageName, seen, others);
            }
            for (android.content.pm.ResolveInfo r : pm.queryBroadcastReceivers(new Intent(Intent.ACTION_MEDIA_BUTTON), 0)) {
                if (r.activityInfo != null) addPlayer(pm, r.activityInfo.packageName, seen, others);
            }
            Intent music = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC);
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(music, 0)) {
                if (r.activityInfo != null) addPlayer(pm, r.activityInfo.packageName, seen, others);
            }
        } catch (Exception e) {
            Net.warn("now playing: finding the audio apps", e);
        }
        List<String> out = new ArrayList<>(found);
        out.addAll(others.values());
        return out;
    }

    private void addPlayer(PackageManager pm, String pkg, java.util.Set<String> seen, java.util.Map<String, String> others) {
        if (pkg == null || !seen.add(pkg) || pkg.equals(context.getPackageName()) || isBluetooth(pkg)) return;
        if (pm.getLaunchIntentForPackage(pkg) == null) return; // a system part with no screen of its own
        others.put(label(pkg) + "\u0000" + pkg, pkg);
    }
}
