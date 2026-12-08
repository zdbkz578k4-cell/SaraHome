package com.example.duohome;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * TvUpdater — over-the-air updates of the TV edition from the public GitHub Releases of the SaraHome repository.
 * [agent-tv-features] OTA port:
 * <ul>
 * <li>Only releases whose tag carries "-tv" count (never the car or phone edition); drafts and pre-releases are skipped.</li>
 * <li>A daily JobScheduler job ({@link SaraOtaJob}, unmetered network) checks, downloads and verifies in the background;
 *     the user is then asked on the Home screen. "فحص التحديثات" in Settings does the same in the foreground.</li>
 * <li>Before anything is installed: SHA-256 of the file must equal the asset's GitHub "digest"; the APK must be
 *     com.example.duohome.tv, have a higher versionCode than the installed one and be signed by the same certificate(s).</li>
 * <li>Installed through a PackageInstaller session (USER_ACTION_NOT_REQUIRED on API 31+); when Android still wants the
 *     user to confirm, {@link SaraOtaReceiver} opens the system prompt.</li>
 * </ul>
 * The repository is fixed in the code and public: no token is ever stored in the app.
 */
final class TvUpdater {
    /** Kept only so that backups made by older versions drop this setting when restored. */
    static final String PREF_UPDATE_REPO = "tv_update_repo";
    static final String REPO = "zdbkz578k4-cell/SaraHome";
    static final String PACKAGE = "com.example.duohome.tv";
    private static final String EDITION = "-tv";

    static final String PREF_AUTO = "ota_auto";
    private static final String PREF_READY_TAG = "ota_ready_tag";
    private static final String PREF_READY_PATH = "ota_ready_path";
    private static final String PREF_READY_SHA = "ota_ready_sha";
    private static final String PREF_SNOOZE = "ota_snooze_until";
    /** 4.9.0: the newest published "-tv" tag seen (for the home's update star), and when it was last looked up. */
    private static final String PREF_SEEN_TAG = "ota_seen_tag";
    private static final String PREF_SEEN_AT = "ota_seen_at";
    private static final long PEEK_EVERY_MS = 3L * 3600_000L;
    private static volatile boolean peeking;
    static final int JOB_ID = 6101;
    private static final String CHANNEL = "sara_ota";
    private static final int NOTIFY_ID = 611;
    private static final long MAX_APK = 96L * 1024 * 1024;
    private static boolean promptedThisRun;

    private TvUpdater() {
    }

    /** What we need from one GitHub release. */
    static final class Release {
        String tag = "";
        String notes = "";
        String htmlUrl = "";
        String apkUrl = "";
        String apkName = "";
        String sha256 = ""; // lower-case hex, "" when GitHub gave no digest
        long size;
    }

    interface Progress {
        void on(int percent);
    }

    // ---------------------------------------------------------------- scheduling

    /** Arms the daily background check once (persisted across reboots); cancels it when the setting is off. */
    static void scheduleDaily(Context context) {
        try {
            JobScheduler js = context.getSystemService(JobScheduler.class);
            if (js == null) return;
            SharedPreferences prefs = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
            if (!prefs.getBoolean(PREF_AUTO, true)) {
                js.cancel(JOB_ID);
                return;
            }
            if (js.getPendingJob(JOB_ID) != null) return;
            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, SaraOtaJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setPeriodic(24L * 3600_000L)
                    .setPersisted(true)
                    .build();
            js.schedule(job);
        } catch (Throwable quiet) {
            Quiet.log("TvUpdater:115", quiet);
        }
    }

    // ---------------------------------------------------------------- GitHub

