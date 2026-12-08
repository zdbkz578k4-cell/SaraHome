package com.example.duohome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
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
import android.view.WindowInsets;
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
    static final int[] ACCENTS = {Color.rgb(101, 103, 191), Color.rgb(57, 117, 183), Color.rgb(194, 91, 125), Color.rgb(58, 137, 118)};
    static final int[] ACCENT_NAMES = {R.string.accent_iris, R.string.accent_ocean, R.string.accent_rose, R.string.accent_jade};

    private SharedPreferences prefs;
    private LinearLayout content;
    private boolean night;
    private int background;
    private int surface;
    private int text;
    private int subtext;
    private int divider;
    private int accent;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(L10n.wrap(base));
    }

    @Override
    protected void onCreate(Bundle bundle) {
        L10n.init(this);
        Fonts.init(this);
        setTheme(Fonts.theme(true));
        super.onCreate(bundle);
        HomeActivity.ensureVersion(this);
        prefs = getSharedPreferences("duo_home", 0);
        MenuStyle.refresh(this); // 4.8.6-car: the settings follow the backdrop like every menu
        night = true || (Build.VERSION.SDK_INT >= 29
                && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        background = MenuStyle.c(0xFF0D1322);
        surface = MenuStyle.c(0xFF182238);
        text = night ? MenuStyle.c(0xFFF5F7FF) : 0xFF111114;
        subtext = MenuStyle.c(0xFFB0BDD6);
        divider = night ? MenuStyle.c(0x22FFFFFF) : 0x14000000;
        ScrollView scroll = new ScrollView(this);
        settingsScroll = scroll;
        scroll.setBackgroundColor(background);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), 0, dp(16), dp(24));
        // A tablet or an open foldable: the settings in a column of a comfortable width in the middle.
        int widthDp = getResources().getConfiguration().screenWidthDp;
        FrameLayout.LayoutParams contentParams = new FrameLayout.LayoutParams(widthDp > 720 ? dp(680) : -1, -2,
                Gravity.CENTER_HORIZONTAL);
        scroll.addView(content, contentParams);
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                } else {
                    view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                            insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                }
                return insets;
            }
        });
        setContentView(scroll);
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

    private void build() {
        accent = 0xFFD4A853;
        content.removeAllViews();
        buildPage();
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

    private void buildPage() {
        TextView title = label(L10n.t("إعدادات سارة هوم للسيارة"), 28, MenuStyle.c(0xFFFFD27A), 700);
        title.setGravity(Gravity.BOTTOM | Gravity.START);
        title.setPadding(dp(12), 0, dp(12), dp(14));
        content.addView(title, new LinearLayout.LayoutParams(-1, dp(86)));

        // 1. المظهر والتصاميم (الترتيب أ/ب + خلفيات كريمية وسعودية + 5 مشغلات + 5 بطاقات مباريات)
        LinearLayout look = group(L10n.t("المظهر والتصاميم"));
        // 4.8.1: the whole launcher in Arabic (default) or English; both names are shown in both languages.
        row(look, L10n.t("اللغة / Language"), L10n.EN.equals(L10n.language(prefs)) ? "English" : L10n.t("العربية"), null, v -> pickLanguage());
        // 4.8.1 (owner's decision): one chosen background, applied at once; no day/night switch in the settings.
        String tvBgName = CarBackdrops.name(CarBackdrops.byId(CarBackdrops.resolveThemeId(prefs, System.currentTimeMillis())));
        row(look, L10n.t("الخلفيات"), tvBgName, null, v -> pickBackdrop());
        // 4.10.0-car: the theme studio: one tap sets a backdrop with a matching clock; then the clock and the car apart.
        row(look, L10n.t("استوديو الثيمات"), L10n.t("خلفية وساعة متناسقتان بلمسة واحدة"), null, v -> pickStudio());
        final String[] clockIds = {"classic", "duo", "thin", "auto"};
        final String[] clockNames = {L10n.t("كلاسيكية"), L10n.t("ثنائية: ساعة عريضة ودقائق رفيعة"), L10n.t("رفيعة"), L10n.t("تلقائية حسب الوقت")};
        String clockNow = prefs.getString(HomeDeck.PREF_CLOCK, "classic");
        int clockIdx = 0;
        for (int i = 0; i < clockIds.length; i++) if (clockIds[i].equals(clockNow)) clockIdx = i;
        row(look, L10n.t("شكل الساعة"), clockNames[clockIdx], null,
                v -> showMenuDialog(L10n.t("شكل الساعة"), clockNames, which -> {
                    prefs.edit().putString(HomeDeck.PREF_CLOCK, clockIds[which]).apply();
                    bumpStamp();
                    build();
                }));
        final String[] carNames = new String[LiveScene.CAR_NAMES.length];
        for (int i = 0; i < carNames.length; i++) carNames[i] = L10n.t(LiveScene.CAR_NAMES[i]);
        int carNow = prefs.getInt(LiveScene.PREF_CAR, LiveScene.CAR_COLORS[0]);
        int carIdx = 0;
        for (int i = 0; i < LiveScene.CAR_COLORS.length; i++) if (LiveScene.CAR_COLORS[i] == carNow) carIdx = i;
        row(look, L10n.t("لون سيارتي في «سارة هوم الحيّة»"), carNames[carIdx], null,
                v -> showMenuDialog(L10n.t("لون السيارة"), carNames, which -> {
                    prefs.edit().putInt(LiveScene.PREF_CAR, LiveScene.CAR_COLORS[which]).apply();
                    bumpStamp();
                    build();
                }));
        // 4.8.7-car: the redesigned home (on by default); off brings back the classic one with its three cards.
        toggle(look, L10n.t("الواجهة الجديدة"), L10n.t("الساعة والصلاة، وما يُشغَّل، وإلى أين، والمباراة القادمة، وأزرار ثابتة في الأسفل"),
                prefs.getBoolean(HomeDeck.PREF_ON, true), true,
                (button, on) -> prefs.edit().putBoolean(HomeDeck.PREF_ON, on).apply());
        // 4.9.0-car: the standby screen and the greeting.
        final int[] sbChoices = Standby.CHOICES;
        final String[] sbNames = {L10n.t("معطّلة"), L10n.t("بعد دقيقة"), L10n.t("بعد 3 دقائق"), L10n.t("بعد 5 دقائق"), L10n.t("بعد 10 دقائق")};
        int sbNow = Standby.minutes(prefs);
        int sbIdx = 2;
        for (int i = 0; i < sbChoices.length; i++) if (sbChoices[i] == sbNow) sbIdx = i;
        row(look, L10n.t("شاشة الانتظار"), sbNames[sbIdx] + (sbIdx == 0 ? "" : " " + L10n.t("بلا لمس والسيارة واقفة: ساعة كبيرة على أسود")), null,
                v -> showMenuDialog(L10n.t("شاشة الانتظار"), sbNames, which -> {
                    prefs.edit().putInt(Standby.PREF_MIN, sbChoices[which]).apply();
                    recreate();
                }));
        toggle(look, L10n.t("الطقس الحي على الخلفية"), L10n.t("قطرات المطر على الزجاج وقت المطر، وثلج، وضباب؛ تهدأ أثناء القيادة"),
                prefs.getBoolean(WeatherLayer.PREF_ON, true), true,
                (button, on) -> prefs.edit().putBoolean(WeatherLayer.PREF_ON, on).apply());
        toggle(look, L10n.t("الترحيب الصوتي"), L10n.t("أول تشغيل كل يوم: صباح الخير، والطقس، ومباراة اليوم، وموعد الصيانة إن قرب"),
                prefs.getBoolean(Greeting.PREF_ON, true), true,
                (button, on) -> prefs.edit().putBoolean(Greeting.PREF_ON, on).apply());
        String greetName = prefs.getString(Greeting.PREF_NAME, "");
        row(look, L10n.t("اسمك في الترحيب"), greetName.isEmpty() ? L10n.t("بلا اسم · المس لكتابته") : greetName, null, v -> {
            final android.widget.EditText input = new android.widget.EditText(this);
            input.setText(prefs.getString(Greeting.PREF_NAME, ""));
            input.setSingleLine(true);
            new android.app.AlertDialog.Builder(this, MenuStyle.dialogTheme(this)).setTitle(L10n.t("اسمك في الترحيب")).setView(input)
                    .setPositiveButton(L10n.t("حفظ"), (d, w) -> {
                        prefs.edit().putString(Greeting.PREF_NAME, input.getText().toString().trim()).apply();
                        recreate();
                    }).setNegativeButton(L10n.t("إلغاء"), null).show();
        });
        int cols = Math.max(4, Math.min(6, prefs.getInt(CarBackdrops.PREF_COLUMNS, 5)));
        row(look, L10n.t("عدد أعمدة التطبيقات"), cols + L10n.t(" أعمدة في الصف (4 / 5 / 6)"), null, v -> pickColumns());

        // 2. التطبيقات والمباريات
        LinearLayout apps = group(L10n.t("التطبيقات والمباريات"));
        java.util.Set<String> pickedLeagues = Matches.leagues(prefs);
        java.util.List<Matches.Team> pickedTeams = Matches.teams(prefs);
        String matchSub = pickedLeagues.size() + L10n.t(" دوري · ") + pickedTeams.size() + L10n.t(" نادي مفضّل");
        row(apps, getString(R.string.card_matches), matchSub, null, v -> pickMatchMenu());
        int hiddenCount = tvHiddenKeys().size();
        row(apps, getString(R.string.hidden_apps),
                hiddenCount == 0 ? L10n.t("لا توجد تطبيقات مخفية") : hiddenCount + L10n.t(" تطبيق مخفي (اضغط لإظهاره)"),
                null, v -> pickHiddenApps());
        boolean isDefault = DefaultHome.isDefault(this);
        row(apps, L10n.t("النسخ الاحتياطي والاستعادة (JSON)"), L10n.t("حفظ واستعادة كل إعداداتك"), null, v -> pickBackupMenu());
        row(apps, getString(R.string.set_default_home), getString(isDefault ? R.string.default_on : R.string.default_off), null,
                v -> DefaultHome.ask(this));

        // 3. الصلاة والطقس والأخبار (نوافذ داكنة، تعمل بلا GPS)
        LinearLayout today = group(L10n.t("الصلاة والطقس والأخبار"));
        row(today, L10n.t("الموقع للمواقيت والطقس"), Places.followsCar(prefs)
                ? L10n.t("موقع السيارة (GPS)") + (Places.hasFix(prefs) ? " · " + Places.fixName(this, prefs) : L10n.t(" · يحدد الموقع…"))
                : L10n.t("مدينة ثابتة: ") + Places.city(prefs).name, null, v -> pickCity());
        toggle(today, getString(R.string.prayer_times), getString(R.string.prayer_toggle_summary),
                prefs.getBoolean("prayer_on", true), true, (button, on) -> {
                    prefs.edit().putBoolean("prayer_on", on).apply();
                    bumpStamp();
                });
        // 15 The bell, with the five prayers it tells of, rings once when the reminder is turned on.
        final android.widget.ImageView bell = new android.widget.ImageView(this);
        bell.setImageDrawable(new Glyphs(Glyphs.BELL, MenuStyle.c(0xFFF0C66E), dp(22)));
        final LinearLayout bellBox = new LinearLayout(this);
        bellBox.setGravity(Gravity.CENTER_VERTICAL);
        bellBox.addView(bell, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView five = label(L10n.t("5"), 14, MenuStyle.c(0xFFF0C66E), 700);
        five.setPadding(dp(3), 0, dp(10), 0);
        bellBox.addView(five);
        toggle(today, L10n.t("تنبيه دخول وقت الصلاة"), L10n.t("شريط زجاجي هادئ أعلى الشاشة لمدة 12 ثانية عند دخول كل صلاة من الخمس"),
                prefs.getBoolean(CarHome.PREF_PRAYER_BANNER, true), true, (button, on) -> {
                    prefs.edit().putBoolean(CarHome.PREF_PRAYER_BANNER, on).apply();
                    if (on) CarUi.ring(bell);
                    bellBox.setAlpha(on ? 1f : 0.45f);
                }, bellBox);
        bellBox.setAlpha(prefs.getBoolean(CarHome.PREF_PRAYER_BANNER, true) ? 1f : 0.45f);
        toggle(today, getString(R.string.weather), getString(R.string.weather_summary),
                prefs.getBoolean("weather_on", true), true, (button, on) -> {
                    prefs.edit().putBoolean("weather_on", on).apply();
                    bumpStamp();
                });
        row(today, getString(R.string.news_sources), NewsSources.summary(prefs), null, v -> pickNewsSources());
        String method = prefs.getString("prayer_method", "auto");
        String methodText = "auto".equals(method)
                ? getString(R.string.method_auto_now, getString(methodName(Prayers.method(prefs))))
                : getString(methodName(method));
        row(today, getString(R.string.calc_method), methodText, null, v -> pickPrayerMethod());

        // القيادة والطريق
        LinearLayout road = group(L10n.t("القيادة والطريق"));
        final String[] driveModes = {"auto", "always", "off"};
        final String[] driveNames = {L10n.t("تلقائي: حين تسير السيارة"), L10n.t("دائمًا"), L10n.t("معطّل")};
        String mode = DriveScreen.mode(prefs);
        int modeIdx = "always".equals(mode) ? 1 : "off".equals(mode) ? 2 : 0;
        boolean located = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        row(road, L10n.t("وضع القيادة"), driveNames[modeIdx] + (located || modeIdx != 0 ? "" : L10n.t(" · يحتاج إذن الموقع")), null,
                v -> showMenuDialog(L10n.t("وضع القيادة: أزرار كبيرة فقط أثناء السير"), driveNames, which -> {
                    prefs.edit().putString(DriveScreen.PREF_MODE, driveModes[which]).apply();
                    recreate();
                }));
        // [agent-car-features] hook: drive safety lock (default on)
        toggle(road, L10n.t("أمان القيادة"), L10n.t("أثناء السير: لا تفاصيل للمباريات ولا صفحات أخبار ولا نصوص طويلة؛ القرآن والإذاعة والصلاة والملاحة فقط، بأزرار كبيرة"),
                prefs.getBoolean(DriveScreen.PREF_SAFETY, true), true,
                (button, on) -> prefs.edit().putBoolean(DriveScreen.PREF_SAFETY, on).apply());
        // 4.9.0-car: the rest reminder on any drive, its time chosen here.
        final int[] restChoices = TripTracker.REST_CHOICES;
        final String[] restNames = {L10n.t("معطّل"), L10n.t("بعد ساعة"), L10n.t("بعد ساعة ونصف"), L10n.t("بعد ساعتين"), L10n.t("بعد 3 ساعات")};
        int restNow = prefs.getInt(TripTracker.PREF_REST_MIN, 120);
        int restIdx = 3;
        for (int i = 0; i < restChoices.length; i++) if (restChoices[i] == restNow) restIdx = i;
        row(road, L10n.t("تذكير الاستراحة"), restNames[restIdx] + (restIdx == 0 ? "" : " " + L10n.t("من القيادة المتواصلة")), null,
                v -> showMenuDialog(L10n.t("تذكير الاستراحة"), restNames, which -> {
                    prefs.edit().putInt(TripTracker.PREF_REST_MIN, restChoices[which]).apply();
                    recreate();
                }));
        toggle(road, L10n.t("رفيق السفر"), L10n.t("في السفر وحده: دعاء السفر عند الخروج، وتنبيه قبل الصلاة بعشرين دقيقة، وملخص الوصول"),
                prefs.getBoolean(DriveScreen.PREF_COMPANION, true), true,
                (button, on) -> prefs.edit().putBoolean(DriveScreen.PREF_COMPANION, on).apply());
        toggle(road, L10n.t("شاشة الركاب الخلفية"), L10n.t("إذا وُصلت بالعلبة شاشة ثانية: الآية التي تُتلى الآن بخط كبير، واسم السورة والقارئ"),
                prefs.getBoolean(RearScreen.PREF, true), true,
                (button, on) -> prefs.edit().putBoolean(RearScreen.PREF, on).apply());
        row(road, L10n.t("فحص الشاشة الثانية"), RearScreen.describe(this), null,
                v -> L10n.toast(this, RearScreen.describe(this), Toast.LENGTH_LONG).show());
        long savedBytes = SurahDownloads.totalBytes(this);
        row(road, L10n.t("السور المحفوظة للطريق"), savedBytes == 0 ? L10n.t("لا شيء محفوظ؛ احفظ السور من مكتبة القرآن (السهم بجانب السورة)")
                : String.format(java.util.Locale.US, L10n.t("%.0f م.ب في العلبة · المس لحذفها كلها"), savedBytes / 1048576.0), null,
                savedBytes == 0 ? null : v -> CarUi.swipeDialog(this, L10n.t("حذف السور المحفوظة"), L10n.t("تُحذف كل السور المحفوظة للطريق من العلبة."),
                        L10n.t("اسحب للحذف"), () -> {
                            SurahDownloads.deleteAll(this);
                            recreate();
                        }));
        // 4.8.6-car: «لوحة الرحلة» and «أين سيارتي؟» (a location service while driving).
        toggle(road, L10n.t("لوحة الرحلة وأين سيارتي"), L10n.t("تُحسب الرحلة ويُحفظ مكان الوقوف وحده حين تقف السيارة؛ يبقى كله في العلبة"),
                prefs.getBoolean(TripService.PREF_ON, true), true,
                (button, on) -> {
                    prefs.edit().putBoolean(TripService.PREF_ON, on).apply();
                    if (!on) stopService(new android.content.Intent(this, TripService.class));
                });
        // 4.8.6-car: «يُشغَّل الآن» (Spotify, Anghami, the phone over Bluetooth ...) needs the notification access.
        boolean npOn = NowPlaying.permitted(this);
        row(road, L10n.t("يُشغَّل الآن: التطبيقات والبلوتوث"), npOn
                        ? L10n.t("مسموح: يظهر في البطاقة اليمنى ما يشغّله أي تطبيق أو الجوال عبر البلوتوث · المس للتغيير")
                        : L10n.t("المس لتسمح بالوصول إلى الإشعارات (مرة واحدة)؛ لا تُقرأ الإشعارات ولا تُحفظ، يُقرأ ما يُشغَّل فقط"),
                null, v -> {
                    try {
                        startActivity(NowPlaying.grantIntent(this));
                    } catch (Exception e) {
                        Net.warn("now playing grant", e);
                    }
                });
        row(road, L10n.t("فحص قدرات الصوت"), L10n.t("ما تتيحه العلبة للأمر الصوتي القادم: التعرف على الكلام، ودون شبكة، والميكروفون، والصوت العربي"),
                null, v -> showAudioCaps());

        // 4. حول التطبيق
        LinearLayout about = group(getString(R.string.about));
        row(about, getString(R.string.app_name), getString(R.string.version_label, HomeActivity.VERSION_NAME), null, null);
        row(about, L10n.t("فحص التحديثات المباشرة (GitHub Releases)"), L10n.t("التحقق من وجود إصدار أحدث لنسخة السيارة على ") + CarUpdater.REPO,
                null, v -> CarUpdater.checkNow(this, prefs));
        // [agent-car-features] hook: OTA settings (automatic is off by default until the signing key is rotated)
        toggle(about, L10n.t("التحديث التلقائي"), L10n.t("فحص يومي على شبكة غير محدودة، وتثبيت بعد التحقق من البصمة والتوقيع، والسيارة متوقفة فقط"),
                prefs.getBoolean(OtaUpdater.PREF_AUTO, false), true,
                (button, on) -> { prefs.edit().putBoolean(OtaUpdater.PREF_AUTO, on).apply(); OtaUpdater.schedule(this); });
        toggle(about, L10n.t("القناة التجريبية"), L10n.t("اعرض الإصدارات التجريبية (Pre-release) أيضًا"),
                prefs.getBoolean(OtaUpdater.PREF_BETA, false), true,
                (button, on) -> prefs.edit().putBoolean(OtaUpdater.PREF_BETA, on).apply());

    }

    private java.util.Set<String> tvHiddenKeys() {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        String saved = prefs.getString("hidden", "");
        for (String token : saved.split("\\|")) {
            if (!token.isEmpty()) keys.add(token);
        }
        return keys;
    }

    private void pickLanguage() {
        final String[] codes = {L10n.AR, L10n.EN};
        String current = L10n.language(prefs);
        String[] items = {(L10n.AR.equals(current) ? "✓ " : "") + L10n.t("العربية"),
                (L10n.EN.equals(current) ? "✓ " : "") + "English"};
        showMenuDialog(L10n.t("اللغة / Language"), items, which -> {
            if (codes[which].equals(L10n.language(prefs))) return;
            L10n.setLanguage(this, codes[which]);
            bumpStamp();
            recreate(); // the settings now; the home rebuilds itself when it comes back
        });
    }

    private void pickBackupMenu() {
        final java.io.File localBackup = new java.io.File(getFilesDir(), "SaraHome-LocalBackup.json");
        String[] items = {
                L10n.t("💾 حفظ نسخة احتياطية محلية الآن (JSON)"),
                localBackup.exists() ? L10n.t("♻️ استعادة آخر نسخة محلية محفوظة") : L10n.t("♻️ استعادة نسخة محلية (لا توجد نسخة بعد)"),
                L10n.t("📁 حفظ نسخة في ملف تختاره (ذاكرة الجهاز أو USB)"),
                L10n.t("📂 استعادة نسخة من ملف")
        };
        showMenuDialog(L10n.t("النسخ الاحتياطي والاستعادة (JSON)"), items, which -> {
            if (which == 0) {
                L10n.toast(this, L10n.t("جارٍ حفظ النسخة الاحتياطية..."), Toast.LENGTH_SHORT).show();
                inBackground(() -> {
                    String json = Backup.exportAll(getApplicationContext(), prefs);
                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(localBackup)) {
                        fos.write(json.getBytes(StandardCharsets.UTF_8));
                    }
                }, ok -> L10n.toast(this, ok ? L10n.t("تم حفظ النسخة الاحتياطية بنجاح ✓") : L10n.t("تعذر حفظ النسخة الاحتياطية"),
                        Toast.LENGTH_SHORT).show());
            } else if (which == 1) {
                if (!localBackup.exists()) {
                    L10n.toast(this, L10n.t("احفظ نسخة احتياطية أولاً"), Toast.LENGTH_SHORT).show();
                    return;
                }
                // 13 Restoring replaces every setting: it happens only when the slider is dragged to the end.
                CarUi.swipeDialog(this, L10n.t("استعادة آخر نسخة محلية"), L10n.t("تحل إعدادات النسخة المحفوظة محل إعداداتك الحالية كلها."),
                        L10n.t("اسحب للاستعادة"), () -> inBackground(() -> {
                            byte[] data = java.nio.file.Files.readAllBytes(localBackup.toPath());
                            Backup.restoreAll(getApplicationContext(), prefs, new String(data, StandardCharsets.UTF_8));
                        }, ok -> {
                            if (ok) {
                                afterRestore();
                            } else {
                                L10n.toast(this, L10n.t("تعذر استعادة النسخة"), Toast.LENGTH_SHORT).show();
                            }
                        }));
            } else if (which == 2) {
                startBackup();
            } else if (which == 3) {
                CarUi.swipeDialog(this, L10n.t("استعادة نسخة من ملف"), L10n.t("تختار الملف بعد السحب، فتحل إعداداته محل إعداداتك الحالية كلها."),
                        L10n.t("اسحب ثم اختر الملف"), this::startRestore);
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
        CarBackdrops.touch(prefs); // the restored photo keeps its id: the home must still draw it anew
        bumpStamp();
        try {
            ReminderReceiver.schedule(this);
        } catch (Exception ignored) {
        }
        L10n.toast(this, L10n.t("تمت استعادة الإعدادات بنجاح ✓"), Toast.LENGTH_SHORT).show();
        build();
    }

    private void pickColumns() {
        String[] items = {L10n.t("4 أعمدة (بطاقات أكبر)"), L10n.t("5 أعمدة (متوازن — افتراضي)"), L10n.t("6 أعمدة (عرض مكثّف)")};
        final int[] vals = {4, 5, 6};
        showMenuDialog(L10n.t("اختر عدد أعمدة التطبيقات"), items, which -> {
            prefs.edit().putInt(CarBackdrops.PREF_COLUMNS, vals[which]).apply();
            bumpStamp();
            L10n.toast(this, L10n.t("تم التبديل إلى ") + vals[which] + L10n.t(" أعمدة"), Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickHiddenApps() {
        final java.util.ArrayList<String> keys = new java.util.ArrayList<>(tvHiddenKeys());
        if (keys.isEmpty()) {
            L10n.toast(this, L10n.t("لا توجد تطبيقات مخفية حالياً"), Toast.LENGTH_SHORT).show();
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
            } catch (Exception ignored) {
            }
            labels[i] = lbl;
            checked[i] = true; // checked = stays hidden; uncheck to restore
        }
        showMultiCheckDialog(L10n.t("التطبيقات المخفية (أزل التحديد لإظهار التطبيق)"), labels, checked, () -> {
            java.util.ArrayList<String> remaining = new java.util.ArrayList<>();
            for (int i = 0; i < keys.size(); i++) {
                if (checked[i]) remaining.add(keys.get(i));
            }
            prefs.edit().putString("hidden", TextUtils.join("|", remaining)).apply();
            bumpStamp();
            L10n.toast(this, L10n.t("تم تحديث التطبيقات المخفية"), Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickCity() {
        final PrayerTimes.City[] cities = PrayerTimes.CITIES;
        String currentId = prefs.getString("prayer_city", "riyadh");
        boolean car = Places.followsCar(prefs);
        String[] names = new String[cities.length + 1];
        names[0] = (car ? "✓ " : "") + L10n.t("📍 موقع السيارة (GPS)");
        for (int i = 0; i < cities.length; i++) {
            names[i + 1] = (!car && cities[i].id.equals(currentId) ? "✓ " : "") + cities[i].name;
        }
        showMenuDialog(L10n.t("مواقيت الصلاة والطقس: موقع السيارة أو مدينة"), names, which -> {
            if (which == 0) {
                Places.followCar(prefs);
                prefs.edit().putBoolean(CarHome.PREF_CITY_CHOSEN, true).apply();
                bumpStamp();
                L10n.toast(this, L10n.t("صارت مواقيت الصلاة والطقس تتبع موقع السيارة"), Toast.LENGTH_SHORT).show();
                build();
                return;
            }
            PrayerTimes.City c = cities[which - 1];
            prefs.edit()
                    .putString("prayer_city", c.id)
                    .putBoolean(Places.PREF_PRAYER_GPS, false)
                    .putBoolean(Places.PREF_WEATHER_GPS, false)
                    .putString("loc_name", c.name)
                    .putFloat("loc_lat", (float) c.lat)
                    .putFloat("loc_lng", (float) c.lng)
                    .putString("loc_country", "SA")
                    .putBoolean(CarHome.PREF_CITY_CHOSEN, true)
                    .remove("wx_time")
                    .apply();
            bumpStamp();
            L10n.toast(this, L10n.t("تم ضبط المدينة على: ") + c.name, Toast.LENGTH_SHORT).show();
            build();
        });
    }

    /**
     * 4.6.1-car: the news sources, each with its state beside its name — when it last answered and how new its newest
     * item is, or why it fails — and «جرّب المصادر الآن» to fetch from all of them at once, even those switched off.
     */
    private void pickNewsSources() {
        final NewsSources.Source[] all = NewsSources.ALL;
        java.util.Set<String> enabled = NewsSources.enabledIds(prefs);
        final boolean[] checked = new boolean[all.length];
        for (int i = 0; i < all.length; i++) checked[i] = enabled.contains(all[i].id);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dp(22), dp(18), dp(22), dp(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(MenuStyle.c(0xF5101829));
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), MenuStyle.c(0x55FFD27A));
        root.setBackground(panelBg);
        FrameLayout head = new FrameLayout(this);
        TextView hdr = label(L10n.t("مصادر الأخبار"), 17, MenuStyle.c(0xFFFFD27A), 700);
        head.addView(hdr, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));
        TextView every = label(L10n.t("يُجلب كل 15 دقيقة"), 12, MenuStyle.c(0xFF9AA3B5), 500);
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
            java.text.DateFormat clock = android.text.format.DateFormat.getTimeFormat(this);
            for (int i = 0; i < all.length; i++) {
                String[] h = NewsFeed.health(prefs, all[i].id, checked[i], now, clock);
                int c = "green".equals(h[0]) ? 0xFF4CC38A : "red".equals(h[0]) ? 0xFFFF6B78 : MenuStyle.c(0xFF8B93A3);
                states[i].setText("● " + h[1]);
                states[i].setTextColor(c);
            }
        };
        for (int i = 0; i < all.length; i++) {
            final int idx = i;
            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setClickable(true);
            names[i] = label("", 14, MenuStyle.c(0xFFF5F7FF), 600);
            // Right to left whatever the first letter: «BBC» stood on the left before.
            names[i].setTextDirection(L10n.textDir());
            row.addView(names[i], new LinearLayout.LayoutParams(-2, -2));
            states[i] = label("", 11, MenuStyle.c(0xFF8B93A3), 500);
            states[i].setSingleLine(true);
            states[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            states[i].setTextDirection(L10n.textDir());
            states[i].setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1f);
            sl.setMarginStart(dp(12));
            row.addView(states[i], sl);
            restyle[i] = () -> {
                boolean sel = checked[idx];
                names[idx].setText((sel ? "☑  " : "☐  ") + all[idx].name);
                names[idx].setTextColor(sel ? MenuStyle.c(0xFFFFD27A) : MenuStyle.c(0xFFF5F7FF));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(sel ? MenuStyle.c(0x1EFFD27A) : MenuStyle.c(0x10FFFFFF));
                bg.setCornerRadius(dp(12));
                bg.setStroke(dp(1), sel ? MenuStyle.c(0x55FFD27A) : MenuStyle.c(0x18FFFFFF));
                row.setBackground(bg);
            };
            restyle[i].run();
            CarUi.pressable(row, dp(12));
            row.setOnClickListener(v -> {
                checked[idx] = !checked[idx];
                restyle[idx].run();
                showStates.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(6);
            box.addView(row, lp);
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
        final TextView saveBtn = label(L10n.t("حفظ"), 15, MenuStyle.c(0xFF0E111C), 700);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(dp(28), dp(10), dp(28), dp(10));
        saveBtn.setClickable(true);
        GradientDrawable sIdle = new GradientDrawable();
        sIdle.setColor(MenuStyle.c(0xFFFFD27A));
        sIdle.setCornerRadius(dp(14));
        saveBtn.setBackground(sIdle);
        CarUi.pressable(saveBtn, dp(14));
        saveBtn.setOnClickListener(v -> {
            java.util.HashSet<String> ids = new java.util.HashSet<>();
            for (int i = 0; i < all.length; i++) {
                if (checked[i]) ids.add(all[i].id);
            }
            if (ids.isEmpty()) {
                L10n.toast(this, getString(R.string.news_sources_empty), Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            NewsSources.save(prefs, ids);
            prefs.edit().remove("news_time").apply(); // fetched afresh when the home comes back
            bumpStamp();
            L10n.toast(this, L10n.t("تم حفظ مصادر الأخبار"), Toast.LENGTH_SHORT).show();
            build();
        });
        actions.addView(saveBtn, new LinearLayout.LayoutParams(-2, -2));
        final TextView tryBtn = label(L10n.t("جرّب المصادر الآن"), 14, MenuStyle.c(0xFFFFD27A), 700);
        tryBtn.setGravity(Gravity.CENTER);
        tryBtn.setPadding(dp(20), dp(10), dp(20), dp(10));
        tryBtn.setClickable(true);
        GradientDrawable tIdle = new GradientDrawable();
        tIdle.setColor(0x00000000);
        tIdle.setCornerRadius(dp(14));
        tIdle.setStroke(dp(1), MenuStyle.c(0xAAFFD27A));
        tryBtn.setBackground(tIdle);
        CarUi.pressable(tryBtn, dp(14));
        tryBtn.setOnClickListener(v -> {
            tryBtn.setEnabled(false);
            tryBtn.setText(L10n.t("جارٍ التجريب…"));
            new Thread(() -> {
                NewsFeed.refresh(prefs, java.util.Arrays.asList(all));
                runOnUiThread(() -> {
                    tryBtn.setEnabled(true);
                    tryBtn.setText(L10n.t("جرّب المصادر الآن"));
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
    }

    private void pickPrayerMethod() {
        final String[] methods = new String[PrayerTimes.METHODS.length + 1];
        methods[0] = "auto";
        System.arraycopy(PrayerTimes.METHODS, 0, methods, 1, PrayerTimes.METHODS.length);
        String current = prefs.getString("prayer_method", "auto");
        String[] names = new String[methods.length];
        for (int i = 0; i < methods.length; i++) {
            String base = i == 0 ? getString(R.string.method_auto) : getString(methodName(methods[i]));
            names[i] = (methods[i].equals(current) ? "✓ " : "") + base;
        }
        showMenuDialog(getString(R.string.calc_method), names, which -> {
            prefs.edit().putString("prayer_method", methods[which]).apply();
            bumpStamp();
            L10n.toast(this, L10n.t("تم تحديث طريقة حساب الصلاة"), Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickMatchMenu() {
        java.util.Set<String> leagues = Matches.leagues(prefs);
        java.util.List<Matches.Team> teams = Matches.teams(prefs);
        String[] items = {
                L10n.t("اختيار الدوريات (") + leagues.size() + L10n.t(" مفعّل)"),
                L10n.t("اختيار الأندية المفضّلة (") + teams.size() + L10n.t(" نادي)")
        };
        showMenuDialog(L10n.t("الدوريات والأندية المفضّلة"), items, which -> {
            if (which == 0) {
                pickLeagues();
            } else {
                pickTeamsLeague();
            }
        });
    }

    private void pickLeagues() {
        final java.util.Set<String> enabled = new java.util.LinkedHashSet<>(Matches.leagues(prefs));
        final String[] names = new String[Matches.LEAGUES.length];
        final boolean[] checked = new boolean[Matches.LEAGUES.length];
        for (int i = 0; i < Matches.LEAGUES.length; i++) {
            String ch = Matches.LEAGUES[i][2];
            names[i] = Matches.LEAGUES[i][1] + (ch.isEmpty() ? "" : " · " + ch);
            checked[i] = enabled.contains(Matches.LEAGUES[i][0]);
        }
        showMultiCheckDialog(L10n.t("اختر الدوريات"), names, checked, () -> {
            java.util.LinkedHashSet<String> next = new java.util.LinkedHashSet<>();
            for (int i = 0; i < Matches.LEAGUES.length; i++) {
                if (checked[i]) next.add(Matches.LEAGUES[i][0]);
            }
            if (next.isEmpty()) {
                L10n.toast(this, L10n.t("اختر دورياً واحداً على الأقل"), Toast.LENGTH_SHORT).show();
                return;
            }
            Matches.saveLeagues(prefs, next);
            bumpStamp();
            L10n.toast(this, L10n.t("تم حفظ ") + next.size() + L10n.t(" دوري"), Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTeamsLeague() {
        String[] names = new String[Matches.TEAM_SOURCES.length];
        for (int i = 0; i < Matches.TEAM_SOURCES.length; i++) {
            names[i] = Matches.leagueName(Matches.TEAM_SOURCES[i]);
        }
        showMenuDialog(L10n.t("اختر الدوري لعرض أنديته"), names, which -> {
            final String slug = Matches.TEAM_SOURCES[which];
            L10n.toast(this, L10n.t("جارٍ تحميل أندية ") + Matches.leagueName(slug) + "...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    final java.util.List<String[]> fetched = Matches.fetchTeams(slug);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (fetched.isEmpty()) {
                            L10n.toast(this, L10n.t("لم يتم العثور على أندية"), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        pickTeamsFromList(slug, fetched);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (!isFinishing()) {
                            L10n.toast(this, L10n.t("تعذّر تحميل قائمة الأندية، تحقق من الإنترنت"), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }, "tv-teams").start();
        });
    }

    private void pickTeamsFromList(final String slug, final java.util.List<String[]> fetched) {
        final java.util.List<Matches.Team> saved = new java.util.ArrayList<>(Matches.teams(prefs));
        java.util.Set<String> savedIds = Matches.teamIds(prefs);
        String[] names = new String[fetched.size()];
        final boolean[] checked = new boolean[fetched.size()];
        for (int i = 0; i < fetched.size(); i++) {
            names[i] = Matches.arabic(fetched.get(i)[1]);
            checked[i] = savedIds.contains(fetched.get(i)[0]);
        }
        showMultiCheckDialog(L10n.t("أندية ") + Matches.leagueName(slug), names, checked, () -> {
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
            L10n.toast(this, L10n.t("تم حفظ الأندية المفضّلة (") + next.size() + ")", Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private interface MenuPick { void pick(int index); }

    private void showAudioCaps() {
        final AlertDialog[] shown = new AlertDialog[1];
        AudioCaps.check(this, lines -> {
            StringBuilder body = new StringBuilder();
            for (String line : lines) body.append("• ").append(line).append("\n");
            if (shown[0] != null && shown[0].isShowing()) {
                shown[0].setMessage(body.toString().trim());
            } else {
                shown[0] = new AlertDialog.Builder(this, MenuStyle.dialogTheme(this)).setTitle(L10n.t("فحص قدرات الصوت")).setMessage(body.toString().trim())
                        .setPositiveButton(L10n.t("تم"), null).show();
            }
        });
    }

    private void showMenuDialog(String dialogTitle, String[] items, final MenuPick onPick) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dp(22), dp(18), dp(22), dp(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(MenuStyle.c(0xF5101829));
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), MenuStyle.c(0x55FFD27A));
        root.setBackground(panelBg);

        TextView hdr = label(dialogTitle, 18, MenuStyle.c(0xFFFFD27A), 700);
        hdr.setPadding(dp(6), 0, dp(6), dp(12));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        sc.addView(box, new FrameLayout.LayoutParams(-1, -2));

        final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final TextView tv = label(items[i], 15, MenuStyle.c(0xFFF5F7FF), 600);
            tv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            tv.setPadding(dp(16), dp(13), dp(16), dp(13));
            tv.setClickable(true);
            final GradientDrawable idle = new GradientDrawable();
            idle.setColor(MenuStyle.c(0x12FFFFFF));
            idle.setCornerRadius(dp(14));
            idle.setStroke(dp(1), MenuStyle.c(0x1AFFFFFF));
            tv.setBackground(idle);
            CarUi.pressable(tv, dp(14));
            tv.setOnClickListener(v -> {
                dialog.dismiss();
                onPick.pick(idx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(8);
            box.addView(tv, lp);
        }
        root.addView(sc, new LinearLayout.LayoutParams(-1, items.length > 7 ? dp(330) : -2));
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dp(500), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void showMultiCheckDialog(String dialogTitle, final String[] items, final boolean[] checked, final Runnable onSave) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dp(22), dp(18), dp(22), dp(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(MenuStyle.c(0xF5101829));
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), MenuStyle.c(0x55FFD27A));
        root.setBackground(panelBg);

        TextView hdr = label(dialogTitle, 17, MenuStyle.c(0xFFFFD27A), 700);
        hdr.setPadding(dp(6), 0, dp(6), dp(10));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        final ScrollView sc = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        sc.addView(box, new FrameLayout.LayoutParams(-1, -2));

        final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final TextView rowTv = label((checked[i] ? "☑  " : "☐  ") + items[i], 14, checked[i] ? MenuStyle.c(0xFFFFD27A) : MenuStyle.c(0xFFF5F7FF), 600);
            rowTv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            rowTv.setPadding(dp(14), dp(11), dp(14), dp(11));
            rowTv.setClickable(true);
            final Runnable refreshStyle = () -> {
                boolean sel = checked[idx];
                rowTv.setText((sel ? "☑  " : "☐  ") + items[idx]);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(sel ? MenuStyle.c(0x1EFFD27A) : MenuStyle.c(0x10FFFFFF));
                bg.setCornerRadius(dp(12));
                bg.setStroke(dp(1), sel ? MenuStyle.c(0x55FFD27A) : MenuStyle.c(0x18FFFFFF));
                rowTv.setBackground(bg);
                rowTv.setTextColor(sel ? MenuStyle.c(0xFFFFD27A) : MenuStyle.c(0xFFF5F7FF));
            };
            refreshStyle.run();
            CarUi.pressable(rowTv, dp(12));
            rowTv.setOnClickListener(v -> {
                checked[idx] = !checked[idx];
                refreshStyle.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(6);
            box.addView(rowTv, lp);
        }
        root.addView(sc, new LinearLayout.LayoutParams(-1, dp(310)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.topMargin = dp(12);
        root.addView(actions, actLp);

        final TextView saveBtn = label(L10n.t("حفظ"), 15, MenuStyle.c(0xFF0E111C), 700);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(dp(28), dp(10), dp(28), dp(10));
        saveBtn.setClickable(true);
        final GradientDrawable sIdle = new GradientDrawable();
        sIdle.setColor(MenuStyle.c(0xFFFFD27A));
        sIdle.setCornerRadius(dp(14));
        saveBtn.setBackground(sIdle);
        CarUi.pressable(saveBtn, dp(14));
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
    }

    /** The dark glass gallery of the backdrops, each with a live rendered preview. */
    private void pickBackdrop() {
        final String currentId = CarBackdrops.chosenId(prefs); // 4.8.5-car: «سماء اليوم» itself, not its step
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dp(22), dp(20), dp(22), dp(18));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(MenuStyle.c(0xF5101829));
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), MenuStyle.c(0x55FFD27A));
        root.setBackground(panelBg);

        TextView hdr = label(L10n.t("الخلفيات"), 19, MenuStyle.c(0xFFFFD27A), 700);
        hdr.setPadding(dp(6), 0, dp(6), dp(14));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        // 4.8.1: more themes than fit on the car's short screen: the gallery scrolls (the focused card is kept in view).
        ScrollView gridScroll = new ScrollView(this);
        gridScroll.setVerticalScrollBarEnabled(false);
        gridScroll.setClipChildren(false);
        gridScroll.setClipToPadding(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        grid.setPadding(0, dp(4), 0, dp(4));
        gridScroll.addView(grid, new FrameLayout.LayoutParams(-1, -2));
        root.addView(gridScroll, new LinearLayout.LayoutParams(-1, -2));

        final java.util.List<CarBackdrops.Theme> list = new java.util.ArrayList<>(java.util.Arrays.asList(CarBackdrops.THEMES));
        final boolean hasPhoto = CarBackdrops.hasCustomPhoto(this);
        if (hasPhoto) list.add(CarBackdrops.customTheme());
        final int total = list.size() + 1; // the last card picks a photo from the box

        final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
        LinearLayout row = null;
        for (int i = 0; i < total; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.bottomMargin = dp(12);
                grid.addView(row, rLp);
            }
            final boolean photoCard = i == list.size();
            final CarBackdrops.Theme t = photoCard ? null : list.get(i);
            final boolean chosen = t != null && t.id.equals(currentId);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(8), dp(8), dp(8), dp(8));
            card.setClickable(true);

            final GradientDrawable idleCard = new GradientDrawable();
            idleCard.setColor(chosen ? MenuStyle.c(0x26FFD27A) : MenuStyle.c(0x14FFFFFF));
            idleCard.setCornerRadius(dp(14));
            idleCard.setStroke(dp(chosen ? 2 : 1), chosen ? MenuStyle.c(0xAAFFD27A) : MenuStyle.c(0x22FFFFFF));

            card.setBackground(idleCard);
            CarUi.pressable(card, dp(14));

            View preview;
            if (photoCard) {
                TextView plus = label("＋", 30, MenuStyle.c(0xFFFFD27A), 400);
                plus.setGravity(Gravity.CENTER);
                GradientDrawable dashed = new GradientDrawable();
                dashed.setColor(MenuStyle.c(0x10FFFFFF));
                dashed.setCornerRadius(dp(10));
                dashed.setStroke(dp(1), MenuStyle.c(0x66FFD27A), dp(6), dp(4));
                plus.setBackground(dashed);
                preview = plus;
            } else {
                preview = new View(this);
                preview.setBackground(CarBackdrops.createDrawable(this, t, true));
            }
            preview.setClipToOutline(true);
            preview.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
                }
            });
            card.addView(preview, new LinearLayout.LayoutParams(-1, dp(88)));

            String title = photoCard ? (hasPhoto ? L10n.t("صورة أخرى من الجهاز") : L10n.t("صورة من الجهاز")) : CarBackdrops.name(t);
            final TextView name = label((chosen ? "✓ " : "") + title, 13, chosen ? MenuStyle.c(0xFFFFD27A) : MenuStyle.c(0xFFF5F7FF), 600);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, dp(8), 0, 0);
            card.addView(name, new LinearLayout.LayoutParams(-1, -2));

            card.setOnClickListener(v -> {
                dialog.dismiss();
                if (photoCard) {
                    startPhotoPick();
                } else {
                    applyBackdrop(t);
                }
            });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
            cLp.setMargins(dp(5), 0, dp(5), 0);
            row.addView(card, cLp);
        }
        // Keep the last row's cards at a third of the width each.
        if (row != null) {
            for (int k = total % 3; k > 0 && k < 3; k++) {
                View filler = new View(this);
                LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(0, 1, 1f);
                fLp.setMargins(dp(5), 0, dp(5), 0);
                row.addView(filler, fLp);
            }
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dp(640), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Applies at once and stays (manual mode); the home redraws when it comes back (PREF_BG_STAMP). */
    /** 4.10.0-car: the theme studio's packs: {backdrop id, clock style, name}. */
    private static final String[][] PACKS = {
            {SkyDay.LIVE_ID, "duo", "سارة هوم الحيّة + ساعة ثنائية"},
            {SkyDay.ID, "auto", "سماء اليوم + ساعة تلقائية"},
            {"royal_obsidian", "thin", "الليل الملكي + ساعة رفيعة"},
            {CarBackdrops.EDITORIAL_ID, "classic", "الهادئ الدافئ + ساعة كلاسيكية"},
    };

    private void pickStudio() {
        final String[] names = new String[PACKS.length];
        for (int i = 0; i < names.length; i++) names[i] = L10n.t(PACKS[i][2]);
        showMenuDialog(L10n.t("استوديو الثيمات"), names, which -> {
            CarBackdrops.Theme t = CarBackdrops.byId(PACKS[which][0]);
            prefs.edit().putString(HomeDeck.PREF_CLOCK, PACKS[which][1]).apply();
            if (t != null) applyBackdrop(t);
        });
    }

    private void applyBackdrop(CarBackdrops.Theme t) {
        CarBackdrops.choose(prefs, t.id, CarBackdrops.SLOT_ALWAYS);
        bumpStamp();
        L10n.toast(this, L10n.t("تم تغيير الخلفية إلى: ") + CarBackdrops.name(t), Toast.LENGTH_SHORT).show();
        build();
    }

    private static final int REQUEST_PHOTO = 43;

    private void startPhotoPick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(intent, REQUEST_PHOTO);
        } catch (Exception e) {
            L10n.toast(this, L10n.t("لا يوجد في العلبة تطبيق لاختيار الصور"), Toast.LENGTH_LONG).show();
        }
    }

    /** Copies the picked picture, no larger than the screen needs, into tv_custom_bg.jpg (off the screen's thread). */
    private void importPhoto(final Uri uri) {
        L10n.toast(this, L10n.t("جارٍ تجهيز الصورة…"), Toast.LENGTH_SHORT).show();
        inBackground(() -> {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                android.graphics.BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new java.io.IOException("not an image");
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inSampleSize = 1;
            while (bounds.outWidth / (opts.inSampleSize * 2) >= 1920 && bounds.outHeight / (opts.inSampleSize * 2) >= 1080) {
                opts.inSampleSize *= 2;
            }
            android.graphics.Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                bmp = android.graphics.BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) throw new java.io.IOException("decode failed");
            java.io.File tmp = new java.io.File(getFilesDir(), CarBackdrops.CUSTOM_BG_FILE + ".tmp");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out);
            } finally {
                bmp.recycle();
            }
            java.io.File dest = new java.io.File(getFilesDir(), CarBackdrops.CUSTOM_BG_FILE);
            if (!tmp.renameTo(dest)) throw new java.io.IOException("rename failed");
        }, ok -> {
            if (!ok) {
                L10n.toast(this, L10n.t("تعذّر استعمال هذه الصورة"), Toast.LENGTH_LONG).show();
                return;
            }
            applyBackdrop(CarBackdrops.customTheme());
        });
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
            L10n.toast(this, getString(R.string.backup_failed), Toast.LENGTH_LONG).show();
        }
    }

    private void startRestore() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(intent, REQUEST_RESTORE);
        } catch (Exception e) {
            L10n.toast(this, getString(R.string.backup_failed), Toast.LENGTH_LONG).show();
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
        if (requestCode == REQUEST_PHOTO) {
            importPhoto(uri);
            return;
        }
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
                    L10n.toast(this, getString(R.string.backup_saved), Toast.LENGTH_SHORT).show();
                } else {
                    L10n.toast(this, tooLarge[0] ? getString(R.string.backup_too_large) : getString(R.string.backup_failed),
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
                    L10n.toast(this, tooLarge[0] ? getString(R.string.backup_too_large) : getString(R.string.backup_failed),
                            Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    // ---------------------------------------------------------------- building blocks

    LinearLayout group(String title) {
        if (!TextUtils.isEmpty(title)) {
            TextView header = label(title, 14, accent, 600);
            header.setPadding(dp(14), dp(18), dp(14), dp(8));
            content.addView(header);
        }
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(surface);
        shape.setCornerRadius(dp(24));
        group.setBackground(shape);
        group.setClipToOutline(true);
        content.addView(group, new LinearLayout.LayoutParams(-1, -2));
        return group;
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
        final TextView titleView = label(title, 17, text, 500);
        texts.addView(titleView);
        if (!TextUtils.isEmpty(summary)) {
            TextView sub = label(summary, 13, end == null && click != null ? (true ? MenuStyle.c(0xFFFFD27A) : accent) : subtext, 400);
            sub.setPadding(0, dp(2), 0, 0);
            texts.addView(sub);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        if (end != null) {
            row.addView(end);
        }
        if (click != null) {
            final Drawable idleBg = new RippleDrawable(ColorStateList.valueOf(night ? MenuStyle.c(0x22FFFFFF) : 0x14000000), null, null);
            row.setBackground(idleBg);
            row.setClickable(true);
            row.setOnClickListener(click);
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
        toggle.setThumbTintList(new android.content.res.ColorStateList(states, new int[]{MenuStyle.c(0xFFF0C66E), 0xFFB8BECB}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(states, new int[]{MenuStyle.c(0xFFF0C66E), MenuStyle.c(0x66FFFFFF)}));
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
        view.setText(L10n.t(value)); // 4.8.1: data names (cities, leagues, stations' countries) in English too
        view.setTextSize(Fonts.size(sizeSp));
        view.setTextColor(color);
        view.setTypeface(MenuStyle.font(this, weight)); // 4.8.6-car: Naskh, like every menu
        return view;
    }

    int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
