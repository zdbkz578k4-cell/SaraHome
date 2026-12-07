package com.example.duohome;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 4.13.1-tv: «مواقيت الصلاة والطقس», redesigned for design B (the owner's photo: the old window was taller than the
 * screen, scrolled, cut at the top with its buttons outside its frame, all one blue, digits mixed).
 *
 * One dark-glass sheet that fits a 960x540 screen without scrolling. Its head: the title and the date at the start,
 * the city and «إغلاق» at the end. Below, two columns: the prayers (the coming one large, with its countdown and how
 * far the time between it and the last has run; then the six as rows, the past ones dimmed) and the weather (now, in
 * large; rain, wind and humidity as chips; the coming hours as a strip; the air, when known).
 */
final class PrayerWeatherB {
    private static final int SHEET = 0xF20C1220;
    private static final int CARD = 0x14FFFFFF;
    private static final int TEXT = 0xFFF3F5FA;
    private static final int SOFT = 0xA6E3E8F2;
    private static final int FAINT = 0x66E3E8F2;
    private static final int BLUE = 0xFF8AB4F8;

    private final TvHome tv;
    private final HomeActivity home;
    private AlertDialog dialog;

    private PrayerWeatherB(TvHome tv) {
        this.tv = tv;
        this.home = tv.home;
    }

    static void show(TvHome tv) {
        new PrayerWeatherB(tv).open();
    }

    private int u(float units) {
        return tv.px(units);
    }

    private TextView t(String s, float size, int color, int weight) {
        TextView v = tv.text(s, size, color, weight);
        v.setIncludeFontPadding(false);
        return v;
    }

    private static GradientDrawable box(int fill, int stroke, int strokePx, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (stroke != 0 && strokePx > 0) g.setStroke(strokePx, stroke);
        return g;
    }

    private String digits(String s) {
        return home.localDigits(s);
    }

    private String deg(double v) {
        return home.localDigits((int) Math.round(v)) + "°";
    }

    // ---------------------------------------------------------------- the sheet

