package com.example.duohome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 5.8.0-car: the settings as a page of the home (the approved mockup): five sections at the start, and the chosen one's
 * cards beside them, whole on the screen. A change shows at once, on the page and on the home behind it. A dot marks a
 * section that waits for the driver: Android's permission for the wheel's buttons, the home app, the car's place.
 */
final class SettingsPage {
    private static final int LOOK = 0, APPS = 1, PLACE = 2, SAVED = 3, ABOUT = 4;
    private static final int[] ICONS = {DeckIcon.DAY_NIGHT, DeckIcon.APPS, DeckIcon.PIN, DeckIcon.SAVE, DeckIcon.UPDATE};
    private static final String[] NAMES = {"المظهر", "التطبيقات والمقود", "الموقع والطقس", "المحفوظات والنسخ", "التحديث وحول التطبيق"};
    private static final int[] COLOURS = {0xFFF59E0B, 0xFF22C55E, 0xFF06B6D4, 0xFFA855F7, 0xFF3B82F6};
    private static final int REQUEST_BACKUP = 1041, REQUEST_RESTORE = 1042;

    private final CarHome tv;
    private final HomeActivity home;
    private final SharedPreferences prefs;
    private final PageKit kit;
    private final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout page;
    private int section;
    /** The home's colours when the page was laid. */
    private boolean light;

    SettingsPage(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.prefs = home.prefs;
        this.kit = new PageKit(tv);
    }

    private int px(float v) {
        return kit.px(v);
    }

    boolean showing() {
        return page != null;
    }

    // ================================================================ the page

    void open() {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        if (page != null) close();
        section = LOOK;
        page = kit.page();
        fill();
        kit.show(page);
        tv.deck.setCovered(true);
    }

    void close() {
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
        tv.deck.setCovered(false);
    }

    /** Something the page shows changed outside it: back from Android's settings, a new place, an update found. */
    void refresh() {
        if (page != null) fill();
    }

    /** The minute, the weather or the place: only what goes by them is laid again. */
    void infoChanged() {
        if (page != null && (section == PLACE || light != kit.light())) fill();
    }

