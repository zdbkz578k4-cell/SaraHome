package com.example.duohome;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import java.util.Random;

/**
 * 4.10.0-car: «سارة هوم الحيّة». Drawn once per ten-minute step under «سماء اليوم»'s sky (SkyDay bakes it into a
 * bitmap): three layers of dunes coloured by the sun's height, two palms, Riyadh's towers at night with lit windows,
 * the road, and the owner's car in their colour with its lights on after sunset. Nothing here animates, so it costs
 * nothing between steps. The open part of the home (under the media card) is where the road and the car show.
 */
final class LiveScene {
    static final String PREF_CAR = "live_car_color";
    static final int[] CAR_COLORS = {0xFF2E6FE0, 0xFFF2F3F5, 0xFF1B1D22, 0xFFB3262E, 0xFF8E9399, 0xFFC9A46A, 0xFF2F5D3A};
    static final String[] CAR_NAMES = {"أزرق", "أبيض", "أسود", "أحمر", "فضي", "ذهبي", "أخضر"};

    private LiveScene() {
    }

    private static float clamp(double v) {
        return (float) Math.max(0, Math.min(1, v));
    }

    private static int mix(int a, int b, float f) {
        return SkyDay.mix(a, b, f);
    }

    private static int shade(int c, float k) {
        int r = Math.round(((c >> 16) & 0xFF) * k), g = Math.round(((c >> 8) & 0xFF) * k), b = Math.round((c & 0xFF) * k);
        return 0xFF000000 | (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }

    static void stars(Canvas c, int w, int h) {
        Random r = new Random(7);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 150; i++) {
            float x = r.nextFloat() * w, y = r.nextFloat() * h * 0.58f;
            float s = h * (0.0008f + r.nextFloat() * 0.0022f);
            // 4.10.6-car: softer stars, so the night stays quiet behind the cards.
            p.setColor(((int) (55 + r.nextFloat() * 115) << 24) | 0xFFFFFF);
            c.drawCircle(x, y, s, p);
        }
    }

    static void draw(Canvas c, int w, int h, SkyDay.Look look, int car) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float day = clamp((look.sun + 8) / 22.0);
        float warm = clamp(1 - Math.abs(look.sun - 4) / 14.0);
        int sand = mix(mix(0xFFE6B57E, 0xFFE0875A, warm), 0xFFE6B57E, 0);
        int far = mix(0xFF22325A, sand, day);
        int mid = shade(far, 0.80f), near = shade(far, 0.62f), road = shade(far, 0.30f);
        boolean night = look.sun < -6;
        float hz = h * 0.62f;

