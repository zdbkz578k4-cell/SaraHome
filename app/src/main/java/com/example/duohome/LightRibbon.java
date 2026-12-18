package com.example.duohome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/**
 * 5.1.0-car: the player's coloured light wave: two ribbons of fine lines that twist while something plays and rest
 * when it stops. Drawn from three colours of the moment (the cover's, the station's, the Quran's gold).
 * 5.2.0-car: it follows the sound: louder swells it, wider and brighter, and quicker; softer calms it. Where there is
 * no reading of the sound it breathes with a gentle pulse of its own.
 */
final class LightRibbon extends View {
    private static final int LINES = 22;
    private static final long FRAME_MS = 42L;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float[] pts = new float[0];
    private int c1 = 0xFFF472B6, c2 = 0xFFA855F7, c3 = 0xFF3B82F6;
    private boolean moving;
    private boolean shown;
    private float phase;
    /** The level drawn now (eased toward the sound's), and the one a still wave rests at. */
    private float level = REST;
    private static final float REST = 0.42f;
    private Levels source;
    private LevelListener listener;
    private long last;
    private int shaderW = -1;

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!moving || !shown) return;
            invalidate();
            postDelayed(this, FRAME_MS);
        }
    };

    /** How loud it plays now: 0..1, or below 0 when there is no reading. */
    interface Levels {
        float level();
    }

    /** Told the level drawn on each frame (the dial's ticks follow it). */
    interface LevelListener {
        void levelDrawn(float level);
    }

    LightRibbon(Context context) {
        super(context);
        float d = context.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(1f, 1.1f * d));
        line.setStrokeCap(Paint.Cap.ROUND);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeWidth(7f * d);
        glow.setStrokeCap(Paint.Cap.ROUND);
    }

    void setLevels(Levels source, LevelListener listener) {
        this.source = source;
        this.listener = listener;
    }

    void setColors(int a, int b, int c) {
        if (a == c1 && b == c2 && c == c3) return;
        c1 = a;
        c2 = b;
        c3 = c;
        shaderW = -1;
        invalidate();
    }

    /** Twists while something plays; rests (one still frame) when it stops. */
    void setMoving(boolean on) {
        if (on == moving) return;
        moving = on;
        last = 0;
        removeCallbacks(frame);
        if (on && shown) post(frame);
        invalidate();
    }

    /** The home tells it when it is on screen, so nothing is drawn behind another app. */
    void setShown(boolean on) {
        if (on == shown) return;
        shown = on;
        removeCallbacks(frame);
        last = 0;
        if (on && moving) post(frame);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(frame);
        if (frameBmp != null) {
            frameBmp.recycle();
            frameBmp = null;
            frameCanvas = null;
        }
    }

    private void shaders(int w) {
        if (w == shaderW) return;
        shaderW = w;
        int[] cols = {c3, c2, c1, c2};
        float[] at = {0f, 0.35f, 0.7f, 1f};
        line.setShader(new LinearGradient(0, 0, w, 0, cols, at, Shader.TileMode.CLAMP));
        glow.setShader(new LinearGradient(0, 0, w, 0, cols, at, Shader.TileMode.CLAMP));
    }

    /** Drawn by the CPU into its own picture: the GPU only shows that picture (lines with a gradient took
     *  the emulator's software GPU down, and some car screens are no better). */
    private android.graphics.Bitmap frameBmp;
    private Canvas frameCanvas;

    @Override
    protected void onDraw(Canvas screen) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (frameBmp == null || frameBmp.getWidth() != w || frameBmp.getHeight() != h) {
            if (frameBmp != null) frameBmp.recycle();
            try {
                frameBmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
            } catch (Throwable t) {
                frameBmp = null;
                return;
            }
            frameCanvas = new Canvas(frameBmp);
        }
        frameBmp.eraseColor(0);
        paint(frameCanvas, w, h);
        screen.drawBitmap(frameBmp, 0, 0, null);
    }

    private void paint(Canvas c, int w, int h) {
        long now = android.os.SystemClock.uptimeMillis();
        if (moving) {
            float want = source != null ? source.level() : -1f;
            if (want < 0f) {
                // No reading: a slow breath with a quicker shimmer on it.
                double t = now / 1000.0;
                want = (float) (0.55 + 0.2 * Math.sin(t * 2.1) + 0.1 * Math.sin(t * 5.3 + 1.0));
            }
            // Up fast with the sound, down slower, as a meter falls back.
            level += (want - level) * (want > level ? 0.5f : 0.14f);
            if (last != 0) phase += Math.min(100L, now - last) * 0.0011f * (0.7f + 1.3f * level);
        } else {
            level = REST;
        }
        last = now;
        if (listener != null) listener.levelDrawn(moving ? level : 0f);
        shaders(w);
        float cy = h * 0.5f;
        float amp = h * (0.08f + 0.26f * level);
        float spread = h * (0.08f + 0.16f * level);
        float bright = Math.min(1.15f, 0.55f + 0.6f * level);
        int step = Math.max(10, w / 48);
        // The fainter ribbon behind, then the bright one in front.
        ribbon(c, w, cy + h * 0.06f, amp * 0.75f, spread * 0.8f, step, phase * 0.7f + 2.1f, 0.55f * bright);
        ribbon(c, w, cy, amp, spread, step, phase, bright);
    }

    private void ribbon(Canvas c, int w, float cy, float amp, float spread, int step, float ph, float strength) {
        // Plain line segments (no paths): the GPU draws them directly, with nothing cached per frame.
        int n = w / step + 1;
        if (pts.length != n * 4) pts = new float[n * 4];
        for (int j = 0; j < LINES; j++) {
            float k = j / (float) (LINES - 1) - 0.5f; // -0.5 .. 0.5 across the ribbon
            float px = 0, py = 0;
            int at = 0;
            for (int i = 0; i <= n; i++) {
                float x = Math.min(w, i * step);
                float t = x / (float) w;
                float env = (float) Math.pow(Math.sin(Math.PI * t), 1.15);
                double base = Math.sin(2 * Math.PI * 1.05 * t + ph) * 0.75 + Math.sin(2 * Math.PI * 2.2 * t - ph * 1.3) * 0.25;
                double twist = Math.cos(2 * Math.PI * 0.9 * t + ph * 0.8 + 1.3);
                float y = cy + env * (float) (amp * base + spread * k * twist * 2f);
                if (i > 0 && at + 4 <= pts.length) {
                    pts[at++] = px;
                    pts[at++] = py;
                    pts[at++] = x;
                    pts[at++] = y;
                }
                px = x;
                py = y;
            }
            // The middle of the ribbon shines; its edges fade.
            float edge = 1f - Math.abs(k) * 1.6f;
            int a = Math.round(Math.max(18f, 140f * edge) * strength);
            if (j % 6 == 3) {
                glow.setAlpha(Math.min(255, Math.round(16 * strength)));
                c.drawLines(pts, 0, at, glow);
            }
            line.setAlpha(Math.min(255, a));
            c.drawLines(pts, 0, at, line);
        }
    }
}