    /** The newest published "-tv" release, or null when there is none. Network; call off the main thread. */
    static Release fetchLatest(String current) throws Exception {
        URL url = new URL("https://api.github.com/repos/" + REPO + "/releases?per_page=30");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "SaraHome/" + current);
        StringBuilder sb = new StringBuilder();
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code);
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
        } finally {
            conn.disconnect();
        }
        JSONArray all = new JSONArray(sb.toString());
        for (int i = 0; i < all.length(); i++) {
            JSONObject r = all.optJSONObject(i);
            if (r == null || r.optBoolean("draft") || r.optBoolean("prerelease")) continue;
            if (!r.optString("tag_name", "").toLowerCase(Locale.ROOT).contains(EDITION)) continue;
            Release out = new Release();
            out.tag = r.optString("tag_name", "").replaceFirst("^[vV]", "");
            out.notes = r.optString("body", "");
            out.htmlUrl = r.optString("html_url", "https://github.com/" + REPO + "/releases");
            JSONArray assets = r.optJSONArray("assets");
            JSONObject pick = null;
            if (assets != null) {
                for (int k = 0; k < assets.length(); k++) {
                    JSONObject a = assets.optJSONObject(k);
                    if (a == null) continue;
                    String name = a.optString("name", "").toLowerCase(Locale.ROOT);
                    if (!name.endsWith(".apk")) continue;
                    if (pick == null || name.contains("tv")) pick = a;
                    if (name.contains("tv")) break;
                }
            }
            if (pick != null) {
                out.apkUrl = pick.optString("browser_download_url", "");
                out.apkName = pick.optString("name", "");
                out.size = pick.optLong("size", 0L);
                String digest = pick.optString("digest", "").trim().toLowerCase(Locale.ROOT);
                if (digest.startsWith("sha256:")) out.sha256 = digest.substring(7);
            }
            return out;
        }
        return null;
    }

    // ---------------------------------------------------------------- the home's update star (4.9.0)

    /** A version newer than the installed one is published (seen by {@link #peek}) or already downloaded. */
    static boolean updateWaiting(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        HomeActivity.ensureVersion(context);
        String current = HomeActivity.VERSION_NAME;
        String seen = prefs.getString(PREF_SEEN_TAG, "");
        String ready = prefs.getString(PREF_READY_TAG, "");
        return (!seen.isEmpty() && isNewerVersion(seen, current)) || (!ready.isEmpty() && isNewerVersion(ready, current));
    }

    private static void rememberSeen(Context context, Release r) {
        SharedPreferences.Editor e = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0).edit()
                .putLong(PREF_SEEN_AT, System.currentTimeMillis());
        if (r != null && !r.apkUrl.isEmpty()) e.putString(PREF_SEEN_TAG, r.tag); else e.remove(PREF_SEEN_TAG);
        e.apply();
    }

    /**
     * Looks up the newest published version at most every {@link #PEEK_EVERY_MS} (metadata only, nothing is
     * downloaded) and runs {@code changed} on the main thread when the answer to {@link #updateWaiting} changed.
     */
    static void peek(final Context context, final Runnable changed) {
        final SharedPreferences prefs = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        long now = System.currentTimeMillis();
        long at = prefs.getLong(PREF_SEEN_AT, 0L);
        if (peeking || (now >= at && now - at < PEEK_EVERY_MS)) return;
        peeking = true;
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final boolean before = updateWaiting(app);
        new Thread(() -> {
            try {
                HomeActivity.ensureVersion(app);
                rememberSeen(app, fetchLatest(HomeActivity.VERSION_NAME));
                if (updateWaiting(app) != before && changed != null) main.post(changed);
            } catch (Throwable ignored) {
                // offline: the next resume after PEEK_EVERY_MS tries again
            } finally {
                peeking = false;
            }
        }, "TvUpdater-peek").start();
    }

    // ---------------------------------------------------------------- foreground check (Settings)

    static void checkNow(final Activity activity, final SharedPreferences prefs) {
        HomeActivity.ensureVersion(activity);
        final String current = HomeActivity.VERSION_NAME;
        final Handler main = new Handler(Looper.getMainLooper());
        Toast.makeText(activity, Lang.t("جاري فحص التحديثات من GitHub..."), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Release r;
            try {
                r = fetchLatest(current);
            } catch (Exception e) {
                main.post(() -> Toast.makeText(activity, Lang.t("تعذر فحص التحديثات حالياً"), Toast.LENGTH_SHORT).show());
                return;
            }
            final Release release = r;
            rememberSeen(activity, release);
            main.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (release == null) {
                    Toast.makeText(activity, Lang.t("لا توجد إصدارات منشورة لنسخة التلفاز بعد (الإصدار الحالي: ") + current + ")",
                            Toast.LENGTH_LONG).show();
                } else if (!isNewerVersion(release.tag, current)) {
                    Toast.makeText(activity, Lang.t("سارة هوم محدّثة لآخر إصدار (") + current + ") ✓", Toast.LENGTH_LONG).show();
                } else {
                    offer(activity, release, current);
                }
            });
        }, "TvUpdater").start();
    }

    private static void offer(final Activity activity, final Release release, String current) {
        String msg = Lang.t("يتوفر إصدار جديد: v") + release.tag + Lang.t("\nالإصدار الحالي: v") + current;
        if (!release.notes.isEmpty()) {
            msg += "\n\n" + (release.notes.length() > 260 ? release.notes.substring(0, 260) + "…" : release.notes);
        }
        if (release.apkUrl.isEmpty()) {
            SaraTvUi.dialog(activity, Lang.t("تحديث جديد لـ سارة هوم"), msg + Lang.t("\n\nلا يوجد ملف APK مرفق بهذا الإصدار بعد."),
                    Lang.t("حسناً"), null, null, null, true);
            return;
        }
        if (release.sha256.length() != 64) {
            SaraTvUi.dialog(activity, Lang.t("تحديث جديد لـ سارة هوم"), msg
                    + Lang.t("\n\nلم ينشر GitHub بصمة SHA-256 لملف هذا الإصدار، فلا يمكن تثبيته بأمان من داخل التطبيق."),
                    Lang.t("حسناً"), null, null, null, true);
            return;
        }
        SaraTvUi.dialog(activity, Lang.t("تحديث جديد لـ سارة هوم"), msg, Lang.t("تنزيل وتثبيت"), () -> downloadAndInstall(activity, release),
                Lang.t("لاحقاً"), null, true);
    }

    private static void downloadAndInstall(final Activity activity, final Release release) {
        if (!canInstall(activity)) return;
        final SaraTvUi.Panel panel = SaraTvUi.dialog(activity, Lang.t("تنزيل التحديث"), Lang.t("جارٍ التنزيل… 0%"), null, null, null, null, false);
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String error;
            File file = null;
            try {
                file = download(activity, release, p -> main.post(() -> panel.setMessage(Lang.t("جارٍ التنزيل… ") + SaraTvUi.digits(p) + Lang.t("٪"))));
                main.post(() -> panel.setMessage(Lang.t("جارٍ التحقق من البصمة والتوقيع…")));
                error = verify(activity, file, release.sha256);
            } catch (Exception e) {
                error = Lang.t("تعذر تنزيل التحديث. تحقق من الاتصال وحاول مجدداً.");
            }
            final String problem = error;
            final File apk = file;
            main.post(() -> {
                panel.dismiss();
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (problem != null) {
                    if (apk != null) apk.delete();
                    SaraTvUi.dialog(activity, Lang.t("أُلغي التحديث"), problem, Lang.t("حسناً"), null, null, null, true);
                    return;
                }
                rememberReady(activity, release, apk);
                install(activity, apk);
            });
        }, "TvUpdater-download").start();
    }

    // ---------------------------------------------------------------- background (daily job)

    /** Runs in {@link SaraOtaJob}'s thread: check, download, verify, then tell the user. */
    static void backgroundCheck(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        if (!prefs.getBoolean(PREF_AUTO, true)) return;
        HomeActivity.ensureVersion(context);
        String current = HomeActivity.VERSION_NAME;
        try {
            Release r = fetchLatest(current);
            rememberSeen(context, r);
            if (r == null || r.apkUrl.isEmpty() || r.sha256.length() != 64 || !isNewerVersion(r.tag, current)) return;
            if (r.tag.equals(prefs.getString(PREF_READY_TAG, "")) && readyFile(context) != null) return;
            File file = download(context, r, null);
            String error = verify(context, file, r.sha256);
            if (error != null) {
                file.delete();
                return;
            }
            rememberReady(context, r, file);
            notifyReady(context, r.tag);
        } catch (Throwable quiet) {
            // the next daily run tries again
            Quiet.log("TvUpdater:321", quiet);
        }
    }

    /**
     * Called from HomeActivity.onResume (hook): when a verified update is waiting and was not postponed, ask once.
     * Also deletes a downloaded file that is no longer newer (it was installed, or a newer one exists).
     */
    static void onHomeResume(final Activity activity) {
        final SharedPreferences prefs = activity.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        final String tag = prefs.getString(PREF_READY_TAG, "");
        if (tag.isEmpty()) return;
        HomeActivity.ensureVersion(activity);
        final File apk = readyFile(activity);
        if (apk == null || !isNewerVersion(tag, HomeActivity.VERSION_NAME)) {
            clearReady(activity);
            return;
        }
        if (promptedThisRun || System.currentTimeMillis() < prefs.getLong(PREF_SNOOZE, 0L)) return;
        promptedThisRun = true;
        SaraTvUi.dialog(activity, Lang.t("تحديث سارة هوم جاهز"),
                Lang.t("نُزّل الإصدار v") + tag + Lang.t(" وتم التحقق من بصمته وتوقيعه.\nهل تريد تثبيته الآن؟"),
                Lang.t("تثبيت الآن"), () -> {
                    if (!canInstall(activity)) return;
                    String error = verify(activity, apk, prefs.getString(PREF_READY_SHA, ""));
                    if (error != null) {
                        clearReady(activity);
                        SaraTvUi.dialog(activity, Lang.t("أُلغي التحديث"), error, Lang.t("حسناً"), null, null, null, true);
                        return;
                    }
                    install(activity, apk);
                },
                Lang.t("لاحقاً"), () -> prefs.edit().putLong(PREF_SNOOZE, System.currentTimeMillis() + 24L * 3600_000L).apply(), true);
    }

    private static void notifyReady(Context context, String tag) {
        if (!ReminderReceiver.canNotify(context)) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("تحديثات سارة هوم"), NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(context, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent content = PendingIntent.getActivity(context, NOTIFY_ID, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(NOTIFY_ID, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(Lang.t("تحديث سارة هوم جاهز"))
                .setContentText(Lang.t("الإصدار v") + tag + Lang.t(" نُزّل وتم التحقق منه · افتح الشاشة الرئيسية للتثبيت"))
                .setContentIntent(content)
                .setAutoCancel(true)
                .build());
    }

    // ---------------------------------------------------------------- download + verify

    static File download(Context context, Release release, Progress progress) throws Exception {
        if (release.size > MAX_APK) throw new java.io.IOException("too large");
        File dir = new File(context.getFilesDir(), "ota");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no dir");
        File part = new File(dir, "update.apk.part");
        File done = new File(dir, "SaraHome-" + release.tag.replaceAll("[^A-Za-z0-9._-]", "_") + ".apk");
        HttpURLConnection conn = (HttpURLConnection) new URL(release.apkUrl).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(20000);
        conn.setInstanceFollowRedirects(true); // github.com → objects.githubusercontent.com (https → https)
        conn.setRequestProperty("User-Agent", "SaraHome/" + HomeActivity.VERSION_NAME);
        try {
            if (conn.getResponseCode() != 200) throw new java.io.IOException("HTTP " + conn.getResponseCode());
            long total = conn.getContentLengthLong() > 0 ? conn.getContentLengthLong() : release.size;
            long read = 0;
            int last = -1;
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    read += n;
                    if (read > MAX_APK) throw new java.io.IOException("too large");
                    if (progress != null && total > 0) {
                        int p = (int) (read * 100 / total);
                        if (p != last) {
                            last = p;
                            progress.on(Math.min(100, p));
                        }
                    }
                }
            }
        } finally {
            conn.disconnect();
        }
        if (done.exists()) done.delete();
        if (!part.renameTo(done)) throw new java.io.IOException("rename");
        return done;
    }

    /** null when the file may be installed, else the Arabic reason for refusing it. */
    static String verify(Context context, File apk, String expectedSha256) {
        if (apk == null || !apk.isFile()) return Lang.t("ملف التحديث غير موجود.");
        if (expectedSha256 == null || expectedSha256.length() != 64) {
            return Lang.t("لم ينشر GitHub بصمة SHA-256 لهذا الملف، فأُلغي التثبيت حفاظاً على الأمان.");
        }
        try {
            if (!expectedSha256.equalsIgnoreCase(sha256(apk))) {
                return Lang.t("بصمة الملف لا تطابق البصمة المنشورة على GitHub. قد يكون الملف تالفاً أو معدّلاً.");
            }
            PackageManager pm = context.getPackageManager();
            int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (archive == null) return Lang.t("تعذرت قراءة ملف التحديث.");
            if (!PACKAGE.equals(archive.packageName) || !PACKAGE.equals(context.getPackageName())) {
                return Lang.t("هذا الملف ليس لنسخة التلفاز من سارة هوم (") + archive.packageName + ").";
            }
            PackageInfo installed = pm.getPackageInfo(context.getPackageName(), flags);
            if (versionCode(archive) <= versionCode(installed)) {
                return Lang.t("إصدار الملف ليس أحدث من الإصدار المثبت.");
            }
            Set<String> a = signerDigests(archive), b = signerDigests(installed);
            if (a.isEmpty() || !a.equals(b)) {
                return Lang.t("توقيع الملف لا يطابق توقيع التطبيق المثبت، فلا يمكن تثبيته فوقه.");
            }
            return null;
        } catch (Throwable e) {
            return Lang.t("تعذر التحقق من ملف التحديث.");
        }
    }

    private static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    @SuppressWarnings("deprecation")
    private static Set<String> signerDigests(PackageInfo info) throws Exception {
        Signature[] sigs;
        if (Build.VERSION.SDK_INT >= 28) {
            sigs = info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        } else {
            sigs = info.signatures;
        }
        Set<String> out = new HashSet<>();
        if (sigs == null) return out;
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (Signature s : sigs) out.add(hex(md.digest(s.toByteArray())));
        return out;
    }

    static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return hex(md.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte x : bytes) sb.append(String.format(Locale.ROOT, "%02x", x & 0xff));
        return sb.toString();
    }

    // ---------------------------------------------------------------- ready file

    private static void rememberReady(Context context, Release r, File file) {
        context.getSharedPreferences(HomeActivity.PREFS_NAME, 0).edit()
                .putString(PREF_READY_TAG, r.tag).putString(PREF_READY_PATH, file.getAbsolutePath())
                .putString(PREF_READY_SHA, r.sha256).remove(PREF_SNOOZE).apply();
    }

    private static File readyFile(Context context) {
        String path = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0).getString(PREF_READY_PATH, "");
        if (path.isEmpty()) return null;
        File f = new File(path);
        return f.isFile() ? f : null;
    }

    static void clearReady(Context context) {
        File f = readyFile(context);
        if (f != null) f.delete();
        context.getSharedPreferences(HomeActivity.PREFS_NAME, 0).edit()
                .remove(PREF_READY_TAG).remove(PREF_READY_PATH).remove(PREF_READY_SHA).remove(PREF_SNOOZE).apply();
    }

    // ---------------------------------------------------------------- install

    /** "Install unknown apps" must be allowed for Sara Home once; otherwise explain and open that setting. */
    private static boolean canInstall(final Activity activity) {
        if (activity.getPackageManager().canRequestPackageInstalls()) return true;
        SaraTvUi.dialog(activity, Lang.t("السماح بتثبيت التحديثات"),
                Lang.t("لتثبيت تحديثات سارة هوم يلزم السماح لها مرة واحدة بـ«تثبيت التطبيقات غير المعروفة» من إعدادات التلفاز، ثم أعد المحاولة."),
                Lang.t("فتح الإعدادات"), () -> {
                    try {
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName())));
                    } catch (Exception e) {
                        Toast.makeText(activity, Lang.t("افتح الإعدادات ← التطبيقات ← الوصول الخاص ← تثبيت التطبيقات غير المعروفة"),
                                Toast.LENGTH_LONG).show();
                    }
                }, Lang.t("إلغاء"), null, true);
        return false;
    }

    /** Streams the verified APK into a PackageInstaller session and commits it; the result goes to SaraOtaReceiver. */
    static void install(Context context, File apk) {
        PackageInstaller.Session session = null;
        try {
            PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(PACKAGE);
            params.setSize(apk.length());
            params.setInstallReason(PackageManager.INSTALL_REASON_USER);
            if (Build.VERSION.SDK_INT >= 31) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            }
            int id = installer.createSession(params);
            session = installer.openSession(id);
            try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent status = new Intent(context, SaraOtaReceiver.class).setAction(SaraOtaReceiver.ACTION_STATUS);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pending = PendingIntent.getBroadcast(context, id, status, flags);
            session.commit(pending.getIntentSender());
            Toast.makeText(context, Lang.t("جارٍ تثبيت التحديث… ستُعاد سارة هوم تلقائياً"), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            if (session != null) {
                try {
                    session.abandon();
                } catch (Exception quiet) {
                    Quiet.log("TvUpdater:553", quiet);
                }
            }
            Toast.makeText(context, Lang.t("تعذر بدء التثبيت"), Toast.LENGTH_LONG).show();
        } finally {
            if (session != null) {
                try {
                    session.close();
                } catch (Exception quiet) {
                    Quiet.log("TvUpdater:562", quiet);
                }
            }
        }
    }

    // ---------------------------------------------------------------- versions

    static boolean isNewerVersion(String remote, String local) {
        if (remote == null || remote.isEmpty()) return false;
        int[] r = parseSemver(remote);
        int[] l = parseSemver(local);
        for (int i = 0; i < 3; i++) {
            if (r[i] != l[i]) return r[i] > l[i];
        }
        return false;
    }

    /** "4.5.12-tv" → {4, 5, 12}: only the leading numbers count, so "-tv2" can't run into the last one. */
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
