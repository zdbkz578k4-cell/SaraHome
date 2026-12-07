package com.example.duohome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 4.14.2-tv: a card or a cell in Liquid Glass, as the top bar (owner's request, after liquidglassdesign.com): a
 * tinted glass whose fill fades from top to bottom so the wallpaper shows through, a rim that is bright on the upper
 * edge and faint on the lower one, and a thin shine just inside the top. Under the remote the rim turns white and a
 * soft glow lines the inside of the edge. The tint is passed in, so each design keeps its colours and its contrast
 * on a light wallpaper.
 */
final class LiquidCard extends Drawable {
    private final float radius;
    private final int top;
    private final int bottom;
    private final boolean focused;
    private final float hair;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF in = new RectF();
    private final RectF g = new RectF();
    /** 4.14.3-tv (performance): made once per size, not on every draw. */
    private Shader fillShader, rimShader, shineShader;

    /**
     * @param top    the glass colour at the top (with its alpha)
     * @param bottom the glass colour at the bottom
     * @param hair   one design unit in pixels (the rim's width)
     */
    LiquidCard(float radius, int top, int bottom, boolean focused, float hair) {
        this.radius = radius;
        this.top = top;
        this.bottom = bottom;
        this.focused = focused;
        this.hair = Math.max(1f, hair);
        line.setStyle(Paint.Style.STROKE);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        fillShader = null; // made again at the next draw, for the new size
    }

    private void shaders(Rect b, float rad) {
        fillShader = new LinearGradient(0, b.top, 0, b.bottom, top, bottom, Shader.TileMode.CLAMP);
        rimShader = focused ? null : new LinearGradient(0, b.top, 0, b.bottom,
                new int[]{0x8CFFFFFF, 0x1AFFFFFF, 0x14FFFFFF, 0x29FFFFFF}, new float[]{0f, 0.3f, 0.75f, 1f},
                Shader.TileMode.CLAMP);
        float sw = focused ? hair * 2.5f : hair;
        float t = b.top + sw / 2f + hair * 1.5f;
        shineShader = new LinearGradient(0, t, 0, t + Math.min((b.height() - sw) / 2f, rad),
                focused ? 0xB3FFFFFF : 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        float rad = Math.min(radius, b.height() / 2f);
        if (fillShader == null) shaders(b, rad);
        r.set(b);
        fill.setShader(fillShader);
        c.drawRoundRect(r, rad, rad, fill);
        // the rim: bright along the top, almost gone at the sides' middle, a faint light again at the bottom
        float sw = focused ? hair * 2.5f : hair;
        r.inset(sw / 2f, sw / 2f);
        line.setStrokeWidth(sw);
        line.setShader(rimShader);
        if (focused) line.setColor(0xF2FFFFFF);
        c.drawRoundRect(r, rad - sw / 2f, rad - sw / 2f, line);
        // the shine: a thin light line just inside the upper rim, fading down
        in.set(r);
        in.inset(hair * 1.5f, hair * 1.5f);
        line.setStrokeWidth(hair);
        line.setShader(shineShader);
        c.drawRoundRect(in, Math.max(0f, rad - sw - hair * 1.5f), Math.max(0f, rad - sw - hair * 1.5f), line);
        if (focused) {
            // the glow inside the white rim
            g.set(r);
            g.inset(hair * 2f, hair * 2f);
            line.setShader(null);
            line.setStrokeWidth(hair * 3f);
            line.setColor(0x26FFFFFF);
            c.drawRoundRect(g, Math.max(0f, rad - hair * 4f), Math.max(0f, rad - hair * 4f), line);
        }
    }

    @Override
    public void setAlpha(int a) {
        fill.setAlpha(a);
        line.setAlpha(a);
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        fill.setColorFilter(cf);
        line.setColorFilter(cf);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
