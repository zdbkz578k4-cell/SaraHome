package com.example.duohome;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

/**
 * 4.8.6-car: «لوحة الرحلة». The speed now in a large ring, and for the current trip, today or this month: the
 * distance, the driving time, the average and top speeds, the stops and when it started. The look follows the
 * backdrop like every menu ({@link MenuStyle}); the figures come from {@link TripService}.
 */
final class TripBoardPage implements TripService.Listener {
    private static final int[] LIMITS = {0, 100, 120, 140};

    private final CarHome tv;
    private final AlertDialog dialog;
    private final SpeedRing ring;
    private final TextView ringNote;
    private final TextView[] values = new TextView[6];
    private final TextView[] tabs = new TextView[3];
    private final TextView alertPill;
    private int period; // 0 trip, 1 today, 2 month

    static void open(CarHome tv) {
        TripService.start(tv.home); // the live speed, and the figures if a drive starts while it is open
        new TripBoardPage(tv);
    }

    private TripBoardPage(CarHome tv) {
        this.tv = tv;
        Context c = tv.home;
        MenuStyle.refresh(c);
        if (tv.home.tvDialog != null && tv.home.tvDialog.isShowing()) {
            try { tv.home.tvDialog.dismiss(); } catch (Exception ignored) { }
        }
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(tv.dpx(26), tv.dpx(20), tv.dpx(26), tv.dpx(18));
        root.setBackground(panel());

        // The head: the title, and the three periods.
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = tv.dtext(L10n.t("لوحة الرحلة"), MenuStyle.TITLE + 2, MenuStyle.c(0xFFFFD27A), 700);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        String[] names = {L10n.t("الرحلة الحالية"), L10n.t("اليوم"), L10n.t("الشهر")};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = tv.dtext(names[i], MenuStyle.SMALL, MenuStyle.c(0xFFF5F7FF), 700);
            t.setGravity(Gravity.CENTER);
            t.setPadding(tv.dpx(14), tv.dpx(6), tv.dpx(14), tv.dpx(6));
            t.setMinHeight(tv.dpx(40));
            t.setOnClickListener(v -> {
                CarUi.squash(v);
                period = idx;
                update();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginStart(tv.dpx(8));
            head.addView(t, lp);
            tabs[i] = t;
        }
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // The body: the ring at the start, the six figures beside it.
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setBaselineAligned(false);
        LinearLayout ringBox = new LinearLayout(c);
        ringBox.setOrientation(LinearLayout.VERTICAL);
        ringBox.setGravity(Gravity.CENTER);
        ringBox.setBackground(cell());
        ring = new SpeedRing(c);
        ringBox.addView(ring, new LinearLayout.LayoutParams(tv.dpx(230), tv.dpx(230)));
        ringNote = tv.dtext("", MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 700);
        ringNote.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rnLp = new LinearLayout.LayoutParams(-1, -2);
        rnLp.topMargin = tv.dpx(8);
        ringBox.addView(ringNote, rnLp);
        body.addView(ringBox, new LinearLayout.LayoutParams(0, -1, 1.05f));

        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        String[] labels = {L10n.t("المسافة"), L10n.t("مدة القيادة"), L10n.t("متوسط السرعة"), L10n.t("أعلى سرعة"),
                L10n.t("الوقفات"), L10n.t("بدأت")};
        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int k = 0; k < 2; k++) {
                int i = r * 2 + k;
                LinearLayout box = new LinearLayout(c);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                box.setPadding(tv.dpx(16), tv.dpx(10), tv.dpx(16), tv.dpx(10));
                box.setBackground(cell());
                TextView l = tv.dtext(labels[i], MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 600);
                box.addView(l, new LinearLayout.LayoutParams(-1, -2));
                TextView v = tv.dtext("—", 24f, MenuStyle.c(0xFFF5F7FF), 700);
                v.setSingleLine(true);
                v.setTypeface(Fonts.of(700)); // the figures in the home's own font: clear numerals at a glance
                box.addView(v, new LinearLayout.LayoutParams(-1, -2));
                values[i] = v;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (k == 1) lp.setMarginStart(tv.dpx(10));
                row.addView(box, lp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, 0, 1f);
            if (r > 0) rlp.topMargin = tv.dpx(10);
            grid.addView(row, rlp);
        }
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(0, -1, 1f);
        gLp.setMarginStart(tv.dpx(14));
        body.addView(grid, gLp);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, tv.dpx(330));
        bLp.topMargin = tv.dpx(16);
        root.addView(body, bLp);

