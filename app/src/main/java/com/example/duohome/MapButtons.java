package com.example.duohome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 5.7.0-car: what stands on the map, as in the approved mockups: the compass, «مكاني» and (5.9.0) «إلى أين؟» and the speed. */
final class MapButtons {

    private MapButtons() {
    }

    /** A round button of the map: white by day, deep blue by night (or the home's glass), with its drawing inside. */
    static final class Round extends FrameLayout {
        private final Mark mark;
        private final float u;
        private boolean glass;

        Round(Context context, boolean compass, float unit, String name, Runnable click) {
            super(context);
            u = unit;
            mark = compass ? new Compass(context) : new Locate(context);
            addView(mark, new FrameLayout.LayoutParams(-1, -1));
            setClickable(true);
            setContentDescription(name);
            setOnClickListener(v -> {
                CarUi.squash(v);
                click.run();
            });
        }

        void setGlass(boolean on) {
            glass = on;
            setDay(mark.day);
        }

        void setDay(boolean day) {
            mark.day = day;
            mark.invalidate();
            ground(this, glass, day, u);
        }

        /** The compass's needle points to the north: the map's bearing turned back. */
        void setBearing(float degrees) {
            if (mark.getRotation() != -degrees) mark.setRotation(-degrees);
        }
    }

    /** The ground of a button of the map; none on glass, which the map draws under it with a shadow of its own. */
    private static void ground(View v, boolean glass, boolean day, float u) {
        v.setElevation(glass ? 0 : 6 * u);
        if (glass) {
            v.setBackground(null);
            return;
        }
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(999 * u);
        g.setColor(day ? 0xFFFFFFFF : 0xFF14243D);
        if (!day) g.setStroke(Math.max(1, Math.round(1.5f * u)), 0x22FFFFFF);
        v.setBackground(g);
    }

    /** «إلى أين؟»: a place is looked for by its name (the approved mockup). */
    static final class Where extends LinearLayout {
        private final ImageView icon;
        private final TextView words;
        private final float u;
        private boolean glass, day = true;

        Where(Context context, float unit, Runnable click) {
            super(context);
            u = unit;
            setGravity(Gravity.CENTER_VERTICAL);
            setPaddingRelative(Math.round(20 * u), 0, Math.round(24 * u), 0);
            icon = new ImageView(context);
            icon.setScaleType(ImageView.ScaleType.CENTER);
            addView(icon, new LayoutParams(Math.round(30 * u), Math.round(30 * u)));
            words = new TextView(context);
            words.setText(L10n.t("إلى أين؟"));
            words.setTextSize(TypedValue.COMPLEX_UNIT_PX, 23 * u);
            words.setTypeface(Fonts.of(700));
            words.setIncludeFontPadding(false);
            words.setSingleLine(true);
            LayoutParams l = new LayoutParams(-2, -2);
            l.setMarginStart(Math.round(12 * u));
            addView(words, l);
            setClickable(true);
            setContentDescription(L10n.t("إلى أين؟"));
            setOnClickListener(v -> {
                CarUi.squash(v);
                click.run();
            });
        }

        void setGlass(boolean on) {
            glass = on;
            setDay(day);
        }

        void setDay(boolean d) {
            day = d;
            icon.setImageDrawable(new DeckIcon(getContext(), DeckIcon.SEARCH, d ? 0xFF2563EB : 0xFF7DD3FC, Math.round(30 * u)));
            words.setTextColor(d ? 0xFF0F172A : 0xFFFFFFFF);
            ground(this, glass, d, u);
        }
    }

    /** The car's speed beside it while it is guided (the approved mockup «رقم السرعة الصغير»). */
    static final class Speed extends LinearLayout {
        static final int SIZE = 108;
        private final TextView number, unit;
        private final float u;
        private boolean glass, day = true;
        private int shown = -1;

        Speed(Context context, float unit) {
            super(context);
            u = unit;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            number = words(44, true);
            addView(number, new LayoutParams(-2, -2));
            this.unit = words(15, false);
            this.unit.setText(NavStrip.unit("كم/س", "km/h"));
            LayoutParams l = new LayoutParams(-2, -2);
            l.topMargin = Math.round(3 * u);
            addView(this.unit, l);
        }

        private TextView words(float size, boolean bold) {
            TextView t = new TextView(getContext());
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
            t.setTypeface(Fonts.of(bold ? 700 : 400));
            t.setIncludeFontPadding(false);
            t.setSingleLine(true);
            return t;
        }

        void show(double kmh) {
            int n = kmh < 2 ? 0 : (int) Math.round(kmh); // a GPS that stands still says a little more than nothing
            if (n == shown) return;
            shown = n;
            number.setText(String.valueOf(n));
        }

        void setGlass(boolean on) {
            glass = on;
            setDay(day);
        }

        void setDay(boolean d) {
            day = d;
            number.setTextColor(d ? 0xFF0F172A : 0xFFFFFFFF);
            unit.setTextColor(d ? 0xFF334155 : 0xFFCBD5E1);
            ground(this, glass, d, u);
        }
    }

    private abstract static class Mark extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        boolean day = true;

        Mark(Context context) {
            super(context);
        }
    }

    private static final class Compass extends Mark {
        Compass(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas c) {
            // The drawing's own units: a circle of 119 across, so its marks stay clear of the button's edge.
            float s = Math.min(getWidth(), getHeight()) / 119f;
            c.translate(getWidth() / 2f, getHeight() / 2f);
            c.scale(s, s);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(day ? 0xFF94A3B8 : 0xFF7F93B0);
            for (int i = 0; i < 12; i++) {
                boolean quarter = i % 3 == 0;
                p.setStrokeWidth(quarter ? 3 : 2);
                c.save();
                c.rotate(i * 30);
                c.drawLine(0, -49, 0, quarter ? -42 : -45, p);
                c.restore();
            }
            p.setStyle(Paint.Style.FILL);
            half(c, -39, 15, 0xFFEF4444);
            half(c, -39, -15, 0xFFDC2626);
            half(c, 39, 15, day ? 0xFFCBD5E1 : 0xFFE2E8F0);
            half(c, 39, -15, day ? 0xFF94A3B8 : 0xFFB6C2D2);
            p.setColor(day ? 0xFFFFFFFF : 0xFF14243D);
            c.drawCircle(0, 0, 4, p);
        }

        private void half(Canvas c, float tip, float side, int color) {
            path.rewind();
            path.moveTo(0, tip);
            path.lineTo(side, 0);
            path.lineTo(0, 0);
            path.close();
            p.setColor(color);
            c.drawPath(path, p);
        }
    }

    private static final class Locate extends Mark {
        Locate(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()) / 48f;
            c.translate(getWidth() / 2f, getHeight() / 2f);
            c.scale(s, s);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF3B82F6);
            c.drawCircle(0, 0, 4, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(day ? 0xFF334155 : 0xFFCBD5E1);
            c.drawCircle(0, 0, 7.5f, p);
            c.drawLine(0, -10.5f, 0, -7.5f, p);
            c.drawLine(0, 7.5f, 0, 10.5f, p);
            c.drawLine(-10.5f, 0, -7.5f, 0, p);
            c.drawLine(7.5f, 0, 10.5f, 0, p);
        }
    }
}
