package com.example.duohome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;

/**
 * 5.2.0-car: the round dial in the middle of the home, drawn like the car's own gauges. A dark face that glows in the
 * colour of what plays (the station's own colour, the Quran's gold, the cover's), a ring that fills as a surah goes on
 * (dotted for a live station), and ticks round it that light up with the sound.
 *
 * The face and the ring are drawn by the CPU into a picture of their own, kept until they change; only the ticks are
 * drawn on each frame, in plain colours (gradients on the GPU took the emulator's software GPU down).
 */
final class DialFace extends View {
    private static final int TICKS = 54;
    private static final float START = 135f, SWEEP = 270f;

    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float u = 1f, radius;
    private boolean day;
    private int c1 = 0xFFFFE29A, c2 = 0xFFF59E0B, c3 = 0xFFEA580C, deep = 0xFF92400E;
    /** 0..1 along the ring, or below 0 for none. */
    private float progress = -1f;
    private boolean live;
    private float level;
    /** The reciter's drawing on the face (Reciters), or 0. */
    private int drawing;

    /** The drawing as it was read last: the face is drawn again on every step of a surah's ring. */
    private Bitmap art;
    private int artRes;
    private Bitmap face;
    private boolean faceDirty = true;

    DialFace(Context context) {
        super(context);
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeCap(Paint.Cap.ROUND);
    }

    /** The face's radius and the home's unit (px for one point of a 1280×720 screen). */
    void setGeometry(float radius, float unit, boolean day) {
        this.radius = radius;
        this.u = unit;
        this.day = day;
        faceDirty = true;
        invalidate();
    }

    void setColors(int a, int b, int c, int deepColor) {
        if (a == c1 && b == c2 && c == c3 && deepColor == deep) return;
        c1 = a;
        c2 = b;
        c3 = c;
        deep = deepColor;
        faceDirty = true;
        invalidate();
    }

    /** A reciter's pencil drawing on the face, behind the wave; 0 for none. */
    void setDrawing(int res) {
        if (res == drawing) return;
        drawing = res;
        faceDirty = true;
        invalidate();
    }

    /** A surah's place (0..1), or a live station's dotted ring, or nothing (below 0 and not live). */
    void setProgress(float f, boolean isLive) {
        float q = f < 0 ? -1f : Math.round(Math.min(1f, f) * 400f) / 400f;
        if (q == progress && isLive == live) return;
        progress = q;
        live = isLive;
        faceDirty = true;
        invalidate();
    }

    /** How loud it plays now (0..1): that many ticks light up, from the ring's start. */
    void setLevel(float l) {
        int before = Math.round(level * TICKS);
        level = Math.max(0f, Math.min(1f, l));
        if (Math.round(level * TICKS) != before) invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (face != null) {
            face.recycle();
            face = null;
        }
        faceDirty = true;
    }

    @Override
    protected void onDraw(Canvas screen) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || radius <= 0) return;
        float cx = w / 2f, cy = h / 2f;
        if (faceDirty || face == null || face.getWidth() != w || face.getHeight() != h) {
            if (face == null || face.getWidth() != w || face.getHeight() != h) {
                if (face != null) face.recycle();
                try {
                    face = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                } catch (Throwable t) {
                    face = null;
                }
            }
            if (face != null) {
                face.eraseColor(0);
                drawFace(new Canvas(face), cx, cy);
            }
            faceDirty = false;
        }
        if (face != null) screen.drawBitmap(face, 0, 0, null);
        drawTicks(screen, cx, cy);
    }

    private void drawTicks(Canvas c, float cx, float cy) {
        int lit = Math.round(level * TICKS);
        int idle = day ? 0xFF0F172A : 0xFFFFFFFF;
        for (int i = 0; i <= TICKS; i++) {
            boolean big = i % 9 == 0;
            double a = Math.toRadians(START + SWEEP * i / TICKS);
            float r1 = radius + 16 * u, r2 = radius + (big ? 32 : 24) * u;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            boolean on = level > 0f && i <= lit;
            if (on) {
                tick.setColor(c2);
                tick.setAlpha(Math.round(255 * (0.55f + 0.45f * i / TICKS)));
            } else {
                tick.setColor(idle);
                tick.setAlpha(Math.round(255 * (big ? 0.45f : 0.18f)));
            }
            tick.setStrokeWidth((big ? 2.5f : 1.5f) * u);
            c.drawLine(cx + r1 * cos, cy + r1 * sin, cx + r2 * cos, cy + r2 * sin, tick);
        }
    }

    /** The drawing is silver on black at its place in the face: laid with SCREEN, only its strokes show. */
    private void drawReciter(Canvas c, float cx, float cy) {
        if (art == null || artRes != drawing) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            art = BitmapFactory.decodeResource(getResources(), drawing, o);
            artRes = drawing;
        }
        if (art == null) return;
        // Painted as a circle: beyond the face there is nothing to lay it on, and its black would show over the map.
        BitmapShader s = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setRectToRect(new RectF(0, 0, art.getWidth(), art.getHeight()),
                new RectF(cx - radius, cy - radius, cx + radius, cy + radius), Matrix.ScaleToFit.FILL);
        s.setLocalMatrix(m);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(s);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        c.drawCircle(cx, cy, radius, p);
    }

    private void drawFace(Canvas c, float cx, float cy) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        // The rim, then the face: the colour of what plays glows from above the middle into the dark.
        p.setColor(0xFF05070D);
        c.drawCircle(cx, cy, radius + 2 * u, p);
        int glow = CarDeck.HomeColors.mix(deep, 0xFF05070D, drawing != 0 ? 0.71f : 0.45f);
        p.setShader(new RadialGradient(cx, cy - radius * 0.16f, radius, new int[]{glow, 0xFF05070D, 0xFF05070D},
                new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, radius, p);
        p.setShader(null);
        if (drawing != 0) drawReciter(c, cx, cy);

        float rr = radius - 8 * u;
        RectF oval = new RectF(cx - rr, cy - rr, cx + rr, cy + rr);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        ring.setStrokeWidth(10 * u);
        ring.setColor(0x14FFFFFF);
        c.drawArc(oval, START, SWEEP, false, ring);

        // The ring's colours run along it from its start: the deepest first, the lightest at the end.
        SweepGradient sweep = new SweepGradient(cx, cy, new int[]{c3, c2, c1, c1}, new float[]{0f, 0.375f, 0.75f, 1f});
        Matrix m = new Matrix();
        m.setRotate(START, cx, cy);
        sweep.setLocalMatrix(m);

        if (live) {
            Paint dots = new Paint(ring);
            dots.setShader(sweep);
            dots.setAlpha(150);
            dots.setPathEffect(new DashPathEffect(new float[]{0.1f * u, 17 * u}, 0f));
            c.drawArc(oval, START, SWEEP, false, dots);
        } else if (progress >= 0f) {
            float sw = Math.max(0.5f, SWEEP * progress);
            Paint halo = new Paint(ring);
            halo.setShader(sweep);
            halo.setAlpha(200);
            halo.setMaskFilter(new BlurMaskFilter(7 * u, BlurMaskFilter.Blur.NORMAL));
            c.drawArc(oval, START, sw, false, halo);
            Paint arc = new Paint(ring);
            arc.setShader(sweep);
            c.drawArc(oval, START, sw, false, arc);
            double a = Math.toRadians(START + sw);
            Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
            knob.setColor(Color.WHITE);
            c.drawCircle(cx + rr * (float) Math.cos(a), cy + rr * (float) Math.sin(a), 9 * u, knob);
        }
    }
}
