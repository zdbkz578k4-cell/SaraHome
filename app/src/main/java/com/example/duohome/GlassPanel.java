package com.example.duohome;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 5.7.0-car: «شفافية البطاقات»: a slider over the dial, opened from the settings. The home's cards turn clearer or
 * fuller under the finger. The day and the night keep a degree each; the one on the screen is the one that moves.
 */
final class GlassPanel {
    final FrameLayout view;
    private final HomeActivity home;
    private final MapGlass glass;
    private final boolean day;
    private final float u;
    private final int ink, sub;
    private final TextView value;
    private final Slider slider;
    private int clear;

    GlassPanel(HomeActivity home, MapGlass glass, boolean day, float u, float middle, Runnable close) {
        this.home = home;
        this.glass = glass;
        this.day = day;
        this.u = u;
        ink = day ? 0xFF0F172A : 0xFFFFFFFF;
        sub = day ? 0xFF475569 : 0xFFCBD5E1;
        clear = MapGlass.clear(home.prefs, day);

        view = new FrameLayout(home);
        view.setOnClickListener(v -> close.run()); // a touch beside it closes it
        LinearLayout card = new LinearLayout(home);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(26), px(22), px(26), px(22));
        card.setBackground(fill(day ? 0xFFFFFFFF : 0xFF10203A, 30));
        card.setElevation(px(16));
        card.setClickable(true);
        int height = px(252);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(px(440), height, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        cl.topMargin = Math.round(middle - height / 2f);
        view.addView(card, cl);

        LinearLayout top = new LinearLayout(home);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(L10n.t("شفافية البطاقات"), 23, ink, true));
        TextView which = text(L10n.t(day ? "لألوان النهار · ولليل درجته" : "لألوان الليل · وللنهار درجته"), 15, sub, false);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
        wl.topMargin = px(6);
        words.addView(which, wl);
        top.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        value = text("", 36, ink, true);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        top.addView(value, new LinearLayout.LayoutParams(-2, -2));
        card.addView(top, new LinearLayout.LayoutParams(-1, -2));

        slider = new Slider();
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, px(52));
        sl.topMargin = px(8);
        card.addView(slider, sl);
        LinearLayout ends = new LinearLayout(home);
        ends.addView(text(L10n.t("أوضح للقراءة"), 14, sub, false), new LinearLayout.LayoutParams(0, -2, 1f));
        ends.addView(text(L10n.t("أكثر شفافية"), 14, sub, false), new LinearLayout.LayoutParams(-2, -2));
        card.addView(ends, new LinearLayout.LayoutParams(-1, -2));

        card.addView(new View(home), new LinearLayout.LayoutParams(1, 0, 1f));
        LinearLayout buttons = new LinearLayout(home);
        buttons.addView(button(L10n.t("تم"), 0xFFFFFFFF, 0xFF2563EB, close), new LinearLayout.LayoutParams(0, px(50), 1f));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, px(50), 1f);
        bl.setMarginStart(px(10));
        buttons.addView(button(L10n.t("الدرجة الأصلية") + " " + L10n.local(MapGlass.usual(day) + "%"), ink,
                day ? 0xFFF1F5F9 : 0x1FFFFFFF, () -> {
                    set(MapGlass.usual(day));
                    keep();
                }), bl);
        card.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        set(clear);
    }

    private int px(float units) {
        return Math.round(units * u);
    }

    private GradientDrawable fill(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        return g;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setTextDirection(L10n.textDir());
        return t;
    }

    private TextView button(String name, int color, int ground, Runnable click) {
        TextView b = text(name, 17, color, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(fill(ground, 999));
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.run();
        });
        return b;
    }

    /** The degree shown, and the cards with it. */
    private void set(int c) {
        clear = Math.max(MapGlass.LEAST, Math.min(MapGlass.MOST, c));
        value.setText(L10n.local(clear + "%"));
        slider.setContentDescription(L10n.t("شفافية البطاقات") + " " + clear + "%");
        slider.invalidate();
    }

    private void keep() {
        home.prefs.edit().putInt(MapGlass.key(day), clear).apply();
        glass.changed();
    }

    /** From the start side (fuller) to the end side (clearer), as the words under it read. */
    private final class Slider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Slider() {
            super(home);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = px(14), h = Math.max(2, px(8)), y = getHeight() / 2f, x0 = r, x1 = getWidth() - r;
            float part = (clear - MapGlass.LEAST) / (float) (MapGlass.MOST - MapGlass.LEAST);
            float start = L10n.rtl() ? x1 : x0, x = L10n.rtl() ? x1 - (x1 - x0) * part : x0 + (x1 - x0) * part;
            paint.setColor(day ? 0xFFDCE4EE : 0x33FFFFFF);
            canvas.drawRoundRect(x0, y - h / 2, x1, y + h / 2, h, h, paint);
            paint.setColor(0xFF3B82F6);
            canvas.drawRoundRect(Math.min(start, x), y - h / 2, Math.max(start, x), y + h / 2, h, h, paint);
            canvas.drawCircle(x, y, r, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(x, y, r - Math.max(2, px(4)), paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_CANCEL) return true;
            if (a == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
            float r = px(14), part = (e.getX() - r) / Math.max(1f, getWidth() - 2 * r);
            if (L10n.rtl()) part = 1f - part;
            int before = clear;
            set(MapGlass.LEAST + Math.round(part * (MapGlass.MOST - MapGlass.LEAST)));
            if (clear != before) keep();
            return true;
        }
    }
}
