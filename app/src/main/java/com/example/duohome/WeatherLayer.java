package com.example.duohome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import java.util.Random;

/**
 * 4.9.0-car: the live weather on the backdrop. Rain falls in thin streaks with drops resting on the glass when the
 * forecast says rain now, a fine haze drifts in fog or dust, snow falls slowly; a clear sky leaves the backdrop as it
 * is. It moves only while the motion setting allows it and the car stands; otherwise one still frame. About thirty
 * frames a second at most, and nothing at all when the sky is clear.
 */
final class WeatherLayer extends View {
    static final String PREF_ON = "weather_live";
    static final int NONE = 0, RAIN = 1, HAZE = 2, SNOW = 3;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random(7);
    private int kind = NONE;
    private boolean light;
    private float[] x, y, speed, size;
    private float[] dropX, dropY, dropR;
    private boolean running;
    private long lastFrame;

    WeatherLayer(Context c) {
        super(c);
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The kind of sky from the forecast's code (WMO), and whether the backdrop is a light one. */
    void set(SharedPreferencesHolder p, int code, boolean dusty, boolean light) {
        int k = NONE;
        if (p.on) {
            if (Weather.rainy(code)) k = RAIN;
            else if (code >= 71 && code <= 77) k = SNOW;
            else if (dusty || code == 45 || code == 48) k = HAZE;
        }
        this.light = light;
        if (k != kind) {
            kind = k;
            seed();
        }
        setVisibility(kind == NONE ? GONE : VISIBLE);
        invalidate();
    }

    /** A small holder so the caller reads the setting once. */
    static final class SharedPreferencesHolder {
        final boolean on;

        SharedPreferencesHolder(android.content.SharedPreferences p) {
            on = p.getBoolean(PREF_ON, true);
        }
    }

    void setRunning(boolean run) {
        running = run;
        if (run) postInvalidateOnAnimation();
    }

    private boolean moving() {
        return running && kind != NONE && !SaraMotion.driving() && SaraMotion.level() != SaraMotion.OFF;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        seed();
    }

    private void seed() {
        int w = Math.max(1, getWidth()), h = Math.max(1, getHeight());
        int n = kind == RAIN ? 90 : kind == SNOW ? 70 : kind == HAZE ? 26 : 0;
        x = new float[n];
        y = new float[n];
        speed = new float[n];
        size = new float[n];
        float u = Math.min(w / 1280f, h / 720f);
        for (int i = 0; i < n; i++) {
            x[i] = random.nextFloat() * w;
            y[i] = random.nextFloat() * h;
            if (kind == RAIN) {
                speed[i] = (900 + random.nextFloat() * 700) * u;
                size[i] = (22 + random.nextFloat() * 26) * u;
            } else if (kind == SNOW) {
                speed[i] = (30 + random.nextFloat() * 50) * u;
                size[i] = (2 + random.nextFloat() * 3.5f) * u;
            } else {
                speed[i] = (8 + random.nextFloat() * 14) * u;
                size[i] = (140 + random.nextFloat() * 220) * u;
            }
        }
        int d = kind == RAIN ? 46 : 0;
        dropX = new float[d];
        dropY = new float[d];
        dropR = new float[d];
        for (int i = 0; i < d; i++) {
            dropX[i] = random.nextFloat() * w;
            dropY[i] = random.nextFloat() * h;
            dropR[i] = (2.5f + random.nextFloat() * 5.5f) * u;
        }
        lastFrame = 0;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (kind == NONE || x == null) return;
        int w = getWidth(), h = getHeight();
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        boolean move = moving();
        if (!move) dt = 0f;
        float u = Math.min(w / 1280f, h / 720f);
        if (kind == RAIN) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, 1.3f * u));
            paint.setColor(light ? 0x3A40536E : 0x47BED7FF);
            for (int i = 0; i < x.length; i++) {
                y[i] += speed[i] * dt;
                x[i] -= speed[i] * 0.22f * dt;
                if (y[i] > h + size[i]) {
                    y[i] = -size[i];
                    x[i] = random.nextFloat() * (w + 200 * u);
                }
                c.drawLine(x[i], y[i], x[i] - size[i] * 0.22f, y[i] + size[i], paint);
            }
            // Drops resting on the glass.
            for (int i = 0; i < dropX.length; i++) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(light ? 0x1E5A6B82 : 0x22D2E6FF);
                c.drawCircle(dropX[i], dropY[i], dropR[i], paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, u));
                paint.setColor(light ? 0x335A6B82 : 0x40FFFFFF);
                c.drawCircle(dropX[i], dropY[i], dropR[i], paint);
            }
        } else if (kind == SNOW) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(light ? 0x90FFFFFF : 0xB0FFFFFF);
            for (int i = 0; i < x.length; i++) {
                y[i] += speed[i] * dt;
                x[i] += (float) Math.sin((y[i] + i * 40) / (60 * u)) * 12 * u * dt;
                if (y[i] > h + 10) {
                    y[i] = -10;
                    x[i] = random.nextFloat() * w;
                }
                c.drawCircle(x[i], y[i], size[i], paint);
            }
        } else {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(light ? 0x10B48A50 : 0x12E0B878);
            for (int i = 0; i < x.length; i++) {
                x[i] += speed[i] * dt;
                if (x[i] - size[i] > w) x[i] = -size[i];
                c.drawCircle(x[i], y[i], size[i], paint);
            }
        }
        if (move) postInvalidateDelayed(33L);
    }
}
