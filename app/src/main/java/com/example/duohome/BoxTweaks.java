package com.example.duohome;

import android.Manifest;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 5.6.0-car: «التعديلات» of the box's page: each is one of Android's own settings, changed over {@link BoxLink}. What
 * the company had is written down before the first change, so each goes back exactly as it was.
 */
final class BoxTweaks {
    static final int SPEED = 0, SIZE = 1, HOME = 2, RIGHTS = 3, DEEP = 4, KEEP = 5, NIGHT = 6, UPDATE = 7;
    static final int COUNT = 8, NORMAL_SIZE = 1;
    private static final String[] SCALES = {"window_animation_scale", "transition_animation_scale", "animator_duration_scale"};
    /** The last stays at half in «فورية»: at 0 apps' own progress rings stand still, and so does Sara Home. */
    private static final String[][] SPEEDS = {{"1", "1", "1"}, {"0.5", "0.5", "0.5"}, {"0", "0", "0.5"}};

    private final Context app;
    private final BoxLink box;
    private final SharedPreferences prefs;
    private final String pkg;

    BoxTweaks(BoxLink box) {
        this.box = box;
        app = box.app;
        prefs = box.prefs;
        pkg = app.getPackageName();
    }

    // ---------------------------------------------------------------- as they are now

    /** The choice of three (0 to 2) for the first two, 0 or 1 for the rest. */
    int value(int which) {
        switch (which) {
            case SPEED: {
                float f = Settings.Global.getFloat(app.getContentResolver(), SCALES[0], 1f);
                return f >= 0.9f ? 0 : f > 0f ? 1 : 2;
            }
            case SIZE: return prefs.getInt("size", NORMAL_SIZE);
            case HOME: return DefaultHome.isDefault(app) ? 1 : 0;
            case RIGHTS: return given() == RIGHTS_ALL ? 1 : 0;
            case KEEP: return ((PowerManager) app.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(pkg) ? 1 : 0;
            case UPDATE: return Build.VERSION.SDK_INT >= 31 && app.getPackageManager().canRequestPackageInstalls() ? 1 : 0;
            default: return prefs.getBoolean(which == DEEP ? "deep" : "night", false) ? 1 : 0;
        }
    }

    /** How many differ from what the box came with, for the section's count. */
    int changed() {
        int n = value(SPEED) != 0 ? 1 : 0;
        if (value(SIZE) != NORMAL_SIZE) n++;
        for (int i = HOME; i < COUNT; i++) n += value(i);
        return n;
    }

    static final int RIGHTS_ALL = 6;

    /** The rights Sara Home's features ask for, one window each: how many it has, of {@link #RIGHTS_ALL}. */
    int given() {
        return (int) rights().values().stream().filter(b -> b).count();
    }

    private Map<String, Boolean> rights() {
        Map<String, Boolean> m = new LinkedHashMap<>();
        m.put("location", has(Manifest.permission.ACCESS_FINE_LOCATION));
        m.put("sound", has(Manifest.permission.RECORD_AUDIO));
        m.put("files", has(SoundFiles.permission()));
        m.put("notes", Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS));
        String on = Settings.Secure.getString(app.getContentResolver(), "enabled_notification_listeners");
        m.put("playing", on != null && on.contains(pkg + "/"));
        m.put("over", Settings.canDrawOverlays(app));
        return m;
    }

