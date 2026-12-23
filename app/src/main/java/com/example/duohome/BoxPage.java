package com.example.duohome;

import android.animation.ObjectAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 5.6.0-car: «تطوير العلبة», from the quick menu: links Sara Home to the box once (wireless, or with a computer's one
 * command), then changes what no screen of the box offers ({@link BoxTweaks}) and stops the company's spare apps
 * ({@link BoxApps}). What could take the picture or the touch away goes back by itself unless the driver says all is
 * well within thirty seconds.
 */
final class BoxPage {
    private static final int TWEAKS = 0, APPS = 1;

    private final CarHome tv;
    private final PageKit kit;
    private final BoxLink box;
    final BoxTweaks tweaks;
    private final BoxApps apps;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout page;
    private LinearLayout card, panel;
    private View dialog;
    private int tab;
    private boolean cable, busy, askedOver, askedNotes;
    private volatile boolean cablePort;
    private String shown = "";
    private List<BoxApps.App> list;
    private boolean measured;
    private String heat;
    private TextView heatText;

    BoxPage(CarHome tv) {
        this.tv = tv;
        kit = new PageKit(tv);
        box = BoxLink.get(tv.home);
        tweaks = new BoxTweaks(box);
        apps = new BoxApps(box);
        prefs = box.prefs;
        cable = !BoxLink.canWireless();
    }

    private int px(float v) {
        return kit.px(v);
    }

    private boolean day() {
        return kit.light();
    }

    private int accent() {
        return day() ? 0xFF4F46E5 : 0xFFC7D2FE;
    }

    private int accentGround() {
        return day() ? 0x1C4F46E5 : 0x33818CF8;
    }

