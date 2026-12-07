package com.example.duohome;

import android.app.Activity;
import android.content.SharedPreferences;
import android.widget.LinearLayout;

/**
 * [agent-tv-features] The only entry points the TV features need from the shared screens, so that the hook lines in
 * HomeActivity / SettingsActivity stay one line each.
 */
final class SaraTvFeatures {
    private SaraTvFeatures() {
    }

    /** HomeActivity.onCreate: arm the adhan alarm and the daily OTA job. */
    static void onHomeCreate(Activity home) {
        SaraAdhan.schedule(home);
        TvUpdater.scheduleDaily(home);
    }

    /** HomeActivity.onResume: offer a verified update that is waiting (at most once per run). */
    static void onHomeResume(Activity home) {
        try {
            TvUpdater.onHomeResume(home);
        } catch (Throwable quiet) {
            Quiet.log("SaraTvFeatures:25", quiet);
        }
    }

    /** SettingsActivity, inside the prayer group: the adhan overlay toggles and the automatic-update toggle. */
    static void settings(final SettingsActivity s, LinearLayout group, final SharedPreferences prefs) {
        s.toggle(group, Lang.t("شاشة الأذان على التلفاز"), Lang.t("عند دخول وقت كل صلاة: شاشة كاملة باسم الصلاة، تُغلق بزر «موافق» أو «رجوع»"),
                prefs.getBoolean(SaraAdhan.PREF_ON, false), true, (b, on) -> {
                    prefs.edit().putBoolean(SaraAdhan.PREF_ON, on).apply();
                    SaraAdhan.schedule(s);
                });
        s.toggle(group, Lang.t("إيقاف الصوت مؤقتاً عند الأذان"), Lang.t("يتوقف القرآن والإذاعة (والتطبيقات التي تحترم ذلك) حتى تُغلق شاشة الأذان"),
                prefs.getBoolean(SaraAdhan.PREF_PAUSE_AUDIO, true), true,
                (b, on) -> prefs.edit().putBoolean(SaraAdhan.PREF_PAUSE_AUDIO, on).apply());
        s.toggle(group, Lang.t("التحديث التلقائي"), Lang.t("فحص يومي لإصدارات نسخة التلفاز وتنزيلها والتحقق منها، ثم السؤال قبل التثبيت"),
                prefs.getBoolean(TvUpdater.PREF_AUTO, true), true, (b, on) -> {
                    prefs.edit().putBoolean(TvUpdater.PREF_AUTO, on).apply();
                    TvUpdater.scheduleDaily(s);
                });
    }
}