        // The foot: the speed alert (tap to change), and close.
        LinearLayout foot = new LinearLayout(c);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        alertPill = tv.dtext("", MenuStyle.SMALL, MenuStyle.c(0xFFF5F7FF), 700);
        alertPill.setGravity(Gravity.CENTER);
        alertPill.setPadding(tv.dpx(16), tv.dpx(8), tv.dpx(16), tv.dpx(8));
        alertPill.setMinHeight(tv.dpx(48));
        alertPill.setBackground(MenuStyle.dark() ? pill(0x14FFFFFF) : pill(MenuStyle.c(0x14FFFFFF)));
        alertPill.setOnClickListener(v -> {
            CarUi.squash(v);
            int now = tv.home.prefs.getInt(TripService.PREF_SPEED_ALERT, 0);
            int next = LIMITS[0];
            for (int i = 0; i < LIMITS.length; i++) {
                if (LIMITS[i] == now) next = LIMITS[(i + 1) % LIMITS.length];
            }
            tv.home.prefs.edit().putInt(TripService.PREF_SPEED_ALERT, next).apply();
            update();
        });
        foot.addView(alertPill, new LinearLayout.LayoutParams(-2, -2));
        View gap = new View(c);
        foot.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView close = tv.dtext(L10n.t("إغلاق"), MenuStyle.ROW, MenuStyle.c(0xFF141008), 700);
        close.setGravity(Gravity.CENTER);
        close.setPadding(tv.dpx(28), tv.dpx(10), tv.dpx(28), tv.dpx(10));
        close.setMinHeight(tv.dpx(50));
        close.setBackground(pill(MenuStyle.dark() ? 0xFFFFD27A : MenuStyle.DAY_ANCHOR));
        if (!MenuStyle.dark()) close.setTextColor(0xFFFFFFFF);
        foot.addView(close, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, -2);
        fLp.topMargin = tv.dpx(16);
        root.addView(foot, fLp);

