package com.example.duohome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 4.8.5-car: a tab bar after Apple's Liquid Glass, as the Glisse library draws it on the web (TabBar with icons):
 * a glass capsule; under the selected tab a well a shade darker than the bar; pressed, the selection lifts into a
 * lens larger than its slot (24 x 16 units, as Glisse's --lg-lens-grow) with a lit rim and a soft shadow, follows the
 * finger, and settles on the new tab with a spring. The selected tab's icon and word take the accent colour.
 *
 * <p>Each tab is its own focusable view (the remote's arrows and OK reach it as before); the bar only draws the
 * well and the lens behind and over them. Nothing animates unless a tab is touched or chosen.
 */
final class GlassTabBar extends LinearLayout {

    interface OnTab {
        void tab(int index);
    }

    static final int ICON_HOME = 0, ICON_SEARCH = 1, ICON_LIBRARY = 2;

    private final List<LinearLayout> tabs = new ArrayList<>();
    private final List<ImageView> icons = new ArrayList<>();
    private final List<TextView> words = new ArrayList<>();
    private final List<Integer> kinds = new ArrayList<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int growX, growY, inset;
    private float pos;          // the selection's place, in tabs (animated)
    private float lift;         // 0 at rest, 1 lifted into the lens
    private int selected;
    private ValueAnimator slide, raise;
    private int ink = 0xFF1C1B18, accent = 0xFF8A5A2E, well = 0x14000000, lens = 0x33FFFFFF;
    private boolean dark;
    private OnTab onTab;

    GlassTabBar(Context context, int growX, int growY, int inset) {
        super(context);
        this.growX = growX;
        this.growY = growY;
        this.inset = inset;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        setPadding(inset, inset, inset, inset);
        rim.setStyle(Paint.Style.STROKE);
    }

    void setOnTab(OnTab onTab) {
        this.onTab = onTab;
    }

    /** One tab: its icon kind, word, and size. Returns the tab's view (focusable, clickable). */
    View addTab(int kind, String word, int width, int height, int iconPx, float textPx, android.graphics.Typeface face) {
        final int index = tabs.size();
        LinearLayout t = new LinearLayout(getContext());
        t.setOrientation(VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        t.setContentDescription(word);
        ImageView icon = new ImageView(getContext());
        t.addView(icon, new LayoutParams(iconPx, iconPx));
        TextView w = new TextView(getContext());
        w.setText(word);
        w.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, textPx);
        w.setTypeface(face);
        w.setSingleLine(true);
        w.setGravity(Gravity.CENTER);
        w.setIncludeFontPadding(false);
        LayoutParams wl = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        wl.topMargin = Math.round(textPx * 0.12f);
        t.addView(w, wl);
        t.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) liftTo(1f);
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) liftTo(0f);
            return false;
        });
        t.setOnClickListener(v -> {
            select(index, true);
            if (onTab != null) onTab.tab(index);
        });
        addView(t, new LayoutParams(width, height));
        tabs.add(t);
        icons.add(icon);
        words.add(w);
        kinds.add(kind);
        paintTabs();
        return t;
    }

    List<? extends View> tabViews() {
        return tabs;
    }

    /** Colours for a dark or a light bar; accent is the selected tab's. */
    void setColors(boolean dark, int ink, int accent) {
        this.dark = dark;
        this.ink = ink;
        this.accent = accent;
        // iOS's selection: darker than the bar in either theme.
        this.well = dark ? 0x40000000 : 0x17000000;
        this.lens = dark ? 0x2EFFFFFF : 0x8CFFFFFF;
        paintTabs();
        invalidate();
    }

    int selected() {
        return selected;
    }

    void select(int index, boolean animate) {
        if (index < 0 || index >= tabs.size()) return;
        selected = index;
        paintTabs();
        if (slide != null) slide.cancel();
        if (!animate || SaraMotion.level() == SaraMotion.OFF) {
            pos = index;
            invalidate();
            return;
        }
        slide = ValueAnimator.ofFloat(pos, index);
        // A spring that just overshoots, as the lens settles on iOS.
        SaraMotion.Spring spring = new SaraMotion.Spring(0.78f, 380f);
        slide.setInterpolator(spring);
        slide.setDuration(spring.durationMs);
        slide.addUpdateListener(a -> {
            pos = (float) a.getAnimatedValue();
            invalidate();
        });
        slide.start();
    }

    private void liftTo(float target) {
        if (SaraMotion.level() == SaraMotion.OFF || SaraMotion.driving()) {
            lift = 0f;
            invalidate();
            return;
        }
        if (raise != null) raise.cancel();
        raise = ValueAnimator.ofFloat(lift, target);
        raise.setDuration(target > lift ? 140 : 220);
        raise.addUpdateListener(a -> {
            lift = (float) a.getAnimatedValue();
            invalidate();
        });
        raise.start();
    }

    private void paintTabs() {
        for (int i = 0; i < tabs.size(); i++) {
            int c = i == selected ? accent : ink;
            icons.get(i).setImageDrawable(new Icon(kinds.get(i), c));
            words.get(i).setTextColor(c);
            tabs.get(i).setSelected(i == selected);
        }
    }

    /** The slot of tab position {@code p} (fractional while sliding), in this view's coordinates. */
    private void slot(float p, RectF out) {
        if (tabs.isEmpty()) return;
        int i = Math.max(0, Math.min(tabs.size() - 1, (int) Math.floor(p)));
        int j = Math.min(tabs.size() - 1, i + 1);
        float f = p - i;
        View a = tabs.get(i), b = tabs.get(j);
        float left = a.getLeft() + (b.getLeft() - a.getLeft()) * f;
        float right = a.getRight() + (b.getRight() - a.getRight()) * f;
        out.set(left, a.getTop(), right, a.getBottom());
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (!tabs.isEmpty()) {
            slot(pos, r);
            float radius = r.height() / 2f;
            // The well under the selected tab, giving way to the lens as it lifts.
            fill.setShader(null);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(well);
            fill.setAlpha(Math.round(((well >>> 24) & 0xFF) * (1f - lift)));
            canvas.drawRoundRect(r, radius, radius, fill);
        }
        super.dispatchDraw(canvas);
        if (!tabs.isEmpty() && lift > 0.01f) {
            slot(pos, r);
            r.inset(-growX / 2f * lift, -growY / 2f * lift);
            float radius = r.height() / 2f;
            fill.setShader(null);
            fill.setColor(dark ? 0x59000000 : 0x40564940);
            fill.setAlpha(Math.round(0x40 * lift));
            canvas.drawRoundRect(r.left, r.top + 4 * lift, r.right, r.bottom + 6 * lift, radius, radius, fill);
            fill.setColor(lens);
            fill.setAlpha(Math.round(((lens >>> 24) & 0xFF) * lift));
            canvas.drawRoundRect(r, radius, radius, fill);
            // The rim: lit along the top and bottom edges, as the glass catches the light.
            rim.setStrokeWidth(Math.max(1.5f, r.height() * 0.025f));
            rim.setShader(new LinearGradient(0, r.top, 0, r.bottom,
                    new int[]{0xE6FFFFFF, 0x33FFFFFF, 0x33FFFFFF, 0xB3FFFFFF}, new float[]{0f, 0.35f, 0.65f, 1f},
                    Shader.TileMode.CLAMP));
            rim.setAlpha(Math.round(255 * lift));
            canvas.drawRoundRect(r, radius, radius, rim);
            rim.setShader(null);
        }
    }

    /** The three icons of the bar, from the 24-unit outlines given (stroke 2, round caps and joins). */
    static final class Icon extends Drawable {
        private final int kind;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Icon(int kind, int color) {
            this.kind = kind;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height()) / 24f;
            c.save();
            c.translate(b.left + (b.width() - 24 * s) / 2f, b.top + (b.height() - 24 * s) / 2f);
            c.scale(s, s);
            p.setStrokeWidth(2f);
            path.reset();
            if (kind == ICON_HOME) {
                // M4 11 12 4l8 7v8a1 1 0 0 1-1 1h-4v-6H9v6H5a1 1 0 0 1-1-1z
                path.moveTo(4, 11);
                path.lineTo(12, 4);
                path.lineTo(20, 11);
                path.lineTo(20, 19);
                path.quadTo(20, 20, 19, 20);
                path.lineTo(15, 20);
                path.lineTo(15, 14);
                path.lineTo(9, 14);
                path.lineTo(9, 20);
                path.lineTo(5, 20);
                path.quadTo(4, 20, 4, 19);
                path.close();
                c.drawPath(path, p);
            } else if (kind == ICON_SEARCH) {
                // M11 18a7 7 0 1 1 0-14 7 7 0 0 1 0 14zm5-2 4 4
                c.drawCircle(11, 11, 7, p);
                c.drawLine(16, 16, 20, 20, p);
            } else {
                // m12 3 9 5-9 5-9-5zM3 12l9 5 9-5M3 16l9 5 9-5
                path.moveTo(12, 3);
                path.lineTo(21, 8);
                path.lineTo(12, 13);
                path.lineTo(3, 8);
                path.close();
                path.moveTo(3, 12);
                path.lineTo(12, 17);
                path.lineTo(21, 12);
                path.moveTo(3, 16);
                path.lineTo(12, 21);
                path.lineTo(21, 16);
                c.drawPath(path, p);
            }
            c.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            p.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            p.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
