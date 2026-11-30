package com.example.duohome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * One UI 9 style glass: shows the blurred wallpaper that sits behind the view, a light frost
 * instead of a solid white layer, and a thin edge that is brighter at the top.
 */
final class GlassDrawable extends Drawable {

    /** Shared by every glass surface on the screen. */
    static final class Source {
        View root;
        Bitmap blurred;
        boolean dark = true;
        private BitmapShader shader;
        private Bitmap shaderBitmap;

        BitmapShader shader() {
            if (blurred == null) {
                return null;
            }
            if (shader == null || shaderBitmap != blurred) {
                shader = new BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                shaderBitmap = blurred;
            }
            return shader;
        }
    }

    private final Source source;
    private final View host;
    private final float radius;
    private final float edge;
    private final boolean strong;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint frost = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint veil = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF rect = new RectF();
    private final int[] hostLocation = new int[2];
    private final int[] rootLocation = new int[2];
    private LinearGradient rimShader;
    private float rimTop;
    private float rimBottom;
    private int rimColor;
    /** What the readability veil was worked out for: the blurred picture, where the glass is and its size. */
    private Bitmap veilFor;
    private int veilX = Integer.MIN_VALUE;
    private int veilY;
    private int veilW;
    private int veilH;
    private boolean veilDark;
    private int veilColor;

    /** @param strong a denser frost, for small controls that sit on busy parts of the wallpaper */
    GlassDrawable(Source source, View host, float radiusPx, float edgePx, boolean strong) {
        this.source = source;
        this.host = host;
        this.radius = radiusPx;
        this.edge = edgePx;
        this.strong = strong;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(edgePx);
    }

    @Override
    public void draw(Canvas canvas) {
        rect.set(getBounds());
        float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
        BitmapShader shader = source.shader();
        View root = source.root;
        boolean blurred = shader != null && root != null && root.getWidth() > 0 && root.getHeight() > 0;
        if (blurred) {
            host.getLocationInWindow(hostLocation);
            root.getLocationInWindow(rootLocation);
            float scaleX = root.getWidth() / (float) source.blurred.getWidth();
            float scaleY = root.getHeight() / (float) source.blurred.getHeight();
            matrix.setScale(scaleX, scaleY);
            matrix.postTranslate(rect.left - (hostLocation[0] - rootLocation[0]), rect.top - (hostLocation[1] - rootLocation[1]));
            shader.setLocalMatrix(matrix);
            fill.setShader(shader);
            canvas.drawRoundRect(rect, r, r, fill);
        }
        int frostColor = frostColor(blurred);
        frost.setColor(frostColor);
        canvas.drawRoundRect(rect, r, r, frost);
        if (blurred) {
            int x = hostLocation[0] - rootLocation[0];
            int y = hostLocation[1] - rootLocation[1];
            if (veilFor != source.blurred || veilX != x || veilY != y || veilW != (int) rect.width()
                    || veilH != (int) rect.height() || veilDark != source.dark) {
                veilFor = source.blurred;
                veilX = x;
                veilY = y;
                veilW = (int) rect.width();
                veilH = (int) rect.height();
                veilDark = source.dark;
                veilColor = readableVeil(source.blurred, x, y, rect.width(), rect.height(),
                        root.getWidth() / (float) source.blurred.getWidth(), root.getHeight() / (float) source.blurred.getHeight(),
                        frostColor, source.dark);
            }
            if (Color.alpha(veilColor) > 0) {
                veil.setColor(veilColor);
                canvas.drawRoundRect(rect, r, r, veil);
            }
        }
        float inset = edge / 2f;
        rect.inset(inset, inset);
        int top = source.dark ? 0x7AFFFFFF : 0xD8FFFFFF;
        int bottom = source.dark ? 0x18FFFFFF : 0x48FFFFFF;
        // Diagonal specular rim gradient for crisp One UI glass depth.
        if (rimShader == null || rimTop != rect.top || rimBottom != rect.bottom || rimColor != top) {
            rimShader = new LinearGradient(rect.left, rect.top, rect.right, rect.bottom, top, bottom, Shader.TileMode.CLAMP);
            rimTop = rect.top;
            rimBottom = rect.bottom;
            rimColor = top;
        }
        rim.setShader(rimShader);
        canvas.drawRoundRect(rect, r - inset, r - inset, rim);
    }

    private int frostColor(boolean blurred) {
        if (!blurred) {
            // Device wallpaper: we can't sample it, so the veil is dense enough for the worst case (white text
            // on a veil over a white picture, dark text on one over a black picture) to stay at 4.5:1 or more.
            return source.dark ? (strong ? 0x94000000 : 0x8C000000) : (strong ? 0xCCFFFFFF : 0xB3FFFFFF);
        }
        if (source.dark) {
            return strong ? 0x42FFFFFF : 0x2EFFFFFF;
        }
        return strong ? 0xA8FFFBF5 : 0x85FFFBF5;
    }

