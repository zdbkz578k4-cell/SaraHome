package com.example.duohome;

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
import android.content.pm.SigningInfo;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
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
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * OtaUpdater — in-app updates of the car edition from GitHub Releases (zdbkz578k4-cell/SaraHome, tags with "-car").
 *
 * The chain, each step refusing on any doubt:
 * 1. the release list (public repository, no token); drafts are skipped, pre-releases only on the beta channel;
 * 2. the .apk asset is downloaded into the cache and its SHA-256 must equal the asset's GitHub "digest" ("sha256:…");
 *    no digest, no install;
 * 3. the downloaded APK must carry our package name, a higher versionCode and the installed app's signing certificate;
 * 4. PackageInstaller session (MODE_FULL_INSTALL), silent where the OS allows it (Android 12+, USER_ACTION_NOT_REQUIRED);
 *    a confirmation, when the OS asks for one, is shown only while the car stands.
 *
 * Car safety: nothing is installed and no dialog is shown while the car moves. A ready update waits as a small
 * «تحديث جاهز» chip on the home screen until the car stands (or the next start).
 *
 * Automatic checks (daily job + first home start of the day) are OFF by default: they must not be enabled for users
 * until the release signing key has been rotated (see docs/agents/car-features.md).
 */
final class OtaUpdater {
    static final String PREF_AUTO = "ota_auto";            // daily automatic check + install when standing (default off)
    static final String PREF_BETA = "ota_beta";            // also offer pre-releases
    private static final String PREF_LAST_DAY = "ota_last_day";
    private static final String PREF_READY_FILE = "ota_ready_file";
    private static final String PREF_READY_CODE = "ota_ready_code";
    private static final String PREF_READY_TAG = "ota_ready_tag";
    private static final String PREF_MOVING_AT = "ota_moving_at";
    /** 4.8.1: the newest -car release seen by the daily check (also when automatic install is off). */
    private static final String PREF_AVAIL_TAG = "ota_avail_tag";

    static final int JOB_ID = 0x5A4A0071;
    static final String ACTION_STATUS = "com.example.duohome.OTA_STATUS";
    private static final String EDITION = "-car";
    private static final long MAX_APK = 100L * 1024L * 1024L;
    /** A reading of «moving» younger than this blocks installing even from the settings screen. */
    private static final long MOVING_FRESH_MS = 3L * 60L * 1000L;

    private static final AtomicBoolean busy = new AtomicBoolean(false);
    private static volatile boolean moving;
    private static TextView chip;