    private void open() {
        long now = System.currentTimeMillis();
        FrameLayout scrim = new FrameLayout(home);
        scrim.setBackgroundColor(0x99040710);
        scrim.setLayoutDirection(Lang.dir());

        LinearLayout sheet = new LinearLayout(home);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(u(28), u(22), u(28), u(24));
        sheet.setBackground(box(SHEET, 0x24FFFFFF, Math.max(1, u(1)), u(28)));
        sheet.setClipToPadding(false);
        sheet.setClipChildren(false);
        FrameLayout.LayoutParams sLp = new FrameLayout.LayoutParams(u(884), -2, Gravity.CENTER);
        scrim.addView(sheet, sLp);

        // the colour line along the top edge
        View line = new View(home);
        line.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{StageB.G_BLUE, StageB.G_RED, StageB.G_YELLOW, StageB.G_GREEN}));
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(u(120), u(3));
        lineLp.gravity = Gravity.START;
        lineLp.bottomMargin = u(14);
        sheet.addView(line, lineLp);

        View[] focus = new View[2];
        sheet.addView(head(now, focus), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout body = new LinearLayout(home);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setClipChildren(false);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(u(340), -2);
        body.addView(prayers(now), pLp);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(0, -2, 1f);
        wLp.setMarginStart(u(22));
        body.addView(weather(now), wLp);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, -2);
        bLp.topMargin = u(18);
        sheet.addView(body, bLp);

        dialog = new AlertDialog.Builder(home).setView(scrim).create();
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception quiet) { Quiet.log("PrayerWeatherB:119", quiet); }
        }
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        final View close = focus[1];
        if (close != null) sheet.post(close::requestFocus);
    }

    private View head(long now, View[] focus) {
        LinearLayout head = new LinearLayout(home);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(home);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(t(Lang.t("مواقيت الصلاة والطقس"), 22f, TEXT, 700));
        String hijri = HijriEvents.hijriLabel(now);
        SimpleDateFormat gf = new SimpleDateFormat(Lang.t("EEEE، d MMMM yyyy"), Locale.getDefault());
        gf.setTimeZone(Places.zone(home.prefs));
        TextView date = t(digits(gf.format(new Date(now))) + (hijri.isEmpty() ? "" : "  ·  " + hijri), 12.5f, SOFT, 500);
        date.setPadding(0, u(5), 0, 0);
        titles.addView(date);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView city = pill("📍 " + Places.hereName(home, home.prefs) + "  ·  " + Lang.t("تغيير"), false);
        city.setOnClickListener(v -> {
            dismiss();
            tv.openCityPicker(false);
        });
        TextView close = pill(Lang.t("إغلاق"), true);
        close.setOnClickListener(v -> dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.setMarginEnd(u(10));
        head.addView(city, cLp);
        head.addView(close, new LinearLayout.LayoutParams(-2, -2));
        focus[0] = city;
        focus[1] = close;
        return head;
    }

    /** A focusable pill: white glass, inverted (ink on white) when the remote is on it. */
    private TextView pill(String label, boolean primary) {
        final TextView p = t(label, 13.5f, TEXT, 700);
        p.setGravity(Gravity.CENTER);
        p.setPadding(u(18), u(9), u(18), u(9));
        p.setFocusable(true);
        p.setClickable(true);
        final GradientDrawable idle = box(primary ? 0x33FFFFFF : 0x1AFFFFFF, 0x33FFFFFF, Math.max(1, u(1)), u(999));
        final GradientDrawable on = box(Color.WHITE, Color.WHITE, Math.max(1, u(1)), u(999));
        p.setBackground(idle);
        p.setOnFocusChangeListener((v, f) -> {
            p.setBackground(f ? on : idle);
            p.setTextColor(f ? StageB.INK : TEXT);
            v.animate().scaleX(f ? 1.06f : 1f).scaleY(f ? 1.06f : 1f).setDuration(140).start();
        });
        return p;
    }

    private void dismiss() {
        if (dialog != null) {
            try { dialog.dismiss(); } catch (Exception quiet) { Quiet.log("PrayerWeatherB:183", quiet); }
        }
    }

    // ---------------------------------------------------------------- prayers

    private View prayers(long now) {
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        long[] times = Prayers.timesFor(home.prefs, now);
        long[] next = Prayers.next(home.prefs, now);
        int nextIdx = next != null && next.length >= 2 ? (int) next[0] : -1;

        // the coming prayer, large
        LinearLayout hero = new LinearLayout(home);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(u(18), u(14), u(18), u(16));
        GradientDrawable heroBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x403B6FE0, 0x1A8AB4F8});
        heroBg.setCornerRadius(u(20));
        heroBg.setStroke(Math.max(1, u(1)), 0x408AB4F8);
        hero.setBackground(heroBg);
        if (nextIdx >= 0) {
            hero.addView(t(Lang.t("الصلاة القادمة"), 12.5f, BLUE, 700));
            LinearLayout nameRow = new LinearLayout(home);
            nameRow.setGravity(Gravity.BOTTOM);
            TextView name = t(home.getString(Prayers.NAMES[nextIdx]), 30f, TEXT, 700);
            nameRow.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            nameRow.addView(t(digits(Prayers.timeText(home, home.prefs, next[1])), 20f, TEXT, 700));
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
            nLp.topMargin = u(6);
            hero.addView(nameRow, nLp);
            // how far the time since the last prayer has run
            long prev = nextIdx > 0 && nextIdx - 1 < times.length ? times[nextIdx - 1]
                    : (times.length > 5 ? times[5] - 86_400_000L : now - 3_600_000L);
            float done = next[1] > prev ? Math.max(0f, Math.min(1f, (now - prev) / (float) (next[1] - prev))) : 0f;
            FrameLayout track = new FrameLayout(home);
            track.setBackground(box(0x24FFFFFF, 0, 0, u(3)));
            View fill = new View(home);
            GradientDrawable fillBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{StageB.G_BLUE, 0xFF8AB4F8});
            fillBg.setCornerRadius(u(3));
            fill.setBackground(fillBg);
            track.addView(fill, new FrameLayout.LayoutParams(Math.max(u(6), Math.round(u(304) * done)), -1, Gravity.START));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, u(5));
            tLp.topMargin = u(12);
            hero.addView(track, tLp);
            TextView left = t(Lang.t("بعد ") + home.shortCountdown(Math.max(60_000L, next[1] - now)), 13f, 0xFFFDD663, 700);
            left.setPadding(0, u(9), 0, 0);
            hero.addView(left);
        } else {
            hero.addView(t(Lang.t("جارٍ حساب المواقيت…"), 14f, SOFT, 600));
        }
        col.addView(hero, new LinearLayout.LayoutParams(-1, -2));

        // the six, as rows
        LinearLayout list = new LinearLayout(home);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(u(6), u(6), u(6), u(6));
        list.setBackground(box(CARD, 0, 0, u(18)));
        for (int i = 0; i < 6 && i < times.length; i++) {
            boolean coming = i == nextIdx;
            boolean past = times[i] < now && !coming;
            LinearLayout row = new LinearLayout(home);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(u(14), 0, u(14), 0);
            if (coming) row.setBackground(box(0x2E8AB4F8, 0x668AB4F8, Math.max(1, u(1)), u(12)));
            View dot = new View(home);
            dot.setBackground(box(coming ? BLUE : past ? 0x33FFFFFF : 0x80FFFFFF, 0, 0, u(4)));
            row.addView(dot, new LinearLayout.LayoutParams(u(7), u(7)));
            TextView n = t(home.getString(Prayers.NAMES[i]), 14.5f, coming ? TEXT : past ? FAINT : SOFT, coming ? 700 : 600);
            n.setPadding(u(10), 0, 0, 0);
            row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(t(digits(Prayers.timeText(home, home.prefs, times[i])), 15f, coming ? TEXT : past ? FAINT : TEXT, 700));
            list.addView(row, new LinearLayout.LayoutParams(-1, u(33)));
        }
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-1, -2);
        lLp.topMargin = u(12);
        col.addView(list, lLp);
        return col;
    }

    // ---------------------------------------------------------------- weather

    private View weather(long now) {
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        Weather.Now w = Weather.cached(home.prefs);
        if (w == null) {
            TextView wait = t(Lang.t("جارٍ تحميل الطقس..."), 15f, SOFT, 600);
            wait.setPadding(u(18), u(18), u(18), u(18));
            wait.setBackground(box(CARD, 0, 0, u(20)));
            col.addView(wait, new LinearLayout.LayoutParams(-1, -2));
            return col;
        }

        // now, large
        LinearLayout card = new LinearLayout(home);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(u(20), u(16), u(20), u(16));
        card.setBackground(box(CARD, 0, 0, u(20)));
        LinearLayout top = new LinearLayout(home);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(home);
        icon.setImageDrawable(new Weather.Icon(Weather.iconType(w.code, w.day), 0xFFFDD663, u(52)));
        top.addView(icon, new LinearLayout.LayoutParams(u(56), u(56)));
        TextView temp = t(deg(w.temp), 46f, TEXT, 700);
        temp.setPadding(u(12), 0, u(14), 0);
        top.addView(temp);
        LinearLayout sky = new LinearLayout(home);
        sky.setOrientation(LinearLayout.VERTICAL);
        sky.addView(t(Weather.skyText(w.code), 18f, TEXT, 700));
        String more = Lang.t("العظمى") + " " + deg(w.max) + "  ·  " + Lang.t("الصغرى") + " " + deg(w.min);
        if (!Double.isNaN(w.feels)) more += "  ·  " + Lang.t("الإحساس") + " " + deg(w.feels);
        TextView m = t(more, 12.5f, SOFT, 600);
        m.setPadding(0, u(5), 0, 0);
        m.setSingleLine(true);
        m.setEllipsize(TextUtils.TruncateAt.END);
        sky.addView(m);
        top.addView(sky, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(top, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout chips = new LinearLayout(home);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        String[][] stats = {
                {"💧", w.rainToday >= 0 ? home.localDigits(w.rainToday) + "٪" : null, Lang.t("المطر اليوم")},
                {"🌬", w.wind >= 0 ? home.localDigits((int) Math.round(w.wind)) + " " + Lang.t("كم/س")
                        + (w.windFrom >= 0 ? " " + Weather.windFromText(w.windFrom) : "") : null, Lang.t("الرياح")},
                {"💦", w.humidity >= 0 ? home.localDigits(w.humidity) + "٪" : null, Lang.t("الرطوبة")}};
        for (String[] st : stats) {
            if (st[1] == null) continue;
            LinearLayout c = new LinearLayout(home);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(u(12), u(8), u(12), u(8));
            c.setBackground(box(0x12FFFFFF, 0, 0, u(14)));
            c.addView(t(st[2], 11.5f, SOFT, 600));
            TextView val = t(st[1], 14.5f, TEXT, 700);
            val.setPadding(0, u(4), 0, 0);
            val.setSingleLine(true);
            c.addView(val);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (chips.getChildCount() > 0) lp.setMarginStart(u(8));
            chips.addView(c, lp);
        }
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(-1, -2);
        chLp.topMargin = u(14);
        card.addView(chips, chLp);
        col.addView(card, new LinearLayout.LayoutParams(-1, -2));

        // the coming hours
        List<Weather.Hour> hours = Weather.upcoming(w, now - 3_600_000L, 8);
        if (!hours.isEmpty()) {
            LinearLayout strip = new LinearLayout(home);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            strip.setPadding(u(8), u(10), u(8), u(10));
            strip.setBackground(box(CARD, 0, 0, u(18)));
            SimpleDateFormat hf = new SimpleDateFormat("h a", Lang.locale());
            hf.setTimeZone(Places.zone(home.prefs));
            for (int i = 0; i < hours.size(); i++) {
                Weather.Hour hr = hours.get(i);
                boolean current = hr.time <= now;
                LinearLayout c = new LinearLayout(home);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.setPadding(0, u(6), 0, u(6));
                if (current) c.setBackground(box(0x2E8AB4F8, 0x668AB4F8, Math.max(1, u(1)), u(12)));
                c.addView(t(current ? Lang.t("الآن") : digits(hf.format(new Date(hr.time))), 11.5f, current ? TEXT : SOFT, 600));
                ImageView hi = new ImageView(home);
                hi.setImageDrawable(new Weather.Icon(Weather.iconType(hr.code, hr.day), current ? 0xFFFDD663 : 0xE6FFFFFF, u(20)));
                LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(u(22), u(22));
                hiLp.topMargin = u(6);
                hiLp.bottomMargin = u(4);
                c.addView(hi, hiLp);
                c.addView(t(deg(hr.temp), 14.5f, TEXT, 700));
                // the chance of rain only when it is worth saying
                TextView rain = t(hr.rain >= 20 ? home.localDigits(hr.rain) + "٪" : " ", 11f, BLUE, 700);
                rain.setPadding(0, u(3), 0, 0);
                c.addView(rain);
                strip.addView(c, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = u(12);
            col.addView(strip, sLp);
        }

        // the air
        if (w.aqi >= 0) {
            int ink = w.aqi <= 40 ? 0xFF81C995 : w.aqi <= 60 ? 0xFFFDD663 : 0xFFF28B82;
            LinearLayout air = new LinearLayout(home);
            air.setGravity(Gravity.CENTER_VERTICAL);
            air.setPadding(u(14), u(9), u(14), u(9));
            air.setBackground(box(CARD, 0, 0, u(14)));
            View dot = new View(home);
            dot.setBackground(box(ink, 0, 0, u(5)));
            air.addView(dot, new LinearLayout.LayoutParams(u(9), u(9)));
            String text = Lang.t("جودة الهواء:") + " " + Weather.airText(w.aqi);
            if (w.dust >= 0) text += "  ·  " + Lang.t("الغبار") + " " + home.localDigits((int) Math.round(w.dust)) + " " + Lang.t("ميكروغرام/م³");
            TextView a = t(text, 12.5f, TEXT, 600);
            a.setPadding(u(10), 0, 0, 0);
            air.addView(a, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
            aLp.topMargin = u(12);
            col.addView(air, aLp);
        }
        return col;
    }
}
