package com.example.duohome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Sara Home car edition: the launcher activity that hosts the car home screen.
 */
public class HomeActivity extends Activity {
    /** The installed version, read from the system (one place to change it: the build files). */
    static volatile String VERSION_NAME = "";
    static final String PREFS_NAME = "duo_home";

    SharedPreferences prefs;
    CarHome tv;
    AlertDialog tvDialog;

    final List<AppEntry> apps = new ArrayList<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean resumed;
    private int reloadSeq;
    private final Runnable reloadApps = this::reloadAppsAsync;
    int accent = 0xFFD4A853;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Installs and updates arrive in bursts (several broadcasts per package): reload once they settle.
            mainHandler.removeCallbacks(reloadApps);
            mainHandler.postDelayed(reloadApps, 600L);
        }
    };

    /** The clock or the time zone was changed by hand; the minute tick itself is CarHome's own timer. */
    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (resumed && tv != null) {
                tv.refreshInfo();
            }
        }
    };

    static void ensureVersion(Context context) {
        if (!VERSION_NAME.isEmpty()) return;
        try {
            String name = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
            if (name != null) VERSION_NAME = name;
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(L10n.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        L10n.init(this);
        Fonts.init(this);
        setTheme(R.style.HomeTheme);
        super.onCreate(savedInstanceState);
        ensureVersion(this);
        prefs = getSharedPreferences(PREFS_NAME, 0);
        // 5.0.0-car: day and night follow the sun again (the backdrops of old are gone).
        if (!prefs.getBoolean("daynight_v500", false)) {
            prefs.edit().putBoolean("daynight_v500", true).putString(CarBackdrops.PREF_DAY_NIGHT_MODE, "auto").apply();
        }
        // 5.7.1-car: until now one tap on the quick menu's tile was kept as «always»: that is undone once.
        if (!prefs.getBoolean("daynight_v571", false)) {
            prefs.edit().putBoolean("daynight_v571", true).putString(CarBackdrops.PREF_DAY_NIGHT_MODE, "auto").apply();
        }
        getWindow().getDecorView().setLayoutDirection(L10n.dir());
        SaraMotion.watch(this); // 4.8.0: one motion level for the app (full / calm while driving / off)

        tv = new CarHome(this);
        setContentView(tv.view);
        applyFullscreenWindow();

        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        pkgFilter.addDataScheme("package");
        registerSafeReceiver(pkgReceiver, pkgFilter);

        IntentFilter timeFilter = new IntentFilter();
        timeFilter.addAction(Intent.ACTION_TIME_CHANGED);
        timeFilter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerSafeReceiver(timeReceiver, timeFilter);
        registerBackCallback();

        // The weather follows the car's GPS by default.
        if (!prefs.getBoolean("car_gps_init_v457", false)) {
            prefs.edit()
                    .putBoolean("car_gps_init_v457", true)
                    .putBoolean(Places.PREF_WEATHER_GPS, true)
                    .apply();
        }
        if (!prefs.getBoolean("car_gps_v463", false)) {
            // 4.6.3-car: a city chosen once (the first question, or «تغيير المدينة») had turned the GPS off for good;
            // the weather follows the car again. A city can still be chosen, and the GPS taken back.
            prefs.edit().putBoolean("car_gps_v463", true).putBoolean(CarHome.PREF_CITY_CHOSEN, true).apply();
            Places.followCar(prefs);
        }
        reloadAppsAsync();
        requestStartupPermissions();
        refreshLocation(true);
        refreshWeather(false);
    }

    /**
     * Android 16 and newer no longer send the Back key to apps that target them; it comes through this callback
     * instead. On older versions it is not called and Back keeps arriving as a key (dispatchKeyEvent/onBackPressed).
     */
    private void registerBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return;
        try {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                        if (tv != null) tv.handleBack();
                    });
        } catch (Exception ignored) {
        }
    }

    /** Location (prayer times, weather, night theme) and, on Android 13+, notifications (prayer and match alerts). */
    void requestStartupPermissions() {
        // 5.6.0-car: the page «تطوير العلبة» builds the home anew, at times with thirty seconds to answer in: nothing
        // may cover it. Android's question waits for the next start.
        SharedPreferences box = BoxLink.get(this).prefs;
        if (box.contains("guard") || box.getLong("reopen", 0) > System.currentTimeMillis()) return;
        ArrayList<String> wanted = new ArrayList<>();
        if (Places.wantsLocation(prefs) && !Places.permitted(this)) {
            wanted.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
            wanted.add(android.Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            wanted.add(android.Manifest.permission.POST_NOTIFICATIONS);
        }
        if (wanted.isEmpty()) return;
        try {
            requestPermissions(wanted.toArray(new String[0]), 1001);
        } catch (Exception ignored) {
        }
    }

    private void registerSafeReceiver(BroadcastReceiver r, IntentFilter f) {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(r, f);
            }
        } catch (Exception ignored) {
        }
    }

    private void applyFullscreenWindow() {
        try {
            Window w = getWindow();
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
                if (w.peekDecorView() != null) {
                    WindowInsetsController c = w.getInsetsController();
                    if (c != null) {
                        c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    }
                }
            } else if (w.peekDecorView() != null) {
                w.getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }
        } catch (Exception ignored) {
        }
    }

    private float swipeX, swipeY;
    private long swipeAt;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        int act = ev.getActionMasked();
        if (act == android.view.MotionEvent.ACTION_DOWN) {
            SaraMotion.touchX = ev.getX();
            SaraMotion.touchY = ev.getY();
            swipeX = ev.getX();
            swipeY = ev.getY();
            swipeAt = ev.getEventTime();
        } else if (act == android.view.MotionEvent.ACTION_UP && tv != null && swipeAt > 0) {
            // 4.10.0-car: a quick wide sideways swipe on the home (no page open) opens the widgets.
            float dx = ev.getX() - swipeX, dy = ev.getY() - swipeY;
            long dt = ev.getEventTime() - swipeAt;
            swipeAt = 0;
            float min = getResources().getDisplayMetrics().widthPixels * 0.22f;
            if (Math.abs(dx) > min && Math.abs(dx) > Math.abs(dy) * 2.2f && dt < 450 && tv.swipeHome(ev.getDownTime())) {
                tv.widgets.open();
                android.view.MotionEvent cancel = android.view.MotionEvent.obtain(ev);
                cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                return true;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        applyFullscreenWindow();
        refreshLocation(false);
        if (tv != null) {
            tv.resume();
        }
        OtaUpdater.onHomeResume(this); // [agent-car-features] hook: daily OTA check + «تحديث جاهز» chip
    }

    /** The language, or every setting at once, changed: the whole home is built again. */
    void rebuild() {
        L10n.init(this);
        recreate();
    }

    void refreshLocation(boolean force) {
        if (!Places.wantsLocation(prefs) || !Places.permitted(this)) return;
        if (!force && !Places.stale(prefs) && Places.hasFix(prefs)) return;
        Places.refresh(this, prefs, () -> {
            if (isDestroyed()) return;
            refreshWeather(true);
            if (tv != null) {
                tv.refreshInfo();
            }
        }, () -> {
            // Only the town's name arrived: show it, without fetching the weather a second time.
            if (!isDestroyed() && tv != null) {
                tv.refreshInfo();
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CarDeck.REQUEST_ONCE) {
            CarDeck.answered(this, permissions);
            if (tv != null) tv.sounds.rescan(0L);
            return;
        }
        if (requestCode == SoundFiles.REQUEST_READ) {
            if (tv != null && permissions.length > 0) tv.sounds.readAnswered();
            return;
        }
        if (requestCode != 1001) return;
        if (Places.permitted(this)) {
            refreshLocation(true);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (tv != null) {
            tv.pause();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (tvDialog != null && tvDialog.isShowing()) {
            try {
                tvDialog.dismiss();
            } catch (Exception ignored) {
            }
        }
        if (tv != null) {
            tv.home();
        }
    }

    /** 4.9.0-car: the answers to «أضف ودجت» (Android's permission, then the widget's own settings). */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (tv == null) return;
        if (requestCode == SoundFiles.REQUEST_FOLDER) tv.sounds.folderAnswered(resultCode, data);
        else if (!tv.settingsPage.result(requestCode, resultCode, data)) tv.widgets.result(requestCode, resultCode);
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(pkgReceiver);
        } catch (Exception ignored) {
        }
        try {
            unregisterReceiver(timeReceiver);
        } catch (Exception ignored) {
        }
        mainHandler.removeCallbacksAndMessages(null);
        if (tv != null) {
            tv.destroy();
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (tv != null && tv.map != null) tv.map.lowMemory();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Under memory pressure give back the picture caches; they are rebuilt from disk when needed.
        if (level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL) {
            AppIcons.trim();
            if (tv != null) tv.matches.trim();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (tv != null && tv.dispatchKeyEvent(event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (tv != null && tv.back()) {
            return;
        }
    }

    void reloadAppsAsync() {
        mainHandler.removeCallbacks(reloadApps);
        if (executor.isShutdown()) return;
        final int seq = ++reloadSeq;
        executor.execute(() -> {
            List<AppEntry> loaded = loadInstalledApps();
            mainHandler.post(() -> {
                // A newer reload was started meanwhile: its list wins, whatever order they finish in.
                if (isDestroyed() || seq != reloadSeq) return;
                // Android tells of every change in any package, of a part of Google's services too: with the same apps
                // as before nothing is laid out again, and a menu held open on one of them stays.
                if (same(apps, loaded)) return;
                apps.clear();
                apps.addAll(loaded);
                if (tv != null) {
                    tv.appsChanged();
                }
            });
        });
    }

    private static boolean same(List<AppEntry> before, List<AppEntry> now) {
        if (before.size() != now.size()) return false;
        for (int i = 0; i < now.size(); i++) {
            AppEntry a = before.get(i), b = now.get(i);
            if (!a.key.equals(b.key) || !a.label.equals(b.label) || a.stamp != b.stamp) return false;
        }
        return true;
    }

    private List<AppEntry> loadInstalledApps() {
        PackageManager pm = getPackageManager();
        String selfPkg = getPackageName();
        LinkedHashMap<String, AppEntry> map = new LinkedHashMap<>();
        UserHandle myUser = Process.myUserHandle();

        Intent stdIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : safeQuery(pm, stdIntent)) {
            addResolveInfo(pm, ri, selfPkg, myUser, map);
        }

        ArrayList<AppEntry> out = new ArrayList<>(map.values());
        Collator collator = Collator.getInstance(L10n.dateLocale());
        collator.setStrength(Collator.PRIMARY);
        Collections.sort(out, (a, b) -> collator.compare(a.label, b.label));
        return out;
    }

    private List<ResolveInfo> safeQuery(PackageManager pm, Intent intent) {
        try {
            List<ResolveInfo> list = pm.queryIntentActivities(intent, 0);
            return list != null ? list : Collections.emptyList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private void addResolveInfo(PackageManager pm, ResolveInfo ri,
                                String selfPkg, UserHandle user, LinkedHashMap<String, AppEntry> map) {
        if (ri == null || ri.activityInfo == null) return;
        ActivityInfo ai = ri.activityInfo;
        String pkg = ai.packageName;
        if (pkg == null || pkg.equals(selfPkg)) return;
        if (map.containsKey(pkg)) return;

        ComponentName cn = new ComponentName(pkg, ai.name);
        String key = pkg + "/" + ai.name;
        CharSequence lblCs = ri.loadLabel(pm);
        String lbl = (lblCs != null && lblCs.length() > 0) ? lblCs.toString().trim() : pkg;
        boolean sys = (ai.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;

        Drawable icon = loadHighResIcon(pm, ri, ai);
        AppEntry entry = new AppEntry(lbl, cn, user, key, icon, sys);
        try {
            // Changes when the app is updated, so its tile is drawn again with the new icon.
            entry.stamp = new File(ai.applicationInfo.sourceDir).lastModified();
        } catch (Exception ignored) {
        }
        if (Build.VERSION.SDK_INT >= 26) {
            entry.category = ai.applicationInfo.category;
        }
        map.put(pkg, entry);
    }

    private Drawable loadHighResIcon(PackageManager pm, ResolveInfo ri, ActivityInfo ai) {
        try {
            int iconRes = ai.getIconResource();
            if (iconRes != 0) {
                Resources res = pm.getResourcesForApplication(ai.applicationInfo);
                // xxhdpi gives 144 px icons: the size the tiles draw them at, at less than half the memory of xxxhdpi.
                Drawable d = res.getDrawableForDensity(iconRes, android.util.DisplayMetrics.DENSITY_XXHIGH, null);
                if (d != null) return d;
            }
        } catch (Exception ignored) {
        }
        try {
            return ri.loadIcon(pm);
        } catch (Exception e) {
            return null;
        }
    }

    Set<String> hiddenKeys() {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        String saved = prefs.getString("hidden", "");
        for (String tok : saved.split("\\|")) {
            if (!tok.isEmpty()) set.add(tok);
        }
        return set;
    }

    List<AppEntry> tvApps() {
        Set<String> hidden = hiddenKeys();
        ArrayList<AppEntry> list = new ArrayList<>();
        for (AppEntry e : apps) {
            if (!hidden.contains(e.key) && !hidden.contains(e.pkg)) {
                list.add(e);
            }
        }
        return list;
    }

    Drawable shownIcon(AppEntry entry) {
        if (entry == null) return null;
        Drawable custom = CustomIcons.load(this, entry.key);
        if (custom != null) return custom;
        custom = CustomIcons.load(this, entry.pkg);
        if (custom != null) return custom;
        return AppIcons.on(prefs) ? AppIcons.of(this, entry) : entry.icon;
    }

    void launch(AppEntry entry, View source) {
        if (entry == null) return;
        recordRecentApp(entry.key);
        GoogleMaps.opened(entry.pkg);
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            intent.setComponent(entry.component);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(intent);
        } catch (Exception e) {
            try {
                Intent fallback = getPackageManager().getLaunchIntentForPackage(entry.pkg);
                if (fallback != null) {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(fallback);
                    return;
                }
            } catch (Exception ignored) {
            }
            L10n.toast(this, L10n.t("تعذر فتح ") + entry.label, Toast.LENGTH_SHORT).show();
        }
    }

    void recordRecentApp(String key) {
        if (key == null || key.isEmpty()) return;
        ArrayList<String> list = new ArrayList<>();
        list.add(key);
        String saved = prefs.getString("tv_recent_apps", "");
        for (String tok : saved.split("\\|")) {
            if (!tok.isEmpty() && !tok.equals(key) && list.size() < 12) list.add(tok);
        }
        prefs.edit().putString("tv_recent_apps", TextUtils.join("|", list)).apply();
    }

    void tvAppInfo(AppEntry entry) {
        if (entry == null) return;
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + entry.pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    void tvUninstall(AppEntry entry) {
        if (entry == null) return;
        try {
            Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + entry.pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    void tvHide(AppEntry entry) {
        if (entry == null) return;
        Set<String> hidden = hiddenKeys();
        hidden.add(entry.key);
        prefs.edit().putString("hidden", TextUtils.join("|", hidden)).apply();
        if (tv != null) tv.appsChanged();
    }

    void tvShow(AppEntry entry) {
        Set<String> hidden = hiddenKeys();
        hidden.remove(entry.key);
        hidden.remove(entry.pkg);
        prefs.edit().putString("hidden", TextUtils.join("|", hidden)).apply();
        if (tv != null) tv.appsChanged();
    }

    /** Android's own page of Sara Home, where a permission turned down twice can still be given. */
    void tvPermissions() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Net.warn("own details", e);
        }
    }

    void refreshWeather(boolean force) {
        if (executor.isShutdown()) return;
        final double[] place = Places.here(prefs);
        Weather.Now cached = Weather.cached(prefs);
        boolean moved = Weather.placeMoved(prefs, place[0], place[1]);
        if (!force && !moved && cached != null && NetClock.heard()
                && Math.abs(NetClock.now() - cached.time) < Weather.REFRESH_MS) {
            return;
        }
        executor.execute(() -> {
            try {
                Weather.Now fresh = Weather.fetch(prefs, place[0], place[1]);
                Weather.store(prefs, fresh);
                Weather.storePlace(prefs, place[0], place[1]);
                mainHandler.post(() -> {
                    if (!isDestroyed() && tv != null) {
                        tv.refreshInfo();
                    }
                });
            } catch (Exception ignored) {
            }
        });
    }

    void background(Runnable work) {
        if (!executor.isShutdown()) {
            executor.execute(work);
        }
    }

    int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    Typeface font(int weight) {
        return Fonts.of(weight);
    }

    TextView label(String value, int sizeSp, int color, int weight) {
        TextView view = new TextView(this);
        view.setText(L10n.t(value)); // 4.8.1: data names (cities, leagues, stations' countries) in English too
        view.setTextSize(Fonts.size(sizeSp));
        view.setTextColor(color);
        view.setTypeface(font(weight));
        return view;
    }

    GradientDrawable pill(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    String localDigits(int value) {
        return localDigits(String.valueOf(value));
    }

    String localDigits(String value) {
        if (value == null) return "";
        // 4.8.4-car: follows the app's language, not the box's: an Arabic home on a box set to English showed
        // «بعد 4 س 25 د» next to «11:42 ص».
        if (!"ar".equals(L10n.dateLocale().getLanguage())) return value;
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '٠' && c <= '٩') out.append((char) ('0' + (c - '٠'))); // 4.9.3-car: Western digits
            else out.append(c);
        }
        return out.toString();
    }

    static final class AppEntry {
        final String label;
        final String searchLabel;
        final String pkg;
        final String key;
        final ComponentName component;
        final UserHandle user;
        final Drawable icon;
        final boolean system;
        int category = -1;
        long stamp;

        AppEntry(String label, ComponentName component, UserHandle user, String key, Drawable icon, boolean system) {
            this.label = label;
            this.searchLabel = ArabicText.normalize(label);
            this.component = component;
            this.pkg = component.getPackageName();
            this.user = user;
            this.key = key;
            this.icon = icon;
            this.system = system;
        }
    }
}
