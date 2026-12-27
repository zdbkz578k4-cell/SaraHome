package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 5.8.0-car: the matches of the six competitions the owner follows, from yesterday to a week ahead, from the open results
 * service of ESPN (no key and no account). All of it is read every few hours; while a match is on, its day is read every
 * minute. What was read last is kept, so the card is there before the internet is. The clubs' Arabic names are the home's
 * own (assets/i18n/clubs.tsv); their crests come from the same service and are kept too.
 *
 * 5.9.0-car (the approved mockup «ناديك أولًا»): the driver chooses a club once. Its match comes first in the card, and
 * each goal of it is told as soon as it is heard.
 */
final class Matches {
    /** The service's name of the competition, its name in full and in short, and its colour; the first is shown first. */
    static final String[] SLUGS = {"ksa.1", "eng.1", "esp.1", "afc.champions", "uefa.champions", "ita.1"};
    static final String[] LEAGUES = {"دوري روشن", "الدوري الإنجليزي", "الدوري الإسباني", "النخبة الآسيوية", "أبطال أوروبا", "الدوري الإيطالي"};
    static final String[] SHORT = {"روشن", "الإنجليزي", "الإسباني", "النخبة", "الأبطال", "الإيطالي"};
    static final int[] COLOURS = {0xFF16A34A, 0xFF7C3AED, 0xFFEA580C, 0xFF0891B2, 0xFF1D4ED8, 0xFF0E7490};

    static final int SOON = 0, LIVE = 1, DONE = 2, POSTPONED = 3, CANCELLED = 4;
    static final int DAYS_AHEAD = 7;

    private static final String SERVICE = "https://site.api.espn.com/apis/site/v2/sports/soccer/";
    private static final long MINUTE = 60_000L, HOUR = 60 * MINUTE, DAY = 24 * HOUR;
    private static final long WHOLE = 6 * HOUR;
    /** No match lasts longer, with extra time and penalties. */
    private static final long LONGEST = 4 * HOUR;
    /** The own club: its number, its two names and its crest, a line each. */
    private static final String PREF_CLUB = "club";
    /** A goal is told when the score before it was heard this lately; after a longer silence it is no news. */
    private static final long NEWS = 3 * MINUTE;

    interface Goals {
        /** A goal in the own club's match, scored by the home side or by the other. */
        void goal(Match m, boolean home);
    }

    static final class Club {
        final String id, name, small, crest;
        /** Its two colours, for the shield of a club without a crest. */
        final int first, second;
        /** Its three letters on a scoreboard («HIL»), where they are known. */
        String code = "";

        Club(String id, String name, String small, String crest, int first, int second) {
            this.id = id;
            this.name = name;
            this.small = small;
            this.crest = crest;
            this.first = first;
            this.second = second;
        }
    }

    static final class Match {
        String id;
        int league, state;
        long time;
        /** False: the day is known, the hour is not yet. */
        boolean timed;
        Club home, away;
        String homeGoals, awayGoals;
        /** The minute as the service writes it ("45'+2'"), or "HT" between the halves. */
        String clock;
        /** When this was heard. */
        long heard;

        boolean live(long now) {
            return state == LIVE && now - time < LONGEST;
        }

        /** Still to come; a while after its hour too, while nothing was heard of its start. */
        boolean coming(long now) {
            return state == SOON && time > now - 2 * HOUR;
        }

        /** «د 67»، «استراحة»; «مباشر» once nothing was heard for some minutes. */
        String minute(long now) {
            if (now - heard > 5 * MINUTE || clock.isEmpty()) return L10n.t("مباشر");
            if (clock.equals("HT")) return L10n.t("استراحة");
            return L10n.f("د %s", clock.replace("'", ""));
        }
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final Runnable changed;
    private final Goals goals;
    /** The own club, or null while none is chosen. */
    private volatile Club mine;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tell = this::changed;

    // The screen's thread only.
    private List<Match> all = Collections.emptyList();
    private final long[] readAt = new long[SLUGS.length];
    private boolean busy = true, gone;
    private int failed;
    private long nextWhole, nextLive;
    private final Map<String, Bitmap> crests = new HashMap<>();
    private final Set<String> asked = new HashSet<>();

    private volatile Map<String, String[]> names = Collections.emptyMap();

