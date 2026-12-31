package com.example.duohome;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 4.18.0-tv: what the owner was watching, from Android TV's own «Watch Next» list. The apps publish to it by
 * themselves; Sara Home only reads it, after the owner allows READ_TV_LISTINGS (Android's own question). An app that
 * publishes nothing never shows here, and a field it left empty stays empty: no title, place or time is made up.
 * <p>
 * The idea of telling «continue» from «next episode» is from Orbit Launcher (MIT, github.com/Marck/orbit-launcher);
 * the code here is our own.
 */
final class WatchNext {
    /** Declared by Android's TV provider, not by the SDK, so there is no constant for it. */
    static final String PERMISSION = "android.permission.READ_TV_LISTINGS";
    static final String PREF_ON = "watch_next_on";
    /** The owner answered Android's question once; after that it is asked again only from the settings. */
    static final String PREF_ASKED = "watch_next_asked";
    static final int REQUEST = 1003;

    // WatchNextPrograms.WATCH_NEXT_TYPE_*: only these two were really started; «new» and «watchlist» were not.
    static final int CONTINUE = 0, NEXT = 1;
    /** A row older than this is no longer «what you were watching». */
    static final long KEEP_MS = 7L * 24L * 3600_000L;
    private static final int MAX_ROWS = 200;
    private static final int MAX_PICTURE = 6 * 1024 * 1024;

    static final class Item {
        String pkg = "";
        String title = "";
        String season = "";
        String episode = "";
        String episodeTitle = "";
        String poster = "";
        String intent = "";
        int kind;
        /** Milliseconds, or 0 when the app did not say. */
        long position;
        long duration;
        long at;
    }

    private WatchNext() {
    }

    // ---------------------------------------------------------------- pure (the build's tests cover these)

    static boolean shows(int kind, long at, long now) {
        return (kind == CONTINUE || kind == NEXT) && at <= now + 60_000L && now - at <= KEEP_MS;
    }

    /** Movies, series, seasons, episodes, clips and events count in milliseconds; other kinds may count anything. */
    static boolean timed(int programType) {
        return programType >= 0 && programType <= 5;
    }

    /** How far in, 0..1, or -1 when the app did not say both where it is and how long it is. */
    static float progress(long position, long duration) {
        return position > 0 && duration > 0 && position < duration ? position / (float) duration : -1f;
    }

    // ---------------------------------------------------------------- the owner's permission

    static boolean on(SharedPreferences prefs) {
        return prefs.getBoolean(PREF_ON, true);
    }

    static boolean permitted(Context c) {
        return c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    /** False on a box without Android TV's provider: there is nothing to ask for. */
    static boolean available(Context c) {
        try {
            c.getPackageManager().getPermissionInfo(PERMISSION, 0);
            return true;
        } catch (PackageManager.NameNotFoundException none) {
            return false;
        }
    }

    // ---------------------------------------------------------------- reading

    /** Reads the list off the main thread; {@code done} gets it on the main thread, the latest first. */
    static void load(Context context, final Consumer<List<Item>> done) {
        final Context app = context.getApplicationContext();
        Net.background("SaraWatchNext", () -> {
            final List<Item> items = read(app);
            new Handler(Looper.getMainLooper()).post(() -> done.accept(items));
        });
    }

    private static List<Item> read(Context c) {
        List<Item> out = new ArrayList<>();
        if (!permitted(c)) return out;
        long now = System.currentTimeMillis();
        // No columns named: one that an older provider lacks would fail the whole read. No selection either: the
        // provider refuses it from an ordinary app.
        try (Cursor r = c.getContentResolver().query(TvContract.WatchNextPrograms.CONTENT_URI, null, null, null, null)) {
            int rows = 0;
            while (r != null && r.moveToNext() && rows++ < MAX_ROWS) {
                if (number(r, "browsable", 1) == 0) continue; // the owner removed it from the list
                Item i = new Item();
                i.kind = (int) number(r, "watch_next_type", -1);
                i.at = number(r, "last_engagement_time_utc_millis", 0);
                if (!shows(i.kind, i.at, now)) continue;
                i.pkg = words(r, "package_name");
                i.title = words(r, "title");
                if (i.pkg.isEmpty() || i.title.isEmpty()) continue;
                i.season = words(r, "season_display_number");
                i.episode = words(r, "episode_display_number");
                i.episodeTitle = words(r, "episode_title");
                i.poster = words(r, "poster_art_uri");
                if (i.poster.isEmpty()) i.poster = words(r, "thumbnail_uri");
                i.intent = words(r, "intent_uri");
                if (timed((int) number(r, "type", -1))) {
                    i.position = number(r, "last_playback_position_millis", 0);
                    i.duration = number(r, "duration_millis", 0);
                }
                out.add(i);
            }
        } catch (RuntimeException error) { // no provider, or the permission was taken back meanwhile
            Net.warn("SaraWatchNext", "read", error);
            out.clear();
        }
        out.sort((a, b) -> Long.compare(b.at, a.at));
        return out;
    }

    private static String words(Cursor r, String column) {
        int k = r.getColumnIndex(column);
        String s = k < 0 || r.isNull(k) ? null : r.getString(k);
        return s == null ? "" : s.trim();
    }

    private static long number(Cursor r, String column, long none) {
        int k = r.getColumnIndex(column);
        return k < 0 || r.isNull(k) ? none : r.getLong(k);
    }

    // ---------------------------------------------------------------- opening

    /**
     * The app's own link to the place it stopped at, or null (then the app itself is opened). The link was written by
     * another app, so it may only open that same app: never a screen of Sara Home or of a third app, and it carries
     * no permission to read files.
     */
    static Intent open(Item item) {
        if (item.intent.isEmpty()) return null;
        try {
            int how = item.intent.startsWith("intent:") ? Intent.URI_INTENT_SCHEME
                    : item.intent.startsWith("android-app:") ? Intent.URI_ANDROID_APP_SCHEME : 0;
            Intent i = Intent.parseUri(item.intent, how);
            ComponentName to = i.getComponent();
            if (to != null && !item.pkg.equals(to.getPackageName())) return null;
            i.setSelector(null);
            i.setClipData(null);
            i.setPackage(item.pkg);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return i;
        } catch (java.net.URISyntaxException | RuntimeException bad) {
            Net.warn("SaraWatchNext", "link", bad);
            return null;
        }
    }

    // ---------------------------------------------------------------- the picture

    /** The work's picture, no taller than it is drawn; {@code done} gets it (or null) on the main thread. */
    static void picture(Context context, final String address, final int heightPx, final Consumer<Bitmap> done) {
        final Context app = context.getApplicationContext();
        Net.background("SaraWatchNext", () -> {
            Bitmap got = null;
            try {
                got = decode(bytes(app, address), heightPx);
            } catch (IOException | RuntimeException error) {
                Net.warn("SaraWatchNext", "picture", error);
            }
            final Bitmap picture = got;
            new Handler(Looper.getMainLooper()).post(() -> done.accept(picture));
        });
    }

    private static byte[] bytes(Context c, String address) throws IOException {
        Uri uri = Uri.parse(address);
        String scheme = uri.getScheme();
        if ("http".equals(scheme) || "https".equals(scheme)) return Net.get(address, MAX_PICTURE, null);
        if (!ContentResolver.SCHEME_CONTENT.equals(scheme) && !ContentResolver.SCHEME_ANDROID_RESOURCE.equals(scheme)) {
            throw new IOException("unsupported scheme " + scheme); // a file path, among others
        }
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("empty");
            ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
            byte[] chunk = new byte[16384];
            int n;
            while ((n = in.read(chunk)) > 0) {
                if (out.size() + n > MAX_PICTURE) throw new IOException("too large");
                out.write(chunk, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static Bitmap decode(byte[] data, int heightPx) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int sample = 1;
        while (heightPx > 0 && o.outHeight / (sample * 2) >= heightPx) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }
}
