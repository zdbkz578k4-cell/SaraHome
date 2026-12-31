package com.example.duohome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TileArt — the dock's tiles, one family, with disk caching (cache/tiles/).
 *
 * 4.18.0-tv: every app stands on its own colour. An icon with a plain ground gives that ground to the whole tile and
 * only its mark is drawn on it; another icon is drawn whole on a deep shade of its colour. An app with no icon worth
 * drawing shows its TV banner, and one with neither its first letter.
 */
final class TileArt {
    private static final int TILE_W = 320;
    private static final int TILE_H = 180;
    private static final int CACHE_VERSION = 11; // 11: the app's own colour; 10: larger icons; 9: banners fitted 16:9, Arabic monogram when an app has no art
    private static final int TILE_BYTES = TILE_W * TILE_H * 4;

    /** Measured in bytes (an eighth of the app's memory, at most 48 MB), not in a fixed number of tiles. */
    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(cacheBytes()) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };

    /** One thread writes the tiles to disk, however many are drawn at once. */
    private static final ExecutorService SAVER = Executors.newSingleThreadExecutor();

    private static int cacheBytes() {
        long eighth = Runtime.getRuntime().maxMemory() / 8;
        return (int) Math.max(8L * 1024 * 1024, Math.min(eighth, 48L * 1024 * 1024));
    }

    private TileArt() {
    }

    static Drawable tileFor(Context ctx, HomeActivity.AppEntry entry, Drawable fallbackIcon, boolean lightTheme) {
        if (entry == null) return fallbackIcon;

        // 1. An icon the user picked for this app (saved by CustomIcons) always wins; its tile is kept in memory too.
        File customFile = CustomIcons.file(ctx, entry.key);
        if (!customFile.exists()) customFile = CustomIcons.file(ctx, entry.pkg);
        if (customFile.exists()) {
            String customKey = "custom_" + customFile.getName() + "_" + customFile.lastModified() + "_" + (lightTheme ? "L" : "D");
            Bitmap tile = MEM.get(customKey);
            if (tile == null) {
                Bitmap picture = BitmapFactory.decodeFile(customFile.getAbsolutePath());
                if (picture != null) {
                    tile = buildUnifiedTile(new BitmapDrawable(ctx.getResources(), picture), entry.label, lightTheme);
                    MEM.put(customKey, tile);
                }
            }
            if (tile != null) {
                return new BitmapDrawable(ctx.getResources(), tile);
            }
        }

        // 3. Unified 16:9 generated tile (memory cache -> disk cache -> render).
        // 4.8.1-tv: the chosen icon pack's drawing of the app comes before the app's own art (and is in the key).
        Drawable packIcon = IconPacks.icon(ctx, entry.component);
        String cacheKey = cacheKey(entry, lightTheme) + IconPacks.tag(ctx) + (packIcon != null ? "_p" : "");
        Bitmap cached = MEM.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            return new BitmapDrawable(ctx.getResources(), cached);
        }

        File file = cacheFile(ctx, cacheKey);
        if (file.exists() && file.length() > 200) {
            Bitmap disk = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (disk != null) {
                MEM.put(cacheKey, disk);
                return new BitmapDrawable(ctx.getResources(), disk);
            }
        }

        Drawable src = packIcon != null ? packIcon : source(fallbackIcon != null ? fallbackIcon : entry.icon, entry.banner);
        Bitmap rendered = buildUnifiedTile(src, entry.label, lightTheme);
        MEM.put(cacheKey, rendered);
        saveAsync(file, rendered);
        return new BitmapDrawable(ctx.getResources(), rendered);
    }

    /** The app's update time is part of the key, so an updated app gets its tile drawn again with the new icon. */
    private static String cacheKey(HomeActivity.AppEntry entry, boolean lightTheme) {
        return entry.pkg + "_" + entry.stamp + "_" + (lightTheme ? "L" : "D") + (entry.banner != null ? "_B" : "") + "_v" + CACHE_VERSION;
    }

    /**
     * Fills the memory cache for these apps, from disk or by drawing them, as far as it holds. Runs on a background
     * thread: it draws from a private copy of each icon, never the one the screen may be drawing at that moment.
     */
    static void warm(Context ctx, List<HomeActivity.AppEntry> entries, boolean lightTheme) {
        pruneDisk(ctx);
        int room = Math.max(0, MEM.maxSize() / TILE_BYTES - 4);
        for (int i = 0; i < entries.size() && i < room; i++) {
            HomeActivity.AppEntry entry = entries.get(i);
            if (entry == null) continue;
            Drawable art = source(entry.icon, entry.banner);
            try {
                if (CustomIcons.file(ctx, entry.key).exists() || CustomIcons.file(ctx, entry.pkg).exists()) continue;
                String cacheKey = cacheKey(entry, lightTheme);
                if (MEM.get(cacheKey) != null) continue;
                File file = cacheFile(ctx, cacheKey);
                Bitmap bmp = file.exists() && file.length() > 200 ? BitmapFactory.decodeFile(file.getAbsolutePath()) : null;
                if (bmp == null) {
                    Drawable.ConstantState state = art == null ? null : art.getConstantState();
                    if (art != null && state == null) continue;
                    bmp = buildUnifiedTile(state == null ? null : state.newDrawable().mutate(), entry.label, lightTheme);
                    saveAsync(file, bmp);
                }
                MEM.put(cacheKey, bmp);
            } catch (Exception | OutOfMemoryError failed) {
                android.util.Log.w("SaraTiles", "warm stopped", failed);
                return;
            }
        }
    }

    private static boolean pruned;

    /**
     * Once per run: tiles of an older format, and any tile not drawn for 90 days (left behind by app updates,
     * whose new tile has a new name), are removed. A tile still in use is simply drawn again.
     */
    private static void pruneDisk(Context ctx) {
        if (pruned) return;
        pruned = true;
        File dir = new File(ctx.getCacheDir(), "tiles");
        File[] files = dir.listFiles();
        if (files == null) return;
        File marker = new File(dir, ".format" + CACHE_VERSION);
        boolean newFormat = !marker.exists();
        long oldest = System.currentTimeMillis() - 90L * 24 * 3600 * 1000;
        for (File f : files) {
            if (f.isFile() && !f.equals(marker) && (newFormat || f.lastModified() < oldest)) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        try {
            //noinspection ResultOfMethodCallIgnored
            marker.createNewFile();
        } catch (Exception quiet) {
            Quiet.log("TileArt:159", quiet);
        }
    }

    /** Called when the system is short of memory. */
    static void trim() {
        MEM.evictAll();
    }

    private static File cacheFile(Context ctx, String key) {
        File dir = new File(ctx.getCacheDir(), "tiles");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return new File(dir, hashKey(key) + ".png");
    }

    private static void saveAsync(final File file, final Bitmap bmp) {
        SAVER.execute(() -> {
            // Written next to the target first, so a tile cut off half way is never read back.
            File temp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 92, out);
            } catch (Exception failed) {
                android.util.Log.w("SaraTiles", "tile not saved", failed);
                temp.delete();
                return;
            }
            if (!temp.renameTo(file)) {
                temp.delete();
            }
        });
    }

    /** The icon, unless it is missing or too small to be drawn large; then the TV banner. */
    private static Drawable source(Drawable icon, Drawable banner) {
        boolean drawn = icon != null && (icon.getIntrinsicWidth() < 0 || icon.getIntrinsicWidth() >= 72);
        return drawn || banner == null ? icon : banner;
    }

    private static Bitmap buildUnifiedTile(Drawable icon, String label, boolean lightTheme) {
        Bitmap out = Bitmap.createBitmap(TILE_W, TILE_H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        // tv-audit: an app's own 16:9 leanback banner fills the tile (kept whole, letterboxed), as Android TV shows it.
        if (isBanner(icon)) {
            ground(canvas, 0xFF1A2233);
            drawBanner(canvas, icon);
            return out;
        }
        // tv-audit: an app with no usable icon gets an Arabic-friendly monogram, never an English placeholder.
        if (icon == null || icon.getIntrinsicWidth() == 0 || icon.getIntrinsicHeight() == 0) {
            ground(canvas, 0xFF1A2233);
            drawMonogram(canvas, label, lightTheme);
            return out;
        }

        Bitmap iconBmp = drawableToBitmap(icon, ICON_PX);
        if (iconBmp == null) {
            ground(canvas, 0xFF1A2233);
            return out;
        }
        int[] px = new int[ICON_PX * ICON_PX];
        iconBmp.getPixels(px, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX);
        int plain = Plain.plainGround(px, ICON_PX);
        ground(canvas, plain != 0 ? plain : tileColor(px));
        if (plain != 0) {
            // The icon's own ground is the tile's: taken away here, so the mark stands on it with no square round it.
            for (int i = 0; i < px.length; i++) px[i] = Plain.without(px[i], plain);
            iconBmp.setPixels(px, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX);
        }
        int size = plain != 0 ? 158 : 116;
        RectF dst = new RectF((TILE_W - size) / 2f, (TILE_H - size) / 2f, (TILE_W + size) / 2f, (TILE_H + size) / 2f);
        canvas.save();
        android.graphics.Path clip = new android.graphics.Path();
        // A plain ground: the icon's outer tenth is only its shape, and is cut away.
        float in = plain != 0 ? size * 0.10f : 0f;
        clip.addRoundRect(dst.left + in, dst.top + in, dst.right - in, dst.bottom - in, 26f, 26f, android.graphics.Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawBitmap(iconBmp, null, dst, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        canvas.restore();

        return out;
    }

    /**
     * 4.18.1-tv: the mark alone of an icon whose plain ground is dark, to stand on a coloured card with no black square
     * round it; null for any other icon (a mark made for a light ground may not show on a deep one).
     */
    static Bitmap darkMark(Drawable icon) {
        Bitmap whole = icon == null ? null : drawableToBitmap(icon, ICON_PX);
        if (whole == null) return null;
        int[] px = new int[ICON_PX * ICON_PX];
        whole.getPixels(px, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX);
        int plain = Plain.plainGround(px, ICON_PX);
        if (plain == 0 || !Plain.dark(plain)) return null;
        int edge = ICON_PX / 10; // the icon's outer tenth is only its shape
        for (int i = 0; i < px.length; i++) {
            int x = i % ICON_PX, y = i / ICON_PX;
            boolean out = x < edge || y < edge || x >= ICON_PX - edge || y >= ICON_PX - edge;
            px[i] = out ? 0 : Plain.without(px[i], plain);
        }
        whole.setPixels(px, 0, ICON_PX, 0, 0, ICON_PX, ICON_PX);
        return whole;
    }

    private static final int ICON_PX = 192;

    /** The tile's ground: the colour, a little lighter above and darker below, with a line of light on its top edge. */
    private static void ground(Canvas canvas, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, TILE_H, Plain.toward(color, 0xFFFFFFFF, 0.09f), Plain.toward(color, 0xFF000000, 0.14f),
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, TILE_W, TILE_H, p);
        p.setShader(null);
        p.setColor(0x45FFFFFF);
        canvas.drawRect(0, 0, TILE_W, 2, p);
    }

    /** The colours alone, apart from the cache above, so the build's tests can reach them. */
    static final class Plain {
        /** Pure: {@code c} moved towards {@code to} by a share, opaque. */
        static int toward(int c, int to, float share) {
            int out = 0xFF;
            for (int s = 16; s >= 0; s -= 8) {
                int a = (c >> s) & 0xFF, b = (to >> s) & 0xFF;
                out = (out << 8) | Math.round(a + (b - a) * share);
            }
            return out;
        }

        /** Pure: the largest difference between two colours in red, green or blue. */
        static int apart(int a, int b) {
            int most = 0;
            for (int s = 16; s >= 0; s -= 8) most = Math.max(most, Math.abs(((a >> s) & 0xFF) - ((b >> s) & 0xFF)));
            return most;
        }

        /**
         * Pure: the colour of an icon's plain ground, or 0 when it has none: the middles of its four sides, an eighth of
         * the way in (inside a round icon too), opaque and alike.
         */
        static int plainGround(int[] px, int n) {
            int near = n / 8, far = n - 1 - near;
            int first = 0;
            for (int k = -2; k <= 2; k++) {
                int at = n / 2 + k * n / 24;
                for (int c : new int[]{px[near * n + at], px[far * n + at], px[at * n + near], px[at * n + far]}) {
                    if ((c >>> 24) < 250) return 0;
                    if (first == 0) first = c;
                    else if (apart(first, c) > 22) return 0;
                }
            }
            return first;
        }

        /** Pure: a ground so dark that the mark on it is a light one. */
        static boolean dark(int c) {
            return Math.max((c >> 16) & 0xFF, Math.max((c >> 8) & 0xFF, c & 0xFF)) < 64;
        }

        /** Pure: a pixel with the plain ground taken out of it: clear where it is the ground, whole where it is the mark. */
        static int without(int pixel, int ground) {
            float keep = Math.max(0f, Math.min(1f, (apart(pixel, ground) - 14) / 34f));
            return (pixel & 0x00FFFFFF) | (Math.round((pixel >>> 24) * keep) << 24);
        }
    }

    /** A deep shade of an icon's own colour (its coloured pixels' average), or the night's blue when it has none. */
    private static int tileColor(int[] px) {
        long r = 0, g = 0, b = 0, n = 0;
        float[] hsv = new float[3];
        for (int i = 0; i < px.length; i += 7) {
            int c = px[i];
            if ((c >>> 24) < 128) continue;
            android.graphics.Color.colorToHSV(c, hsv);
            if (hsv[1] < 0.35f || hsv[2] < 0.35f) continue;
            r += (c >> 16) & 0xFF;
            g += (c >> 8) & 0xFF;
            b += c & 0xFF;
            n++;
        }
        if (n < px.length / 7 / 20) return 0xFF1A2233;
        android.graphics.Color.colorToHSV(0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n), hsv);
        hsv[1] = Math.min(hsv[1], 0.75f);
        hsv[2] = Math.min(hsv[2], 0.42f);
        return android.graphics.Color.HSVToColor(hsv);
    }

    /** Wider than tall by a third or more: a TV banner (320x180 and its densities), not a square icon. */
    private static boolean isBanner(Drawable d) {
        if (d == null) return false;
        int w = d.getIntrinsicWidth();
        int h = d.getIntrinsicHeight();
        return w > 0 && h > 0 && w * 3 >= h * 4;
    }

    /** The banner scaled to fit the tile without cropping, centred, on the tile's own surface. */
    private static void drawBanner(Canvas canvas, Drawable banner) {
        float w = banner.getIntrinsicWidth();
        float h = banner.getIntrinsicHeight();
        float scale = Math.min(TILE_W / w, TILE_H / h);
        int dw = Math.round(w * scale);
        int dh = Math.round(h * scale);
        int left = (TILE_W - dw) / 2;
        int top = (TILE_H - dh) / 2;
        try {
            android.graphics.Rect before = banner.copyBounds();
            banner.setBounds(left, top, left + dw, top + dh);
            banner.draw(canvas);
            banner.setBounds(before);
        } catch (Exception failed) {
            android.util.Log.w("SaraTiles", "banner not drawn", failed);
        }
    }

    /**
     * The first letter of the app's name (Arabic or Latin) in a soft cobalt-to-coral circle, for an app that gave
     * neither an icon nor a banner. No English words are drawn, so the tile reads the same in an Arabic UI.
     */
    private static void drawMonogram(Canvas canvas, String label, boolean lightTheme) {
        float cx = TILE_W / 2f;
        float cy = TILE_H / 2f;
        float r = 52f;
        Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        disc.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, 0xFF3A5BD9, 0xFFE86F5C, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r, disc);
        String letter = firstLetter(label);
        if (letter.isEmpty()) return;
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(0xFFFFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(54f);
        text.setFakeBoldText(true);
        Paint.FontMetrics m = text.getFontMetrics();
        canvas.drawText(letter, cx, cy - (m.ascent + m.descent) / 2f, text);
    }

    /** The first letter or digit of the label, upper-cased if Latin; "" when there is none. */
    static String firstLetter(String label) {
        if (label == null) return "";
        label = label.trim();
        if (label.startsWith("ال") && label.length() > 3) {
            label = label.substring(2); // "الجزيرة" -> "ج", not the article's alif
        }
        for (int i = 0; i < label.length(); ) {
            int c = label.codePointAt(i);
            if (Character.isLetterOrDigit(c)) {
                return new String(Character.toChars(Character.toUpperCase(c)));
            }
            i += Character.charCount(c);
        }
        return "";
    }

    /** The activity's leanback banner, else the app's; null when it has none. Off the main thread. */
    static Drawable loadBanner(android.content.pm.PackageManager pm, android.content.pm.ActivityInfo info) {
        if (pm == null || info == null) return null;
        try {
            Drawable banner = info.loadBanner(pm);
            if (banner == null && info.applicationInfo != null) {
                banner = info.applicationInfo.loadBanner(pm);
            }
            return banner;
        } catch (Exception | OutOfMemoryError failed) {
            android.util.Log.w("SaraTiles", "banner of " + info.packageName, failed);
            return null;
        }
    }

    private static Bitmap drawableToBitmap(Drawable d, int size) {
        if (d == null) return null;
        try {
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            d.setBounds(0, 0, size, size);
            d.draw(c);
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    private static String hashKey(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] dig = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", dig[i] & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(Math.abs(s.hashCode()));
        }
    }
}
