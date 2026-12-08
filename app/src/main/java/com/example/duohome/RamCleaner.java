package com.example.duohome;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 4.9.7-car: «تنظيف الذاكرة». Ends the background processes of the box's apps (Android's killBackgroundProcesses:
 * only what sits idle in the background; an app on screen or playing in a foreground service is left alone by
 * Android itself), and shows the free memory before and after, as measured.
 * Never touched: Sara Home, the app playing now, navigation apps, and the apps the owner protects (long press).
 */
final class RamCleaner {
    static final String PREF_KEEP = "ram_keep";
    private static final String[] NAV = {"com.google.android.apps.maps", "com.waze", "com.here.app.maps", "ru.yandex.yandexnavi"};

    private final CarHome tv;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout page;
    private Gauge gauge;
    private TextView freeLine, result;
    private LinearLayout list;
    private TextView button;
    private boolean busy;

    RamCleaner(CarHome tv) {
        this.tv = tv;
    }

    private int px(float v) {
        int w = tv.view.getWidth(), h = tv.view.getHeight();
        float u = w > 0 && h > 0 ? Math.min(w / 1280f, h / 720f) : 1f;
        return Math.round(v * u);
    }

    private boolean light() {
        return tv.theme.light;
    }

    private int ink() {
        return light() ? 0xFF1B1915 : 0xFFF4F1EA;
    }

    private int sub() {
        return light() ? 0xFF6C665B : 0xFF9AA6BD;
    }

    private int gold() {
        return light() ? 0xFF8A5A2E : 0xFFF2C46D;
    }

    // ---------------------------------------------------------------- memory

    private long[] memory() {
        try {
            ActivityManager am = (ActivityManager) tv.home.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return new long[]{mi.availMem, mi.totalMem};
        } catch (Exception e) {
            return new long[]{0, 0};
        }
    }

    static String size(long bytes) {
        long mb = bytes / (1024L * 1024L);
        if (mb >= 1024) return String.format(L10n.locale(), "%.1f", mb / 1024f) + " " + L10n.t("ج.ب");
        return mb + " " + L10n.t("م.ب");
    }

    private Set<String> kept() {
        return new HashSet<>(tv.home.prefs.getStringSet(PREF_KEEP, new HashSet<>()));
    }

