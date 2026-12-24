package com.example.duohome;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/**
 * 4.9.0-car: «الطقس في الساعات القادمة», from a touch on the weather line of the clock card: the coming hours side by
 * side (the time, the sky, the temperature, the chance of rain), the first rain or dust ahead marked in gold, and a
 * word when the heat passes 45°. The look follows the backdrop like every menu ({@link MenuStyle}).
 */
final class WeatherPage {
    private static final int HOURS = 7;
    private static final int HOT = 45;

    private WeatherPage() {
    }

    static void open(CarHome tv) {
        Context c = tv.home;
        Weather.Now w = Weather.cached(tv.home.prefs);
        if (w == null) {
            tv.openCityPicker(false);
            return;
        }
        MenuStyle.refresh(c);
        if (tv.home.tvDialog != null && tv.home.tvDialog.isShowing()) {
            try { tv.home.tvDialog.dismiss(); } catch (Exception ignored) { }
        }
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(tv.dpx(26), tv.dpx(20), tv.dpx(26), tv.dpx(18));
        root.setBackground(box(MenuStyle.c(0xF5101829), MenuStyle.PANEL_RADIUS, MenuStyle.c(0x55FFD27A), 1.5f, tv));

        long now = System.currentTimeMillis();
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        String city = Places.hereName(c, tv.home.prefs);
        TextView title = tv.dtext(L10n.t("الطقس في الساعات القادمة") + (city == null || city.isEmpty() ? "" : " · " + city),
                MenuStyle.TITLE + 2, MenuStyle.c(0xFFF5F7FF), 700);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Weather.Alert alert = Weather.alert(w, null, now);
        String warn = null;
        if (alert != null) warn = Weather.alertText(c, alert);
        else if (w.max >= HOT) warn = L10n.t("حر شديد اليوم: العظمى") + " " + L10n.local(String.valueOf(Math.round(w.max))) + "°";
        if (warn != null) {
            TextView a = tv.dtext(warn, MenuStyle.SMALL, MenuStyle.c(0xFFFFD27A), 700);
            head.addView(a, new LinearLayout.LayoutParams(-2, -2));
        }
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(c);
        row.setBaselineAligned(false);
        List<Weather.Hour> hours = w.hours;
        SimpleDateFormat hf = new SimpleDateFormat(L10n.isEnglish() ? "h a" : "h a", L10n.locale());
        int shown = 0;
        // The first cell is now; then every hour ahead.
        addCell(tv, row, L10n.t("الآن"), w.code, CarDeck.skyIsDay(tv.home.prefs), w.temp, -1, false);
        shown++;
        for (Weather.Hour h : hours) {
            if (shown >= HOURS) break;
            if (h.time <= now) continue;
            boolean marked = alert != null && h.time >= alert.from - 3600000L && h.time < alert.from + 1L;
            addCell(tv, row, L10n.local(hf.format(new Date(h.time))), h.code, h.day, h.temp, h.rain, marked);
            shown++;
        }
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, tv.dpx(190));
        rLp.topMargin = tv.dpx(18);
        root.addView(row, rLp);

        TextView foot = tv.dtext(!w.hasEnds() ? "" : L10n.local(L10n.t("العظمى") + " " + Math.round(w.max) + "° · "
                + L10n.t("الصغرى") + " " + Math.round(w.min) + "°"), MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 600);
        LinearLayout fRow = new LinearLayout(c);
        fRow.setGravity(Gravity.CENTER_VERTICAL);
        fRow.addView(foot, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView cityBtn = tv.dtext(L10n.t("تغيير المدينة"), MenuStyle.SMALL, MenuStyle.c(0xFFF5F7FF), 700);
        cityBtn.setGravity(Gravity.CENTER);
        cityBtn.setPadding(tv.dpx(18), tv.dpx(8), tv.dpx(18), tv.dpx(8));
        cityBtn.setMinHeight(tv.dpx(48));
        cityBtn.setBackground(box(MenuStyle.c(0x14FFFFFF), 999, 0, 0, tv));
        fRow.addView(cityBtn, new LinearLayout.LayoutParams(-2, -2));
        TextView close = tv.dtext(L10n.t("إغلاق"), MenuStyle.ROW, MenuStyle.c(0xFF141008), 700);
        close.setGravity(Gravity.CENTER);
        close.setPadding(tv.dpx(28), tv.dpx(10), tv.dpx(28), tv.dpx(10));
        close.setMinHeight(tv.dpx(50));
        close.setBackground(box(MenuStyle.c(0xFFFFD27A), 999, 0, 0, tv));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.setMarginStart(tv.dpx(10));
        fRow.addView(close, cLp);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, -2);
        fLp.topMargin = tv.dpx(16);
        root.addView(fRow, fLp);

