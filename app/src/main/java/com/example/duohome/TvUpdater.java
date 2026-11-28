package com.example.duohome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * TvUpdater — checks GitHub Releases of the SaraHome repository for a newer car edition.
 * Only releases whose tag carries "-car" count, so the phone edition (same package, same repository) is never
 * offered to the car. The repository is fixed in the code: it can no longer be changed by a setting or a backup.
 */
final class TvUpdater {
    /** Kept only so that backups made by older versions drop this setting when restored. */
    static final String PREF_UPDATE_REPO = "tv_update_repo";
    static final String REPO = "sultanmatar09-ui/SaraHome";
    private static final String EDITION = "-tv";

    private TvUpdater() {
    }

    static void checkNow(final Activity activity, final SharedPreferences prefs) {
        HomeActivity.ensureVersion(activity);
        final String current = HomeActivity.VERSION_NAME;
        final Handler main = new Handler(Looper.getMainLooper());
        Toast.makeText(activity, "جاري فحص التحديثات من GitHub...", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            try {
                URL url = new URL("https://api.github.com/repos/" + REPO + "/releases?per_page=30");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "SaraHome/" + current);

                int code = conn.getResponseCode();
                if (code != 200) {
                    conn.disconnect();
                    main.post(() -> Toast.makeText(activity, "تعذر الاتصال بـ GitHub (رمز " + code + ")", Toast.LENGTH_SHORT).show());
                    return;
                }

                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                } finally {
                    conn.disconnect();
                }

                // Newest first, as GitHub lists them; drafts, pre-releases and other editions are skipped.
                JSONObject release = null;
                JSONArray all = new JSONArray(sb.toString());
                for (int i = 0; i < all.length(); i++) {
                    JSONObject r = all.optJSONObject(i);
                    if (r == null || r.optBoolean("draft") || r.optBoolean("prerelease")) continue;
                    if (r.optString("tag_name", "").toLowerCase(Locale.ROOT).contains(EDITION)) {
                        release = r;
                        break;
                    }
                }
                if (release == null) {
                    main.post(() -> Toast.makeText(activity,
                            "لا توجد إصدارات منشورة لنسخة السيارة بعد (الإصدار الحالي: " + current + ")",
                            Toast.LENGTH_LONG).show());
                    return;
                }

                final String tag = release.optString("tag_name", "").replaceFirst("^[vV]", "");
                final String htmlUrl = release.optString("html_url", "https://github.com/" + REPO + "/releases");
                final String notes = release.optString("body", "");
                String apkUrl = htmlUrl;
                String digest = "";
                JSONArray assets = release.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a != null && a.optString("name", "").toLowerCase(Locale.ROOT).endsWith(".apk")) {
                            apkUrl = a.optString("browser_download_url", htmlUrl);
                            digest = a.optString("digest", "");
                            break;
                        }
                    }
                }
                final String downloadUrl = apkUrl;
                final String fingerprint = digest;
                final boolean newer = isNewerVersion(tag, current);

                main.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (!newer) {
                        Toast.makeText(activity, "سارة هوم محدّثة لآخر إصدار (" + current + ") ✓", Toast.LENGTH_LONG).show();
                        return;
                    }
                    String msg = "يتوفر إصدار جديد: v" + tag + "\nالإصدار الحالي: v" + current;
                    if (!fingerprint.isEmpty()) {
                        msg += "\n\nبصمة الملف: " + fingerprint;
                    }
                    if (!notes.isEmpty()) {
                        msg += "\n\n" + (notes.length() > 260 ? notes.substring(0, 260) + "…" : notes);
                    }
                    new AlertDialog.Builder(activity)
                            .setTitle("تحديث جديد لـ سارة هوم")
                            .setMessage(msg)
                            .setPositiveButton("تحميل التحديث", (d, w) -> {
                                try {
                                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)));
                                } catch (Exception e) {
                                    Toast.makeText(activity, "تعذر فتح رابط التحميل", Toast.LENGTH_SHORT).show();
                                }
                            })
                            .setNegativeButton("لاحقاً", null)
                            .show();
                });
            } catch (Exception e) {
                main.post(() -> Toast.makeText(activity, "تعذر فحص التحديثات حالياً", Toast.LENGTH_SHORT).show());
            }
        }, "TvUpdater").start();
    }

    private static boolean isNewerVersion(String remote, String local) {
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
