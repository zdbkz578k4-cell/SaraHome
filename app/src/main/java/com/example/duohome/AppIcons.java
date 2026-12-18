package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.LruCache;
import java.util.HashMap;
import java.util.Map;

/**
 * The apps' icons as one family, like the home's own: a rounded tile in the app's colour with its mark in white.
 *
 * - A known app gets its brand's mark (Simple Icons, CC0: drawable/si_*.xml) or, for the system's own apps, a
 *   Material Symbols glyph (drawable/ms_*.xml).
 * - Any other app on Android 13 or later that ships a one-colour layer (the themed icon) gets that layer, on a tile
 *   of its icon's main colour.
 * - The rest keep their own icon, set on a light tile of the same shape.
 *
 * Tiles are drawn in software into a bitmap (the emulator's GPU fails on gradient shaders) and kept in memory.
 */
final class AppIcons {
    static final String PREF = "app_icons_family";
    private static final int SIZE = 144;
    private static final Map<String, int[]> TABLE = new HashMap<>();
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };

    private AppIcons() {
    }

    static boolean on(SharedPreferences prefs) {
        return prefs.getBoolean(PREF, true);
    }

    /** The app's icon in the family's look (its own icon if the tile cannot be drawn). */
    static Drawable of(Context ctx, HomeActivity.AppEntry entry) {
        if (entry == null) return null;
        String key = entry.pkg + "_" + entry.stamp;
        Bitmap bmp = CACHE.get(key);
        if (bmp == null) {
            try {
                bmp = draw(ctx, entry);
            } catch (Exception | OutOfMemoryError error) {
                Net.warn("AppIcons " + entry.pkg, error);
                return copy(entry.icon);
            }
            if (bmp == null) return copy(entry.icon);
            CACHE.put(key, bmp);
        }
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    /** A private copy, so drawing it off the main thread never touches the one on screen. */
    private static Drawable copy(Drawable d) {
        if (d == null || d.getConstantState() == null) return d;
        return d.getConstantState().newDrawable().mutate();
    }

    static void trim() {
        CACHE.evictAll();
    }

    private static Bitmap draw(Context ctx, HomeActivity.AppEntry entry) {
        int[] known = TABLE.get(entry.pkg);
        if (known != null) {
            Drawable mark = ctx.getDrawable(known[0]);
            if (mark != null) return tile(known[1], known.length > 2 ? known[2] : 0, mark.mutate(), 0.56f);
        }
        Drawable own = copy(entry.icon);
        if (Build.VERSION.SDK_INT >= 33 && own instanceof AdaptiveIconDrawable) {
            Drawable mono = ((AdaptiveIconDrawable) own).getMonochrome();
            // The layer is drawn the size of a whole adaptive icon; its glyph sits in the middle third.
            if (mono != null) return tile(mainColour(entry.icon), 0, mono, 1.3f);
        }
        if (entry.icon == null) return null;
        return plain(entry.icon);
    }

    private static Bitmap tile(int colour, int colourEnd, Drawable mark, float markScale) {
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        int base = colour == 0xFF000000 ? 0xFF1F2937 : colour;
        int top = colourEnd != 0 ? colour : mix(base, 0xFFFFFFFF, 0.16f);
        int bottom = colourEnd != 0 ? colourEnd : mix(base, 0xFF000000, 0.18f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, SIZE, SIZE, top, bottom, Shader.TileMode.CLAMP));
        float r = SIZE * 0.27f;
        c.drawRoundRect(new RectF(0, 0, SIZE, SIZE), r, r, p);
        mark.setTint(light(base) ? 0xFF111827 : 0xFFFFFFFF);
        int s = Math.round(SIZE * markScale);
        int o = (SIZE - s) / 2;
        mark.setBounds(o, o, o + s, o + s);
        c.save();
        c.clipRect(0, 0, SIZE, SIZE);
        mark.draw(c);
        c.restore();
        return out;
    }

    /** An app with no mark of ours: its own icon on a light tile, so every tile has the same shape. */
    private static Bitmap plain(Drawable icon) {
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFF1F5F9);
        float r = SIZE * 0.27f;
        c.drawRoundRect(new RectF(0, 0, SIZE, SIZE), r, r, p);
        Drawable d = copy(icon);
        int s = Math.round(SIZE * 0.8f);
        int o = (SIZE - s) / 2;
        d.setBounds(o, o, o + s, o + s);
        d.draw(c);
        return out;
    }

    /** The icon's strongest colour: the fullest hue among its bright, saturated pixels. */
    private static int mainColour(Drawable icon) {
        Bitmap small = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        Drawable d = copy(icon);
        d.setBounds(0, 0, 32, 32);
        d.draw(new Canvas(small));
        float[] weight = new float[12];
        float[][] sum = new float[12][3];
        float[] hsv = new float[3];
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                int px = small.getPixel(x, y);
                if (Color.alpha(px) < 200) continue;
                Color.colorToHSV(px, hsv);
                if (hsv[1] < 0.35f || hsv[2] < 0.3f) continue;
                int b = Math.min(11, (int) (hsv[0] / 30f));
                float w = hsv[1] * hsv[2];
                weight[b] += w;
                sum[b][0] += Color.red(px) * w;
                sum[b][1] += Color.green(px) * w;
                sum[b][2] += Color.blue(px) * w;
            }
        }
        small.recycle();
        int best = -1;
        for (int b = 0; b < 12; b++) if (best < 0 || weight[b] > weight[best]) best = b;
        if (best < 0 || weight[best] < 1f) return 0xFF475569;
        int avg = Color.rgb(Math.round(sum[best][0] / weight[best]), Math.round(sum[best][1] / weight[best]),
                Math.round(sum[best][2] / weight[best]));
        Color.colorToHSV(avg, hsv);
        hsv[1] = Math.max(0.5f, Math.min(0.9f, hsv[1]));
        hsv[2] = Math.max(0.55f, Math.min(0.85f, hsv[2]));
        return Color.HSVToColor(hsv);
    }

    private static boolean light(int c) {
        double l = 0.2126 * lin(Color.red(c)) + 0.7152 * lin(Color.green(c)) + 0.0722 * lin(Color.blue(c));
        return l > 0.55;
    }

    private static double lin(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private static void put(int mark, int colour, String... packages) {
        for (String p : packages) TABLE.put(p, new int[]{mark, colour});
    }

    static {
        // The system's own apps: a Material glyph on a colour of its kind.
        put(R.drawable.ms_call, 0xFF22C55E, "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer");
        put(R.drawable.ms_person, 0xFF3B82F6, "com.google.android.contacts", "com.android.contacts", "com.samsung.android.app.contacts");
        put(R.drawable.ms_alarm, 0xFF6366F1, "com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage");
        put(R.drawable.ms_gear, 0xFF64748B, "com.android.settings");
        put(R.drawable.ms_camera, 0xFF0EA5E9, "com.android.camera2", "com.android.camera", "com.google.android.GoogleCamera", "com.sec.android.app.camera");
        put(R.drawable.ms_folder, 0xFFF59E0B, "com.google.android.apps.nbu.files", "com.google.android.documentsui", "com.android.documentsui", "com.sec.android.app.myfiles", "com.mi.android.globalFileexplorer");
        put(R.drawable.ms_image, 0xFFEC4899, "com.android.gallery3d", "com.sec.android.gallery3d", "com.miui.gallery");
        put(R.drawable.ms_calculate, 0xFFF97316, "com.google.android.calculator", "com.android.calculator2", "com.sec.android.app.popupcalculator");
        put(R.drawable.ms_sms, 0xFF0EA5E9, "com.android.messaging", "com.android.mms", "com.samsung.android.messaging");
        put(R.drawable.ms_music, 0xFFA855F7, "com.android.music");
        put(R.drawable.ms_radio, 0xFF14B8A6, "com.android.fmradio", "com.caf.fmradio", "com.android.fm");
        put(R.drawable.ms_globe, 0xFF0EA5E9, "com.android.browser");
        put(R.drawable.ms_mail, 0xFFEF4444, "com.android.email");
        put(R.drawable.ms_mic, 0xFFF43F5E, "com.android.soundrecorder", "com.google.android.apps.recorder");
        put(R.drawable.ms_download, 0xFF22C55E, "com.android.providers.downloads.ui");

        // Brands: their own mark (Simple Icons) on their own colour.
        put(R.drawable.si_googlemaps, 0xFF34A853, "com.google.android.apps.maps");
        put(R.drawable.si_waze, 0xFF33CCFF, "com.waze");
        put(R.drawable.si_here, 0xFF00AFAA, "com.here.app.maps");
        put(R.drawable.si_spotify, 0xFF1DB954, "com.spotify.music");
        put(R.drawable.si_youtubemusic, 0xFFFF0000, "com.google.android.apps.youtube.music");
        put(R.drawable.si_applemusic, 0xFFFA243C, "com.apple.android.music");
        put(R.drawable.si_deezer, 0xFFA238FF, "deezer.android.app");
        put(R.drawable.si_soundcloud, 0xFFFF5500, "com.soundcloud.android");
        put(R.drawable.si_shazam, 0xFF0088FF, "com.shazam.android");
        put(R.drawable.si_audible, 0xFFF8991C, "com.audible.application");
        put(R.drawable.si_castbox, 0xFFF55B23, "fm.castbox.audiobook.radio.podcast");
        put(R.drawable.si_pocketcasts, 0xFFF43E37, "au.com.shiftyjelly.pocketcasts");
        put(R.drawable.si_vlcmediaplayer, 0xFFFF8800, "org.videolan.vlc");
        put(R.drawable.si_youtube, 0xFFFF0000, "com.google.android.youtube", "com.google.android.youtube.tv");
        put(R.drawable.si_youtubekids, 0xFFFF0000, "com.google.android.apps.youtube.kids");
        put(R.drawable.si_youtubestudio, 0xFFFF0000, "com.google.android.apps.youtube.creator");
        put(R.drawable.si_netflix, 0xFFE50914, "com.netflix.mediaclient", "com.netflix.ninja");
        put(R.drawable.si_twitch, 0xFF9146FF, "tv.twitch.android.app");
        put(R.drawable.si_tiktok, 0xFF000000, "com.zhiliaoapp.musically", "com.ss.android.ugc.trill");
        put(R.drawable.si_whatsapp, 0xFF25D366, "com.whatsapp", "com.whatsapp.w4b");
        put(R.drawable.si_telegram, 0xFF26A5E4, "org.telegram.messenger", "org.telegram.messenger.web");
        put(R.drawable.si_messenger, 0xFF0866FF, "com.facebook.orca");
        put(R.drawable.si_facebook, 0xFF0866FF, "com.facebook.katana");
        put(R.drawable.si_signal, 0xFF3B45FD, "org.thoughtcrime.securesms");
        put(R.drawable.si_snapchat, 0xFFFFFC00, "com.snapchat.android");
        put(R.drawable.si_x, 0xFF000000, "com.twitter.android");
        put(R.drawable.si_discord, 0xFF5865F2, "com.discord");
        put(R.drawable.si_zoom, 0xFF0B5CFF, "us.zoom.videomeetings");
        put(R.drawable.si_googlemeet, 0xFF00897B, "com.google.android.apps.tachyon", "com.google.android.apps.meetings");
        put(R.drawable.si_googlechrome, 0xFF1A73E8, "com.android.chrome", "com.chrome.beta");
        put(R.drawable.si_gmail, 0xFFD93025, "com.google.android.gm");
        put(R.drawable.si_googledrive, 0xFFF9AB00, "com.google.android.apps.docs");
        put(R.drawable.si_googlecalendar, 0xFF4285F4, "com.google.android.calendar");
        put(R.drawable.si_googlephotos, 0xFFEA4335, "com.google.android.apps.photos");
        put(R.drawable.si_googleplay, 0xFF01875F, "com.android.vending");
        put(R.drawable.si_google, 0xFF4285F4, "com.google.android.googlequicksearchbox");
        put(R.drawable.si_googleassistant, 0xFF4285F4, "com.google.android.apps.googleassistant");
        put(R.drawable.si_googlegemini, 0xFF8E75B2, "com.google.android.apps.bard");
        put(R.drawable.si_googlekeep, 0xFFFBBC04, "com.google.android.keep");
        put(R.drawable.si_googletranslate, 0xFF4285F4, "com.google.android.apps.translate");
        put(R.drawable.si_googlemessages, 0xFF1A73E8, "com.google.android.apps.messaging");
        put(R.drawable.si_googletv, 0xFF4285F4, "com.google.android.videos");
        put(R.drawable.si_googlehome, 0xFF4285F4, "com.google.android.apps.chromecast.app");
        put(R.drawable.si_googlelens, 0xFF4285F4, "com.google.ar.lens");
        put(R.drawable.si_googlenews, 0xFF174EA6, "com.google.android.apps.magazines");
        put(R.drawable.si_googleauthenticator, 0xFF4285F4, "com.google.android.apps.authenticator2");
        put(R.drawable.si_googlepay, 0xFF4285F4, "com.google.android.apps.walletnfcrel");
        put(R.drawable.si_uber, 0xFF000000, "com.ubercab");
        put(R.drawable.si_aliexpress, 0xFFFF4747, "com.alibaba.aliexpresshd");
        put(R.drawable.si_firefoxbrowser, 0xFFFF7139, "org.mozilla.firefox");
        put(R.drawable.si_opera, 0xFFFF1B2D, "com.opera.browser");
        put(R.drawable.si_brave, 0xFFFB542B, "com.brave.browser");
        put(R.drawable.si_duolingo, 0xFF58CC02, "com.duolingo");
        put(R.drawable.si_kodi, 0xFF17B2E7, "org.xbmc.kodi");
        put(R.drawable.si_plex, 0xFFEBAF00, "com.plexapp.android");
        put(R.drawable.si_androidauto, 0xFF3DDC84, "com.google.android.projection.gearhead");
        put(R.drawable.si_speedtest, 0xFF141526, "org.zwanoo.android.speedtest");
        put(R.drawable.si_paypal, 0xFF002991, "com.paypal.android.p2pmobile");
        put(R.drawable.si_reddit, 0xFFFF4500, "com.reddit.frontpage");
        put(R.drawable.si_pinterest, 0xFFBD081C, "com.pinterest");
        put(R.drawable.si_deliveroo, 0xFF00CCBC, "com.deliveroo.orderapp");
        put(R.drawable.si_crunchyroll, 0xFFFF5E00, "com.crunchyroll.crunchyroid");
        put(R.drawable.si_vimeo, 0xFF1AB7EA, "com.vimeo.android.videoapp");
        put(R.drawable.si_dailymotion, 0xFF0A0A0A, "com.dailymotion.dailymotion");
        put(R.drawable.si_threads, 0xFF000000, "com.instagram.barcelona");
        put(R.drawable.si_bluesky, 0xFF1185FE, "xyz.blueskyweb.app");
        put(R.drawable.si_wechat, 0xFF07C160, "com.tencent.mm");
        put(R.drawable.si_line, 0xFF00C300, "jp.naver.line.android");
        put(R.drawable.si_viber, 0xFF7360F2, "com.viber.voip");
        // Instagram's tile keeps its sunset: orange into magenta.
        TABLE.put("com.instagram.android", new int[]{R.drawable.si_instagram, 0xFFF58529, 0xFFDD2A7B});
    }
}