        AlertDialog dialog = new AlertDialog.Builder(c).setView(root).create();
        close.setOnClickListener(v -> dialog.dismiss());
        cityBtn.setOnClickListener(v -> {
            dialog.dismiss();
            tv.openCityPicker(false);
        });
        tv.home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(tv.dpx(1100), Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.92f));
            dialog.getWindow().setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private static void addCell(CarHome tv, LinearLayout row, String time, int code, boolean day, double temp, int rain, boolean marked) {
        Context c = tv.home;
        LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setBackground(marked ? box(0x29F2C46D, MenuStyle.ROW_RADIUS + 2, 0x80F2C46D, 1, tv)
                : box(MenuStyle.c(0x10FFFFFF), MenuStyle.ROW_RADIUS + 2, MenuStyle.c(0x14FFFFFF), 1, tv));
        TextView hour = tv.dtext(time, MenuStyle.SMALL, marked ? MenuStyle.c(0xFFFFD27A) : MenuStyle.c(0xFFB0BDD6), 600);
        hour.setGravity(Gravity.CENTER); // the lines are as wide as the cell
        cell.addView(hour);
        ImageView icon = new ImageView(c);
        icon.setImageResource(icon(code, day));
        if (!MenuStyle.dark()) icon.setColorFilter(ON_LIGHT);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(tv.dpx(56), tv.dpx(56));
        iLp.topMargin = tv.dpx(4);
        cell.addView(icon, iLp);
        TextView t = tv.dtext(L10n.local(Math.round(temp) + "°"), 26f, MenuStyle.c(0xFFF5F7FF), 700);
        t.setGravity(Gravity.CENTER);
        cell.addView(t);
        TextView r = tv.dtext(rain >= 20 ? L10n.local("💧 " + rain + "٪") : CarDeck.sky(code), MenuStyle.SMALL - 2,
                MenuStyle.c(0xFFB0BDD6), 600);
        r.setSingleLine(true);
        r.setGravity(Gravity.CENTER);
        cell.addView(r);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        if (row.getChildCount() > 0) lp.setMarginStart(tv.dpx(10));
        row.addView(cell, lp);
    }

    /** For a light card: the white cloud becomes blue (what is white loses red and green), the yellow sun stays as it is. */
    static final ColorMatrixColorFilter ON_LIGHT = new ColorMatrixColorFilter(new float[]{
            1, 0, -0.38f, 0, 0,
            0, 1, -0.26f, 0, 0,
            0, 0, 0.9f, 0, 0,
            0, 0, 0, 1, 0});

    /** The sky as a Meteocons picture (Bas Milius, MIT), still: drawable-nodpi/wx_*.webp. */
    static int icon(int code, boolean day) {
        if (code == 0) return day ? R.drawable.wx_clear_day : R.drawable.wx_clear_night;
        if (code <= 2) return day ? R.drawable.wx_partly_cloudy_day : R.drawable.wx_partly_cloudy_night;
        if (code == 3) return R.drawable.wx_overcast;
        if (code == 45 || code == 48) return day ? R.drawable.wx_fog_day : R.drawable.wx_fog_night;
        if (code >= 51 && code <= 57) return day ? R.drawable.wx_partly_cloudy_day_drizzle : R.drawable.wx_partly_cloudy_night_drizzle;
        if (code >= 61 && code <= 67) return R.drawable.wx_rain;
        if (code >= 71 && code <= 77) return R.drawable.wx_snow;
        if (code >= 80 && code <= 82) return day ? R.drawable.wx_partly_cloudy_day_rain : R.drawable.wx_partly_cloudy_night_rain;
        if (code >= 95) return day ? R.drawable.wx_thunderstorms_day : R.drawable.wx_thunderstorms_night;
        return R.drawable.wx_cloudy;
    }

    private static GradientDrawable box(int fill, float radius, int stroke, float strokeDp, CarHome tv) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(tv.dpx(radius));
        if (stroke != 0) g.setStroke(Math.max(1, tv.dpx(strokeDp)), stroke);
        return g;
    }
}
