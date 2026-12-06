package com.example.duohome;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;
import java.util.Locale;

/**
 * 4.8.6-car: «أين سيارتي؟». The place the car was left, as a QR code to scan with the phone before walking away
 * (it opens the place in the phone's maps), with when it was saved, how far it is from here, and a note («الدور B2»).
 */
final class ParkingPage {
    private final CarHome tv;
    private final SharedPreferences prefs;
    private AlertDialog dialog;

    static void open(CarHome tv) {
        new ParkingPage(tv).show();
    }

    private ParkingPage(CarHome tv) {
        this.tv = tv;
        this.prefs = tv.home.prefs;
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
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(MenuStyle.c(0xF5101829));
        panel.setCornerRadius(tv.dpx(MenuStyle.PANEL_RADIUS));
        panel.setStroke(Math.max(2, tv.dpx(1.5f)), MenuStyle.c(0x55FFD27A));
        root.setBackground(panel);

        TextView title = tv.dtext(L10n.t("أين سيارتي؟"), MenuStyle.TITLE + 2, MenuStyle.c(0xFFFFD27A), 700);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        android.view.View sep = new android.view.View(c);
        sep.setBackgroundColor(MenuStyle.c(0x28FFD27A));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, Math.max(1, tv.dpx(1)));
        sLp.setMargins(0, tv.dpx(12), 0, tv.dpx(14));
        root.addView(sep, sLp);

        boolean has = Parking.has(prefs);
        if (has) {
            LinearLayout body = new LinearLayout(c);
            body.setOrientation(LinearLayout.HORIZONTAL);
            body.setBaselineAligned(false);

            // The QR code: always black on white (a phone reads it whatever the theme).
            LinearLayout qrCol = new LinearLayout(c);
            qrCol.setOrientation(LinearLayout.VERTICAL);
            qrCol.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout qrBox = new FrameLayout(c);
            GradientDrawable white = new GradientDrawable();
            white.setColor(Color.WHITE);
            white.setCornerRadius(tv.dpx(18));
            qrBox.setBackground(white);
            qrBox.setPadding(tv.dpx(10), tv.dpx(10), tv.dpx(10), tv.dpx(10));
            ImageView qr = new ImageView(c);
            qr.setImageBitmap(qrBitmap(Parking.link(prefs), tv.dpx(220)));
            qr.setContentDescription(L10n.t("رمز مكان السيارة"));
            qrBox.addView(qr, new FrameLayout.LayoutParams(tv.dpx(220), tv.dpx(220)));
            qrCol.addView(qrBox, new LinearLayout.LayoutParams(-2, -2));
            TextView scan = tv.dtext(L10n.t("امسحه بجوالك قبل أن تنزل: يفتح مكان السيارة في الخرائط"),
                    MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 600);
            scan.setGravity(Gravity.CENTER);
            scan.setMaxWidth(tv.dpx(250));
            LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(tv.dpx(250), -2);
            scLp.topMargin = tv.dpx(10);
            qrCol.addView(scan, scLp);
            body.addView(qrCol, new LinearLayout.LayoutParams(-2, -2));

            // What is known about the place.
            LinearLayout facts = new LinearLayout(c);
            facts.setOrientation(LinearLayout.VERTICAL);
            fact(facts, Parking.auto(prefs) ? L10n.t("حُفظ تلقائيًا حين وقفت السيارة") : L10n.t("حفظته بنفسك"), when(Parking.at(prefs)));
            int m = Parking.metresFromHere(c, prefs);
            fact(facts, L10n.t("المسافة من هنا"), m < 0 ? L10n.t("غير معروفة الآن")
                    : m < 25 ? L10n.t("أنت عندها") : m < 1000 ? L10n.digits(String.valueOf(m)) + " " + L10n.t("م")
                    : L10n.digits(String.format(Locale.US, "%.1f", m / 1000f)) + " " + L10n.t("كم"));
            float acc = Parking.accuracy(prefs);
            if (acc > 0) fact(facts, L10n.t("الدقة"), "± " + L10n.digits(String.valueOf(Math.round(acc))) + " " + L10n.t("م"));
            String note = Parking.note(prefs);
            fact(facts, L10n.t("ملاحظة"), note.isEmpty() ? L10n.t("لا ملاحظة (الدور، رقم العمود…)") : note);
            LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(0, -2, 1f);
            fLp.setMarginStart(tv.dpx(20));
            body.addView(facts, fLp);
            root.addView(body, new LinearLayout.LayoutParams(-1, -2));
        } else {
            TextView none = tv.dtext(L10n.t("لم يُحفظ مكان بعد. يُحفظ وحده حين تقف السيارة بعد مشوار، أو احفظه الآن."),
                    MenuStyle.ROW, MenuStyle.c(0xFFF5F7FF), 600);
            none.setPadding(tv.dpx(6), tv.dpx(10), tv.dpx(6), tv.dpx(20));
            root.addView(none, new LinearLayout.LayoutParams(-1, -2));
        }

