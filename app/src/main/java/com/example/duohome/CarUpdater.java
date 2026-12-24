package com.example.duohome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * CarUpdater — checks GitHub Releases of the SaraHome repository for a newer car edition.
 * Only releases whose tag carries "-car" count, so the phone edition (same package, same repository) is never
 * offered to the car. The repository is fixed in the code: it can no longer be changed by a setting or a backup.
 */
final class CarUpdater {
    /** Kept only so that backups made by older versions drop this setting when restored. */
    static final String PREF_UPDATE_REPO = "tv_update_repo";
    static final String REPO = "zdbkz578k4-cell/SaraHome";

    private CarUpdater() {
    }

    /** Asks for the newest version and offers it; {@code after} runs once the answer is known. */
    static void checkNow(final Activity activity, final Runnable after) {
        HomeActivity.ensureVersion(activity);
        final String current = HomeActivity.VERSION_NAME;
        final Handler main = new Handler(Looper.getMainLooper());
        L10n.toast(activity, L10n.t("جارٍ فحص التحديثات…"), Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            try {
                final OtaUpdater.Release release = OtaUpdater.fetchLatest(activity);
                OtaUpdater.rememberAvailable(activity, release);
                main.post(after);
                if (release == null) {
                    main.post(() -> L10n.toast(activity,
                            L10n.t("لا توجد إصدارات منشورة لنسخة السيارة بعد (الإصدار الحالي: ") + current + ")",
                            Toast.LENGTH_LONG).show());
                    return;
                }

                final String tag = release.tag;
                final String htmlUrl = release.htmlUrl;
                final String notes = release.notes;
                final String downloadUrl = release.hasApk() ? release.apkUrl : htmlUrl;
                final String fingerprint = release.digest;
                final boolean inApp = release.hasApk() && !release.sha256().isEmpty();
                final boolean newer = isNewerVersion(tag, current);

                main.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (!newer) {
                        L10n.toast(activity, L10n.t("سارة هوم محدّثة لآخر إصدار (") + current + ") ✓", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String msg = L10n.t("يتوفر إصدار جديد: v") + tag + L10n.t("\nالإصدار الحالي: v") + current;
                    if (!fingerprint.isEmpty()) {
                        msg += L10n.t("\n\nبصمة الملف: ") + fingerprint;
                    }
                    if (!inApp) {
                        msg += L10n.t("\n\nلا توجد بصمة SHA-256 للملف، فلا يُثبَّت من داخل التطبيق.");
                    }
                    if (!notes.isEmpty()) {
                        msg += "\n\n" + (notes.length() > 260 ? notes.substring(0, 260) + "…" : notes);
                    }
                    AlertDialog.Builder b = new AlertDialog.Builder(activity, MenuStyle.dialogTheme(activity))
                            .setTitle(L10n.t("تحديث جديد لـ سارة هوم"))
                            .setMessage(msg)
                            .setNegativeButton(L10n.t("لاحقاً"), null);
                    if (inApp) {
                        b.setPositiveButton(L10n.t("تحديث الآن"), (d, w) -> OtaUpdater.downloadAndInstall(activity, release));
                        b.setNeutralButton(L10n.t("صفحة الإصدار"), (d, w) -> open(activity, htmlUrl));
                    } else {
                        b.setPositiveButton(L10n.t("تحميل التحديث"), (d, w) -> open(activity, downloadUrl));
                    }
                    b.show();
                });
            } catch (Exception e) {
                main.post(() -> L10n.toast(activity, L10n.t("تعذر فحص التحديثات حالياً"), Toast.LENGTH_SHORT).show());
            }
        }, "CarUpdater").start();
    }

    private static void open(Activity activity, String link) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (Exception e) {
            L10n.toast(activity, L10n.t("تعذر فتح رابط التحميل"), Toast.LENGTH_SHORT).show();
        }
    }

    static boolean isNewerVersion(String remote, String local) {
        if (remote == null || remote.isEmpty()) return false;
        int[] r = parseSemver(remote);
        int[] l = parseSemver(local);
        for (int i = 0; i < 3; i++) {
            if (r[i] != l[i]) return r[i] > l[i];
        }
        return false;
    }

    /** "4.5.12-car" → {4, 5, 12}: only the leading numbers count, so "-car2" can't run into the last one. */
    private static int[] parseSemver(String s) {
        int[] out = {0, 0, 0};
        if (s == null) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?").matcher(s.trim());
        if (!m.find()) return out;
        for (int i = 0; i < 3; i++) {
            String part = m.group(i + 1);
            if (part != null) {
                try {
                    out[i] = Integer.parseInt(part);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return out;
    }
}