    Matches(HomeActivity home, Runnable changed, Goals goals) {
        this.context = home.getApplicationContext();
        this.prefs = home.prefs;
        this.changed = changed;
        this.goals = goals;
        String[] own = prefs.getString(PREF_CLUB, "").split("\n", -1);
        if (own.length == 4) mine = new Club(own[0], own[1], own[2], own[3], 0xFF64748B, 0xFF94A3B8);
        Net.IO.execute(() -> {
            if (!L10n.isEnglish()) names = readNames();
            final long[] at = new long[SLUGS.length];
            final List<Match> kept = readKept(at);
            main.post(() -> {
                all = kept;
                System.arraycopy(at, 0, readAt, 0, at.length);
                busy = false;
                changed();
            });
        });
        String demo = prefs.getString("goal_demo", null);
        if (demo != null) main.postDelayed(() -> demo(demo.equals("home")), 40_000L);
    }

    /** The screenshot harness only: «goal_demo» = home|away, that side scores in the own club's match. */
    private void demo(boolean home) {
        List<Match> next = readKept(new long[SLUGS.length]);
        for (Match m : next) {
            if (!mine(m) || m.state != LIVE) continue;
            m.heard = NetClock.now();
            if (home) m.homeGoals = String.valueOf(Integer.parseInt(m.homeGoals) + 1);
            else m.awayGoals = String.valueOf(Integer.parseInt(m.awayGoals) + 1);
        }
        take(next, NetClock.now());
    }

    private void changed() {
        main.removeCallbacks(tell);
        if (!gone) changed.run();
    }

    /** The home is closed or built again: an answer still on its way is kept, and shown by the next one. */
    void destroy() {
        gone = true;
    }

    // ================================================================ what the screens ask

    boolean none() {
        return all.isEmpty();
    }

    /** The own club, or null. */
    Club mine() {
        return mine;
    }

    boolean mine(Club c) {
        Club own = mine;
        return own != null && own.id.equals(c.id);
    }

    boolean mine(Match m) {
        return mine(m.home) || mine(m.away);
    }

    /** The own club from now on; null for none. */
    void choose(Club c) {
        mine = c;
        prefs.edit().putString(PREF_CLUB, c == null ? null : c.id + "\n" + c.name + "\n" + c.small + "\n" + c.crest).apply();
        if (c != null) {
            // Its next match may be later than what was kept of the months read.
            java.util.Arrays.fill(readAt, 0L);
            nextWhole = 0L;
        }
        changed();
    }

    /** The day's matches by their hour. */
    List<Match> on(long dayStart) {
        List<Match> out = new ArrayList<>();
        for (Match m : all) if (dayStart(m.time) == dayStart) out.add(m);
        return out;
    }

    /**
     * What the card shows: the matches being played (the Saudi league's first), then the rest of today's; on a day with
     * nothing left, the nearest day's. The finished ones are not in it. The own club's match, on now or its next one, is
     * the first of all; only on a day without it do the matches being played go before it.
     */
    List<Match> card(long now) {
        List<Match> live = new ArrayList<>(), coming = new ArrayList<>();
        Match own = null;
        for (Match m : all) {
            if (m.live(now)) live.add(m);
            else if (m.coming(now)) coming.add(m);
            else continue;
            if (mine(m) && (own == null || m.live(now) && !own.live(now))) own = m;
        }
        live.sort(Comparator.comparingInt(m -> m.league));
        int playing = live.size();
        long day = dayStart(live.isEmpty() && !coming.isEmpty() ? coming.get(0).time : now);
        for (Match m : coming) if (dayStart(m.time) <= day) live.add(m);
        if (own != null) {
            live.remove(own);
            live.add(own.live(now) || dayStart(own.time) <= dayStart(now) ? 0 : playing, own);
        }
        return live;
    }

    static long dayStart(long time) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(time);
        c.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** The start of the day {@code n} days after the one starting at {@code day} (or before it). */
    static long dayAfter(long day, int n) {
        return dayStart(day + n * DAY + 12 * HOUR);
    }

    /** «7:30 م». */
    static String hour(Match m) {
        if (!m.timed) return L10n.t("لم يُحدد");
        Date d = new Date(m.time);
        return L10n.local(new SimpleDateFormat("h:mm ", Locale.US).format(d)) + L10n.t(new SimpleDateFormat("a", Locale.US).format(d).equals("AM") ? "ص" : "م");
    }