        // A haze over the horizon in the sky's lowest colour.
        p.setShader(new LinearGradient(0, hz - h * 0.12f, 0, hz + h * 0.04f, new int[]{0x00FFFFFF & look.colors[3], (0x66 << 24) | (look.colors[3] & 0xFFFFFF)}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, hz - h * 0.12f, w, hz + h * 0.04f, p);
        p.setShader(null);

        if (night) towers(c, w, h, hz, p);

        // The far dunes.
        Path d = new Path();
        d.moveTo(0, hz + h * 0.01f);
        d.cubicTo(w * 0.12f, hz - h * 0.05f, w * 0.22f, hz - h * 0.03f, w * 0.32f, hz);
        d.cubicTo(w * 0.42f, hz + h * 0.02f, w * 0.48f, hz - h * 0.06f, w * 0.60f, hz - h * 0.04f);
        d.cubicTo(w * 0.72f, hz - h * 0.02f, w * 0.84f, hz + h * 0.01f, w, hz - h * 0.03f);
        d.lineTo(w, h);
        d.lineTo(0, h);
        d.close();
        p.setShader(new LinearGradient(0, hz - h * 0.06f, 0, h * 0.80f, shade(far, 1.06f), shade(far, 0.86f), Shader.TileMode.CLAMP));
        c.drawPath(d, p);

        // The middle dunes, with the sun's side lit.
        Path m = new Path();
        m.moveTo(0, h * 0.71f);
        m.cubicTo(w * 0.14f, h * 0.65f, w * 0.26f, h * 0.69f, w * 0.37f, h * 0.72f);
        m.cubicTo(w * 0.48f, h * 0.75f, w * 0.56f, h * 0.67f, w * 0.70f, h * 0.68f);
        m.cubicTo(w * 0.82f, h * 0.69f, w * 0.91f, h * 0.73f, w, h * 0.71f);
        m.lineTo(w, h);
        m.lineTo(0, h);
        m.close();
        p.setShader(new LinearGradient(0, 0, w, 0, new int[]{shade(mid, 1.08f), mid, shade(mid, 0.84f)}, null, Shader.TileMode.CLAMP));
        c.drawPath(m, p);
        p.setShader(null);

        palm(c, w * 0.055f, h * 0.80f, h * 0.22f, shade(near, night ? 0.45f : 0.42f), p);
        palm(c, w * 0.105f, h * 0.81f, h * 0.16f, shade(near, night ? 0.45f : 0.42f), p);

        // The near dunes and the road.
        Path n = new Path();
        n.moveTo(0, h * 0.78f);
        n.cubicTo(w * 0.2f, h * 0.75f, w * 0.4f, h * 0.77f, w * 0.55f, h * 0.785f);
        n.cubicTo(w * 0.72f, h * 0.80f, w * 0.86f, h * 0.76f, w, h * 0.775f);
        n.lineTo(w, h);
        n.lineTo(0, h);
        n.close();
        p.setColor(near);
        c.drawPath(n, p);
        p.setShader(new LinearGradient(0, h * 0.815f, 0, h, shade(road, 1.2f), shade(road, 0.6f), Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.815f, w, h, p);
        p.setShader(null);
        p.setColor(night ? 0x669FB8FF : 0x88FFE0B0);
        p.setStrokeWidth(Math.max(2, h * 0.004f));
        p.setStrokeCap(Paint.Cap.ROUND);
        for (float x = w * 0.02f; x < w; x += w * 0.11f) c.drawLine(x, h * 0.835f, x + w * 0.05f, h * 0.835f, p);

        car(c, w * 0.23f, h * 0.815f, w * 0.145f, car, night, p);
    }

    /** Riyadh at night: a few towers on the horizon, one with the arch near its top, with lit windows. */
    private static void towers(Canvas c, int w, int h, float hz, Paint p) {
        p.setColor(0xF00A1228);
        float[][] b = {{0.14f, 0.07f, 0.025f}, {0.175f, 0.10f, 0.018f}, {0.20f, 0.06f, 0.03f}, {0.45f, 0.08f, 0.022f}, {0.48f, 0.05f, 0.03f}, {0.53f, 0.09f, 0.02f}};
        for (float[] t : b) c.drawRect(w * t[0], hz - h * t[1], w * (t[0] + t[2]), hz + h * 0.02f, p);
        // The tall tower with the open arch.
        Path k = new Path();
        float x0 = w * 0.30f, x1 = w * 0.335f, top = hz - h * 0.25f;
        k.moveTo(x0, hz + h * 0.02f);
        k.lineTo(x0, top + h * 0.06f);
        k.cubicTo(x0, top + h * 0.02f, (x0 + x1) / 2 - w * 0.004f, top, (x0 + x1) / 2, top);
        k.cubicTo((x0 + x1) / 2 + w * 0.004f, top, x1, top + h * 0.02f, x1, top + h * 0.06f);
        k.lineTo(x1, hz + h * 0.02f);
        k.close();
        c.drawPath(k, p);
        p.setColor(0xFF1C2E5A);
        c.drawOval(x0 + w * 0.006f, top + h * 0.012f, x1 - w * 0.006f, top + h * 0.055f, p);
        // A slim tower with a needle.
        p.setColor(0xF00A1228);
        c.drawRect(w * 0.39f, hz - h * 0.15f, w * 0.403f, hz + h * 0.02f, p);
        c.drawRect(w * 0.395f, hz - h * 0.20f, w * 0.398f, hz - h * 0.15f, p);
        Random r = new Random(11);
        p.setColor(0xCCFFD890);
        float s = Math.max(2, h * 0.004f);
        for (int i = 0; i < 26; i++) {
            float[] t = b[r.nextInt(b.length)];
            float x = w * t[0] + r.nextFloat() * (w * t[2] - s), y = hz - r.nextFloat() * h * t[1] * 0.9f;
            c.drawRect(x, y, x + s, y + s, p);
        }
    }

    private static void palm(Canvas c, float x, float base, float size, int color, Paint p) {
        p.setShader(null);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.05f);
        p.setStrokeCap(Paint.Cap.ROUND);
        Path trunk = new Path();
        trunk.moveTo(x, base);
        trunk.cubicTo(x + size * 0.02f, base - size * 0.35f, x + size * 0.04f, base - size * 0.7f, x + size * 0.02f, base - size);
        c.drawPath(trunk, p);
        p.setStyle(Paint.Style.FILL);
        float tx = x + size * 0.02f, ty = base - size;
        float[][] fronds = {{-0.65f, 0.18f}, {0.68f, 0.16f}, {-0.5f, -0.28f}, {0.55f, -0.28f}, {-0.3f, 0.42f}, {0.32f, 0.40f}};
        for (float[] f : fronds) {
            Path l = new Path();
            float ex = tx + size * f[0], ey = ty + size * f[1];
            l.moveTo(tx, ty);
            l.quadTo((tx + ex) / 2, ty - size * 0.14f + size * f[1] * 0.3f, ex, ey);
            l.quadTo((tx + ex) / 2, ty - size * 0.04f + size * f[1] * 0.5f, tx, ty + size * 0.02f);
            l.close();
            c.drawPath(l, p);
        }
    }