    private void toast(String s) {
        L10n.toast(tv.home, L10n.t(s), Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- the page

    void open() {
        if (page != null) close();
        page = kit.page();
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(22), px(24), px(24));
        col.setClipToPadding(false); // the cards' shadows
        col.addView(kit.head(DeckIcon.CHIP, 0xFF818CF8, 0xFF4338CA, L10n.t("تطوير العلبة"), null, 0, this::close),
                new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(tv.home);
        row.setPadding(0, px(16), 0, 0);
        card = new LinearLayout(tv.home);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(px(26), px(24), px(26), px(24));
        card.setElevation(px(8));
        row.addView(card, new LinearLayout.LayoutParams(px(392), -1));
        panel = kit.panelBox();
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -1, 1f);
        pl.setMarginStart(px(16));
        row.addView(panel, pl);
        col.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
        kit.show(page);
        box.watch(changed);
        fill();
        poll.run();
        if (box.linked()) connect();
    }

    void close() {
        if (page == null) return;
        box.unwatch(changed);
        main.removeCallbacksAndMessages(null);
        tv.view.removeView(page);
        page = null;
        dialog = null;
        heatText = null;
        busy = false;
        shown = "";
    }

    void back() {
        if (dialog != null && prefs.contains("guard")) return; // the question waits for its answer, or for its time
        if (dialog != null) dismiss();
        else close();
    }

    boolean showing() {
        return page != null;
    }

    /** Back on the home: from the settings with the link half done, or simply again. */
    void resumed() {
        tweaks.night(tv.theme.light);
        if (page != null) {
            BoxPad.close();
            fill();
        }
    }

    private final Runnable changed = () -> {
        if (page != null) fill();
    };

    private void connect() {
        box.open(ok -> {
            if (page == null) return;
            fill();
            if (ok) {
                readHeat();
                if (tab == APPS) measure();
            }
        });
    }

    private void fill() {
        if (page == null) return;
        card.removeAllViews();
        panel.removeAllViews();
        heatText = null;
        boolean linked = box.linked();
        int top = linked && tab == APPS ? 0xFF3B1B38 : 0xFF292C66;
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, 0xFF0F1A33, 0xFF050913});
        g.setCornerRadius(px(30));
        card.setBackground(g);
        shown = steps();
        if (!linked) {
            linkCard();
            linkPanel();
        } else {
            panel.addView(tabs(new int[]{DeckIcon.SLIDERS, DeckIcon.APPS},
                    new String[]{L10n.t("التعديلات"), L10n.t("تطبيقات الشركة")}, tab, i -> {
                        tab = i;
                        fill();
                        if (i == APPS && list == null) load();
                    }), new LinearLayout.LayoutParams(-1, px(54)));
            if (tab == TWEAKS) {
                boxCard();
                tweaksPanel();
            } else {
                appsCard();
                appsPanel();
            }
        }
    }

    // ---------------------------------------------------------------- the first linking

    /** What the box's settings say, as one word: the page is drawn again only when it changes. */
    private String steps() {
        return box.linked() + "," + box.state() + "," + box.developer() + "," + box.wirelessOn() + "," + box.cableOn() + "," + cablePort;
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (page == null) return;
            if (!box.linked()) {
                Net.run("box port", () -> cablePort = BoxFinder.isOpen(BoxLink.CABLE_PORT));
                if (!steps().equals(shown)) fill();
            }
            main.postDelayed(this, 1500);
        }
    };

    /** The step the driver is at, 0 to 2. */
    private int step() {
        if (!box.developer()) return 0;
        if (cable) return cablePort ? 2 : box.cableOn() ? 2 : 1;
        return box.wirelessOn() ? 2 : 1;
    }

    private void linkCard() {
        boolean wait = box.state() == BoxLink.OPENING;
        card.addView(pill(wait ? DeckIcon.LINK : DeckIcon.LINK_OFF, L10n.t(wait ? "جارٍ الربط…" : "غير مربوطة بعد"), 0xCCFFFFFF, 0x1FFFFFFF));
        ImageView big = kit.icon(DeckIcon.CHIP, 0xFFC7D2FE, 60);
        big.setBackground(PageKit.round(0x1AFFFFFF, px(30)));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(px(112), px(112));
        bl.topMargin = px(20);
        bl.bottomMargin = px(16);
        card.addView(big, bl);
        card.addView(center(L10n.t("اربط سارة هوم بالعلبة"), 25, 0xFFFFFFFF, true));
        TextView p = center(L10n.t("الربط يسمح لها بضبط ما لا يُفتح من الشاشة:\nالسرعة، والصلاحيات، وتطبيقات الشركة."), 17, 0xADFFFFFF, false);
        p.setLineSpacing(0, 1.25f);
        card.addView(p, top(6));
        String says = cable ? L10n.t("الربط بأمر واحد من حاسوب")
                : L10n.t("أندرويد") + " " + Build.VERSION.RELEASE + " " + L10n.t("يدعم الربط بلا حاسوب");
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, px(34));
        sl.topMargin = px(18);
        card.addView(pill(cable ? DeckIcon.CABLE : DeckIcon.CHECK, says, 0xFF86EFAC, 0x2B22C55E), sl);
        space(card);
        boolean now = cable && step() == 2;
        View b = button(now ? DeckIcon.CABLE : -1, L10n.t(now ? "اربط الآن" : "افتح الإعداد"), 0xFFFFFFFF, null, this::nextStep);
        GradientDrawable g = new GradientDrawable(L10n.rtl() ? GradientDrawable.Orientation.RIGHT_LEFT : GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFF6366F1, 0xFF22D3EE});
        g.setCornerRadius(px(999));
        b.setBackground(g);
        card.addView(b, new LinearLayout.LayoutParams(-1, px(68)));
    }

    private void linkPanel() {
        if (BoxLink.canWireless()) {
            panel.addView(tabs(new int[]{DeckIcon.WIFI, DeckIcon.CABLE}, new String[]{L10n.t("لاسلكي"), L10n.t("عبر USB")},
                    cable ? 1 : 0, i -> {
                        cable = i == 1;
                        fill();
                    }), new LinearLayout.LayoutParams(-1, px(54)));
        }
        panel.addView(section(L10n.t("ثلاث خطوات"), null, 0, L10n.t(cable ? "الأمر يُعاد بعد كل إطفاء" : "مرة واحدة فقط")), sectionTop());
        int at = step();
        step(0, at, L10n.t("خيارات المطوّرين"), L10n.t("سبع لمسات على «رقم الإصدار» في صفحة «حول الجهاز»"));
        if (cable) {
            step(1, at, L10n.t("تصحيح أخطاء USB"), L10n.t("شغّله من خيارات المطوّرين"));
            step(2, at, L10n.t("أمر واحد من الحاسوب"), cablePort ? L10n.t("وصل الأمر. اضغط «اربط الآن» ثم وافق على سؤال أندرويد")
                    : L10n.t("وصّل العلبة بالكابل واكتب فيه:") + " \u2066adb tcpip 5555\u2069");
        } else {
            step(1, at, L10n.t("تصحيح الأخطاء اللاسلكي"), L10n.t("شغّله من الإعدادات والعلبة على شبكة واي فاي"));
            step(2, at, L10n.t("رمز الربط"), L10n.t("ستة أرقام تظهر في الإعدادات، وتكتبها في نافذة صغيرة أو في الإشعار"));
        }
        kit.hint(panel, DeckIcon.SHIELD, L10n.t("الربط بين سارة هوم والعلبة فقط، ولا يخرج منه شيء إلى الإنترنت · تلغيه متى شئت"));
    }

    private void step(int n, int at, String title, String text) {
        LinearLayout t = new LinearLayout(tv.home);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(px(22), 0, px(22), 0);
        GradientDrawable bg = PageKit.round(n == at ? 0x336366F1 : kit.tile(), px(22));
        if (n == at) bg.setStroke(px(2), 0xFF818CF8);
        t.setBackground(bg);
        View num;
        if (n < at) {
            num = kit.icon(DeckIcon.CHECK, kit.tone(PageKit.GREEN), 30);
            num.setBackground(PageKit.round(PageKit.toneGround(PageKit.GREEN), px(99)));
        } else {
            TextView v = center(String.valueOf(n + 1), 24, n == at ? 0xFFFFFFFF : kit.sub(), true);
            v.setBackground(n == at ? PageKit.gradient(0xFF818CF8, 0xFF4338CA, px(99)) : PageKit.round(day() ? 0xFFE2E8F0 : 0x47000000, px(99)));
            num = v;
        }
        t.addView(num, new LinearLayout.LayoutParams(px(54), px(54)));
        t.addView(two(title, 20, text, 16, kit.sub()), grow(18));
        t.addView(kit.label(L10n.t(n < at ? "تمّت" : n == at ? "الآن" : "بعدها"), 16,
                n < at ? kit.tone(PageKit.GREEN) : n == at ? accent() : kit.sub(), true));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, 0, 1f);
        l.topMargin = px(10);
        panel.addView(t, l);
    }

    private void nextStep() {
        int at = step();
        android.util.Log.i("SaraHome", "box: step " + at + (cable ? " cable" : " wireless"));
        if (at == 0) {
            toast("المس «رقم الإصدار» سبع مرات، ثم ارجع");
            settings(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS));
        } else if (cable && at == 1) {
            settings(developer("enable_adb"));
        } else if (cable) {
            if (!cablePort) {
                toast("لم يصل أمر الحاسوب بعد");
                return;
            }
            toast("سيسألك أندرويد: فعّل «السماح دائمًا» ثم وافق");
            box.cable(ok -> linkedNow(ok, "لم يوافق أندرويد على الربط"));
        } else if (!askedOver && !Settings.canDrawOverlays(tv.home)) {
            askedOver = true;
            toast("اسمح لـ سارة هوم بالظهور فوق التطبيقات لتكتب الرمز، ثم ارجع");
            settings(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + tv.home.getPackageName())));
        } else if (!BoxPad.mayNotify(tv.home) && !(askedNotes && Settings.canDrawOverlays(tv.home))) {
            // Many boxes' settings hide every window over them (Android 12 and later): the notification is then the way.
            askedNotes = true;
            toast("اسمح بإشعارات سارة هوم لتكتب الرمز فيها، ثم ارجع");
            settings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, tv.home.getPackageName()));
        } else {
            settings(developer("toggle_adb_wireless"));
            BoxPad.show(tv.home);
        }
    }

    /**
     * Android's developer options, at one of their rows. Until its settings have been opened once with the options on,
     * Android answers with an empty page that closes at once; the settings themselves are opened then.
     */
    private Intent developer(String row) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key", row);
        android.content.pm.ResolveInfo r = tv.home.getPackageManager().resolveActivity(i, 0);
        if (r == null || !r.activityInfo.name.endsWith("DisabledActivity")) return i;
        toast("افتح «النظام» ثم «خيارات المطوّرين»");
        return new Intent(Settings.ACTION_SETTINGS);
    }

    /** In a task of their own, as the home opens every app: the way back is then the home button too. */
    private void settings(Intent i) {
        try {
            tv.home.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            android.util.Log.w("SaraHome", "box: settings: " + e);
            try {
                tv.home.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception none) {
                toast("لا توجد إعدادات على العلبة لهذا");
            }
        }
    }

    private void linkedNow(boolean ok, String why) {
        if (!ok) toast(why);
        if (page == null) return;
        fill();
        if (ok) readHeat();
    }

    // ---------------------------------------------------------------- the box's card

    private View statePill() {
        int s = box.state();
        TextView p = s == BoxLink.LIVE ? pill(DeckIcon.LINK, L10n.t("مربوطة"), 0xFF86EFAC, 0x3322C55E)
                : s == BoxLink.OPENING ? pill(DeckIcon.LINK, L10n.t("جارٍ الاتصال…"), 0xFFC7D2FE, 0x33818CF8)
                : pill(DeckIcon.LINK_OFF, L10n.t("غير متصلة · أعد الاتصال"), 0xFFFCD34D, 0x33F59E0B);
        p.setClickable(true);
        CarUi.pressable(p, px(99));
        p.setOnClickListener(v -> {
            if (box.state() == BoxLink.LIVE) {
                ask(L10n.t("إلغاء الربط؟"), L10n.t("التعديلات تبقى كما هي، ولا تقدر سارة هوم على تغييرها حتى تربطها من جديد."),
                        DeckIcon.LINK_OFF, L10n.t("ألغِ الربط"), 0xFFE11D48, 0xFFFFFFFF, () -> box.forget(this::fill), -1, L10n.t("رجوع"), null);
            } else if (box.state() == BoxLink.CLOSED) {
                box.open(ok -> {
                    if (!ok) toast("تعذّر الاتصال: شغّل «تصحيح الأخطاء اللاسلكي» والعلبة على واي فاي");
                    linkedNow(ok, "");
                });
            }
        });
        return p;
    }

    private void boxCard() {
        card.addView(statePill());
        ImageView big = kit.icon(DeckIcon.CHIP, 0xFFFFFFFF, 52);
        big.setBackground(PageKit.gradient(0xFF818CF8, 0xFF4338CA, px(27)));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(px(96), px(96));
        bl.topMargin = px(16);
        bl.bottomMargin = px(12);
        card.addView(big, bl);
        TextView n = center(name(), 25, 0xFFFFFFFF, true);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(n);
        card.addView(center(L10n.t("أندرويد") + " " + Build.VERSION.RELEASE, 17, 0xADFFFFFF, false), top(2));

        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) tv.home.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        StatFs disk = new StatFs(Environment.getDataDirectory().getPath());
        long min = SystemClock.elapsedRealtime() / 60000L;
        LinearLayout a = new LinearLayout(tv.home), b = new LinearLayout(tv.home);
        stat(a, DeckIcon.SPEED, L10n.t("الذاكرة المتاحة"), of(m.availMem, whole(m.totalMem)));
        stat(a, DeckIcon.DISK, L10n.t("التخزين المتاح"), of(disk.getAvailableBytes(), whole(disk.getTotalBytes())));
        heatText = stat(b, DeckIcon.HEAT, L10n.t("الحرارة"), heat == null ? "—" : heat);
        stat(b, DeckIcon.CLOCK, L10n.t("تعمل منذ"), L10n.local((min >= 60 ? min / 60 + " " + L10n.t("س") + " " + L10n.t("و") : "")
                + min % 60 + " " + L10n.t("د")));
        card.addView(a, statRow(16));
        card.addView(b, statRow(10));
        space(card);
        card.addView(button(DeckIcon.REPORT, L10n.t("تقرير عن حالة العلبة"), 0xFFFFFFFF, PageKit.round(0x1AFFFFFF, px(99)), this::report),
                new LinearLayout.LayoutParams(-1, px(60)));
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-1, px(60));
        ul.topMargin = px(10);
        card.addView(button(DeckIcon.UNDO, L10n.t("تراجع عن كل التعديلات"), 0xFFFDA4AF, PageKit.round(0x2BF43F5E, px(99)), this::undoAll), ul);
    }

    private String name() {
        String n = Settings.Global.getString(tv.home.getContentResolver(), "device_name");
        return n == null || n.trim().isEmpty() ? Build.MODEL : n.trim();
    }

    /** The size on the box's label: Android counts a little less. */
    private static int whole(long bytes) {
        double gb = bytes / 1e9;
        for (int s : new int[]{1, 2, 3, 4, 6, 8, 12, 16, 32, 64, 128, 256, 512}) if (gb <= s * 1.09) return s;
        return (int) Math.round(gb);
    }

    private static String of(long free, int all) {
        double gb = free / (1024.0 * 1024 * 1024);
        String f = gb >= 10 ? String.valueOf(Math.round(gb)) : String.format(java.util.Locale.US, "%.1f", gb);
        return L10n.local(f + " " + L10n.t("من") + " " + all + " " + L10n.t("ج.ب"));
    }

    private LinearLayout.LayoutParams statRow(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = px(top);
        return l;
    }

    private TextView stat(LinearLayout row, int icon, String title, String value) {
        LinearLayout s = new LinearLayout(tv.home);
        s.setOrientation(LinearLayout.VERTICAL);
        s.setPadding(px(14), px(9), px(12), px(9));
        s.setBackground(PageKit.round(0x12FFFFFF, px(16)));
        TextView t = one(kit.label(title, 14, 0x9EFFFFFF, false));
        t.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(tv.home, icon, 0x9EFFFFFF, px(17))), null, null, null);
        t.setCompoundDrawablePadding(px(6));
        s.addView(t);
        TextView v = one(kit.label(value, 18, 0xFFFFFFFF, true));
        s.addView(v);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
        if (row.getChildCount() > 0) l.setMarginStart(px(10));
        row.addView(s, l);
        return v;
    }

    /** The box's heat, which Android tells only over the line: its skin, or else its hottest processor. */
    private void readHeat() {
        box.run(b -> {
            String s = b.sh("dumpsys thermalservice; for f in /sys/class/thermal/thermal_zone*/temp; do echo \"zone $(cat $f 2>/dev/null)\"; done").out;
            int from = s.indexOf("Current temperatures from HAL");
            float skin = 0, cpu = 0;
            Matcher m = Pattern.compile("mValue=([\\d.]+), mType=(\\d+)").matcher(from < 0 ? s : s.substring(from));
            while (m.find()) {
                float v = Float.parseFloat(m.group(1));
                if (v < 10 || v > 120) continue;
                if ("3".equals(m.group(2))) skin = Math.max(skin, v);
                if ("0".equals(m.group(2))) cpu = Math.max(cpu, v);
            }
            m = Pattern.compile("zone (\\d+)").matcher(s);
            float zone = 0;
            while (m.find()) {
                float v = Float.parseFloat(m.group(1)) / 1000f;
                if (v >= 10 && v <= 120) zone = Math.max(zone, v);
            }
            float v = skin > 0 ? skin : cpu > 0 ? cpu : zone;
            return v > 0 ? Math.round(v) : null;
        }, v -> {
            if (v == null) return;
            heat = L10n.local(v + " " + L10n.t("درجة"));
            if (heatText != null) heatText.setText(heat);
        });
    }

    private void report() {
        if (busy) return;
        busy = true;
        toast("جارٍ كتابة التقرير…");
        BoxReport.make(box, f -> {
            busy = false;
            if (page == null) return;
            if (f == null) {
                failed();
                return;
            }
            ask(L10n.t("التقرير جاهز"), L10n.t("فيه الذاكرة والحرارة والأخطاء التي سجّلها أندرويد، بلا عناوين ولا أسماء شبكات. لا يُرسل إلا بيدك."),
                    DeckIcon.PHONE, L10n.t("إلى جوالي"), 0xFF22C55E, 0xFF052E16, () -> {
                        close();
                        tv.files.give(f);
                    }, DeckIcon.SHARE, L10n.t("مشاركة"), () -> share(f));
        });
    }

    private void share(File f) {
        Uri u = FileDrop.keep(tv.home, f, "text/plain");
        if (u == null) {
            toast("تعذّر حفظ التقرير");
            return;
        }
        toast("حُفظ التقرير في التنزيلات/SaraHome");
        try {
            tv.home.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), L10n.t("مشاركة")));
        } catch (Exception ignored) {
        }
    }

    private void undoAll() {
        if (busy) return;
        ask(L10n.t("تراجع عن كل التعديلات؟"), L10n.t("تعود العلبة كما كانت من الشركة، وتعمل التطبيقات المتوقفة. قد تُعاد سارة هوم مرة."),
                DeckIcon.UNDO, L10n.t("تراجع عن الكل"), 0xFFE11D48, 0xFFFFFFFF, () -> {
                    busy = true;
                    apps.startAll(a -> tweaks.undoAll(ok -> {
                        busy = false;
                        list = null;
                        if (!ok) failed();
                        else toast("عادت العلبة كما كانت");
                        fill();
                    }));
                }, -1, L10n.t("رجوع"), null);
    }

    private void failed() {
        toast(box.state() == BoxLink.LIVE ? "لم تقبل العلبة هذا التغيير"
                : "تعذّر الاتصال: شغّل «تصحيح الأخطاء اللاسلكي» والعلبة على واي فاي");
    }

    // ---------------------------------------------------------------- «التعديلات»

    private void tweaksPanel() {
        int n = tweaks.changed();
        panel.addView(section(L10n.t("التعديلات"), n + " " + L10n.t("مفعّلة"), PageKit.INDIGO, L10n.t("تبقى بعد إطفاء العلبة")), sectionTop());
        pair(122, choice(BoxTweaks.SPEED, DeckIcon.MOTION, L10n.t("سرعة الحركة"), "عادية", "أسرع", "فورية"),
                choice(BoxTweaks.SIZE, DeckIcon.ASPECT, L10n.t("حجم العرض"), "أصغر", "عادي", "أكبر"));
        pair(91, toggle(BoxTweaks.HOME, DeckIcon.HOME, "الواجهة الأساسية", L10n.t("سارة هوم بعد كل تشغيل")),
                toggle(BoxTweaks.RIGHTS, DeckIcon.KEY, "صلاحيات كاملة", L10n.local(L10n.t("بلا نوافذ سؤال") + " · " + tweaks.given()
                        + " " + L10n.t("من") + " " + BoxTweaks.RIGHTS_ALL)));
        pair(91, toggle(BoxTweaks.DEEP, DeckIcon.FLASH, "تنظيف أعمق", L10n.t("يُغلق التطبيق فعلًا ولا يعود وحده")),
                toggle(BoxTweaks.KEEP, DeckIcon.SHIELD, "لا تُغلق في الخلفية", L10n.t("الصوت والملاحة لا ينقطعان")));
        pair(91, toggle(BoxTweaks.NIGHT, DeckIcon.DAY_NIGHT, "الليل والنهار للنظام", L10n.t("كل التطبيقات تتبع سارة هوم")),
                toggle(BoxTweaks.UPDATE, DeckIcon.UPDATE, "التحديث بلا سؤال", L10n.t("النسخة الجديدة بلمسة واحدة")));
        kit.hint(panel, DeckIcon.UNDO, L10n.t("لكل تعديل رجعة: أطفئ زرّه فيعود كما كان من الشركة"));
    }

    private void pair(int weight, View a, View b) {
        LinearLayout r = new LinearLayout(tv.home);
        r.addView(a, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
        l.setMarginStart(px(10));
        r.addView(b, l);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, 0, weight);
        rl.topMargin = px(10);
        panel.addView(r, rl);
    }

    private View choice(final int which, int icon, String title, String... options) {
        LinearLayout t = new LinearLayout(tv.home);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(px(14), 0, px(14), 0);
        t.setBackground(PageKit.round(kit.tile(), px(18)));
        TextView h = one(kit.label(title, 17, kit.ink(), true));
        h.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(tv.home, icon, accent(), px(24))), null, null, null);
        h.setCompoundDrawablePadding(px(10));
        h.setGravity(Gravity.CENTER_VERTICAL);
        t.addView(h);
        LinearLayout o = new LinearLayout(tv.home);
        o.setPadding(px(4), px(4), px(4), px(4));
        o.setBackground(PageKit.round(day() ? 0xFFE2E8F0 : 0x47000000, px(14)));
        int now = tweaks.value(which);
        for (int i = 0; i < options.length; i++) {
            final int v = i;
            TextView s = center(L10n.t(options[i]), 16, i == now ? (day() ? 0xFF3730A3 : 0xFFFFFFFF) : kit.sub(), true);
            if (i == now) {
                s.setBackground(PageKit.round(day() ? 0xFFFFFFFF : 0xFF6366F1, px(11)));
                s.setElevation(px(2));
            }
            s.setClickable(true);
            s.setContentDescription(title + " " + L10n.t(options[i]));
            CarUi.pressable(s, px(11));
            s.setOnClickListener(x -> {
                if (busy || tweaks.value(which) == v) return;
                if (which == BoxTweaks.SIZE) resize(v);
                else set(which, v, t);
            });
            o.addView(s, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, px(50));
        ol.topMargin = px(9);
        t.addView(o, ol);
        return t;
    }

    private View toggle(final int which, int icon, String title, String text) {
        LinearLayout t = tile(kit.icon(icon, accent(), 25), accentGround(), L10n.t(title), text, kit.sub());
        final boolean on = tweaks.value(which) == 1;
        t.addView(knob(on));
        t.setContentDescription(L10n.t(title));
        t.setClickable(true);
        CarUi.pressable(t, px(18));
        t.setOnClickListener(v -> {
            if (busy) return;
            if (which == BoxTweaks.UPDATE && Build.VERSION.SDK_INT < 31) toast("يحتاج أندرويد 12 أو أحدث");
            else if (which == BoxTweaks.RIGHTS && on && prefs.getString("gave", "").isEmpty()) toast("منحتَها من نوافذ أندرويد، وتلغيها من إعدادات الجهاز");
            else set(which, on ? 0 : 1, t);
        });
        return t;
    }

    private void set(int which, int value, View tile) {
        busy = true;
        tile.setAlpha(0.5f);
        tweaks.set(which, value, ok -> {
            busy = false;
            if (!ok) failed();
            fill();
        });
    }

    private void resize(int value) {
        busy = true;
        int was = tweaks.value(BoxTweaks.SIZE);
        guard("size:" + was, L10n.t("تغيّر حجم العرض. تأكد أن الصورة كاملة واللمس في مكانه."));
        tweaks.setSize(value, ok -> {
            busy = false;
            if (ok) {
                askIfWell();
            } else {
                unguard();
                failed();
            }
            fill();
        });
    }

    // ---------------------------------------------------------------- «تطبيقات الشركة»

    private void load() {
        Net.run("box apps", () -> {
            List<BoxApps.App> l = apps.load();
            main.post(() -> {
                list = l;
                measured = false;
                if (page != null) fill();
                measure();
            });
        });
    }

    private void measure() {
        final List<BoxApps.App> l = list;
        if (l == null || measured) return;
        box.run(b -> {
            BoxApps.measure(b, l);
            return true;
        }, ok -> {
            if (ok == null || l != list) return;
            measured = true;
            BoxApps.sort(l);
            if (page != null && tab == APPS) fill();
        });
    }

    private void appsCard() {
        card.addView(statePill());
        int n = apps.stopped().size();
        TextView big = center(String.valueOf(n), 100, 0xFFFFFFFF, true);
        big.setIncludeFontPadding(false);
        card.addView(big, top(38));
        card.addView(center(L10n.t(n == 1 ? "تطبيق متوقف" : n == 2 ? "تطبيقان متوقفان" : n > 10 ? "تطبيقًا متوقفًا" : "تطبيقات متوقفة"), 25, 0xFFFFFFFF, true), top(8));
        long kb = apps.saved();
        if (kb > 0) card.addView(center(L10n.local(L10n.t(n == 1 ? "كان يستعمل" : "كانت تستعمل") + " " + RamCleaner.size(kb * 1024) + " " + L10n.t("من الذاكرة")), 17, 0xADFFFFFF, false), top(6));
        TextView p = center(L10n.t("الإيقاف ليس حذفًا: التطبيق يبقى في العلبة، ويعود كما كان متى شغّلته."), 16, 0xADFFFFFF, false);
        p.setLineSpacing(0, 1.3f);
        p.setPadding(px(18), px(13), px(18), px(13));
        p.setBackground(PageKit.round(0x12FFFFFF, px(18)));
        card.addView(p, top(24));
        space(card);
        if (n == 0) return;
        card.addView(button(DeckIcon.POWER, L10n.t("أعد تشغيل الكل"), 0xFFFFFFFF, PageKit.round(0x1AFFFFFF, px(99)), () -> {
            if (busy) return;
            busy = true;
            apps.startAll(ok -> {
                busy = false;
                if (ok == null || !ok) failed();
                load();
            });
        }), new LinearLayout.LayoutParams(-1, px(60)));
    }

    private void appsPanel() {
        if (list == null) {
            TextView t = center(L10n.t("جارٍ قراءة تطبيقات العلبة…"), 18, kit.sub(), false);
            panel.addView(t, new LinearLayout.LayoutParams(-1, 0, 1f));
            return;
        }
        ScrollView scroll = new ScrollView(tv.home);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout in = new LinearLayout(tv.home);
        in.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(in, new FrameLayout.LayoutParams(-1, -2));
        List<View> can = new ArrayList<>(), locked = new ArrayList<>();
        for (BoxApps.App a : list) (a.kind == BoxApps.STOPPABLE ? can : locked).add(a.kind == BoxApps.STOPPABLE ? stoppable(a) : guarded(a));
        in.addView(section(L10n.t("يمكن إيقافها"), String.valueOf(can.size()), PageKit.INDIGO,
                can.isEmpty() ? L10n.t("لا يوجد في العلبة ما يمكن إيقافه بأمان") : L10n.t("الأثقل على الذاكرة أولًا")));
        grid(in, can, 78);
        if (!locked.isEmpty()) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
            l.topMargin = px(14);
            in.addView(section(L10n.t("لا تُلمس"), String.valueOf(locked.size()), PageKit.GREEN, L10n.t("اتصال العلبة بالسيارة يعتمد عليها")), l);
            grid(in, locked, 70);
        }
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1f);
        sl.topMargin = px(12);
        panel.addView(scroll, sl);
    }

    private void grid(LinearLayout in, List<View> tiles, int height) {
        for (int i = 0; i < tiles.size(); i += 2) {
            LinearLayout r = new LinearLayout(tv.home);
            r.addView(tiles.get(i), new LinearLayout.LayoutParams(0, -1, 1f));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
            l.setMarginStart(px(10));
            r.addView(i + 1 < tiles.size() ? tiles.get(i + 1) : new View(tv.home), l);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(height));
            rl.topMargin = px(10);
            in.addView(r, rl);
        }
    }

    private LinearLayout stoppable(final BoxApps.App a) {
        ImageView ic = new ImageView(tv.home);
        ic.setImageDrawable(a.icon);
        String text = !a.on ? L10n.t("متوقف") : a.kb > 0 ? L10n.local(L10n.t("يعمل") + " · " + RamCleaner.size(a.kb * 1024)) : L10n.t("لا يعمل الآن");
        final LinearLayout t = tile(ic, 0, a.name, text, a.on ? kit.sub() : kit.tone(PageKit.ROSE));
        t.addView(knob(a.on));
        t.setContentDescription(a.name);
        t.setClickable(true);
        CarUi.pressable(t, px(18));
        t.setOnClickListener(v -> {
            if (busy) return;
            busy = true;
            t.setAlpha(0.5f);
            if (!a.on) {
                apps.start(a.pkg, ok -> {
                    busy = false;
                    if (ok) a.on = true;
                    else failed();
                    fill();
                });
                return;
            }
            guard("app:" + a.pkg, L10n.t("أُوقف") + " «" + a.name + "». " + L10n.t("جرّب اللمس والصوت، ثم أكّد."));
            apps.stop(tweaks, a, ok -> {
                busy = false;
                if (ok) {
                    a.on = false;
                    askIfWell();
                } else {
                    unguard();
                    failed();
                }
                fill();
            });
        });
        return t;
    }

    private LinearLayout guarded(BoxApps.App a) {
        int icon;
        String text;
        switch (a.kind) {
            case BoxApps.CAR:
                icon = DeckIcon.CAR;
                text = "اتصال العلبة بالسيارة والجوال";
                break;
            case BoxApps.BLUETOOTH:
                icon = DeckIcon.BLUETOOTH;
                text = "المكالمات وصوت الجوال";
                break;
            case BoxApps.SCREEN:
                icon = DeckIcon.SCREEN;
                text = "الشاشة واللمس";
                break;
            case BoxApps.SYSTEM:
                icon = DeckIcon.GEAR;
                text = "يحتاجها النظام";
                break;
            default:
                icon = DeckIcon.HELP;
                text = "محمية حتى نعرف وظيفتها";
        }
        LinearLayout t = tile(kit.icon(icon, kit.tone(PageKit.GREEN), 25), PageKit.toneGround(PageKit.GREEN), a.name, L10n.t(text), kit.sub());
        TextView c = pill(DeckIcon.LOCK, L10n.t("محمي"), kit.tone(PageKit.GREEN), PageKit.toneGround(PageKit.GREEN));
        c.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(14));
        c.setPadding(px(11), 0, px(12), 0);
        t.addView(c, new LinearLayout.LayoutParams(-2, px(32)));
        return t;
    }

    // ---------------------------------------------------------------- «هل ما زال كل شيء يعمل؟»

    private void guard(String what, String text) {
        prefs.edit().putString("guard", what).putString("guard_text", text)
                .putLong("guard_until", System.currentTimeMillis() + BoxTweaks.ASK_MS).commit();
    }

    private void unguard() {
        prefs.edit().remove("guard").remove("guard_text").remove("guard_until").commit();
    }

    /** A change waiting for its answer when Sara Home started again (a new size builds the home anew). */
    void unanswered() {
        if (!prefs.contains("guard")) {
            if (prefs.getLong("reopen", 0) > System.currentTimeMillis()) open();
            prefs.edit().remove("reopen").apply();
            return;
        }
        if (prefs.getLong("guard_until", 0) - System.currentTimeMillis() > 2000 && prefs.getLong("guard_until", 0)
                - System.currentTimeMillis() <= BoxTweaks.ASK_MS) {
            tab = prefs.getString("guard", "").startsWith("app:") ? APPS : TWEAKS;
            open();
            if (tab == APPS) load();
            askIfWell();
        } else {
            answer(false);
        }
    }

    private void askIfWell() {
        if (page == null) return; // the new home asks instead
        dismiss();
        final Ring ring = new Ring(tv.home);
        LinearLayout box = dialogBox(ring, 148, L10n.t("هل ما زال كل شيء يعمل؟"), prefs.getString("guard_text", "") + "\n" + L10n.t("إن لم تلمس شيئًا يعود كما كان وحده."));
        LinearLayout row = new LinearLayout(tv.home);
        row.addView(button(DeckIcon.CHECK, L10n.t("كل شيء سليم"), 0xFF052E16, PageKit.round(0xFF22C55E, px(99)), () -> answer(true)),
                new LinearLayout.LayoutParams(0, px(66), 1.35f));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(66), 1f);
        l.setMarginStart(px(12));
        row.addView(button(DeckIcon.UNDO, L10n.t("أرجعه الآن"), 0xFFFFFFFF, PageKit.round(0x1AFFFFFF, px(99)), () -> answer(false)), l);
        box.addView(row, dialogRow());
        final View mine = dialog;
        new Runnable() {
            @Override
            public void run() {
                if (page == null || dialog != mine) return;
                long left = prefs.getLong("guard_until", 0) - System.currentTimeMillis();
                if (left <= 0) {
                    answer(false);
                    return;
                }
                ring.set(left / (float) BoxTweaks.ASK_MS, (int) Math.ceil(left / 1000f));
                main.postDelayed(this, 250);
            }
        }.run();
    }

    /** The driver's answer, or the end of the thirty seconds. The box itself undoes it too, should this line be lost. */
    private void answer(boolean well) {
        dismiss();
        final String g = prefs.getString("guard", "");
        unguard();
        final String what = g.substring(g.indexOf(':') + 1);
        if (!well && g.startsWith("app:") && list != null) for (BoxApps.App a : list) if (a.pkg.equals(what)) a.on = true;
        if (!well && g.startsWith("app:")) apps.forget(what);
        // The old size builds the home anew once more: the page comes back with it.
        if (!well && g.startsWith("size:") && page != null) prefs.edit().putLong("reopen", System.currentTimeMillis() + 10000).commit();
        busy = true;
        tweaks.answer(well, g, ok -> {
            busy = false;
            fill();
        });
        if (!well && page != null) toast("عاد كما كان");
    }

    // ---------------------------------------------------------------- dialogs

    /** A dark box over the page: a picture at the start, a title and a text; the buttons are added under them. */
    private LinearLayout dialogBox(View picture, int size, String title, String text) {
        FrameLayout dim = new FrameLayout(tv.home);
        dim.setBackgroundColor(0xB3020812);
        dim.setClickable(true);
        LinearLayout b = new LinearLayout(tv.home);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(px(34), px(30), px(34), px(28));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0F2A44, 0xFF0A1D30});
        g.setCornerRadius(px(32));
        g.setStroke(Math.max(1, px(1)), 0x1AFFFFFF);
        b.setBackground(g);
        b.setClickable(true);
        LinearLayout top = new LinearLayout(tv.home);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(picture, new LinearLayout.LayoutParams(px(size), px(size)));
        LinearLayout words = new LinearLayout(tv.home);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(kit.label(title, 26, 0xFFFFFFFF, true));
        TextView p = kit.label(text, 18, 0xFFBFDDE9, false);
        p.setLineSpacing(0, 1.25f);
        words.addView(p, top(6));
        top.addView(words, grow(26));
        b.addView(top);
        dim.addView(b, new FrameLayout.LayoutParams(px(680), -2, Gravity.CENTER));
        page.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        dialog = dim;
        if (!CarUi.still()) ObjectAnimator.ofFloat(dim, "alpha", 0f, 1f).setDuration(160).start();
        return b;
    }

    private LinearLayout.LayoutParams dialogRow() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = px(26);
        return l;
    }

    private void ask(String title, String text, int icon, String yes, int yesGround, int yesInk, Runnable run, int otherIcon, String other, Runnable otherRun) {
        dismiss();
        ImageView ic = kit.icon(icon, 0xFFC7D2FE, 44);
        ic.setBackground(PageKit.round(0x26818CF8, px(26)));
        LinearLayout b = dialogBox(ic, 92, title, text);
        LinearLayout row = new LinearLayout(tv.home);
        row.addView(button(icon, yes, yesInk, PageKit.round(yesGround, px(99)), () -> {
            dismiss();
            run.run();
        }), new LinearLayout.LayoutParams(0, px(66), 1.35f));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(66), 1f);
        l.setMarginStart(px(12));
        row.addView(button(otherIcon, other, 0xFFFFFFFF, PageKit.round(0x1AFFFFFF, px(99)), () -> {
            dismiss();
            if (otherRun != null) otherRun.run();
        }), l);
        b.addView(row, dialogRow());
        dialog.setOnClickListener(v -> dismiss());
    }

    private void dismiss() {
        if (dialog != null && page != null) page.removeView(dialog);
        dialog = null;
    }

    /** The seconds left, in a ring that empties. */
    private final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF at = new RectF();
        private float part = 1f;
        private int seconds = 30;

        Ring(Context c) {
            super(c);
            p.setTextAlign(Paint.Align.CENTER);
        }

        void set(float part, int seconds) {
            this.part = part;
            this.seconds = seconds;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = getWidth(), w = s * 0.075f;
            at.set(w, w, s - w, s - w);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(w);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x1FFFFFFF);
            c.drawOval(at, p);
            p.setColor(0xFFFBBF24);
            c.drawArc(at, -90, 360 * part, false, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setTypeface(Fonts.of(700));
            p.setTextSize(s * 0.34f);
            c.drawText(String.valueOf(seconds), s / 2, s * 0.56f, p);
            p.setColor(0xFF9CC3D5);
            p.setTypeface(Fonts.of(400));
            p.setTextSize(s * 0.105f);
            c.drawText(L10n.t("ثانية"), s / 2, s * 0.72f, p);
        }
    }

    // ---------------------------------------------------------------- pieces

    private interface Chosen {
        void at(int i);
    }

    private LinearLayout tabs(int[] icons, String[] names, int on, Chosen chosen) {
        LinearLayout s = new LinearLayout(tv.home);
        s.setPadding(px(5), px(5), px(5), px(5));
        s.setBackground(PageKit.round(kit.tile(), px(99)));
        for (int i = 0; i < names.length; i++) {
            final int at = i;
            FrameLayout b = new FrameLayout(tv.home);
            TextView t = one(kit.label(names[i], 17, i == on ? 0xFFFFFFFF : kit.sub(), true));
            t.setGravity(Gravity.CENTER);
            t.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(tv.home, icons[i], i == on ? 0xFFFFFFFF : kit.sub(), px(22))), null, null, null);
            t.setCompoundDrawablePadding(px(9));
            b.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            if (i == on) b.setBackground(PageKit.gradient(0xFF818CF8, 0xFF4338CA, px(99)));
            b.setClickable(true);
            b.setContentDescription(names[i]);
            CarUi.pressable(b, px(99));
            b.setOnClickListener(v -> {
                if (at != on) chosen.at(at);
            });
            s.addView(b, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        return s;
    }

    private LinearLayout section(String name, String count, int tone, String note) {
        LinearLayout r = new LinearLayout(tv.home);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(30));
        r.addView(kit.label(name, 19, kit.ink(), true));
        if (count != null) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, px(27));
            l.setMarginStart(px(10));
            r.addView(kit.count(count, tone), l);
        }
        r.addView(new View(tv.home), new LinearLayout.LayoutParams(0, 1, 1f));
        r.addView(one(kit.label(note, 15, kit.sub(), false)));
        return r;
    }

    private LinearLayout.LayoutParams sectionTop() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = panel.getChildCount() == 0 ? 0 : px(12);
        return l;
    }

    /** An icon on its ground, a name with a small line; a switch or a mark is added at the end. */
    private LinearLayout tile(ImageView icon, int ground, String name, String text, int textColor) {
        LinearLayout t = new LinearLayout(tv.home);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(px(14), 0, px(14), 0);
        t.setBackground(PageKit.round(kit.tile(), px(18)));
        if (ground != 0) icon.setBackground(PageKit.round(ground, px(13)));
        t.addView(icon, new LinearLayout.LayoutParams(px(44), px(44)));
        t.addView(two(name, 17, text, 14.5f, textColor), grow(13));
        return t;
    }

    private LinearLayout two(String name, float size, String text, float small, int smallColor) {
        LinearLayout w = new LinearLayout(tv.home);
        w.setOrientation(LinearLayout.VERTICAL);
        TextView n = one(kit.label(name, size, kit.ink(), true)), t = one(kit.label(text, small, smallColor, false));
        n.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); // an English name begins where the Arabic ones do
        w.addView(n, new LinearLayout.LayoutParams(-1, -2));
        w.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return w;
    }

    private LinearLayout.LayoutParams grow(int side) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
        l.setMarginStart(px(side));
        l.setMarginEnd(px(8));
        return l;
    }

    private View knob(boolean on) {
        FrameLayout s = new FrameLayout(tv.home);
        s.setBackground(PageKit.round(on ? (day() ? 0xFF4F46E5 : 0xFF6366F1) : day() ? 0xFFCBD5E1 : 0x33FFFFFF, px(99)));
        View k = new View(tv.home);
        k.setBackground(PageKit.round(0xFFFFFFFF, px(99)));
        k.setElevation(px(1));
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START));
        l.setMarginStart(px(4));
        l.setMarginEnd(px(4));
        s.addView(k, l);
        s.setLayoutParams(new LinearLayout.LayoutParams(px(54), px(32)));
        return s;
    }

    private TextView pill(int icon, String text, int ink, int ground) {
        TextView t = one(kit.label(text, 15, ink, true));
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(14), 0, px(15), 0);
        t.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(tv.home, icon, ink, px(19))), null, null, null);
        t.setCompoundDrawablePadding(px(7));
        t.setBackground(PageKit.round(ground, px(99)));
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, px(34)));
        return t;
    }

    /** A wide round button; {@code icon} −1 for none. */
    private FrameLayout button(int icon, String text, int ink, GradientDrawable ground, Runnable run) {
        FrameLayout b = new FrameLayout(tv.home);
        if (ground != null) b.setBackground(ground);
        TextView t = one(kit.label(text, 19, ink, true));
        t.setGravity(Gravity.CENTER);
        if (icon >= 0) {
            t.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(tv.home, icon, ink, px(25))), null, null, null);
            t.setCompoundDrawablePadding(px(10));
        }
        b.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        b.setClickable(true);
        b.setContentDescription(text);
        CarUi.pressable(b, px(99));
        b.setOnClickListener(v -> run.run());
        return b;
    }

    private TextView center(String s, float size, int color, boolean bold) {
        TextView t = kit.label(s, size, color, bold);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private static TextView one(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private LinearLayout.LayoutParams top(int margin) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = px(margin);
        return l;
    }

    private void space(ViewGroup in) {
        in.addView(new View(tv.home), new LinearLayout.LayoutParams(1, 0, 1f));
    }
}
