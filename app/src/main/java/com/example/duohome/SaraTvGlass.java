package com.example.duohome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

/**
 * [agent-tv-ui-research] Glassmorphism + ambient glow for Sara Home TV (framework only, minSdk 26).
 *
 * Not wired in yet. Pieces:
 * <ul>
 *   <li>{@link GlassDrawable}: cheap "glass" card background (gradient fill, top specular line, hairline
 *       border, focus brightening). Works on every API level, no blur, no offscreen pass.</li>
 *   <li>{@link #softwareBlur}: one-time blur of a static backdrop at 1/8 size (~130 KB at 1080p) for
 *       frosted panels on any API. Preferred even on API 31+ for static wallpapers.</li>
 *   <li>{@link FrostedDrawable}: draws the matching crop of that blurred backdrop under a card (true frosted
 *       glass without RenderEffect). Invalidate it when its container scrolls.</li>
 *   <li>{@link #setOverlayBlur}: RenderEffect blur (API 31+) of the home content behind a dialog/overlay,
 *       tvOS/visionOS-style; falls back to a dim on API &lt; 31 and on low-RAM devices.</li>
 *   <li>{@link AmbientGlowView}: animated purple gradient with drifting coral/cobalt glows. AGSL
 *       RuntimeShader on API 33+, gradient fallback below; throttled fps; static when reduce-motion.</li>
 *   <li>{@link #startBurnInShift}: tiny pixel shift for the «سكينة» screensaver clock/text (OLED safety).</li>
 * </ul>
 */
final class SaraTvGlass {

    private SaraTvGlass() { }

    static final int BG_TOP = 0xFF120F2B;
    static final int BG_BOTTOM = 0xFF3A1A4F;
    static final int CORAL = 0xFFFF7A6B;
    static final int COBALT = 0xFF4C6FFF;

    // ------------------------------------------------------------------ glass card

    static final class GlassDrawable extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint spec = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float radius;
        private final float hair;
        private float focus;

        GlassDrawable(Context c, float radiusDp) {
            float d = c.getResources().getDisplayMetrics().density;
            radius = radiusDp * d;
            hair = Math.max(1f, d);
            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(hair);
            spec.setStyle(Paint.Style.STROKE);
            spec.setStrokeWidth(hair);
        }