    /** «أمس»، «اليوم»، «غدًا»، then the day's name. */
    static String dayName(long day, long now) {
        long today = dayStart(now);
        if (day == today) return L10n.t("اليوم");
        if (day == dayAfter(today, 1)) return L10n.t("غدًا");
        if (day == dayAfter(today, -1)) return L10n.t("أمس");
        return new SimpleDateFormat("EEEE", L10n.locale()).format(new Date(day));
    }

    static String count(int n) {
        return n == 0 ? L10n.t("لا مباريات") : n == 1 ? L10n.t("مباراة واحدة") : n == 2 ? L10n.t("مباراتان") : n + " " + L10n.t(n <= 10 ? "مباريات" : "مباراة");
    }

    String name(Club c) {
        String[] own = names.get(key(c.name));
        return own != null ? own[1] : c.name;
    }

    /** For the narrow card: «مان سيتي». */
    String small(Club c) {
        String[] own = names.get(key(c.name));
        return own == null ? c.small : own[own.length - 1];
    }

    /** The club's crest, or null while it is not here (it is asked for, and {@code changed} runs once it came). */
    Bitmap crest(Club c) {
        Bitmap here = crests.get(c.id);
        if (here != null || c.crest.isEmpty() || !asked.add(c.id)) return here;
        Net.IO.execute(() -> {
            final Bitmap got = readCrest(c);
            if (got == null) return;
            main.post(() -> {
                crests.put(c.id, got);
                main.removeCallbacks(tell);
                main.postDelayed(tell, 200L); // they come many at a time
            });
        });
        return null;
    }

    /** Memory is short: the crests are read from the box again when they are needed. */
    void trim() {
        crests.clear();
        asked.clear();
    }

    // ================================================================ reading the service

    /** Every second while the home is on the screen: asks for what is due. */
    void tick() {
        long up = SystemClock.elapsedRealtime();
        if (busy || up < nextWhole && up < nextLive) return;
        long now = NetClock.now();
        if (up >= nextWhole) {
            List<Integer> due = new ArrayList<>();
            for (int i = 0; i < SLUGS.length; i++) if (Math.abs(now - readAt[i]) > WHOLE) due.add(i);
            nextWhole = up + MINUTE;
            if (!due.isEmpty()) {
                busy = true;
                Net.IO.execute(() -> readWhole(due, now));
                return;
            }
        }
        nextLive = up + MINUTE;
        Set<String> days = new LinkedHashSet<>();
        for (Match m : all) {
            if (m.state == LIVE || m.state == SOON && m.timed && m.time < now && now - m.time < LONGEST) days.add(m.league + " " + stamp("yyyyMMdd", m.time));
        }
        if (days.isEmpty()) return;
        busy = true;
        Net.IO.execute(() -> readLive(days, now));
    }

    private void readWhole(List<Integer> due, long now) {
        int wrong = 0;
        for (int league : due) {
            try {
                Set<String> months = new LinkedHashSet<>();
                months.add(stamp("yyyyMM", now - 2 * DAY));
                months.add(stamp("yyyyMM", now + (DAYS_AHEAD + 2) * DAY));
                List<Match> got = new ArrayList<>();
                for (String month : months) got.addAll(ask(league, month, now));
                Club own = mine;
                got.removeIf(m -> m.time > now + (DAYS_AHEAD + 2) * DAY && (own == null || !own.id.equals(m.home.id) && !own.id.equals(m.away.id)));
                main.post(() -> {
                    List<Match> next = new ArrayList<>(got);
                    for (Match m : all) if (m.league != league) next.add(m);
                    readAt[league] = now;
                    take(next, now);
                });
            } catch (Exception | OutOfMemoryError e) {
                Net.warn("matches " + SLUGS[league], e);
                wrong++;
            }
        }
        final boolean bad = wrong > 0;
        main.post(() -> {
            failed = bad ? Math.min(failed + 1, 10) : 0;
            if (bad) nextWhole = SystemClock.elapsedRealtime() + failed * 3 * MINUTE;
            finish();
        });
    }

