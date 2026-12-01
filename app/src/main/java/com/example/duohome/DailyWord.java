package com.example.duohome;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/**
 * 4.11.0-tv: «حديث اليوم» — a hadith of the day and a line of classical Arabic poetry, shown in turn on the home's card.
 *
 * <p>The hadith comes from HadeethEnc.com (the encyclopedia of authentic hadiths, a public API without a key): a root
 * category and an entry are picked by the day, short ones are preferred, and the result is kept for the day. Offline,
 * or if the service answers otherwise than expected, a short list of well-known authentic hadiths is used.
 *
 * <p>The poetry is kept here: famous lines from pre-Islamic to Abbasid and Andalusian poets (all centuries in the public
 * domain), each with the poet and the year of death (Hijri / Gregorian; «نحو» where the sources give an estimate).
 */
final class DailyWord {

    static final class Item {
        final String text;
        final String second;   // the second hemistich of a verse; null for a hadith
        final String source;   // «صحيح البخاري ...» or «المتنبي · تُوفي ...»

        Item(String text, String second, String source) {
            this.text = text;
            this.second = second;
            this.source = source;
        }

        boolean verse() {
            return second != null;
        }
    }

    /** {first hemistich, second hemistich, poet, death}. */
    static final String[][] VERSES = {
            {"الخيلُ والليلُ والبيداءُ تعرفني", "والسيفُ والرمحُ والقرطاسُ والقلمُ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"على قدرِ أهلِ العزمِ تأتي العزائمُ", "وتأتي على قدرِ الكرامِ المكارمُ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"دعِ الأيامَ تفعلُ ما تشاءُ", "وطِبْ نفسًا إذا حكمَ القضاءُ", "الإمام الشافعي", "204 هـ / 820 م"},
            {"ومهما تكنْ عند امرئٍ من خليقةٍ", "وإنْ خالَها تخفى على الناسِ تُعلَمِ", "زهير بن أبي سُلمى", "نحو 13 ق.هـ / 609 م"},
            {"السيفُ أصدقُ إنباءً من الكتبِ", "في حدِّهِ الحدُّ بين الجِدِّ واللعبِ", "أبو تمّام", "231 هـ / 846 م"},
            {"سيذكرني قومي إذا جدَّ جدُّهم", "وفي الليلةِ الظلماءِ يُفتقَدُ البدرُ", "أبو فراس الحمداني", "357 هـ / 968 م"},
            {"وإني وإنْ كنتُ الأخيرَ زمانُهُ", "لآتٍ بما لم تستطعْهُ الأوائلُ", "أبو العلاء المعري", "449 هـ / 1057 م"},
            {"ستُبدي لكَ الأيامُ ما كنتَ جاهلًا", "ويأتيكَ بالأخبارِ مَن لم تزوِّدِ", "طَرَفة بن العبد", "نحو 60 ق.هـ / 564 م"},
            {"ما كلُّ ما يتمنّى المرءُ يدركُهُ", "تجري الرياحُ بما لا تشتهي السفنُ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"نعيبُ زمانَنا والعيبُ فينا", "وما لزمانِنا عيبٌ سوانا", "الإمام الشافعي", "204 هـ / 820 م"},
            {"ألا كلُّ شيءٍ ما خلا اللهَ باطلُ", "وكلُّ نعيمٍ لا محالةَ زائلُ", "لبيد بن ربيعة", "41 هـ / 661 م"},
            {"أتاكَ الربيعُ الطلقُ يختالُ ضاحكًا", "من الحُسنِ حتى كادَ أن يتكلّما", "البحتري", "284 هـ / 897 م"},
            {"إذا غامرتَ في شرفٍ مرومِ", "فلا تقنعْ بما دونَ النجومِ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"ولربَّ نازلةٍ يضيقُ لها الفتى", "ذرعًا وعند اللهِ منها المخرجُ", "الإمام الشافعي", "204 هـ / 820 م"},
            {"وظلمُ ذوي القربى أشدُّ مضاضةً", "على المرءِ من وقعِ الحسامِ المهنّدِ", "طَرَفة بن العبد", "نحو 60 ق.هـ / 564 م"},
            {"أعزُّ مكانٍ في الدُّنى سرجُ سابحٍ", "وخيرُ جليسٍ في الزمانِ كتابُ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"قِفا نبكِ من ذكرى حبيبٍ ومنزلِ", "بسِقطِ اللِّوى بين الدَّخولِ فحوملِ", "امرؤ القيس", "نحو 80 ق.هـ / 545 م"},
            {"تغرّبْ عن الأوطانِ في طلبِ العُلا", "وسافرْ ففي الأسفارِ خمسُ فوائدِ", "الإمام الشافعي", "204 هـ / 820 م"},
            {"إذا أنتَ أكرمتَ الكريمَ ملكتَهُ", "وإنْ أنتَ أكرمتَ اللئيمَ تمرّدا", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"أراكَ عصيَّ الدمعِ شيمتُكَ الصبرُ", "أما للهوى نهيٌ عليكَ ولا أمرُ", "أبو فراس الحمداني", "357 هـ / 968 م"},
            {"لسانُ الفتى نصفٌ ونصفٌ فؤادُهُ", "فلم يبقَ إلا صورةُ اللحمِ والدمِ", "زهير بن أبي سُلمى", "نحو 13 ق.هـ / 609 م"},
            {"أضحى التنائي بديلًا من تدانينا", "ونابَ عن طيبِ لُقيانا تجافينا", "ابن زيدون", "463 هـ / 1071 م"},
            {"وإذا كانتِ النفوسُ كبارًا", "تعبتْ في مرادِها الأجسامُ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"ألا ليتَ الشبابَ يعودُ يومًا", "فأُخبرَهُ بما فعلَ المشيبُ", "أبو العتاهية", "211 هـ / 826 م"},
            {"شكوتُ إلى وكيعٍ سوءَ حفظي", "فأرشدني إلى تركِ المعاصي", "الإمام الشافعي", "204 هـ / 820 م"},
            {"لا يسلمُ الشرفُ الرفيعُ من الأذى", "حتى يُراقَ على جوانبِهِ الدمُ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"سئمتُ تكاليفَ الحياةِ ومَن يعشْ", "ثمانينَ حولًا لا أبا لكَ يسأمِ", "زهير بن أبي سُلمى", "نحو 13 ق.هـ / 609 م"},
            {"خفِّفِ الوطءَ ما أظنُّ أديمَ الـ", "ـأرضِ إلا من هذه الأجسادِ", "أبو العلاء المعري", "449 هـ / 1057 م"},
            {"يا قومُ أذني لبعضِ الحيِّ عاشقةٌ", "والأذنُ تعشقُ قبلَ العينِ أحيانا", "بشّار بن بُرد", "167 هـ / 784 م"},
            {"إذا رأيتَ نيوبَ الليثِ بارزةً", "فلا تظنّنَّ أنّ الليثَ يبتسمُ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
            {"بانتْ سعادُ فقلبي اليومَ متبولُ", "متيّمٌ إثرَها لم يُفدَ مكبولُ", "كعب بن زهير", "نحو 26 هـ / 646 م"},
            {"ومن نكدِ الدنيا على الحرِّ أن يرى", "عدوًّا له ما من صداقتِهِ بُدُّ", "أبو الطيب المتنبي", "354 هـ / 965 م"},
    };

    /** Offline: well-known authentic hadiths, short enough for the card. */
    private static final String[][] HADITHS = {
            {"إنما الأعمالُ بالنيات، وإنما لكلِّ امرئٍ ما نوى", "متفق عليه"},
            {"لا يؤمنُ أحدُكم حتى يحبَّ لأخيه ما يحبُّ لنفسه", "متفق عليه"},
            {"من كان يؤمنُ باللهِ واليومِ الآخرِ فليقلْ خيرًا أو ليصمتْ", "متفق عليه"},
            {"المسلمُ من سلِمَ المسلمون من لسانه ويده", "متفق عليه"},
            {"خيرُكم من تعلّمَ القرآنَ وعلّمه", "رواه البخاري"},
            {"الدِّينُ النصيحة", "رواه مسلم"},
            {"من حُسنِ إسلامِ المرءِ تركُه ما لا يعنيه", "رواه الترمذي"},
            {"تبسُّمُك في وجهِ أخيك لك صدقة", "رواه الترمذي"},
            {"الكلمةُ الطيبةُ صدقة", "متفق عليه"},
            {"لا تغضبْ", "رواه البخاري"},
    };

    static final String PREF_DAY = "dw_hadith_day";
    static final String PREF_TEXT = "dw_hadith_text";
    static final String PREF_SRC = "dw_hadith_src";
    /** 4.11.4-tv: «اجعله أقصر» — a hadith of one or two lines on the card. */
    static final int MAX_CHARS = 90;
    private static final String API = "https://hadeethenc.com/api/v1/";

    private DailyWord() {
    }

    /** Days since 1970 in local time: the key of «today». */
    static int today() {
        Calendar c = Calendar.getInstance();
        long local = c.getTimeInMillis() + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET);
        return (int) (local / 86_400_000L);
    }

    static Item verse(int day) {
        String[] v = VERSES[Math.floorMod(day, VERSES.length)];
        return new Item(v[0], v[1], v[2] + " · " + Lang.t("تُوفي") + " " + v[3]);
    }

    /**
     * 4.11.1-tv: «عن أبي سعيد الخدري رضي الله عنه أن رسول الله ﷺ قال: «لا ضرر ولا ضرار…»» shows the Prophet's words
     * alone, and «عن أبي سعيد الخدري» goes before the source line — the whole report did not fit the card.
     */
    static Item split(String full, String source) {
        String text = full.trim();
        String narrator = "";
        int open = text.indexOf('«');
        int close = text.lastIndexOf('»');
        if (open > 0 && close > open + 4) {
            String before = text.substring(0, open);
            text = "«" + text.substring(open + 1, close).trim() + "»";
            if (before.startsWith("عن ")) {
                int cut = before.indexOf(" رضي الله");
                if (cut < 0) cut = before.indexOf(" أن ");
                if (cut < 0) cut = before.indexOf(" قال");
                if (cut > 3 && cut < 60) narrator = before.substring(0, cut).trim();
            }
        }
        String src = narrator.isEmpty() ? source : narrator + (source.isEmpty() ? "" : " · " + source);
        return new Item(text, null, src);
    }

    /** The hadith kept for today, or an offline one. */
    static Item hadith(SharedPreferences prefs, int day) {
        if (prefs.getInt(PREF_DAY, -1) == day) {
            String text = prefs.getString(PREF_TEXT, "");
            if (!text.isEmpty()) {
                Item kept = split(text, prefs.getString(PREF_SRC, ""));
                if (kept.text.length() <= MAX_CHARS) return kept; // one kept by 4.11.x may be long
            }
        }
        String[] h = HADITHS[Math.floorMod(day, HADITHS.length)];
        return new Item(h[0], null, h[1]);
    }

    static boolean needsFetch(SharedPreferences prefs, int day) {
        return prefs.getInt(PREF_DAY, -1) != day;
    }

    /** Network, off the main thread: today's hadith from HadeethEnc; false if nothing usable came back. */
    static boolean fetch(SharedPreferences prefs, int day) {
        try {
            JSONArray roots = new JSONArray(Net.getText(API + "categories/roots/?language=ar", 200_000));
            if (roots.length() == 0) return false;
            for (int attempt = 0; attempt < 3; attempt++) {
                JSONObject root = roots.getJSONObject(Math.floorMod(day + attempt * 7, roots.length()));
                String cat = root.optString("id");
                JSONObject list = new JSONObject(Net.getText(API + "hadeeths/list/?language=ar&category_id=" + cat
                        + "&page=1&per_page=100", 600_000));
                JSONArray data = list.optJSONArray("data");
                if (data == null || data.length() == 0) continue;
                for (int k = 0; k < Math.min(6, data.length()); k++) {
                    String id = data.getJSONObject(Math.floorMod(day * 13 + k, data.length())).optString("id");
                    JSONObject one = new JSONObject(Net.getText(API + "hadeeths/one/?language=ar&id=" + id, 300_000));
                    String text = clean(one.optString("hadeeth", one.optString("hadith", "")));
                    if (text.isEmpty() || split(text, "").text.length() > MAX_CHARS) continue;
                    String src = one.optString("attribution", "").trim();
                    String grade = one.optString("grade", "").trim();
                    if (!grade.isEmpty() && !src.contains(grade)) src = src.isEmpty() ? grade : src + " · " + grade;
                    prefs.edit().putInt(PREF_DAY, day).putString(PREF_TEXT, text).putString(PREF_SRC, src).apply();
                    return true;
                }
            }
        } catch (Exception e) {
            Net.warn("SaraDailyWord", "hadith", e);
        }
        return false;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }
}
