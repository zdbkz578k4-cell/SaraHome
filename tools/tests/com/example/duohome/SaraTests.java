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
        fileDrop();
        design417();
        heroPick();
        ideas418();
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

    private static void fileDrop() {
        QrCode q = QrCode.of("http://192.168.1.24:8080/");
        check("an address fits a small QR code (version 2, 25 modules)", q != null && q.version == 2 && q.size == 25);
        boolean finders = true;
        for (int[] c : new int[][]{{0, 0}, {q.size - 7, 0}, {0, q.size - 7}}) {
            for (int dy = 0; dy < 7; dy++) {
                for (int dx = 0; dx < 7; dx++) {
                    int d = Math.max(Math.abs(dx - 3), Math.abs(dy - 3));
                    if (q.dark(c[0] + dx, c[1] + dy) != (d != 2)) finders = false;
                }
            }
        }
        check("the three corner squares are where a camera looks for them", finders);
        check("the dark module beside the bottom-left square", q.dark(8, q.size - 8));
        check("format bits for level M, mask 0 (the standard's 101010000010010)", QrCode.formatBits(0) == 0b101010000010010);
        check("a long address takes a bigger code", QrCode.of("http://192.168.100.200:8080/" + "x".repeat(120)).version > 2);
        check("too long for version 10: no code", QrCode.of("x".repeat(400)) == null);
        check("data codewords, level M (v1 16, v2 28, v7 124, v10 216)", QrCode.dataCodewords(1) == 16
                && QrCode.dataCodewords(2) == 28 && QrCode.dataCodewords(7) == 124 && QrCode.dataCodewords(10) == 216);

        check("a file name loses its folders", "photo.jpg".equals(FileDrop.safeName("../../etc/photo.jpg"))
                && "a.txt".equals(FileDrop.safeName("C:\\x\\a.txt")));
        check("a hidden or empty name is made safe", "profile".equals(FileDrop.safeName(".profile"))
                && "ملف".equals(FileDrop.safeName("")) && "ملف".equals(FileDrop.safeName(null)));
        check("characters a file system refuses become _", "a_b_.mp4".equals(FileDrop.safeName("a:b?.mp4")));
        check("Arabic names stay", "صورة العيد.jpg".equals(FileDrop.safeName("صورة العيد.jpg")));
        String longName = FileDrop.safeName("x".repeat(300) + ".mp4");
        check("a very long name is cut, its extension kept", longName.length() == 120 && longName.endsWith(".mp4"));
        check("query parameters decoded", "صورة 1.jpg".equals(FileDrop.param("pin=1234&name=%D8%B5%D9%88%D8%B1%D8%A9%201.jpg", "name"))
                && "1234".equals(FileDrop.param("pin=1234&name=a", "pin")) && FileDrop.param("pin=1", "name") == null);
        java.util.Random r = new java.util.Random(7);
        boolean pins = true;
        for (int i = 0; i < 2000; i++) {
            String p = FileDrop.newPin(r);
            if (p.length() != 4 || !p.matches("[0-9]{4}") || p.chars().distinct().count() == 1) pins = false;
        }
        check("security codes: four digits 0-9, never all alike", pins);
    }

    /** 4.17.0-tv: the owner's six rules, as numbers. */
    /** 4.18.0-tv: what leads the hero. */
    private static void heroPick() {
        long now = noonOf(2026, 12, 7), h = 3600_000L;
        check("a match 23 hours away does not lead", !HeroPick.leads(false, now + 23 * h, now));
        check("two hours before, it leads", HeroPick.leads(false, now + 2 * h, now));
        check("a minute earlier it does not", !HeroPick.leads(false, now + 2 * h + 60_000L, now));
        check("just played, it leads", HeroPick.leads(false, now - 3 * h, now));
        check("long played, it does not", !HeroPick.leads(false, now - 4 * h, now));
        check("live always leads", HeroPick.leads(true, now - 4 * h, now));
        int w = HeroPick.WATCH, m = HeroPick.MATCH, r = HeroPick.RADIO;
        check("a near match comes first", java.util.Arrays.equals(HeroPick.cards(true, true, true), new int[]{m, w, r}));
        check("a far one second", java.util.Arrays.equals(HeroPick.cards(true, false, true), new int[]{w, m, r}));
        check("no app: the match and the radio", java.util.Arrays.equals(HeroPick.cards(true, false, false), new int[]{m, r}));
        check("no match: the app and the radio", java.util.Arrays.equals(HeroPick.cards(false, false, true), new int[]{w, r}));
        check("nothing: the radio", java.util.Arrays.equals(HeroPick.cards(false, false, false), new int[]{r}));
    }

    /** 4.18.0-tv: what was being watched, the prayer card's states, the ring's room and the home's small loop. */
    private static void ideas418() {
        long now = noonOf(2026, 12, 7), h = 3600_000L;
        check("started yesterday shows", WatchNext.shows(WatchNext.CONTINUE, now - 24 * h, now));
        check("the next episode shows", WatchNext.shows(WatchNext.NEXT, now, now));
        check("a new release does not", !WatchNext.shows(2, now, now));
        check("the watchlist does not", !WatchNext.shows(3, now, now));
        check("eight days old does not", !WatchNext.shows(WatchNext.CONTINUE, now - 8 * 24 * h, now));
        check("half way", WatchNext.progress(30, 60) == 0.5f);
        check("no length, no bar", WatchNext.progress(30, 0) < 0);
        check("at the end, no bar", WatchNext.progress(60, 60) < 0);
        check("a game's units are not time", !WatchNext.timed(12) && WatchNext.timed(3));

        long[] t = {now - 7 * h, now - 5 * h, now, now + 3 * h, now + 6 * h, now + 7 * h};
        check("before Fajr it is Isha", PrayerDay.current(t, t[0] - 1) == PrayerTimes.ISHA);
        check("at Fajr", PrayerDay.current(t, t[0]) == PrayerTimes.FAJR);
        check("after sunrise none", PrayerDay.current(t, t[1]) == -1);
        check("at Dhuhr", PrayerDay.current(t, t[2]) == PrayerTimes.DHUHR);
        check("just before Maghrib it is Asr", PrayerDay.current(t, t[4] - 1) == PrayerTimes.ASR);
        check("late, Isha", PrayerDay.current(t, t[5] + 3 * h) == PrayerTimes.ISHA);
        check("7 December 2026 is not a Friday", !PrayerDay.friday(now, RIYADH));
        check("1 January 2027 is a Friday", PrayerDay.friday(noonOf(2027, 1, 1), RIYADH));
        check("Friday's Dhuhr has its name", PrayerDay.special(PrayerTimes.DHUHR, true, false) != null);
        check("Friday's Asr has not", PrayerDay.special(PrayerTimes.ASR, true, false) == null);
        check("Ramadan's Maghrib has its name", PrayerDay.special(PrayerTimes.MAGHRIB, false, true) != null);
        check("Fajr is never called suhoor", PrayerDay.special(PrayerTimes.FAJR, false, true) == null);

        // the ring of a focused tile (five to seven in the dock) ends before the next one, 12 units away
        for (int cols = 5; cols <= 7; cols++) {
            float wide = (864f - Ds.TILE_GAP * (cols - 1)) / cols;
            check("ring room with " + cols + " tiles",
                    Ds.reach(wide, TvBackdrops.Metrics.SCALE_TILE, Ds.RING_TILE_GAP, Ds.RING_TILE) <= Ds.TILE_GAP);
        }
        check("ring room between the cards", Ds.reach((864f - 2 * Ds.S2) / 3f, 1.035f, Ds.RING_GAP, Ds.RING) <= Ds.S2);
        // the picture cards: they fill the row, and the ring of the widest ends before the next one
        for (int n = 1; n <= 3; n++) {
            float sum = Scene.GAP * (n - 1);
            for (float one : Scene.widths(n, 864f)) sum += one;
            check(n + " cards fill the row", Math.abs(sum - 864f) < 0.01f);
            float widest = Scene.widths(n, 864f)[0];
            check("ring room between " + n + " picture cards",
                    Ds.reach(widest, Scene.focusScale(widest), Scene.RING_GAP, Scene.RING) <= Scene.GAP);
        }
        // down from a card: the tile under its reading side (the owner's TV, 1 January 2027, in pixels)
        int[] tiles = {1711, 1461, 1211, 961, 711, 461, 211};
        check("under the first card, the first tile", nearest(tiles, StageB.underStart(1479, 690, 226, true)) == 0);
        check("under the match, the fourth", nearest(tiles, StageB.underStart(811, 590, 226, true)) == 3);
        check("under the radio, the sixth", nearest(tiles, StageB.underStart(291, 392, 226, true)) == 5);
        check("left to right it mirrors", StageB.underStart(441, 690, 226, false) == 209f);
        check("a black ground is dark, a white one is not", TileArt.Plain.dark(0xFF0A0C12) && !TileArt.Plain.dark(0xFFFFFFFF));
        // the sky's light through the day: t = Fajr, sunrise, Dhuhr, Asr, Maghrib, Isha
        long min = 60_000L;
        check("before Fajr: night", TvBackdrops.light(t, t[0] - 1) == TvBackdrops.NIGHT);
        check("at Fajr: the warm light", TvBackdrops.light(t, t[0]) == TvBackdrops.DUSK);
        check("half an hour after sunrise: day", TvBackdrops.light(t, t[1] + 30 * min) == TvBackdrops.DAY);
        check("an hour before Maghrib: the warm light", TvBackdrops.light(t, t[4] - 60 * min) == TvBackdrops.DUSK);
        check("just before that: day", TvBackdrops.light(t, t[4] - 61 * min) == TvBackdrops.DAY);
        check("at Isha: night", TvBackdrops.light(t, t[5]) == TvBackdrops.NIGHT);
        int[] soft = Soft.fade(0xC0123456);
        check("a shade starts whole and ends clear", soft[0] == 0xC0123456 && soft[soft.length - 1] == 0x00123456);
        // a tile takes its icon's plain ground
        int[] icon = new int[48 * 48];
        java.util.Arrays.fill(icon, 0xFFEE2233);
        check("a plain ground is found", TileArt.Plain.plainGround(icon, 48) == 0xFFEE2233);
        check("and taken out", TileArt.Plain.without(0xFFEE2233, 0xFFEE2233) >>> 24 == 0);
        check("the mark stays", TileArt.Plain.without(0xFFFFFFFF, 0xFFEE2233) == 0xFFFFFFFF);
        icon[6 * 48 + 24] = 0xFF2244EE;
        check("a two-coloured edge is not plain", TileArt.Plain.plainGround(icon, 48) == 0);
        for (int i = 0; i < Drift.STEPS; i++) {
            check("one small step " + i, Math.abs(Drift.x(i + 1) - Drift.x(i)) + Math.abs(Drift.y(i + 1) - Drift.y(i)) == 1);
        }
    }

    private static int nearest(int[] middles, float x) {
        int best = 0;
        for (int i = 1; i < middles.length; i++) if (Math.abs(middles[i] - x) < Math.abs(middles[best] - x)) best = i;
        return best;
    }

    private static void design417() {
        // rule 3 / 6: WCAG AA (4.5:1) for every word colour on its surface, and the words on the accent
        check("text on surface >= 4.5", Ds.contrast(Ds.TEXT, Ds.SURFACE | 0xFF000000) >= 4.5);
        check("text2 on surface >= 4.5", Ds.contrast(Ds.TEXT2, Ds.SURFACE | 0xFF000000) >= 4.5);
        check("light text on light surface >= 4.5", Ds.contrast(Ds.TEXT_LIGHT, Ds.SURFACE_LIGHT | 0xFF000000) >= 4.5);
        check("light text2 on light surface >= 4.5", Ds.contrast(Ds.TEXT2_LIGHT, Ds.SURFACE_LIGHT | 0xFF000000) >= 4.5);
        check("ink on the accent >= 4.5", Ds.contrast(Ds.ON_ACCENT, Ds.ACCENT) >= 4.5);
        check("white on the light accent >= 4.5", Ds.contrast(0xFFFFFFFF, Ds.ACCENT_LIGHT) >= 4.5);
        check("text2 on the lightest glass >= 4.5", Ds.contrast(Ds.TEXT2, 0xFF3A3D44) >= 4.5);
        // rule 4: the spacing tokens and the margin on the 8 grid
        for (float t : new float[]{Ds.S1, Ds.S2, Ds.S3, Ds.S4, Ds.S6, Ds.MARGIN, Ds.TARGET, Ds.R_CARD, Ds.R_DOCK, Ds.R_PILL}) {
            check("on the 8 grid: " + t, t % 8f == 0f);
        }
        check("4 is the half step", Ds.onGrid(4f) && !Ds.onGrid(5f) && !Ds.onGrid(11f));
        // rule 2: targets and the icon line
        check("remote target >= 44", Ds.TARGET >= 44f);
        check("icon line 1.5 at 24", Math.abs(StageB.Icon.lineWidth(24f) - 1.5f) < 1e-6);
        check("icon line 3 at 48", Math.abs(StageB.Icon.lineWidth(48f) - 3f) < 1e-6);
        check("icon line never under 1 px", StageB.Icon.lineWidth(8f) == 1f);
        // rule 5: four styles, each step plainly larger, two weights, line height 1.2-1.5
        Ds.Type[] ts = Ds.Type.values();
        check("four styles", ts.length == 4);
        for (int i = 1; i < ts.length; i++) check("step " + ts[i], ts[i - 1].size / ts[i].size >= 1.14f);
        for (Ds.Type t : ts) {
            check("line height " + t, t.lineHeight >= 1.2f && t.lineHeight <= 1.5f);
            check("weight " + t, t.weight == Ds.REGULAR || t.weight == Ds.BOLD);
        }
        check("500 reads regular, 600 bold", Ds.weight(500) == Ds.REGULAR && Ds.weight(600) == Ds.BOLD);
        // rule 6: concentric corners
        check("dock 32 holds tiles 16 with 16 between", Ds.inner(Ds.R_DOCK, Ds.S2) == Ds.R_CARD);
        check("inner never under 4", Ds.inner(8f, 16f) == 4f);
        // rule 1: the memory badge only when the memory is low
        check("2.3 of 3.8 GB is not low", !RamCleaner.low(2355, 3892));
        check("700 of 2 GB is not low", !RamCleaner.low(700, 1946));
        check("350 MB is low", RamCleaner.low(350, 1946));
        check("under a sixth is low", RamCleaner.low(1300, 8192));
        check("unknown is not low", !RamCleaner.low(0, 0));
        check("badge has no emoji", !RamCleaner.badge(2471).contains("\uD83E\uDDF9"));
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
