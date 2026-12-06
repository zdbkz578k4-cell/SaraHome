package com.example.duohome;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;
import java.util.Locale;

/**
 * 4.8.6-car: «سيارتي: الصيانة والوثائق». Six cards (what falls due by distance or by date, with a bar of what is left),
 * the odometer, and a quiet reminder on the home when something is near ({@link #remindOnce}).
 */
final class MaintenancePage {
    private static final int[] EVERY = {3000, 5000, 7500, 10000, 15000};

    private final CarHome tv;
    private final SharedPreferences prefs;
    private AlertDialog dialog;

    static void open(CarHome tv) {
        new MaintenancePage(tv).show();
    }

    private MaintenancePage(CarHome tv) {
        this.tv = tv;
        this.prefs = tv.home.prefs;
    }

    /** Once a day, when the home comes to the front: a short toast if something is past or within a week / 300 km. */
    static void remindOnce(Context c, SharedPreferences p) {
        long now = System.currentTimeMillis();
        String today = Maintenance.dayKey(now);
        if (today.equals(p.getString(Maintenance.PREF_REMINDED, ""))) return;
        Maintenance.Item it = Maintenance.urgent(p, now);
        if (it == null) return;
        p.edit().putString(Maintenance.PREF_REMINDED, today).apply();
        L10n.toast(c, L10n.t("تذكير: ") + L10n.t(it.name) + " " + left(p, it, now), Toast.LENGTH_LONG).show();
    }