    private void readLive(Set<String> days, long now) {
        Map<String, Match> fresh = new HashMap<>();
        for (String day : days) {
            String[] part = day.split(" ");
            try {
                for (Match m : ask(Integer.parseInt(part[0]), part[1], now)) fresh.put(m.id, m);
            } catch (Exception | OutOfMemoryError e) {
                Net.warn("matches now " + SLUGS[Integer.parseInt(part[0])], e);
            }
        }
        main.post(() -> {
            List<Match> next = new ArrayList<>();
            for (Match m : all) next.add(fresh.containsKey(m.id) ? fresh.get(m.id) : m);
            take(next, now);
            finish();
        });
    }

    private void take(List<Match> next, long now) {
        long from = dayAfter(dayStart(now), -1);
        next.removeIf(m -> m.time < from);
        next.sort(Comparator.<Match>comparingLong(m -> m.time).thenComparingInt(m -> m.league).thenComparing(m -> m.id));
        List<Match> before = all;
        all = next;
        changed();
        if (mine == null || gone) return;
        for (Match m : next) {
            if (!mine(m) || m.state != LIVE && m.state != DONE) continue;
            for (Match was : before) {
                if (!was.id.equals(m.id) || was.heard >= m.heard || m.heard - was.heard > NEWS) continue;
                boolean home = more(m.homeGoals, was.homeGoals), away = more(m.awayGoals, was.awayGoals);
                if (home || away) goals.goal(m, home && (!away || mine(m.home)));
            }
        }
    }

    private static boolean more(String now, String before) {
        try {
            return Integer.parseInt(now) > Integer.parseInt(before);
        } catch (NumberFormatException none) {
            return false;
        }
    }

    private void finish() {
        busy = false;
        asked.retainAll(crests.keySet()); // a crest that did not come is asked for again
        final List<Match> list = all;
        final long[] at = readAt.clone();
        Net.IO.execute(() -> keep(list, at));
    }

