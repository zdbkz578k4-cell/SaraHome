package com.example.duohome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * One UI style settings: a large title, then rounded groups of rows. Changes that affect the look
 * bump "config_stamp" so the home screen rebuilds itself when you come back.
 */
public class SettingsActivity extends Activity {
    private static final int REQUEST_BACKUP = 41;
    private static final int REQUEST_RESTORE = 42;

    private SharedPreferences prefs;
    private LinearLayout content;
    private boolean night;
    private int background;
    private int surface;
    private int text;
    private int subtext;
    private int divider;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base)); // 4.10.0-tv: the interface language
    }

    @Override
    protected void onCreate(Bundle bundle) {
        Fonts.init(this);
        setTheme(Fonts.theme(true));
        super.onCreate(bundle);
        HomeActivity.ensureVersion(this);
        prefs = getSharedPreferences("duo_home", 0);
        // 4.13.1-tv: always dark on the TV, in design B's colours. It once followed the old TV look, so on a TV whose
        // system is in day mode the page went light while its gold and white words stayed: all but unreadable
        // (the owner's photo).
        boolean isTv = true;
        night = isTv || (Build.VERSION.SDK_INT >= 29
                && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        background = isTv ? 0xFF0A0E18 : (night ? 0xFF000000 : 0xFFF2F2F5);
        surface = isTv ? 0xFF141B2A : (night ? 0xFF1C1C1F : 0xFFFFFFFF);
        text = night ? 0xFFF3F5FA : 0xFF111114;
        subtext = isTv ? 0xFFA9B3C6 : (night ? 0xFF9C9CA3 : 0xFF6E6E76);
        divider = night ? 0x14FFFFFF : 0x14000000;
        // 4.17.1-tv: the head on top, then the sections' rail at the start and the chosen section's rows beside it.
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF101830, background, 0xFF070A12}));
        root.setPaddingRelative(dp(Ds.MARGIN), dp(Ds.S4), dp(Ds.MARGIN), dp(Ds.S4));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(Lang.t("الإعدادات"), 24, text, 700);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView version = label(Lang.t("الإصدار") + " \u2066" + HomeActivity.VERSION_NAME + "\u2069", 13, subtext, 400);
        head.addView(version, new LinearLayout.LayoutParams(-2, -2));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        bodyLp.topMargin = dp(Ds.S3);
        root.addView(body, bodyLp);
        rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        body.addView(rail, new LinearLayout.LayoutParams(dp(232), -1));
        ScrollView scroll = new ScrollView(this);
        settingsScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        // a long section (الصلاة، النظام) fades at its edge: there is more below
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(56));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, -1, 1f);
        sLp.setMarginStart(dp(Ds.S4));
        body.addView(scroll, sLp);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        setContentView(root);
        Window window = getWindow();
        window.setStatusBarColor(background);
        window.setNavigationBarColor(background);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(night ? 0 : light, light);
            }
        } else if (!night) {
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    private ScrollView settingsScroll;
    private LinearLayout rail;

    private void build() {
        // a picker's change rebuilds the page: the focus comes back to the same row of the same section
        int keepRow = -1;
        View f = getCurrentFocus();
        if (f != null && currentSection < sectionGroups.size() && f.getParent() == sectionGroups.get(currentSection)) {
            keepRow = sectionGroups.get(currentSection).indexOfChild(f);
        }
        keepRowIndex = keepRow;
        content.removeAllViews();
        rail.removeAllViews();
        sectionItems.clear();
        sectionGroups.clear();
        sectionIcons.clear();
        buildTv();
        finishSections();
    }

    private void bumpStamp() {
        prefs.edit().putInt("config_stamp", prefs.getInt("config_stamp", 0) + 1).apply();
    }

    private static int methodName(String method) {
        if ("mwl".equals(method)) return R.string.method_mwl;
        if ("egypt".equals(method)) return R.string.method_egypt;
        if ("karachi".equals(method)) return R.string.method_karachi;
        if ("isna".equals(method)) return R.string.method_isna;
        return R.string.method_umm_al_qura;
    }

    private void buildTv() {
        // 4.17.1-tv: seven sections on a rail at the start, the chosen section's rows beside it (the owner's choice):
        // each row a few presses away, where the single column needed about thirty.

        // ---- سريع
        LinearLayout quick = section(Lang.t("سريع"), StageB.Icon.QUICK);
        // 4.16.1-tv: files from a phone's browser (QR code and a four-digit code), to Download/SaraHome
        row(quick, Lang.t("استقبال الملفات"), Lang.t("من جوال على نفس الشبكة، بلا تطبيق"), null, v -> openOnHome("receive"));
        row(quick, Lang.t("تنظيف الذاكرة"), memorySummary(), null, this::cleanMemory); // the click's view is the row
        row(quick, Lang.t("الشبكة"), Lang.t("إعدادات الواي فاي في الجهاز"), null,
                v -> openSystem(android.provider.Settings.ACTION_WIFI_SETTINGS));
        row(quick, Lang.t("إعدادات الجهاز"), Lang.t("إعدادات أندرويد"), null,
                v -> openSystem(android.provider.Settings.ACTION_SETTINGS));

        // ---- الشاشة الرئيسية
        LinearLayout look = section(Lang.t("الشاشة الرئيسية"), StageB.Icon.HOME);
        // 4.10.1-tv: one gallery; the background chosen shows at once and stays.
        String wallName = TvBackdrops.byId(TvBackdrops.resolveThemeId(prefs, System.currentTimeMillis())).name();
        row(look, Lang.t("الخلفيات"), TvBackdrops.scene(prefs) ? Lang.t("سماء سارة: تتبدل مع اليوم")
                        : TvBackdrops.daily(prefs) ? Lang.t("خلفية اليوم: ") + wallName : wallName,
                null, v -> pickTvBackdrop());
        // 4.12.1-tv: the smart dock and the calm screen.
        toggle(look, Lang.t("الدوك الذكي"), Lang.t("«تابع» لآخر تطبيق، وترتيب التطبيقات حسب وقت اليوم ما لم ترتّبها بنفسك، وكلمة «جديد» أو «محدّث» على التطبيق ثلاثة أيام"),
                SmartDock.on(prefs), true, (button, on) -> {
                    prefs.edit().putBoolean(SmartDock.PREF_ON, on).apply();
                    bumpStamp();
                });
        // 4.18.0-tv: what the owner was watching, on the hero (Android asks before it can be read)
        if (WatchNext.available(this)) {
            toggle(look, Lang.t("تابع المشاهدة"), Lang.t("يعرض في الرئيسية ما توقفت عنده في التطبيقات التي تشاركه مع التلفاز؛ يُقرأ على الجهاز ولا يُرسل"),
                    WatchNext.on(prefs) && WatchNext.permitted(this), true, (button, on) -> {
                        prefs.edit().putBoolean(WatchNext.PREF_ON, on).apply();
                        if (on && !WatchNext.permitted(this)) {
                            requestPermissions(new String[]{WatchNext.PERMISSION}, WatchNext.REQUEST);
                        }
                        bumpStamp();
                    });
        }
        toggle(look, Lang.t("وضع الهدوء"), Lang.t("بعد ") + CalmMode.minutes(prefs) + Lang.t(" دقائق بلا استعمال: ساعة كبيرة والطقس والمباراة فوق الخلفية؛ أي زر يعيد الرئيسية"),
                CalmMode.on(prefs), true, (button, on) -> {
                    prefs.edit().putBoolean(CalmMode.PREF_ON, on).apply();
                    bumpStamp();
                });
        int cols = Math.max(5, Math.min(7, prefs.getInt(TvBackdrops.PREF_TV_COLUMNS, 7)));
        row(look, Lang.t("عدد تطبيقات الدوك"), cols + Lang.t(" في الدوك (5 / 6 / 7)"), null, v -> pickTvColumns());
        String packName = "";
        for (String[] pk : IconPacks.choices(this)) if (pk[0].equals(IconPacks.current(this))) packName = pk[1];
        row(look, Lang.t("حزمة الأيقونات"), packName.isEmpty() ? Lang.t("أيقونات التطبيقات الأصلية") : packName, null, v -> pickIconPack());
        int hiddenCount = tvHiddenKeys().size();
        row(look, getString(R.string.hidden_apps),
                hiddenCount == 0 ? Lang.t("لا توجد تطبيقات مخفية") : hiddenCount + Lang.t(" تطبيق مخفي (اضغط لإظهاره)"),
                null, v -> pickTvHiddenApps());
        // 4.10.0-tv: the interface language (the title says it in both, so either reader finds it)
        row(look, Lang.EN ? "Language · اللغة" : "اللغة · Language", Lang.EN ? "English" : "العربية", null, v -> pickLanguage());

        // ---- الصلاة
        LinearLayout prayer = section(Lang.t("الصلاة"), StageB.Icon.MOSQUE);
        // 4.17.1-tv: one row for the place: «تلقائي» (the TV's network) or a city; it was a switch and a city apart,
        // so «الرياض» showed while the place was automatic.
        row(prayer, Lang.t("الموقع"), placeSummary(), null, v -> pickTvLocation());
        String method = prefs.getString("prayer_method", "auto");
        String methodText = "auto".equals(method)
                ? getString(R.string.method_auto_now, getString(methodName(Prayers.method(prefs))))
                : getString(methodName(method));
        row(prayer, getString(R.string.calc_method), methodText, null, v -> pickTvPrayerMethod());
        toggle(prayer, getString(R.string.prayer_times), getString(R.string.prayer_toggle_summary),
                prefs.getBoolean("prayer_on", true), true, (button, on) -> {
                    prefs.edit().putBoolean("prayer_on", on).apply();
                    bumpStamp();
                });
        // ١٥ The bell, with the five prayers it tells of, rings once when the reminder is turned on.
        final android.widget.ImageView bell = new android.widget.ImageView(this);
        bell.setImageDrawable(new Glyphs(Glyphs.BELL, Ds.ACCENT, dp(22)));
        final LinearLayout bellBox = new LinearLayout(this);
        bellBox.setGravity(Gravity.CENTER_VERTICAL);
        bellBox.addView(bell, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView five = label(Lang.t("5"), 14, Ds.ACCENT, 700);
        five.setPadding(dp(3), 0, dp(10), 0);
        bellBox.addView(five);
        toggle(prayer, Lang.t("تنبيه دخول وقت الصلاة"), Lang.t("شريط زجاجي هادئ أعلى الشاشة لمدة 12 ثانية عند دخول كل صلاة من الخمس"),
                prefs.getBoolean(TvHome.PREF_PRAYER_BANNER, true), true, (button, on) -> {
                    prefs.edit().putBoolean(TvHome.PREF_PRAYER_BANNER, on).apply();
                    if (on) CarUi.ring(bell);
                    bellBox.setAlpha(on ? 1f : 0.45f);
                }, bellBox);
        bellBox.setAlpha(prefs.getBoolean(TvHome.PREF_PRAYER_BANNER, true) ? 1f : 0.45f);
        SaraTvFeatures.adhan(this, prayer, prefs);
        row(prayer, Lang.t("تجربة التنبيه"), Lang.t("يعرض تنبيه الصلاة القادمة الآن"), null, v -> openOnHome("prayer_test"));

        // ---- الطقس والأخبار
        LinearLayout news = section(Lang.t("الطقس والأخبار"), StageB.Icon.CLOUD);
        toggle(news, getString(R.string.weather), getString(R.string.weather_summary),
                prefs.getBoolean("weather_on", true), true, (button, on) -> {
                    prefs.edit().putBoolean("weather_on", on).apply();
                    bumpStamp();
                });
        row(news, getString(R.string.news_sources), NewsSources.summary(prefs), null, v -> pickTvNewsSources());

        // ---- المباريات
        LinearLayout sport = section(Lang.t("المباريات"), StageB.Icon.BALL);
        java.util.Set<String> pickedLeagues = Matches.leagues(prefs);
        java.util.List<Matches.Team> pickedTeams = Matches.teams(prefs);
        String matchSub = pickedLeagues.size() + Lang.t(" دوري · ") + pickedTeams.size() + Lang.t(" نادي مفضّل");
        row(sport, getString(R.string.card_matches), matchSub, null, v -> pickTvMatchMenu());
        // 4.8.1-tv: what a Roshn League match card opens.
        toggle(sport, Lang.t("مباريات روشن تفتح ثمانية"), Lang.t("الضغط على بطاقة مباراة من دوري روشن يفتح تطبيق ثمانية؛ أطفئه لتفتح صفحة التفاصيل"),
                !"details".equals(prefs.getString(MatchApp.PREF, "thmanyah")), true, (button, on) -> {
                    prefs.edit().putString(MatchApp.PREF, on ? "thmanyah" : "details").apply();
                    bumpStamp();
                });

        // ---- القرآن والصوت (TV edition: the car's drive mode, travel companion and rear screen are not part of it)
        LinearLayout sound = section(Lang.t("القرآن والصوت"), StageB.Icon.RADIO);
        long savedBytes = SurahDownloads.totalBytes(this);
        row(sound, Lang.t("السور المحفوظة على الجهاز"), savedBytes == 0 ? Lang.t("لا شيء محفوظ؛ احفظ السور من مكتبة القرآن (السهم بجانب السورة)")
                : String.format(java.util.Locale.US, Lang.t("%.0f م.ب على الجهاز · اضغط لحذفها كلها"), savedBytes / 1048576.0), null,
                savedBytes == 0 ? null : v -> CarUi.swipeDialog(this, Lang.t("حذف السور المحفوظة"), Lang.t("تُحذف كل السور المحفوظة من الجهاز."),
                        Lang.t("اسحب للحذف"), () -> {
                            SurahDownloads.deleteAll(this);
                            recreate();
                        }));
        row(sound, Lang.t("فحص قدرات الصوت"), Lang.t("ما يتيحه الجهاز للأمر الصوتي القادم: التعرف على الكلام، ودون شبكة، والميكروفون، والصوت العربي"),
                null, v -> showAudioCaps());

        // ---- النظام والتحديث
        LinearLayout system = section(Lang.t("النظام والتحديث"), StageB.Icon.GEAR);
        boolean isDefault = DefaultHome.isDefault(this);
        row(system, getString(R.string.set_default_home), getString(isDefault ? R.string.default_on : R.string.default_off), null,
                v -> DefaultHome.ask(this));
        row(system, Lang.t("النسخ الاحتياطي والاستعادة"), Lang.t("حفظ واستعادة كل إعداداتك"), null, v -> pickTvBackupMenu());
        SaraTvFeatures.updates(this, system, prefs);
        row(system, Lang.t("البحث عن تحديث الآن"), Lang.t("يتحقق من إصدار أحدث لنسخة التلفاز"), null, v -> TvUpdater.checkNow(this, prefs));
        row(system, getString(R.string.app_name), getString(R.string.version_label, HomeActivity.VERSION_NAME), null, null);
    }

    // ---------------------------------------------------------------- 4.17.1-tv: the sections' rail

    private final java.util.List<LinearLayout> sectionItems = new java.util.ArrayList<>();
    private final java.util.List<LinearLayout> sectionGroups = new java.util.ArrayList<>();
    private final java.util.List<Integer> sectionIcons = new java.util.ArrayList<>();
    private int currentSection;
    private int keepRowIndex = -1;

    /** A section: its place on the rail and its card of rows (shown while it is the chosen one). */
    LinearLayout section(String title, int icon) {
        final int index = sectionItems.size();
        final LinearLayout item = new LinearLayout(this);
        item.setId(View.generateViewId());
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(16), 0, dp(16), 0);
        item.setFocusable(true);
        item.setClickable(true);
        android.widget.ImageView iv = new android.widget.ImageView(this);
        item.addView(iv, new LinearLayout.LayoutParams(dp(Ds.ICON), dp(Ds.ICON)));
        TextView name = label(title, 17, text, 400);
        name.setSingleLine(true);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(0, -2, 1f);
        nLp.setMarginStart(dp(Ds.S2));
        item.addView(name, nLp);
        TextView count = label("", 14, subtext, 400);
        item.addView(count, new LinearLayout.LayoutParams(-2, -2));
        item.setOnFocusChangeListener((v, focused) -> {
            if (focused) select(index);
            else styleSection(index);
        });
        item.setOnClickListener(v -> {
            View first = firstRow(sectionGroups.get(index));
            if (first != null) first.requestFocus();
        });
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(-1, dp(Ds.TARGET));
        if (index > 0) iLp.topMargin = dp(Ds.S1);
        rail.addView(item, iLp);
        LinearLayout group = group(null);
        group.setVisibility(View.GONE);
        sectionItems.add(item);
        sectionGroups.add(group);
        sectionIcons.add(icon);
        return group;
    }

    private void select(int index) {
        currentSection = index;
        for (int i = 0; i < sectionGroups.size(); i++) {
            sectionGroups.get(i).setVisibility(i == index ? View.VISIBLE : View.GONE);
            styleSection(i);
        }
        if (settingsScroll != null) settingsScroll.scrollTo(0, 0);
    }

    /** Focused: the accent; chosen: a soft fill; otherwise only the words (rule 3: one accent). */
    private void styleSection(int i) {
        LinearLayout item = sectionItems.get(i);
        boolean focused = item.isFocused();
        boolean chosen = i == currentSection;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ds.R_PILL));
        bg.setColor(focused ? Ds.ACCENT : chosen ? 0x1AFFFFFF : 0x00000000);
        item.setBackground(bg);
        int ink = focused ? Ds.ON_ACCENT : text;
        ((android.widget.ImageView) item.getChildAt(0)).setImageDrawable(
                new StageB.Icon(sectionIcons.get(i), ink, dp(Ds.ICON)));
        TextView name = (TextView) item.getChildAt(1);
        name.setTextColor(ink);
        name.setTypeface(Fonts.of(focused || chosen ? Ds.BOLD : Ds.REGULAR));
        ((TextView) item.getChildAt(2)).setTextColor(focused ? Ds.ON_ACCENT : subtext);
    }

    private static View firstRow(LinearLayout group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View c = group.getChildAt(i);
            if (c.isFocusable() && c.getVisibility() == View.VISIBLE) return c;
        }
        return null;
    }

    /** After a build: each section's count, the arrows between the rail and its rows, and the focus. */
    private void finishSections() {
        boolean rtl = Lang.dir() == View.LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < sectionItems.size(); i++) {
            LinearLayout item = sectionItems.get(i);
            LinearLayout group = sectionGroups.get(i);
            java.util.List<View> rows = new java.util.ArrayList<>();
            int count = 0;
            for (int k = 0; k < group.getChildCount(); k++) {
                View c = group.getChildAt(k);
                if (!(c instanceof LinearLayout)) continue;
                count++;
                if (c.isFocusable()) {
                    if (c.getId() == View.NO_ID) c.setId(View.generateViewId());
                    rows.add(c);
                }
            }
            ((TextView) item.getChildAt(2)).setText(String.valueOf(count));
            if (rows.isEmpty()) continue;
            // toward the rows from the rail; back to this section's place on the rail from any row
            if (rtl) item.setNextFocusLeftId(rows.get(0).getId());
            else item.setNextFocusRightId(rows.get(0).getId());
            for (View r : rows) {
                if (rtl) r.setNextFocusRightId(item.getId());
                else r.setNextFocusLeftId(item.getId());
            }
            rows.get(0).setNextFocusUpId(rows.get(0).getId());
            rows.get(rows.size() - 1).setNextFocusDownId(rows.get(rows.size() - 1).getId());
        }
        if (!sectionItems.isEmpty()) {
            sectionItems.get(0).setNextFocusUpId(sectionItems.get(0).getId());
            sectionItems.get(sectionItems.size() - 1).setNextFocusDownId(sectionItems.get(sectionItems.size() - 1).getId());
        }
        select(Math.max(0, Math.min(sectionItems.size() - 1, currentSection)));
        if (sectionItems.isEmpty()) return;
        View target = sectionItems.get(currentSection);
        LinearLayout group = sectionGroups.get(currentSection);
        if (keepRowIndex >= 0 && keepRowIndex < group.getChildCount() && group.getChildAt(keepRowIndex).isFocusable()) {
            target = group.getChildAt(keepRowIndex);
        }
        keepRowIndex = -1;
        final View focus = target;
        rail.post(focus::requestFocus);
    }

    /** «رجوع» on a row goes back to the rail; on the rail it leaves the settings. */
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (e.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
            View f = getCurrentFocus();
            if (f != null && !sectionItems.contains(f) && currentSection < sectionItems.size()) {
                if (e.getAction() == android.view.KeyEvent.ACTION_UP) sectionItems.get(currentSection).requestFocus();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != WatchNext.REQUEST) return;
        if (grantResults.length > 0) prefs.edit().putBoolean(WatchNext.PREF_ASKED, true).apply();
        if (!WatchNext.permitted(this) && !shouldShowRequestPermissionRationale(WatchNext.PERMISSION) && grantResults.length > 0) {
            // Refused twice: Android asks no more; its own page for Sara Home is the only place left.
            android.widget.Toast.makeText(this, Lang.t("فعّل الإذن من: الأذونات في معلومات التطبيق"), android.widget.Toast.LENGTH_LONG).show();
        }
        build(); // the switch shows what was really allowed
    }

    private String placeSummary() {
        if (!TvLocation.enabled(prefs)) return Lang.t("المدينة: ") + Places.city(prefs).name;
        // far from every city of the list (a TV abroad, the emulator) the place has no name: say it is known
        String here = Places.name(this, prefs);
        if (Places.hasFix(prefs) && here.equals(Lang.t("موقع الجهاز"))) return Lang.t("تلقائي من شبكة التلفاز · المكان معروف");
        return Places.hasFix(prefs) ? Lang.t("تلقائي من شبكة التلفاز · الآن: ") + here
                : Lang.t("تلقائي · لم يُعرف مكان التلفاز بعد، تُستعمل ") + Places.city(prefs).name;
    }

    /** «تلقائي» (the TV's own place) or one of the cities. */
    private void pickTvLocation() {
        final PrayerTimes.City[] cities = PrayerTimes.CITIES;
        boolean auto = TvLocation.enabled(prefs);
        String currentId = prefs.getString("prayer_city", "riyadh");
        String[] names = new String[cities.length + 1];
        names[0] = (auto ? "✓ " : "") + Lang.t("تلقائي — من شبكة التلفاز");
        for (int i = 0; i < cities.length; i++) {
            names[i + 1] = (!auto && cities[i].id.equals(currentId) ? "✓ " : "") + cities[i].name;
        }
        showTvMenuDialog(Lang.t("الموقع للمواقيت والطقس"), names, which -> {
            if (which == 0) {
                prefs.edit().putBoolean(TvLocation.PREF_USE, true).putBoolean(TvHome.PREF_CITY_CHOSEN, true).apply();
                if (!TvLocation.permitted(this)) {
                    try {
                        requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION}, 1002);
                    } catch (Exception e) {
                        Net.warn("SaraLocation", "ask", e);
                    }
                }
                TvLocation.refresh(this, prefs, true, () -> {
                    bumpStamp();
                    build();
                });
                bumpStamp();
                build();
                return;
            }
            PrayerTimes.City c = cities[which - 1];
            prefs.edit()
                    .putBoolean(TvLocation.PREF_USE, false)
                    .putString("prayer_city", c.id)
                    .putBoolean(Places.PREF_PRAYER_GPS, false)
                    .putBoolean(Places.PREF_WEATHER_GPS, false)
                    .putString("loc_name", c.name)
                    .putFloat("loc_lat", (float) c.lat)
                    .putFloat("loc_lng", (float) c.lng)
                    .putString("loc_country", "SA")
                    .putBoolean(TvHome.PREF_CITY_CHOSEN, true)
                    .remove("wx_time")
                    .apply();
            bumpStamp();
            Toast.makeText(this, Lang.t("تم ضبط المدينة على: ") + c.name, Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private java.util.Set<String> tvHiddenKeys() {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        String saved = prefs.getString("hidden", "");
        for (String token : saved.split("\\|")) {
            if (!token.isEmpty()) keys.add(token);
        }
        return keys;
    }

    private void pickTvBackupMenu() {
        final java.io.File localBackup = new java.io.File(getFilesDir(), "SaraHome-LocalBackup.json");
        String[] items = {
                Lang.t("💾 حفظ نسخة احتياطية محلية الآن (JSON)"),
                localBackup.exists() ? Lang.t("♻️ استعادة آخر نسخة محلية محفوظة") : Lang.t("♻️ استعادة نسخة محلية (لا توجد نسخة بعد)"),
                Lang.t("📁 حفظ نسخة في ملف تختاره (ذاكرة الجهاز أو USB)"),
                Lang.t("📂 استعادة نسخة من ملف")
        };
        showTvMenuDialog(Lang.t("النسخ الاحتياطي والاستعادة (JSON)"), items, which -> {
            if (which == 0) {
                Toast.makeText(this, Lang.t("جارٍ حفظ النسخة الاحتياطية..."), Toast.LENGTH_SHORT).show();
                inBackground(() -> {
                    String json = Backup.exportAll(getApplicationContext(), prefs);
                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(localBackup)) {
                        fos.write(json.getBytes(StandardCharsets.UTF_8));
                    }
                }, ok -> Toast.makeText(this, ok ? Lang.t("تم حفظ النسخة الاحتياطية بنجاح ✓") : Lang.t("تعذر حفظ النسخة الاحتياطية"),
                        Toast.LENGTH_SHORT).show());
            } else if (which == 1) {
                if (!localBackup.exists()) {
                    Toast.makeText(this, Lang.t("احفظ نسخة احتياطية أولاً"), Toast.LENGTH_SHORT).show();
                    return;
                }
                // ١٣ Restoring replaces every setting: it happens only when the slider is dragged to the end.
                CarUi.swipeDialog(this, Lang.t("استعادة آخر نسخة محلية"), Lang.t("تحل إعدادات النسخة المحفوظة محل إعداداتك الحالية كلها."),
                        Lang.t("اسحب للاستعادة"), () -> inBackground(() -> {
                            byte[] data = java.nio.file.Files.readAllBytes(localBackup.toPath());
                            Backup.restoreAll(getApplicationContext(), prefs, new String(data, StandardCharsets.UTF_8));
                        }, ok -> {
                            if (ok) {
                                afterRestore();
                            } else {
                                Toast.makeText(this, Lang.t("تعذر استعادة النسخة"), Toast.LENGTH_SHORT).show();
                            }
                        }));
            } else if (which == 2) {
                startBackup();
            } else if (which == 3) {
                CarUi.swipeDialog(this, Lang.t("استعادة نسخة من ملف"), Lang.t("تختار الملف بعد السحب، فتحل إعداداته محل إعداداتك الحالية كلها."),
                        Lang.t("اسحب ثم اختر الملف"), this::startRestore);
            }
        });
    }

    interface Work {
        void run() throws Exception;
    }

    interface Done {
        void finished(boolean ok);
    }

    /** Backups read and write files and encode pictures: off the screen's thread, so the settings never freeze. */
    private void inBackground(final Work work, final Done done) {
        new Thread(() -> {
            boolean ok;
            try {
                work.run();
                ok = true;
            } catch (Exception | OutOfMemoryError e) {
                ok = false;
            }
            final boolean result = ok;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    done.finished(result);
                }
            });
        }, "SaraBackup").start();
    }

    private void afterRestore() {
        TvBackdrops.invalidateGlassCache();
        bumpStamp();
        try {
            ReminderReceiver.schedule(this);
        } catch (Exception quiet) {
            Quiet.log("SettingsActivity:390", quiet);
        }
        Toast.makeText(this, Lang.t("تمت استعادة الإعدادات بنجاح ✓"), Toast.LENGTH_SHORT).show();
        build();
    }

    private void pickTvColumns() {
        String[] items = {Lang.t("5 (بطاقات أكبر)"), Lang.t("6"), Lang.t("7 (كما في التصميم ب — افتراضي)")};
        final int[] vals = {5, 6, 7};
        showTvMenuDialog(Lang.t("عدد تطبيقات الدوك"), items, which -> {
            prefs.edit().putInt(TvBackdrops.PREF_TV_COLUMNS, vals[which]).apply();
            bumpStamp();
            Toast.makeText(this, Lang.t("تطبيقات الدوك: ") + vals[which], Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvHiddenApps() {
        final java.util.ArrayList<String> keys = new java.util.ArrayList<>(tvHiddenKeys());
        if (keys.isEmpty()) {
            Toast.makeText(this, Lang.t("لا توجد تطبيقات مخفية حالياً"), Toast.LENGTH_SHORT).show();
            return;
        }
        android.content.pm.PackageManager pm = getPackageManager();
        String[] labels = new String[keys.size()];
        final boolean[] checked = new boolean[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            String k = keys.get(i);
            String pkg = k.contains("/") ? k.substring(0, k.indexOf('/')) : k;
            String lbl = pkg;
            try {
                CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
                if (cs != null && cs.length() > 0) lbl = cs.toString();
            } catch (Exception quiet) {
                Quiet.log("SettingsActivity:434", quiet);
            }
            labels[i] = lbl;
            checked[i] = true; // checked = stays hidden; uncheck to restore
        }
        showTvMultiCheckDialog(Lang.t("التطبيقات المخفية (أزل التحديد لإظهار التطبيق)"), labels, checked, () -> {
            java.util.ArrayList<String> remaining = new java.util.ArrayList<>();
            for (int i = 0; i < keys.size(); i++) {
                if (checked[i]) remaining.add(keys.get(i));
            }
            prefs.edit().putString("hidden", TextUtils.join("|", remaining)).apply();
            bumpStamp();
            Toast.makeText(this, Lang.t("تم تحديث التطبيقات المخفية"), Toast.LENGTH_SHORT).show();
            build();
        });
    }

    /** 4.10.0-tv: «اللغة · Language». */
    private void pickLanguage() {
        String[] names = {(Lang.EN ? "" : "✓ ") + "العربية", (Lang.EN ? "✓ " : "") + "English"};
        showTvMenuDialog(Lang.EN ? "Language · اللغة" : "اللغة · Language", names, which -> {
            boolean english = which == 1;
            if (english == Lang.EN) return;
            Lang.set(this, english);
            bumpStamp();
            Lang.restart(this);
        });
    }

    /** 4.8.1-tv: «حزمة الأيقونات». */
    private void pickIconPack() {
        final java.util.List<String[]> packs = IconPacks.choices(this);
        String current = IconPacks.current(this);
        String[] names = new String[packs.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = (packs.get(i)[0].equals(current) ? "✓ " : "") + packs.get(i)[1];
        }
        if (packs.size() == 1) {
            Toast.makeText(this, Lang.t("لا توجد حزمة أيقونات مثبّتة. ثبّت حزمة تدعم Nova أو ADW ثم عد هنا"), Toast.LENGTH_LONG).show();
        }
        showTvMenuDialog(Lang.t("حزمة الأيقونات"), names, which -> {
            IconPacks.choose(prefs, packs.get(which)[0]);
            bumpStamp();
            Toast.makeText(this, Lang.t("الأيقونات: ") + packs.get(which)[1], Toast.LENGTH_SHORT).show();
            build();
        });
    }

    /**
     * 4.6.1-car: the news sources, each with its state beside its name — when it last answered and how new its newest
     * item is, or why it fails — and «جرّب المصادر الآن» to fetch from all of them at once, even those switched off.
     */
    private void pickTvNewsSources() {
        final NewsSources.Source[] all = NewsSources.ALL;
        java.util.Set<String> enabled = NewsSources.enabledIds(prefs);
        final boolean[] checked = new boolean[all.length];
        for (int i = 0; i < all.length; i++) checked[i] = enabled.contains(all[i].id);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(dp(22), dp(18), dp(22), dp(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF5101829);
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), 0x55FFD27A);
        root.setBackground(panelBg);
        FrameLayout head = new FrameLayout(this);
        TextView hdr = label(Lang.t("مصادر الأخبار"), 17, 0xFFFFD27A, 700);
        head.addView(hdr, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));
        TextView every = label(Lang.t("يُجلب كل 15 دقيقة"), 12, 0xFF9AA3B5, 500);
        head.addView(every, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
        head.setPadding(dp(6), 0, dp(6), dp(10));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        final ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        sc.addView(box, new FrameLayout.LayoutParams(-1, -2));
        final TextView[] names = new TextView[all.length];
        final TextView[] states = new TextView[all.length];
        final Runnable[] restyle = new Runnable[all.length];
        final Runnable showStates = () -> {
            long now = System.currentTimeMillis();
            java.text.DateFormat clock = ArabicText.timeFormat(this);
            for (int i = 0; i < all.length; i++) {
                String[] h = NewsFeed.health(prefs, all[i].id, checked[i], now, clock);
                int c = "green".equals(h[0]) ? 0xFF4CC38A : "red".equals(h[0]) ? 0xFFFF6B78 : 0xFF8B93A3;
                states[i].setText("● " + h[1]);
                states[i].setTextColor(c);
            }
        };
        View first = null;
        for (int i = 0; i < all.length; i++) {
            final int idx = i;
            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setFocusable(true);
            row.setClickable(true);
            names[i] = label("", 14, 0xFFF5F7FF, 600);
            // Right to left whatever the first letter: «BBC» stood on the left before.
            names[i].setTextDirection(Lang.textDir());
            row.addView(names[i], new LinearLayout.LayoutParams(-2, -2));
            states[i] = label("", 11, 0xFF8B93A3, 500);
            states[i].setSingleLine(true);
            states[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            states[i].setTextDirection(Lang.textDir());
            states[i].setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1f);
            sl.setMarginStart(dp(12));
            row.addView(states[i], sl);
            restyle[i] = () -> {
                boolean sel = checked[idx];
                boolean foc = row.isFocused();
                names[idx].setText((sel ? "☑  " : "☐  ") + all[idx].name);
                names[idx].setTextColor(foc ? 0xFFFFF0C2 : (sel ? 0xFFFFD27A : 0xFFF5F7FF));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(foc ? 0x3DFFD27A : (sel ? 0x1EFFD27A : 0x10FFFFFF));
                bg.setCornerRadius(dp(12));
                bg.setStroke(dp(foc ? 3 : 1), foc ? 0xFFFFD27A : (sel ? 0x55FFD27A : 0x18FFFFFF));
                row.setBackground(bg);
            };
            restyle[i].run();
            row.setOnFocusChangeListener((v, focused) -> restyle[idx].run());
            row.setOnClickListener(v -> {
                checked[idx] = !checked[idx];
                restyle[idx].run();
                showStates.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(6);
            box.addView(row, lp);
            if (first == null) first = row;
        }
        showStates.run();
        root.addView(sc, new LinearLayout.LayoutParams(-1, dp(330)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.topMargin = dp(12);
        root.addView(actions, actLp);
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
        final TextView saveBtn = label(Lang.t("حفظ"), 15, 0xFF0E111C, 700);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(dp(28), dp(10), dp(28), dp(10));
        saveBtn.setFocusable(true);
        saveBtn.setClickable(true);
        GradientDrawable sIdle = new GradientDrawable();
        sIdle.setColor(0xFFFFD27A);
        sIdle.setCornerRadius(dp(14));
        saveBtn.setBackground(sIdle);
        saveBtn.setOnClickListener(v -> {
            java.util.HashSet<String> ids = new java.util.HashSet<>();
            for (int i = 0; i < all.length; i++) {
                if (checked[i]) ids.add(all[i].id);
            }
            if (ids.isEmpty()) {
                Toast.makeText(this, getString(R.string.news_sources_empty), Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            NewsSources.save(prefs, ids);
            prefs.edit().remove("news_time").apply(); // fetched afresh when the home comes back
            bumpStamp();
            Toast.makeText(this, Lang.t("تم حفظ مصادر الأخبار"), Toast.LENGTH_SHORT).show();
            build();
        });
        actions.addView(saveBtn, new LinearLayout.LayoutParams(-2, -2));
        final TextView tryBtn = label(Lang.t("جرّب المصادر الآن"), 14, 0xFFFFD27A, 700);
        tryBtn.setGravity(Gravity.CENTER);
        tryBtn.setPadding(dp(20), dp(10), dp(20), dp(10));
        tryBtn.setFocusable(true);
        tryBtn.setClickable(true);
        GradientDrawable tIdle = new GradientDrawable();
        tIdle.setColor(0x00000000);
        tIdle.setCornerRadius(dp(14));
        tIdle.setStroke(dp(1), 0xAAFFD27A);
        tryBtn.setBackground(tIdle);
        tryBtn.setOnClickListener(v -> {
            tryBtn.setEnabled(false);
            tryBtn.setText(Lang.t("جارٍ التجريب…"));
            new Thread(() -> {
                NewsFeed.refresh(prefs, java.util.Arrays.asList(all));
                runOnUiThread(() -> {
                    tryBtn.setEnabled(true);
                    tryBtn.setText(Lang.t("جرّب المصادر الآن"));
                    showStates.run();
                });
            }).start();
        });
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(dp(10));
        actions.addView(tryBtn, tl);

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dp(620), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
        if (first != null) {
            final View f = first;
            root.post(f::requestFocus);
        }
    }

    private void pickTvPrayerMethod() {
        final String[] methods = new String[PrayerTimes.METHODS.length + 1];
        methods[0] = "auto";
        System.arraycopy(PrayerTimes.METHODS, 0, methods, 1, PrayerTimes.METHODS.length);
        String current = prefs.getString("prayer_method", "auto");
        String[] names = new String[methods.length];
        for (int i = 0; i < methods.length; i++) {
            String base = i == 0 ? getString(R.string.method_auto) : getString(methodName(methods[i]));
            names[i] = (methods[i].equals(current) ? "✓ " : "") + base;
        }
        showTvMenuDialog(getString(R.string.calc_method), names, which -> {
            prefs.edit().putString("prayer_method", methods[which]).apply();
            bumpStamp();
            Toast.makeText(this, Lang.t("تم تحديث طريقة حساب الصلاة"), Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvMatchMenu() {
        java.util.Set<String> leagues = Matches.leagues(prefs);
        java.util.List<Matches.Team> teams = Matches.teams(prefs);
        String[] items = {
                Lang.t("اختيار الدوريات (") + leagues.size() + Lang.t(" مفعّل)"),
                Lang.t("اختيار الأندية المفضّلة (") + teams.size() + Lang.t(" نادي)"),
                Lang.t("أنديتي المتابَعة")
        };
        showTvMenuDialog(Lang.t("الدوريات والأندية المفضّلة"), items, which -> {
            if (which == 0) {
                pickTvLeagues();
            } else if (which == 1) {
                pickTvTeamsLeague();
            } else {
                pickTvFollowedTeams();
            }
        });
    }

    /** Every followed club in one list, from all leagues, with its crest: uncheck to stop following it. */
    private void pickTvFollowedTeams() {
        final java.util.List<Matches.Team> saved = Matches.teams(prefs);
        if (saved.isEmpty()) {
            Toast.makeText(this, Lang.t("لم تختر أندية بعد"), Toast.LENGTH_SHORT).show();
            pickTvTeamsLeague();
            return;
        }
        String[] names = new String[saved.size()];
        String[] ids = new String[saved.size()];
        final boolean[] checked = new boolean[saved.size()];
        for (int i = 0; i < saved.size(); i++) {
            names[i] = Matches.arabic(saved.get(i).name) + "  ·  " + Matches.leagueShort(saved.get(i).league);
            ids[i] = saved.get(i).id;
            checked[i] = true;
        }
        showTvMultiCheckDialog(Lang.t("أنديتك المتابَعة (أزل التحديد للإلغاء)"), names, checked, ids, null, () -> {
            java.util.ArrayList<Matches.Team> next = new java.util.ArrayList<>();
            for (int i = 0; i < saved.size(); i++) {
                if (checked[i]) next.add(saved.get(i));
            }
            Matches.saveTeams(prefs, next);
            bumpStamp();
            Toast.makeText(this, Lang.t("تم حفظ الأندية المفضّلة (") + next.size() + ")", Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvLeagues() {
        final java.util.Set<String> enabled = new java.util.LinkedHashSet<>(Matches.leagues(prefs));
        final String[] names = new String[Matches.LEAGUES.length];
        final boolean[] checked = new boolean[Matches.LEAGUES.length];
        for (int i = 0; i < Matches.LEAGUES.length; i++) {
            String ch = Matches.LEAGUES[i][2];
            names[i] = Matches.LEAGUES[i][1] + (ch.isEmpty() ? "" : " · " + ch);
            checked[i] = enabled.contains(Matches.LEAGUES[i][0]);
        }
        showTvMultiCheckDialog(Lang.t("اختر الدوريات"), names, checked, () -> {
            java.util.LinkedHashSet<String> next = new java.util.LinkedHashSet<>();
            for (int i = 0; i < Matches.LEAGUES.length; i++) {
                if (checked[i]) next.add(Matches.LEAGUES[i][0]);
            }
            if (next.isEmpty()) {
                Toast.makeText(this, Lang.t("اختر دورياً واحداً على الأقل"), Toast.LENGTH_SHORT).show();
                return;
            }
            Matches.saveLeagues(prefs, next);
            bumpStamp();
            Toast.makeText(this, Lang.t("تم حفظ ") + next.size() + Lang.t(" دوري"), Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvTeamsLeague() {
        String[] names = new String[Matches.TEAM_SOURCES.length];
        for (int i = 0; i < Matches.TEAM_SOURCES.length; i++) {
            names[i] = Matches.leagueName(Matches.TEAM_SOURCES[i]);
        }
        showTvMenuDialog(Lang.t("اختر الدوري لعرض أنديته"), names, which -> {
            final String slug = Matches.TEAM_SOURCES[which];
            Toast.makeText(this, Lang.t("جارٍ تحميل أندية ") + Matches.leagueName(slug) + "...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    final java.util.List<String[]> fetched = Matches.fetchTeams(slug);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (fetched.isEmpty()) {
                            Toast.makeText(this, Lang.t("لم يتم العثور على أندية"), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        pickTvTeamsFromList(slug, fetched);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (!isFinishing()) {
                            Toast.makeText(this, Lang.t("تعذّر تحميل قائمة الأندية، تحقق من الإنترنت"), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }, "tv-teams").start();
        });
    }

    private void pickTvTeamsFromList(final String slug, final java.util.List<String[]> fetched) {
        final java.util.List<Matches.Team> saved = new java.util.ArrayList<>(Matches.teams(prefs));
        java.util.Set<String> savedIds = Matches.teamIds(prefs);
        String[] names = new String[fetched.size()];
        String[] ids = new String[fetched.size()];
        String[] logos = new String[fetched.size()];
        final boolean[] checked = new boolean[fetched.size()];
        for (int i = 0; i < fetched.size(); i++) {
            names[i] = Matches.arabic(fetched.get(i)[1]);
            ids[i] = fetched.get(i)[0];
            logos[i] = fetched.get(i).length > 2 ? fetched.get(i)[2] : "";
            checked[i] = savedIds.contains(fetched.get(i)[0]);
        }
        showTvMultiCheckDialog(Lang.t("أندية ") + Matches.leagueName(slug), names, checked, ids, logos, () -> {
            java.util.HashSet<String> inThisLeague = new java.util.HashSet<>();
            for (String[] t : fetched) inThisLeague.add(t[0]);
            java.util.ArrayList<Matches.Team> next = new java.util.ArrayList<>();
            for (Matches.Team t : saved) {
                if (!inThisLeague.contains(t.id)) next.add(t);
            }
            for (int i = 0; i < fetched.size(); i++) {
                if (checked[i]) {
                    next.add(new Matches.Team(fetched.get(i)[0], fetched.get(i)[1], slug));
                }
            }
            Matches.saveTeams(prefs, next);
            bumpStamp();
            Toast.makeText(this, Lang.t("تم حفظ الأندية المفضّلة (") + next.size() + ")", Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private interface TvIntPick { void pick(int index); }

    private void showAudioCaps() {
        final AlertDialog[] shown = new AlertDialog[1];
        AudioCaps.check(this, lines -> {
            StringBuilder body = new StringBuilder();
            for (String line : lines) body.append("• ").append(line).append("\n");
            if (shown[0] != null && shown[0].isShowing()) {
                shown[0].setMessage(body.toString().trim());
            } else {
                shown[0] = new AlertDialog.Builder(this).setTitle(Lang.t("فحص قدرات الصوت")).setMessage(body.toString().trim())
                        .setPositiveButton(Lang.t("تم"), null).show();
            }
        });
    }

    private void showTvMenuDialog(String dialogTitle, String[] items, final TvIntPick onPick) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(dp(22), dp(18), dp(22), dp(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF5101829);
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), 0x55FFD27A);
        root.setBackground(panelBg);

        TextView hdr = label(dialogTitle, 18, 0xFFFFD27A, 700);
        hdr.setPadding(dp(6), 0, dp(6), dp(12));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        sc.addView(box, new FrameLayout.LayoutParams(-1, -2));

        final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
        View first = null;
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final TextView tv = label(items[i], 15, 0xFFF5F7FF, 600);
            tv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            tv.setPadding(dp(16), dp(13), dp(16), dp(13));
            tv.setFocusable(true);
            tv.setClickable(true);
            final GradientDrawable idle = new GradientDrawable();
            idle.setColor(0x12FFFFFF);
            idle.setCornerRadius(dp(14));
            idle.setStroke(dp(1), 0x1AFFFFFF);
            final GradientDrawable foc = new GradientDrawable();
            foc.setColor(0x3DFFD27A);
            foc.setCornerRadius(dp(14));
            foc.setStroke(dp(3), 0xFFFFD27A);
            tv.setBackground(idle);
            tv.setOnFocusChangeListener((v, focused) -> {
                v.setBackground(focused ? foc : idle);
                tv.setTextColor(focused ? 0xFFFFF0C2 : 0xFFF5F7FF);
            });
            tv.setOnClickListener(v -> {
                dialog.dismiss();
                onPick.pick(idx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            box.addView(tv, lp);
            if (first == null) first = tv;
        }
        root.addView(sc, new LinearLayout.LayoutParams(-1, items.length > 7 ? dp(330) : -2));
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dp(500), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
        if (first != null) {
            final View f = first;
            root.post(f::requestFocus);
        }
    }

    private void showTvMultiCheckDialog(String dialogTitle, final String[] items, final boolean[] checked, final Runnable onSave) {
        showTvMultiCheckDialog(dialogTitle, items, checked, null, null, onSave);
    }

    /**
     * With {@code crestIds}: each row carries its club's crest, from the kept file or downloaded in the background
     * (a quiet round placeholder until it comes).
     */
    private void showTvMultiCheckDialog(String dialogTitle, final String[] items, final boolean[] checked,
                                        final String[] crestIds, final String[] crestLogos, final Runnable onSave) {
        final int crestSide = dp(30);
        final TextView[] rows = new TextView[items.length];
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(dp(22), dp(18), dp(22), dp(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF5101829);
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), 0x55FFD27A);
        root.setBackground(panelBg);

        TextView hdr = label(dialogTitle, 17, 0xFFFFD27A, 700);
        hdr.setPadding(dp(6), 0, dp(6), dp(10));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        final ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        sc.addView(box, new FrameLayout.LayoutParams(-1, -2));

        final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
        View first = null;
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final TextView rowTv = label((checked[i] ? "☑  " : "☐  ") + items[i], 14, checked[i] ? 0xFFFFD27A : 0xFFF5F7FF, 600);
            rowTv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            rowTv.setPadding(dp(14), dp(11), dp(14), dp(11));
            rowTv.setFocusable(true);
            rowTv.setClickable(true);
            rows[i] = rowTv;
            if (crestIds != null) {
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(0x22FFFFFF);
                dot.setBounds(0, 0, crestSide, crestSide);
                rowTv.setCompoundDrawablesRelative(null, null, dot, null);
                rowTv.setCompoundDrawablePadding(dp(12));
            }
            final Runnable refreshStyle = () -> {
                boolean sel = checked[idx];
                boolean foc = rowTv.isFocused();
                rowTv.setText((sel ? "☑  " : "☐  ") + items[idx]);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(foc ? 0x3DFFD27A : (sel ? 0x1EFFD27A : 0x10FFFFFF));
                bg.setCornerRadius(dp(12));
                bg.setStroke(dp(foc ? 3 : 1), foc ? 0xFFFFD27A : (sel ? 0x55FFD27A : 0x18FFFFFF));
                rowTv.setBackground(bg);
                rowTv.setTextColor(foc ? 0xFFFFF0C2 : (sel ? 0xFFFFD27A : 0xFFF5F7FF));
            };
            refreshStyle.run();
            rowTv.setOnFocusChangeListener((v, focused) -> {
                refreshStyle.run();
                if (focused) {
                    sc.post(() -> {
                        int topY = v.getTop();
                        int botY = v.getBottom();
                        int h = sc.getHeight();
                        if (h > 0) {
                            int curY = sc.getScrollY();
                            if (topY - dp(12) < curY) sc.smoothScrollTo(0, Math.max(0, topY - dp(12)));
                            else if (botY + dp(12) > curY + h) sc.smoothScrollTo(0, Math.max(0, botY + dp(12) - h));
                        }
                    });
                }
            });
            rowTv.setOnClickListener(v -> {
                checked[idx] = !checked[idx];
                refreshStyle.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(6);
            box.addView(rowTv, lp);
            if (first == null) first = rowTv;
        }
        root.addView(sc, new LinearLayout.LayoutParams(-1, dp(310)));
        if (crestIds != null) {
            final android.content.Context app = getApplicationContext();
            final boolean[] closed = new boolean[1];
            dialog.setOnDismissListener(d -> closed[0] = true);
            new Thread(() -> {
                for (int i = 0; i < rows.length && i < crestIds.length; i++) {
                    if (closed[0] || isFinishing() || isDestroyed()) return;
                    final android.graphics.Bitmap bmp = Matches.crest(app, crestIds[i],
                            crestLogos == null || i >= crestLogos.length ? null : crestLogos[i]);
                    if (bmp == null) continue;
                    final TextView row = rows[i];
                    runOnUiThread(() -> {
                        // On a white disc, as on the home's medallions: a dark crest stays visible on the dark panel.
                        GradientDrawable disc = new GradientDrawable();
                        disc.setShape(GradientDrawable.OVAL);
                        disc.setColor(Color.WHITE);
                        android.graphics.drawable.BitmapDrawable crest = new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
                        android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(
                                new Drawable[]{disc, crest});
                        int in = Math.max(1, crestSide / 7);
                        d.setLayerInset(1, in, in, in, in);
                        d.setBounds(0, 0, crestSide, crestSide);
                        row.setCompoundDrawablesRelative(null, null, d, null);
                    });
                }
            }, "tv-crests").start();
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.topMargin = dp(12);
        root.addView(actions, actLp);

        final TextView saveBtn = label(Lang.t("حفظ"), 15, 0xFF0E111C, 700);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(dp(28), dp(10), dp(28), dp(10));
        saveBtn.setFocusable(true);
        saveBtn.setClickable(true);
        final GradientDrawable sIdle = new GradientDrawable();
        sIdle.setColor(0xFFFFD27A);
        sIdle.setCornerRadius(dp(14));
        final GradientDrawable sFoc = new GradientDrawable();
        sFoc.setColor(Color.WHITE);
        sFoc.setCornerRadius(dp(14));
        sFoc.setStroke(dp(3), 0xFFFFD27A);
        saveBtn.setBackground(sIdle);
        saveBtn.setOnFocusChangeListener((v, foc) -> v.setBackground(foc ? sFoc : sIdle));
        saveBtn.setOnClickListener(v -> {
            dialog.dismiss();
            onSave.run();
        });
        actions.addView(saveBtn, new LinearLayout.LayoutParams(-2, -2));

        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dp(540), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
        if (first != null) {
            final View f = first;
            root.post(f::requestFocus);
        }
    }

    /** TV-native dark glass gallery picker for TvBackdrops with live rendered previews and gold D-pad focus. */
    private void pickTvBackdrop() {
        String currentId = TvBackdrops.resolveThemeId(prefs, System.currentTimeMillis());
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(dp(22), dp(20), dp(22), dp(18));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF5101829);
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), 0x55FFD27A);
        root.setBackground(panelBg);

        TextView hdr = label(Lang.t("الخلفيات"), 19, 0xFFFFD27A, 700);
        hdr.setPadding(dp(6), 0, dp(6), dp(14));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        // 4.9.2: the gallery scrolls (more themes than fit on a screen); the header stays above it.
        final LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView gridScroll = new android.widget.ScrollView(this);
        gridScroll.setClipToPadding(false);
        gridScroll.setPadding(0, dp(4), 0, dp(4));
        gridScroll.addView(grid, new android.widget.FrameLayout.LayoutParams(-1, -2));
        root.addView(gridScroll, new LinearLayout.LayoutParams(-1, Math.round(getResources().getDisplayMetrics().heightPixels * 0.62f)));
        final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
        LinearLayout row = null;
        View initialFocus = null;
        final boolean dailyOn = TvBackdrops.daily(prefs);
        final boolean sceneOn = TvBackdrops.scene(prefs);
        final long nowMs = System.currentTimeMillis();
        // 4.16.0-tv: «خلفية اليوم» first: the library in turn, a new one each day at Fajr.
        // 4.18.0-tv: before it «سماء سارة», whose light follows the day.
        for (int i = 0; i < TvBackdrops.THEMES.length + 2; i++) {
            final boolean sceneCard = i == 0;
            final boolean dailyCard = i == 1;
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.bottomMargin = dp(12);
                grid.addView(row, rLp);
            }
            final TvBackdrops.Theme t = sceneCard ? TvBackdrops.byId(TvBackdrops.sceneId(prefs, nowMs))
                    : dailyCard ? TvBackdrops.byId(TvBackdrops.dailyId(prefs, nowMs)) : TvBackdrops.THEMES[i - 2];
            final boolean chosen = sceneCard ? sceneOn : dailyCard ? dailyOn
                    : !dailyOn && !sceneOn && t.id.equals(currentId);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(8), dp(8), dp(8), dp(8));
            card.setFocusable(true);
            card.setClickable(true);

            final GradientDrawable idleCard = new GradientDrawable();
            idleCard.setColor(chosen ? 0x26FFD27A : 0x14FFFFFF);
            idleCard.setCornerRadius(dp(14));
            idleCard.setStroke(dp(chosen ? 2 : 1), chosen ? 0xAAFFD27A : 0x22FFFFFF);

            final GradientDrawable focusCard = new GradientDrawable();
            focusCard.setColor(0x40FFD27A);
            focusCard.setCornerRadius(dp(14));
            focusCard.setStroke(dp(3), 0xFFFFD27A);
            card.setBackground(idleCard);

            View preview = new View(this);
            preview.setBackground(TvBackdrops.createDrawable(this, t, true));
            preview.setClipToOutline(true);
            preview.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
                }
            });
            card.addView(preview, new LinearLayout.LayoutParams(-1, dp(88)));

            final TextView name = label((chosen ? "✓ " : "") + (sceneCard ? Lang.t("سماء سارة (مع اليوم)")
                    : dailyCard ? Lang.t("خلفية اليوم") : t.name()), 13,
                    chosen ? 0xFFFFD27A : 0xFFF5F7FF, 600);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, dp(8), 0, 0);
            card.addView(name, new LinearLayout.LayoutParams(-1, -2));

            card.setOnFocusChangeListener((v, focused) -> {
                v.setBackground(focused ? focusCard : idleCard);
                v.setScaleX(focused ? 1.04f : 1f);
                v.setScaleY(focused ? 1.04f : 1f);
                name.setTextColor(focused ? 0xFFFFF0C2 : (chosen ? 0xFFFFD27A : 0xFFF5F7FF));
            });
            card.setOnClickListener(v -> {
                if (sceneCard) TvBackdrops.pickScene(prefs);
                else if (dailyCard) TvBackdrops.pickDaily(prefs);
                else TvBackdrops.pick(prefs, t);
                bumpStamp();
                dialog.dismiss();
                Toast.makeText(this, sceneCard ? Lang.t("نهار وغروب وليل بحسب مواقيت مدينتك")
                        : dailyCard ? Lang.t("خلفية جديدة كل يوم عند الفجر")
                        : Lang.t("الخلفية: ") + t.name(), Toast.LENGTH_SHORT).show();
                build();
            });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
            cLp.setMargins(dp(5), 0, dp(5), 0);
            row.addView(card, cLp);
            if (chosen || (initialFocus == null && i == 0)) {
                initialFocus = card;
            }
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dp(640), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
        if (initialFocus != null) {
            final View f = initialFocus;
            root.post(f::requestFocus);
        }
    }

    /** The wallpapers as small pictures, three to a row, so you see them before choosing. */
    private void startBackup() {
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "SaraHome-" + date + ".json");
        try {
            startActivityForResult(intent, REQUEST_BACKUP);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.backup_failed), Toast.LENGTH_LONG).show();
        }
    }

    private void startRestore() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(intent, REQUEST_RESTORE);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.backup_failed), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == DefaultHome.REQUEST) {
            if (!DefaultHome.isDefault(this)) {
                DefaultHome.openSettings(this);
            }
            build();
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        if (requestCode == REQUEST_BACKUP) {
            final boolean[] tooLarge = {false};
            inBackground(() -> {
                byte[] document = Backup.exportAll(getApplicationContext(), prefs).getBytes(StandardCharsets.UTF_8);
                if (document.length > Backup.MAX_DOCUMENT_BYTES) {
                    tooLarge[0] = true;
                    throw new java.io.IOException("too large");
                }
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new java.io.IOException("no output");
                    out.write(document);
                }
            }, ok -> {
                if (ok) {
                    Toast.makeText(this, getString(R.string.backup_saved), Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, tooLarge[0] ? getString(R.string.backup_too_large) : getString(R.string.backup_failed),
                            Toast.LENGTH_LONG).show();
                }
            });
        } else if (requestCode == REQUEST_RESTORE) {
            final boolean[] tooLarge = {false};
            inBackground(() -> {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new java.io.IOException("no input");
                    byte[] chunk = new byte[8192];
                    int read;
                    while ((read = in.read(chunk)) != -1) {
                        if (buffer.size() + read > Backup.MAX_DOCUMENT_BYTES) {
                            tooLarge[0] = true;
                            throw new java.io.IOException("too large");
                        }
                        buffer.write(chunk, 0, read);
                    }
                }
                Backup.restoreAll(getApplicationContext(), prefs, new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            }, ok -> {
                if (ok) {
                    afterRestore();
                } else {
                    Toast.makeText(this, tooLarge[0] ? getString(R.string.backup_too_large) : getString(R.string.backup_failed),
                            Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    // ---------------------------------------------------------------- building blocks

    LinearLayout group(String title) {
        if (!TextUtils.isEmpty(title)) {
            TextView header = label(title, 14, 0xFF8AB4F8, 700);
            header.setPadding(dp(14), dp(18), dp(14), dp(8));
            content.addView(header);
        }
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(surface);
        shape.setCornerRadius(dp(Ds.R_CARD));
        group.setBackground(shape);
        group.setClipToOutline(true);
        content.addView(group, new LinearLayout.LayoutParams(-1, -2));
        return group;
    }

    // ---------------------------------------------------------------- 4.15.0-tv: «سريع»

    private String memorySummary() {
        try {
            long[] m = RamCleaner.memoryMb(this);
            return RamCleaner.badge(m[0]).replace("🧹 ", "") + Lang.t(" من ") + RamCleaner.gb(m[1])
                    + Lang.t(" — اضغط لإغلاق تطبيقات الخلفية");
        } catch (Exception quiet) {
            Quiet.log("Settings:memory", quiet);
            return Lang.t("اضغط لإغلاق تطبيقات الخلفية");
        }
    }

    private void cleanMemory(final View rowView) {
        final TextView sub = subOf(rowView);
        if (sub != null) sub.setText(Lang.t("🧹 جارٍ التنظيف…"));
        RamCleaner.clean(this, RamCleaner.launcherPackages(this), (before, after, total, apps) -> {
            Toast.makeText(this, RamCleaner.summary(before, after, total, apps), Toast.LENGTH_LONG).show();
            if (sub != null) sub.setText(memorySummary());
        });
    }

    private static TextView subOf(View rowView) {
        if (!(rowView instanceof LinearLayout)) return null;
        View texts = ((LinearLayout) rowView).getChildAt(0);
        if (!(texts instanceof LinearLayout) || ((LinearLayout) texts).getChildCount() < 2) return null;
        View sub = ((LinearLayout) texts).getChildAt(1);
        return sub instanceof TextView ? (TextView) sub : null;
    }

    /** Back to the home, which opens {@code what} there (HomeActivity.OPEN). */
    private void openOnHome(String what) {
        Intent i = new Intent(this, HomeActivity.class).putExtra(HomeActivity.OPEN, what)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        finish();
    }

    private void openSystem(String action) {
        try {
            startActivity(new Intent(action));
        } catch (Exception first) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
            } catch (Exception quiet) {
                Quiet.log("Settings:system", quiet);
            }
        }
    }

    View row(LinearLayout group, String title, String summary, View end, View.OnClickListener click) {
        if (group.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(divider);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.6f)));
            params.setMarginStart(dp(20));
            params.setMarginEnd(dp(20));
            group.addView(line, params);
        }
        final LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(64));
        row.setPadding(dp(20), dp(12), dp(16), dp(12));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        final TextView titleView = label(title, 17, text, 600);
        TextView sub = null;
        texts.addView(titleView);
        if (!TextUtils.isEmpty(summary)) {
            final int subColor = subtext;
            sub = label(summary, 13, subColor, 500);
            sub.setPadding(0, dp(2), 0, 0);
            texts.addView(sub);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        if (end != null) {
            row.addView(end);
        }
        if (click != null) {
            final Drawable idleBg = new RippleDrawable(ColorStateList.valueOf(night ? 0x22FFFFFF : 0x14000000), null, null);
            final GradientDrawable focusedBg = new GradientDrawable();
            // 4.17.1-tv: the home's focus: a gold ring, the words stay white.
            focusedBg.setColor(0x14FFFFFF);
            focusedBg.setStroke(dp(2), Ds.ACCENT);
            focusedBg.setCornerRadius(dp(Ds.R_CARD));
            final TextView subView = sub;
            final int subIdle = sub == null ? 0 : sub.getCurrentTextColor();
            row.setBackground(idleBg);
            row.setFocusable(true);
            row.setClickable(true);
            row.setOnClickListener(click);
            row.setOnFocusChangeListener((v, focused) -> {
                v.setBackground(focused ? focusedBg : idleBg);
                if (subView != null) subView.setTextColor(focused ? text : subIdle);
                if (focused && settingsScroll != null) {
                    settingsScroll.post(() -> {
                        int topY = ((View) v.getParent()).getTop() + v.getTop();
                        int target = Math.max(0, topY - settingsScroll.getHeight() / 3);
                        settingsScroll.smoothScrollTo(0, target);
                    });
                }
            });
        }
        group.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    View toggle(LinearLayout group, String title, String summary, boolean checked, boolean enabled,
                CompoundButton.OnCheckedChangeListener change) {
        return toggle(group, title, summary, checked, enabled, change, null);
    }

    /** A switch row; {@code before} (when given) sits just before the switch, like the prayer reminder's bell. */
    View toggle(LinearLayout group, String title, String summary, boolean checked, boolean enabled,
                CompoundButton.OnCheckedChangeListener change, View before) {
        final Switch toggle = new Switch(this);
        // Sara Home's gold instead of Android's default purple.
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new android.content.res.ColorStateList(states, new int[]{0xFFF0C66E, 0xFFB8BECB}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(states, new int[]{0xFFF0C66E, 0x66FFFFFF}));
        toggle.setChecked(checked);
        toggle.setEnabled(enabled);
        toggle.setFocusable(false);
        toggle.setClickable(false);
        toggle.setOnCheckedChangeListener(change);
        View end = toggle;
        if (before != null) {
            LinearLayout both = new LinearLayout(this);
            both.setGravity(Gravity.CENTER_VERTICAL);
            both.addView(before);
            both.addView(toggle);
            end = both;
        }
        View row = row(group, title, summary, end, enabled ? v -> toggle.toggle() : null);
        row.setAlpha(enabled ? 1f : 0.5f);
        return row;
    }

    TextView label(String value, int sizeSp, int color, int weight) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(Fonts.size(sizeSp));
        view.setTextColor(color);
        view.setTypeface(Fonts.of(weight));
        return view;
    }

    int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
