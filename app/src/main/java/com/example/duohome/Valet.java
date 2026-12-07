package com.example.duohome;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * 4.9.0-car: «وضع الموقف», for the car wash or the valet. From the quick menu, with a four-digit code of your own:
 * the home is covered and only the maps and the radio stay; places, photos, apps and settings are out of reach. It
 * notes how far the car went and its top speed meanwhile, and tells you when the code opens the home again. It
 * stays on after a restart.
 */
final class Valet {
    static final String PREF_PIN = "valet_pin";
    private static final String PREF_ODO = "valet_odo";
    private static final String PREF_AT = "valet_at";
    private static final String PREF_TOP = "valet_top";

    private final CarHome tv;
    private FrameLayout overlay;
    private TextView dotsView;
    private final StringBuilder typed = new StringBuilder();

    Valet(CarHome tv) {
        this.tv = tv;
    }

    boolean on() {
        return !tv.home.prefs.getString(PREF_PIN, "").isEmpty();
    }

    /** Every position while it is on: the top speed. */
    void speed(float kmh) {
        if (!on()) return;
        SharedPreferences p = tv.home.prefs;
        if (kmh > p.getFloat(PREF_TOP, 0f)) p.edit().putFloat(PREF_TOP, kmh).apply();
    }

    void resume() {
        if (on() && overlay == null) show();
    }

    /** Asks for a code twice, then covers the home. */
    void start() {
        ask(L10n.t("اختر رمزًا من ٤ أرقام"), first -> ask(L10n.t("أعد الرمز للتأكيد"), second -> {
            if (!first.equals(second)) {
                L10n.toast(tv.home, L10n.t("الرمزان مختلفان؛ لم يُفعّل الوضع"), android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            tv.home.prefs.edit().putString(PREF_PIN, first).putLong(PREF_AT, System.currentTimeMillis())
                    .putFloat(PREF_ODO, (float) Maintenance.odometerKm(tv.home.prefs)).putFloat(PREF_TOP, 0f).apply();
            show();
        }));
    }

    private interface Got {
        void got(String code);
    }

    private void ask(String title, Got got) {
        final EditText input = new EditText(tv.home);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setGravity(Gravity.CENTER);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        new android.app.AlertDialog.Builder(tv.home, MenuStyle.dialogTheme(tv.home)).setTitle(title).setView(input)
                .setPositiveButton(L10n.t("تم"), (d, w) -> {
                    String s = input.getText().toString().trim();
                    if (s.length() == 4) got.got(s);
                    else L10n.toast(tv.home, L10n.t("الرمز ٤ أرقام"), android.widget.Toast.LENGTH_SHORT).show();
                }).setNegativeButton(L10n.t("إلغاء"), null).show();
    }

    private int px(float v) {
        int w = tv.view.getWidth(), h = tv.view.getHeight();
        float u = w > 0 && h > 0 ? Math.min(w / 1280f, h / 720f) : 1f;
        return Math.round(v * u);
    }

    private void show() {
        typed.setLength(0);
        overlay = new FrameLayout(tv.home);
        overlay.setBackgroundColor(0xF2060A12);
        overlay.setClickable(true);
        overlay.setLayoutDirection(L10n.dir());
        LinearLayout row = new LinearLayout(tv.home);
        row.setGravity(Gravity.CENTER);
        row.setBaselineAligned(false);

        // The start side: what stays usable.
        LinearLayout left = new LinearLayout(tv.home);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        TextView lock = label("🔒", 64, 0xFFF5F7FF, false);
        left.addView(lock);
        left.addView(label(L10n.t("وضع الموقف"), 40, 0xFFF5F7FF, true));
        TextView note = label(L10n.t("الخرائط والإذاعة فقط؛ الباقي مخفي حتى يُدخل الرمز"), 19, 0xFF9AA6BD, false);
        note.setPadding(0, px(8), 0, px(24));
        left.addView(note);
        LinearLayout acts = new LinearLayout(tv.home);
        acts.addView(button(L10n.t("الخرائط"), true, v -> tv.drive.openMaps()), new LinearLayout.LayoutParams(px(220), px(72)));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(px(220), px(72));
        rl.setMarginStart(px(14));
        acts.addView(button(L10n.t("الإذاعة"), false, v -> RadioPage.open(tv)), rl);
        left.addView(acts);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1.2f));

        // The end side: the code.
        LinearLayout pad = new LinearLayout(tv.home);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setGravity(Gravity.CENTER);
        dotsView = label("", 34, 0xFFF2C46D, true);
        pad.addView(dotsView);
        TextView hint = label(L10n.t("أدخل الرمز للخروج"), 17, 0xFF9AA6BD, false);
        hint.setPadding(0, px(4), 0, px(14));
        pad.addView(hint);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", ""};
        for (int r = 0; r < 4; r++) {
            LinearLayout line = new LinearLayout(tv.home);
            line.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            for (int k = 0; k < 3; k++) {
                final String key = keys[r * 3 + k];
                View b;
                if (key.isEmpty()) {
                    b = new View(tv.home);
                } else {
                    b = button(L10n.local(key), false, v -> press(key));
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(96), px(70));
                lp.setMargins(px(6), px(6), px(6), px(6));
                line.addView(b, lp);
            }
            pad.addView(line);
        }
        row.addView(pad, new LinearLayout.LayoutParams(0, -2, 1f));
        overlay.addView(row, new FrameLayout.LayoutParams(-1, -1));
        tv.view.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        overlay.setElevation(px(30));
        dots();
    }