    /** The days of the service are New York's. */
    private static String stamp(String pattern, long time) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("America/New_York"));
        return f.format(new Date(time));
    }

    private static List<Match> ask(int league, String dates, long now) throws Exception {
        JSONArray events = new JSONObject(Net.text(SERVICE + SLUGS[league] + "/scoreboard?limit=400&dates=" + dates, 8_000_000)).getJSONArray("events");
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.US);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));
        List<Match> out = new ArrayList<>();
        for (int i = 0; i < events.length(); i++) {
            try {
                JSONObject e = events.getJSONObject(i), c = e.getJSONArray("competitions").getJSONObject(0), status = c.getJSONObject("status"), type = status.getJSONObject("type");
                Match m = new Match();
                m.id = e.getString("id");
                m.league = league;
                m.heard = now;
                m.timed = c.optBoolean("timeValid", true);
                // Without an hour the service gives New York's midnight, which is the morning here: such a match goes last in its day.
                m.time = iso.parse(e.getString("date")).getTime() + (m.timed ? 0L : 14 * HOUR);
                String word = type.optString("name"), state = type.optString("state");
                m.state = word.contains("POSTPONED") || word.contains("SUSPENDED") ? POSTPONED : word.contains("CANCELED") || word.contains("ABANDONED") ? CANCELLED
                        : state.equals("in") ? LIVE : state.equals("post") ? DONE : SOON;
                m.clock = word.contains("HALFTIME") ? "HT" : status.optString("displayClock");
                JSONArray sides = c.getJSONArray("competitors");
                for (int k = 0; k < sides.length(); k++) {
                    JSONObject side = sides.getJSONObject(k), t = side.getJSONObject("team");
                    String name = t.optString("displayName");
                    Club club = new Club(t.getString("id"), name, t.optString("shortDisplayName", name), t.optString("logo"), colour(t.optString("color"), 0xFF64748B), colour(t.optString("alternateColor"), 0xFF94A3B8));
                    club.code = t.optString("abbreviation");
                    if (side.getString("homeAway").equals("home")) {
                        m.home = club;
                        m.homeGoals = side.optString("score", "0");
                    } else {
                        m.away = club;
                        m.awayGoals = side.optString("score", "0");
                    }
                }
                if (m.home != null && m.away != null) out.add(m);
            } catch (JSONException | java.text.ParseException one) {
                Net.warn("a match", one); // the others are still good
            }
        }
        return out;
    }

    private static int colour(String hex, int otherwise) {
        try {
            return 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (NumberFormatException none) {
            return otherwise;
        }
    }

    // ================================================================ what is kept on the box

    private File file() {
        return new File(context.getFilesDir(), "matches.json");
    }

    private void keep(List<Match> list, long[] at) {
        try {
            JSONArray rows = new JSONArray(), times = new JSONArray();
            for (long t : at) times.put(t);
            for (Match m : list) {
                rows.put(new JSONArray().put(m.id).put(m.league).put(m.state).put(m.time).put(m.timed).put(m.clock).put(m.heard)
                        .put(row(m.home, m.homeGoals)).put(row(m.away, m.awayGoals)));
            }
            write(file(), new JSONObject().put("at", times).put("matches", rows).toString().getBytes(StandardCharsets.UTF_8));
        } catch (JSONException | IOException e) {
            Net.warn("matches kept", e);
        }
    }

    private static JSONArray row(Club c, String goals) {
        return new JSONArray().put(c.id).put(c.name).put(c.small).put(c.crest).put(c.first).put(c.second).put(goals).put(c.code);
    }

    private List<Match> readKept(long[] at) {
        List<Match> out = new ArrayList<>();
        if (!file().exists()) return out;
        try {
            JSONObject kept = new JSONObject(new String(Files.readAllBytes(file().toPath()), StandardCharsets.UTF_8));
            JSONArray rows = kept.getJSONArray("matches"), times = kept.getJSONArray("at");
            for (int i = 0; i < rows.length(); i++) {
                JSONArray r = rows.getJSONArray(i), h = r.getJSONArray(7), a = r.getJSONArray(8);
                Match m = new Match();
                m.id = r.getString(0);
                m.league = r.getInt(1);
                m.state = r.getInt(2);
                m.time = r.getLong(3);
                m.timed = r.getBoolean(4);
                m.clock = r.getString(5);
                m.heard = r.getLong(6);
                m.home = club(h);
                m.homeGoals = h.getString(6);
                m.away = club(a);
                m.awayGoals = a.getString(6);
                out.add(m);
            }
            for (int i = 0; i < at.length; i++) at[i] = times.getLong(i);
        } catch (JSONException | IOException e) {
            Net.warn("matches kept", e);
            out.clear();
        }
        return out;
    }

    private static Club club(JSONArray r) throws JSONException {
        Club c = new Club(r.getString(0), r.getString(1), r.getString(2), r.getString(3), r.getInt(4), r.getInt(5));
        c.code = r.optString(7);
        return c;
    }

    static void write(File file, byte[] data) throws IOException {
        File fresh = new File(file.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(fresh)) {
            out.write(data);
        }
        if (!fresh.renameTo(file)) throw new IOException("not kept: " + file.getName());
    }

    /** From the box, or from the service in the size the screens need. */
    private Bitmap readCrest(Club c) {
        File folder = new File(context.getFilesDir(), "crests"), file = new File(folder, c.id.replaceAll("[^0-9A-Za-z]", "_") + ".png");
        if (!file.exists() || System.currentTimeMillis() - file.lastModified() > 90 * DAY) {
            int at = c.crest.indexOf("/i/teamlogos/");
            try {
                byte[] data = Net.bytes(at < 0 ? c.crest : "https://a.espncdn.com/combiner/i?w=96&h=96&img=" + c.crest.substring(at), Net.CONNECT_MS, Net.READ_MS, 1_500_000);
                if (BitmapFactory.decodeByteArray(data, 0, data.length) == null) throw new IOException("not a picture");
                folder.mkdirs();
                write(file, data);
            } catch (IOException e) {
                Net.warn("crest " + c.name, e);
            }
        }
        return file.exists() ? BitmapFactory.decodeFile(file.getPath()) : null;
    }

    // ================================================================ the names

    /** English letters and digits alone: «Atlético Madrid» and «Atletico Madrid» are one club. */
    private static String key(String name) {
        return Normalizer.normalize(name.replace('ø', 'o').replace('ı', 'i'), Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** Each line: the key, the Arabic name, and a short one where the name is long. */
    private Map<String, String[]> readNames() {
        Map<String, String[]> out = new HashMap<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(context.getAssets().open("i18n/clubs.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] part = line.split("\t");
                if (part.length > 1) out.put(part[0], part);
            }
        } catch (IOException e) {
            Net.warn("clubs", e);
        }
        return out;
    }
}
