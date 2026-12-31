package com.example.duohome;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 4.15.0-tv: «تنظيف الذاكرة». Asks Android to end the background processes of the TV's apps
 * ({@link ActivityManager#killBackgroundProcesses}, the normal permission KILL_BACKGROUND_PROCESSES).
 * Android only ends processes that sit in the background: the app on screen, a foreground service (music or a
 * download that shows a notification) and system processes are left alone. Sara Home itself and the keyboard are
 * skipped. The memory is read before and after, so the result shown is what was measured, not a promise.
 */
final class RamCleaner {
    static final long MB = 1024L * 1024L;
    /** Android frees the memory a moment after the processes end. */
    private static final long SETTLE_MS = 900L;

    private RamCleaner() {
    }

    interface Done {
        void cleaned(long beforeMb, long afterMb, long totalMb, int apps);
    }

    /** The packages to ask about: the home's own apps first, then the other user-installed apps it can see. */
    static Set<String> targets(Context c, Collection<String> homeApps) {
        LinkedHashSet<String> set = new LinkedHashSet<>(homeApps);
        try {
            List<ApplicationInfo> installed = c.getPackageManager().getInstalledApplications(0);
            for (ApplicationInfo ai : installed) {
                boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
                if (!system) set.add(ai.packageName);
            }
        } catch (Exception quiet) {
            Quiet.log("RamCleaner:targets", quiet);
        }
        String ime = null;
        try {
            ime = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        } catch (Exception quiet) {
            Quiet.log("RamCleaner:ime", quiet);
        }
        final String keyboard = ime;
        set.removeIf(p -> !shouldClean(p, c.getPackageName(), keyboard));
        return set;
    }

    /** Pure: is this package one to ask Android to end? Not Sara Home, not the keyboard. */
    static boolean shouldClean(String pkg, String self, String defaultIme) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (pkg.equals(self) || pkg.startsWith(self + ".")) return false;
        if (defaultIme != null) {
            int slash = defaultIme.indexOf('/');
            String imePkg = slash > 0 ? defaultIme.substring(0, slash) : defaultIme;
            if (pkg.equals(imePkg)) return false;
        }
        return true;
    }

    /** Pure: the line shown after a clean. */
    static String summary(long beforeMb, long afterMb, long totalMb, int apps) {
        long freed = afterMb - beforeMb;
        String state = Lang.t("المتاحة الآن: ") + ArabicText.ltr(afterMb + " / " + totalMb + " MB");
        if (freed >= 10) {
            return Lang.t("🧹 تحرّر ") + ArabicText.ltr(freed + " MB") + " (" + apps + Lang.t(" تطبيق) — ") + state;
        }
        return Lang.t("🧹 الذاكرة نظيفة أصلًا — ") + state;
    }

    /** Pure: the top bar's badge, «2.4 GB متاحة» (MB under one GB); 4.17.0-tv: a line icon beside it, no emoji. */
    static String badge(long availMb) {
        return gb(availMb) + " " + Lang.t("متاحة");
    }

    /**
     * Pure: 4.17.0-tv: is the memory low enough for the home to show the badge (the owner's rule 1: what does not
     * serve the task waits in «المزيد»)? Under a quarter of the whole, or under 768 MB.
     */
    static boolean low(long availMb, long totalMb) {
        if (availMb <= 0) return false;
        // 4.17.0-tv: under 400 MB or a sixth (a 2 GB TV often has 700 free; at 768 the badge never left)
        return availMb < 400 || (totalMb > 0 && availMb * 6 < totalMb);
    }

    /** Pure: a size in GB with one decimal («3.8 GB»), or MB under one GB. */
    static String gb(long mb) {
        // 4.16.0-tv: one LTR run, so «2.3 GB متاحة من 3.8 GB» keeps each size whole inside the Arabic line.
        return ArabicText.ltr(mb >= 1024 ? String.format(java.util.Locale.US, "%.1f GB", mb / 1024f) : mb + " MB");
    }

    /** The apps with a launcher or TV launcher entry (for a clean started outside the home). */
    static Set<String> launcherPackages(Context c) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        String[] categories = {android.content.Intent.CATEGORY_LAUNCHER, android.content.Intent.CATEGORY_LEANBACK_LAUNCHER};
        for (String cat : categories) {
            try {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(cat);
                for (android.content.pm.ResolveInfo r : c.getPackageManager().queryIntentActivities(i, 0)) {
                    set.add(r.activityInfo.packageName);
                }
            } catch (Exception quiet) {
                Quiet.log("RamCleaner:launchers", quiet);
            }
        }
        return set;
    }

    static long[] memoryMb(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return new long[]{0, 0};
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return new long[]{mi.availMem / MB, mi.totalMem / MB};
    }

    /** Runs off the main thread; {@code done} is called back on the main thread. */
    static void clean(Context context, Collection<String> homeApps, Done done) {
        final Context c = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            long before = 0, after = 0, total = 0;
            int asked = 0;
            try {
                long[] m0 = memoryMb(c);
                before = m0[0];
                total = m0[1];
                ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    for (String pkg : targets(c, homeApps)) {
                        try {
                            am.killBackgroundProcesses(pkg);
                            asked++;
                        } catch (Exception quiet) {
                            Quiet.log("RamCleaner:kill", quiet);
                        }
                    }
                }
                Thread.sleep(SETTLE_MS);
                after = memoryMb(c)[0];
            } catch (Exception quiet) {
                Quiet.log("RamCleaner:clean", quiet);
                after = before;
            }
            final long b = before, a = after, t = total;
            final int n = asked;
            main.post(() -> done.cleaned(b, a, t, n));
        }, "sara-ram-clean").start();
    }
}