    private OtaUpdater() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(HomeActivity.PREFS_NAME, 0);
    }

    // ================================================================ releases

    static final class Release {
        String tag = "";
        String htmlUrl = "";
        String notes = "";
        String apkUrl = "";
        String digest = "";
        long size;
        boolean prerelease;

        boolean hasApk() {
            return !apkUrl.isEmpty();
        }

        /** The hex SHA-256 of the "digest" field, or "" when GitHub gave none (or another algorithm). */
        String sha256() {
            String d = digest.trim().toLowerCase(Locale.ROOT);
            if (!d.startsWith("sha256:")) return "";
            String hex = d.substring(7);
            return hex.matches("[0-9a-f]{64}") ? hex : "";
        }
    }

    /** The newest car release, or null. Blocking: call off the main thread. */
    static Release fetchLatest(Context c) throws Exception {
        HomeActivity.ensureVersion(c);
        boolean beta = prefs(c).getBoolean(PREF_BETA, false);
        URL url = new URL("https://api.github.com/repos/" + TvUpdater.REPO + "/releases?per_page=30");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        conn.setRequestProperty("Accept", "application/vnd.github+json");
        conn.setRequestProperty("User-Agent", "SaraHome/" + HomeActivity.VERSION_NAME);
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
            if (r == null || r.optBoolean("draft")) continue;
            if (r.optBoolean("prerelease") && !beta) continue;
            if (!r.optString("tag_name", "").toLowerCase(Locale.ROOT).contains(EDITION)) continue;
            Release out = new Release();
            out.tag = r.optString("tag_name", "").replaceFirst("^[vV]", "");
            out.htmlUrl = r.optString("html_url", "https://github.com/" + TvUpdater.REPO + "/releases");
            out.notes = r.optString("body", "");
            out.prerelease = r.optBoolean("prerelease");
            JSONArray assets = r.optJSONArray("assets");
            if (assets != null) {
                for (int k = 0; k < assets.length(); k++) {
                    JSONObject a = assets.optJSONObject(k);
                    if (a != null && a.optString("name", "").toLowerCase(Locale.ROOT).endsWith(".apk")) {
                        out.apkUrl = a.optString("browser_download_url", "");
                        out.digest = a.optString("digest", "");
                        out.size = a.optLong("size", 0L);
                        break;
                    }
                }
            }
            return out;
        }
        return null;
    }

    // ================================================================ download + checks

    /** Thrown with an Arabic message the user can read. */
    static final class OtaException extends Exception {
        OtaException(String arabic) {
            super(arabic);
        }
    }

    /** Downloads, hashes and checks the APK; returns the file, ready to install. Blocking. */
    static File downloadVerified(Context c, Release r) throws Exception {
        if (!r.hasApk()) throw new OtaException(L10n.t("لا يحوي الإصدار ملف APK"));
        String expected = r.sha256();
        if (expected.isEmpty()) throw new OtaException(L10n.t("رُفض التحديث: لا توجد بصمة SHA-256 للملف على GitHub"));
        if (!r.apkUrl.startsWith("https://")) throw new OtaException(L10n.t("رُفض التحديث: رابط غير آمن"));
        if (r.size > MAX_APK) throw new OtaException(L10n.t("رُفض التحديث: حجم الملف غير معقول"));

        File dir = new File(c.getCacheDir(), "ota");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new OtaException(L10n.t("تعذر تجهيز مساحة التحميل"));
        File part = new File(dir, "update.apk.part");
        File apk = new File(dir, "update.apk");
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        long total = 0L;
        HttpURLConnection conn = (HttpURLConnection) new URL(r.apkUrl).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(20000);
        conn.setInstanceFollowRedirects(true);   // github.com → objects.githubusercontent.com, https → https
        conn.setRequestProperty("User-Agent", "SaraHome/" + HomeActivity.VERSION_NAME);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new OtaException(L10n.t("تعذر تحميل التحديث (رمز ") + code + ")");
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_APK) throw new OtaException(L10n.t("رُفض التحديث: الملف أكبر من المتوقع"));
                    sha.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
        } catch (Exception e) {
            part.delete();
            throw e;
        } finally {
            conn.disconnect();
        }
        if (r.size > 0 && total != r.size) {
            part.delete();
            throw new OtaException(L10n.t("رُفض التحديث: الملف ناقص"));
        }
        if (!hex(sha.digest()).equals(expected)) {
            part.delete();
            throw new OtaException(L10n.t("رُفض التحديث: بصمة الملف لا تطابق بصمة GitHub"));
        }
        apk.delete();
        if (!part.renameTo(apk)) {
            part.delete();
            throw new OtaException(L10n.t("تعذر حفظ التحديث"));
        }
        try {
            verifyApk(c, apk);
        } catch (Exception e) {
            apk.delete();
            throw e;
        }
        return apk;
    }

    /** Package name, versionCode and signing certificate of the APK against the installed app. Returns its versionCode. */
    static long verifyApk(Context c, File apk) throws Exception {
        PackageManager pm = c.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo remote = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (remote == null) throw new OtaException(L10n.t("رُفض التحديث: الملف ليس تطبيقًا صالحًا"));
        if (!c.getPackageName().equals(remote.packageName)) throw new OtaException(L10n.t("رُفض التحديث: اسم الحزمة مختلف"));
        PackageInfo local = pm.getPackageInfo(c.getPackageName(), flags);
        long remoteCode = versionCode(remote);
        if (remoteCode <= versionCode(local)) throw new OtaException(L10n.t("رُفض التحديث: الإصدار ليس أحدث من المثبّت"));
        Set<String> installed = currentSigners(local);
        Set<String> accepted = acceptedSigners(remote);
        if (installed.isEmpty() || accepted.isEmpty() || !accepted.containsAll(installed)) {
            throw new OtaException(L10n.t("رُفض التحديث: توقيع الملف لا يطابق توقيع التطبيق المثبّت"));
        }
        return remoteCode;
    }

    @SuppressWarnings("deprecation")
    static long versionCode(PackageInfo p) {
        return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }

    /** The certificates the installed app signs with now. */
    @SuppressWarnings("deprecation")
    private static Set<String> currentSigners(PackageInfo p) throws Exception {
        Set<String> out = new HashSet<>();
        Signature[] sigs;
        if (Build.VERSION.SDK_INT >= 28) {
            SigningInfo si = p.signingInfo;
            if (si == null) return out;
            if (si.hasMultipleSigners()) {
                sigs = si.getApkContentsSigners();
            } else {
                Signature[] h = si.getSigningCertificateHistory();
                sigs = h == null || h.length == 0 ? null : new Signature[]{h[h.length - 1]};
            }
        } else {
            sigs = p.signatures;
        }
        if (sigs != null) for (Signature s : sigs) out.add(hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())));
        return out;
    }

    /**
     * The certificates the new APK proves: its current signers and, for a single signer, its rotation history (so a
     * properly rotated key — APK Signature Scheme v3 — still matches the installed one).
     */
    @SuppressWarnings("deprecation")
    private static Set<String> acceptedSigners(PackageInfo p) throws Exception {
        Set<String> out = new HashSet<>();
        Signature[] sigs;
        if (Build.VERSION.SDK_INT >= 28) {
            SigningInfo si = p.signingInfo;
            if (si == null) return out;
            sigs = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
        } else {
            sigs = p.signatures;
        }
        if (sigs != null) for (Signature s : sigs) out.add(hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())));
        return out;
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format(Locale.US, "%02x", x & 0xff));
        return sb.toString();
    }

    // ================================================================ driving state

    /** DriveScreen tells every change of «the car moves»; the time is kept so the settings screen also knows. */
    static void setMoving(Context c, boolean now) {
        moving = now;
        if (now) prefs(c).edit().putLong(PREF_MOVING_AT, System.currentTimeMillis()).apply();
        else prefs(c).edit().remove(PREF_MOVING_AT).apply();
    }

    /** True while the car moves, or when it moved a short while ago and nobody has seen it stop since. */
    static boolean mayBeMoving(Context c) {
        if (moving) return true;
        long at = prefs(c).getLong(PREF_MOVING_AT, 0L);
        return at > 0L && System.currentTimeMillis() - at < MOVING_FRESH_MS;
    }

    // ================================================================ ready update (kept across restarts)

    private static void markReady(Context c, File apk, long code, String tag) {
        prefs(c).edit().putString(PREF_READY_FILE, apk.getAbsolutePath()).putLong(PREF_READY_CODE, code)
                .putString(PREF_READY_TAG, tag).apply();
    }

    /** The verified APK waiting to be installed, or null (and cleans up an outdated one). */
    static File readyFile(Context c) {
        SharedPreferences p = prefs(c);
        String path = p.getString(PREF_READY_FILE, "");
        if (path.isEmpty()) return null;
        File f = new File(path);
        long installed = 0L;
        try {
            installed = versionCode(c.getPackageManager().getPackageInfo(c.getPackageName(), 0));
        } catch (Exception ignored) {
        }
        if (!f.isFile() || p.getLong(PREF_READY_CODE, 0L) <= installed) {
            clearReady(c);
            return null;
        }
        return f;
    }

    static void clearReady(Context c) {
        SharedPreferences p = prefs(c);
        String path = p.getString(PREF_READY_FILE, "");
        if (!path.isEmpty()) new File(path).delete();
        p.edit().remove(PREF_READY_FILE).remove(PREF_READY_CODE).remove(PREF_READY_TAG).apply();
    }

    // ================================================================ automatic checks

    /** Schedules (or cancels) the daily job, by the setting. Safe to call at every start. */
    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (!prefs(c).getBoolean(PREF_AUTO, false)) {
            js.cancel(JOB_ID);
            return;
        }
        if (js.getPendingJob(JOB_ID) != null) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, OtaJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setPeriodic(24L * 60L * 60L * 1000L)
                .setPersisted(true)   // survives a reboot (RECEIVE_BOOT_COMPLETED is already held)
                .build();
        try {
            js.schedule(job);
        } catch (Exception ignored) {
        }
    }

    private static String today() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        return cal.get(java.util.Calendar.YEAR) + "-" + cal.get(java.util.Calendar.DAY_OF_YEAR);
    }

    /**
     * Check + download + verify, in the background (the job, or the first home start of the day). Never installs:
     * installing happens on the home screen while the car stands. Returns true when an update is ready.
     */
    static boolean backgroundCheck(Context c, boolean fromJob) {
        if (!busy.compareAndSet(false, true)) return false;
        try {
            if (readyFile(c) != null) return true;
            Release r = fetchLatest(c);
            prefs(c).edit().putString(PREF_LAST_DAY, today()).apply();
            rememberAvailable(c, r);
            if (r == null || !r.hasApk() || !isNewerVersion(r.tag, HomeActivity.VERSION_NAME)) return false;
            // On a metered link (the phone's hotspot) only small files, outside the unmetered job.
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            boolean metered = cm == null || cm.isActiveNetworkMetered();
            if (!fromJob && metered && (r.size <= 0 || r.size > 15L * 1024L * 1024L)) return false;
            File apk = downloadVerified(c, r);
            markReady(c, apk, verifyApk(c, apk), r.tag);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            busy.set(false);
        }
    }

    /** Hook for HomeActivity.onResume: the first start of the day checks; a ready update shows its chip. */
    static void onHomeResume(final HomeActivity home) {
        schedule(home);
        refreshChip(home);
        if (today().equals(prefs(home).getString(PREF_LAST_DAY, ""))) return;
        final Context app = home.getApplicationContext();
        if (!prefs(home).getBoolean(PREF_AUTO, false)) {
            // 4.8.1: automatic install off: once a day, only ask GitHub whether a newer car release exists (one small
            // request, any network). Nothing is downloaded or installed; the brand's star turns red when there is one.
            new Thread(() -> {
                if (!busy.compareAndSet(false, true)) return;
                try {
                    Release r = fetchLatest(app);
                    prefs(app).edit().putString(PREF_LAST_DAY, today()).apply();
                    rememberAvailable(app, r);
                } catch (Exception ignored) {
                } finally {
                    busy.set(false);
                }
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (!home.isFinishing() && !home.isDestroyed()) refreshChip(home);
                });
            }, "OtaAvailable").start();
            return;
        }
        new Thread(() -> {
            if (backgroundCheck(app, false)) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (!home.isFinishing() && !home.isDestroyed()) refreshChip(home);
                });
            }
        }, "OtaCheck").start();
    }

    // ================================================================ the chip on the home screen

    /**
     * Shows, updates or removes the «تحديث جاهز» chip. While moving it is a quiet label only; standing, a touch
     * installs, and with the automatic setting on the install starts by itself.
     */
    static void refreshChip(final HomeActivity home) {
        if (home.tv != null) home.tv.refreshUpdateStar();
        if (home.tv == null || home.isFinishing()) return;
        final File ready = readyFile(home);
        final FrameLayout root = home.tv.view;
        if (ready == null) {
            if (chip != null && chip.getParent() == root) root.removeView(chip);
            chip = null;
            return;
        }
        boolean nowMoving = !home.tv.drive.safeToInterrupt();
        String tag = prefs(home).getString(PREF_READY_TAG, "");
        if (chip == null || chip.getParent() != root) {
            if (chip != null && chip.getParent() instanceof FrameLayout) ((FrameLayout) chip.getParent()).removeView(chip);
            chip = home.tv.text("", 13f, 0xFFFFFFFF, 700);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setTextDirection(L10n.textDir());
            int padH = Math.round(18 * home.getResources().getDisplayMetrics().density);
            chip.setPaddingRelative(padH, 0, padH, 0);
            chip.setMinHeight(Math.round(64 * home.getResources().getDisplayMetrics().density));
            // Glass on the purple stage, a coral edge.
            chip.setBackground(home.tv.glassBox(0xCC2A1640, 0xAAFF7A6B, home.tv.px(999)));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            lp.setMarginStart(home.tv.px(16));
            lp.bottomMargin = home.tv.px(12);
            root.addView(chip, lp);
        }
        if (nowMoving) {
            chip.setText(L10n.t("⬇ تحديث جاهز"));
            chip.setOnClickListener(null);
            chip.setClickable(false);
            chip.setFocusable(false);
            chip.setContentDescription(L10n.t("تحديث جاهز، يُثبَّت عند توقف السيارة"));
            return;
        }
        chip.setText(L10n.t("⬇ تحديث جاهز") + (tag.isEmpty() ? "" : " v" + tag) + L10n.t(" · ثبّت الآن"));
        chip.setContentDescription(L10n.t("تثبيت التحديث الجاهز"));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> installReady(home, true));
        if (prefs(home).getBoolean(PREF_AUTO, false) && !installing) installReady(home, false);
    }

    // ================================================================ install

    private static volatile boolean installing;

    /** Installs the ready update when the car stands; otherwise leaves it waiting. */
    static void installReady(Context c, boolean byUser) {
        File f = readyFile(c);
        if (f == null) return;
        if (mayBeMoving(c)) {
            if (byUser) L10n.toast(c, L10n.t("يُثبَّت التحديث عند توقف السيارة"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !c.getPackageManager().canRequestPackageInstalls() && byUser) {
            L10n.toast(c, L10n.t("اسمح لـ سارة هوم بتثبيت التحديثات، ثم أعد المحاولة"), Toast.LENGTH_LONG).show();
            try {
                c.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {
            }
            return;
        }
        final Context app = c.getApplicationContext();
        final File apk = f;
        installing = true;
        if (byUser) L10n.toast(c, L10n.t("جاري تثبيت التحديث…"), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                verifyApk(app, apk);   // once more: the cache file could have changed since it was checked
                commitSession(app, apk);
            } catch (Exception e) {
                installing = false;
                clearReady(app);
                final String msg = e instanceof OtaException ? e.getMessage() : L10n.t("تعذر تثبيت التحديث");
                new Handler(Looper.getMainLooper()).post(() -> L10n.toast(app, msg, Toast.LENGTH_LONG).show());
            }
        }, "OtaInstall").start();
    }

    private static void commitSession(Context c, File apk) throws Exception {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        params.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent status = new Intent(ACTION_STATUS).setClass(c, OtaStatusReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pi = PendingIntent.getBroadcast(c, id, status, flags);
            session.commit(pi.getIntentSender());
        } catch (Exception e) {
            try {
                installer.abandonSession(id);
            } catch (Exception ignored) {
            }
            throw e;
        }
    }

    /** From OtaStatusReceiver: the OS wants the user to confirm. Shown only while standing, else on the next stop. */
    static void onPendingUserAction(Context c, Intent confirm) {
        installing = false;
        if (confirm == null) return;
        if (mayBeMoving(c)) return;   // the ready file stays: the chip asks again once the car stands
        try {
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(confirm);
        } catch (Exception ignored) {
        }
    }

    static void onFinished(Context c, boolean success, String message) {
        installing = false;
        if (success) {
            clearReady(c);
        } else {
            // A failed or refused install is not retried automatically (it would loop); a manual check starts again.
            clearReady(c);
            L10n.toast(c, L10n.t("لم يكتمل التحديث") + (message == null || message.isEmpty() ? "" : ": " + message), Toast.LENGTH_LONG).show();
        }
    }

    // ================================================================ manual flow (Settings → فحص التحديثات)

    /** Download + verify now; install at once when the car stands, else keep it ready for the next stop. */
    static void downloadAndInstall(final android.app.Activity activity, final Release r) {
        if (!busy.compareAndSet(false, true)) {
            L10n.toast(activity, L10n.t("التحديث قيد التحميل…"), Toast.LENGTH_SHORT).show();
            return;
        }
        final Context app = activity.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        L10n.toast(activity, L10n.t("جاري تحميل التحديث والتحقق منه…"), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                File apk = downloadVerified(app, r);
                markReady(app, apk, verifyApk(app, apk), r.tag);
                main.post(() -> {
                    if (mayBeMoving(app)) {
                        L10n.toast(app, L10n.t("التحديث جاهز، ويُثبَّت عند توقف السيارة"), Toast.LENGTH_LONG).show();
                    } else {
                        installReady(activity.isDestroyed() ? app : activity, true);
                    }
                });
            } catch (Exception e) {
                final String msg = e instanceof OtaException ? e.getMessage() : L10n.t("تعذر تحميل التحديث");
                main.post(() -> L10n.toast(app, msg, Toast.LENGTH_LONG).show());
            } finally {
                busy.set(false);
            }
        }, "OtaDownload").start();
    }

    private static void rememberAvailable(Context c, Release r) {
        if (r != null && r.hasApk() && isNewerVersion(r.tag, HomeActivity.VERSION_NAME)) {
            prefs(c).edit().putString(PREF_AVAIL_TAG, r.tag).apply();
        } else if (r != null) {
            prefs(c).edit().remove(PREF_AVAIL_TAG).apply();
        }
    }

    /** A newer car release was found (downloaded or not). */
    static boolean updateAvailable(Context c) {
        if (readyFile(c) != null) return true;
        HomeActivity.ensureVersion(c);
        String tag = prefs(c).getString(PREF_AVAIL_TAG, "");
        return !tag.isEmpty() && isNewerVersion(tag, HomeActivity.VERSION_NAME);
    }

    /** Found but not downloaded yet: the brand's star says so; a downloaded one has the «تحديث جاهز» chip. */
    static boolean updateFoundNotReady(Context c) {
        return readyFile(c) == null && updateAvailable(c);
    }

    static boolean isNewerVersion(String remote, String local) {
        return TvUpdater.isNewerVersion(remote, local);
    }
}
