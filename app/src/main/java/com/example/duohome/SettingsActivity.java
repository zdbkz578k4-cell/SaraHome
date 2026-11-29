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
    protected void onCreate(Bundle bundle) {
        Fonts.init(this);
        setTheme(Fonts.theme(true));
        super.onCreate(bundle);
        HomeActivity.ensureVersion(this);
        prefs = getSharedPreferences("duo_home", 0);
        boolean isTv = true; // car edition: always the dark look, readable on the car screen
        night = isTv || (Build.VERSION.SDK_INT >= 29
                && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        background = isTv ? 0xFF0D1322 : (night ? 0xFF000000 : 0xFFF2F2F5);
        surface = isTv ? 0xFF182238 : (night ? 0xFF1C1C1F : 0xFFFFFFFF);
        text = night ? 0xFFF5F7FF : 0xFF111114;
        subtext = isTv ? 0xFFB0BDD6 : (night ? 0xFF9C9CA3 : 0xFF6E6E76);
        divider = night ? 0x22FFFFFF : 0x14000000;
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
    private View firstFocusableRow;

    private void build() {
        accent = 0xFFD4A853;
        firstFocusableRow = null;
        content.removeAllViews();
        buildTv();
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
        TextView title = label("إعدادات سارة هوم للسيارة", 28, 0xFFFFD27A, 700);
        title.setGravity(Gravity.BOTTOM | Gravity.START);
        title.setPadding(dp(12), 0, dp(12), dp(14));
        content.addView(title, new LinearLayout.LayoutParams(-1, dp(86)));

        // 1. المظهر والتصاميم (الترتيب أ/ب + خلفيات كريمية وسعودية + 5 مشغلات + 5 بطاقات مباريات)
        LinearLayout look = group("المظهر والتصاميم");
        String dnMode = TvBackdrops.mode(prefs);
        String dayName = TvBackdrops.byId(TvBackdrops.slotId(prefs, TvBackdrops.SLOT_DAY)).arabicName;
        String nightName = TvBackdrops.byId(TvBackdrops.slotId(prefs, TvBackdrops.SLOT_NIGHT)).arabicName;
        String tvBgName = "manual".equals(dnMode)
                ? TvBackdrops.byId(TvBackdrops.slotId(prefs, TvBackdrops.SLOT_ALWAYS)).arabicName
                : "day".equals(dnMode) ? dayName
                : "night".equals(dnMode) ? nightName
                : "☀ " + dayName + "  ·  ☾ " + nightName;
        row(look, "الخلفيات", tvBgName, null, v -> pickTvBackdrop());
        int cols = Math.max(4, Math.min(6, prefs.getInt(TvBackdrops.PREF_TV_COLUMNS, 5)));
        row(look, "عدد أعمدة التطبيقات", cols + " أعمدة في الصف (4 / 5 / 6)", null, v -> pickTvColumns());
        String dnLabel = "auto".equals(dnMode) ? "تلقائي حسب الفجر والمغرب"
                : "day".equals(dnMode) ? "خلفية النهار دائمًا"
                : "night".equals(dnMode) ? "خلفية الليل دائمًا" : "يدوي (حسب اختيارك)";
        row(look, "التبديل التلقائي (كريمي نهاراً / ليلي بعد المغرب)", dnLabel, null, v -> pickTvDayNightMode());

        // 2. التطبيقات والمباريات
        LinearLayout apps = group("التطبيقات والمباريات");
        java.util.Set<String> pickedLeagues = Matches.leagues(prefs);
        java.util.List<Matches.Team> pickedTeams = Matches.teams(prefs);
        String matchSub = pickedLeagues.size() + " دوري · " + pickedTeams.size() + " نادي مفضّل";
        row(apps, getString(R.string.card_matches), matchSub, null, v -> pickTvMatchMenu());
        int hiddenCount = tvHiddenKeys().size();
        row(apps, getString(R.string.hidden_apps),
                hiddenCount == 0 ? "لا توجد تطبيقات مخفية" : hiddenCount + " تطبيق مخفي (اضغط لإظهاره)",
                null, v -> pickTvHiddenApps());
        boolean isDefault = DefaultHome.isDefault(this);
        row(apps, "النسخ الاحتياطي والاستعادة (JSON)", "حفظ واستعادة كل إعداداتك", null, v -> pickTvBackupMenu());
        row(apps, getString(R.string.set_default_home), getString(isDefault ? R.string.default_on : R.string.default_off), null,
                v -> DefaultHome.ask(this));

        // 3. الصلاة والطقس والأخبار (نوافذ داكنة مخصصة للتلفاز بدون GPS)
        LinearLayout today = group("الصلاة والطقس والأخبار");
        row(today, "الموقع للمواقيت والطقس", Places.followsCar(prefs)
                ? "موقع السيارة (GPS)" + (Places.hasFix(prefs) ? " · " + Places.fixName(this, prefs) : " · يحدد الموقع…")
                : "مدينة ثابتة: " + Places.city(prefs).name, null, v -> pickTvCity());
        toggle(today, getString(R.string.prayer_times), getString(R.string.prayer_toggle_summary),
                prefs.getBoolean("prayer_on", true), true, (button, on) -> {
                    prefs.edit().putBoolean("prayer_on", on).apply();
                    bumpStamp();
                });
        // ١٥ The bell, with the five prayers it tells of, rings once when the reminder is turned on.
        final android.widget.ImageView bell = new android.widget.ImageView(this);
        bell.setImageDrawable(new Glyphs(Glyphs.BELL, 0xFFF0C66E, dp(22)));
        final LinearLayout bellBox = new LinearLayout(this);
        bellBox.setGravity(Gravity.CENTER_VERTICAL);
        bellBox.addView(bell, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView five = label("٥", 14, 0xFFF0C66E, 700);
        five.setPadding(dp(3), 0, dp(10), 0);
        bellBox.addView(five);
        toggle(today, "تنبيه دخول وقت الصلاة", "شريط زجاجي هادئ أعلى الشاشة لمدة 12 ثانية عند دخول كل صلاة من الخمس",
                prefs.getBoolean(TvHome.PREF_PRAYER_BANNER, true), true, (button, on) -> {
                    prefs.edit().putBoolean(TvHome.PREF_PRAYER_BANNER, on).apply();
                    if (on) CarUi.ring(bell);
                    bellBox.setAlpha(on ? 1f : 0.45f);
                }, bellBox);
        bellBox.setAlpha(prefs.getBoolean(TvHome.PREF_PRAYER_BANNER, true) ? 1f : 0.45f);
        toggle(today, getString(R.string.weather), getString(R.string.weather_summary),
                prefs.getBoolean("weather_on", true), true, (button, on) -> {
                    prefs.edit().putBoolean("weather_on", on).apply();
                    bumpStamp();
                });
        row(today, getString(R.string.news_sources), NewsSources.summary(prefs), null, v -> pickTvNewsSources());
        String method = prefs.getString("prayer_method", "auto");
        String methodText = "auto".equals(method)
                ? getString(R.string.method_auto_now, getString(methodName(Prayers.method(prefs))))
                : getString(methodName(method));
        row(today, getString(R.string.calc_method), methodText, null, v -> pickTvPrayerMethod());

        // القيادة والطريق
        LinearLayout road = group("القيادة والطريق");
        final String[] driveModes = {"auto", "always", "off"};
        final String[] driveNames = {"تلقائي: حين تسير السيارة", "دائمًا", "معطّل"};
        String mode = DriveScreen.mode(prefs);
        int modeIdx = "always".equals(mode) ? 1 : "off".equals(mode) ? 2 : 0;
        boolean located = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        row(road, "وضع القيادة", driveNames[modeIdx] + (located || modeIdx != 0 ? "" : " · يحتاج إذن الموقع"), null,
                v -> showTvMenuDialog("وضع القيادة: أزرار كبيرة فقط أثناء السير", driveNames, which -> {
                    prefs.edit().putString(DriveScreen.PREF_MODE, driveModes[which]).apply();
                    recreate();
                }));
        // [agent-car-features] hook: drive safety lock (default on)
        toggle(road, "أمان القيادة", "أثناء السير: لا تفاصيل للمباريات ولا صفحات أخبار ولا نصوص طويلة؛ القرآن والإذاعة والصلاة والملاحة فقط، بأزرار كبيرة",
                prefs.getBoolean(DriveScreen.PREF_SAFETY, true), true,
                (button, on) -> prefs.edit().putBoolean(DriveScreen.PREF_SAFETY, on).apply());
        toggle(road, "رفيق السفر", "في السفر وحده: دعاء السفر عند الخروج، وتنبيه قبل الصلاة بعشرين دقيقة، وتذكير بالراحة بعد ساعتين، وملخص الوصول",
                prefs.getBoolean(DriveScreen.PREF_COMPANION, true), true,
                (button, on) -> prefs.edit().putBoolean(DriveScreen.PREF_COMPANION, on).apply());
        toggle(road, "شاشة الركاب الخلفية", "إذا وُصلت بالعلبة شاشة ثانية: الآية التي تُتلى الآن بخط كبير، واسم السورة والقارئ",
                prefs.getBoolean(RearScreen.PREF, true), true,
                (button, on) -> prefs.edit().putBoolean(RearScreen.PREF, on).apply());
        row(road, "فحص الشاشة الثانية", RearScreen.describe(this), null,
                v -> Toast.makeText(this, RearScreen.describe(this), Toast.LENGTH_LONG).show());
        long savedBytes = SurahDownloads.totalBytes(this);
        row(road, "السور المحفوظة للطريق", savedBytes == 0 ? "لا شيء محفوظ؛ احفظ السور من مكتبة القرآن (السهم بجانب السورة)"
                : String.format(java.util.Locale.US, "%.0f م.ب في العلبة · المس لحذفها كلها", savedBytes / 1048576.0), null,
                savedBytes == 0 ? null : v -> CarUi.swipeDialog(this, "حذف السور المحفوظة", "تُحذف كل السور المحفوظة للطريق من العلبة.",
                        "اسحب للحذف", () -> {
                            SurahDownloads.deleteAll(this);
                            recreate();
                        }));
        row(road, "فحص قدرات الصوت", "ما تتيحه العلبة للأمر الصوتي القادم: التعرف على الكلام، ودون شبكة، والميكروفون، والصوت العربي",
                null, v -> showAudioCaps());

        // 4. حول التطبيق
        LinearLayout about = group(getString(R.string.about));
        row(about, getString(R.string.app_name), getString(R.string.version_label, HomeActivity.VERSION_NAME), null, null);
        row(about, "فحص التحديثات المباشرة (GitHub Releases)", "التحقق من وجود إصدار أحدث لنسخة السيارة على " + TvUpdater.REPO,
                null, v -> TvUpdater.checkNow(this, prefs));
        // [agent-car-features] hook: OTA settings (automatic is off by default until the signing key is rotated)
        toggle(about, "التحديث التلقائي", "فحص يومي على شبكة غير محدودة، وتثبيت بعد التحقق من البصمة والتوقيع، والسيارة متوقفة فقط",
                prefs.getBoolean(OtaUpdater.PREF_AUTO, false), true,
                (button, on) -> { prefs.edit().putBoolean(OtaUpdater.PREF_AUTO, on).apply(); OtaUpdater.schedule(this); });
        toggle(about, "القناة التجريبية", "اعرض الإصدارات التجريبية (Pre-release) أيضًا",
                prefs.getBoolean(OtaUpdater.PREF_BETA, false), true,
                (button, on) -> prefs.edit().putBoolean(OtaUpdater.PREF_BETA, on).apply());

        if (firstFocusableRow != null) {
            final View first = firstFocusableRow;
            content.post(() -> {
                if (getCurrentFocus() == null) {
                    first.requestFocus();
                }
            });
        }
    }

    private java.util.Set<String> tvHiddenKeys() {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        String saved = prefs.getString("hidden", "");
        for (String token : saved.split("\\|")) {
            if (!token.isEmpty()) keys.add(token);
        }
        return keys;
    }

    private void pickTvDayNightMode() {
        String always = TvBackdrops.byId(TvBackdrops.slotId(prefs, TvBackdrops.SLOT_ALWAYS)).arabicName;
        String day = TvBackdrops.byId(TvBackdrops.slotId(prefs, TvBackdrops.SLOT_DAY)).arabicName;
        String night = TvBackdrops.byId(TvBackdrops.slotId(prefs, TvBackdrops.SLOT_NIGHT)).arabicName;
        final String[] vals = {"manual", "auto", "day", "night"};
        String current = TvBackdrops.mode(prefs);
        final String[] items = {
                "يدوي (حسب اختيارك من الخلفيات)" + " · " + always,
                "تلقائي: كريمي بعد الفجر · ليلي بعد المغرب",
                "خلفية النهار دائمًا" + " · " + day,
                "خلفية الليل دائمًا" + " · " + night
        };
        for (int i = 0; i < vals.length; i++) {
            if (vals[i].equals(current)) items[i] = "✓ " + items[i];
        }
        showTvMenuDialog("التبديل التلقائي بين النهاري والليلي", items, which -> {
            prefs.edit().putString(TvBackdrops.PREF_DAY_NIGHT_MODE, vals[which]).apply();
            TvBackdrops.touch(prefs);
            bumpStamp();
            Toast.makeText(this, "تم الحفظ: " + items[which].replace("✓ ", ""), Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvBackupMenu() {
        final java.io.File localBackup = new java.io.File(getFilesDir(), "SaraHome-LocalBackup.json");
        String[] items = {
                "💾 حفظ نسخة احتياطية محلية الآن (JSON)",
                localBackup.exists() ? "♻️ استعادة آخر نسخة محلية محفوظة" : "♻️ استعادة نسخة محلية (لا توجد نسخة بعد)",
                "📁 حفظ نسخة في ملف تختاره (ذاكرة الجهاز أو USB)",
                "📂 استعادة نسخة من ملف"
        };
        showTvMenuDialog("النسخ الاحتياطي والاستعادة (JSON)", items, which -> {
            if (which == 0) {
                Toast.makeText(this, "جارٍ حفظ النسخة الاحتياطية...", Toast.LENGTH_SHORT).show();
                inBackground(() -> {
                    String json = Backup.exportAll(getApplicationContext(), prefs);
                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(localBackup)) {
                        fos.write(json.getBytes(StandardCharsets.UTF_8));
                    }
                }, ok -> Toast.makeText(this, ok ? "تم حفظ النسخة الاحتياطية بنجاح ✓" : "تعذر حفظ النسخة الاحتياطية",
                        Toast.LENGTH_SHORT).show());
            } else if (which == 1) {
                if (!localBackup.exists()) {
                    Toast.makeText(this, "احفظ نسخة احتياطية أولاً", Toast.LENGTH_SHORT).show();
                    return;
                }
                // ١٣ Restoring replaces every setting: it happens only when the slider is dragged to the end.
                CarUi.swipeDialog(this, "استعادة آخر نسخة محلية", "تحل إعدادات النسخة المحفوظة محل إعداداتك الحالية كلها.",
                        "اسحب للاستعادة", () -> inBackground(() -> {
                            byte[] data = java.nio.file.Files.readAllBytes(localBackup.toPath());
                            Backup.restoreAll(getApplicationContext(), prefs, new String(data, StandardCharsets.UTF_8));
                        }, ok -> {
                            if (ok) {
                                afterRestore();
                            } else {
                                Toast.makeText(this, "تعذر استعادة النسخة", Toast.LENGTH_SHORT).show();
                            }
                        }));
            } else if (which == 2) {
                startBackup();
            } else if (which == 3) {
                CarUi.swipeDialog(this, "استعادة نسخة من ملف", "تختار الملف بعد السحب، فتحل إعداداته محل إعداداتك الحالية كلها.",
                        "اسحب ثم اختر الملف", this::startRestore);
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
        TvBackdrops.touch(prefs); // the restored photo keeps its id: the home must still draw it anew
        bumpStamp();
        try {
            ReminderReceiver.schedule(this);
        } catch (Exception ignored) {
        }
        Toast.makeText(this, "تمت استعادة الإعدادات بنجاح ✓", Toast.LENGTH_SHORT).show();
        build();
    }

    private void pickTvColumns() {
        String[] items = {"4 أعمدة (بطاقات أكبر)", "5 أعمدة (متوازن — افتراضي)", "6 أعمدة (عرض مكثّف)"};
        final int[] vals = {4, 5, 6};
        showTvMenuDialog("اختر عدد أعمدة التطبيقات", items, which -> {
            prefs.edit().putInt(TvBackdrops.PREF_TV_COLUMNS, vals[which]).apply();
            bumpStamp();
            Toast.makeText(this, "تم التبديل إلى " + vals[which] + " أعمدة", Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvHiddenApps() {
        final java.util.ArrayList<String> keys = new java.util.ArrayList<>(tvHiddenKeys());
        if (keys.isEmpty()) {
            Toast.makeText(this, "لا توجد تطبيقات مخفية حالياً", Toast.LENGTH_SHORT).show();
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
        showTvMultiCheckDialog("التطبيقات المخفية (أزل التحديد لإظهار التطبيق)", labels, checked, () -> {
            java.util.ArrayList<String> remaining = new java.util.ArrayList<>();
            for (int i = 0; i < keys.size(); i++) {
                if (checked[i]) remaining.add(keys.get(i));
            }
            prefs.edit().putString("hidden", TextUtils.join("|", remaining)).apply();
            bumpStamp();
            Toast.makeText(this, "تم تحديث التطبيقات المخفية", Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvCity() {
        final PrayerTimes.City[] cities = PrayerTimes.CITIES;
        String currentId = prefs.getString("prayer_city", "riyadh");
        boolean car = Places.followsCar(prefs);
        String[] names = new String[cities.length + 1];
        names[0] = (car ? "✓ " : "") + "📍 موقع السيارة (GPS)";
        for (int i = 0; i < cities.length; i++) {
            names[i + 1] = (!car && cities[i].id.equals(currentId) ? "✓ " : "") + cities[i].name;
        }
        showTvMenuDialog("مواقيت الصلاة والطقس: موقع السيارة أو مدينة", names, which -> {
            if (which == 0) {
                Places.followCar(prefs);
                prefs.edit().putBoolean(TvHome.PREF_CITY_CHOSEN, true).apply();
                bumpStamp();
                Toast.makeText(this, "صارت مواقيت الصلاة والطقس تتبع موقع السيارة", Toast.LENGTH_SHORT).show();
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
                    .putBoolean(TvHome.PREF_CITY_CHOSEN, true)
                    .remove("wx_time")
                    .apply();
            bumpStamp();
            Toast.makeText(this, "تم ضبط المدينة على: " + c.name, Toast.LENGTH_SHORT).show();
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
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(22), dp(18), dp(22), dp(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF5101829);
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), 0x55FFD27A);
        root.setBackground(panelBg);
        FrameLayout head = new FrameLayout(this);
        TextView hdr = label("مصادر الأخبار", 17, 0xFFFFD27A, 700);
        head.addView(hdr, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));
        TextView every = label("يُجلب كل ١٥ دقيقة", 12, 0xFF9AA3B5, 500);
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
            names[i].setTextDirection(View.TEXT_DIRECTION_RTL);
            row.addView(names[i], new LinearLayout.LayoutParams(-2, -2));
            states[i] = label("", 11, 0xFF8B93A3, 500);
            states[i].setSingleLine(true);
            states[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            states[i].setTextDirection(View.TEXT_DIRECTION_RTL);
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
        final TextView saveBtn = label("حفظ", 15, 0xFF0E111C, 700);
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
            Toast.makeText(this, "تم حفظ مصادر الأخبار", Toast.LENGTH_SHORT).show();
            build();
        });
        actions.addView(saveBtn, new LinearLayout.LayoutParams(-2, -2));
        final TextView tryBtn = label("جرّب المصادر الآن", 14, 0xFFFFD27A, 700);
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
            tryBtn.setText("جارٍ التجريب…");
            new Thread(() -> {
                NewsFeed.refresh(prefs, java.util.Arrays.asList(all));
                runOnUiThread(() -> {
                    tryBtn.setEnabled(true);
                    tryBtn.setText("جرّب المصادر الآن");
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
            Toast.makeText(this, "تم تحديث طريقة حساب الصلاة", Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvMatchMenu() {
        java.util.Set<String> leagues = Matches.leagues(prefs);
        java.util.List<Matches.Team> teams = Matches.teams(prefs);
        String[] items = {
                "اختيار الدوريات (" + leagues.size() + " مفعّل)",
                "اختيار الأندية المفضّلة (" + teams.size() + " نادي)"
        };
        showTvMenuDialog("الدوريات والأندية المفضّلة", items, which -> {
            if (which == 0) {
                pickTvLeagues();
            } else {
                pickTvTeamsLeague();
            }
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
        showTvMultiCheckDialog("اختر الدوريات", names, checked, () -> {
            java.util.LinkedHashSet<String> next = new java.util.LinkedHashSet<>();
            for (int i = 0; i < Matches.LEAGUES.length; i++) {
                if (checked[i]) next.add(Matches.LEAGUES[i][0]);
            }
            if (next.isEmpty()) {
                Toast.makeText(this, "اختر دورياً واحداً على الأقل", Toast.LENGTH_SHORT).show();
                return;
            }
            Matches.saveLeagues(prefs, next);
            bumpStamp();
            Toast.makeText(this, "تم حفظ " + next.size() + " دوري", Toast.LENGTH_SHORT).show();
            build();
        });
    }

    private void pickTvTeamsLeague() {
        String[] names = new String[Matches.TEAM_SOURCES.length];
        for (int i = 0; i < Matches.TEAM_SOURCES.length; i++) {
            names[i] = Matches.leagueName(Matches.TEAM_SOURCES[i]);
        }
        showTvMenuDialog("اختر الدوري لعرض أنديته", names, which -> {
            final String slug = Matches.TEAM_SOURCES[which];
            Toast.makeText(this, "جارٍ تحميل أندية " + Matches.leagueName(slug) + "...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try {
                    final java.util.List<String[]> fetched = Matches.fetchTeams(slug);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (fetched.isEmpty()) {
                            Toast.makeText(this, "لم يتم العثور على أندية", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        pickTvTeamsFromList(slug, fetched);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (!isFinishing()) {
                            Toast.makeText(this, "تعذّر تحميل قائمة الأندية، تحقق من الإنترنت", Toast.LENGTH_LONG).show();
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
        final boolean[] checked = new boolean[fetched.size()];
        for (int i = 0; i < fetched.size(); i++) {
            names[i] = Matches.arabic(fetched.get(i)[1]);
            checked[i] = savedIds.contains(fetched.get(i)[0]);
        }
        showTvMultiCheckDialog("أندية " + Matches.leagueName(slug), names, checked, () -> {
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
            Toast.makeText(this, "تم حفظ الأندية المفضّلة (" + next.size() + ")", Toast.LENGTH_SHORT).show();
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
                shown[0] = new AlertDialog.Builder(this).setTitle("فحص قدرات الصوت").setMessage(body.toString().trim())
                        .setPositiveButton("تم", null).show();
            }
        });
    }

    private void showTvMenuDialog(String dialogTitle, String[] items, final TvIntPick onPick) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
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

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.topMargin = dp(12);
        root.addView(actions, actLp);

        final TextView saveBtn = label("حفظ", 15, 0xFF0E111C, 700);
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
        final long now = System.currentTimeMillis();
        final int activeSlot = TvBackdrops.activeSlot(prefs, now);
        final String currentId = TvBackdrops.resolveThemeId(prefs, now);
        final boolean manual = activeSlot == TvBackdrops.SLOT_ALWAYS;
        final String dayId = TvBackdrops.slotId(prefs, TvBackdrops.SLOT_DAY);
        final String nightId = TvBackdrops.slotId(prefs, TvBackdrops.SLOT_NIGHT);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(22), dp(20), dp(22), dp(18));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF5101829);
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(2), 0x55FFD27A);
        root.setBackground(panelBg);

        TextView hdr = label("الخلفيات", 19, 0xFFFFD27A, 700);
        hdr.setPadding(dp(6), 0, dp(6), manual ? dp(14) : dp(4));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));
        if (!manual) {
            // Auto (or a fixed day/night) mode: say where a choice goes, so it never seems to do nothing.
            TextView note = label("التبديل التلقائي يعمل: ☀ خلفية النهار · ☾ خلفية الليل. تختار بعد اللمس: للنهار أو لليل أو دائمًا",
                    12, 0xFFB0BDD6, 400);
            note.setPadding(dp(6), 0, dp(6), dp(12));
            root.addView(note, new LinearLayout.LayoutParams(-1, -2));
        }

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

        final java.util.List<TvBackdrops.Theme> list = new java.util.ArrayList<>(java.util.Arrays.asList(TvBackdrops.THEMES));
        final boolean hasPhoto = TvBackdrops.hasCustomPhoto(this);
        if (hasPhoto) list.add(TvBackdrops.customTheme());
        final int total = list.size() + 1; // the last card picks a photo from the box

        final AlertDialog dialog = new AlertDialog.Builder(this).setView(root).create();
        LinearLayout row = null;
        View initialFocus = null;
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
            final TvBackdrops.Theme t = photoCard ? null : list.get(i);
            final boolean chosen = t != null && t.id.equals(currentId);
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

            View preview;
            if (photoCard) {
                TextView plus = label("＋", 30, 0xFFFFD27A, 400);
                plus.setGravity(Gravity.CENTER);
                GradientDrawable dashed = new GradientDrawable();
                dashed.setColor(0x10FFFFFF);
                dashed.setCornerRadius(dp(10));
                dashed.setStroke(dp(1), 0x66FFD27A, dp(6), dp(4));
                plus.setBackground(dashed);
                preview = plus;
            } else {
                preview = new View(this);
                preview.setBackground(TvBackdrops.createDrawable(this, t, true));
            }
            preview.setClipToOutline(true);
            preview.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(10));
                }
            });
            card.addView(preview, new LinearLayout.LayoutParams(-1, dp(88)));

            String badge = "";
            if (t != null && !manual) {
                if (t.id.equals(dayId)) badge += "☀ ";
                if (t.id.equals(nightId)) badge += "☾ ";
            }
            String title = photoCard ? (hasPhoto ? "صورة أخرى من الجهاز" : "صورة من الجهاز") : TvBackdrops.name(t);
            final TextView name = label((chosen ? "✓ " : "") + badge + title, 13, chosen ? 0xFFFFD27A : 0xFFF5F7FF, 600);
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
                dialog.dismiss();
                if (photoCard) {
                    startPhotoPick();
                } else if (manual) {
                    applyBackdrop(t, TvBackdrops.SLOT_ALWAYS);
                } else {
                    askBackdropSlot(t, activeSlot);
                }
            });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
            cLp.setMargins(dp(5), 0, dp(5), 0);
            row.addView(card, cLp);
            if (chosen || (initialFocus == null && i == 0)) {
                initialFocus = card;
            }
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
        if (initialFocus != null) {
            final View f = initialFocus;
            root.post(f::requestFocus);
        }
    }

    /** In auto mode: the day slot, the night slot, or always (which turns the automatic switch off). */
    private void askBackdropSlot(final TvBackdrops.Theme t, int activeSlot) {
        final int[] slots = activeSlot == TvBackdrops.SLOT_NIGHT
                ? new int[]{TvBackdrops.SLOT_NIGHT, TvBackdrops.SLOT_DAY, TvBackdrops.SLOT_ALWAYS}
                : new int[]{TvBackdrops.SLOT_DAY, TvBackdrops.SLOT_NIGHT, TvBackdrops.SLOT_ALWAYS};
        String[] items = new String[slots.length];
        for (int i = 0; i < slots.length; i++) {
            String s = slots[i] == TvBackdrops.SLOT_DAY ? "☀ للنهار (من الفجر إلى المغرب)"
                    : slots[i] == TvBackdrops.SLOT_NIGHT ? "☾ لليل (من المغرب إلى الفجر)"
                    : "دائمًا (يوقف التبديل التلقائي)";
            items[i] = slots[i] == activeSlot ? s + " · الآن" : s;
        }
        showTvMenuDialog(TvBackdrops.name(t), items, which -> applyBackdrop(t, slots[which]));
    }

    private void applyBackdrop(TvBackdrops.Theme t, int slot) {
        TvBackdrops.choose(prefs, t.id, slot);
        bumpStamp();
        int shown = TvBackdrops.activeSlot(prefs, System.currentTimeMillis());
        String msg;
        if (slot == TvBackdrops.SLOT_ALWAYS) {
            msg = "تم تغيير الخلفية إلى: " + TvBackdrops.name(t) + " (دائمًا)";
        } else if (slot == shown) {
            msg = (slot == TvBackdrops.SLOT_DAY ? "خلفية النهار الآن: " : "خلفية الليل الآن: ") + TvBackdrops.name(t);
        } else {
            msg = (slot == TvBackdrops.SLOT_DAY ? "ستظهر نهارًا: " : "ستظهر ليلًا: ") + TvBackdrops.name(t);
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        build();
    }

    private static final int REQUEST_PHOTO = 43;

    private void startPhotoPick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(intent, REQUEST_PHOTO);
        } catch (Exception e) {
            Toast.makeText(this, "لا يوجد في العلبة تطبيق لاختيار الصور", Toast.LENGTH_LONG).show();
        }
    }

    /** Copies the picked picture, no larger than the screen needs, into tv_custom_bg.jpg (off the screen's thread). */
    private void importPhoto(final Uri uri) {
        Toast.makeText(this, "جارٍ تجهيز الصورة…", Toast.LENGTH_SHORT).show();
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
            java.io.File tmp = new java.io.File(getFilesDir(), TvBackdrops.CUSTOM_BG_FILE + ".tmp");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out);
            } finally {
                bmp.recycle();
            }
            java.io.File dest = new java.io.File(getFilesDir(), TvBackdrops.CUSTOM_BG_FILE);
            if (!tmp.renameTo(dest)) throw new java.io.IOException("rename failed");
        }, ok -> {
            if (!ok) {
                Toast.makeText(this, "تعذّر استعمال هذه الصورة", Toast.LENGTH_LONG).show();
                return;
            }
            TvBackdrops.touch(prefs);
            int slot = TvBackdrops.activeSlot(prefs, System.currentTimeMillis());
            if (slot == TvBackdrops.SLOT_ALWAYS) {
                applyBackdrop(TvBackdrops.customTheme(), TvBackdrops.SLOT_ALWAYS);
            } else {
                askBackdropSlot(TvBackdrops.customTheme(), slot);
            }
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
            TextView sub = label(summary, 13, end == null && click != null ? (true ? 0xFFFFD27A : accent) : subtext, 400);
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
            focusedBg.setColor(true ? 0x3DFFD27A : (night ? 0x38FFFFFF : 0x22000000));
            focusedBg.setCornerRadius(dp(16));
            focusedBg.setStroke(dp(3), true ? 0xFFFFD27A : accent);
            row.setBackground(idleBg);
            row.setFocusable(true);
            row.setClickable(true);
            row.setOnClickListener(click);
            row.setOnFocusChangeListener((v, focused) -> {
                v.setBackground(focused ? focusedBg : idleBg);
                titleView.setTextColor(focused && true ? 0xFFFFE7A8 : text);
                v.setScaleX(focused ? 1.015f : 1f);
                v.setScaleY(focused ? 1.015f : 1f);
                if (focused && settingsScroll != null) {
                    settingsScroll.post(() -> {
                        int topY = ((View) v.getParent()).getTop() + v.getTop();
                        int target = Math.max(0, topY - settingsScroll.getHeight() / 3);
                        settingsScroll.smoothScrollTo(0, target);
                    });
                }
            });
            if (firstFocusableRow == null) {
                firstFocusableRow = row;
            }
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
