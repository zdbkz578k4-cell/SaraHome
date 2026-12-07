package com.example.duohome;

import android.content.SharedPreferences;
import android.text.TextUtils;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * 4.9.0-car: the greeting. The first time the home shows in a day (the car started), Sara says good morning (or good
 * evening) by name, with the weather, the favourite team's match if it is played today, and the car's care when it is
 * near; the same words stay on a card with the favourite station one touch away. Once a day; off in the settings.
 */
final class Greeting {
    static final String PREF_ON = "greet_on";
    static final String PREF_NAME = "greet_name";
    private static final String PREF_DAY = "greet_day";

    private Greeting() {
    }

    static void maybe(CarHome tv) {
        SharedPreferences p = tv.home.prefs;
        if (!p.getBoolean(PREF_ON, true)) return;
        if (Maintenance.dayKey(System.currentTimeMillis()).equals(p.getString(PREF_DAY, ""))) return;
        // A moment for the screen to settle and the voice to wake.
        tv.view.removeCallbacks(tv.greetLater);
        tv.view.postDelayed(tv.greetLater, 3000L);
    }

    static void show(CarHome tv) {
        SharedPreferences p = tv.home.prefs;
        long now = System.currentTimeMillis();
        String today = Maintenance.dayKey(now);
        if (!tv.homeShowing() || today.equals(p.getString(PREF_DAY, ""))) return;
        p.edit().putString(PREF_DAY, today).apply();

        Calendar c = Calendar.getInstance();
        int hour = c.get(Calendar.HOUR_OF_DAY);
        String name = p.getString(PREF_NAME, "").trim();
        String title = (hour >= 4 && hour < 12 ? L10n.t("صباح الخير") : L10n.t("مساء الخير"))
                + (name.isEmpty() ? "" : (L10n.isEnglish() ? ", " : " يا ") + name);

        List<String> parts = new ArrayList<>();
        Weather.Now w = Weather.cached(p);
        if (w != null) parts.add(L10n.t("الحرارة") + " " + L10n.local(String.valueOf(Math.round(w.temp))) + "° " + HomeDeck.sky(w.code));
        try {
            List<Matches.Match> up = Matches.upcoming(p, Matches.cached(p), now, 1);
            if (!up.isEmpty()) {
                Matches.Match m = up.get(0);
                if (Maintenance.dayKey(m.time).equals(today)) {
                    String when = new SimpleDateFormat("h:mm", L10n.locale()).format(new Date(m.time));
                    parts.add(team(m.home) + " " + L10n.t("ضد") + " " + team(m.away) + " " + L10n.t("اليوم") + " " + L10n.local(when));
                }
            }
        } catch (Exception ignored) {
        }
        try {
            Maintenance.Item it = Maintenance.urgent(p, now);
            if (it != null) parts.add(L10n.t(it.name) + " " + MaintenancePage.left(p, it, now));
        } catch (Exception ignored) {
        }
        String body = parts.isEmpty() ? L10n.t("طريقك سالم") : TextUtils.join("  ·  ", parts);

        final RadioStations.Station fav = tv.quran.fmStation();
        String primary = fav != null ? "▶ " + fav.name : L10n.t("الإذاعات");
        Runnable onPrimary = fav != null ? () -> tv.quran.selectFm(fav.id, true) : () -> RadioPage.open(tv);
        tv.drive.showBanner(title, body, null, null, primary, () -> {
            tv.newsVoice.stop();
            onPrimary.run();
        }, L10n.t("إسكات"), tv.newsVoice::stop);

        if (tv.newsVoice.available() && !tv.quran.isPlayingOrBuffering()) {
            List<String> say = new ArrayList<>();
            say.add(title);
            say.addAll(parts);
            tv.newsVoice.read(say, new NewsVoice.Listener() {
                @Override public void onItem(int index) { }
                @Override public void onDone() { }
            });
        }
    }

    private static String team(String name) {
        return L10n.isEnglish() ? name : Matches.arabic(name);
    }
}