        /** 0..1, driven by SaraTvMotion focus animator. */
        void setFocusLevel(float l) {
            focus = Math.max(0f, Math.min(1f, l));
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            // white veil, stronger at the top (light from above), RTL-neutral
            fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x24FFFFFF, 0x0AFFFFFF, Shader.TileMode.CLAMP));
            // faint coral to cobalt wash across the reading direction
            tint.setShader(new LinearGradient(b.right, b.top, b.left, b.bottom,
                    SaraTvMotion.withAlpha(CORAL, 0.10f), SaraTvMotion.withAlpha(COBALT, 0.10f), Shader.TileMode.CLAMP));
            spec.setShader(new LinearGradient(b.left, 0, b.right, 0,
                    new int[]{0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            r.set(b);
            float rad = Math.min(radius, Math.min(b.width(), b.height()) / 2f);
            fill.setAlpha(Math.round(255 * (0.75f + 0.25f * focus)));
            c.drawRoundRect(r, rad, rad, fill);
            tint.setAlpha(Math.round(255 * (0.5f + 0.5f * focus)));
            c.drawRoundRect(r, rad, rad, tint);
            border.setColor(SaraTvMotion.withAlpha(Color.WHITE, 0.12f + 0.10f * focus));
            r.inset(hair / 2f, hair / 2f);
            c.drawRoundRect(r, rad, rad, border);
            // specular hairline along the top edge
            float y = b.top + hair * 1.5f;
            c.drawLine(b.left + rad, y, b.right - rad, y, spec);
        }

        @Override
        public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), radius);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Applies the glass background with rounded outline clipping. */
    static GlassDrawable applyGlass(View card, float radiusDp) {
        GlassDrawable g = new GlassDrawable(card.getContext(), radiusDp);
        card.setBackground(g);
        card.setClipToOutline(true);
        return g;
    }

    // ------------------------------------------------------------------ backdrop blur

    /**
     * Box-blur (3 passes ~ gaussian) of a downscaled copy. downscale 8 + radius 3 looks like a ~24 px blur at
     * full size. Run off the UI thread for big sources; result is tiny and can be cached.
     * Pass a software bitmap (decode with inPreferredConfig ARGB_8888 / not HARDWARE).
     */
    static Bitmap softwareBlur(Bitmap src, int downscale, int radius) {
        int w = Math.max(1, src.getWidth() / Math.max(1, downscale));
        int h = Math.max(1, src.getHeight() / Math.max(1, downscale));
        Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
        if (small == src || small.getConfig() != Bitmap.Config.ARGB_8888 || !small.isMutable()) {
            small = small.copy(Bitmap.Config.ARGB_8888, true);
        }
        int[] px = new int[w * h];
        int[] tmp = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 3; pass++) {
            boxBlur(px, tmp, w, h, radius, true);
            boxBlur(tmp, px, w, h, radius, false);
        }
        small.setPixels(px, 0, w, 0, 0, w, h);
        return small;
    }

    private static void boxBlur(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
        int len = horizontal ? w : h;
        int lines = horizontal ? h : w;
        int div = r * 2 + 1;
        for (int line = 0; line < lines; line++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int p = in[idx(Math.max(0, Math.min(len - 1, i)), line, w, horizontal)];
                sa += p >>> 24; sr += (p >> 16) & 0xFF; sg += (p >> 8) & 0xFF; sb += p & 0xFF;
            }
            for (int i = 0; i < len; i++) {
                out[idx(i, line, w, horizontal)] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int pOut = in[idx(Math.max(0, i - r), line, w, horizontal)];
                int pIn = in[idx(Math.min(len - 1, i + r + 1), line, w, horizontal)];
                sa += (pIn >>> 24) - (pOut >>> 24);
                sr += ((pIn >> 16) & 0xFF) - ((pOut >> 16) & 0xFF);
                sg += ((pIn >> 8) & 0xFF) - ((pOut >> 8) & 0xFF);
                sb += (pIn & 0xFF) - (pOut & 0xFF);
            }
        }
    }

    private static int idx(int i, int line, int w, boolean horizontal) {
        return horizontal ? line * w + i : i * w + line;
    }

    /**
     * Frosted card: draws the part of {@code blurred} (a blurred copy of what {@code backdrop} shows,
     * scaled CENTER_CROP-like to fill it) that lies under the card, then the glass veil.
     * Call {@code card.invalidate()} from the scroll container's OnScrollChangeListener.
     */
    static final class FrostedDrawable extends Drawable {
        private final Bitmap blurred;
        private final View backdrop;
        private final View host;
        private final GlassDrawable glass;
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        private final int[] a = new int[2];
        private final int[] b = new int[2];
        private final android.graphics.Path clip = new android.graphics.Path();
        private final float radius;

        FrostedDrawable(View host, View backdrop, Bitmap blurred, float radiusDp) {
            this.host = host;
            this.backdrop = backdrop;
            this.blurred = blurred;
            this.glass = new GlassDrawable(host.getContext(), radiusDp);
            this.radius = radiusDp * host.getResources().getDisplayMetrics().density;
        }

        GlassDrawable glass() {
            return glass;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            glass.setBounds(bounds);
            clip.reset();
            clip.addRoundRect(new RectF(bounds), radius, radius, android.graphics.Path.Direction.CW);
        }

        @Override
        public void draw(Canvas c) {
            if (backdrop.getWidth() > 0 && blurred != null && !blurred.isRecycled()) {
                backdrop.getLocationInWindow(a);
                host.getLocationInWindow(b);
                float s = Math.max(backdrop.getWidth() / (float) blurred.getWidth(),
                        backdrop.getHeight() / (float) blurred.getHeight());
                float ox = (backdrop.getWidth() - blurred.getWidth() * s) / 2f;
                float oy = (backdrop.getHeight() - blurred.getHeight() * s) / 2f;
                m.setScale(s, s);
                m.postTranslate(a[0] - b[0] + ox, a[1] - b[1] + oy);
                int save = c.save();
                c.clipPath(clip);
                c.drawBitmap(blurred, m, bmp);
                c.drawColor(0x33120F2B);   // darken a touch so white Arabic text keeps contrast
                c.restoreToCount(save);
            }
            glass.draw(c);
        }

        @Override
        public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), radius);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter cf) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * Blurs (API 31+, not low-RAM) or dims (fallback) the home content while an overlay/dialog is shown.
     * radiusPx ~ 24dp. Pass on=false to clear.
     */
    static void setOverlayBlur(View content, boolean on, float radiusPx) {
        Context c = content.getContext();
        if (Build.VERSION.SDK_INT >= 31 && !SaraTvMotion.lowRam(c) && !SaraTvMotion.FrameBudget.degraded) {
            Api31.blur(content, on ? radiusPx : 0f);
            return;
        }
        content.animate().cancel();
        content.animate().alpha(on ? 0.45f : 1f).setDuration(on ? 180L : 140L)
                .setInterpolator(SaraTvMotion.EASE_STANDARD).start();
    }

    private static final class Api31 {
        static void blur(View v, float r) {
            if (r <= 0f) {
                v.setRenderEffect(null);   // radius 0 is not accepted by createBlurEffect
            } else {
                v.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP));
            }
        }
    }

    // ------------------------------------------------------------------ ambient glow (AGSL 33+)

    static final String AMBIENT_AGSL =
            "uniform float2 iResolution;\n"
          + "uniform float iTime;\n"
          + "uniform float iIntensity;\n"
          + "layout(color) uniform half4 cTop;\n"
          + "layout(color) uniform half4 cBottom;\n"
          + "layout(color) uniform half4 cCoral;\n"
          + "layout(color) uniform half4 cCobalt;\n"
          + "half4 main(float2 fragCoord) {\n"
          + "  float2 uv = fragCoord / iResolution;\n"
          + "  float aspect = iResolution.x / iResolution.y;\n"
          + "  float3 col = mix(float3(cTop.rgb), float3(cBottom.rgb), uv.y);\n"
          + "  float2 p = float2(uv.x * aspect, uv.y);\n"
          + "  float2 c1 = float2((0.24 + 0.07 * sin(iTime * 0.11)) * aspect, 0.30 + 0.06 * cos(iTime * 0.083));\n"
          + "  float2 c2 = float2((0.78 + 0.06 * cos(iTime * 0.071)) * aspect, 0.74 + 0.05 * sin(iTime * 0.097));\n"
          + "  float2 d1 = p - c1;\n"
          + "  float2 d2 = p - c2;\n"
          + "  float g1 = exp(-dot(d1, d1) * 6.0);\n"
          + "  float g2 = exp(-dot(d2, d2) * 5.0);\n"
          + "  col += float3(cCoral.rgb) * (g1 * iIntensity) + float3(cCobalt.rgb) * (g2 * iIntensity);\n"
          + "  float n = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453);\n"
          + "  col += (n - 0.5) / 255.0;\n"   // dither: kills banding of dark gradients on 8-bit panels
          + "  return half4(half3(col), 1.0);\n"
          + "}\n";

    /**
     * Full-screen ambient background. Use behind the home rows (intensity 0.35, fps 15) and as the
     * «سكينة» screensaver base (intensity 0.6, fps 24). Pauses itself when not visible or detached.
     */
    static final class AmbientGlowView extends View {
        private final Paint paint = new Paint();
        private final Paint coralP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cobaltP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix m1 = new Matrix();
        private final Matrix m2 = new Matrix();
        private Shader agsl;            // RuntimeShader on API 33+, else null
        private float intensity;
        private int fps;
        private boolean animate;
        private boolean visible;
        private float blobR;
        private final long t0 = SystemClock.uptimeMillis();
        private final Runnable tick = this::invalidate;

        AmbientGlowView(Context c, float intensity, int fps) {
            super(c);
            this.intensity = intensity;
            this.fps = Math.max(1, Math.min(30, fps));
            setWillNotDraw(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            animate = SaraTvMotion.richMotion(c);
            if (Build.VERSION.SDK_INT >= 33 && !SaraTvMotion.lowRam(c)) {
                agsl = Api33.create(intensity);
                if (agsl != null) paint.setShader(agsl);
            }
        }

        void setIntensity(float i) {
            intensity = i;
            if (agsl != null) Api33.intensity(agsl, i);
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w <= 0 || h <= 0) return;
            if (agsl != null) {
                Api33.resolution(agsl, w, h);
            } else {
                paint.setShader(new LinearGradient(0, 0, 0, h, BG_TOP, BG_BOTTOM, Shader.TileMode.CLAMP));
                paint.setDither(true);
                blobR = Math.max(w, h) * 0.42f;
                coralP.setShader(new RadialGradient(0, 0, blobR,
                        SaraTvMotion.withAlpha(CORAL, 0.30f * intensity / 0.5f), 0x00FF7A6B, Shader.TileMode.CLAMP));
                cobaltP.setShader(new RadialGradient(0, 0, blobR,
                        SaraTvMotion.withAlpha(COBALT, 0.30f * intensity / 0.5f), 0x004C6FFF, Shader.TileMode.CLAMP));
                coralP.setDither(true);
                cobaltP.setDither(true);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float t = animate ? (SystemClock.uptimeMillis() - t0) / 1000f : 0f;
            if (agsl != null) {
                Api33.time(agsl, t);
                c.drawPaint(paint);
            } else {
                c.drawRect(0, 0, w, h, paint);
                float x1 = w * (0.24f + 0.07f * (float) Math.sin(t * 0.11f));
                float y1 = h * (0.30f + 0.06f * (float) Math.cos(t * 0.083f));
                float x2 = w * (0.78f + 0.06f * (float) Math.cos(t * 0.071f));
                float y2 = h * (0.74f + 0.05f * (float) Math.sin(t * 0.097f));
                m1.setTranslate(x1, y1);
                m2.setTranslate(x2, y2);
                coralP.getShader().setLocalMatrix(m1);
                cobaltP.getShader().setLocalMatrix(m2);
                c.drawCircle(x1, y1, blobR, coralP);    // bounded draws: less fill-rate than full-screen rects
                c.drawCircle(x2, y2, blobR, cobaltP);
            }
            if (animate && visible) {
                removeCallbacks(tick);
                postDelayed(tick, 1000L / fps);   // throttled: 15-24 fps is plenty for slow drift
            }
        }

        @Override
        public void onVisibilityAggregated(boolean isVisible) {
            super.onVisibilityAggregated(isVisible);
            visible = isVisible;
            removeCallbacks(tick);
            if (isVisible) {
                animate = SaraTvMotion.richMotion(getContext());
                invalidate();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            visible = false;
            removeCallbacks(tick);
            super.onDetachedFromWindow();
        }
    }

    /** API 33 only code, isolated so older devices never resolve RuntimeShader. */
    private static final class Api33 {
        static Shader create(float intensity) {
            try {
                RuntimeShader s = new RuntimeShader(AMBIENT_AGSL);
                s.setColorUniform("cTop", BG_TOP);
                s.setColorUniform("cBottom", BG_BOTTOM);
                s.setColorUniform("cCoral", CORAL);
                s.setColorUniform("cCobalt", COBALT);
                s.setFloatUniform("iIntensity", intensity);
                s.setFloatUniform("iResolution", 1920f, 1080f);
                s.setFloatUniform("iTime", 0f);
                return s;
            } catch (Throwable t) {
                return null;     // shader compile failure: caller uses gradient fallback
            }
        }

        static void resolution(Shader s, int w, int h) {
            ((RuntimeShader) s).setFloatUniform("iResolution", (float) w, (float) h);
        }

        static void time(Shader s, float t) {
            ((RuntimeShader) s).setFloatUniform("iTime", t);
        }

        static void intensity(Shader s, float i) {
            ((RuntimeShader) s).setFloatUniform("iIntensity", i);
        }
    }

    // ------------------------------------------------------------------ screensaver burn-in shift

    /**
     * Moves {@code v} by at most rangePx along a slow 8-step loop, one step every intervalMs (e.g. 45 s).
     * Steps of 2-4 px are invisible at 10 ft but spread static pixels on OLED panels. Works with reduce-motion
     * (it is a positional jump, not an animation). Returns a Runnable that stops it.
     */
    static Runnable startBurnInShift(final View v, final float rangePx, final long intervalMs) {
        final float[][] pts = {{0, 0}, {1, 0.5f}, {0.5f, 1}, {-0.5f, 1}, {-1, 0.5f}, {-1, -0.5f}, {-0.5f, -1}, {0.5f, -1}};
        final int[] i = {0};
        final boolean[] stopped = {false};
        final Runnable[] step = new Runnable[1];
        step[0] = () -> {
            if (stopped[0] || !v.isAttachedToWindow()) return;
            i[0] = (i[0] + 1) % pts.length;
            v.setTranslationX(pts[i[0]][0] * rangePx);
            v.setTranslationY(pts[i[0]][1] * rangePx);
            v.postDelayed(step[0], intervalMs);
        };
        v.postDelayed(step[0], intervalMs);
        return () -> {
            stopped[0] = true;
            v.removeCallbacks(step[0]);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
        };
    }
}