        dialog = new AlertDialog.Builder(c).setView(root).create();
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> TripService.unlisten(this));
        TripService.listen(this);
        tv.home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = Math.min(tv.dpx(1100), Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.92f));
            dialog.getWindow().setLayout(w, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        update();
    }

    @Override
    public void tripChanged() {
        if (dialog.isShowing()) update();
    }

    private void update() {
        TripStats s = TripService.stats(tv.home);
        TripStats.Period p = period == 0 ? s.trip : period == 1 ? s.day : s.month;
        boolean live = TripService.running();
        float kmh = live ? s.nowKmh : 0f;
        boolean over = TripService.overLimit(tv.home.prefs, kmh);
        ring.set(kmh, over);
        ringNote.setText(!live ? L10n.t("السيارة واقفة") : over ? L10n.t("أعلى من تنبيه السرعة") : L10n.t("السرعة الآن"));
        ringNote.setTextColor(over ? 0xFFE5484D : MenuStyle.c(0xFFB0BDD6));

        values[0].setText(L10n.local(String.format(Locale.US, "%.1f", p.km)) + " " + L10n.t("كم"));
        values[1].setText(hours(p.movingMs));
        int avg = Math.round(p.averageKmh());
        values[2].setText(avg > 0 ? L10n.local(String.valueOf(avg)) + " " + L10n.t("كم/س") : "—");
        values[3].setText(p.maxKmh > 0 ? L10n.local(String.valueOf(Math.round(p.maxKmh))) + " " + L10n.t("كم/س") : "—");
        // «وقفتان، 25 د»: words between the two numbers, so the bidi order cannot swap them («25 · 2 د» in r31).
        values[4].setText(p.stops == 0 ? L10n.t("لا وقفات")
                : stops(p.stops) + L10n.t("، ") + L10n.local(String.valueOf(p.stoppedMs / 60_000L)) + " " + L10n.t("د"));
        values[5].setText(p.startedAt > 0 && p.km > 0.01 ? clock(p.startedAt, period == 2) : "—");

        for (int i = 0; i < 3; i++) {
            boolean on = i == period;
            tabs[i].setTextColor(on ? (MenuStyle.dark() ? 0xFF141008 : 0xFFFFFFFF) : MenuStyle.c(0xFFF5F7FF));
            tabs[i].setBackground(on ? pill(MenuStyle.dark() ? 0xFFFFD27A : MenuStyle.DAY_ANCHOR) : pill(MenuStyle.c(0x10FFFFFF)));
        }
        int limit = tv.home.prefs.getInt(TripService.PREF_SPEED_ALERT, 0);
        alertPill.setText(limit == 0 ? L10n.t("تنبيه السرعة: معطّل")
                : L10n.t("تنبيه السرعة عند ") + L10n.local(String.valueOf(limit)) + " " + L10n.t("كم/س"));
    }

    private static String stops(int n) {
        if (n == 1) return L10n.t("وقفة");
        if (n == 2) return L10n.t("وقفتان");
        return L10n.local(String.valueOf(n)) + " " + (n <= 10 ? L10n.t("وقفات") : L10n.t("وقفة"));
    }

        private static String hours(long ms) {
        long m = ms / 60_000L;
        if (m < 60) return L10n.local(String.valueOf(m)) + " " + L10n.t("د");
        return L10n.local(String.format(Locale.US, "%d:%02d", m / 60, m % 60)) + " " + L10n.t("س");
    }

    /** «9:42 م» today, or the day of the month first for the month's view. */
    private static String clock(long at, boolean withDay) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(at);
        int h = c.get(Calendar.HOUR);
        if (h == 0) h = 12;
        String t = String.format(Locale.US, "%d:%02d", h, c.get(Calendar.MINUTE)) + " "
                + (c.get(Calendar.AM_PM) == Calendar.AM ? L10n.t("ص") : L10n.t("م"));
        if (withDay) t = c.get(Calendar.DAY_OF_MONTH) + "/" + (c.get(Calendar.MONTH) + 1);
        return L10n.local(t);
    }

    private GradientDrawable panel() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(MenuStyle.c(0xF5101829));
        g.setCornerRadius(tv.dpx(MenuStyle.PANEL_RADIUS));
        g.setStroke(Math.max(2, tv.dpx(1.5f)), MenuStyle.c(0x55FFD27A));
        return g;
    }

    private GradientDrawable cell() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(MenuStyle.c(0x10FFFFFF));
        g.setCornerRadius(tv.dpx(MenuStyle.ROW_RADIUS + 2));
        g.setStroke(Math.max(1, tv.dpx(1)), MenuStyle.c(0x14FFFFFF));
        return g;
    }

    private GradientDrawable pill(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(tv.dpx(999));
        return g;
    }

    /** The speed in a ring: a three-quarter arc up to 180 km/h, gold (bronze by day), red over the alert. */
    private final class SpeedRing extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint unit = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float kmh;
        private boolean over;

        SpeedRing(Context c) {
            super(c);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeCap(Paint.Cap.ROUND);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
            big.setTextAlign(Paint.Align.CENTER);
            big.setTypeface(Fonts.of(700));
            unit.setTextAlign(Paint.Align.CENTER);
            unit.setTypeface(MenuStyle.font(c, 400));
            setContentDescription(L10n.t("السرعة الآن"));
        }

        void set(float v, boolean isOver) {
            kmh = Math.max(0f, v);
            over = isOver;
            setContentDescription(L10n.t("السرعة الآن") + " " + Math.round(kmh));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float stroke = Math.min(w, h) * 0.075f;
            float r = Math.min(w, h) / 2f - stroke;
            box.set(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r);
            track.setStrokeWidth(stroke);
            arc.setStrokeWidth(stroke);
            track.setColor(MenuStyle.c(0x1AFFFFFF));
            arc.setColor(over ? 0xFFE5484D : MenuStyle.dark() ? 0xFFFFD27A : MenuStyle.DAY_BRONZE);
            canvas.drawArc(box, 135f, 270f, false, track);
            float sweep = Math.min(1f, kmh / 180f) * 270f;
            if (sweep > 0.5f) canvas.drawArc(box, 135f, sweep, false, arc);
            big.setColor(MenuStyle.dark() ? 0xFFFFFFFF : MenuStyle.DAY_INK);
            big.setTextSize(r * 0.78f);
            unit.setColor(MenuStyle.c(0xFFB0BDD6));
            unit.setTextSize(r * 0.2f);
            String n = L10n.local(String.valueOf(Math.round(kmh)));
            canvas.drawText(n, w / 2f, h / 2f + r * 0.22f, big);
            canvas.drawText(L10n.t("كم/س"), w / 2f, h / 2f + r * 0.58f, unit);
        }
    }
}
