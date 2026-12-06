package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import java.io.File;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Icons the user picked for single apps: a picture of their own (cut to a rounded square like the other
 * icons) or one icon out of an installed icon pack. They are saved as small PNG files in the app's own
 * storage, so they stay put when the pack or the photo is gone, and they win over packs and themed icons.
 */
final class CustomIcons {
    static final String PREF = "custom_icons";
    static final int SIZE = 192;

    private CustomIcons() {
    }

    static Set<String> keys(SharedPreferences prefs) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (String part : prefs.getString(PREF, "").split("\\|")) {
            if (part.length() > 0) {
                keys.add(part);
            }
        }
        return keys;
    }

    private static void saveKeys(SharedPreferences prefs, Set<String> keys) {
        prefs.edit().putString(PREF, TextUtils.join("|", keys)).apply();
    }

    static File file(Context context, String key) {
        File folder = new File(context.getFilesDir(), "icons");
        String safe = key.replaceAll("[^A-Za-z0-9._-]", "_");
        return new File(folder, safe + "_" + Integer.toHexString(key.hashCode()) + ".png");
    }

    static boolean has(SharedPreferences prefs, String key) {
        return keys(prefs).contains(key);
    }

    /** 4.12.1-tv: the decoded icons, by file and its time, so a folder's preview does not read its files at each redraw. */
    private static final android.util.LruCache<String, Bitmap> DECODED = new android.util.LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };

    /** The saved icon, or null. */
    static Drawable load(Context context, String key) {
        File file = file(context, key);
        if (!file.exists()) {
            return null;
        }
        String cacheKey = file.getAbsolutePath() + "@" + file.lastModified();
        Bitmap bitmap = DECODED.get(cacheKey);
        if (bitmap == null || bitmap.isRecycled()) {
            bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bitmap != null) DECODED.put(cacheKey, bitmap);
        }
        return bitmap == null ? null : new BitmapDrawable(context.getResources(), bitmap);
    }

    static void clear(Context context, SharedPreferences prefs, String key) {
        Set<String> keys = keys(prefs);
        keys.remove(key);
        saveKeys(prefs, keys);
        File file = file(context, key);
        if (file.exists() && !file.delete()) {
            file.deleteOnExit();
        }
    }

    /** Centre square of the picture inside a rounded square with the corner of One UI's icons. */
    static Bitmap rounded(Bitmap picture) {
        int side = Math.min(picture.getWidth(), picture.getHeight());
        float scale = SIZE / (float) side;
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate(-(picture.getWidth() - side) / 2f * scale, -(picture.getHeight() - side) / 2f * scale);
        BitmapShader shader = new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(matrix);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setShader(shader);
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        // Same inset as adaptive icons drawn by the system, so the picture isn't bigger than its neighbours.
        float inset = SIZE * 0.04f;
        RectF shape = new RectF(inset, inset, SIZE - inset, SIZE - inset);
        float radius = shape.width() * 0.30f;
        canvas.drawRoundRect(shape, radius, radius, paint);
        return out;
    }

}
