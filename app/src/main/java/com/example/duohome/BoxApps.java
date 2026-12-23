package com.example.duohome;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 5.6.0-car: «تطبيقات الشركة»: the apps that came with the box, those that may be stopped and those left alone.
 * Stopping is Android's own «تعطيل»: nothing is deleted, and it comes back as it was. The rule is to leave alone
 * whatever is not known to be safe: an app may be stopped only when it is one the driver opens (it has an icon) and
 * nothing says the car, the sound, the screen or the system needs it.
 */
final class BoxApps {
    static final int STOPPABLE = 0, CAR = 1, BLUETOOTH = 2, SCREEN = 3, SYSTEM = 4, UNKNOWN = 5;

    static final class App {
        final String pkg, name;
        final Drawable icon;
        final int kind;
        boolean on;
        long kb;

        App(String pkg, String name, Drawable icon, int kind, boolean on) {
            this.pkg = pkg;
            this.name = name;
            this.icon = icon;
            this.kind = kind;
            this.on = on;
        }
    }

    /** Google's and Android's own apps that the box runs without; the rest of theirs are not shown at all. */
    private static final Set<String> SPARE = new HashSet<>(Arrays.asList(
            "com.android.gallery3d", "com.android.music", "com.android.email", "com.android.calculator2", "com.android.calendar",
            "com.android.deskclock", "com.android.browser", "com.android.camera2", "com.android.soundrecorder", "com.android.chrome",
            "com.android.quicksearchbox", "com.android.stk", "com.android.fmradio", "com.android.egg",
            "com.google.android.youtube", "com.google.android.apps.youtube.music", "com.google.android.apps.youtube.kids",
            "com.google.android.videos", "com.google.android.apps.docs", "com.google.android.apps.photos",
            "com.google.android.apps.tachyon", "com.google.android.gm", "com.google.android.calendar", "com.google.android.keep",
            "com.google.android.apps.wellbeing", "com.google.android.deskclock", "com.google.android.calculator",
            "com.google.android.play.games", "com.google.android.apps.magazines", "com.google.android.apps.subscriptions.red",
            "com.google.android.apps.messaging", "com.google.android.apps.nbu.files", "com.google.android.apps.chromecast.app",
            "com.google.android.apps.walletnfcrel", "com.google.android.apps.fitness", "com.google.android.feedback"));
    /** Android's, Google's and the chip makers' own parts: the system stands on them, and they are too many to list. */
    private static final String[] PARTS = {"android", "com.android.", "com.google.", "com.qualcomm.", "com.qti.", "org.codeaurora.",
            "com.mediatek.", "com.sprd.", "com.unisoc.", "com.spreadtrum.", "com.rockchip.", "com.allwinner", "vendor.", "org.chromium."};
    private static final String[] CARS = {"carplay", "car", "auto", "link", "conn", "hicar", "phone", "usb", "project"},
            BT = {"bluetooth", "btmusic", "btphone", ".bt", "bt."},
            SCREENS = {"display", "screen", "touch", "mirror", "cast", "airplay", "hdmi", "dvr", "camera", "launcher", "wallpaper"},
            SYSTEMS = {"setting", "system", "update", "upgrade", "ota", "service", "server", "daemon", "wifi", "wlan", "hotspot",
                    "audio", "sound", "volume", "input", "keyboard", ".ime", "provider", "core", "factory", "test", "install",
                    "permission", "security", "power", "boot", "gps", "locat", "tts", "speech", "webview", "config", "hardware"};
    /** Apps the driver may have installed to join the phone and the car: closing them would drop the picture. */
    private static final String[] JOINS = {"carplay", "carlink", "autolink", "zlink", "tlink", "hicar", "autokit", "carbit", "easyconn"};
    /** The box maker's own name is in all its apps; it says nothing of what one does. */
    private static final Pattern MAKER = Pattern.compile("ottocast|otto|carlinkit|\\bcom\\b|\\bcn\\b|\\bandroid\\b");

    private final BoxLink box;
    private final SharedPreferences prefs;

    BoxApps(BoxLink box) {
        this.box = box;
        prefs = box.prefs;
    }

