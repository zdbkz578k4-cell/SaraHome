package com.example.duohome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

/**
 * 4.8.1-car: the identity backdrops, drawn in code and baked once into a bitmap of the size they are shown at
 * (the home, the picker's thumbnails, the 320x180 glass bake). Drawing then is one drawBitmap: no gradients,
 * paths or patterns are computed per frame, so they cost nothing while driving.
 *
 * All of them stay dark enough for the white Arabic type and the glass cards: even at the brightest point of the calm
 * day white text keeps a contrast of about 5:1, and every scene ends in a soft vignette.
 */
final class IdentityBackdrops {
    static final int STYLE_SARA = 10;
    static final int STYLE_SARA_NIGHT = 11;
    static final int STYLE_SARA_DAY = 12;
    static final int STYLE_COBALT = 13;
    static final int STYLE_DUSK = 14;
    static final int STYLE_EMERALD = 15;
    static final int STYLE_NAJDI = 16;
    static final int STYLE_GIRIH = 17;

    /** The identity's own colours. */
    static final int CORAL = 0xFFFF7A6B;
    static final int COBALT = 0xFF3D5AFE;

    private IdentityBackdrops() {
    }

    static boolean handles(int style) {
        return style >= STYLE_SARA && style <= STYLE_GIRIH;
    }

    static Drawable create(CarBackdrops.Theme t) {
        return new Baked(t);
    }

    /** Baked scenes by id and size: the home's (about 4 MB), thumbnails and the glass bake, at most ~18 MB. */
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(18 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };

    static void clearCache() {
        CACHE.evictAll();
    }

    static Bitmap bake(CarBackdrops.Theme t, int w, int h) {
        String key = t.id + ":" + w + "x" + h;
        Bitmap bmp = CACHE.get(key);
        if (bmp != null && !bmp.isRecycled()) return bmp;
        try {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError e) {
            return null;
        }
        paint(t, new Canvas(bmp), w, h);
        CACHE.put(key, bmp);
        return bmp;
    }

    private static final class Baked extends Drawable {
        private final CarBackdrops.Theme theme;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private Bitmap bmp;

