package com.example.duohome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

/**
 * 4.12.1-tv: the transparent «liquid glass» of the dock.
 *
 * <p>The glass shows what is really behind it: the part of the wallpaper under the dock, blurred (not the whole
 * wallpaper squeezed into the dock, as {@code TvBackdrops.LiquidGlassDrawable} does), with only a light veil.
 * On Android 13+ an AGSL lens does what the GitHub liquid-glass work does (Kyant0/AndroidLiquidGlass,
 * QmDeve/AndroidLiquidGlassView): near the rim the picture bends along a circular lens profile, the colours part
 * slightly (dispersion), and a light from the top-left draws a specular edge. Below Android 13, on low-RAM boxes
 * or if the shader fails, the same blurred crop with a drawn rim and highlight.
 *
 * <p>The wallpaper is static, so its pictures are made once per theme (320x180 blurred, 480x270 sharp, ~750 KB).
 */
final class SaraLiquidGlass {

    private SaraLiquidGlass() { }

    private static String sharpKey;
    private static Bitmap sharpBmp;

    /** A small, unblurred copy of the wallpaper, for the crisp refraction at the rim. */
    private static Bitmap sharp(Context c, TvBackdrops.Theme t) {
        if (t.id.equals(sharpKey) && sharpBmp != null && !sharpBmp.isRecycled()) return sharpBmp;
        try {
            Bitmap b = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888);
            Drawable bg = TvBackdrops.createDrawable(c, t, true);
            bg.setBounds(0, 0, 480, 270);
            bg.draw(new Canvas(b));
            sharpKey = t.id;
            sharpBmp = b;
            return b;
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * The dock's background. {@code backdrop} is the view whose background is the wallpaper; {@code host} the dock.
     * Returns the old glass if the wallpaper picture cannot be made.
     */
    static Drawable dock(Context c, TvBackdrops.Theme t, View host, View backdrop, float radiusPx) {
        return dock(c, t, host, backdrop, radiusPx, t.light);
    }

    /** 4.13.0-tv: {@code light} as measured under the dock ({@link WallTone}), so a light photo gets the light veil. */
    static Drawable dock(Context c, TvBackdrops.Theme t, View host, View backdrop, float radiusPx, boolean light) {
        Bitmap blurred = TvBackdrops.getPreBakedGlassBitmap(c, t);
        if (blurred == null) {
            return TvBackdrops.createLiquidGlassDrawable(c, t, light ? 0x66FFFDF8 : 0x55101829,
                    light ? 0xCCFFFFFF : 0x44FFFFFF, radiusPx);
        }
        boolean lens = Build.VERSION.SDK_INT >= 33 && !SaraTvMotion.lowRam(c);
        Bitmap crisp = lens ? sharp(c, t) : null;
        return new DockGlass(host, backdrop, blurred, crisp, light, radiusPx);
    }

    /** The lens (AGSL). Coordinates are the dock's own pixels; both pictures are already placed under the dock. */
    private static final String LENS =
            "uniform shader blurImg;\n"
            + "uniform shader sharpImg;\n"
            + "uniform float2 size;\n"
            + "uniform float radius;\n"
            + "uniform float edge;\n"
            + "uniform float depth;\n"
            + "uniform float disp;\n"
            + "uniform float light;\n"
            + "float sdRound(float2 p, float2 b, float r) {\n"
            + "  float2 q = abs(p) - b + r;\n"
            + "  return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;\n"
            + "}\n"
            + "half4 main(float2 xy) {\n"
            + "  float2 c = size * 0.5;\n"
            + "  float2 p = xy - c;\n"
            + "  float d = sdRound(p, c, radius);\n"
            + "  float2 n = float2(sdRound(p + float2(1.0, 0.0), c, radius) - sdRound(p - float2(1.0, 0.0), c, radius),\n"
            + "                    sdRound(p + float2(0.0, 1.0), c, radius) - sdRound(p - float2(0.0, 1.0), c, radius));\n"
            + "  n = n / max(length(n), 0.0001);\n"
            + "  float t = clamp(1.0 + d / edge, 0.0, 1.0);\n"
            + "  float bend = depth * (1.0 - sqrt(max(0.0, 1.0 - t * t)));\n"
            + "  float2 q = xy - n * bend;\n"
            + "  float2 sp = n * disp * t;\n"
            + "  float3 col = float3(float(blurImg.eval(q + sp).r), float(blurImg.eval(q).g), float(blurImg.eval(q - sp).b));\n"
            + "  float3 crisp = float3(sharpImg.eval(q).rgb);\n"
            + "  col = mix(col, crisp, t * 0.5);\n"
            + "  float3 veil = light > 0.5 ? float3(1.0, 0.992, 0.972) : float3(0.05, 0.08, 0.15);\n"
            + "  col = mix(col, veil, light > 0.5 ? 0.20 : 0.26);\n"
            + "  float rim = smoothstep(0.72, 1.0, t);\n"
            + "  float key = pow(max(0.0, dot(n, normalize(float2(-0.45, -1.0)))), 2.5) * rim;\n"
            + "  float back = pow(max(0.0, dot(n, normalize(float2(0.45, 1.0)))), 3.0) * rim * 0.35;\n"
            + "  col += float3(key * 0.60 + back);\n"
            + "  col *= 1.0 - 0.05 * t;\n"
            + "  float a = 1.0 - smoothstep(-1.0, 0.5, d);\n"
            + "  return half4(half3(col * a), half(a));\n"
            + "}\n";

    static final class DockGlass extends Drawable {
        private final View host;
        private final View backdrop;
        private final Bitmap blurred;
        private final Bitmap crisp;
        private final boolean light;
        private final float radius;
        private final BitmapShader blurShader;
        private final BitmapShader crispShader;
        private final Matrix mBlur = new Matrix();
        private final Matrix mCrisp = new Matrix();
        private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path clip = new Path();
        private final int[] a = new int[2];
        private final int[] b = new int[2];
        private Object lens; // RuntimeShader on 33+; Object so the class loads on older Android
        private boolean lensFailed;

        DockGlass(View host, View backdrop, Bitmap blurred, Bitmap crisp, boolean light, float radius) {
            this.host = host;
            this.backdrop = backdrop;
            this.blurred = blurred;
            this.crisp = crisp;
            this.light = light;
            this.radius = radius;
            blurShader = new BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            crispShader = crisp == null ? null : new BitmapShader(crisp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            glass.setShader(blurShader);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            rect.set(bounds);
            clip.reset();
            clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        }

        /** Puts a picture of the whole wallpaper so that the part under the dock lies under the dock. */
        private void place(Bitmap bmp, BitmapShader sh, Matrix m) {
            float sx = backdrop.getWidth() / (float) bmp.getWidth();
            float sy = backdrop.getHeight() / (float) bmp.getHeight();
            m.setScale(sx, sy);
            m.postTranslate(a[0] - b[0] + getBounds().left, a[1] - b[1] + getBounds().top);
            sh.setLocalMatrix(m);
        }

        @Override
        public void draw(Canvas c) {
            Rect bd = getBounds();
            if (bd.width() <= 0 || bd.height() <= 0) return;
            boolean placed = backdrop.getWidth() > 0 && !blurred.isRecycled();
            if (placed) {
                backdrop.getLocationInWindow(a);
                host.getLocationInWindow(b);
                place(blurred, blurShader, mBlur);
                if (crisp != null && !crisp.isRecycled()) place(crisp, crispShader, mCrisp);
            }
            if (placed && drawLens(c, bd)) {
                hairline(c);
                return;
            }
            // The plain glass: the blurred wallpaper under the dock, a light veil, a highlight and a rim.
            if (placed) c.drawRoundRect(rect, radius, radius, glass);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(light ? 0x38FFFDF8 : 0x40101829);
            c.drawRoundRect(rect, radius, radius, paint);
            int save = c.save();
            c.clipPath(clip);
            paint.setShader(new LinearGradient(0, rect.top, 0, rect.top + bd.height() * 0.45f,
                    light ? 0x55FFFFFF : 0x2EFFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP));
            c.drawRect(rect, paint);
            paint.setShader(new LinearGradient(0, rect.bottom - bd.height() * 0.25f, 0, rect.bottom,
                    Color.TRANSPARENT, light ? 0x14000000 : 0x24000000, Shader.TileMode.CLAMP));
            c.drawRect(rect, paint);
            c.restoreToCount(save);
            hairline(c);
        }

        /** The rim: bright at the top where the light falls, faint at the bottom. */
        private void hairline(Canvas c) {
            float w = Math.max(1f, radius / 18f);
            RectF r = new RectF(rect);
            r.inset(w / 2f, w / 2f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(w);
            paint.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    light ? 0xE6FFFFFF : 0x80FFFFFF, light ? 0x40FFFFFF : 0x1FFFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, radius, radius, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
        }

        private boolean drawLens(Canvas c, Rect bd) {
            if (Build.VERSION.SDK_INT < 33 || crispShader == null || lensFailed) return false;
            try {
                RuntimeShader s = (RuntimeShader) lens;
                if (s == null) {
                    s = new RuntimeShader(LENS);
                    lens = s;
                }
                s.setInputShader("blurImg", blurShader);
                s.setInputShader("sharpImg", crispShader);
                s.setFloatUniform("size", bd.width(), bd.height());
                s.setFloatUniform("radius", Math.min(radius, bd.height() / 2f));
                s.setFloatUniform("edge", Math.min(bd.height() * 0.42f, radius * 1.25f));
                s.setFloatUniform("depth", radius * 0.55f);
                s.setFloatUniform("disp", Math.max(1f, radius * 0.07f));
                s.setFloatUniform("light", light ? 1f : 0f);
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(s);
                int save = c.save();
                c.translate(bd.left, bd.top);
                c.drawRect(0, 0, bd.width(), bd.height(), paint);
                c.restoreToCount(save);
                paint.setShader(null);
                return true;
            } catch (Throwable e) {
                lensFailed = true;
                paint.setShader(null);
                Net.warn("SaraGlass", "lens", e);
                return false;
            }
        }

        @Override
        public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), radius);
            outline.setAlpha(0.45f);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