    private boolean has(String permission) {
        return app.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private String change(String right, boolean give) {
        String pm = "pm " + (give ? "grant " : "revoke ") + pkg + " android.permission.";
        switch (right) {
            case "location": return pm + "ACCESS_FINE_LOCATION; " + pm + "ACCESS_COARSE_LOCATION";
            case "sound": return pm + "RECORD_AUDIO";
            case "files": return "pm " + (give ? "grant " : "revoke ") + pkg + " " + SoundFiles.permission();
            case "notes": return pm + "POST_NOTIFICATIONS";
            case "playing": return "cmd notification " + (give ? "allow" : "disallow") + "_listener " + pkg + "/" + pkg + ".SaraMediaListener";
            default: return "appops set " + pkg + " SYSTEM_ALERT_WINDOW " + (give ? "allow" : "default");
        }
    }

    // ---------------------------------------------------------------- changing

    /** {@code done} is told on the main thread whether the box now has what was asked. */
    void set(int which, int value, Consumer<Boolean> done) {
        box.run(b -> {
            apply(which, value);
            return true;
        }, ok -> {
            if (ok != null && which == NIGHT) night(CarDeck.isDay(app.getSharedPreferences(HomeActivity.PREFS_NAME, 0)));
            // These two are taken a second later, and Sara Home is closed and opened with them.
            done.accept(ok != null && (value(which) == value || (which == RIGHTS || which == UPDATE) && value == 0));
        });
    }

    /** On the line's thread. */
    private void apply(int which, int value) throws Exception {
        boolean on = value == 1;
        SharedPreferences.Editor ed = prefs.edit();
        switch (which) {
            case SPEED:
                for (int i = 0; i < SCALES.length; i++) {
                    if (!prefs.contains(SCALES[i])) ed.putString(SCALES[i], box.sh("settings get global " + SCALES[i]).out.trim());
                    box.sh("settings put global " + SCALES[i] + " " + SPEEDS[value][i]);
                }
                break;
            case SIZE:
                box.sh(size(value));
                ed.putInt("size", value);
                break;
            case HOME:
                if (on) {
                    String now = currentHome();
                    if (now != null && !now.equals(pkg)) prefs.edit().putString("home_was", now).apply();
                    box.sh(home(pkg, "HomeActivity"));
                } else {
                    String was = prefs.getString("home_was", null);
                    if (was == null || app.getPackageManager().getLaunchIntentForPackage(was) == null && !isHome(was)) was = otherHome();
                    if (was == null) throw new IllegalStateException("no other home on the box");
                    box.sh(home(was, null));
                }
                break;
            case RIGHTS: {
                if (on) {
                    StringBuilder cmd = new StringBuilder(), gave = new StringBuilder(prefs.getString("gave", ""));
                    for (Map.Entry<String, Boolean> r : rights().entrySet()) {
                        if (r.getValue()) continue;
                        cmd.append(change(r.getKey(), true)).append("; ");
                        gave.append(r.getKey()).append(' ');
                    }
                    if (cmd.length() > 0) box.sh(cmd.toString());
                    ed.putString("gave", gave.toString());
                } else {
                    closing(taken());
                }
                break;
            }
            case KEEP:
                box.sh("dumpsys deviceidle whitelist " + (on ? "+" : "-") + pkg);
                break;
            case UPDATE:
                if (on) box.sh(update(true));
                else closing(update(false));
                break;
            case DEEP:
                ed.putBoolean("deep", on);
                break;
            case NIGHT:
                if (on && !prefs.contains("night_was")) ed.putInt("night_was", nightMode());
                if (!on && prefs.contains("night_was")) {
                    int was = prefs.getInt("night_was", UiModeManager.MODE_NIGHT_NO);
                    box.sh("cmd uimode night " + (was == UiModeManager.MODE_NIGHT_YES ? "yes" : was == UiModeManager.MODE_NIGHT_AUTO ? "auto" : "no"));
                    ed.remove("night_was");
                }
                ed.putBoolean("night", on);
                break;
        }
        if (which >= HOME) ed.putBoolean("did" + which, on);
        ed.commit();
    }

    private String update(boolean may) {
        return "appops set " + pkg + " REQUEST_INSTALL_PACKAGES " + (may ? "allow; " : "default; ");
    }

    /** The commands that take back the rights given here, and only those. */
    private String taken() {
        StringBuilder cmd = new StringBuilder();
        for (String r : prefs.getString("gave", "").trim().split(" ")) if (!r.isEmpty()) cmd.append(change(r, false)).append("; ");
        prefs.edit().remove("gave").commit();
        return cmd.toString();
    }

    /** Android closes an app that loses a right: the box takes it alone, then opens Sara Home again, on this page. */
    private void closing(String cmd) throws Exception {
        if (cmd.isEmpty()) return;
        reopen();
        alone("sleep 1; " + cmd + "sleep 1; am start -n " + pkg + "/.HomeActivity");
    }

    /** The page comes back by itself when Sara Home is built anew within the next seconds. */
    void reopen() {
        prefs.edit().putLong("reopen", System.currentTimeMillis() + 12000).commit();
    }

    boolean reopens() {
        return prefs.getLong("reopen", 0) > System.currentTimeMillis();
    }

    /** «تراجع عن كل التعديلات»: all of these as the company had them (what closes Sara Home comes last, in one go). */
    void undoAll(Consumer<Boolean> done) {
        box.run(b -> {
            for (String s : SCALES) {
                String was = prefs.getString(s, null);
                if (was == null) continue;
                box.sh(was.isEmpty() || was.equals("null") ? "settings delete global " + s : "settings put global " + s + " " + was);
                prefs.edit().remove(s).apply();
            }
            for (int i = HOME; i < COUNT; i++) {
                if (i == RIGHTS || i == UPDATE || !prefs.getBoolean("did" + i, false)) continue; // on before this page: the driver's own
                try {
                    apply(i, 0);
                } catch (IllegalStateException noOtherHome) {
                    // Sara Home is the only home here: it stays
                }
            }
            if (value(SIZE) != NORMAL_SIZE) {
                reopen();
                apply(SIZE, NORMAL_SIZE);
            }
            closing((prefs.getBoolean("did" + UPDATE, false) ? update(false) : "") + taken());
            prefs.edit().remove("did" + UPDATE).remove("did" + RIGHTS).commit();
            return true;
        }, ok -> done.accept(ok != null));
    }

    // ---------------------------------------------------------------- the display's size

    /** The command for a size: a share of the box's own density, 15% to either side. */
    private String size(int value) throws Exception {
        if (!prefs.contains("density")) {
            String said = box.sh("wm density").out;
            int physical = number(said, "Physical density: "), override = number(said, "Override density: ");
            if (physical <= 0) throw new IllegalStateException("no density in: " + said);
            prefs.edit().putInt("density", override > 0 ? override : physical).putBoolean("density_set", override > 0).commit();
        }
        int base = prefs.getInt("density", 160);
        if (value == NORMAL_SIZE) return prefs.getBoolean("density_set", false) ? "wm density " + base : "wm density reset";
        return "wm density " + Math.round(base * (value == 0 ? 0.85f : 1.15f));
    }

    private static int number(String text, String after) {
        int i = text.indexOf(after);
        if (i < 0) return 0;
        int from = i + after.length(), to = from;
        while (to < text.length() && Character.isDigit(text.charAt(to))) to++;
        return to > from ? Integer.parseInt(text.substring(from, to)) : 0;
    }

    // ---------------------------------------------------------------- the home

    private static String home(String p, String activity) {
        String role = "cmd role add-role-holder --user 0 android.app.role.HOME " + p;
        if (Build.VERSION.SDK_INT >= 29) return role;
        return "cmd package set-home-activity " + p + (activity == null ? "" : "/." + activity);
    }

    private String currentHome() {
        ResolveInfo r = app.getPackageManager().resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY);
        return r == null || r.activityInfo == null || "android".equals(r.activityInfo.packageName) ? null : r.activityInfo.packageName;
    }