    private Set<String> playing() {
        Set<String> out = new HashSet<>();
        try {
            if (tv.deck != null && tv.deck.np != null) out.addAll(tv.deck.np.activeSources());
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Why an app is spared, or null when it will be cleaned. */
    private String spared(String pkg, Set<String> keep, Set<String> now) {
        if (pkg.equals(tv.home.getPackageName())) return L10n.t("سارة هوم");
        if (now.contains(pkg)) return L10n.t("يشغّل الآن");
        for (String n : NAV) if (n.equals(pkg)) return L10n.t("ملاحة");
        if (keep.contains(pkg)) return L10n.t("محمي");
        return null;
    }

    /** The box's apps, the recently used first. */
    private List<HomeActivity.AppEntry> apps() {
        List<HomeActivity.AppEntry> all = tv.home.tvApps();
        List<HomeActivity.AppEntry> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String recent = tv.home.prefs.getString("tv_recent_apps", "");
        for (String tok : recent.split("\\|")) {
            for (HomeActivity.AppEntry e : all) {
                if ((e.key.equals(tok) || e.pkg.equals(tok)) && seen.add(e.pkg)) out.add(e);
            }
        }
        for (HomeActivity.AppEntry e : all) if (seen.add(e.pkg)) out.add(e);
        return out;
    }

    /** Cleans now; {@code done} gets the bytes freed (as measured, never below 0). */
    void clean(final java.util.function.LongConsumer done) {
        if (busy) return;
        busy = true;
        final long before = memory()[0];
        final Set<String> keep = kept(), now = playing();
        final List<String> pkgs = new ArrayList<>();
        for (HomeActivity.AppEntry e : tv.home.tvApps()) {
            if (spared(e.pkg, keep, now) == null && !pkgs.contains(e.pkg)) pkgs.add(e.pkg);
        }
        Net.run("ram clean", () -> {
            ActivityManager am = (ActivityManager) tv.home.getSystemService(Context.ACTIVITY_SERVICE);
            for (String p : pkgs) {
                try {
                    am.killBackgroundProcesses(p);
                } catch (Exception ignored) {
                }
            }
            handler.postDelayed(() -> {
                busy = false;
                done.accept(Math.max(0, memory()[0] - before));
            }, 1500L);
        });
    }

    // ---------------------------------------------------------------- the page

    void open() {
        if (page != null) close();
        page = new FrameLayout(tv.home);
        page.setBackgroundColor(light() ? 0xFFF4EFE6 : 0xFF0A0F1A);
        page.setClickable(true);
        page.setLayoutDirection(L10n.dir());
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(28), px(20), px(28), px(20));

        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label(L10n.t("تنظيف الذاكرة"), 30, ink(), true, Gravity.START), new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(pill(L10n.t("إغلاق"), false, v -> close()), new LinearLayout.LayoutParams(-2, px(52)));
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout main = new LinearLayout(tv.home);
        main.setPadding(0, px(16), 0, 0);

        // The gauge side.
        LinearLayout left = new LinearLayout(tv.home);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        left.setPadding(px(20), px(20), px(20), px(20));
        left.setBackground(card());
        gauge = new Gauge(tv.home);
        left.addView(gauge, new LinearLayout.LayoutParams(px(250), px(250)));
        freeLine = label("", 18, sub(), false, Gravity.CENTER);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
        fl.topMargin = px(12);
        left.addView(freeLine, fl);
        result = label("", 19, gold(), true, Gravity.CENTER);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = px(6);
        left.addView(result, rl);
        View spring = new View(tv.home);
        left.addView(spring, new LinearLayout.LayoutParams(1, 0, 1f));
        button = pill(L10n.t("نظّف الذاكرة الآن"), true, v -> run());
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(22));
        left.addView(button, new LinearLayout.LayoutParams(-1, px(68)));
        main.addView(left, new LinearLayout.LayoutParams(px(420), -1));

        // The apps side.
        LinearLayout right = new LinearLayout(tv.home);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(px(20), px(16), px(20), px(16));
        right.setBackground(card());
        right.addView(label(L10n.t("تطبيقات العلبة"), 20, gold(), true, Gravity.START));
        right.addView(label(L10n.t("ما يعمل منها في الخلفية يُغلق · ضغطة طويلة: احمِ التطبيق من التنظيف"), 14, sub(), false, Gravity.START));
        ScrollView scroll = new ScrollView(tv.home);
        list = new LinearLayout(tv.home);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1f);
        sl.topMargin = px(10);
        right.addView(scroll, sl);
        LinearLayout.LayoutParams ril = new LinearLayout.LayoutParams(0, -1, 1f);
        ril.setMarginStart(px(16));
        main.addView(right, ril);
        col.addView(main, new LinearLayout.LayoutParams(-1, 0, 1f));

        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
        tv.view.addView(page, new FrameLayout.LayoutParams(-1, -1));
        SaraMotion.openFrom(page);
        page.setElevation(px(20));
        refresh();
        fillApps();
    }

    void close() {
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
    }

    boolean showing() {
        return page != null;
    }

    private void refresh() {
        if (page == null) return;
        long[] m = memory();
        float used = m[1] > 0 ? 1f - m[0] / (float) m[1] : 0f;
        gauge.set(used, Math.round(used * 100) + "%", L10n.t("مستخدمة"));
        freeLine.setText(L10n.t("المتاح") + " " + size(m[0]) + " " + L10n.t("من") + " " + size(m[1]));
    }

    private void run() {
        button.setText(L10n.t("جارٍ التنظيف…"));
        result.setText("");
        clean(freed -> {
            if (page == null) return;
            button.setText(L10n.t("نظّف الذاكرة الآن"));
            refresh();
            result.setText(freed >= 1024L * 1024L ? L10n.t("حُرِّر") + " " + size(freed) + " ✓" : L10n.t("الذاكرة نظيفة أصلًا ✓"));
        });
    }

    private void fillApps() {
        list.removeAllViews();
        Set<String> keep = kept(), now = playing();
        for (final HomeActivity.AppEntry e : apps()) {
            String why = spared(e.pkg, keep, now);
            LinearLayout r = new LinearLayout(tv.home);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(px(12), px(8), px(12), px(8));
            ImageView ic = new ImageView(tv.home);
            ic.setImageDrawable(e.icon);
            r.addView(ic, new LinearLayout.LayoutParams(px(40), px(40)));
            TextView n = label(e.label, 18, ink(), true, Gravity.START);
            n.setSingleLine(true);
            n.setPadding(px(12), 0, px(12), 0);
            r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView chip = label(why == null ? L10n.t("يُنظَّف") : why, 14, why == null ? sub() : (light() ? 0xFFFFFFFF : 0xFF1A1408), true, Gravity.CENTER);
            chip.setPadding(px(14), px(4), px(14), px(4));
            GradientDrawable cg = new GradientDrawable();
            cg.setCornerRadius(px(999));
            cg.setColor(why == null ? (light() ? 0x14000000 : 0x1AFFFFFF) : gold());
            chip.setBackground(cg);
            r.addView(chip);
            r.setLongClickable(true);
            r.setOnLongClickListener(v -> {
                Set<String> k = kept();
                if (!k.remove(e.pkg)) k.add(e.pkg);
                tv.home.prefs.edit().putStringSet(PREF_KEEP, k).apply();
                fillApps();
                return true;
            });
            CarUi.pressable(r, px(14));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(4);
            list.addView(r, lp);
        }
    }

    // ---------------------------------------------------------------- pieces

    private GradientDrawable card() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(light() ? 0xB3FFFFFF : 0x14FFFFFF);
        g.setCornerRadius(px(24));
        return g;
    }

    private TextView label(String s, float size, int color, boolean bold, int gravity) {
        TextView t = new TextView(tv.home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setGravity(gravity);
        return t;
    }

    private TextView pill(String s, boolean primary, View.OnClickListener click) {
        TextView t = label(s, 18, primary ? (light() ? 0xFFFFFFFF : 0xFF1A1408) : ink(), true, Gravity.CENTER);
        t.setPadding(px(22), 0, px(22), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? gold() : (light() ? 0x14000000 : 0x1AFFFFFF));
        g.setCornerRadius(px(999));
        t.setBackground(g);
        t.setClickable(true);
        t.setOnClickListener(click);
        CarUi.pressable(t, px(999));
        return t;
    }

    /** The ring: how much of the memory is in use. */
    private final class Gauge extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
                big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float used;
        private String value = "", caption = "";

        Gauge(Context c) {
            super(c);
            track.setStyle(Paint.Style.STROKE);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
            big.setTextAlign(Paint.Align.CENTER);
            small.setTextAlign(Paint.Align.CENTER);
            big.setTypeface(Fonts.of(700));
            small.setTypeface(Fonts.of(400));
        }

        void set(float used, String value, String caption) {
            this.used = Math.max(0f, Math.min(1f, used));
            this.value = value;
            this.caption = caption;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()), w = s * 0.08f;
            box.set((getWidth() - s) / 2f + w, (getHeight() - s) / 2f + w, (getWidth() + s) / 2f - w, (getHeight() + s) / 2f - w);
            track.setStrokeWidth(w);
            track.setColor(light() ? 0x1A000000 : 0x1AFFFFFF);
            arc.setStrokeWidth(w);
            arc.setColor(used > 0.85f ? 0xFFE0635A : gold());
            c.drawArc(box, 0, 360, false, track);
            c.drawArc(box, -90, 360 * used, false, arc);
            big.setColor(ink());
            big.setTextSize(s * 0.24f);
            small.setColor(sub());
            small.setTextSize(s * 0.08f);
            c.drawText(value, getWidth() / 2f, getHeight() / 2f + s * 0.06f, big);
            c.drawText(caption, getWidth() / 2f, getHeight() / 2f + s * 0.2f, small);
        }
    }
}
