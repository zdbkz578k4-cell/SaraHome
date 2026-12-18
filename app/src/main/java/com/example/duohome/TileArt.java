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
 * TileArt — 16:9 app tile unification engine with disk caching (cache/tiles/).
 *
 * - Every app gets the same icon-based tile: a 320x180 glass surface with the app's square icon centred, cached on disk.
 * - App banners are never drawn: they are usually English artwork (e.g. a system app's "SYSTEM TRACING" banner) that
 *   breaks the Arabic screen. A banner-shaped drawable met in place of an icon is swapped for the app's own icon,
 *   and anything still not square is fitted inside the icon box rather than squashed into it.
 */
final class TileArt {
    private static final int TILE_W = 320;
    private static final int TILE_H = 180;
    private static final int CACHE_VERSION = 10; // 10: the apps' icons as one family (AppIcons)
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

        // 3. Unified 16:9 generated tile (memory cache -> disk cache -> render)
        String cacheKey = cacheKey(ctx, entry, lightTheme);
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

        Drawable src = family(ctx) ? AppIcons.of(ctx, entry) : iconOnly(ctx, entry, fallbackIcon != null ? fallbackIcon : entry.icon);
        Bitmap rendered = buildUnifiedTile(src, entry.label, lightTheme);
        MEM.put(cacheKey, rendered);
        saveAsync(file, rendered);
        return new BitmapDrawable(ctx.getResources(), rendered);
    }

    /** The app's update time is part of the key, so an updated app gets its tile drawn again with the new icon. */
    private static String cacheKey(Context ctx, HomeActivity.AppEntry entry, boolean lightTheme) {
        return entry.pkg + "_" + entry.stamp + "_" + (lightTheme ? "L" : "D") + (family(ctx) ? "_f" : "") + "_v" + CACHE_VERSION;
    }

    private static boolean family(Context ctx) {
        return AppIcons.on(ctx.getSharedPreferences(HomeActivity.PREFS_NAME, 0));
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
            if (entry == null || entry.icon == null) continue;
            try {
                if (CustomIcons.file(ctx, entry.key).exists() || CustomIcons.file(ctx, entry.pkg).exists()) continue;
                String cacheKey = cacheKey(ctx, entry, lightTheme);
                if (MEM.get(cacheKey) != null) continue;
                File file = cacheFile(ctx, cacheKey);
                Bitmap bmp = file.exists() && file.length() > 200 ? BitmapFactory.decodeFile(file.getAbsolutePath()) : null;
                if (bmp == null) {
                    Drawable.ConstantState state = entry.icon.getConstantState();
                    if (state == null) continue;
                    Drawable src = family(ctx) ? AppIcons.of(ctx, entry) : iconOnly(ctx, entry, state.newDrawable().mutate());
                    bmp = buildUnifiedTile(src, entry.label, lightTheme);
                    saveAsync(file, bmp);
                }
                MEM.put(cacheKey, bmp);
            } catch (Exception | OutOfMemoryError error) {
                Net.warn("TileArt.warm stopped", error);
                return;
            }
        }
    }

    /** Wider than tall by more than a third: a banner or a wordmark, not an icon. */
    static boolean bannerShaped(Drawable d) {
        if (d == null) return false;
        int w = d.getIntrinsicWidth();
        int h = d.getIntrinsicHeight();
        return w > 0 && h > 0 && w * 3 > h * 4;
    }

    /** The drawable to put in the tile: never a banner when the app has a real icon. */
    private static Drawable iconOnly(Context ctx, HomeActivity.AppEntry entry, Drawable d) {
        if (!bannerShaped(d)) return d;
        try {
            Drawable icon = ctx.getPackageManager().getApplicationIcon(entry.pkg);
            if (icon != null && !bannerShaped(icon)) return icon;
        } catch (Exception error) {
            Net.warn("TileArt icon for " + entry.pkg, error);
        }
        return d; // drawn fitted (see drawableToBitmap), still better than nothing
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
        } catch (Exception ignored) {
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
            } catch (Exception error) {
                Net.warn("TileArt save", error);
                temp.delete();
                return;
            }
            if (!temp.renameTo(file)) {
                temp.delete();
            }
        });
    }

    private static Bitmap buildUnifiedTile(Drawable icon, String label, boolean lightTheme) {
        Bitmap out = Bitmap.createBitmap(TILE_W, TILE_H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        // Clean, unified neutral Liquid Glass tile surface (zero distracting per-app muddy color washes)
        int cTop = lightTheme ? 0xFFFBF7EE : 0xFF162036;
        int cBot = lightTheme ? 0xFFF0E6D4 : 0xFF0D1424;

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setShader(new LinearGradient(0, 0, 0, TILE_H, cTop, cBot, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, TILE_W, TILE_H, bgPaint);

        // Subtle top glass sheen
        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        sheen.setShader(new LinearGradient(0, 0, 0, TILE_H * 0.48f,
                lightTheme ? 0x45FFFFFF : 0x1AFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, TILE_W, TILE_H * 0.48f, sheen);

        // Delicate top hairline rim
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setColor(lightTheme ? 0x70FFFFFF : 0x26FFFFFF);
        canvas.drawRect(0, 0, TILE_W, 2, rim);

        // Crisp, clean centered app icon with rounded corners
        Bitmap iconBmp = drawableToBitmap(icon, 144);
        if (iconBmp != null) {
            int iconSize = 114;
            int left = (TILE_W - iconSize) / 2;
            int top = (TILE_H - iconSize) / 2;
            RectF dst = new RectF(left, top, left + iconSize, top + iconSize);
            canvas.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(dst, 24f, 24f, android.graphics.Path.Direction.CW);
            canvas.clipPath(clip);
            Paint imgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(iconBmp, null, dst, imgPaint);
            canvas.restore();
        }

        return out;
    }

    private static Bitmap drawableToBitmap(Drawable d, int size) {
        if (d == null) return null;
        try {
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            int w = d.getIntrinsicWidth();
            int h = d.getIntrinsicHeight();
            if (w > 0 && h > 0 && w != h) {
                // Keep its shape: fitted and centred in the square, not stretched.
                float scale = Math.min(size / (float) w, size / (float) h);
                int dw = Math.round(w * scale);
                int dh = Math.round(h * scale);
                int left = (size - dw) / 2;
                int top = (size - dh) / 2;
                d.setBounds(left, top, left + dw, top + dh);
            } else {
                d.setBounds(0, 0, size, size);
            }
            d.draw(c);
            return b;
        } catch (Exception | OutOfMemoryError e) {
            Net.warn("TileArt draw", e);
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
