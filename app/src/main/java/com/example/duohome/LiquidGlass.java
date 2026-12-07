package com.example.duohome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;

/**
 * 4.8.9-car: liquid glass for the new home's dock and top buttons (approved mockup, after the recipe of
 * liquidglassdesign.com «Liquid Glass in CSS and SVG»): the backdrop behind the glass, blurred lightly (6 px) and
 * saturated (160%), a faint tint (white 10% at night, 38% by day), a bezel where the backdrop bends toward the
 * edge while the middle stays clear, a lit top rim, a faint bottom rim, a hairline edge, a soft highlight from the
 * top (a radial gradient at 25% across, 0 down) and a shadow under it.
 *
 * Android cannot blur what lies behind a view, so the backdrop is baked once per layout (a quarter-size copy,
 * blurred) and each pane draws the part of it that is under the pane: the glass shows what is really behind it.
 */
final class LiquidGlass {
    private LiquidGlass() {
    }

    /** The baked, blurred backdrop of one layout, in the coordinates of {@code root}. */
    static final class Backdrop {
        final Bitmap bitmap;
        final float scale; // bitmap pixels per screen pixel
        final View root;

        Backdrop(Bitmap bitmap, float scale, View root) {
            this.bitmap = bitmap;
            this.scale = scale;
            this.root = root;
        }

        /** Bakes the theme's backdrop at a quarter of {@code w}×{@code h}; null if it cannot (then panes are tinted only). */
        static Backdrop bake(Context context, CarBackdrops.Theme theme, int w, int h, View root) {
            try {
                float s = 0.25f;
                int bw = Math.max(8, Math.round(w * s)), bh = Math.max(8, Math.round(h * s));
                Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                Drawable d = CarBackdrops.createDrawable(context, theme, false);
                d.setBounds(0, 0, bw, bh);
                d.draw(c);
                // 6 px of blur on the screen is 1.5 px here: two light box passes.
                CarBackdrops.fastBoxBlur(b, 2);
                CarBackdrops.fastBoxBlur(b, 1);
                return new Backdrop(b, s, root);
            } catch (Throwable t) {
                return null;
            }
        }
    }

    /** One pane of glass on {@code host}, drawn as its background. */
    static final class Pane extends Drawable {
        private final View host;
        private final Backdrop backdrop;
        private final boolean light;
        private final int tint;
        private final float radius;
        private final float bezel;
        private final boolean lens;
        private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF inner = new RectF();
        private final Path ring = new Path();
        private final Matrix matrix = new Matrix();
        private final int[] hostAt = new int[2];
        private final int[] rootAt = new int[2];
        private BitmapShader shader;
        private RadialGradient sheen;
        private int sheenW = -1, sheenH = -1;

        /**
         * @param tint the glass colour (a faint white, or the gold of the one prominent button)
         * @param lens the press lens: almost no tint, brighter rims
         */
        Pane(View host, Backdrop backdrop, boolean light, int tint, float radius, float bezel, boolean lens) {
            this.host = host;
            this.backdrop = backdrop;
            this.light = light;
            this.tint = tint;
            this.radius = radius;
            this.bezel = bezel;
            this.lens = lens;
            if (backdrop != null) {
                shader = new BitmapShader(backdrop.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                image.setShader(shader);
                ColorMatrix sat = new ColorMatrix();
                sat.setSaturation(1.6f);
                image.setColorFilter(new ColorMatrixColorFilter(sat));
            }
        }

        /** The shadow under the glass follows its rounded shape. */
        static void shadow(View v, float radius, float elevation) {
            v.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline o) {
                    o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Math.min(radius, view.getHeight() / 2f));
                }
            });
            v.setElevation(elevation);
        }

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float r = Math.min(radius, h / 2f);
            rect.set(b);

            // 1. The backdrop under the pane (and a little magnified in the bezel: the edge bends the light).
            if (shader != null) {
                host.getLocationInWindow(hostAt);
                backdrop.root.getLocationInWindow(rootAt);
                float dx = hostAt[0] - rootAt[0], dy = hostAt[1] - rootAt[1];
                matrix.reset();
                matrix.setScale(1f / backdrop.scale, 1f / backdrop.scale);
                matrix.postTranslate(-dx, -dy);
                shader.setLocalMatrix(matrix);
                // The lens is clear in the middle: what is under it (the tab) shows through; only its rim bends.
                if (!lens) {
                    image.setAlpha(255);
                    c.drawRoundRect(rect, r, r, image);
                }
                if (bezel > 0 && w > 2 * bezel && h > 2 * bezel) {
                    inner.set(rect.left + bezel, rect.top + bezel, rect.right - bezel, rect.bottom - bezel);
                    float ir = Math.max(0f, r - bezel);
                    ring.reset();
                    ring.setFillType(Path.FillType.EVEN_ODD);
                    ring.addRoundRect(rect, r, r, Path.Direction.CW);
                    ring.addRoundRect(inner, ir, ir, Path.Direction.CW);
                    matrix.postScale(1.08f, 1.08f, b.exactCenterX(), b.exactCenterY());
                    shader.setLocalMatrix(matrix);
                    image.setAlpha(lens ? 110 : 150);
                    c.drawPath(ring, image);
                }
            }

            // 2. The tint.
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(tint);
            c.drawRoundRect(rect, r, r, paint);

            // 3. The highlight: radial-gradient(120% 70% at 25% 0%, white .35 → transparent 55%).
            if (sheen == null || sheenW != w || sheenH != h) {
                sheenW = w;
                sheenH = h;
                int a = Math.round(255 * (lens ? 0.30f : light ? 0.55f : 0.35f));
                sheen = new RadialGradient(0, 0, 1f, new int[]{Color.argb(a, 255, 255, 255), 0x00FFFFFF},
                        new float[]{0f, 0.55f}, Shader.TileMode.CLAMP);
                Matrix m = new Matrix();
                m.setScale(w * 1.2f, h * 0.7f);
                m.postTranslate(b.left + w * 0.25f, b.top);
                sheen.setLocalMatrix(m);
            }
            paint.setShader(sheen);
            c.drawRoundRect(rect, r, r, paint);
            paint.setShader(null);

            // 4. The rims: lit top, faint bottom, a hairline all round.
            float px = Math.max(1f, h / 80f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(px);
            paint.setColor(Color.argb(Math.round(255 * (light ? 0.55f : lens ? 0.35f : 0.2f)), 255, 255, 255));
            RectF hair = new RectF(rect.left + px / 2, rect.top + px / 2, rect.right - px / 2, rect.bottom - px / 2);
            c.drawRoundRect(hair, r, r, paint);
            c.save();
            c.clipRect(rect.left, rect.top, rect.right, rect.top + r);
            paint.setColor(Color.argb(Math.round(255 * (light ? 0.9f : lens ? 0.85f : 0.6f)), 255, 255, 255));
            RectF top = new RectF(hair);
            top.offset(0, px);
            c.drawRoundRect(hair, r, r, paint);
            c.restore();
            c.save();
            c.clipRect(rect.left, rect.bottom - r, rect.right, rect.bottom);
            paint.setColor(Color.argb(Math.round(255 * (light ? 0.35f : lens ? 0.3f : 0.15f)), 255, 255, 255));
            c.drawRoundRect(hair, r, r, paint);
            c.restore();
        }

        @Override public void setAlpha(int a) { paint.setAlpha(a); image.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
