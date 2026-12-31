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
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Sara Home TV edition: the launcher activity (HOME and LEANBACK_LAUNCHER) that hosts the TV home screen.
 */
public class HomeActivity extends Activity {
    /** The installed version, read from the system (one place to change it: the build files). */
    static volatile String VERSION_NAME = "";
    static final String PREFS_NAME = "duo_home";

    SharedPreferences prefs;
    TvHome tv;
    AlertDialog tvDialog;

    final List<AppEntry> apps = new ArrayList<>();
    private final android.util.LruCache<String, Bitmap> crests = new android.util.LruCache<>(64);
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean matchesLoading;
    private boolean resumed;
    /** The interface language this home was built in (4.14.2-tv: a change in Settings rebuilds it, no restart). */
    private boolean builtEn;
    private int reloadSeq;
    private final Runnable reloadApps = this::reloadAppsAsync;
    private int lastStamp = -1;
    int accent = 0xFFD4A853;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Installs and updates arrive in bursts (several broadcasts per package): reload once they settle.
            mainHandler.removeCallbacks(reloadApps);
            mainHandler.postDelayed(reloadApps, 600L);
        }
    };

    /** The clock or the time zone was changed by hand; the minute tick itself is TvHome's own timer. */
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
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:105", quiet);
        }
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base)); // 4.10.0-tv: the interface language
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        final long startedAt = android.os.SystemClock.uptimeMillis();
        Fonts.init(this);
        setTheme(Fonts.theme(true));
        super.onCreate(savedInstanceState);
        builtEn = Lang.EN;
        ensureVersion(this);
        prefs = getSharedPreferences(PREFS_NAME, 0);

        tv = new TvHome(this);
        setContentView(tv.view);
        applyFullscreenWindow();
        SaraTvFeatures.onHomeCreate(this); // [agent-tv-features] hook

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

        lastStamp = prefs.getInt("config_stamp", 0);
        // TV edition: a chosen city (no GPS) for the prayer times and weather; the automatic night/day theme.
        if (!prefs.getBoolean("tv_init_v470", false)) {
            prefs.edit()
                    .putBoolean("tv_init_v470", true)
                    .putBoolean(Places.PREF_PRAYER_GPS, false)
                    .putBoolean(Places.PREF_WEATHER_GPS, false)
                    .apply();
        }
        if (!prefs.getBoolean("design_b_v4130", false)) {
            // 4.13.0-tv: design B's wallpapers replace the old ones (photos, patterns, the light and drawn themes) and
            // the day/night switch: the default wave once; a picture of the owner's own phone is kept.
            SharedPreferences.Editor e = prefs.edit().putBoolean("design_b_v4130", true)
                    .putString(TvBackdrops.PREF_DAY_NIGHT_MODE, "manual")
                    .remove(TvBackdrops.PREF_DAY_BG).remove(TvBackdrops.PREF_NIGHT_BG)
                    .putInt(TvBackdrops.PREF_TV_COLUMNS, 7);
            if (!TvBackdrops.CUSTOM_BG_ID.equals(prefs.getString(TvBackdrops.PREF_TV_BG, ""))) {
                e.putString(TvBackdrops.PREF_TV_BG, TvBackdrops.DEFAULT_ID);
            }
            e.apply();
        }
        if (!prefs.getBoolean("sara_sky_v4180", false)) {
            // 4.18.0-tv: the redesigned home opens with its own sky once; a picture of the owner's phone is kept, and
            // every other wallpaper stays in the settings.
            SharedPreferences.Editor e = prefs.edit().putBoolean("sara_sky_v4180", true);
            if (!TvBackdrops.CUSTOM_BG_ID.equals(prefs.getString(TvBackdrops.PREF_TV_BG, ""))) {
                e.putString(TvBackdrops.PREF_TV_BG, TvBackdrops.SCENE_ID);
            }
            e.apply();
        }
        reloadAppsAsync();
        // 4.16.0-tv: the first picture first. What the first frame does not need (the permission question, the
        // weather, matches and news fetches, the alarms) starts once it is drawn, not before it.
        final View root = tv.view;
        root.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnPreDrawListener(this);
                android.util.Log.i("SaraStart", "first frame " + (android.os.SystemClock.uptimeMillis() - startedAt) + " ms");
                mainHandler.post(() -> {
                    if (isDestroyed()) return;
                    requestStartupPermissions();
                    refreshWeather(false);
                    refreshMatches(false);
                    refreshNews(false);
                    try {
                        ReminderReceiver.schedule(HomeActivity.this);
                    } catch (Exception quiet) {
                        Quiet.log("HomeActivity:170", quiet);
                    }
                });
                return true;
            }
        });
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
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:186", quiet);
        }
    }

    /** On Android 13+, notifications (prayer and match alerts). The TV edition asks for no location. */
    void requestStartupPermissions() {
        ArrayList<String> wanted = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            wanted.add(android.Manifest.permission.POST_NOTIFICATIONS);
        }
        // 4.8.1-tv: the TV's place for the prayer times and the weather, so no city has to be chosen.
        if (TvLocation.enabled(prefs) && !TvLocation.permitted(this)) {
            wanted.add(android.Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (wanted.isEmpty()) return;
        try {
            requestPermissions(wanted.toArray(new String[0]), 1001);
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:205", quiet);
        }
    }

    private void registerSafeReceiver(BroadcastReceiver r, IntentFilter f) {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(r, f);
            }
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:217", quiet);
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
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:246", quiet);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (builtEn != Lang.EN) {
            recreate(); // the language was changed in Settings
            return;
        }
        SaraTvMotion.FrameBudget.start(this); // 4.8.0: drops decorative motion on a TV that can't keep up
        resumed = true;
        applyFullscreenWindow();
        refreshDeviceLocation(false); // 4.8.1-tv
        int stamp = prefs.getInt("config_stamp", 0);
        if (stamp != lastStamp) {
            lastStamp = stamp;
            reloadAppsAsync();
        }
        if (tv != null) {
            tv.resume();
        }
        SaraTvFeatures.onHomeResume(this); // [agent-tv-features] hook
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == WatchNext.REQUEST) {
            // An empty answer means the question was cut off, not answered.
            if (grantResults.length > 0 && tv != null && tv.stage != null) tv.stage.watchAnswered();
            return;
        }
        if (requestCode != 1001) return;
        refreshDeviceLocation(true);
        try {
            ReminderReceiver.schedule(this);
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:276", quiet);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        SaraTvMotion.FrameBudget.stop();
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
            } catch (Exception quiet) {
                Quiet.log("HomeActivity:297", quiet);
            }
        }
        if (tv != null) {
            if (stoppedSinceShown) {
                // Back from an app with HOME: focus returns to where it was (the tile that opened the app).
                tv.restoreFocus();
            } else {
                // HOME pressed on the home itself: back to the start of the apps row.
                tv.home();
            }
            // 4.15.0-tv: the settings' «سريع» opens the recent apps or the prayer test here
            final String open = intent == null ? null : intent.getStringExtra(OPEN);
            if (open != null) {
                intent.removeExtra(OPEN);
                getWindow().getDecorView().postDelayed(() -> {
                    if (tv != null && !isFinishing()) tv.openRequested(open);
                }, 250L);
            }
        }
    }

    /** 4.15.0-tv: the extra that asks the home to open one of its windows (SettingsActivity «سريع»). */
    static final String OPEN = "sara_open";

    /** Whether the home went fully out of sight (an app was opened) since it was last on the screen. */
    private boolean stoppedSinceShown;

    @Override
    protected void onStop() {
        super.onStop();
        stoppedSinceShown = true;
        if (tv != null) tv.stopped(); // 4.16.1-tv: «استقبال الملفات» stops listening when the home is not shown
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        stoppedSinceShown = false;
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(pkgReceiver);
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:331", quiet);
        }
        try {
            unregisterReceiver(timeReceiver);
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:336", quiet);
        }
        mainHandler.removeCallbacksAndMessages(null);
        if (tv != null) {
            tv.destroy();
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // Under memory pressure give back the picture caches; they are rebuilt from disk when needed.
        if (level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL) {
            TileArt.trim();
            crests.evictAll();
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
        final boolean light = tv != null && tv.theme != null && tv.theme.light;
        executor.execute(() -> {
            List<AppEntry> loaded = loadInstalledTvApps();
            mainHandler.post(() -> {
                // A newer reload was started meanwhile: its list wins, whatever order they finish in.
                if (isDestroyed() || seq != reloadSeq) return;
                apps.clear();
                apps.addAll(loaded);
                if (tv != null) {
                    tv.appsChanged();
                }
            });
            // Prepare the app tiles now, off the screen's thread, so "كل التطبيقات" opens without waiting.
            TileArt.warm(getApplicationContext(), loaded, light);
        });
    }

    private List<AppEntry> loadInstalledTvApps() {
        PackageManager pm = getPackageManager();
        String selfPkg = getPackageName();
        LinkedHashMap<String, AppEntry> map = new LinkedHashMap<>();
        UserHandle myUser = Process.myUserHandle();

        // TV apps: many declare only LEANBACK_LAUNCHER (no phone launcher entry), so both are listed, TV first.
        Intent tvIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : safeQuery(pm, tvIntent)) {
            addResolveInfo(pm, ri, selfPkg, myUser, map);
        }
        Intent stdIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : safeQuery(pm, stdIntent)) {
            addResolveInfo(pm, ri, selfPkg, myUser, map);
        }
        // [agent-tv-audit] hook: TV-only apps (LEANBACK_LAUNCHER, banner, maybe no icon) were missing from the list
        for (ResolveInfo ri : safeQuery(pm, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER))) {
            if (ri == null || ri.activityInfo == null || map.containsKey(ri.activityInfo.packageName)) continue;
            addResolveInfo(pm, ri, selfPkg, myUser, map);
            AppEntry added = map.get(ri.activityInfo.packageName);
            if (added != null) added.banner = TileArt.loadBanner(pm, ri.activityInfo);
        }

        ArrayList<AppEntry> out = new ArrayList<>(map.values());
        Collator collator = Collator.getInstance(Locale.getDefault());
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
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:451", quiet);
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
                // xxhdpi gives 144 px icons: the size the tiles draw them at (TileArt), at less than half the memory of xxxhdpi.
                Drawable d = res.getDrawableForDensity(iconRes, android.util.DisplayMetrics.DENSITY_XXHIGH, null);
                if (d != null) return d;
            }
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:469", quiet);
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
        Drawable pack = IconPacks.icon(this, entry.component); // 4.8.1-tv
        return pack != null ? pack : entry.icon;
    }

    void launch(AppEntry entry, View source) {
        if (entry == null) return;
        recordRecentApp(entry.key);
        SmartDock.record(prefs, entry.key, System.currentTimeMillis()); // 4.12.1-tv
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            intent.setComponent(entry.component);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(intent);
        } catch (Exception e) {
            try {
                Intent fallback = getPackageManager().getLeanbackLaunchIntentForPackage(entry.pkg);
                if (fallback == null) fallback = getPackageManager().getLaunchIntentForPackage(entry.pkg);
                if (fallback != null) {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(fallback);
                    return;
                }
            } catch (Exception quiet) {
                Quiet.log("HomeActivity:528", quiet);
            }
            Toast.makeText(this, Lang.t("تعذر فتح ") + entry.label, Toast.LENGTH_SHORT).show();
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
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:553", quiet);
        }
    }

    void tvUninstall(AppEntry entry) {
        if (entry == null) return;
        try {
            Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + entry.pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:564", quiet);
        }
    }

    void tvHide(AppEntry entry) {
        if (entry == null) return;
        Set<String> hidden = hiddenKeys();
        hidden.add(entry.key);
        prefs.edit().putString("hidden", TextUtils.join("|", hidden)).apply();
        if (tv != null) tv.appsChanged();
    }

    private volatile boolean newsLoading;

    void refreshNews(boolean force) {
        if (executor.isShutdown()) return;
        long now = System.currentTimeMillis();
        long last = prefs.getLong("news_time", 0L);
        if (newsLoading || (!force && last != 0L && now - last < 15 * 60000L)) return;
        newsLoading = true;
        // 4.12.1-tv: the home shows no general news, so only the sports feeds («الرياضة اليوم») are fetched.
        executor.execute(() -> {
            boolean sport = NewsFeed.refresh(prefs, NewsSources.sport());
            if (sport) prefs.edit().putLong("news_time", System.currentTimeMillis()).apply();
            newsLoading = false;
            if (sport) {
                mainHandler.post(() -> {
                    if (!isDestroyed() && tv != null) {
                        tv.newsArrived();
                    }
                });
            }
        });
    }

    /** The day's other sports (NBA, Formula 1, tennis, UFC) for «الرياضة اليوم»; at most every half hour. */
    void refreshSports(boolean force) {
        if (executor.isShutdown()) return;
        long now = System.currentTimeMillis();
        long last = prefs.getLong(SportsDay.PREF_TIME, 0L);
        boolean live = false;
        for (SportsDay.Event e : SportsDay.today(prefs, now)) live |= e.live();
        // Every half hour; every five minutes while a game is on, so its score stays near the truth.
        if (!force && last != 0L && now - last < (live ? 5 : 30) * 60000L) return;
        prefs.edit().putLong(SportsDay.PREF_TIME, now).apply();
        executor.execute(() -> {
            boolean changed = SportsDay.refresh(HomeActivity.this, prefs);
            if (changed) {
                mainHandler.post(() -> {
                    if (!isDestroyed() && tv != null) {
                        tv.refreshMatches();
                    }
                });
            }
        });
    }

    /** 4.8.1-tv: updates the TV's place; when it moved, the weather, the prayer times and the alarms follow. */
    void refreshDeviceLocation(boolean force) {
        TvLocation.refresh(this, prefs, force, () -> {
            if (isDestroyed()) return;
            refreshWeather(true);
            if (tv != null) tv.refreshInfo();
            try {
                ReminderReceiver.schedule(this);
            } catch (Exception e) {
                Net.warn("SaraLocation", "reschedule", e);
            }
        });
    }

    void refreshWeather(boolean force) {
        if (!prefs.getBoolean("weather_on", true) || executor.isShutdown()) return;
        final double[] place = Places.here(prefs);
        Weather.Now cached = Weather.cached(prefs);
        boolean moved = Weather.placeMoved(prefs, place[0], place[1]);
        if (!force && !moved && cached != null && System.currentTimeMillis() - cached.time < Weather.REFRESH_MS) {
            return;
        }
        executor.execute(() -> {
            try {
                Weather.Now fresh = Weather.fetch(place[0], place[1]);
                Weather.store(prefs, fresh);
                Weather.storePlace(prefs, place[0], place[1]);
                try {
                    // 4.12.1-tv: the air quality and the dust now, for the weather window (its own server).
                    Weather.storeAir(prefs, Weather.fetchAir(place[0], place[1]));
                } catch (Exception e) {
                    Net.warn("SaraWeather", "air", e);
                }
                mainHandler.post(() -> {
                    if (!isDestroyed() && tv != null) {
                        tv.refreshInfo();
                    }
                });
            } catch (Exception e) {
                Net.warn("SaraWeather", "forecast", e); // 4.12.1-tv: no longer silent
            }
        });
    }

    void refreshMatches(boolean force) {
        if (matchesLoading || executor.isShutdown()) return;
        long now = System.currentTimeMillis();
        long last = prefs.getLong("matches_time", 0L);
        long every = Matches.REFRESH_MS;
        for (Matches.Match match : Matches.cached(prefs)) {
            if (match.live) {
                every = 60000L;
                break;
            }
            if ("pre".equals(match.state) && match.time > now - 30 * 60000L && match.time < now + 15 * 60000L) {
                every = Math.min(every, 2L * 60000L);
            }
        }
        if (!force && last != 0L && now - last < every) return;
        matchesLoading = true;
        final Set<String> leagues = Matches.toFetch(prefs);
        executor.execute(() -> {
            try {
                List<Matches.Match> found = Matches.fetch(leagues, System.currentTimeMillis());
                Matches.store(prefs, found, System.currentTimeMillis());
                mainHandler.post(() -> {
                    if (!isDestroyed() && tv != null) {
                        tv.refreshMatches();
                    }
                });
                ReminderReceiver.checkScores(HomeActivity.this, found);
                ArrayList<Matches.Match> crestsFor = new ArrayList<>(Matches.upcoming(prefs, found, System.currentTimeMillis(), 10));
                Set<String> favourites = Matches.teamIds(prefs);
                for (Matches.Match match : found) {
                    if (match.involves(favourites)) crestsFor.add(match);
                }
                int savedCrests = Matches.fetchCrests(HomeActivity.this, crestsFor, 24);
                if (savedCrests > 0) {
                    crests.evictAll();
                }
                for (Matches.Match m : crestsFor) {
                    preloadCrestAsync(m.homeId);
                    preloadCrestAsync(m.awayId);
                }
                mainHandler.post(() -> {
                    if (!isDestroyed() && tv != null) {
                        tv.refreshMatches();
                    }
                });
            } catch (Exception quiet) {
                Quiet.log("HomeActivity:714", quiet);
            }
            mainHandler.post(() -> {
                matchesLoading = false;
                try {
                    ReminderReceiver.scheduleMatch(HomeActivity.this);
                    ReminderReceiver.scheduleWatch(HomeActivity.this, 0L);
                } catch (Exception quiet) {
                    Quiet.log("HomeActivity:722", quiet);
                }
            });
        });
    }

    private void preloadCrestAsync(String teamId) {
        if (teamId == null || teamId.isEmpty() || crests.get(teamId) != null) return;
        File file = Matches.crestFile(this, teamId);
        if (file.exists()) {
            Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bmp != null) crests.put(teamId, bmp);
        }
    }

    /** 4.12.1-tv: a club's colour is worked out once (it was sampled again at every redraw of the matches). */
    private final java.util.HashMap<String, Integer> crestColors = new java.util.HashMap<>();

    int crestDominantColor(String teamId, int fallback) {
        if (teamId == null || teamId.isEmpty()) return fallback;
        Integer known = crestColors.get(teamId);
        if (known != null) return known == Integer.MIN_VALUE ? fallback : known;
        int found = crestColorOf(teamId, Integer.MIN_VALUE);
        if (found != Integer.MIN_VALUE || crests.get(teamId) != null) crestColors.put(teamId, found);
        return found == Integer.MIN_VALUE ? fallback : found;
    }

    private int crestColorOf(String teamId, int fallback) {
        Bitmap bmp = crests.get(teamId);
        if (bmp == null) {
            File file = Matches.crestFile(this, teamId);
            if (file.exists()) {
                bmp = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (bmp != null) crests.put(teamId, bmp);
            }
        }
        if (bmp == null) return fallback;
        int w = bmp.getWidth(), h = bmp.getHeight();
        int stepX = Math.max(1, w / 16), stepY = Math.max(1, h / 16);
        long rSat = 0, gSat = 0, bSat = 0, satCount = 0;
        long rDark = 0, gDark = 0, bDark = 0, darkCount = 0;
        float[] hsv = new float[3];
        for (int y = 0; y < h; y += stepY) {
            for (int x = 0; x < w; x += stepX) {
                int p = bmp.getPixel(x, y);
                if (Color.alpha(p) < 180) continue;
                int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
                Color.RGBToHSV(r, g, b, hsv);
                if (hsv[1] > 0.30f && hsv[2] > 0.20f) {
                    rSat += r; gSat += g; bSat += b; satCount++;
                } else if (hsv[2] < 0.35f) {
                    rDark += r; gDark += g; bDark += b; darkCount++;
                }
            }
        }
        if (satCount >= 6) {
            return Color.rgb((int) (rSat / satCount), (int) (gSat / satCount), (int) (bSat / satCount));
        }
        if (darkCount >= 6) {
            return Color.rgb((int) (rDark / darkCount), (int) (gDark / darkCount), (int) (bDark / darkCount));
        }
        return fallback;
    }

    private final java.util.HashMap<String, Boolean> lightCrests = new java.util.HashMap<>();

    /**
     * A crest drawn mostly in white (Al Shabab, Galatasaray, Abha…) melts into a white medallion; such a crest gets a
     * soft grey one instead. Decided once per club from the saved crest: over 40% of its solid pixels near white.
     */
    boolean crestIsLight(String teamId) {
        if (teamId == null || teamId.isEmpty()) return false;
        Boolean known = lightCrests.get(teamId);
        if (known != null) return known;
        Bitmap bmp = crests.get(teamId);
        if (bmp == null) {
            File file = Matches.crestFile(this, teamId);
            if (!file.exists()) return false;
            bmp = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bmp == null) return false;
            crests.put(teamId, bmp);
        }
        int solid = 0;
        int white = 0;
        for (int y = 0; y < bmp.getHeight(); y += 3) {
            for (int x = 0; x < bmp.getWidth(); x += 3) {
                int c = bmp.getPixel(x, y);
                if (Color.alpha(c) < 128) continue;
                solid++;
                if (Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c))) > 225) white++;
            }
        }
        boolean light = solid > 0 && white * 10 > solid * 4;
        lightCrests.put(teamId, light);
        return light;
    }

    Drawable crestFor(String teamId, String name, int size) {
        return crestFor(teamId, name, size, 0xFF1A2233);
    }

    Drawable crestFor(String teamId, String name, int size, int fallbackColor) {
        Bitmap bitmap = (teamId == null || teamId.isEmpty()) ? null : crests.get(teamId);
        if (bitmap == null && teamId != null && !teamId.isEmpty()) {
            File file = Matches.crestFile(this, teamId);
            if (file.exists()) {
                bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (bitmap != null) crests.put(teamId, bitmap);
            }
        }
        if (bitmap != null) {
            return new BitmapDrawable(getResources(), bitmap);
        }
        String trimmed = name == null ? "" : name.replaceFirst("^ال", "").trim();
        final String letter = trimmed.isEmpty() ? (name == null || name.isEmpty() ? Lang.t("؟") : name.substring(0, 1)) : trimmed.substring(0, 1);
        final int ink = fallbackColor == 0 ? 0xFF1A2233 : fallbackColor;
        final int ring = withAlpha(ink, 0.14f);
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                float r = Math.min(b.width(), b.height()) / 2f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(ring);
                canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, paint);
                paint.setColor(ink);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(r * 0.95f);
                paint.setTypeface(font(700));
                Paint.FontMetrics metrics = paint.getFontMetrics();
                canvas.drawText(letter, b.exactCenterX(), b.exactCenterY() - (metrics.ascent + metrics.descent) / 2f, paint);
            }

            @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
            @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
            @Override public int getIntrinsicWidth() { return size; }
            @Override public int getIntrinsicHeight() { return size; }
        };
    }

    void openMatch(Matches.Match match) {
        // 4.8.1-tv: Roshn League cards open Thmanyah (its broadcaster); the others keep their details page.
        if (MatchApp.routes(prefs, match) && MatchApp.open(this)) return;
        MatchPage.show(this, match);
    }

    void searchMatch(Matches.Match match) {
        String query = Matches.arabic(match.home) + Lang.t(" ضد ") + Matches.arabic(match.away);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))));
        } catch (Exception quiet) {
            Quiet.log("HomeActivity:876", quiet);
        }
    }

    void background(Runnable work) {
        if (!executor.isShutdown()) {
            executor.execute(work);
        }
    }

    boolean nightMode() {
        return true;
    }

    int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    Typeface font(int weight) {
        return Fonts.of(weight);
    }

    TextView label(String value, int sizeSp, int color, int weight) {
        TextView view = new TextView(this);
        view.setText(value);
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

    static int withAlpha(int color, float alpha) {
        return Color.argb((int) (Color.alpha(color) * alpha), Color.red(color), Color.green(color), Color.blue(color));
    }

    String localDigits(int value) {
        return localDigits(String.valueOf(value));
    }

    String localDigits(String value) {
        return ArabicText.arabicDigits(value); // 4.16.0-tv: digits 0-9 on the whole TV
    }

    String matchClock(String clock) {
        if (clock == null || clock.isEmpty()) return Lang.t("مباشر");
        if ("HT".equalsIgnoreCase(clock)) return Lang.t("استراحة");
        return ArabicText.ltr(localDigits(clock)); // 4.16.0-tv: «12'» kept whole, not «'12», with digits 0-9
    }

    String matchDay(long time, long now) {
        Calendar today = Calendar.getInstance();
        today.setTimeInMillis(now);
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(time);
        if (today.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                && today.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
            return getString(R.string.agenda_today);
        }
        today.add(Calendar.DAY_OF_YEAR, 1);
        if (today.get(Calendar.YEAR) == target.get(Calendar.YEAR)
                && today.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)) {
            return getString(R.string.agenda_tomorrow);
        }
        return new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(time));
    }

    String shortCountdown(long ms) {
        long mins = Math.max(1L, ms / 60000L);
        long h = mins / 60L;
        long m = mins % 60L;
        if (h > 0) return localDigits(h + Lang.t(" س ") + m + Lang.t(" د"));
        return localDigits(m + Lang.t(" د"));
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
        /** Banners are not drawn anywhere, so they are no longer loaded (they cost up to 3.6 MB each). */
        Drawable banner;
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