    private void fill() {
        light = kit.light();
        page.removeAllViews();
        page.setBackground(kit.ground());
        LinearLayout col = column();
        col.setPadding(px(24), px(18), px(24), px(22));
        col.addView(kit.head(DeckIcon.GEAR, 0xFF8B5CF6, 0xFF5B21B6, L10n.t("الإعدادات"), null, 0, this::close), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(home);
        PageKit.shadows(row);
        boolean wide = tv.view.getWidth() > tv.view.getHeight() * 2.1f;
        row.addView(sections(wide), new LinearLayout.LayoutParams(px(wide ? 380 : 304), -1));
        LinearLayout body = section == LOOK ? look() : section == APPS ? apps() : section == PLACE ? place() : section == SAVED ? saved() : about();
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, -1, 1f);
        bl.setMarginStart(px(18));
        row.addView(body, bl);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, 0, 1f);
        rl.topMargin = px(14);
        col.addView(row, rl);
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    private View sections(boolean wide) {
        LinearLayout list = column();
        list.setPadding(px(14), px(14), px(14), px(14));
        list.setBackground(PageKit.round(kit.panel(), px(30)));
        if (light) list.setElevation(px(4));
        for (int i = 0; i < NAMES.length; i++) {
            final int which = i;
            boolean on = i == section;
            LinearLayout row = new LinearLayout(home);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(px(16), 0, px(16), 0);
            if (on) row.setBackground(PageKit.round(accent(), px(20)));
            ImageView icon = kit.icon(ICONS[i], 0xFFFFFFFF, 29);
            icon.setBackground(PageKit.round(COLOURS[i], px(17)));
            row.addView(icon, new LinearLayout.LayoutParams(px(52), px(52)));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
            tl.setMarginStart(px(15));
            row.addView(one(kit.label(L10n.t(NAMES[i]), wide ? 20 : 18, on ? onAccent() : kit.ink(), true)), tl);
            if (!on && waits(i)) {
                View dot = new View(home);
                dot.setBackground(PageKit.round(kit.tone(PageKit.AMBER), px(9)));
                dot.setContentDescription(L10n.t("يحتاج إجراءً"));
                row.addView(dot, new LinearLayout.LayoutParams(px(12), px(12)));
            }
            touch(row, L10n.t(NAMES[i]), 20, () -> {
                section = which;
                fill();
            });
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, 0, 1f);
            if (i > 0) rl.topMargin = px(8);
            list.addView(row, rl);
        }
        return list;
    }

    private boolean waits(int which) {
        if (which == APPS) return !NowPlaying.permitted(home) || !DefaultHome.isDefault(home);
        return which == PLACE && Places.followsCar(prefs) && !Places.permitted(home);
    }

    // ================================================================ «المظهر»

    private LinearLayout look() {
        String mode = prefs.getString(CarBackdrops.PREF_DAY_NIGHT_MODE, "auto");
        LinearLayout choices = new LinearLayout(home);
        String[] ids = {"auto", "day", "night"}, names = {"تلقائي", "فاتح دائمًا", "أزرق بحري دائمًا"};
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) l.setMarginStart(px(14));
            choices.addView(colours(id, L10n.t(names[i]), id.equals(mode)), l);
        }
        View colours = card(DeckIcon.DAY_NIGHT, L10n.t("الألوان"), "auto".equals(mode) ? sunLine() : L10n.t("المس «تلقائي» لتتبع النهار والليل"), choices);

        List<View> cards = new ArrayList<>();
        if (MapGlass.possible()) {
            boolean glass = MapGlass.on(prefs);
            Runnable turn = () -> {
                prefs.edit().putBoolean(MapGlass.PREF, !glass).apply();
                tv.deck.restyle();
                fill();
            };
            String note = !glass ? L10n.t("تظهر الخريطة من خلف البطاقات")
                    : String.format(Locale.US, L10n.t("الشفافية: الليل %1$d%% · النهار %2$d%%"), MapGlass.clear(prefs, false), MapGlass.clear(prefs, true)).replaceAll(" (\\d)", "\u00A0$1"); // a number stays by its word
            View set = button(L10n.t("اضبط"), DeckIcon.SLIDERS, false, () -> {
                close();
                tv.deck.openGlassPanel();
            });
            cards.add(switchCard(DeckIcon.IMAGE, L10n.t("البطاقات الزجاجية"), note, glass, turn, glass ? set : null));
        }
        boolean hides = prefs.getBoolean(CarDeck.PREF_DOCK_HIDE, true);
        cards.add(switchCard(DeckIcon.HIDE, L10n.t("إخفاء الشريط السفلي"), L10n.t(hides ? "ينزل بعد 5 ثوانٍ بلا لمس" : "الشريط ظاهر دائمًا"), hides, () -> {
            prefs.edit().putBoolean(CarDeck.PREF_DOCK_HIDE, !hides).apply();
            tv.deck.dockSettingChanged();
            fill();
        }, null));
        boolean unified = AppIcons.on(prefs);
        cards.add(switchCard(DeckIcon.APPS, L10n.t("أيقونات موحّدة"), L10n.t(unified ? "كل تطبيق في مربع بلونه وعلامته بالأبيض" : "أيقونات التطبيقات الأصلية"), unified, () -> {
            prefs.edit().putBoolean(AppIcons.PREF, !unified).apply();
            home.reloadAppsAsync();
            fill();
        }, null));
        boolean english = L10n.EN.equals(L10n.language(prefs));
        cards.add(card(DeckIcon.GLOBE, L10n.t("اللغة"), "Language", null, choice(new String[]{"العربية", "English"}, english ? 1 : 0, i -> {
            if (i == (english ? 1 : 0)) return;
            L10n.setLanguage(home, i == 1 ? L10n.EN : L10n.AR);
            home.rebuild();
        })));

        LinearLayout body = column();
        body.addView(colours, new LinearLayout.LayoutParams(-1, -2));
        rows(body, cards);
        return body;
    }

    /** What «تلقائي» goes by: whose clock, and from when to when it is day. */
    private String sunLine() {
        return L10n.local(String.format(Locale.US, NetClock.known() != 0L ? L10n.t("تلقائي بساعة الإنترنت · النهار من %1$s إلى %2$s")
                : L10n.t("تلقائي بساعة العلبة · النهار من %1$s إلى %2$s"), clockText(Weather.sunrise(prefs)), clockText(Weather.sunset(prefs))));
    }

    private static String clockText(int minutes) {
        return String.format(Locale.US, "%d:%02d ", (minutes / 60 + 11) % 12 + 1, minutes % 60) + L10n.t(minutes < 12 * 60 ? "ص" : "م");
    }

    /** One of the three colours: the home in small, and its name under it. */
    private View colours(String id, String name, boolean on) {
        LinearLayout box = column();
        box.setPadding(px(7), px(7), px(7), px(9));
        GradientDrawable edge = PageKit.round(0, px(22));
        edge.setStroke(Math.max(1, px(on ? 3 : 1)), on ? accent() : kit.line());
        box.setBackground(edge);
        Small small = new Small(id);
        PageKit.clip(small, px(16));
        box.addView(small, new LinearLayout.LayoutParams(-1, px(128)));
        TextView t = one(kit.label(name, 18, on ? accent() : kit.ink(), true));
        t.setGravity(Gravity.CENTER);
        LinearLayout line = new LinearLayout(home);
        line.setGravity(Gravity.CENTER);
        if (on) line.addView(kit.icon(DeckIcon.CHECK, accent(), 21), new LinearLayout.LayoutParams(px(30), px(24)));
        line.addView(t);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = px(8);
        box.addView(line, l);
        touch(box, name, 22, () -> {
            prefs.edit().putString(CarBackdrops.PREF_DAY_NIGHT_MODE, id).remove(CarBackdrops.PREF_DAY_NIGHT_TAPPED).apply();
            tv.refreshInfo();
            fill();
        });
        return box;
    }

    // ================================================================ «التطبيقات والمقود»

    private LinearLayout apps() {
        List<View> cards = new ArrayList<>();
        boolean first = DefaultHome.isDefault(home);
        cards.add(card(DeckIcon.HOME, L10n.t("الشاشة الرئيسية"), L10n.t("سارة هوم تفتح مع تشغيل العلبة وزر الرئيسية"),
                first ? null : foot(button(L10n.t("اجعلها الرئيسية"), DeckIcon.CHECK, true, () -> DefaultHome.ask(home)), null),
                chip(L10n.t(first ? "مضبوطة" : "غير مضبوطة"), first)));
        // The wheel's buttons, the video and the memory cleaner follow the other apps' sound with this permission; with it
        // the start card shows the turns of Google Maps.
        boolean wheel = NowPlaying.permitted(home);
        Runnable ask = () -> {
            try {
                home.startActivity(NowPlaying.grantIntent(home));
            } catch (Exception e) {
                Net.warn("now playing grant", e);
            }
        };
        cards.add(card(DeckIcon.CAR, L10n.t("أزرار المقود ومنعطف قوقل"), L10n.t("يتحكم المقود في الذي يُسمع الآن، ويظهر منعطف خرائط قوقل في البطاقة"),
                foot(button(L10n.t(wheel ? "تغيير الإذن" : "اسمح الآن"), wheel ? DeckIcon.SLIDERS : DeckIcon.CHECK, !wheel, ask),
                        L10n.t("يُقرأ إشعار التوجيه من خرائط قوقل وحده، ولا يُحفظ")),
                chip(L10n.t(wheel ? "مسموحة" : "تحتاج إذنًا"), wheel)));

        boolean even = prefs.getBoolean(QuranPlayer.PREF_EVEN, true);
        cards.add(switchCard(DeckIcon.RADIO, L10n.t("علو واحد للإذاعات"), L10n.t(even ? "يرفع الإذاعة المنخفضة ويخفض العالية، فلا تلمس الصوت كلما بدّلت الإذاعة"
                : "كل إذاعة بعلوها الأصلي"), even, () -> {
            prefs.edit().putBoolean(QuranPlayer.PREF_EVEN, !even).apply();
            tv.quran.level();
            fill();
        }, null));

        Set<String> keys = home.hiddenKeys();
        LinearLayout hidden = new LinearLayout(home);
        for (HomeActivity.AppEntry e : home.apps) {
            if (!keys.contains(e.key) && !keys.contains(e.pkg)) continue;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, px(56));
            if (hidden.getChildCount() > 0) l.setMarginStart(px(12));
            hidden.addView(hiddenApp(e), l);
        }
        View strip = null;
        if (hidden.getChildCount() > 0) {
            HorizontalScrollView scroll = new HorizontalScrollView(home);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.addView(hidden);
            strip = scroll;
        }
        cards.add(card(DeckIcon.HIDE, L10n.t("التطبيقات المخفية"), L10n.t(strip != null ? "المس «إظهار» ليرجع التطبيق إلى مكانه"
                : "لا توجد تطبيقات مخفية. لإخفاء تطبيق اضغط عليه مطولًا في «كل التطبيقات»"), strip));
        LinearLayout body = column();
        rows(body, cards);
        return body;
    }

    private View hiddenApp(HomeActivity.AppEntry e) {
        LinearLayout box = new LinearLayout(home);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(px(9), 0, px(16), 0);
        box.setBackground(PageKit.round(kit.tile(), px(18)));
        ImageView icon = new ImageView(home);
        icon.setImageDrawable(home.shownIcon(e));
        box.addView(icon, new LinearLayout.LayoutParams(px(40), px(40)));
        TextView name = one(kit.label(e.label, 17, kit.ink(), true));
        name.setMaxWidth(px(220));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.setMarginStart(px(10));
        nl.setMarginEnd(px(14));
        box.addView(name, nl);
        box.addView(kit.label(L10n.t("إظهار"), 16, accent(), true));
        touch(box, L10n.t("إظهار") + " " + e.label, 18, () -> {
            home.tvShow(e);
            fill();
        });
        return box;
    }

    // ================================================================ «الموقع والطقس»

    private LinearLayout place() {
        boolean car = Places.followsCar(prefs), allowed = Places.permitted(home);
        LinearLayout where = strip();
        where.addView(kit.icon(DeckIcon.PIN, accent(), 24), new LinearLayout.LayoutParams(px(28), px(28)));
        String name = car && !allowed ? L10n.t("لم يُسمح بالموقع") : car && !Places.hasFix(prefs) ? L10n.t("يحدد الموقع…") : Places.hereName(home, prefs);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.setMarginStart(px(12));
        where.addView(one(kit.label(L10n.t(name), 19, kit.ink(), true)), nl);
        String small = car ? !allowed ? L10n.t("اسمح به لتتبع الألوان والطقس سيارتك") : fixAge() : L10n.t("لا يتبع السيارة");
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1f);
        sl.setMarginStart(px(12));
        where.addView(one(kit.label(small, 17, kit.sub(), false)), sl);
        if (!car || !allowed) {
            where.addView(button(L10n.t(car ? "اسمح الآن" : "غيّر المدينة"), car ? DeckIcon.CHECK : DeckIcon.PIN, car, () -> {
                if (car) home.tvPermissions();
                else tv.openCityPicker(false);
            }));
        }
        View spot = card(DeckIcon.PIN, L10n.t("مكان الطقس"), L10n.t("يتبع سيارتك، أو يبقى على مدينة تختارها"), where,
                choice(new String[]{L10n.t("موقع السيارة"), L10n.t("مدينة ثابتة")}, car ? 0 : 1, i -> {
                    if (i == 1) {
                        tv.openCityPicker(false);
                    } else if (!car) {
                        tv.followCar();
                        fill();
                    }
                }));

        boolean net = NetClock.known() != 0L;
        LinearLayout sun = new LinearLayout(home);
        sun.addView(sunTime(DeckIcon.SUN, L10n.t("الشروق"), Weather.sunrise(prefs)), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, -2, 1f);
        dl.setMarginStart(px(12));
        sun.addView(sunTime(DeckIcon.MOON, L10n.t("الغروب"), Weather.sunset(prefs)), dl);
        View times = card(DeckIcon.CLOCK, L10n.t("الشروق والغروب"), L10n.t("عليهما تتبدّل الألوان بين النهار والليل"), sun,
                chip(L10n.t(net ? "ساعة الإنترنت" : "ساعة العلبة"), net));
        LinearLayout body = column();
        rows(body, Collections.singletonList(spot));
        rows(body, Collections.singletonList(times));
        if (tv.map != null) {
            List<View> guide = new ArrayList<>();
            boolean says = TurnVoice.on(prefs), speed = prefs.getBoolean(MapBackdrop.PREF_SPEED, true);
            guide.add(switchCard(DeckIcon.SPEAKER, L10n.t("نطق المنعطفات"), L10n.t("بالعربية، مع توجيه اللانشر على الخريطة. خرائط قوقل تنطق من عندها"), says, () -> {
                prefs.edit().putBoolean(TurnVoice.PREF, !says).apply();
                fill();
            }, null));
            guide.add(switchCard(DeckIcon.SPEED, L10n.t("رقم السرعة"), L10n.t("بجانب السيارة على الخريطة وقت التوجيه، من إشارة الموقع"), speed, () -> {
                prefs.edit().putBoolean(MapBackdrop.PREF_SPEED, !speed).apply();
                fill();
            }, null));
            rows(body, guide);
        }
        return body;
    }

    private String fixAge() {
        long at = prefs.getLong("loc_time", 0L);
        if (at == 0L) return "";
        long minutes = Math.max(0L, (System.currentTimeMillis() - at) / 60000L);
        return L10n.t("آخر تحديد للموقع:") + " " + (minutes < 2 ? L10n.t("الآن") : minutes < 60 ? L10n.local(L10n.f("قبل %d د", minutes)) : L10n.local(L10n.f("قبل %d س", minutes / 60)));
    }

    private View sunTime(int icon, String name, int minutes) {
        LinearLayout box = strip();
        box.addView(kit.icon(icon, accent(), 26), new LinearLayout.LayoutParams(px(28), px(28)));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
        l.setMarginStart(px(12));
        box.addView(one(kit.label(name, 18, kit.sub(), false)), l);
        box.addView(kit.label(L10n.local(clockText(minutes)), 21, kit.ink(), true));
        return box;
    }

    // ================================================================ «المحفوظات والنسخ»

    private File backup() {
        return new File(home.getFilesDir(), "SaraHome-LocalBackup.json");
    }

    private LinearLayout saved() {
        List<View> cards = new ArrayList<>();
        int surahs = SurahDownloads.count(home);
        cards.add(card(DeckIcon.BOOK, L10n.t("السور المحفوظة للطريق"), surahs == 0 ? L10n.t("لا شيء محفوظ. احفظ السور من مكتبة القرآن بالسهم بجانب السورة")
                        : surahCount(surahs) + " · " + String.format(Locale.US, L10n.t("%.0f م.ب في العلبة"), SurahDownloads.totalBytes(home) / 1048576.0),
                null, surahs == 0 ? null : button(L10n.t("حذف"), DeckIcon.TRASH, false,
                        () -> CarUi.swipeDialog(home, L10n.t("حذف السور المحفوظة"), L10n.t("تُحذف كل السور المحفوظة للطريق من العلبة."), L10n.t("اسحب للحذف"), () -> {
                            SurahDownloads.deleteAll(home);
                            refresh();
                        }))));
        if (RearScreen.secondary(home) != null) {
            boolean rear = prefs.getBoolean(RearScreen.PREF, true);
            cards.add(switchCard(DeckIcon.SCREEN, L10n.t("شاشة الركاب"), L10n.t("الآية التي تُتلى الآن بخط كبير على الشاشة الثانية"), rear, () -> {
                prefs.edit().putBoolean(RearScreen.PREF, !rear).apply();
                tv.rear.refresh();
                fill();
            }, null));
        }
        File kept = backup();
        boolean has = kept.exists();
        LinearLayout own = new LinearLayout(home);
        own.addView(button(L10n.t("احفظ الآن"), DeckIcon.SAVE, true, this::keep));
        if (has) {
            own.addView(button(L10n.t("استعادة"), DeckIcon.UNDO, false,
                    () -> CarUi.swipeDialog(home, L10n.t("استعادة آخر نسخة"), L10n.t("تحل إعدادات النسخة المحفوظة محل إعداداتك الحالية كلها."), L10n.t("اسحب للاستعادة"),
                            () -> restore(() -> Files.readAllBytes(kept.toPath())))), after());
        }
        LinearLayout file = new LinearLayout(home);
        file.addView(button(L10n.t("حفظ في ملف"), DeckIcon.DOWNLOAD, false, this::askSave));
        file.addView(button(L10n.t("فتح ملف"), DeckIcon.FOLDER, false,
                () -> CarUi.swipeDialog(home, L10n.t("استعادة نسخة من ملف"), L10n.t("تختار الملف بعد السحب، فتحل إعداداته محل إعداداتك الحالية كلها."), L10n.t("اسحب ثم اختر الملف"),
                        this::askFile)), after());
        LinearLayout body = column();
        rows(body, cards);
        List<View> copies = new ArrayList<>();
        copies.add(card(DeckIcon.SAVE, L10n.t("نسخة من إعداداتك"), has ? L10n.t("آخر نسخة:") + " " + moment(kept.lastModified()) : L10n.t("لم تُحفظ نسخة بعد"), own));
        copies.add(card(DeckIcon.FOLDER, L10n.t("نسخة في ملف"), L10n.t("على الفلاش أو ذاكرة العلبة، لتنقلها إلى جهاز آخر"), file));
        rows(body, copies);
        return body;
    }

    private static String surahCount(int n) {
        return n == 1 ? L10n.t("سورة واحدة") : n == 2 ? L10n.t("سورتان") : n + " " + L10n.t(n <= 10 ? "سور" : "سورة");
    }

    private static String moment(long time) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        return L10n.local(new SimpleDateFormat("d MMMM", L10n.locale()).format(c.getTime())) + " " + L10n.local(clockText(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)));
    }

    private interface Work {
        void run() throws Exception;
    }

    private interface Source {
        byte[] read() throws Exception;
    }

    private static final class TooLarge extends IOException {
    }

    /** Copies read and write files and encode pictures: off the screen's thread; {@code then} hears what went wrong, or null. */
    private void work(Work work, java.util.function.Consumer<Throwable> then) {
        Net.IO.execute(() -> {
            Throwable wrong = null;
            try {
                work.run();
            } catch (Exception | OutOfMemoryError e) {
                Net.warn("settings copy", e);
                wrong = e;
            }
            final Throwable result = wrong;
            main.post(() -> {
                if (!home.isFinishing() && !home.isDestroyed()) then.accept(result);
            });
        });
    }

    private void toast(String words) {
        L10n.toast(home, words, Toast.LENGTH_LONG).show();
    }

    private void keep() {
        work(() -> {
            byte[] all = Backup.exportAll(home.getApplicationContext(), prefs).getBytes(StandardCharsets.UTF_8);
            // Written aside first: a copy cut short never takes the place of the last good one.
            File fresh = new File(home.getFilesDir(), "SaraHome-LocalBackup.new");
            Files.write(fresh.toPath(), all);
            if (!fresh.renameTo(backup())) throw new IOException("not kept");
        }, wrong -> {
            toast(L10n.t(wrong == null ? "حُفظت نسخة من إعداداتك" : "تعذر حفظ النسخة"));
            refresh();
        });
    }

    private void askSave() {
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        ask(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "SaraHome-" + date + ".json"), REQUEST_BACKUP);
    }

    private void askFile() {
        ask(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_RESTORE);
    }

    private void ask(Intent window, int request) {
        try {
            home.startActivityForResult(window, request);
        } catch (Exception e) {
            toast(L10n.t("لا يوجد في العلبة تطبيق لاختيار الملفات"));
        }
    }

    /** The answers of Android's windows the page opened; false when it was not one of them. */
    boolean result(int request, int code, Intent data) {
        if (request == DefaultHome.REQUEST) {
            if (!DefaultHome.isDefault(home)) DefaultHome.openSettings(home);
            refresh();
            return true;
        }
        if (request != REQUEST_BACKUP && request != REQUEST_RESTORE) return false;
        if (code != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        final Uri uri = data.getData();
        if (request == REQUEST_RESTORE) {
            restore(() -> read(uri));
            return true;
        }
        work(() -> {
            byte[] all = Backup.exportAll(home.getApplicationContext(), prefs).getBytes(StandardCharsets.UTF_8);
            if (all.length > Backup.MAX_DOCUMENT_BYTES) throw new TooLarge();
            try (OutputStream out = home.getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IOException("no output");
                out.write(all);
            }
        }, wrong -> toast(L10n.t(wrong == null ? "حُفظت النسخة في الملف" : wrong instanceof TooLarge ? "النسخة أكبر من 12 م.ب" : "تعذر حفظ النسخة")));
        return true;
    }

    private byte[] read(Uri uri) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = home.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("no input");
            byte[] part = new byte[8192];
            for (int n; (n = in.read(part)) != -1; ) {
                if (all.size() + n > Backup.MAX_DOCUMENT_BYTES) throw new TooLarge();
                all.write(part, 0, n);
            }
        }
        return all.toByteArray();
    }

    /** Every setting is replaced, so the home is built anew with them. */
    private void restore(Source source) {
        work(() -> Backup.restoreAll(home.getApplicationContext(), prefs, new String(source.read(), StandardCharsets.UTF_8)), wrong -> {
            toast(L10n.t(wrong == null ? "رجعت إعداداتك" : wrong instanceof TooLarge ? "النسخة أكبر من 12 م.ب" : "تعذرت الاستعادة. اختر نسخة حفظتها سارة هوم"));
            if (wrong == null) home.rebuild();
        });
    }

    // ================================================================ «التحديث وحول التطبيق»

    private LinearLayout about() {
        String newer = OtaUpdater.available(home);
        String state = newer != null ? L10n.t("يتوفر إصدار أحدث:") + " " + newer
                : L10n.t(OtaUpdater.checkedToday(home) ? "أنت على آخر إصدار · فُحص اليوم" : "المس «افحص الآن» لمعرفة آخر إصدار");
        boolean auto = prefs.getBoolean(OtaUpdater.PREF_AUTO, false);
        List<View> top = new ArrayList<>(), low = new ArrayList<>();
        top.add(card(DeckIcon.UPDATE, L10n.t("سارة هوم") + " " + HomeActivity.VERSION_NAME.replace("-car", ""), state, null,
                button(L10n.t(newer != null ? "حدّث الآن" : "افحص الآن"), DeckIcon.UPDATE, true, () -> CarUpdater.checkNow(home, this::refresh))));
        top.add(switchCard(DeckIcon.DOWNLOAD, L10n.t("التحديث التلقائي"), L10n.t("يفحص كل يوم، ويثبّت والسيارة واقفة فقط"), auto, () -> {
            prefs.edit().putBoolean(OtaUpdater.PREF_AUTO, !auto).apply();
            OtaUpdater.schedule(home);
            fill();
        }, null));
        low.add(card(DeckIcon.IMAGE, L10n.t("رسومات المقرئين"), L10n.t("أصحاب الصور الأصلية ورخصها"), null, button(L10n.t("عرض"), -1, false,
                () -> tell("رسومات المقرئين", L10n.t("رُسمت من صور برخص حرة في مكتبة ويكيميديا كومنز، وعُدّلت: قُصّت وحُوّلت إلى رسم بالقلم الرصاص. الرسومات المأخوذة من صور برخصة CC BY-SA متاحة بالرخصة نفسها.")
                        + "\n\n" + Reciters.credits()))));
        low.add(card(DeckIcon.INFO, L10n.t("المصادر والرخص"), L10n.t("الخرائط والطقس والمباريات والخطوط"), null, button(L10n.t("عرض"), -1, false,
                () -> tell("المصادر والرخص", sources()))));
        LinearLayout body = column();
        rows(body, top);
        rows(body, low);
        return body;
    }

    private void tell(String title, String words) {
        MenuStyle.show(new AlertDialog.Builder(home, MenuStyle.dialogTheme(home)).setTitle(L10n.t(title)).setMessage(words)
                .setPositiveButton(L10n.t("إغلاق"), null));
    }

    private String sources() {
        String[][] all = {{"الخرائط", "OpenFreeMap · OpenMapTiles · © OpenStreetMap contributors · MapLibre"}, {"المسارات", "OSRM · routing.openstreetmap.de"},
                {"صوت المنعطفات (مولّد آليًا)", "Supertonic 3 · BigScience Open RAIL-M"},
                {"البحث عن الأماكن", "Nominatim · © OpenStreetMap contributors · operations.osmfoundation.org/policies/nominatim"},
                {"الطقس والشروق", "Open-Meteo.com"}, {"المباريات والشعارات", "ESPN"}, {"القرآن", "mp3quran.net · quran.com"},
                {"الخطوط", "IBM Plex Sans Arabic (SIL OFL 1.1)"}, {"الأيقونات", "Material Symbols (Apache 2.0) · Meteocons (MIT)"}, {"الفيديو", "SmartTube"}};
        StringBuilder b = new StringBuilder();
        for (String[] s : all) b.append(L10n.t(s[0])).append("\n").append(s[1]).append("\n\n");
        try (InputStream in = home.getAssets().open("notices.txt")) {
            byte[] part = new byte[8192];
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            for (int n; (n = in.read(part)) != -1; ) text.write(part, 0, n);
            b.append(new String(text.toByteArray(), StandardCharsets.UTF_8).trim());
        } catch (IOException e) {
            Net.warn("notices", e);
        }
        return b.toString();
    }

    // ================================================================ pieces

    private int accent() {
        return light ? 0xFF2563EB : 0xFF22D3EE;
    }

    /** What is written on the accent. */
    private int onAccent() {
        return light ? 0xFFFFFFFF : 0xFF06283A;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(home);
        l.setOrientation(LinearLayout.VERTICAL);
        PageKit.shadows(l);
        return l;
    }

    private LinearLayout.LayoutParams after() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, px(52));
        l.setMarginStart(px(12));
        return l;
    }

    private static TextView one(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private static TextView lines(TextView t, int most) {
        t.setMaxLines(most);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); // «Language» stands under «اللغة», not across from it
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** The cards two to a row, every row with the same share of the height; one left alone takes its whole row. */
    private void rows(LinearLayout body, List<View> cards) {
        for (int i = 0; i < cards.size(); i += 2) {
            LinearLayout row = new LinearLayout(home);
            PageKit.shadows(row);
            row.addView(cards.get(i), new LinearLayout.LayoutParams(0, -1, 1f));
            if (i + 1 < cards.size()) {
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
                l.setMarginStart(px(14));
                row.addView(cards.get(i + 1), l);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, 0, 1f);
            if (body.getChildCount() > 0) rl.topMargin = px(14);
            body.addView(row, rl);
        }
    }

    /** A card: its icon, name and line, what stands at their end, and {@code under} them. «المظهر» has more cards, so smaller words. */
    private LinearLayout card(int icon, String title, String note, View under, View... ends) {
        boolean dense = section == LOOK;
        LinearLayout c = column();
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(dense ? 20 : 24), px(dense ? 16 : 20), px(dense ? 20 : 24), px(dense ? 16 : 20));
        c.setBackground(PageKit.round(kit.panel(), px(26)));
        if (light) c.setElevation(px(4));
        LinearLayout head = new LinearLayout(home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = kit.icon(icon, kit.ink(), dense ? 27 : 30);
        badge.setBackground(PageKit.round(kit.tile(), px(16)));
        head.addView(badge, new LinearLayout.LayoutParams(px(dense ? 48 : 54), px(dense ? 48 : 54)));
        LinearLayout words = column();
        words.addView(lines(kit.label(title, dense ? 21 : 24, kit.ink(), true), dense ? 1 : 2), new LinearLayout.LayoutParams(-1, -2));
        words.addView(lines(kit.label(note, dense ? 16 : 18, kit.sub(), false), dense ? 3 : 4), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.setMarginStart(px(15));
        head.addView(words, wl);
        for (View end : ends) {
            if (end == null) continue;
            LinearLayout.LayoutParams own = (LinearLayout.LayoutParams) end.getLayoutParams();
            own.setMarginStart(px(12));
            head.addView(end, own);
        }
        c.addView(head, new LinearLayout.LayoutParams(-1, -2));
        if (under != null) {
            LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-1, -2);
            ul.topMargin = px(dense ? 14 : 20);
            c.addView(under, ul);
        }
        return c;
    }

    /** A card that is a switch as a whole; {@code button} stands before the switch and has its own touch. */
    private View switchCard(int icon, String title, String note, boolean on, Runnable turn, View button) {
        FrameLayout knob = new FrameLayout(home);
        knob.setBackground(PageKit.round(on ? accent() : light ? 0xFFCBD5E1 : 0x2EFFFFFF, px(99)));
        View dot = new View(home);
        dot.setBackground(PageKit.round(0xFFFFFFFF, px(99)));
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(px(28), px(28), Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START));
        dl.setMarginStart(px(4));
        dl.setMarginEnd(px(4));
        knob.addView(dot, dl);
        knob.setLayoutParams(new LinearLayout.LayoutParams(px(64), px(36)));
        LinearLayout c = card(icon, title, note, null, button, knob);
        touch(c, title + ", " + L10n.t(on ? "يعمل" : "متوقف"), 26, turn);
        return c;
    }

    /** Icon {@code -1} for none. */
    private TextView button(String words, int icon, boolean strong, Runnable run) {
        int ink = strong ? onAccent() : kit.ink();
        TextView t = one(kit.label(words, 18, ink, true));
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(20), 0, px(22), 0);
        if (icon >= 0) {
            t.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, icon, ink, px(23))), null, null, null);
            t.setCompoundDrawablePadding(px(9));
        }
        t.setBackground(PageKit.round(strong ? accent() : light ? 0xFFE2E8F0 : 0x1FFFFFFF, px(99)));
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, px(52)));
        touch(t, words, 99, run);
        return t;
    }

    /** A button with a line beside it. */
    private LinearLayout foot(View button, String note) {
        LinearLayout row = new LinearLayout(home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(button);
        if (note != null) {
            TextView t = kit.label(note, 16, kit.sub(), false);
            t.setMaxLines(2);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
            l.setMarginStart(px(14));
            row.addView(t, l);
        }
        return row;
    }

    /** How a thing stands: in order, or waiting for the driver. */
    private TextView chip(String words, boolean good) {
        int tone = good ? PageKit.GREEN : PageKit.AMBER;
        TextView t = one(kit.label(words, 16, kit.tone(tone), true));
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(14), 0, px(15), 0);
        t.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, good ? DeckIcon.CHECK : DeckIcon.INFO, kit.tone(tone), px(19))), null, null, null);
        t.setCompoundDrawablePadding(px(7));
        t.setBackground(PageKit.round(PageKit.toneGround(tone), px(99)));
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, px(38)));
        return t;
    }

    private View choice(String[] names, int at, CarHome.IntPick pick) {
        LinearLayout strip = new LinearLayout(home);
        strip.setPadding(px(4), px(4), px(4), px(4));
        strip.setBackground(PageKit.round(kit.tile(), px(99)));
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            TextView t = one(kit.label(names[i], 17, i == at ? onAccent() : kit.sub(), true));
            t.setGravity(Gravity.CENTER);
            t.setPadding(px(20), 0, px(20), 0);
            if (i == at) t.setBackground(PageKit.round(accent(), px(99)));
            touch(t, names[i], 99, () -> pick.pick(which));
            strip.addView(t, new LinearLayout.LayoutParams(-2, -1));
        }
        strip.setLayoutParams(new LinearLayout.LayoutParams(-2, px(52)));
        return strip;
    }

    /** A quiet strip inside a card. */
    private LinearLayout strip() {
        LinearLayout s = new LinearLayout(home);
        s.setGravity(Gravity.CENTER_VERTICAL);
        s.setPadding(px(16), px(10), px(16), px(10));
        s.setMinimumHeight(px(58));
        s.setBackground(PageKit.round(kit.tile(), px(18)));
        return s;
    }

    private void touch(View v, String name, float radius, Runnable run) {
        v.setClickable(true);
        v.setContentDescription(name);
        CarUi.pressable(v, px(radius));
        v.setOnClickListener(x -> run.run());
    }

    /** The home in small, in the colours of a choice: by day, by night, or the two halves for «تلقائي». */
    private final class Small extends View {
        private final String id;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Small(String id) {
            super(home);
            this.id = id;
        }

        @Override
        protected void onDraw(Canvas c) {
            // Drawn on a field 84 high with the dial in its middle; the width shows what it has room for.
            float s = getHeight() / 84f;
            c.save();
            c.scale(s, s);
            c.translate(getWidth() / s / 2f - 100f, 0f);
            if (!id.equals("night")) scene(c, true);
            if (id.equals("night")) scene(c, false);
            if (id.equals("auto")) {
                boolean rtl = L10n.rtl();
                path.reset();
                path.moveTo(rtl ? -200 : 400, 0);
                path.lineTo(rtl ? 118 : 82, 0);
                path.lineTo(rtl ? 82 : 118, 84);
                path.lineTo(rtl ? -200 : 400, 84);
                path.close();
                c.save();
                c.clipPath(path);
                scene(c, false);
                c.restore();
            }
            fill(0xFF05070D);
            c.drawCircle(100, 40, 27, p);
            line(0xFF34D399, 1.6f);
            p.setPathEffect(new android.graphics.DashPathEffect(new float[]{1.6f, 2.6f}, 0));
            c.drawCircle(100, 40, 23.5f, p);
            p.setPathEffect(null);
            path.reset();
            path.moveTo(80, 45);
            path.quadTo(90, 36, 100, 42);
            path.quadTo(110, 48, 120, 40);
            c.drawPath(path, p);
            fill(0xFFFFFFFF);
            c.drawCircle(100, 66, 6.5f, p);
            c.restore();
        }

        private void fill(int color) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
        }

        private void line(int color, float width) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(width);
            p.setColor(color);
        }

        private void scene(Canvas c, boolean day) {
            c.drawColor(day ? 0xFFE6EBF2 : 0xFF0B1B33);
            line(day ? 0xFFFFFFFF : 0xFF2B4470, 3f);
            float[] roads = {-60, 78, 70, 30, 70, 30, 260, 66, -30, -5, -12, 90, 40, -5, 62, 90, 150, -5, 128, 90, 222, -5, 204, 90, -60, 4, 60, 44, 150, 30, 260, 12};
            c.drawLines(roads, p);
            line(day ? 0xFFF6CF6B : 0xFF8A6A2A, 4f);
            c.drawLine(-60, 88, 260, 2, p);
            boolean rtl = L10n.rtl();
            card(c, day, rtl ? 24 : 138, 14, 38, 28);
            fill(0xFF16A34A);
            c.drawRoundRect(rtl ? 28 : 142, 18, rtl ? 58 : 172, 25, 3, 3, p);
            card(c, day, rtl ? 138 : 22, 12, 40, 44);
            fill(0xFF05070D);
            c.drawRoundRect(rtl ? 142 : 26, 24, rtl ? 174 : 58, 42, 3, 3, p);
            fill(day ? 0xFF475569 : 0xFFCBD5E1);
            c.drawRoundRect(rtl ? 156 : 26, 16, rtl ? 174 : 44, 20, 2, 2, p);
        }

        private void card(Canvas c, boolean day, float x, float y, float w, float h) {
            fill(day ? 0xEEFFFFFF : 0xFF0F2744);
            c.drawRoundRect(x, y, x + w, y + h, 5, 5, p);
            line(day ? 0x220F172A : 0x55FFFFFF, 0.8f);
            c.drawRoundRect(x, y, x + w, y + h, 5, 5, p);
        }
    }
}