    /** The company's apps, sorted; not on the main thread. */
    List<App> load() {
        PackageManager pm = box.app.getPackageManager();
        Set<String> opened = new HashSet<>(), needed = needed(pm);
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                PackageManager.MATCH_DISABLED_COMPONENTS)) opened.add(r.activityInfo.packageName);
        List<App> out = new ArrayList<>();
        for (PackageInfo p : pm.getInstalledPackages(PackageManager.MATCH_DISABLED_COMPONENTS)) {
            ApplicationInfo a = p.applicationInfo;
            if (a == null || (a.flags & ApplicationInfo.FLAG_SYSTEM) == 0 || p.packageName.equals(box.app.getPackageName())) continue;
            boolean bluetooth = p.packageName.equals("com.android.bluetooth");
            if (!SPARE.contains(p.packageName) && !bluetooth && part(p.packageName)) continue;
            String name = String.valueOf(a.loadLabel(pm));
            int kind = kind(p, a, name, opened.contains(p.packageName), needed);
            if (kind == UNKNOWN && name.equals(p.packageName)) name = p.packageName.substring(p.packageName.lastIndexOf('.') + 1);
            out.add(new App(p.packageName, name, a.loadIcon(pm), kind, a.enabled));
        }
        return sort(out);
    }

    /** The stoppable first, the heaviest at the top; then the ones left alone, by what they do. */
    static List<App> sort(List<App> all) {
        Collections.sort(all, (x, y) -> x.kind != y.kind ? Integer.compare(x.kind, y.kind)
                : x.kb != y.kb ? Long.compare(y.kb, x.kb) : x.name.compareToIgnoreCase(y.name));
        return all;
    }

    private static boolean part(String pkg) {
        for (String s : PARTS) if (s.endsWith(".") || s.equals("com.allwinner") ? pkg.startsWith(s) : pkg.equals(s)) return true;
        return false;
    }

    /** What is in use as the box's home, keyboard, web view and voice: never stopped, whoever made it. */
    private Set<String> needed(PackageManager pm) {
        Set<String> out = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(BoxTweaks.homeIntent(), 0)) out.add(r.activityInfo.packageName);
        for (String key : new String[]{"default_input_method", "voice_recognition_service", "assistant", "tts_default_synth"}) {
            String v = Settings.Secure.getString(box.app.getContentResolver(), key);
            if (v != null && !v.isEmpty()) out.add(v.split("/")[0]);
        }
        PackageInfo web = android.webkit.WebView.getCurrentWebViewPackage();
        if (web != null) out.add(web.packageName);
        return out;
    }

    private static int kind(PackageInfo p, ApplicationInfo a, String name, boolean opened, Set<String> needed) {
        if (needed.contains(p.packageName)) return SYSTEM;
        if (SPARE.contains(p.packageName)) return STOPPABLE;
        String words = MAKER.matcher((p.packageName + " " + name).toLowerCase(Locale.ROOT)).replaceAll(" ");
        if (has(words, BT)) return BLUETOOTH;
        if (has(words, SCREENS)) return SCREEN;
        if (has(words, CARS)) return CAR;
        if ("android.uid.system".equals(p.sharedUserId) || (a.flags & ApplicationInfo.FLAG_PERSISTENT) != 0 || has(words, SYSTEMS)) return SYSTEM;
        return opened ? STOPPABLE : UNKNOWN;
    }

    private static boolean has(String words, String[] any) {
        for (String w : any) if (words.contains(w)) return true;
        return false;
    }

    /** Whether «تنظيف أعمق» may close this app for good: one the driver installed, or one that may be stopped. */
    boolean mayClose(String pkg) {
        try {
            PackageManager pm = box.app.getPackageManager();
            PackageInfo p = pm.getPackageInfo(pkg, 0);
            String name = String.valueOf(p.applicationInfo.loadLabel(pm));
            Set<String> needed = needed(pm);
            if ((p.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                return !needed.contains(pkg) && !has((pkg + " " + name).toLowerCase(Locale.ROOT), JOINS);
            }
            return (SPARE.contains(pkg) || !part(pkg)) && kind(p, p.applicationInfo, name, true, needed) == STOPPABLE;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- memory

    /** Fills in what each app uses now, as Android counts it (its own memory and its share of what is common). */
    static void measure(BoxLink b, List<App> apps) throws Exception {
        Map<String, Long> kb = memory(b);
        for (App a : apps) {
            Long v = kb.get(a.pkg);
            a.kb = v == null ? 0 : v;
        }
    }

    private static Map<String, Long> memory(BoxLink b) throws Exception {
        String all = b.sh("dumpsys -t 20 meminfo", 25000).out;
        Map<String, Long> kb = new HashMap<>();
        int from = all.indexOf("Total PSS by process:"), to = all.indexOf("Total PSS by OOM", Math.max(0, from));
        if (from < 0 || to < 0) return kb;
        Matcher m = Pattern.compile("([\\d,]+)K: ([\\w.]+)").matcher(all.substring(from, to));
        while (m.find()) kb.merge(m.group(2), Long.parseLong(m.group(1).replace(",", "")), Long::sum);
        return kb;
    }

    // ---------------------------------------------------------------- stopping and starting

    /** Stops the app, guarded: the box starts it again by itself unless the driver says all is well. */
    void stop(BoxTweaks tweaks, App a, Consumer<Boolean> done) {
        long kb = a.kb;
        box.run(b -> {
            tweaks.guarded("pm disable-user --user 0 " + a.pkg, "pm enable " + a.pkg);
            remember(a.pkg, kb);
            return true;
        }, ok -> done.accept(ok != null));
    }

    void start(String pkg, Consumer<Boolean> done) {
        box.run(b -> {
            if (!b.sh("pm enable " + pkg).ok()) return null;
            forget(pkg);
            return true;
        }, ok -> done.accept(ok != null));
    }

    /** «أعد تشغيل الكل»: every app stopped from here. */
    void startAll(Consumer<Boolean> done) {
        box.run(b -> {
            for (String pkg : stopped()) if (b.sh("pm enable " + pkg).ok()) forget(pkg);
            return stopped().isEmpty() ? true : null;
        }, ok -> done.accept(ok != null));
    }

    /** The apps stopped from here («stop:PKG» = what it used, in KB). */
    List<String> stopped() {
        List<String> out = new ArrayList<>();
        for (String k : prefs.getAll().keySet()) if (k.startsWith("stop:")) out.add(k.substring(5));
        return out;
    }

    long saved() {
        long kb = 0;
        for (String p : stopped()) kb += prefs.getLong("stop:" + p, 0);
        return kb;
    }

    private void remember(String pkg, long kb) {
        prefs.edit().putLong("stop:" + pkg, kb).commit();
    }

    void forget(String pkg) {
        prefs.edit().remove("stop:" + pkg).commit();
    }
}
