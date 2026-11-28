package com.example.duohome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;

import java.util.Random;

/**
 * زجاج سارة — glass cards and the ambient purple/coral/cobalt background, framework only (minSdk 26).
 *
 * <ul>
 * <li>{@link GlassDrawable}: frosted card = translucent white gradient + hairline rim + fine grain (works on every
 *     API, costs one gradient and one bitmap-shader fill). Stateful: pressed / focused / selected brighten the rim.</li>
 * <li>{@link AmbientView}: full-screen backdrop. API 33+: one AGSL RuntimeShader (gradient + two drifting soft glows +
 *     dithering, redrawn at ~15 fps only when motion level is FULL). Below 33: static gradients + grain.</li>
 * <li>{@link #frost(ImageView, float)}: blurred, darkened art behind a card (RenderEffect on 31+, cheap downscale
 *     blur below).</li>
 * <li>{@link #dimBehind(View, boolean)} and {@link #blurWindow(Window, int)}: focus a sheet/dialog over the home.</li>
 * </ul>
 *
 * Framework Views have no backdrop-blur: RenderEffect blurs a view's own content, not what lies behind it. So "glass"
 * here = a blurred copy of a static layer (art, wallpaper) + translucent tint, which is what is cheap on AI boxes.
 * Not wired anywhere yet — see docs/agents/car-ui-research.md.
 */
final class SaraGlass {
    private SaraGlass() {
    }

    // The identity colours, named once in SaraTokens.
    static final int BG_TOP = SaraTokens.BG_TOP;
    static final int BG_BOTTOM = SaraTokens.BG_BOTTOM;
    static final int CORAL = SaraTokens.CORAL;
    static final int COBALT = SaraTokens.COBALT;

    private static Bitmap grain;

    /** A small tile of soft monochrome grain; breaks gradient banding on 6-bit car panels. */
    static synchronized Bitmap grain() {
        if (grain == null) {
            int n = 64;
            int[] px = new int[n * n];
            Random r = new Random(7);
            for (int i = 0; i < px.length; i++) {
                int a = 6 + r.nextInt(10);            // 2..6% alpha
                int c = r.nextBoolean() ? 255 : 0;
                px[i] = Color.argb(a, c, c, c);
            }
            grain = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        }
        return grain;
    }

    private static float dp(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    // ---- Small surfaces (UI/UX pass): plain drawables for the views built in code -------------------------
    // Sizes are pixels: the caller converts its tokens with its own scale (TvHome.px, SettingsActivity.dp).

    /** A plain rounded surface with an optional hairline rim. */
    static android.graphics.drawable.GradientDrawable surface(int fill, int rimColor, float radiusPx, int hairlinePx) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (rimColor != Color.TRANSPARENT && hairlinePx > 0) d.setStroke(hairlinePx, rimColor);
        return d;
    }