        // The actions: save here, the note, the maps on this screen; close.
        LinearLayout acts = new LinearLayout(c);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.addView(button(L10n.t("احفظ هنا الآن"), !has, v -> {
            if (Parking.saveHere(c, prefs)) {
                L10n.toast(c, L10n.t("حُفظ مكان السيارة"), Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                show();
            } else {
                L10n.toast(c, L10n.t("لا موقع حديث بعد؛ تأكد أن الموقع مفعّل وجرّب بعد لحظة"), Toast.LENGTH_LONG).show();
            }
        }), actLp(false));
        if (has) {
            acts.addView(button(L10n.t("ملاحظة"), false, v -> editNote()), actLp(true));
            acts.addView(button(L10n.t("افتح في الخرائط"), true, v -> {
                dialog.dismiss();
                Parking.openInMaps(c, prefs);
            }), actLp(true));
        }
        android.view.View gap = new android.view.View(c);
        acts.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));
        acts.addView(button(L10n.t("إغلاق"), false, v -> dialog.dismiss()), actLp(true));
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
        aLp.topMargin = tv.dpx(18);
        root.addView(acts, aLp);

        dialog = new AlertDialog.Builder(c).setView(root).create();
        tv.home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int w = Math.min(tv.dpx(860), Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.9f));
            dialog.getWindow().setLayout(w, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void fact(LinearLayout parent, String label, String value) {
        LinearLayout box = new LinearLayout(tv.home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(tv.dpx(16), tv.dpx(10), tv.dpx(16), tv.dpx(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(MenuStyle.c(0x10FFFFFF));
        g.setCornerRadius(tv.dpx(MenuStyle.ROW_RADIUS));
        g.setStroke(Math.max(1, tv.dpx(1)), MenuStyle.c(0x14FFFFFF));
        box.setBackground(g);
        box.addView(tv.dtext(label, MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 600), new LinearLayout.LayoutParams(-1, -2));
        TextView v = tv.dtext(value, MenuStyle.ROW + 1, MenuStyle.c(0xFFF5F7FF), 700);
        v.setTextDirection(android.view.View.TEXT_DIRECTION_FIRST_STRONG);
        box.addView(v, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = tv.dpx(MenuStyle.ROW_GAP);
        parent.addView(box, lp);
    }

    private TextView button(String label, boolean main, android.view.View.OnClickListener click) {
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

    private LinearLayout.LayoutParams actLp(boolean gapBefore) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        if (gapBefore) lp.setMarginStart(tv.dpx(10));
        return lp;
    }

    private void editNote() {
        Context c = tv.home;
        final EditText input = new EditText(c);
        input.setText(Parking.note(prefs));
        input.setHint(L10n.t("مثال: الدور B2 · عمود ١٤"));
        input.setSingleLine(true);
        input.setTypeface(MenuStyle.font(c, 400));
        int pad = tv.dpx(18);
        FrameLayout wrap = new FrameLayout(c);
        wrap.setPadding(pad, tv.dpx(8), pad, 0);
        wrap.addView(input);
        new AlertDialog.Builder(c, MenuStyle.dialogTheme(c))
                .setTitle(L10n.t("ملاحظة عن المكان"))
                .setView(wrap)
                .setPositiveButton(L10n.t("حفظ"), (d, w) -> {
                    Parking.setNote(prefs, input.getText().toString());
                    dialog.dismiss();
                    show();
                })
                .setNegativeButton(c.getString(R.string.cancel), null)
                .show();
    }

    /** «منذ ٥ د»، «اليوم ٩:٤٢ م»، «أمس ٩:٤٢ م» or the date. */
    private static String when(long at) {
        long ago = System.currentTimeMillis() - at;
        if (ago < 60L * 60_000L) return L10n.digits(String.format(Locale.US, L10n.t("منذ %d د"), Math.max(1, ago / 60_000L)));
        Calendar c = Calendar.getInstance();
        Calendar today = Calendar.getInstance();
        c.setTimeInMillis(at);
        int h = c.get(Calendar.HOUR);
        if (h == 0) h = 12;
        String t = String.format(Locale.US, "%d:%02d", h, c.get(Calendar.MINUTE)) + " "
                + (c.get(Calendar.AM_PM) == Calendar.AM ? L10n.t("ص") : L10n.t("م"));
        int days = today.get(Calendar.DAY_OF_YEAR) - c.get(Calendar.DAY_OF_YEAR)
                + 365 * (today.get(Calendar.YEAR) - c.get(Calendar.YEAR));
        String day = days == 0 ? L10n.t("اليوم") : days == 1 ? L10n.t("أمس")
                : c.get(Calendar.DAY_OF_MONTH) + "/" + (c.get(Calendar.MONTH) + 1);
        return L10n.digits(day + " " + t);
    }

    /** The QR code drawn into a square bitmap with its quiet zone (four modules), black on white. */
    static Bitmap qrBitmap(String text, int sizePx) {
        QrCode q = QrCode.encode(text);
        if (q == null) return null;
        int modules = q.size + 8;
        int scale = Math.max(1, sizePx / modules);
        int side = modules * scale;
        int[] px = new int[side * side];
        for (int y = 0; y < side; y++) {
            int my = y / scale - 4;
            for (int x = 0; x < side; x++) {
                int mx = x / scale - 4;
                boolean dark = mx >= 0 && my >= 0 && mx < q.size && my < q.size && q.modules[my][mx];
                px[y * side + x] = dark ? Color.BLACK : Color.WHITE;
            }
        }
        return Bitmap.createBitmap(px, side, side, Bitmap.Config.ARGB_8888);
    }
}
