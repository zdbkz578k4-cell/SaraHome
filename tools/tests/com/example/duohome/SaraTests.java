package com.example.duohome;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * 4.14.1-tv: checks of the home's own calculations, run on the build machine by build-apk.sh after compiling (plain
 * Java against android.jar's stubs: only code that needs no device). A failure stops the build.
 * <p>
 * The prayer times are checked against the owner's TV photo (Jeddah, Monday 7 December 2026, Umm al-Qura):
 * الفجر ٥:٢٧ · الظهر ١٢:١٤ · العصر ٣:١٩ · المغرب ٥:٤٠ · العشاء ٧:١٠.
 */
public final class SaraTests {
    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Riyadh"));
        prayerTimesJeddah();
        prayerTimesOrderEverywhere();
        ishaInRamadan();
        arabicNames();
        leaguesAndSources();
        upcomingOrder();
        crestAddresses();
        stationNames();
        ramCleaner();
        softTimings();
        motion416();
        dailyWallpaper();
        digits();
        System.out.println("SaraTests: " + passed + " passed, " + failures.size() + " failed");
        for (String f : failures) System.out.println("  FAIL " + f);
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    // ---------------------------------------------------------------- prayer times

    private static final TimeZone RIYADH = TimeZone.getTimeZone("Asia/Riyadh");

    private static long noonOf(int year, int month, int day) {
        Calendar c = Calendar.getInstance(RIYADH);
        c.clear();
        c.set(year, month - 1, day, 12, 0, 0);
        return c.getTimeInMillis();
    }

