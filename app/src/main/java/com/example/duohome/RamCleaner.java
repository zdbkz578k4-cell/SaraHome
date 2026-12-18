package com.example.duohome;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.MetricAffectingSpan;
import android.text.style.RelativeSizeSpan;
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
 *
 * 5.3.0-car: the page in two parts: a dark card with the ring of the memory in use and the button, and the apps as
 * tiles in two groups, those to be closed and those left alone (each with why).
 */
final class RamCleaner {
    static final String PREF_KEEP = "ram_keep";
    private static final String[] NAV = {"com.google.android.apps.maps", "com.waze", "com.here.app.maps", "ru.yandex.yandexnavi"};
    /** Why an app is left alone: not at all (it is closed), Sara Home, playing now, navigation, protected. */
    private static final int CLOSED = 0, SELF = 1, PLAYING = 2, NAVIGATION = 3, KEPT = 4;

    private final CarHome tv;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout page;
    private Gauge gauge;
    private TextView freeLine, result, buttonText;
    private LinearLayout list;
    private boolean busy;
    private int toClose;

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
        return light() ? 0xFF0F172A : 0xFFFFFFFF;
    }

    private int sub() {
        return light() ? 0xFF64748B : 0xFF9CC3D5;
    }

    private int panel() {
        return light() ? 0xFFFFFFFF : 0xE0061E2F;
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

    /** Why an app is left alone, or {@link #CLOSED} when it will be cleaned. */
    private int why(String pkg, Set<String> keep, Set<String> now) {
        if (pkg.equals(tv.home.getPackageName())) return SELF;
        if (now.contains(pkg)) return PLAYING;
        for (String n : NAV) if (n.equals(pkg)) return NAVIGATION;
        if (keep.contains(pkg)) return KEPT;
        return CLOSED;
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
            if (why(e.pkg, keep, now) == CLOSED && !pkgs.contains(e.pkg)) pkgs.add(e.pkg);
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
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                light() ? new int[]{0xFFF3F6FA, 0xFFE6ECF3} : new int[]{0xFF0B3B5C, 0xFF0E7490}));
        page.setClickable(true);
        page.setLayoutDirection(L10n.dir());
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(22), px(24), px(20));

        // The head: the badge and the title, and the round close button.
        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(tv.home);
        badge.setScaleType(ImageView.ScaleType.CENTER);
        badge.setImageDrawable(new DeckIcon(tv.home, DeckIcon.FLASH, 0xFFFFFFFF, px(28)));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFFB7185, 0xFFE11D48});
        bg.setCornerRadius(px(16));
        badge.setBackground(bg);
        head.addView(badge, new LinearLayout.LayoutParams(px(48), px(48)));
        TextView title = label(L10n.t("تنظيف الذاكرة"), 28, ink(), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.setMarginStart(px(14));
        head.addView(title, tl);
        ImageView close = new ImageView(tv.home);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setImageDrawable(new DeckIcon(tv.home, DeckIcon.CLOSE, sub(), px(24)));
        close.setBackground(round(panel(), px(999)));
        if (light()) close.setElevation(px(3));
        close.setContentDescription(L10n.t("إغلاق"));
        close.setClickable(true);
        close.setOnClickListener(v -> close());
        CarUi.pressable(close, px(999));
        head.addView(close, new LinearLayout.LayoutParams(px(52), px(52)));
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout main = new LinearLayout(tv.home);
        main.setPadding(0, px(16), 0, 0);

        // The dark card: the ring, what is free, what was freed, and the button. Dark in both looks, like the
        // home's player.
        LinearLayout hero = new LinearLayout(tv.home);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(px(28), px(14), px(28), px(26));
        GradientDrawable hb = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF0E2A44, 0xFF061524, 0xFF040B14});
        hb.setCornerRadius(px(30));
        hero.setBackground(hb);
        hero.setElevation(px(8));
        gauge = new Gauge(tv.home);
        hero.addView(gauge, new LinearLayout.LayoutParams(px(300), px(300)));
        freeLine = label("", 19, 0xD9FFFFFF, false);
        freeLine.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
        fl.topMargin = -px(16);
        hero.addView(freeLine, fl);
        result = label("", 17, 0xFF86EFAC, true);
        result.setGravity(Gravity.CENTER);
        result.setPadding(px(18), 0, px(18), 0);
        result.setCompoundDrawablesRelative(sized(new DeckIcon(tv.home, DeckIcon.CHECK, 0xFF86EFAC, px(20))), null, null, null);
        result.setCompoundDrawablePadding(px(8));
        result.setBackground(round(0x294ADE80, px(999)));
        result.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, px(40));
        rl.topMargin = px(12);
        hero.addView(result, rl);
        hero.addView(new View(tv.home), new LinearLayout.LayoutParams(1, 0, 1f));
        FrameLayout button = new FrameLayout(tv.home);
        GradientDrawable gb = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF22D3EE, 0xFF3B82F6});
        gb.setCornerRadius(px(999));
        button.setBackground(gb);
        button.setElevation(px(6));
        button.setClickable(true);
        button.setOnClickListener(v -> run());
        CarUi.pressable(button, px(999));
        buttonText = label("", 24, 0xFFFFFFFF, true);
        buttonText.setSingleLine(true);
        buttonText.setCompoundDrawablesRelative(sized(new DeckIcon(tv.home, DeckIcon.FLASH, 0xFFFFFFFF, px(30))), null, null, null);
        buttonText.setCompoundDrawablePadding(px(10));
        button.addView(buttonText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        hero.addView(button, new LinearLayout.LayoutParams(-1, px(76)));
        main.addView(hero, new LinearLayout.LayoutParams(px(430), -1));

        // The apps: those to be closed and those left alone, and how to protect one.
        LinearLayout side = new LinearLayout(tv.home);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(px(22), px(16), px(22), px(16));
        side.setBackground(round(panel(), px(30)));
        if (light()) side.setElevation(px(4));
        ScrollView scroll = new ScrollView(tv.home);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(tv.home);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        side.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        View rule = new View(tv.home);
        rule.setBackgroundColor(light() ? 0x120F172A : 0x14FFFFFF);
        LinearLayout.LayoutParams ru = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        ru.topMargin = px(10);
        side.addView(rule, ru);
        TextView hint = label(L10n.t("اضغط ضغطة طويلة على أي تطبيق لحمايته من التنظيف أو لإلغاء حمايته"), 15, sub(), false);
        hint.setCompoundDrawablesRelative(sized(new DeckIcon(tv.home, DeckIcon.SHIELD, sub(), px(20))), null, null, null);
        hint.setCompoundDrawablePadding(px(10));
        hint.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = px(10);
        side.addView(hint, hl);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -1, 1f);
        sl.setMarginStart(px(16));
        main.addView(side, sl);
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
        gauge.set(used, Math.round(used * 100) + "%");
        SpannableStringBuilder s = new SpannableStringBuilder(L10n.t("المتاح") + " ");
        int from = s.length();
        s.append(size(m[0]));
        s.setSpan(new Face(Fonts.of(700)), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(0xFFFFFFFF), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.append(" ").append(L10n.t("من")).append(" ").append(size(m[1]));
        freeLine.setText(s);
    }

    private void button() {
        if (busy) {
            buttonText.setText(L10n.t("جارٍ التنظيف…"));
            return;
        }
        SpannableStringBuilder s = new SpannableStringBuilder(L10n.t("نظّف الآن"));
        if (toClose > 0) {
            int from = s.length();
            s.append("  ·  ").append(count(toClose));
            s.setSpan(new RelativeSizeSpan(0.72f), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new Face(Fonts.of(400)), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(0xDDFFFFFF), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        buttonText.setText(s);
    }

    /** "6 apps", with the Arabic forms for one, two, three to ten, and eleven on. */
    private static String count(int n) {
        if (n == 1) return "1 " + L10n.t("تطبيق");
        if (n == 2) return L10n.t("تطبيقان");
        return n + " " + L10n.t(n <= 10 ? "تطبيقات" : "تطبيقًا");
    }

    private void run() {
        if (busy) return;
        result.setVisibility(View.INVISIBLE);
        clean(freed -> {
            if (page == null) return;
            button();
            refresh();
            result.setText(freed >= 1024L * 1024L ? L10n.t("حُرِّر") + " " + size(freed) : L10n.t("الذاكرة نظيفة أصلًا"));
            result.setVisibility(View.VISIBLE);
        });
        button();
    }

    private void fillApps() {
        list.removeAllViews();
        Set<String> keep = kept(), now = playing();
        List<HomeActivity.AppEntry> closed = new ArrayList<>(), left = new ArrayList<>();
        List<Integer> reasons = new ArrayList<>();
        for (HomeActivity.AppEntry e : apps()) {
            int w = why(e.pkg, keep, now);
            if (w == CLOSED) {
                closed.add(e);
            } else {
                left.add(e);
                reasons.add(w);
            }
        }
        toClose = closed.size();
        if (!closed.isEmpty()) {
            section(L10n.t("ستُغلق"), closed.size(), false, L10n.t("يُغلق ما يعمل منها في الخلفية"), px(4));
            grid(closed, null);
        }
        if (!left.isEmpty()) {
            section(L10n.t("لا تُلمس"), left.size(), true, L10n.t("تبقى تعمل كما هي"), closed.isEmpty() ? px(4) : px(18));
            grid(left, reasons);
        }
        button();
    }

    private void section(String name, int n, boolean green, String note, int top) {
        LinearLayout row = new LinearLayout(tv.home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label(name, 20, ink(), true));
        TextView c = label(String.valueOf(n), 15, green ? (light() ? 0xFF16A34A : 0xFF86EFAC) : (light() ? 0xFFE11D48 : 0xFFFDA4AF), true);
        c.setGravity(Gravity.CENTER);
        c.setMinWidth(px(30));
        c.setPadding(px(9), 0, px(9), 0);
        c.setBackground(round(green ? 0x2622C55E : 0x24F43F5E, px(999)));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, px(28));
        cl.setMarginStart(px(10));
        row.addView(c, cl);
        TextView t = label(note, 15, sub(), false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(12));
        row.addView(t, nl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = top;
        list.addView(row, lp);
    }

    /** Three tiles to a row; {@code reasons} is null for the apps to be closed (each then has a red dot). */
    private void grid(List<HomeActivity.AppEntry> apps, List<Integer> reasons) {
        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(tv.home);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(66));
                lp.topMargin = px(10);
                list.addView(row, lp);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % 3 > 0) cl.setMarginStart(px(10));
            row.addView(tile(apps.get(i), reasons == null ? CLOSED : reasons.get(i)), cl);
        }
        if (row != null) {
            for (int i = apps.size() % 3; i > 0 && i < 3; i++) {
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
                cl.setMarginStart(px(10));
                row.addView(new View(tv.home), cl);
            }
        }
    }

    private View tile(final HomeActivity.AppEntry e, int why) {
        LinearLayout t = new LinearLayout(tv.home);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(px(12), 0, px(12), 0);
        t.setBackground(round(light() ? 0xFFF1F5F9 : 0x12FFFFFF, px(18)));
        ImageView ic = new ImageView(tv.home);
        ic.setImageDrawable(tv.home.shownIcon(e));
        t.addView(ic, new LinearLayout.LayoutParams(px(42), px(42)));
        TextView n = label(e.label, 17, ink(), true);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(12));
        nl.setMarginEnd(px(8));
        t.addView(n, nl);
        if (why == CLOSED) {
            View dot = new View(tv.home);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(0xFFF43F5E);
            dot.setBackground(d);
            t.addView(dot, new LinearLayout.LayoutParams(px(10), px(10)));
        } else {
            t.addView(chip(why));
        }
        t.setContentDescription(e.label);
        t.setLongClickable(true);
        t.setOnLongClickListener(v -> {
            Set<String> k = kept();
            if (!k.remove(e.pkg)) k.add(e.pkg);
            tv.home.prefs.edit().putStringSet(PREF_KEEP, k).apply();
            fillApps();
            return true;
        });
        CarUi.pressable(t, px(18));
        return t;
    }

    /** Why an app is left alone, in its colour: protected green, playing blue, navigation cyan, Sara Home violet. */
    private TextView chip(int why) {
        String text;
        int fg, back;
        boolean day = light();
        switch (why) {
            case SELF:
                text = L10n.t("سارة هوم");
                fg = day ? 0xFF7C3AED : 0xFFC4B5FD;
                back = 0x298B5CF6;
                break;
            case PLAYING:
                text = L10n.t("يشغّل الآن");
                fg = day ? 0xFF2563EB : 0xFF93C5FD;
                back = 0x263B82F6;
                break;
            case NAVIGATION:
                text = L10n.t("ملاحة");
                fg = day ? 0xFF0891B2 : 0xFF67E8F9;
                back = 0x2606B6D4;
                break;
            default:
                text = L10n.t("محمي");
                fg = day ? 0xFF16A34A : 0xFF86EFAC;
                back = 0x2622C55E;
                break;
        }
        TextView c = label(text, 13, fg, true);
        c.setSingleLine(true);
        c.setGravity(Gravity.CENTER);
        c.setPadding(px(10), px(5), px(10), px(5));
        c.setBackground(round(back, px(999)));
        if (why == KEPT) {
            c.setCompoundDrawablesRelative(sized(new DeckIcon(tv.home, DeckIcon.SHIELD, fg, px(14))), null, null, null);
            c.setCompoundDrawablePadding(px(5));
        }
        return c;
    }

    // ---------------------------------------------------------------- pieces

    private static GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private static DeckIcon sized(DeckIcon d) {
        d.setBounds(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
        return d;
    }

    private TextView label(String s, float size, int color, boolean bold) {
        TextView t = new TextView(tv.home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        return t;
    }

    /** A run of text in another of the home's faces (TypefaceSpan takes a face only from Android 9). */
    private static final class Face extends MetricAffectingSpan {
        private final Typeface face;

        Face(Typeface face) {
            this.face = face;
        }

        @Override
        public void updateMeasureState(TextPaint p) {
            p.setTypeface(face);
        }

        @Override
        public void updateDrawState(TextPaint p) {
            p.setTypeface(face);
        }
    }

    /**
     * The ring of the memory in use, in light from teal to blue (amber to rose past 85%), with its glow. The ring is
     * drawn in software into a bitmap: the emulator's GPU fails on gradient shaders.
     */
    private final class Gauge extends View {
        private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap art;
        private float used;
        private String value = "";

        Gauge(Context c) {
            super(c);
            big.setTextAlign(Paint.Align.CENTER);
            small.setTextAlign(Paint.Align.CENTER);
            big.setTypeface(Fonts.of(700));
            small.setTypeface(Fonts.of(400));
            big.setColor(0xFFFFFFFF);
            small.setColor(0xB3FFFFFF);
        }

        void set(float used, String value) {
            this.used = Math.max(0f, Math.min(1f, used));
            this.value = value;
            art = null;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            art = null;
        }

        private Bitmap art() {
            int w = getWidth(), h = getHeight();
            if (art != null || w <= 0 || h <= 0) return art;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            float s = Math.min(w, h), cx = w / 2f, cy = h / 2f, r = s * 0.36f;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float glowR = s * 0.5f;
            p.setShader(new RadialGradient(cx, cy, glowR, new int[]{0x4722D3EE, 0x0022D3EE}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, glowR, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s * 0.067f);
            p.setColor(0x14FFFFFF);
            c.drawCircle(cx, cy, r, p);
            if (used > 0.004f) {
                int[] cols = used > 0.85f ? new int[]{0xFFFCD34D, 0xFFF59E0B, 0xFFF43F5E} : new int[]{0xFF5EEAD4, 0xFF22D3EE, 0xFF3B82F6};
                p.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, cols, null, Shader.TileMode.CLAMP));
                p.setStrokeCap(Paint.Cap.ROUND);
                RectF box = new RectF(cx - r, cy - r, cx + r, cy + r);
                Paint glow = new Paint(p);
                glow.setMaskFilter(new BlurMaskFilter(s * 0.025f, BlurMaskFilter.Blur.NORMAL));
                glow.setAlpha(180);
                c.drawArc(box, -90, 360 * used, false, glow);
                c.drawArc(box, -90, 360 * used, false, p);
            }
            art = b;
            return b;
        }

        @Override
        protected void onDraw(Canvas c) {
            Bitmap b = art();
            if (b != null) c.drawBitmap(b, 0, 0, null);
            float s = Math.min(getWidth(), getHeight()), cx = getWidth() / 2f, cy = getHeight() / 2f;
            big.setTextSize(s * 0.227f);
            small.setTextSize(s * 0.063f);
            c.drawText(value, cx, cy + s * 0.03f, big);
            c.drawText(L10n.t("من الذاكرة مستخدمة"), cx, cy + s * 0.15f, small);
        }
    }
}
