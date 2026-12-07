package com.example.duohome;

import android.content.Intent;
import android.speech.RecognizerIntent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 4.9.1-car: «الأوامر الصوتية». The microphone at the top of the home asks Android's speech recognition (Arabic,
 * Saudi) for one sentence and does what it says: open the maps (or drive to one of «وجهاتي» by its name), play a
 * radio station by its name, the radio, the news, the weather, where the car is, the night or day look, the phone,
 * pause, or open an app by its name. It needs a speech service on the box (Google's); without one it says so.
 */
final class Voice {
    static final int REQ = 4201;
    private final CarHome tv;

    Voice(CarHome tv) {
        this.tv = tv;
    }

    void listen() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, L10n.isEnglish() ? "en-US" : "ar-SA");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, L10n.t("أسمعك…"));
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        try {
            tv.home.startActivityForResult(i, REQ);
        } catch (Exception e) {
            L10n.toast(tv.home, L10n.t("لا توجد خدمة تعرّف على الكلام في العلبة (ثبّت تطبيق Google)"), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** From HomeActivity.onActivityResult. */
    boolean result(int request, int code, Intent data) {
        if (request != REQ) return false;
        if (code != android.app.Activity.RESULT_OK || data == null) return true;
        ArrayList<String> heard = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (heard == null || heard.isEmpty()) return true;
        for (String h : heard) {
            if (act(h)) return true;
        }
        L10n.toast(tv.home, L10n.t("لم أفهم:") + " «" + heard.get(0) + "»", android.widget.Toast.LENGTH_LONG).show();
        return true;
    }

    private static String norm(String s) {
        String t = s.toLowerCase(Locale.ROOT).trim();
        // The forms of alef and yaa and taa marbuta are one letter for matching; the tashkeel goes.
        t = t.replaceAll("[ً-ْٰ]", "").replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
                .replace('ى', 'ي').replace('ة', 'ه');
        return t;
    }

    private static boolean has(String t, String... words) {
        for (String w : words) if (t.contains(norm(w))) return true;
        return false;
    }

    /** Does what the sentence asks; false when nothing in it is understood. */
    boolean act(String said) {
        String t = norm(said);
        // A destination by its name: «خذني للبيت»، «افتح الخرائط إلى العمل».
        for (DriveScreen.Destination d : DriveScreen.destinations(tv.home.prefs)) {
            if (t.contains(norm(d.name)) && has(t, "خذني", "وديني", "روح", "الخرائط", "خريطة", "طريق", "اذهب", "إلى", "على")) {
                tv.drive.navigateTo(d.lat, d.lng, d.name);
                return true;
            }
        }
        if (has(t, "سيارتي", "وين السياره", "اين السياره", "مكان السياره", "where is my car")) {
            ParkingPage.open(tv);
            return true;
        }
        if (has(t, "محطه وقود", "بنزين", "محطة", "gas station")) {
            tv.drive.nearby(L10n.t("محطة وقود"));
            return true;
        }
        if (has(t, "الخرائط", "خريطه", "الخريطه", "قوقل ماب", "maps", "navigate")) {
            tv.drive.openMaps();
            return true;
        }
        // A station by its name: «شغّل إذاعة الرياض».
        for (RadioStations.Station s : RadioStations.ALL) {
            if ((t.contains(norm(s.name)) || (s.shortName != null && s.shortName.length() > 2 && t.contains(norm(s.shortName))))
                    && !has(t, "سوره")) {
                tv.quran.selectFm(s.id, true);
                L10n.toast(tv.home, "▶ " + s.name, android.widget.Toast.LENGTH_SHORT).show();
                return true;
            }
        }
        if (has(t, "سوره ")) {
            for (int i = 0; i < QuranPlayer.SURAHS.length; i++) {
                if (t.contains(norm(QuranPlayer.SURAHS[i]))) {
                    tv.quran.selectSurah(i + 1, true);
                    return true;
                }
            }
        }
        if (has(t, "الاذاعه", "اذاعه", "راديو", "radio")) {
            RadioPage.open(tv);
            return true;
        }
        if (has(t, "الاخبار", "اخبار", "news")) {
            tv.speakNews();
            return true;
        }
        if (has(t, "الحراره", "الطقس", "الجو", "weather", "temperature")) {
            WeatherPage.open(tv);
            Weather.Now w = Weather.cached(tv.home.prefs);
            if (w != null && tv.newsVoice.available()) {
                List<String> say = new ArrayList<>();
                say.add(L10n.t("الحرارة") + " " + Math.round(w.temp) + " " + L10n.t("درجة") + "، " + HomeDeck.sky(w.code));
                tv.newsVoice.read(say, new NewsVoice.Listener() {
                    @Override public void onItem(int index) { }
                    @Override public void onDone() { }
                });
            }
            return true;
        }
        if (has(t, "الليلي", "ليلي", "النهاري", "نهاري", "night", "day mode")) {
            tv.toggleDayNight();
            return true;
        }
        if (has(t, "اتصل", "الهاتف", "الجوال", "call", "phone")) {
            tv.drive.openPhone();
            return true;
        }
        if (has(t, "وقف", "اوقف", "ايقاف", "اسكت", "pause", "stop")) {
            if (tv.quran.isPlayingOrBuffering()) tv.quran.pause();
            tv.newsVoice.stop();
            return true;
        }
        if (has(t, "شغل", "play") && !tv.quran.isPlayingOrBuffering()) {
            tv.quran.togglePlayPause();
            return true;
        }
        if (has(t, "التذكيرات", "ذكرني", "تذكير")) {
            tv.reminders.open();
            return true;
        }
        // «افتح يوتيوب»: an app by its name.
        if (has(t, "افتح", "شغل", "open")) {
            for (HomeActivity.AppEntry a : tv.home.tvApps()) {
                String n = norm(a.label);
                if (n.length() >= 3 && t.contains(n)) {
                    tv.home.launch(a, null);
                    return true;
                }
            }
        }
        if (has(t, "التطبيقات", "apps")) {
            tv.openAllApps();
            return true;
        }
        return false;
    }
}
