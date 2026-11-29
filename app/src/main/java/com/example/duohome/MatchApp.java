package com.example.duohome;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.widget.Toast;

/**
 * 4.8.1-tv: a Roshn League match card opens Thmanyah, the league's broadcaster in Saudi Arabia (owner's note).
 * <p>
 * Thmanyah's app (com.thmanyah.shasha, analysed from version 1.44.0) does have a match page,
 * {@code native/matchDetail?params_uuid=…}, but the match's id is Thmanyah's own UUID, available only from its
 * private, signed API, so it is not used: the card opens Thmanyah itself, as UrTV's «شاهد المباراة» does with any
 * app that is not its own player. Order: Thmanyah TV → Thmanyah mobile → Thmanyah in the store. Only Roshn
 * (ESPN's {@code ksa.1}) is routed here; every other card keeps its details page.
 */
final class MatchApp {
    static final String ROSHN = "ksa.1";
    static final String THMANYAH_TV = "com.thmanyah.shasha.tv";
    static final String THMANYAH = "com.thmanyah.shasha";
    /** «تطبيق المباريات» in the settings: "thmanyah" (default), "details" (the details page, as before 4.8.1). */
    static final String PREF = "roshn_match_app";

    private MatchApp() {
    }

    static boolean routes(android.content.SharedPreferences prefs, Matches.Match match) {
        return match != null && ROSHN.equals(match.league) && !"details".equals(prefs.getString(PREF, "thmanyah"));
    }

    /** Opens Thmanyah for a Roshn match; false when nothing could be started (the caller shows the details). */
    static boolean open(Activity a) {
        PackageManager pm = a.getPackageManager();
        for (String pkg : new String[]{THMANYAH_TV, THMANYAH}) {
            Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = pm.getLaunchIntentForPackage(pkg);
            if (i == null) continue;
            try {
                a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (RuntimeException e) {
                Net.warn("SaraMatchApp", "open " + pkg, e);
            }
        }
        // Not installed: Thmanyah's page in the store, once with a word why.
        Toast.makeText(a, Lang.t("ثمانية غير مثبّت: افتح صفحته في المتجر لتثبيته"), Toast.LENGTH_LONG).show();
        for (String uri : new String[]{"market://details?id=" + THMANYAH_TV,
                "https://play.google.com/store/apps/details?id=" + THMANYAH_TV}) {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (RuntimeException e) {
                Net.warn("SaraMatchApp", "store", e);
            }
        }
        return false;
    }
}
