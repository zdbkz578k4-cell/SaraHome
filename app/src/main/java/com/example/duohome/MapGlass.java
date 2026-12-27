package com.example.duohome;

import android.annotation.TargetApi;
import android.content.SharedPreferences;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import java.util.Arrays;

/**
 * 5.7.0-car: the home's cards as panes of clear glass over the live map (the approved mockup «البطاقات الزجاجية»).
 *
 * The cards have no ground of their own: the map itself is drawn through assets/map/glass.agsl, which bends its
 * streets under each card's rim, softens the middle and lays a little of the ground's colour on it. Before each frame
 * the cards' places are read again, so the glass follows a card that grows, slides or fades. Android 13 and later;
 * the box's picture chip does the work, and only when the map or a card changed.
 */
@TargetApi(33)
final class MapGlass {
    static final String PREF = "glass_on";
    /** How clear the glass can be made, in parts of a hundred. */
    static final int LEAST = 50, MOST = 90;
    /** As many panes as the shader has room for. */
    private static final int PANES = 10;
    /** This box could not draw the glass: the settings do not offer it, and the cards keep their ground. */
    private static boolean failed;

    /** One card: its view, its corners' radius in pixels, and how far its glass bends (less for a small button). */
    static final class Pane {
        final View view;
        final float radius, bends;

        Pane(View view, float radius, boolean small) {
            this.view = view;
            this.radius = radius;
            this.bends = small ? 0.55f : 1f;
        }
    }

    private final View scene;
    private final SharedPreferences prefs;
    private final float u;
    private final RuntimeShader shader;
    private Pane[] panes = {};
    private boolean day;
    private boolean stale = true;
    private float[] places = new float[PANES * 4], looks = new float[PANES * 3];
    private float[] nextPlaces = new float[PANES * 4], nextLooks = new float[PANES * 3];
    private final int[] at = new int[2], from = new int[2];
    private final ViewTreeObserver.OnPreDrawListener before = () -> {
        follow();
        return true;
    };
    private final View.OnAttachStateChangeListener attached = new View.OnAttachStateChangeListener() {
        @Override
        public void onViewAttachedToWindow(View v) {
            v.getViewTreeObserver().addOnPreDrawListener(before);
        }

        @Override
        public void onViewDetachedFromWindow(View v) {
            v.getViewTreeObserver().removeOnPreDrawListener(before);
        }
    };

    static boolean possible() {
        return Build.VERSION.SDK_INT >= 33 && !failed;
    }

    static boolean on(SharedPreferences prefs) {
        return possible() && prefs.getBoolean(PREF, true);
    }

    /** How clear the glass is by day or by night: each has its own, as each has its own ground. */
    static int clear(SharedPreferences prefs, boolean day) {
        return Math.max(LEAST, Math.min(MOST, prefs.getInt(key(day), usual(day))));
    }

    static String key(boolean day) {
        return day ? "glass_day" : "glass_night";
    }

    static int usual(boolean day) {
        return day ? 70 : 76;
    }

    /** The glass over {@code scene}, or null where it cannot be drawn. */
    static MapGlass create(View scene, SharedPreferences prefs, float u, String code) {
        if (!possible() || code == null) return null;
        try {
            return new MapGlass(scene, prefs, u, code);
        } catch (RuntimeException e) {
            android.util.Log.w("SaraHome", "glass: off", e);
            failed = true;
            return null;
        }
    }

    private MapGlass(View scene, SharedPreferences prefs, float u, String code) {
        this.scene = scene;
        this.prefs = prefs;
        this.u = u;
        shader = new RuntimeShader(code);
        scene.addOnAttachStateChangeListener(attached);
        if (scene.isAttachedToWindow()) attached.onViewAttachedToWindow(scene);
    }

    void remove() {
        scene.removeOnAttachStateChangeListener(attached);
        if (scene.isAttachedToWindow()) attached.onViewDetachedFromWindow(scene);
        scene.setRenderEffect(null);
    }

    void setDay(boolean d) {
        day = d;
        changed();
    }

    void setPanes(Pane... p) {
        panes = p;
        changed();
    }

    /** The colours or the clearness changed: drawn anew with the next frame. */
    void changed() {
        stale = true;
        scene.invalidate();
    }

    private void follow() {
        int w = scene.getWidth(), h = scene.getHeight();
        if (w == 0 || h == 0) return;
        Arrays.fill(nextPlaces, 0f);
        Arrays.fill(nextLooks, 0f);
        scene.getLocationInWindow(from);
        int n = 0;
        for (Pane p : panes) {
            float shown = shown(p.view);
            if (shown <= 0f || n == PANES) continue;
            p.view.getLocationInWindow(at);
            float hw = p.view.getWidth() * p.view.getScaleX() / 2f, hh = p.view.getHeight() * p.view.getScaleY() / 2f;
            if (hw <= 0 || hh <= 0) continue;
            nextPlaces[n * 4] = at[0] - from[0] + hw;
            nextPlaces[n * 4 + 1] = at[1] - from[1] + hh;
            nextPlaces[n * 4 + 2] = hw;
            nextPlaces[n * 4 + 3] = hh;
            nextLooks[n * 3] = Math.min(p.radius, Math.min(hw, hh));
            nextLooks[n * 3 + 1] = shown;
            nextLooks[n * 3 + 2] = p.bends;
            n++;
        }
        if (!stale && Arrays.equals(nextPlaces, places) && Arrays.equals(nextLooks, looks)) return;
        stale = false;
        float[] t = places;
        places = nextPlaces;
        nextPlaces = t;
        t = looks;
        looks = nextLooks;
        nextLooks = t;
        shader.setFloatUniform("size", w, h);
        shader.setFloatUniform("u", u);
        shader.setFloatUniform("place", places);
        shader.setFloatUniform("look", looks);
        shader.setFloatUniform("tint", 1f - clear(prefs, day) / 100f);
        if (day) shader.setFloatUniform("ground", 1f, 1f, 1f);
        else shader.setFloatUniform("ground", 0x0B / 255f, 0x1A / 255f, 0x30 / 255f);
        shader.setFloatUniform("day", day ? 1f : 0f);
        scene.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "map"));
    }

    /** How much of a view shows, with what it stands in: 0 when it is hidden, 1 when it is whole. */
    private static float shown(View v) {
        float a = 1f;
        while (true) {
            if (v.getVisibility() != View.VISIBLE) return 0f;
            a *= v.getAlpha();
            ViewParent up = v.getParent();
            if (up instanceof View) v = (View) up;
            else return up == null ? 0f : a;
        }
    }
}