    private void press(String key) {
        if ("⌫".equals(key)) {
            if (typed.length() > 0) typed.setLength(typed.length() - 1);
        } else if (typed.length() < 4) {
            typed.append(key);
        }
        dots();
        if (typed.length() == 4) {
            if (typed.toString().equals(tv.home.prefs.getString(PREF_PIN, ""))) {
                end();
            } else {
                typed.setLength(0);
                dotsView.postDelayed(this::dots, 400);
                dotsView.setText(L10n.t("رمز خاطئ"));
                CarUi.squash(dotsView);
            }
        }
    }

    private void dots() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 4; i++) s.append(i < typed.length() ? "●" : "○").append(i < 3 ? "  " : "");
        dotsView.setText(s.toString());
    }

    private void end() {
        SharedPreferences p = tv.home.prefs;
        double km = Math.max(0, Maintenance.odometerKm(p) - p.getFloat(PREF_ODO, 0f));
        long mins = Math.max(0L, (System.currentTimeMillis() - p.getLong(PREF_AT, System.currentTimeMillis())) / 60000L);
        float top = p.getFloat(PREF_TOP, 0f);
        p.edit().remove(PREF_PIN).remove(PREF_AT).remove(PREF_ODO).remove(PREF_TOP).apply();
        if (overlay != null) {
            tv.view.removeView(overlay);
            overlay = null;
        }
        String msg = L10n.local(String.format(Locale.US, "%.1f", km)) + " " + L10n.t("كم") + " · "
                + L10n.local(String.valueOf(Math.round(top))) + " " + L10n.t("كم/س أعلى سرعة") + " · "
                + L10n.local(String.valueOf(mins)) + " " + L10n.t("دقيقة");
        tv.drive.showBanner(L10n.t("انتهى وضع الموقف"), msg, null, null, L10n.t("تم"), null, null, null);
    }

    private TextView label(String s, float size, int color, boolean bold) {
        TextView t = new TextView(tv.home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private TextView button(String s, boolean gold, View.OnClickListener click) {
        TextView t = label(s, 22, gold ? 0xFF1A1408 : 0xFFF5F7FF, true);
        GradientDrawable g = new GradientDrawable();
        g.setColor(gold ? 0xFFF2C46D : 0x1AFFFFFF);
        g.setCornerRadius(px(999));
        if (!gold) g.setStroke(Math.max(1, px(1)), 0x26FFFFFF);
        t.setBackground(g);
        t.setClickable(true);
        t.setOnClickListener(click);
        CarUi.pressable(t, px(999));
        return t;
    }
}