    private static int minutesOfDay(long t) {
        Calendar c = Calendar.getInstance(RIYADH);
        c.setTimeInMillis(t);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    private static void prayerTimesJeddah() {
        long[] t = PrayerTimes.forDay(noonOf(2026, 12, 7), 21.4858, 39.1925, RIYADH, "umm_al_qura", false, false);
        int[][] want = {{PrayerTimes.FAJR, 5 * 60 + 27}, {PrayerTimes.DHUHR, 12 * 60 + 14}, {PrayerTimes.ASR, 15 * 60 + 19},
                {PrayerTimes.MAGHRIB, 17 * 60 + 40}, {PrayerTimes.ISHA, 19 * 60 + 10}};
        String[] names = {"fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"};
        for (int[] w : want) {
            int got = minutesOfDay(t[w[0]]);
            // the TV may use its own location fix rather than the city's centre: two minutes either way
            check("Jeddah " + names[w[0]] + " " + hm(got) + " ~ " + hm(w[1]), Math.abs(got - w[1]) <= 2);
        }
        check("Umm al-Qura: isha is maghrib + 90 min",
                minutesOfDay(t[PrayerTimes.ISHA]) - minutesOfDay(t[PrayerTimes.MAGHRIB]) == 90);
    }

    private static void prayerTimesOrderEverywhere() {
        String[] methods = {"umm_al_qura", "egypt", "mwl", "karachi", "isna"};
        double[][] places = {{21.4858, 39.1925}, {24.7136, 46.6753}, {30.0444, 31.2357}, {26.4207, 50.0888}};
        int[][] days = {{2026, 1, 15}, {2026, 6, 21}, {2026, 12, 7}};
        for (String m : methods) {
            for (double[] p : places) {
                for (int[] d : days) {
                    long[] t = PrayerTimes.forDay(noonOf(d[0], d[1], d[2]), p[0], p[1], RIYADH, m, false, false);
                    boolean ordered = t.length == 6;
                    for (int i = 1; ordered && i < 6; i++) ordered = t[i] > t[i - 1];
                    check("times in order: " + m + " " + p[0] + "," + p[1] + " " + d[0] + "-" + d[1] + "-" + d[2], ordered);
                }
            }
        }
        long[] std = PrayerTimes.forDay(noonOf(2026, 12, 7), 21.4858, 39.1925, RIYADH, "mwl", false, false);
        long[] han = PrayerTimes.forDay(noonOf(2026, 12, 7), 21.4858, 39.1925, RIYADH, "mwl", true, false);
        check("Hanafi asr is later than the standard one", han[PrayerTimes.ASR] > std[PrayerTimes.ASR]);
    }

    private static void ishaInRamadan() {
        long[] t = PrayerTimes.forDay(noonOf(2026, 12, 7), 21.4858, 39.1925, RIYADH, "umm_al_qura", false, true);
        check("Umm al-Qura in Ramadan: isha is maghrib + 120 min",
                minutesOfDay(t[PrayerTimes.ISHA]) - minutesOfDay(t[PrayerTimes.MAGHRIB]) == 120);
    }

    private static String hm(int minutes) {
        return String.format("%d:%02d", minutes / 60, minutes % 60);
    }

    // ---------------------------------------------------------------- matches

    private static boolean arabicOnly(String s) {
        boolean any = false;
        for (char c : s.toCharArray()) {
            if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z') return false;
            if (c >= 0x0600 && c <= 0x06FF) any = true;
        }
        return any;
    }

    private static void arabicNames() {
        String[][] known = {{"Bayern Munich", "بايرن ميونخ"}, {"Paris Saint-Germain", "باريس سان جيرمان"},
                {"Borussia Dortmund", "بوروسيا دورتموند"}, {"Juventus", "يوفنتوس"}, {"Lens", "لانس"}};
        for (String[] k : known) check("arabic(" + k[0] + ") = " + k[1] + " (got " + Matches.arabic(k[0]) + ")",
                k[1].equals(Matches.arabic(k[0])));
        for (String unknown : new String[]{"Zorya Luhansk", "FC Heidenheim 1846", "Real Oviedo", "Stade Lavallois"}) {
            String got = Matches.arabic(unknown);
            check("an unknown club is written in Arabic letters: " + unknown + " -> " + got, arabicOnly(got));
        }
        check("an Arabic name stays as it is", "الهلال".equals(Matches.arabic("الهلال")));
    }

    private static void leaguesAndSources() {
        for (String slug : Matches.TEAM_SOURCES) check("team source is a followed league: " + slug, Matches.followed(slug));
        for (String slug : new String[]{"ger.1", "fra.1", "uefa.europa"}) check("league added: " + slug, Matches.followed(slug));
        check("Bundesliga and Ligue 1 clubs also play in Europe", Matches.european("ger.1") && Matches.european("fra.1"));
        Prefs p = new Prefs();
        p.strings.put(Matches.PREF_LEAGUES, "ksa.1,not.a.league,eng.1");
        Set<String> got = Matches.leagues(p);
        check("an unknown league in the saved choice is dropped", got.size() == 2 && got.contains("ksa.1") && got.contains("eng.1"));
        p.strings.put(Matches.PREF_TEAMS, "1|A|ksa.1;2|B|eng.1;bad;3|C|ger.1");
        check("three followed clubs are read back (a broken entry skipped)", Matches.teams(p).size() == 3);
        Set<String> fetch = Matches.toFetch(p);
        check("a Saudi club brings the AFC Champions League", fetch.contains("afc.champions"));
        check("a German club brings its league and the UEFA Champions League", fetch.contains("ger.1") && fetch.contains("uefa.champions"));
    }

    private static void upcomingOrder() {
        Prefs p = new Prefs();
        p.strings.put(Matches.PREF_LEAGUES, "eng.1");
        p.strings.put(Matches.PREF_TEAMS, "10|Fav|ksa.1");
        long now = noonOf(2026, 12, 7);
        List<Matches.Match> all = new ArrayList<>();
        all.add(new Matches.Match("a", "eng.1", now + 3 * 3600_000L, "Arsenal", "1", "Chelsea", "2", false, ""));
        all.add(new Matches.Match("b", "ksa.1", now + 4 * 3600_000L, "Fav", "10", "Other", "11", false, ""));
        all.add(new Matches.Match("c", "esp.1", now + 2 * 3600_000L, "Real Madrid", "3", "Getafe", "4", false, ""));
        all.add(new Matches.Match("d", "eng.1", now - 30 * 60_000L, "Liverpool", "5", "Everton", "6", true, "30'"));
        all.add(new Matches.Match("e", "eng.1", now + 30 * 3600_000L, "Spurs", "7", "Fulham", "8", false, ""));
        List<Matches.Match> got = Matches.upcoming(p, all, now, 10);
        StringBuilder ids = new StringBuilder();
        for (Matches.Match m : got) ids.append(m.id);
        check("live first, then the favourite club, then the chosen league; no unchosen league, nothing after today ("
                + ids + ")", "dba".contentEquals(ids));
        check("the limit is kept", Matches.upcoming(p, all, now, 1).size() == 1);
    }

    private static void crestAddresses() {
        String logo = "https://a.espncdn.com/i/teamlogos/soccer/500/132.png";
        check("an ESPN crest is asked at 128 px",
                Matches.smallLogo(logo).equals("https://a.espncdn.com/combiner/i?img=/i/teamlogos/soccer/500/132.png&w=128&h=128"));
        check("another address is left as it is", Matches.smallLogo("https://x.example/c.png").equals("https://x.example/c.png"));
    }

    private static void stationNames() {
        check("«إذاعة الشيخ ماهر المعيقلي» -> «ماهر المعيقلي»",
                "ماهر المعيقلي".equals(StageB.stationShortName("إذاعة الشيخ ماهر المعيقلي")));
        check("«إذاعة القرآن الكريم — تلاوات متنوعة» -> «القرآن الكريم»",
                "القرآن الكريم".equals(StageB.stationShortName("إذاعة القرآن الكريم — تلاوات متنوعة")));
        check("an empty title stays empty", "".equals(StageB.stationShortName(null)));
    }

    // ---------------------------------------------------------------- harness

    // ---------------------------------------------------------------- 4.15.0-tv: memory clean

    private static void ramCleaner() {
        String self = "com.example.duohome.tv";
        check("clean skips Sara Home", !RamCleaner.shouldClean(self, self, null));
        check("clean skips the keyboard", !RamCleaner.shouldClean("com.google.android.inputmethod.latin", self,
                "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"));
        check("clean takes Netflix", RamCleaner.shouldClean("com.netflix.ninja", self, "a.b/.Ime"));
        check("clean skips an empty name", !RamCleaner.shouldClean("", self, null));
        String freed = RamCleaner.summary(900, 1400, 2048, 7);
        check("summary shows the freed MB: " + freed, freed.contains("500 MB") && freed.contains("1400 / 2048"));
        String clear = RamCleaner.summary(1400, 1403, 2048, 7);
        check("summary under 10 MB says already clear: " + clear, clear.contains("نظيفة") && !clear.contains("تحرّر"));
        check("badge in GB: " + RamCleaner.badge(2471), RamCleaner.badge(2471).contains("2.4 GB"));
        check("badge in MB under a GB: " + RamCleaner.badge(780), RamCleaner.badge(780).contains("780 MB"));
    }

    private static void softTimings() {
        check("focus in takes 180 ms", Soft.duration(true, false) == 180L);
        check("focus out is quicker (130 ms)", Soft.duration(false, false) == 130L);
        check("animations off: no motion", Soft.duration(true, true) == 0L && Soft.duration(false, true) == 0L);
    }

    private static void motion416() {
        float peak = 0f;
        for (int i = 0; i <= 200; i++) peak = Math.max(peak, Soft.springAt(i / 200f));
        check("spring passes its size a little (5-15 % of the way)", peak > 1.05f && peak < 1.15f);
        check("spring starts at 0 and rests at 1", Soft.springAt(0f) == 0f && Soft.springAt(1f) == 1f
                && Math.abs(Soft.springAt(0.99f) - 1f) < 0.002f);
        check("corners round from 14 to 24", Math.abs(14f * Soft.MORPH - 24f) < 0.001f);
        check("the light starts and ends off the tile (left to right)", Soft.sweepAt(0f, false) <= -0.6f + 1e-4f
                && Soft.sweepAt(1f, false) >= 1f);
        check("the light starts and ends off the tile (right to left)", Soft.sweepAt(0f, true) >= 1f - 1e-4f
                && Soft.sweepAt(1f, true) + 0.6f <= 1e-4f);
    }

    private static void dailyWallpaper() {
        java.util.TimeZone riyadh = java.util.TimeZone.getTimeZone("Asia/Riyadh");
        long noon = 1796108400000L; // 2026-12-01 10:00 Riyadh
        long day = TvBackdrops.dailyDay(noon, noon - 7 * 3600000L, riyadh);
        check("before Fajr the day's wallpaper is still yesterday's",
                TvBackdrops.dailyDay(noon - 8 * 3600000L, noon - 7 * 3600000L, riyadh) == day - 1);
        check("from Fajr on it is today's", TvBackdrops.dailyDay(noon - 7 * 3600000L, noon - 7 * 3600000L, riyadh) == day);
        int n = 14;
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        boolean neighboursDiffer = true;
        for (long d = 0; d < n; d++) {
            seen.add(TvBackdrops.dailyIndex(d, n));
            if (TvBackdrops.dailyIndex(d, n) == TvBackdrops.dailyIndex(d + 1, n)) neighboursDiffer = false;
        }
        check("every wallpaper comes once in " + n + " days", seen.size() == n);
        check("two days running never share a wallpaper", neighboursDiffer);
        check("a day before 1970 still gives a wallpaper", TvBackdrops.dailyIndex(-3, n) >= 0);
    }

    private static void digits() {
        check("Eastern digits become 0-9", "12:30 م".equals(ArabicText.arabicDigits("١٢:٣٠ م")));
        check("Persian digits and the Arabic percent too", "45%".equals(ArabicText.arabicDigits("۴۵٪")));
        check("0-9 stay 0-9", "Riyadh 24°".equals(ArabicText.arabicDigits("Riyadh 24°")));
        check("Arabic lines keep 0-9 (Lang)", "بعد 5 دقائق".equals(Lang.t("بعد ٥ دقائق")));
        check("a temperature is one LTR run, the minus and ° kept with it",
                (ArabicText.LRI + "-2°" + ArabicText.PDI).equals(ArabicText.deg(-2)));
        check("a percentage is one LTR run with %", (ArabicText.LRI + "71%" + ArabicText.PDI).equals(ArabicText.pct(71)));
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else failures.add(what);
    }

    /** SharedPreferences in memory (reading only what the checks need). */
    static final class Prefs implements SharedPreferences {
        final Map<String, String> strings = new HashMap<>();

        @Override public Map<String, ?> getAll() { return strings; }
        @Override public String getString(String k, String d) { return strings.containsKey(k) ? strings.get(k) : d; }
        @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { return d; }
        @Override public long getLong(String k, long d) { return d; }
        @Override public float getFloat(String k, float d) { return d; }
        @Override public boolean getBoolean(String k, boolean d) { return d; }
        @Override public boolean contains(String k) { return strings.containsKey(k); }
        @Override public Editor edit() { throw new UnsupportedOperationException("the checks only read"); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    }
}
