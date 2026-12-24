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


    private void build() {
        accent = 0xFFD4A853;
        content.removeAllViews();
        buildPage();
    }

    private void bumpStamp() {
        prefs.edit().putInt("config_stamp", prefs.getInt("config_stamp", 0) + 1).apply();
    }

    private void buildPage() {
        TextView title = label(L10n.t("إعدادات سارة هوم للسيارة"), 28, MenuStyle.c(0xFFFFD27A), 700);
        title.setGravity(Gravity.BOTTOM | Gravity.START);
        title.setPadding(dp(12), 0, dp(12), dp(14));
        content.addView(title, new LinearLayout.LayoutParams(-1, dp(86)));

        // 1. المظهر
        LinearLayout look = group(L10n.t("المظهر"));
        row(look, L10n.t("اللغة / Language"), L10n.EN.equals(L10n.language(prefs)) ? "English" : L10n.t("العربية"), null, v -> pickLanguage());
        // 5.0.0-car: light by day and sea blue by night, by themselves or fixed.
        final String[] dnIds = {"auto", "day", "night"};
        final String[] dnNames = {L10n.t("تلقائي: فاتح بالنهار وأزرق بحري بالليل"), L10n.t("فاتح دائمًا"), L10n.t("أزرق بحري دائمًا")};
        String dnNow = prefs.getString(CarBackdrops.PREF_DAY_NIGHT_MODE, "auto");
        int dnIdx = "day".equals(dnNow) ? 1 : "night".equals(dnNow) ? 2 : 0;
        row(look, L10n.t("الألوان"), dnIdx == 0 ? sunLine() : dnNames[dnIdx], null,
                v -> showMenuDialog(L10n.t("الألوان"), dnNames, which -> {
                    prefs.edit().putString(CarBackdrops.PREF_DAY_NIGHT_MODE, dnIds[which])
                            .remove(CarBackdrops.PREF_DAY_NIGHT_TAPPED).apply();
                    bumpStamp();
                    build();
                }));
        if (MapGlass.possible()) {
            boolean glass = MapGlass.on(prefs);
            toggle(look, L10n.t("البطاقات الزجاجية"),
                    L10n.t("تظهر الخريطة من خلف البطاقات وينكسر الضوء عند حوافها؛ أوقفها لتعود البطاقات المصمتة، أو إن بطؤت الخريطة"),
                    glass, true, (button, on) -> {
                        prefs.edit().putBoolean(MapGlass.PREF, on).apply();
                        content.post(this::build);
                    });
            if (glass) {
                row(look, L10n.t("شفافية البطاقات"), L10n.t("الليل") + " " + MapGlass.clear(prefs, false) + "% · " + L10n.t("النهار") + " "
                        + MapGlass.clear(prefs, true) + "% · " + L10n.t("المس لضبطها على الشاشة الرئيسية"), null,
                        v -> startActivity(new Intent(this, HomeActivity.class).putExtra(HomeActivity.EXTRA_GLASS, true)));
            }
        }
        int cols = Math.max(4, Math.min(6, prefs.getInt(CarBackdrops.PREF_COLUMNS, 5)));
        row(look, L10n.t("عدد أعمدة التطبيقات"), cols + L10n.t(" أعمدة في الصف (4 / 5 / 6)"), null, v -> pickColumns());
        toggle(look, L10n.t("أيقونات التطبيقات الموحّدة"), L10n.t("كل تطبيق في مربع بلونه وعلامته بالأبيض؛ أوقفها لتعود أيقوناته الأصلية"),
                AppIcons.on(prefs), true, (button, on) -> {
                    prefs.edit().putBoolean(AppIcons.PREF, on).apply();
                    bumpStamp();
                });
        toggle(look, L10n.t("إخفاء الشريط السفلي تلقائيًا"),
                L10n.t("ينزل بعد 5 ثوانٍ بلا لمس، وتُظهره لمسة على الشرطة في أسفل الشاشة أو سحبة من الأسفل"),
                prefs.getBoolean(CarDeck.PREF_DOCK_HIDE, true), true,
                (button, on) -> prefs.edit().putBoolean(CarDeck.PREF_DOCK_HIDE, on).apply());

        // 2. التطبيقات
        LinearLayout apps = group(L10n.t("التطبيقات"));
        int hiddenCount = tvHiddenKeys().size();
        row(apps, getString(R.string.hidden_apps),
                hiddenCount == 0 ? L10n.t("لا توجد تطبيقات مخفية") : hiddenCount + L10n.t(" تطبيق مخفي (اضغط لإظهاره)"),
                null, v -> pickHiddenApps());
        boolean isDefault = DefaultHome.isDefault(this);
        row(apps, L10n.t("النسخ الاحتياطي والاستعادة (JSON)"), L10n.t("حفظ واستعادة كل إعداداتك"), null, v -> pickBackupMenu());
        row(apps, getString(R.string.set_default_home), getString(isDefault ? R.string.default_on : R.string.default_off), null,
                v -> DefaultHome.ask(this));
        // The wheel's buttons, the video and the memory cleaner follow the other apps' sound with the notification access.
        boolean npOn = NowPlaying.permitted(this);
        row(apps, L10n.t("أزرار المقود مع التطبيقات والبلوتوث"), npOn
                        ? L10n.t("مسموح: أزرار المقود تتحكم في التطبيق أو الجوال الذي يُسمع الآن · المس للتغيير")
                        : L10n.t("المس لتسمح بالوصول إلى الإشعارات (مرة واحدة)؛ لا تُقرأ الإشعارات ولا تُحفظ، يُقرأ ما يُشغَّل فقط"),
                null, v -> {
                    try {
                        startActivity(NowPlaying.grantIntent(this));
                    } catch (Exception e) {
                        Net.warn("now playing grant", e);
                    }
                });

        // 3. الطقس والصوت
        LinearLayout today = group(L10n.t("الطقس والقرآن"));
        row(today, L10n.t("موقع الطقس"), Places.followsCar(prefs)
                ? L10n.t("موقع السيارة (GPS)") + (Places.hasFix(prefs) ? " · " + Places.fixName(this, prefs) : L10n.t(" · يحدد الموقع…"))
                : L10n.t("مدينة ثابتة: ") + Places.city(prefs).name, null, v -> pickCity());
        toggle(today, getString(R.string.weather), getString(R.string.weather_summary),
                prefs.getBoolean("weather_on", true), true, (button, on) -> {
                    prefs.edit().putBoolean("weather_on", on).apply();
                    bumpStamp();
                });
        long savedBytes = SurahDownloads.totalBytes(this);
        row(today, L10n.t("السور المحفوظة للطريق"), savedBytes == 0 ? L10n.t("لا شيء محفوظ؛ احفظ السور من مكتبة القرآن (السهم بجانب السورة)")
                : String.format(java.util.Locale.US, L10n.t("%.0f م.ب في العلبة · المس لحذفها كلها"), savedBytes / 1048576.0), null,
                savedBytes == 0 ? null : v -> CarUi.swipeDialog(this, L10n.t("حذف السور المحفوظة"), L10n.t("تُحذف كل السور المحفوظة للطريق من العلبة."),
                        L10n.t("اسحب للحذف"), () -> {
                            SurahDownloads.deleteAll(this);
                            recreate();
                        }));
        toggle(today, L10n.t("شاشة الركاب الخلفية"), L10n.t("إذا وُصلت بالعلبة شاشة ثانية: الآية التي تُتلى الآن بخط كبير، واسم السورة والقارئ"),
                prefs.getBoolean(RearScreen.PREF, true), true,
                (button, on) -> prefs.edit().putBoolean(RearScreen.PREF, on).apply());
        row(today, L10n.t("فحص قدرات الصوت"), L10n.t("ما تتيحه العلبة للأمر الصوتي: التعرف على الكلام، ودون شبكة، والميكروفون، والصوت العربي"),
                null, v -> showAudioCaps());

        // 4. حول التطبيق
        LinearLayout about = group(getString(R.string.about));
        row(about, getString(R.string.app_name), getString(R.string.version_label, HomeActivity.VERSION_NAME), null, null);
        row(about, L10n.t("عن الرسومات"), L10n.t("مصادر رسومات المقرئين ورخصها"), null, v -> new AlertDialog.Builder(this, MenuStyle.dialogTheme(this))
                .setTitle(L10n.t("عن الرسومات"))
                .setMessage(L10n.t("رُسمت من صور برخص حرة في مكتبة ويكيميديا كومنز، وعُدّلت: قُصّت وحُوّلت إلى رسم بالقلم الرصاص. الرسومات المأخوذة من صور برخصة CC BY-SA متاحة بالرخصة نفسها.")
                        + "\n\n" + Reciters.credits())
                .setPositiveButton(L10n.t("إغلاق"), null).show());
        row(about, L10n.t("فحص التحديثات المباشرة (GitHub Releases)"), L10n.t("التحقق من وجود إصدار أحدث لنسخة السيارة على ") + CarUpdater.REPO,
                null, v -> CarUpdater.checkNow(this, prefs));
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
        bumpStamp();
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
        final Cities.City[] cities = Cities.CITIES;
        String currentId = prefs.getString("prayer_city", "riyadh");
        boolean car = Places.followsCar(prefs);
        String[] names = new String[cities.length + 1];
        names[0] = (car ? "✓ " : "") + L10n.t("📍 موقع السيارة (GPS)");
        for (int i = 0; i < cities.length; i++) {
            names[i + 1] = (!car && cities[i].id.equals(currentId) ? "✓ " : "") + cities[i].name;
        }
        showMenuDialog(L10n.t("الطقس: موقع السيارة أو مدينة"), names, which -> {
            if (which == 0) {
                Places.followCar(prefs);
                prefs.edit().putBoolean(CarHome.PREF_CITY_CHOSEN, true).apply();
                bumpStamp();
                L10n.toast(this, L10n.t("صار الطقس يتبع موقع السيارة"), Toast.LENGTH_SHORT).show();
                build();
                return;
            }
            Cities.City c = cities[which - 1];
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

    /** What «تلقائي» goes by: whose clock, and from when to when it is day. */
    private String sunLine() {
        return L10n.local(String.format(java.util.Locale.US, NetClock.known() != 0L ? L10n.t("تلقائي بساعة الإنترنت · النهار من %1$s إلى %2$s")
                : L10n.t("تلقائي بساعة العلبة · النهار من %1$s إلى %2$s"), clockText(Weather.sunrise(prefs)), clockText(Weather.sunset(prefs))));
    }

    private static String clockText(int minutes) {
        return String.format(java.util.Locale.US, "%d:%02d ", (minutes / 60 + 11) % 12 + 1, minutes % 60) + L10n.t(minutes < 12 * 60 ? "ص" : "م");
    }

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