    private boolean isHome(String p) {
        for (ResolveInfo r : homes()) if (r.activityInfo.packageName.equals(p)) return true;
        return false;
    }

    private String otherHome() {
        for (ResolveInfo r : homes()) {
            String p = r.activityInfo.packageName;
            if (!p.equals(pkg) && !p.equals("com.android.settings")) return p; // Settings holds an empty stand-in
        }
        return null;
    }

    private List<ResolveInfo> homes() {
        return app.getPackageManager().queryIntentActivities(homeIntent(), 0);
    }

    static Intent homeIntent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    }

    // ---------------------------------------------------------------- the system's day and night

    boolean followsNight() {
        return prefs.getBoolean("night", false);
    }

    private int nightMode() {
        return ((UiModeManager) app.getSystemService(Context.UI_MODE_SERVICE)).getNightMode();
    }

    /** Sara Home's day or night, for the whole system: asked of Android first, then over the line. */
    void night(boolean day) {
        if (!followsNight()) return;
        int want = day ? UiModeManager.MODE_NIGHT_NO : UiModeManager.MODE_NIGHT_YES;
        if (nightMode() == want) return;
        box.run(b -> b.sh("cmd uimode night " + (day ? "no" : "yes")), r -> { });
    }

    // ---------------------------------------------------------------- «هل ما زال كل شيء يعمل؟»

    private static final String GUARD = "/data/local/tmp/sara_guard";
    /** What the driver has to answer, and how much later the box undoes it by itself, whatever became of Sara Home. */
    static final long ASK_MS = 30000;

    /** Runs a command that the box undoes by itself, unless {@link #settle} comes first. On the line's thread. */
    void guarded(String command, String undo) throws Exception {
        String id = String.valueOf(System.currentTimeMillis());
        box.sh("echo " + id + " > " + GUARD);
        alone("sleep " + (ASK_MS / 1000 + 4) + "; if [ \"$(cat " + GUARD + ")\" = " + id + " ]; then " + undo + "; rm -f " + GUARD + "; fi");
        AdbLink.Result r = box.sh(command);
        if (!r.ok()) {
            box.sh("rm -f " + GUARD);
            throw new IllegalStateException(command + ": " + r.out);
        }
    }

    /** The answer to {@code what} («app:PKG» or «size:OLD»): kept as it is, or put back; the box then forgets it. */
    void answer(boolean well, String what, Consumer<Boolean> done) {
        String was = what.substring(what.indexOf(':') + 1);
        if (!well && what.startsWith("size:")) prefs.edit().putInt("size", Integer.parseInt(was)).commit();
        box.run(b -> {
            if (!well && what.startsWith("app:")) b.sh("pm enable " + was);
            if (!well && what.startsWith("size:")) b.sh(size(Integer.parseInt(was)));
            b.sh("rm -f " + GUARD);
            return true;
        }, ok -> done.accept(ok != null));
    }

    /** The display's size, guarded: a size the car's screen cannot show goes back by itself. */
    void setSize(int value, Consumer<Boolean> done) {
        int was = value(SIZE);
        box.run(b -> {
            String undo = size(was);
            prefs.edit().putInt("size", value).commit();
            try {
                guarded(size(value), undo);
            } catch (Exception e) {
                prefs.edit().putInt("size", was).commit();
                throw e;
            }
            return true;
        }, ok -> done.accept(ok != null));
    }

    /** Leaves a command running on the box by itself, whatever happens to the line or to Sara Home. */
    private void alone(String command) throws Exception {
        box.sh("setsid sh -c '" + command + "' >/dev/null 2>&1 </dev/null &");
    }
}