    /**
     * A flat glass card for lists and settings groups: the fill and rim, and a light fading from the top edge to
     * nothing by 45% of the height (the "inner light" that makes glass read as glass on a flat colour). Cheaper than
     * {@link GlassDrawable} (no grain, no glow), for long lists.
     */
    static Drawable card(int fill, int rimColor, float radiusPx, int hairlinePx) {
        android.graphics.drawable.GradientDrawable base = surface(fill, rimColor, radiusPx, hairlinePx);
        android.graphics.drawable.GradientDrawable sheen = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x1AFFFFFF, Color.TRANSPARENT, Color.TRANSPARENT});
        sheen.setCornerRadius(radiusPx);
        android.graphics.drawable.LayerDrawable layers =
                new android.graphics.drawable.LayerDrawable(new Drawable[]{base, sheen});
        layers.setLayerInset(1, hairlinePx, hairlinePx, hairlinePx, hairlinePx);
        return layers;
    }

    /** A pill: a surface whose radius is half its height, whatever that height becomes. */
    static android.graphics.drawable.GradientDrawable pill(int fill, int rimColor, int hairlinePx) {
        return surface(fill, rimColor, 9999f, hairlinePx);
    }

    /**
     * The focus ring for a remote or keyboard: a crisp ring and, outside it, a soft glow of the same colour. Use it
     * as the view's foreground, so it draws over the content and never changes the layout.
     */
    static Drawable focusRing(int ringColor, float radiusPx, int strokePx, boolean withGlow) {
        android.graphics.drawable.GradientDrawable ring = surface(Color.TRANSPARENT, ringColor, radiusPx, strokePx);
        if (!withGlow) return ring;
        android.graphics.drawable.GradientDrawable halo =
                surface(Color.TRANSPARENT, SaraTokens.withAlpha(ringColor, 0.22f), radiusPx, strokePx * 3);
        return new android.graphics.drawable.LayerDrawable(new Drawable[]{halo, ring});
    }

    /** Idle, pressed and focused faces in one drawable. */
    static android.graphics.drawable.StateListDrawable states(Drawable idle, Drawable pressed, Drawable focused) {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        if (focused != null) s.addState(new int[]{android.R.attr.state_focused}, focused);
        if (pressed != null) s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{}, idle != null ? idle : new ColorDrawable(Color.TRANSPARENT));
        return s;
    }

    /** The car's touch answer: a ripple clipped to the rounded face. */
    static android.graphics.drawable.RippleDrawable ripple(Drawable face, int rippleColor, float radiusPx) {
        android.graphics.drawable.GradientDrawable mask = surface(Color.WHITE, Color.TRANSPARENT, radiusPx, 0);
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(rippleColor), face, mask);
    }

    /** The ripple colour that reads on this surface. */
    static int rippleFor(boolean lightSurface) {
        return lightSurface ? 0x22000000 : 0x33FFFFFF;
    }

    /**
     * A still identity backdrop as one drawable (for a window or a ScrollView, where {@link AmbientView} cannot sit
     * behind): the purple gradient, the coral glow high at the reading start and the cobalt glow low at the end.
     */
    static Drawable backdrop(Context c, boolean rtl) {
        android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
        float big = Math.max(dm.widthPixels, dm.heightPixels);
        android.graphics.drawable.GradientDrawable sky = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, SaraTokens.BG_GRADIENT);
        android.graphics.drawable.GradientDrawable coral = new android.graphics.drawable.GradientDrawable();
        coral.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        coral.setColors(new int[]{SaraTokens.GLOW_CORAL, Color.TRANSPARENT});
        coral.setGradientCenter(rtl ? 0.88f : 0.12f, 0.04f);
        coral.setGradientRadius(big * 0.45f);
        android.graphics.drawable.GradientDrawable cobalt = new android.graphics.drawable.GradientDrawable();
        cobalt.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        cobalt.setColors(new int[]{SaraTokens.GLOW_COBALT, Color.TRANSPARENT});
        cobalt.setGradientCenter(rtl ? 0.15f : 0.85f, 0.98f);
        cobalt.setGradientRadius(big * 0.5f);
        return new android.graphics.drawable.LayerDrawable(new Drawable[]{sky, coral, cobalt});
    }

    // ---- Glass card ---------------------------------------------------------------------------------------

    /** Makes {@code card} a glass card with corner radius {@code radiusDp}, clipped to its outline. */
    static GlassDrawable apply(View card, float radiusDp) {
        final float r = dp(card.getContext(), radiusDp);
        GlassDrawable g = new GlassDrawable(card.getContext(), r);
        card.setBackground(g);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        card.setClipToOutline(true);
        return g;
    }

    static final class GlassDrawable extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint noise = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final float radius, stroke;
        private int accent = CORAL;
        private boolean lit;
        private int alpha = 255;

        GlassDrawable(Context c, float radiusPx) {
            radius = radiusPx;
            stroke = Math.max(1f, dp(c, 1f));
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(stroke);
            noise.setShader(new BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            fill.setDither(true);
        }

        /** Accent of the corner glow and the lit rim (CORAL or COBALT). */
        void setAccent(int color) {
            accent = color;
            rebuild();
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(Rect b) {
            box.set(b.left + stroke / 2, b.top + stroke / 2, b.right - stroke / 2, b.bottom - stroke / 2);
            rebuild();
        }

        private void rebuild() {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0x24FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(0, b.top, 0, b.bottom, lit ? accent : 0x40FFFFFF,
                    lit ? withAlpha(accent, 0x66) : 0x0FFFFFFF, Shader.TileMode.CLAMP));
            float gr = Math.max(b.width(), b.height()) * 0.6f;
            glow.setShader(new RadialGradient(b.right, b.top, gr, withAlpha(accent, lit ? 0x40 : 0x1E),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
        }

        private static int withAlpha(int c, int a) {
            return (c & 0x00FFFFFF) | (a << 24);
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawRoundRect(box, radius, radius, fill);
            canvas.drawRoundRect(box, radius, radius, glow);
            canvas.drawRoundRect(box, radius, radius, noise);
            canvas.drawRoundRect(box, radius, radius, rim);
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean on = false;
            for (int s : state) {
                if (s == android.R.attr.state_pressed || s == android.R.attr.state_focused
                        || s == android.R.attr.state_selected) on = true;
            }
            if (on == lit) return false;
            lit = on;
            rebuild();
            invalidateSelf();
            return true;
        }

        @Override
        public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), radius);
            outline.setAlpha(0f);   // no shadow under glass: shadows are costly and muddy on purple
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            fill.setAlpha(a);
            rim.setAlpha(a);
            noise.setAlpha(a);
            glow.setAlpha(a);
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return alpha;
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            fill.setColorFilter(cf);
            rim.setColorFilter(cf);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // ---- Ambient background -------------------------------------------------------------------------------

    private static final String AMBIENT_AGSL =
            "uniform float2 iResolution;\n"
            + "uniform float iTime;\n"
            + "uniform float iGlow;\n"
            + "uniform float2 pCoral;\n"
            + "uniform float2 pCobalt;\n"
            + "layout(color) uniform half4 cTop;\n"
            + "layout(color) uniform half4 cBottom;\n"
            + "layout(color) uniform half4 cCoral;\n"
            + "layout(color) uniform half4 cCobalt;\n"
            + "float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }\n"
            + "half4 main(float2 fc) {\n"
            + "  float2 uv = fc / iResolution;\n"
            + "  float aspect = iResolution.x / iResolution.y;\n"
            + "  float3 col = mix(float3(cTop.rgb), float3(cBottom.rgb), uv.y);\n"
            + "  float2 a = pCoral + 0.035 * float2(sin(iTime * 0.21), cos(iTime * 0.17));\n"
            + "  float2 b = pCobalt + 0.035 * float2(cos(iTime * 0.19), sin(iTime * 0.23));\n"
            + "  float2 da = (uv - a) * float2(aspect, 1.0);\n"
            + "  float2 db = (uv - b) * float2(aspect, 1.0);\n"
            + "  col += float3(cCoral.rgb) * (exp(-dot(da, da) * 2.6) * 0.30 * iGlow);\n"
            + "  col += float3(cCobalt.rgb) * (exp(-dot(db, db) * 2.6) * 0.34 * iGlow);\n"
            + "  col += (hash(fc) - 0.5) / 255.0;\n"
            + "  return half4(half3(col), 1.0);\n"
            + "}\n";

    /**
     * The home backdrop: #120F2B -> #3A1A4F with a coral glow at the start side (top) and a cobalt glow at the end
     * side (bottom), mirrored for RTL. Draws behind everything; give it MATCH_PARENT and put it first in the frame.
     */
    static final class AmbientView extends View {
        private static final long FRAME_MS = 66;   // ~15 fps is plenty for a drift this slow
        private final Paint paint = new Paint();
        private final Paint grainPaint = new Paint();
        private final Object shader;                // RuntimeShader on 33+, else null
        private Paint coralPaint, cobaltPaint;
        private float glow = 1f;
        private final Runnable tick = this::invalidate;
        private final Runnable onLevel = this::invalidate;

        AmbientView(Context c) {
            super(c);
            Object s = null;
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    RuntimeShader rs = new RuntimeShader(AMBIENT_AGSL);
                    rs.setColorUniform("cTop", BG_TOP);
                    rs.setColorUniform("cBottom", BG_BOTTOM);
                    rs.setColorUniform("cCoral", CORAL);
                    rs.setColorUniform("cCobalt", COBALT);
                    paint.setShader(rs);
                    s = rs;
                } catch (Throwable t) {
                    s = null;                       // driver rejected the shader: static fallback
                }
            }
            shader = s;
            grainPaint.setShader(new BitmapShader(grain(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
            paint.setDither(true);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** 0..1 glow intensity, e.g. dim it at night or while a video plays. */
        void setGlow(float g) {
            glow = Math.max(0f, Math.min(1f, g));
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            SaraMotion.addListener(onLevel);
        }

        @Override
        protected void onDetachedFromWindow() {
            SaraMotion.removeListener(onLevel);
            removeCallbacks(tick);
            super.onDetachedFromWindow();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float cx = rtl ? 0.85f : 0.15f, bx = rtl ? 0.2f : 0.8f;
            if (shader == null) {
                paint.setShader(new LinearGradient(0, 0, 0, h, BG_TOP, BG_BOTTOM, Shader.TileMode.CLAMP));
                float r = Math.max(w, h) * 0.45f;
                coralPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                coralPaint.setShader(new RadialGradient(w * cx, h * 0.2f, r, (CORAL & 0x00FFFFFF) | 0x4C000000,
                        Color.TRANSPARENT, Shader.TileMode.CLAMP));
                cobaltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                cobaltPaint.setShader(new RadialGradient(w * bx, h * 0.85f, r, (COBALT & 0x00FFFFFF) | 0x57000000,
                        Color.TRANSPARENT, Shader.TileMode.CLAMP));
            } else if (Build.VERSION.SDK_INT >= 33) {
                RuntimeShader rs = (RuntimeShader) shader;
                rs.setFloatUniform("iResolution", Math.max(1, w), Math.max(1, h));
                rs.setFloatUniform("pCoral", cx, 0.2f);
                rs.setFloatUniform("pCobalt", bx, 0.85f);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (shader != null && Build.VERSION.SDK_INT >= 33) {
                RuntimeShader rs = (RuntimeShader) shader;
                boolean moving = SaraMotion.level() == SaraMotion.FULL;
                float t = moving ? (SystemClock.uptimeMillis() % 600_000L) / 1000f : 0f;
                rs.setFloatUniform("iTime", t);
                rs.setFloatUniform("iGlow", glow);
                canvas.drawPaint(paint);
                removeCallbacks(tick);
                if (moving) postDelayed(tick, FRAME_MS);
                return;
            }
            canvas.drawPaint(paint);
            if (coralPaint != null) {
                coralPaint.setAlpha((int) (255 * glow));
                cobaltPaint.setAlpha((int) (255 * glow));
                canvas.drawPaint(coralPaint);
                canvas.drawPaint(cobaltPaint);
            }
            canvas.drawPaint(grainPaint);
        }
    }

    // ---- Frosted art --------------------------------------------------------------------------------------

    /**
     * Turns an ImageView (album art, surah art, wallpaper crop) into a frosted, darkened backdrop for a glass card.
     * API 31+: RenderEffect blur chained with a darkening colour filter (GPU, cached while the image is still).
     * Below 31: call {@link #softBitmap} on the bitmap yourself before setting it, and this only darkens.
     */
    static void frost(ImageView art, float radiusDp) {
        if (art == null) return;
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0.8f);
        ColorMatrix dark = new ColorMatrix(new float[]{
                0.55f, 0, 0, 0, 0,
                0, 0.55f, 0, 0, 0,
                0, 0, 0.6f, 0, 0,
                0, 0, 0, 1, 0});
        m.postConcat(dark);
        ColorMatrixColorFilter filter = new ColorMatrixColorFilter(m);
        if (Build.VERSION.SDK_INT >= 31) {
            float r = dp(art.getContext(), radiusDp);
            art.setRenderEffect(RenderEffect.createChainEffect(
                    RenderEffect.createColorFilterEffect(filter),
                    RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)));
        } else {
            art.setColorFilter(filter);
        }
    }

    /** Cheap blur for any API: shrink by {@code factor} (e.g. 12) and let bilinear filtering spread it. */
    static Bitmap softBitmap(Bitmap src, int factor) {
        if (src == null || factor < 2) return src;
        int w = Math.max(1, src.getWidth() / factor), h = Math.max(1, src.getHeight() / factor);
        Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
        Bitmap mid = Bitmap.createScaledBitmap(small, w * 2, h * 2, true);   // second pass softens the blocks
        if (mid != small) small.recycle();
        return mid;                                   // draw with filtering (ImageView does) at full size
    }

    // ---- Focus a sheet ------------------------------------------------------------------------------------

    /**
     * Pushes the home content back while a sheet/dialog is on top. FULL on 31+: blur 0->16dp over 180 ms.
     * CALM, OFF or below 31: an instant dark veil (no per-frame blur work while driving).
     */
    static void dimBehind(final View content, boolean on) {
        if (content == null) return;
        boolean blur = Build.VERSION.SDK_INT >= 31 && SaraMotion.level() == SaraMotion.FULL;
        if (!blur) {
            content.setForeground(on ? new ColorDrawable(0x99120F2B) : null);
            if (Build.VERSION.SDK_INT >= 31) content.setRenderEffect(null);
            return;
        }
        content.setForeground(null);
        final float max = dp(content.getContext(), 16f);
        ValueAnimator a = ValueAnimator.ofFloat(on ? 0f : 1f, on ? 1f : 0f);
        a.setDuration(on ? 180 : 120);
        a.setInterpolator(on ? SaraMotion.ENTER : SaraMotion.EXIT);
        a.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            if (Build.VERSION.SDK_INT >= 31) {
                content.setRenderEffect(f < 0.01f ? null
                        : RenderEffect.createBlurEffect(max * f, max * f, Shader.TileMode.CLAMP));
            }
        });
        a.start();
    }

    /**
     * Blurs what is behind a translucent dialog window (API 31+, only if the device and battery state allow
     * cross-window blur); otherwise falls back to a stronger dim. Keeps following the system switch.
     */
    static void blurWindow(final Window w, final int radiusPx) {
        if (w == null) return;
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        if (Build.VERSION.SDK_INT < 31) {
            w.setDimAmount(0.6f);
            return;
        }
        w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        final WindowManager wm = w.getContext().getSystemService(WindowManager.class);
        java.util.function.Consumer<Boolean> apply = enabled -> {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.setBlurBehindRadius(enabled ? radiusPx : 0);
            w.setAttributes(lp);
            w.setDimAmount(enabled ? 0.25f : 0.6f);
        };
        if (wm == null) {
            apply.accept(false);
            return;
        }
        apply.accept(wm.isCrossWindowBlurEnabled());
        final View decor = w.getDecorView();
        if (decor.isAttachedToWindow()) wm.addCrossWindowBlurEnabledListener(apply);
        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                wm.addCrossWindowBlurEnabledListener(apply);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                wm.removeCrossWindowBlurEnabledListener(apply);
            }
        });
    }
}
