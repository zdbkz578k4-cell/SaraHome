package com.example.duohome;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 4.8.5-car «سماء اليوم»: the home's sky follows the sun where the car is.
 *
 * <p>The ten skies are the «Sky Gradient Palettes» («one day, ten skies»): each is four colours from the top of the
 * screen to the bottom (0, 33, 67 and 100 %), tied to the sun's height. Between two of them the colours are mixed by
 * the sun's height, so the sky moves on through the day rather than jumping. Morning and evening have their own
 * skies at the same height (first light is not sunset fire).
 *
 * <p>The sky is drawn once into a bitmap and kept; a new one is made only when the ten-minute step changes
 * ({@link #key}), never per frame. The cards above it are the day set (warm editorial) while the sun is 3 degrees
 * or more above the horizon, the night set (royal obsidian) otherwise.
 */
final class SkyDay {

    static final String ID = "sky_day";
    /** Resolved ids look like «sky_day@1234567»: the ten-minute step, so the glass cache follows the sky. */
    static final String PREFIX = ID + "@";
    private static final long STEP_MS = 10 * 60 * 1000L;

    private SkyDay() {
    }

    /** One sky: the sun's height where it holds, then its four colours, top to bottom. */
    private static final class Sky {
        final double sun;
        final int[] c;

        Sky(double sun, int a, int b, int c2, int d) {
            this.sun = sun;
            this.c = new int[]{a, b, c2, d};
        }
    }

    // Night, before any light: «Midnight».
    private static final Sky MIDNIGHT = new Sky(-52, 0xFF04060F, 0xFF0A1024, 0xFF14213F, 0xFF22355E);
    // Morning, the sun rising. Heights above zero are fractions of the day's highest sun (noon = 1).
    private static final Sky[] MORNING = {
            new Sky(-30, 0xFF04060F, 0xFF0A1024, 0xFF14213F, 0xFF22355E),   // midnight, held till -30
            new Sky(-18, 0xFF0B1026, 0xFF1B2350, 0xFF3A3F7A, 0xFF6E5A93),   // astronomical dawn
            new Sky(-6, 0xFF1E2A5A, 0xFF3E5A9A, 0xFF8FA6CF, 0xFFD7C3D3),    // blue hour
            new Sky(0, 0xFF4B5E9C, 0xFFA58CB8, 0xFFF2A7A0, 0xFFFFD3A5),     // first light
    };
    private static final Sky[] MORNING_UP = {
            new Sky(0.30, 0xFF8FB8E0, 0xFFBFD6EC, 0xFFE8EEF3, 0xFFF7EFE2),  // morning haze (+18 of a 62 noon)
            new Sky(1.00, 0xFF2D7FD3, 0xFF5FA4E8, 0xFFA9CFF3, 0xFFE9F4FD),  // high noon
    };
    // Evening, the sun going down: from noon to midnight.
    private static final Sky[] EVENING_UP = {
            new Sky(1.00, 0xFF2D7FD3, 0xFF5FA4E8, 0xFFA9CFF3, 0xFFE9F4FD),  // high noon
            new Sky(0.50, 0xFF6FA3D8, 0xFFB9C9D9, 0xFFEBD7B1, 0xFFF6C58A),  // afternoon gold (+31)
            new Sky(0.10, 0xFFF2C14E, 0xFFF29A4A, 0xFFE8644C, 0xFFA63D55),  // golden hour (+6)
    };
    private static final Sky[] EVENING = {
            new Sky(0, 0xFF2B184A, 0xFF8A2F5E, 0xFFE8554A, 0xFFFF845E),     // sunset fire
            new Sky(-6, 0xFF141B3D, 0xFF3D2C6B, 0xFF8C4F8E, 0xFFE58A86),    // dusk violet
            new Sky(-30, 0xFF04060F, 0xFF0A1024, 0xFF14213F, 0xFF22355E),   // midnight from -30
    };

    /** What the screen shows at one moment. */
    static final class Look {
        final int[] colors;
        final double sun;      // degrees above the horizon
        final boolean day;     // the day cards (sun 3 degrees up or more)
        final boolean lightTop; // the top of the sky is light: dark words over it

        Look(int[] colors, double sun) {
            this.colors = colors;
            this.sun = sun;
            this.day = sun >= 3;
            this.lightTop = luminance(colors[0]) > 0.55;
        }
    }

    /** The resolved theme id for now: «sky_day@<step>». */
    static String resolve(long nowMs) {
        return PREFIX + (nowMs / STEP_MS);
    }

    /** 4.10.0-car: «سارة هوم الحيّة»: the same sky over a drawn desert, with the owner's car on the road. */
    static final String LIVE_ID = "live_scene";
    static final String LIVE_PREFIX = LIVE_ID + "@";
    /** The car's colour in the scene («لون سيارتك»), set from the prefs when the theme is built. */
    static int carColor = 0xFF2E6FE0;

    static String resolveLive(long nowMs) {
        return LIVE_PREFIX + (nowMs / STEP_MS);
    }

    static boolean isLive(String id) {
        return id != null && (LIVE_ID.equals(id) || id.startsWith(LIVE_PREFIX));
    }

    static boolean isSky(String id) {
        return id != null && (ID.equals(id) || id.startsWith(PREFIX));
    }

    /** The middle of the step in a resolved id (now when the id has none). */
    static long timeOf(String id) {
        String pre = id != null && id.startsWith(LIVE_PREFIX) ? LIVE_PREFIX : PREFIX;
        if (id != null && id.startsWith(pre)) {
            try {
                return Long.parseLong(id.substring(pre.length())) * STEP_MS + STEP_MS / 2;
            } catch (NumberFormatException ignored) {
            }
        }
        return System.currentTimeMillis();
    }

    static Look look(SharedPreferences prefs, long whenMs) {
        double[] ll = Places.latLng(prefs);
        double[] sun = sun(ll[0], ll[1], whenMs);
        return new Look(colors(sun[0], sun[1], sun[2] < 0), sun[0]);
    }

    /** {elevation, the day's highest elevation, hour angle}: degrees; the hour angle is negative before noon. */
    static double[] sun(double lat, double lng, long ms) {
        double jd = ms / 86400000.0 + 2440587.5;
        double d = jd - 2451545.0;
        double g = fix(357.529 + 0.98560028 * d);
        double q = fix(280.459 + 0.98564736 * d);
        double l = fix(q + 1.915 * sin(g) + 0.020 * sin(2 * g));
        double e = 23.439 - 0.00000036 * d;
        double ra = Math.toDegrees(Math.atan2(cos(e) * sin(l), cos(l))) / 15.0;
        double eqt = q / 15.0 - fixHour(ra);
        if (eqt > 12) eqt -= 24;
        if (eqt < -12) eqt += 24;
        double decl = Math.toDegrees(Math.asin(sin(e) * sin(l)));
        double utcHours = ((ms % 86400000L) + 86400000L) % 86400000L / 3600000.0;
        double h = 15.0 * (utcHours + lng / 15.0 + eqt - 12.0);
        while (h > 180) h -= 360;
        while (h < -180) h += 360;
        double elev = Math.toDegrees(Math.asin(sin(lat) * sin(decl) + cos(lat) * cos(decl) * cos(h)));
        double max = 90 - Math.abs(lat - decl);
        return new double[]{elev, Math.max(10, max), h};
    }

    /** The four colours for a sun at {@code elev} (of a day whose noon is {@code max}), rising or setting. */
    static int[] colors(double elev, double max, boolean rising) {
        if (elev > 0) {
            double u = Math.min(1, elev / max);
            Sky[] up = rising ? MORNING_UP : EVENING_UP;
            if (rising) {
                // first light (0) → morning haze → noon
                if (u <= up[0].sun) return mix(MORNING[3].c, up[0].c, u / up[0].sun);
                return mix(up[0].c, up[1].c, (u - up[0].sun) / (up[1].sun - up[0].sun));
            }
            // noon → afternoon gold → golden hour → sunset fire (0)
            if (u >= up[1].sun) return mix(up[1].c, up[0].c, (u - up[1].sun) / (up[0].sun - up[1].sun));
            if (u >= up[2].sun) return mix(up[2].c, up[1].c, (u - up[2].sun) / (up[1].sun - up[2].sun));
            return mix(EVENING[0].c, up[2].c, u / up[2].sun);
        }
        Sky[] down = rising ? MORNING : EVENING;
        if (rising) {
            if (elev <= down[0].sun) return MIDNIGHT.c;
            for (int i = 0; i < down.length - 1; i++) {
                Sky a = down[i], b = down[i + 1];
                if (elev <= b.sun) return mix(a.c, b.c, (elev - a.sun) / (b.sun - a.sun));
            }
            return down[down.length - 1].c;
        }
        for (int i = 0; i < down.length - 1; i++) {
            Sky a = down[i], b = down[i + 1];
            if (elev >= b.sun) return mix(b.c, a.c, (elev - b.sun) / (a.sun - b.sun));
        }
        return MIDNIGHT.c;
    }

    private static int[] mix(int[] a, int[] b, double t) {
        float f = (float) Math.max(0, Math.min(1, t));
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) out[i] = mix(a[i], b[i], f);
        return out;
    }

    static int mix(int a, int b, float f) {
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f);
        return Color.rgb(r, g, bl);
    }

    static double luminance(int c) {
        return (Color.red(c) * 0.3 + Color.green(c) * 0.59 + Color.blue(c) * 0.11) / 255.0;
    }

    private static double sin(double deg) {
        return Math.sin(Math.toRadians(deg));
    }

    private static double cos(double deg) {
        return Math.cos(Math.toRadians(deg));
    }

    private static double fix(double a) {
        a = a - 360.0 * Math.floor(a / 360.0);
        return a < 0 ? a + 360.0 : a;
    }

    private static double fixHour(double a) {
        a = a - 24.0 * Math.floor(a / 24.0);
        return a < 0 ? a + 24.0 : a;
    }

    /**
     * The sky, drawn once into a bitmap at the size it is shown and kept: the four colours top to bottom, and the sun
     * (or, at night, the moon) as a small soft disc in the top band, where the cards leave the sky open.
     */
    static final class SkyDrawable extends Drawable {
        private final Look look;
        private final boolean scene;
        private final int car;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private Bitmap baked;
        private int alpha = 255;
        private final Paint veil = new Paint();

        SkyDrawable(Look look) {
            this(look, false);
        }

        SkyDrawable(Look look, boolean scene) {
            this.look = look;
            this.scene = scene;
            this.car = carColor;
        }

        private Bitmap bake(int w, int h) {
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0, 0, 0, h, look.colors, new float[]{0f, 0.33f, 0.67f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            // The sun high and bright by day, low and warm near the horizon; the moon small and pale at night.
            float cx = w * 0.655f; // between the date line and the tab bar, where the cards leave the sky open
            boolean moon = look.sun < -6;
            boolean low = !moon && look.sun < 10;
            float r = h * (moon ? 0.022f : 0.03f);
            float cy = moon ? h * 0.06f : (low ? h * 0.09f : h * 0.05f);
            if (scene) {
                // The scene's sun sits low over the dunes at dawn and dusk, where the open part of the home shows it.
                // 4.10.0-car (seen on the emulator): the open gap under the media card, right of the Riyadh towers.
                cx = w * 0.572f;
                r = h * (moon ? 0.034f : 0.042f);
                cy = moon ? h * 0.585f : (low ? h * 0.61f : h * 0.575f);
                if (moon) LiveScene.stars(c, w, h);
            }
            if (look.sun > -6) {
                int glow = low ? 0x66FFD9A0 : 0x55FFFBEF;
                p.setShader(new RadialGradient(cx, cy, r * 5f, new int[]{glow, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, r * 5f, p);
                p.setShader(null);
            }
            p.setColor(moon ? 0xE6F2F4FA : 0xFFFFFDF5);
            c.drawCircle(cx, cy, r, p);
            if (scene && moon) {
                p.setColor(look.colors[1]); // a crescent: the night sky bites the disc
                c.drawCircle(cx + r * 0.42f, cy - r * 0.25f, r * 0.9f, p);
            }
            if (scene) LiveScene.draw(c, w, h, look, car);
            return bmp;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            if (baked == null || baked.getWidth() != w || baked.getHeight() != h) {
                try {
                    baked = bake(w, h);
                } catch (OutOfMemoryError e) {
                    baked = null;
                }
            }
            paint.setAlpha(alpha);
            if (baked != null) {
                canvas.drawBitmap(baked, b.left, b.top, paint);
            } else {
                canvas.drawColor(look.colors[1]);
            }
            // 4.10.6-car: a deeper night: a dark veil over the scene after dusk, darker still on the road.
            if (scene && look.sun < -6) {
                veil.setColor((SaraMotion.driving() ? 0x66 : 0x38) << 24);
                veil.setAlpha(Math.round((SaraMotion.driving() ? 0x66 : 0x38) * alpha / 255f));
                canvas.drawRect(b, veil);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            this.alpha = alpha;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            paint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
