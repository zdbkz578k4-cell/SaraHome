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
import java.util.Locale;

/**
 * 4.9.0-car: «تقرير الأسبوع». A calm-driving score out of 100 (sudden braking per 100 km and minutes above the
 * speed alert take from it) beside this week's distance, driving time, sudden braking, time above the alert, the
 * longest trip and the average speed, and how the score compares with last week. From the trip board's figures
 * ({@link TripStats}); sudden braking is judged from the GPS, so it is an estimate.
 */
final class WeekPage {
    private WeekPage() {
    }

    static void open(CarHome tv) {
        Context c = tv.home;
        TripStats s = TripService.stats(c);
        TripStats.Period week = new TripStats.Period();
        TripStats.Period last = new TripStats.Period();
        String nowKey = TripService.weekKey(System.currentTimeMillis());
        if (nowKey.equals(s.weekKey)) {
            week.copy(s.week);
            last.copy(s.lastWeek);
        } else if (!s.weekKey.isEmpty()) {
            last.copy(s.week); // the stored week is over: it is last week now
        }

        MenuStyle.refresh(c);
        if (tv.home.tvDialog != null && tv.home.tvDialog.isShowing()) {
            try { tv.home.tvDialog.dismiss(); } catch (Exception ignored) { }
        }
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(tv.dpx(26), tv.dpx(20), tv.dpx(26), tv.dpx(18));
        root.setBackground(box(tv, MenuStyle.c(0xF5101829), MenuStyle.PANEL_RADIUS, MenuStyle.c(0x55FFD27A), 1.5f));
        root.addView(tv.dtext(L10n.t("تقرير الأسبوع"), MenuStyle.TITLE + 2, MenuStyle.c(0xFFF5F7FF), 700));

        LinearLayout body = new LinearLayout(c);
        body.setBaselineAligned(false);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        left.setBackground(box(tv, MenuStyle.c(0x10FFFFFF), MenuStyle.ROW_RADIUS + 2, MenuStyle.c(0x14FFFFFF), 1));
        int score = week.score();
        left.addView(tv.dtext(L10n.t("قيادة هادئة"), MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 700));
        Ring ring = new Ring(c, tv, score);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(tv.dpx(200), tv.dpx(200));
        rLp.topMargin = tv.dpx(10);
        left.addView(ring, rLp);
        int before = last.score();
        String cmp;
        if (score < 0) cmp = L10n.t("لم تُسجَّل قيادة هذا الأسبوع بعد");
        else if (before < 0) cmp = L10n.t("أول أسبوع يُقاس");
        else if (score > before) cmp = L10n.t("أفضل من الأسبوع الماضي بـ") + " " + L10n.local(String.valueOf(score - before));
        else if (score < before) cmp = L10n.t("أقل من الأسبوع الماضي بـ") + " " + L10n.local(String.valueOf(before - score));
        else cmp = L10n.t("مثل الأسبوع الماضي");
        TextView cmpView = tv.dtext(cmp, MenuStyle.SMALL, MenuStyle.c(0xFFFFD27A), 700);
        cmpView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.topMargin = tv.dpx(10);
        left.addView(cmpView, cLp);
        body.addView(left, new LinearLayout.LayoutParams(0, -1, 0.8f));

        String[][] tiles = {
                {L10n.t("المسافة"), L10n.local(String.format(Locale.US, "%.0f", week.km)) + " " + L10n.t("كم")},
                {L10n.t("مدة القيادة"), duration(week.movingMs)},
                {L10n.t("فرملة مفاجئة"), week.brakes == 0 ? L10n.t("لا شيء") : L10n.local(String.valueOf(week.brakes)) + " " + L10n.t("مرة")},
                {L10n.t("فوق تنبيه السرعة"), tv.home.prefs.getInt(TripService.PREF_SPEED_ALERT, 0) == 0 ? L10n.t("التنبيه معطّل") : duration(week.overMs)},
                {L10n.t("أطول رحلة"), L10n.local(String.format(Locale.US, "%.0f", week.longestKm)) + " " + L10n.t("كم")},
                {L10n.t("متوسط السرعة"), L10n.local(String.valueOf(Math.round(week.averageKmh()))) + " " + L10n.t("كم/س")}};
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        for (int r = 0; r < 3; r++) {
            LinearLayout row = new LinearLayout(c);
            for (int k = 0; k < 2; k++) {
                String[] t = tiles[r * 2 + k];
                LinearLayout cell = new LinearLayout(c);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                cell.setPadding(tv.dpx(16), tv.dpx(10), tv.dpx(16), tv.dpx(10));
                cell.setBackground(box(tv, MenuStyle.c(0x10FFFFFF), MenuStyle.ROW_RADIUS + 2, MenuStyle.c(0x14FFFFFF), 1));
                cell.addView(tv.dtext(t[0], MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 600));
                TextView v = tv.dtext(t[1], 24f, MenuStyle.c(0xFFF5F7FF), 700);
                v.setTypeface(Fonts.of(700));
                v.setSingleLine(true);
                cell.addView(v);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (k == 1) lp.setMarginStart(tv.dpx(10));
                row.addView(cell, lp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, 0, 1f);
            if (r > 0) rlp.topMargin = tv.dpx(10);
            grid.addView(row, rlp);
        }
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(0, -1, 1.4f);
        gLp.setMarginStart(tv.dpx(14));
        body.addView(grid, gLp);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, tv.dpx(330));
        bLp.topMargin = tv.dpx(16);
        root.addView(body, bLp);

        LinearLayout foot = new LinearLayout(c);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView note = tv.dtext(L10n.t("الفرملة المفاجئة تُقدَّر من GPS، فهي تقريبية"), MenuStyle.SMALL - 1, MenuStyle.c(0xFF8F98AA), 600);
        foot.addView(note, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView close = tv.dtext(L10n.t("إغلاق"), MenuStyle.ROW, MenuStyle.dark() ? 0xFF141008 : 0xFFFFFFFF, 700);
        close.setGravity(Gravity.CENTER);
        close.setPadding(tv.dpx(28), tv.dpx(10), tv.dpx(28), tv.dpx(10));
        close.setMinHeight(tv.dpx(50));
        close.setBackground(box(tv, MenuStyle.dark() ? 0xFFFFD27A : MenuStyle.DAY_ANCHOR, 999, 0, 0));
        foot.addView(close, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, -2);
        fLp.topMargin = tv.dpx(14);
        root.addView(foot, fLp);

        AlertDialog dialog = new AlertDialog.Builder(c).setView(root).create();
        close.setOnClickListener(v -> dialog.dismiss());
        tv.home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = Math.min(tv.dpx(1100), Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.92f));
            dialog.getWindow().setLayout(w, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private static String duration(long ms) {
        long m = ms / 60000L;
        if (m < 60) return L10n.local(String.valueOf(m)) + " " + L10n.t("د");
        return L10n.local((m / 60) + " " + L10n.t("س") + " " + (m % 60) + " " + L10n.t("د"));
    }

    private static GradientDrawable box(CarHome tv, int fill, float radius, int stroke, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(tv.dpx(radius));
        if (stroke != 0) g.setStroke(Math.max(1, tv.dpx(strokeDp)), stroke);
        return g;
    }

    /** The score as a gold ring with the number inside. */
    private static final class Ring extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final CarHome tv;
        private final int score;

        Ring(Context c, CarHome tv, int score) {
            super(c);
            this.tv = tv;
            this.score = score;
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            float stroke = tv.dpx(16);
            r.set((getWidth() - s) / 2 + stroke / 2, (getHeight() - s) / 2 + stroke / 2,
                    (getWidth() + s) / 2 - stroke / 2, (getHeight() + s) / 2 - stroke / 2);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(MenuStyle.c(0x1AFFFFFF));
            c.drawArc(r, 0, 360, false, paint);
            if (score > 0) {
                paint.setColor(0xFFF2C46D);
                c.drawArc(r, -90, 360f * score / 100f, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Fonts.of(700));
            paint.setColor(MenuStyle.c(0xFFF5F7FF));
            paint.setTextSize(tv.dpx(56));
            String t = score < 0 ? "—" : L10n.local(String.valueOf(score));
            c.drawText(t, getWidth() / 2f, getHeight() / 2f + tv.dpx(14), paint);
            paint.setTextSize(tv.dpx(14));
            paint.setColor(MenuStyle.c(0xFFB0BDD6));
            paint.setTypeface(Fonts.of(600));
            c.drawText(L10n.t("من ١٠٠"), getWidth() / 2f, getHeight() / 2f + tv.dpx(42), paint);
        }
    }
}
