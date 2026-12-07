package com.example.duohome;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 4.9.0-car: «سجل الوقود» in «سيارتي». At the pump one touch records the amount paid; the odometer comes from the
 * trips ({@link Maintenance#odometerKm}). From the fills the page shows the average use (litres per 100 km, the
 * litres worked out from the price per litre chosen here), what this month cost, and the last five months as bars.
 * Kept in the launcher's settings under "fuel_" (in the backups).
 */
final class FuelPage {
    static final String PREF_LOG = "fuel_log";     // "time,amount,odoKm;..." oldest first
    static final String PREF_PRICE = "fuel_price"; // halalas per litre
    private static final int[] PRICES = {218, 233, 166};
    private static final String[] PRICE_NAMES = {"بنزين 91", "بنزين 95", "ديزل"};
    private static final int[] AMOUNTS = {50, 100, 150};

    static final class Fill {
        final long time;
        final double amount;
        final double odoKm;

        Fill(long time, double amount, double odoKm) {
            this.time = time;
            this.amount = amount;
            this.odoKm = odoKm;
        }
    }

    private final CarHome tv;
    private final SharedPreferences prefs;
    private AlertDialog dialog;
    private TextView avg, month, amountView, priceView, lastView;
    private Bars bars;
    private int amount = 100;

    static void open(CarHome tv) {
        new FuelPage(tv).show();
    }

    private FuelPage(CarHome tv) {
        this.tv = tv;
        this.prefs = tv.home.prefs;
    }

    static List<Fill> fills(SharedPreferences p) {
        List<Fill> out = new ArrayList<>();
        for (String row : p.getString(PREF_LOG, "").split(";")) {
            String[] f = row.split(",");
            if (f.length < 3) continue;
            try {
                out.add(new Fill(Long.parseLong(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2])));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private void save(List<Fill> list) {
        StringBuilder s = new StringBuilder();
        int from = Math.max(0, list.size() - 200);
        for (int i = from; i < list.size(); i++) {
            Fill f = list.get(i);
            if (s.length() > 0) s.append(';');
            s.append(f.time).append(',').append(String.format(Locale.US, "%.2f", f.amount)).append(',')
                    .append(String.format(Locale.US, "%.1f", f.odoKm));
        }
        prefs.edit().putString(PREF_LOG, s.toString()).apply();
    }

    private double pricePerLitre() {
        return prefs.getInt(PREF_PRICE, PRICES[1]) / 100.0;
    }

    /** Litres per 100 km over every fill after the first (the first one only marks where counting starts); -1 if unknown. */
    static double average(List<Fill> list, double price) {
        if (list.size() < 2 || price <= 0) return -1;
        double litres = 0;
        for (int i = 1; i < list.size(); i++) litres += list.get(i).amount / price;
        double km = list.get(list.size() - 1).odoKm - list.get(0).odoKm;
        if (km < 30) return -1;
        return litres / km * 100.0;
    }

    private void show() {
        Context c = tv.home;
        MenuStyle.refresh(c);
        if (tv.home.tvDialog != null && tv.home.tvDialog.isShowing()) {
            try { tv.home.tvDialog.dismiss(); } catch (Exception ignored) { }
        }
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(tv.dpx(26), tv.dpx(20), tv.dpx(26), tv.dpx(18));
        root.setBackground(box(MenuStyle.c(0xF5101829), MenuStyle.PANEL_RADIUS, MenuStyle.c(0x55FFD27A), 1.5f));
        root.addView(tv.dtext(L10n.t("سيارتي · سجل الوقود"), MenuStyle.TITLE + 2, MenuStyle.c(0xFFF5F7FF), 700));

        LinearLayout body = new LinearLayout(c);
        body.setBaselineAligned(false);
        // The figures and the months.
        LinearLayout stats = new LinearLayout(c);
        stats.setOrientation(LinearLayout.VERTICAL);
        stats.setPadding(tv.dpx(18), tv.dpx(14), tv.dpx(18), tv.dpx(14));
        stats.setBackground(cell());
        LinearLayout figs = new LinearLayout(c);
        avg = figure(figs, L10n.t("متوسط الاستهلاك"));
        month = figure(figs, L10n.t("هذا الشهر"));
        stats.addView(figs, new LinearLayout.LayoutParams(-1, -2));
        bars = new Bars(c);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        bLp.topMargin = tv.dpx(12);
        stats.addView(bars, bLp);
        lastView = tv.dtext("", MenuStyle.SMALL - 1, MenuStyle.c(0xFFB0BDD6), 600);
        stats.addView(lastView);
        body.addView(stats, new LinearLayout.LayoutParams(0, -1, 1.4f));

        // «عبّأت الآن».
        LinearLayout fill = new LinearLayout(c);
        fill.setOrientation(LinearLayout.VERTICAL);
        fill.setPadding(tv.dpx(18), tv.dpx(14), tv.dpx(18), tv.dpx(14));
        fill.setBackground(cell());
        fill.addView(tv.dtext(L10n.t("عبّأت الآن"), MenuStyle.ROW + 2, MenuStyle.c(0xFFF5F7FF), 700));
        fill.addView(tv.dtext(L10n.t("العدّاد يُؤخذ من الرحلات تلقائيًا"), MenuStyle.SMALL - 1, MenuStyle.c(0xFFB0BDD6), 600));
        amountView = tv.dtext("", 34f, MenuStyle.c(0xFFF5F7FF), 700);
        amountView.setTypeface(Fonts.of(700));
        amountView.setOnClickListener(v -> askAmount());
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
        aLp.topMargin = tv.dpx(8);
        fill.addView(amountView, aLp);
        LinearLayout presets = new LinearLayout(c);
        for (int a : AMOUNTS) {
            final int v0 = a;
            TextView p = chip(L10n.local(String.valueOf(a)));
            p.setOnClickListener(v -> {
                CarUi.squash(v);
                amount = v0;
                update();
            });
            addChip(presets, p);
        }
        TextView other = chip(L10n.t("مبلغ آخر"));
        other.setOnClickListener(v -> askAmount());
        addChip(presets, other);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, tv.dpx(50));
        pLp.topMargin = tv.dpx(10);
        fill.addView(presets, pLp);
        priceView = tv.dtext("", MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 600);
        priceView.setPadding(0, tv.dpx(10), 0, tv.dpx(10));
        priceView.setOnClickListener(v -> askPrice());
        fill.addView(priceView);
        fill.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1f));
        TextView saveBtn = tv.dtext(L10n.t("حفظ التعبئة"), MenuStyle.ROW, MenuStyle.dark() ? 0xFF141008 : 0xFFFFFFFF, 700);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setMinHeight(tv.dpx(54));
        saveBtn.setBackground(box(MenuStyle.dark() ? 0xFFFFD27A : MenuStyle.DAY_ANCHOR, 999, 0, 0));
        saveBtn.setOnClickListener(v -> {
            List<Fill> list = fills(prefs);
            list.add(new Fill(System.currentTimeMillis(), amount, Maintenance.odometerKm(prefs)));
            save(list);
            L10n.toast(c, L10n.t("سُجّلت التعبئة"), android.widget.Toast.LENGTH_SHORT).show();
            update();
        });
        fill.addView(saveBtn, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(0, -1, 1f);
        fLp.setMarginStart(tv.dpx(14));
        body.addView(fill, fLp);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, tv.dpx(360));
        bodyLp.topMargin = tv.dpx(16);
        root.addView(body, bodyLp);

        LinearLayout foot = new LinearLayout(c);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView undo = chip(L10n.t("حذف آخر تعبئة"));
        undo.setOnClickListener(v -> {
            List<Fill> list = fills(prefs);
            if (list.isEmpty()) return;
            list.remove(list.size() - 1);
            save(list);
            update();
        });
        foot.addView(undo, new LinearLayout.LayoutParams(-2, tv.dpx(48)));
        foot.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView close = tv.dtext(L10n.t("إغلاق"), MenuStyle.ROW, MenuStyle.c(0xFFF5F7FF), 700);
        close.setGravity(Gravity.CENTER);
        close.setPadding(tv.dpx(28), tv.dpx(10), tv.dpx(28), tv.dpx(10));
        close.setMinHeight(tv.dpx(50));
        close.setBackground(box(MenuStyle.c(0x14FFFFFF), 999, 0, 0));
        foot.addView(close, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams ftLp = new LinearLayout.LayoutParams(-1, -2);
        ftLp.topMargin = tv.dpx(14);
        root.addView(foot, ftLp);

        dialog = new AlertDialog.Builder(c).setView(root).create();
        close.setOnClickListener(v -> dialog.dismiss());
        tv.home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = Math.min(tv.dpx(1100), Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.92f));
            dialog.getWindow().setLayout(w, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        update();
    }

    private void update() {
        List<Fill> list = fills(prefs);
        double price = pricePerLitre();
        double a = average(list, price);
        avg.setText(a < 0 ? "—" : L10n.local(String.format(Locale.US, "%.1f", a)) + " " + L10n.t("لتر/100 كم"));
        Calendar now = Calendar.getInstance();
        double[] months = new double[5];
        for (Fill f : list) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(f.time);
            int back = (now.get(Calendar.YEAR) - c.get(Calendar.YEAR)) * 12 + now.get(Calendar.MONTH) - c.get(Calendar.MONTH);
            if (back >= 0 && back < 5) months[4 - back] += f.amount;
        }
        month.setText(L10n.local(String.valueOf(Math.round(months[4]))) + " " + L10n.t("ر.س"));
        String[] names = new String[5];
        for (int i = 0; i < 5; i++) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.MONTH, i - 4);
            names[i] = new java.text.SimpleDateFormat("MMMM", L10n.dateLocale()).format(c.getTime());
        }
        bars.set(months, names);
        amountView.setText(L10n.local(String.valueOf(amount)) + " " + L10n.t("ر.س"));
        int pi = 1;
        for (int i = 0; i < PRICES.length; i++) if (PRICES[i] == prefs.getInt(PREF_PRICE, PRICES[1])) pi = i;
        priceView.setText(L10n.t(PRICE_NAMES[pi]) + " · " + L10n.local(String.format(Locale.US, "%.2f", price)) + " "
                + L10n.t("ر.س للتر") + "  ·  " + L10n.t("المس للتغيير"));
        if (list.isEmpty()) {
            lastView.setText(L10n.t("سجّل أول تعبئة، ويظهر الاستهلاك من الثانية"));
        } else {
            Fill last = list.get(list.size() - 1);
            String when = new java.text.SimpleDateFormat(L10n.t("d MMMM"), L10n.dateLocale()).format(new java.util.Date(last.time));
            lastView.setText(L10n.local(L10n.t("آخر تعبئة:") + " " + when + " · " + Math.round(last.amount) + " " + L10n.t("ر.س")
                    + " · " + L10n.t("عدد التعبئات") + " " + list.size()));
        }
    }

    private void askAmount() {
        final EditText input = new EditText(tv.home);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint(L10n.t("المبلغ بالريال"));
        new AlertDialog.Builder(tv.home, MenuStyle.dialogTheme(tv.home)).setTitle(L10n.t("كم دفعت؟")).setView(input)
                .setPositiveButton(L10n.t("تم"), (d, w) -> {
                    try {
                        double v = Double.parseDouble(input.getText().toString().trim().replace('٫', '.'));
                        if (v > 0 && v < 5000) amount = (int) Math.round(v);
                    } catch (NumberFormatException ignored) {
                    }
                    update();
                }).setNegativeButton(L10n.t("إلغاء"), null).show();
    }

    private void askPrice() {
        String[] names = new String[PRICES.length];
        for (int i = 0; i < PRICES.length; i++) {
            names[i] = L10n.t(PRICE_NAMES[i]) + " · " + L10n.local(String.format(Locale.US, "%.2f", PRICES[i] / 100.0));
        }
        new AlertDialog.Builder(tv.home, MenuStyle.dialogTheme(tv.home)).setTitle(L10n.t("سعر اللتر"))
                .setItems(names, (d, which) -> {
                    prefs.edit().putInt(PREF_PRICE, PRICES[which]).apply();
                    update();
                }).show();
    }

    private TextView figure(LinearLayout parent, String label) {
        LinearLayout b = new LinearLayout(tv.home);
        b.setOrientation(LinearLayout.VERTICAL);
        b.addView(tv.dtext(label, MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 600));
        TextView v = tv.dtext("—", 30f, MenuStyle.c(0xFFF5F7FF), 700);
        v.setTypeface(Fonts.of(700));
        v.setSingleLine(true);
        b.addView(v);
        parent.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        return v;
    }

    private TextView chip(String s) {
        TextView t = tv.dtext(s, MenuStyle.SMALL, MenuStyle.c(0xFFF5F7FF), 700);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(tv.dpx(14), 0, tv.dpx(14), 0);
        t.setBackground(box(MenuStyle.c(0x14FFFFFF), 999, MenuStyle.c(0x22FFFFFF), 1));
        return t;
    }

    private void addChip(LinearLayout row, TextView t) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        if (row.getChildCount() > 0) lp.setMarginStart(tv.dpx(8));
        row.addView(t, lp);
    }

    private GradientDrawable cell() {
        return box(MenuStyle.c(0x10FFFFFF), MenuStyle.ROW_RADIUS + 2, MenuStyle.c(0x14FFFFFF), 1);
    }

    private GradientDrawable box(int fill, float radius, int stroke, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(tv.dpx(radius));
        if (stroke != 0) g.setStroke(Math.max(1, tv.dpx(strokeDp)), stroke);
        return g;
    }

    /** Five months of spending as bars, this month in gold, each named under it. */
    private final class Bars extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private double[] values = new double[5];
        private String[] names = new String[5];

        Bars(Context c) {
            super(c);
            paint.setTypeface(Fonts.of(600));
        }

        void set(double[] v, String[] n) {
            values = v;
            names = n;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float label = tv.dpx(22);
            double max = 1;
            for (double v : values) max = Math.max(max, v);
            int n = values.length;
            float gap = tv.dpx(12);
            float bw = (w - gap * (n - 1)) / n;
            paint.setTextSize(tv.dpx(13));
            paint.setTextAlign(Paint.Align.CENTER);
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            for (int i = 0; i < n; i++) {
                int slot = rtl ? n - 1 - i : i; // the months run from the start side to the end side
                float x = slot * (bw + gap);
                float bh = (float) ((h - label - tv.dpx(4)) * Math.max(0.04, values[i] / max));
                r.set(x, h - label - bh, x + bw, h - label);
                paint.setColor(i == n - 1 ? 0xFFF2C46D : MenuStyle.c(0x24FFFFFF));
                c.drawRoundRect(r, tv.dpx(10), tv.dpx(10), paint);
                paint.setColor(MenuStyle.c(0xFFB0BDD6));
                if (names[i] != null) c.drawText(names[i], x + bw / 2, h - tv.dpx(4), paint);
                if (values[i] > 0) {
                    paint.setColor(MenuStyle.c(0xFFF5F7FF));
                    c.drawText(L10n.local(String.valueOf(Math.round(values[i]))), x + bw / 2, h - label - bh - tv.dpx(6), paint);
                }
            }
        }
    }
}