    private void show() {
        Context c = tv.home;
        MenuStyle.refresh(c);
        if (tv.home.tvDialog != null && tv.home.tvDialog.isShowing()) {
            try { tv.home.tvDialog.dismiss(); } catch (Exception ignored) { }
        }
        long now = System.currentTimeMillis();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(tv.dpx(26), tv.dpx(20), tv.dpx(26), tv.dpx(18));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(MenuStyle.c(0xF5101829));
        panel.setCornerRadius(tv.dpx(MenuStyle.PANEL_RADIUS));
        panel.setStroke(Math.max(2, tv.dpx(1.5f)), MenuStyle.c(0x55FFD27A));
        root.setBackground(panel);

        // The head: the title, and the odometer.
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(tv.dtext(L10n.t("سيارتي: الصيانة والوثائق"), MenuStyle.TITLE + 2, MenuStyle.c(0xFFFFD27A), 700),
                new LinearLayout.LayoutParams(0, -2, 1f));
        TextView odo = tv.dtext(L10n.t("العدّاد ") + km(Maintenance.odometerKm(prefs)), MenuStyle.SMALL, MenuStyle.c(0xFFFFD27A), 700);
        odo.setPadding(tv.dpx(14), tv.dpx(6), tv.dpx(14), tv.dpx(6));
        odo.setBackground(pill(MenuStyle.c(0x22FFD27A)));
        head.addView(odo, new LinearLayout.LayoutParams(-2, -2));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));
        View sep = new View(c);
        sep.setBackgroundColor(MenuStyle.c(0x28FFD27A));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, Math.max(1, tv.dpx(1)));
        sLp.setMargins(0, tv.dpx(12), 0, tv.dpx(14));
        root.addView(sep, sLp);

        // The six cards, two by two.
        Maintenance.Item[] items = Maintenance.ITEMS;
        for (int r = 0; r < (items.length + 1) / 2; r++) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int k = 0; k < 2; k++) {
                int i = r * 2 + k;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                if (k == 1) lp.setMarginStart(tv.dpx(12));
                if (i < items.length) row.addView(card(items[i], now), lp);
                else row.addView(new View(c), lp);
            }
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
            if (r > 0) rLp.topMargin = tv.dpx(10);
            root.addView(row, rLp);
        }

        TextView note = tv.dtext(L10n.t("العدّاد يزيد من GPS مع كل رحلة، وتصحّحه يدويًا متى شئت. المس أي بطاقة لتسجّله أو تضبط موعده؛ ويظهر تذكير هادئ عند تشغيل السيارة إذا اقترب موعد."),
                MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 400);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
        nLp.topMargin = tv.dpx(14);
        root.addView(note, nLp);

        LinearLayout acts = new LinearLayout(c);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.addView(button(L10n.t("صحّح العدّاد"), false, v -> editOdometer()), new LinearLayout.LayoutParams(-2, -2));
        acts.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        acts.addView(button(L10n.t("إغلاق"), true, v -> dialog.dismiss()), new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
        aLp.topMargin = tv.dpx(16);
        root.addView(acts, aLp);

        dialog = new AlertDialog.Builder(c).setView(root).create();
        tv.home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = Math.min(tv.dpx(880), Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.9f));
            dialog.getWindow().setLayout(w, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private View card(Maintenance.Item it, long now) {
        Context c = tv.home;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(tv.dpx(16), tv.dpx(12), tv.dpx(16), tv.dpx(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(MenuStyle.c(0x10FFFFFF));
        g.setCornerRadius(tv.dpx(MenuStyle.ROW_RADIUS));
        g.setStroke(Math.max(1, tv.dpx(1)), MenuStyle.c(0x14FFFFFF));
        box.setBackground(g);
        box.setMinimumHeight(tv.dpx(MenuStyle.ROW_MIN_H + 14));

        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(tv.dtext(L10n.t(it.name), MenuStyle.ROW, MenuStyle.c(0xFFF5F7FF), 700), new LinearLayout.LayoutParams(0, -2, 1f));
        boolean known = Maintenance.known(prefs, it);
        boolean soon = Maintenance.soon(prefs, it, now);
        int stateColor = !known ? MenuStyle.c(0xFFB0BDD6) : soon ? (MenuStyle.dark() ? 0xFFFF8A5B : 0xFFC2410C)
                : (MenuStyle.dark() ? 0xFF6FD99A : 0xFF15803D);
        TextView state = tv.dtext(known ? left(prefs, it, now) : L10n.t("لم يُضبط · المس"), MenuStyle.SMALL + 0.5f, stateColor, 700);
        top.addView(state, new LinearLayout.LayoutParams(-2, -2));
        box.addView(top, new LinearLayout.LayoutParams(-1, -2));

        // The bar: what is left of the interval.
        View bar = new View(c);
        GradientDrawable track = new GradientDrawable();
        track.setColor(MenuStyle.c(0x1AFFFFFF));
        track.setCornerRadius(tv.dpx(4));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(soon ? stateColor : (MenuStyle.dark() ? 0xFFFFD27A : MenuStyle.DAY_BRONZE));
        fill.setCornerRadius(tv.dpx(4));
        ClipDrawable clip = new ClipDrawable(fill, L10n.dir() == View.LAYOUT_DIRECTION_RTL ? Gravity.RIGHT : Gravity.LEFT,
                ClipDrawable.HORIZONTAL);
        clip.setLevel(Math.round(Maintenance.leftFraction(prefs, it, now) * 10000));
        bar.setBackground(new LayerDrawable(new android.graphics.drawable.Drawable[]{track, clip}));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, tv.dpx(7));
        bLp.topMargin = tv.dpx(12);
        box.addView(bar, bLp);

        box.setContentDescription(L10n.t(it.name) + " " + state.getText());
        box.setOnClickListener(v -> {
            CarUi.squash(v);
            options(it);
        });
        return box;
    }

    /** What the driver can do with one card. */
    private void options(Maintenance.Item it) {
        java.util.List<String> rows = new java.util.ArrayList<>();
        java.util.List<Runnable> acts = new java.util.ArrayList<>();
        long now = System.currentTimeMillis();
        if (it.byKm()) {
            rows.add(L10n.t("سجّلته الآن (عند ") + km(Maintenance.odometerKm(prefs)) + ")");
            acts.add(() -> {
                Maintenance.doneNow(prefs, it, now);
                show();
            });
            rows.add(L10n.t("كل كم مرة؟ الآن كل ") + km(Maintenance.everyKm(prefs, it)));
            acts.add(() -> pickEvery(it));
        } else {
            rows.add(L10n.t("جدّدته اليوم (التالي بعد ") + months(it.months) + ")");
            acts.add(() -> {
                Maintenance.doneNow(prefs, it, now);
                show();
            });
            rows.add(L10n.t("اختر تاريخ الانتهاء"));
            acts.add(() -> pickDate(it));
        }
        if (Maintenance.known(prefs, it)) {
            rows.add(L10n.t("امسح ما سُجّل"));
            acts.add(() -> {
                Maintenance.clear(prefs, it);
                show();
            });
        }
        tv.listBack = this::show;
        tv.showTvListDialog(L10n.t(it.name), rows.toArray(new String[0]), -1, L10n.t("إغلاق"), null,
                which -> acts.get(which).run());
    }

    private void pickEvery(Maintenance.Item it) {
        String[] rows = new String[EVERY.length];
        int checked = -1;
        for (int i = 0; i < EVERY.length; i++) {
            rows[i] = L10n.t("كل ") + km(EVERY[i]);
            if (EVERY[i] == Maintenance.everyKm(prefs, it)) checked = i;
        }
        tv.listBack = this::show;
        tv.showTvListDialog(L10n.t(it.name), rows, checked, L10n.t("إغلاق"), null, which -> {
            Maintenance.setEveryKm(prefs, it, EVERY[which]);
            show();
        });
    }

    private void pickDate(Maintenance.Item it) {
        Calendar c = Calendar.getInstance();
        long due = Maintenance.due(prefs, it);
        if (due > 0) c.setTimeInMillis(due);
        else c.add(Calendar.MONTH, it.months);
        DatePickerDialog d = new DatePickerDialog(tv.home, MenuStyle.dialogTheme(tv.home), (view, y, m, day) -> {
            Calendar at = Calendar.getInstance();
            at.clear();
            at.set(y, m, day);
            Maintenance.setDue(prefs, it, at.getTimeInMillis());
            show();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        d.setTitle(L10n.t(it.name));
        d.setOnCancelListener(x -> show());
        d.show();
    }

    private void editOdometer() {
        Context c = tv.home;
        final EditText input = new EditText(c);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(Math.round(Maintenance.odometerKm(prefs))));
        input.setSelectAllOnFocus(true);
        input.setTypeface(MenuStyle.font(c, 400));
        FrameLayout wrap = new FrameLayout(c);
        wrap.setPadding(tv.dpx(18), tv.dpx(8), tv.dpx(18), 0);
        wrap.addView(input);
        new AlertDialog.Builder(c, MenuStyle.dialogTheme(c))
                .setTitle(L10n.t("العدّاد كما في السيارة (كم)"))
                .setView(wrap)
                .setPositiveButton(L10n.t("حفظ"), (d, w) -> {
                    try {
                        double v = Double.parseDouble(input.getText().toString().trim());
                        if (v >= 0 && v < 3_000_000) Maintenance.setOdometerKm(prefs, v);
                    } catch (Exception ignored) {
                        // not a number: the odometer stays as it was
                    }
                    dialog.dismiss();
                    show();
                })
                .setNegativeButton(c.getString(R.string.cancel), null)
                .show();
    }

    /** «بعد ٤٠٠ كم»، «تجاوز ١٢٠ كم»، «بعد ١٢ يومًا»، «سنة و٣ أشهر»، «انتهى منذ ٥ أيام». */
    static String left(SharedPreferences p, Maintenance.Item it, long now) {
        if (it.byKm()) {
            double k = Maintenance.kmLeft(p, it);
            return k >= 0 ? L10n.t("بعد ") + km(k) : L10n.t("تجاوز ") + km(-k);
        }
        long d = Maintenance.daysLeft(p, it, now);
        if (d < 0) return L10n.t("انتهى منذ ") + days(-d);
        if (d == 0) return L10n.t("اليوم");
        if (d <= 60) return L10n.t("بعد ") + days(d);
        return months((int) Math.round(d / 30.44));
    }

    private static String km(double v) {
        return L10n.digits(String.format(Locale.US, "%,d", Math.round(v))) + " " + L10n.t("كم");
    }

    private static String days(long d) {
        if (d == 1) return L10n.t("يوم");
        if (d == 2) return L10n.t("يومين");
        return L10n.digits(String.valueOf(d)) + " " + (d <= 10 ? L10n.t("أيام") : L10n.t("يومًا"));
    }

    private static String months(int m) {
        int y = m / 12;
        int r = m % 12;
        String ys = y == 0 ? "" : y == 1 ? L10n.t("سنة") : y == 2 ? L10n.t("سنتان") : L10n.digits(String.valueOf(y)) + " " + L10n.t("سنوات");
        String ms = r == 0 ? "" : r == 1 ? L10n.t("شهر") : r == 2 ? L10n.t("شهران")
                : L10n.digits(String.valueOf(r)) + " " + (r <= 10 ? L10n.t("أشهر") : L10n.t("شهرًا"));
        if (ys.isEmpty()) return ms.isEmpty() ? L10n.t("شهر") : ms;
        return ms.isEmpty() ? ys : ys + L10n.t(" و") + ms;
    }

    private TextView button(String label, boolean main, View.OnClickListener click) {
        boolean dark = MenuStyle.dark();
        TextView b = tv.dtext(label, MenuStyle.ROW, main ? (dark ? 0xFF141008 : 0xFFFFFFFF) : MenuStyle.c(0xFFF5F7FF), 700);
        b.setGravity(Gravity.CENTER);
        b.setPadding(tv.dpx(22), tv.dpx(10), tv.dpx(22), tv.dpx(10));
        b.setMinHeight(tv.dpx(MenuStyle.ROW_MIN_H - 4));
        GradientDrawable g = new GradientDrawable();
        g.setColor(main ? (dark ? 0xFFFFD27A : MenuStyle.DAY_ANCHOR) : MenuStyle.c(0x14FFFFFF));
        g.setCornerRadius(tv.dpx(MenuStyle.ROW_RADIUS));
        b.setBackground(g);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        return b;
    }

    private GradientDrawable pill(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(tv.dpx(999));
        return g;
    }
}