    /** The car (drawn in a 288×90 box), its wheels on the road at {@code base}. */
    private static void car(Canvas c, float cx, float base, float width, int color, boolean lights, Paint p) {
        float k = width / 288f;
        c.save();
        c.translate(cx - width / 2, base - 88 * k);
        c.scale(k, k);
        p.setShader(new RadialGradient(148, 86, 150, 0x88000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawOval(-6, 76, 300, 96, p);
        if (lights) {
            p.setShader(new LinearGradient(286, 44, 560, 44, 0x55FFF1C8, 0x00FFF1C8, Shader.TileMode.CLAMP));
            Path beam = new Path();
            beam.moveTo(284, 40);
            beam.lineTo(560, 22);
            beam.lineTo(560, 86);
            beam.lineTo(284, 50);
            beam.close();
            c.drawPath(beam, p);
        }
        Path body = new Path();
        body.moveTo(8, 52);
        body.cubicTo(8, 38, 20, 32, 40, 30);
        body.lineTo(78, 26);
        body.cubicTo(100, 8, 128, 0, 160, 0);
        body.cubicTo(196, 0, 222, 10, 244, 28);
        body.lineTo(268, 34);
        body.cubicTo(282, 38, 288, 46, 288, 56);
        body.lineTo(288, 62);
        body.cubicTo(288, 66, 284, 68, 280, 68);
        body.lineTo(12, 68);
        body.cubicTo(8, 68, 8, 64, 8, 60);
        body.close();
        p.setShader(new LinearGradient(0, 0, 0, 68, new int[]{mix(color, 0xFFFFFFFF, 0.35f), color, shade(color, 0.55f)}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(body, p);
        p.setShader(null);
        Path glass = new Path();
        glass.moveTo(92, 26);
        glass.cubicTo(110, 10, 132, 5, 158, 5);
        glass.cubicTo(186, 5, 206, 13, 224, 27);
        glass.close();
        p.setColor(0xFF27303C);
        c.drawPath(glass, p);
        p.setColor(0x556F8AA8);
        Path shine = new Path();
        shine.moveTo(98, 25);
        shine.cubicTo(112, 13, 130, 8, 156, 8);
        shine.lineTo(156, 25);
        shine.close();
        c.drawPath(shine, p);
        p.setColor(mix(color, 0xFFFFFFFF, 0.2f));
        c.drawRect(158, 5, 162, 27, p);
        p.setColor(0xB3FFFFFF);
        c.drawRect(30, 39, 270, 41, p);
        p.setColor(0xFFFFF4C8);
        c.drawRoundRect(268, 40, 286, 47, 3, 3, p);
        p.setColor(0xFFFF4A3A);
        c.drawRoundRect(8, 42, 20, 49, 3, 3, p);
        for (float wx : new float[]{66, 226}) {
            p.setColor(0xFF15181D);
            c.drawCircle(wx, 66, 22, p);
            p.setColor(0xFF9AA1AB);
            c.drawCircle(wx, 66, 12, p);
            p.setColor(0xFF5A616B);
            c.drawCircle(wx, 66, 4, p);
        }
        c.restore();
    }
}