        Baked(CarBackdrops.Theme theme) {
            this.theme = theme;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            if (bmp == null || bmp.isRecycled() || bmp.getWidth() != w || bmp.getHeight() != h) {
                bmp = bake(theme, w, h);
            }
            if (bmp != null) {
                canvas.drawBitmap(bmp, b.left, b.top, paint);
            } else {
                // Out of memory: the plain gradient, drawn directly (still cheap).
                paint.setShader(new LinearGradient(0, 0, w * 0.2f, h, theme.skyColors[0], theme.skyColors[3], Shader.TileMode.CLAMP));
                canvas.drawRect(b, paint);
                paint.setShader(null);
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ---------------------------------------------------------------- painting (runs once per size)

    private static void paint(CarBackdrops.Theme t, Canvas c, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float m = Math.max(w, h);
        // 1. The base: a gentle diagonal through the theme's four colours.
        p.setShader(new LinearGradient(0, 0, w * 0.35f, h, t.skyColors, new float[]{0f, 0.38f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        switch (t.style) {
            case STYLE_SARA:
                glow(c, p, w * 0.86f, h * 0.06f, m * 0.55f, 0x66FF7A6B);
                glow(c, p, w * 0.10f, h * 1.02f, m * 0.60f, 0x5C3D5AFE);
                glow(c, p, w * 0.48f, h * 0.55f, m * 0.40f, 0x1FB388FF);
                starLattice(c, p, w, h, h * 0.30f, 0x12FFFFFF, w * 0.0f, h * 0.0f, m * 0.55f);
                break;
            case STYLE_SARA_NIGHT:
                glow(c, p, w * 0.88f, h * 0.02f, m * 0.45f, 0x38FF7A6B);
                glow(c, p, w * 0.08f, h * 1.05f, m * 0.55f, 0x383D5AFE);
                stars(c, p, w, h, 70, 17L, 0.60f);
                crescent(c, p, w * 0.16f, h * 0.20f, Math.min(w, h) * 0.05f, 0xD9FFF1E0, t.skyColors[0]);
                break;
            case STYLE_SARA_DAY:
                glow(c, p, w * 0.80f, -h * 0.10f, m * 0.62f, 0x58FFC2A0);
                glow(c, p, w * 0.12f, h * 0.95f, m * 0.55f, 0x404F6BFF);
                glow(c, p, w * 0.50f, h * 0.40f, m * 0.45f, 0x1AFFFFFF);
                arcs(c, p, w * 0.80f, -h * 0.10f, m, 0x16FFFFFF);
                break;
            case STYLE_COBALT:
                glow(c, p, w * 0.22f, h * 0.10f, m * 0.58f, 0x664F6BFF);
                glow(c, p, w * 0.92f, h * 0.95f, m * 0.40f, 0x2EFF7A6B);
                beams(c, p, w, h, 0x0FFFFFFF);
                stars(c, p, w, h, 45, 29L, 0.45f);
                break;
            case STYLE_DUSK:
                glow(c, p, w * 0.62f, h * 0.78f, m * 0.55f, 0x80FF7A6B);
                glow(c, p, w * 0.62f, h * 0.80f, m * 0.22f, 0x66FFC48A);
                glow(c, p, w * 0.10f, h * 0.05f, m * 0.45f, 0x333D5AFE);
                stars(c, p, w, h * 0.45f, 30, 41L, 0.40f);
                dunes(c, p, w, h, 0xF0251230, 0xFF160A1E);
                break;
            case STYLE_EMERALD:
                glow(c, p, w * 0.75f, h * 0.15f, m * 0.55f, 0x5522C39A);
                glow(c, p, w * 0.12f, h * 0.95f, m * 0.45f, 0x333D5AFE);
                stars(c, p, w, h, 55, 53L, 0.55f);
                crescent(c, p, w * 0.82f, h * 0.22f, Math.min(w, h) * 0.055f, 0xE6E9FFF4, 0xFF0A2427);
                starLattice(c, p, w, h, h * 0.34f, 0x0E9EFFE0, w * 0.0f, h * 1.0f, m * 0.50f);
                break;
            case STYLE_NAJDI:
                glow(c, p, w * 0.85f, h * 0.10f, m * 0.50f, 0x4DFF7A6B);
                glow(c, p, w * 0.15f, h * 0.20f, m * 0.45f, 0x333D5AFE);
                najdiBand(c, p, w, h, h * 0.84f, h * 0.13f, 0x2EFFD7B0, 0x1FFF7A6B);
                najdiBand(c, p, w, h, h * 0.03f, h * 0.07f, 0x14FFD7B0, 0x10FF7A6B);
                break;
            case STYLE_GIRIH:
            default:
                glow(c, p, w * 0.50f, h * 0.45f, m * 0.55f, 0x33B388FF);
                glow(c, p, w * 0.90f, h * 0.05f, m * 0.40f, 0x40FF7A6B);
                glow(c, p, w * 0.05f, h * 0.95f, m * 0.45f, 0x403D5AFE);
                starLattice(c, p, w, h, h * 0.24f, 0x16FFFFFF, w * 0.5f, h * 0.5f, m * 0.75f);
                break;
        }
        vignette(c, p, w, h);
    }

    private static void glow(Canvas c, Paint p, float x, float y, float r, int color) {
        p.setShader(new RadialGradient(x, y, Math.max(1f, r),
                new int[]{color, (color & 0x00FFFFFF) | (((color >>> 24) * 2 / 5) << 24), color & 0x00FFFFFF},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, c.getWidth(), c.getHeight(), p);
        p.setShader(null);
    }

    /** Darker edges and a darker bottom, where the apps and the cards sit. */
    private static void vignette(Canvas c, Paint p, int w, int h) {
        p.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x22000000, 0x00000000, 0x38000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * 0.5f, h * 0.5f, Math.max(w, h) * 0.75f,
                new int[]{0x00000000, 0x00000000, 0x30000000}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    private static void stars(Canvas c, Paint p, float w, float h, int count, long seed, float maxAlpha) {
        java.util.Random r = new java.util.Random(seed);
        float unit = Math.max(1f, Math.min(w, h) / 300f);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < count; i++) {
            float x = r.nextFloat() * w;
            float y = r.nextFloat() * h * 0.8f;
            float rad = unit * (0.5f + r.nextFloat() * 1.0f);
            int a = Math.round(255 * maxAlpha * (0.35f + 0.65f * r.nextFloat()));
            p.setColor((a << 24) | 0x00FFF6EA);
            c.drawCircle(x, y, rad, p);
        }
    }

    private static void crescent(Canvas c, Paint p, float x, float y, float r, int color, int sky) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, r * 3.2f, new int[]{(color & 0x00FFFFFF) | 0x30000000, color & 0x00FFFFFF},
                null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r * 3.2f, p);
        p.setShader(null);
        Path moon = new Path();
        moon.addCircle(x, y, r, Path.Direction.CW);
        Path bite = new Path();
        bite.addCircle(x + r * 0.42f, y - r * 0.16f, r * 0.86f, Path.Direction.CW);
        moon.op(bite, Path.Op.DIFFERENCE);
        p.setColor(color);
        c.drawPath(moon, p);
    }

    /** Concentric arcs from the sun: the calm day's only ornament. */
    private static void arcs(Canvas c, Paint p, float x, float y, float m, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, m / 900f));
        p.setColor(color);
        for (int i = 1; i <= 5; i++) {
            c.drawCircle(x, y, m * 0.11f * i, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Soft diagonal beams of light. */
    private static void beams(Canvas c, Paint p, int w, int h, int color) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 3; i++) {
            float x0 = w * (0.15f + 0.22f * i);
            Path beam = new Path();
            beam.moveTo(x0, 0);
            beam.lineTo(x0 + w * 0.07f, 0);
            beam.lineTo(x0 + w * 0.32f, h);
            beam.lineTo(x0 + w * 0.18f, h);
            beam.close();
            p.setShader(new LinearGradient(0, 0, 0, h, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawPath(beam, p);
        }
        p.setShader(null);
    }

    private static void dunes(Canvas c, Paint p, int w, int h, int far, int near) {
        p.setStyle(Paint.Style.FILL);
        Path a = new Path();
        a.moveTo(0, h * 0.80f);
        a.cubicTo(w * 0.22f, h * 0.70f, w * 0.48f, h * 0.86f, w * 0.70f, h * 0.76f);
        a.cubicTo(w * 0.84f, h * 0.70f, w * 0.94f, h * 0.74f, w, h * 0.78f);
        a.lineTo(w, h);
        a.lineTo(0, h);
        a.close();
        p.setColor(far);
        c.drawPath(a, p);
        Path b = new Path();
        b.moveTo(0, h * 0.92f);
        b.cubicTo(w * 0.30f, h * 0.84f, w * 0.62f, h * 0.96f, w, h * 0.88f);
        b.lineTo(w, h);
        b.lineTo(0, h);
        b.close();
        p.setColor(near);
        c.drawPath(b, p);
        // The sun's rim on the far crest.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, h / 400f));
        p.setColor(0x33FF9E7A);
        c.drawPath(a, p);
        p.setStyle(Paint.Style.FILL);
    }

    /**
     * Eight-pointed stars (two squares turned 45°), the khatam of Islamic geometry, in a lattice that fades out from
     * a centre point, so it is felt rather than seen behind the cards.
     */
    private static void starLattice(Canvas c, Paint p, int w, int h, float cell, int color, float fx, float fy, float fade) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, cell / 70f));
        float half = cell * 0.30f;
        int baseA = color >>> 24;
        Path star = new Path();
        for (float y = cell * 0.5f; y < h + cell; y += cell) {
            int rowIdx = Math.round(y / cell);
            float off = (rowIdx % 2 == 0) ? 0f : cell * 0.5f;
            for (float x = off; x < w + cell; x += cell) {
                float d = (float) Math.hypot(x - fx, y - fy);
                float k = 1f - d / fade;
                if (k <= 0.02f) continue;
                int a = Math.round(baseA * k);
                if (a <= 0) continue;
                p.setColor((a << 24) | (color & 0x00FFFFFF));
                star.reset();
                star.addRect(x - half, y - half, x + half, y + half, Path.Direction.CW);
                c.drawPath(star, p);
                c.save();
                c.rotate(45f, x, y);
                c.drawPath(star, p);
                c.restore();
                // Links to the neighbours: the girih grid.
                c.drawLine(x + half * 1.414f, y, x + cell - half * 1.414f, y, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** A Sadu/Najdi band: a row of triangles over a chain of diamonds, between two thin rules. */
    private static void najdiBand(Canvas c, Paint p, int w, int h, float top, float height, int ink, int fill) {
        float tri = height * 0.55f;
        float step = tri * 1.1f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, height / 40f));
        p.setColor(ink);
        c.drawLine(0, top, w, top, p);
        c.drawLine(0, top + height, w, top + height, p);
        Path path = new Path();
        // Triangles (the «مثلثات» of Najdi doors and Sadu weaving)
        for (float x = 0; x < w + step; x += step) {
            path.reset();
            path.moveTo(x, top + tri);
            path.lineTo(x + step * 0.5f, top + height * 0.12f);
            path.lineTo(x + step, top + tri);
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(fill);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(ink);
            c.drawPath(path, p);
        }
        // Diamonds beneath
        float dy = top + tri + (height - tri) * 0.5f;
        float dr = (height - tri) * 0.38f;
        for (float x = step * 0.5f; x < w + step; x += step) {
            path.reset();
            path.moveTo(x, dy - dr);
            path.lineTo(x + dr, dy);
            path.lineTo(x, dy + dr);
            path.lineTo(x - dr, dy);
            path.close();
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.TRANSPARENT);
    }
}