    // ---------------------------------------------------------------- keeping the text readable

    /** The home screen's text colours on glass: white on dark wallpapers, near-black on light ones. */
    static final int INK_LIGHT = Color.WHITE;
    static final int INK_LIGHT_SECONDARY = 0xD1FFFFFF;
    static final int INK_DARK = 0xFF1C1B22;
    static final int INK_DARK_SECONDARY = 0xC71C1B22;
    /** WCAG 2 AA for normal text. */
    static final float MIN_CONTRAST = 4.5f;

    /**
     * The veil laid over the frost so the text on this glass reads at {@link #MIN_CONTRAST} or more. It looks at
     * the blurred wallpaper right under the glass (a grid of points over its area) and takes the worst of them:
     * the lightest for white text, the darkest for dark text. Then it darkens (white text) or lightens (dark text)
     * the glass just as much as needed for both the main and the secondary text colour. Transparent when the
     * frost alone is enough, which is the case on most wallpapers.
     */
    static int readableVeil(Bitmap blurred, int x, int y, float width, float height, float scaleX, float scaleY,
                            int frostColor, boolean whiteText) {
        int worst = 0;
        double worstLum = whiteText ? -1 : 2;
        try {
            int bw = blurred.getWidth();
            int bh = blurred.getHeight();
            for (int i = 0; i <= 5; i++) {
                for (int j = 0; j <= 3; j++) {
                    int px = Math.round((x + width * (0.05f + 0.9f * i / 5f)) / scaleX);
                    int py = Math.round((y + height * (0.08f + 0.84f * j / 3f)) / scaleY);
                    int color = blurred.getPixel(Math.max(0, Math.min(bw - 1, px)), Math.max(0, Math.min(bh - 1, py)));
                    double lum = luminance(color);
                    if (whiteText ? lum > worstLum : lum < worstLum) {
                        worstLum = lum;
                        worst = color;
                    }
                }
            }
        } catch (Exception e) {
            return 0;
        }
        int under = over(frostColor, worst | 0xFF000000);
        int ink = whiteText ? INK_LIGHT : INK_DARK;
        int inkSoft = whiteText ? INK_LIGHT_SECONDARY : INK_DARK_SECONDARY;
        int veilRgb = whiteText ? 0x000000 : 0xFFFBF5;
        for (int alpha = 0; alpha <= 230; alpha += 6) {
            int veil = (alpha << 24) | veilRgb;
            int back = over(veil, under);
            if (contrast(ink, back) >= MIN_CONTRAST && contrast(over(inkSoft, back), back) >= MIN_CONTRAST) {
                return veil;
            }
        }
        return (230 << 24) | veilRgb;
    }

    /**
     * The darkest (white text) and the lightest (dark text) the glass can be once the veil has done its work:
     * the veil stops as soon as the secondary text reaches {@link #MIN_CONTRAST}, so an accent that reads on
     * these reads on every glass surface, over every wallpaper.
     */
    static final int WORST_UNDER_LIGHT_INK = 0xFF656565;
    static final int WORST_UNDER_DARK_INK = 0xFFA3A3A3;

    /**
     * An accent colour (a warning, "live", the user's accent) moved just far enough toward white (white text)
     * or black (dark text) to read at {@link #MIN_CONTRAST} on glass. Keeps its hue; unchanged when it already reads.
     */
    static int readableAccent(int color, boolean whiteText) {
        int toward = whiteText ? Color.WHITE : Color.BLACK;
        int back = whiteText ? WORST_UNDER_LIGHT_INK : WORST_UNDER_DARK_INK;
        int opaque = color | 0xFF000000;
        for (int step = 0; step <= 20; step++) {
            int mixed = over(Color.argb(Math.round(step * 255 / 20f), Color.red(toward), Color.green(toward), Color.blue(toward)), opaque);
            if (contrast(mixed, back) >= MIN_CONTRAST) {
                return mixed;
            }
        }
        return toward;
    }

    /** {@code top} (with its alpha) laid over the opaque {@code bottom}, as the canvas blends them. */
    static int over(int top, int bottom) {
        float a = Color.alpha(top) / 255f;
        return Color.rgb(Math.round(Color.red(top) * a + Color.red(bottom) * (1 - a)),
                Math.round(Color.green(top) * a + Color.green(bottom) * (1 - a)),
                Math.round(Color.blue(top) * a + Color.blue(bottom) * (1 - a)));
    }

    /** WCAG relative luminance of an opaque colour. */
    static double luminance(int color) {
        return 0.2126 * linear(Color.red(color)) + 0.7152 * linear(Color.green(color)) + 0.0722 * linear(Color.blue(color));
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    static double contrast(int a, int b) {
        double la = luminance(a | 0xFF000000);
        double lb = luminance(b | 0xFF000000);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        fill.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
