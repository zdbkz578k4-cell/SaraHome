package com.example.duohome;

import android.content.SharedPreferences;
import android.text.TextUtils;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Upcoming football matches for the home card. Kick-off times come from ESPN's public scores service
 * (the same data its apps use), in UTC, and are shown in the phone's time. ESPN's TV listings are for the
 * US, so the channel comes from who holds the rights in Saudi Arabia this season, as the broadcasters and
 * leagues announced them (see {@link #CHANNELS}).
 */
final class Matches {
    static final long REFRESH_MS = 30L * 60000L;
    static final long LIVE_REFRESH_MS = 2L * 60000L;
    static final String PREF_LEAGUES = "match_leagues";
    static final String PREF_TEAMS = "match_teams";
    static final String DEFAULT_LEAGUES = "ksa.1,afc.champions,uefa.champions,eng.1,esp.1,ita.1";
    static final String PREF_ALERT = "match_alert_min";
    /** Minutes before a favourite club's match for the alert; 0 is off. */
    static final int[] ALERT_CHOICES = {0, 10, 15, 30, 60};

    static int alertMinutes(SharedPreferences prefs) {
        return prefs.getInt(PREF_ALERT, 15);
    }

    /** 4.13.0-tv: the matches the owner asked to be reminded of («ذكّرني قبل المباراة»), by id. */
    static final String PREF_REMIND = "match_remind_ids";

    static Set<String> reminders(SharedPreferences prefs) {
        return new LinkedHashSet<>(prefs.getStringSet(PREF_REMIND, new LinkedHashSet<>()));
    }

    static boolean reminded(SharedPreferences prefs, String id) {
        return id != null && reminders(prefs).contains(id);
    }

    /** Turns the reminder of one match on or off; ids of matches no longer known are dropped on the way. */
    static boolean toggleReminder(SharedPreferences prefs, Match match) {
        Set<String> ids = reminders(prefs);
        Set<String> known = new LinkedHashSet<>();
        for (Match m : cached(prefs)) known.add(m.id);
        ids.retainAll(known);
        boolean on = !ids.remove(match.id);
        if (on) ids.add(match.id);
        prefs.edit().putStringSet(PREF_REMIND, ids).apply();
        return on;
    }
    private static final String BASE = "https://site.api.espn.com/apis/site/v2/sports/soccer/";

    /**
     * The six competitions the car follows, and only these: ESPN's id of each, its Arabic name, and its rights holder
     * in Saudi Arabia for 2026-27.
     */
    static final String[][] LEAGUES = {
            {"ksa.1", "دوري روشن السعودي", "ثمانية", "روشن"},
            {"afc.champions", "دوري أبطال آسيا للنخبة", "beIN SPORTS", "أبطال آسيا"},
            {"uefa.champions", "دوري أبطال أوروبا", "beIN SPORTS", "أبطال أوروبا"},
            {"eng.1", "الدوري الإنجليزي", "beIN SPORTS", "الإنجليزي"},
            {"esp.1", "الدوري الإسباني", "beIN SPORTS", "الإسباني"},
            {"ita.1", "الدوري الإيطالي", "STARZPLAY", "الإيطالي"},
            {"ger.1", "الدوري الألماني", "", "الألماني"},
            {"fra.1", "الدوري الفرنسي", "beIN SPORTS", "الفرنسي"},
            {"uefa.europa", "الدوري الأوروبي", "beIN SPORTS", "الأوروبي"},
    };

    /** Where favourite clubs are picked from: ESPN's club list of each of the six. */
    static final String[] TEAM_SOURCES = {"ksa.1", "eng.1", "esp.1", "ita.1", "ger.1", "fra.1", "uefa.champions", "afc.champions"};

    static boolean followed(String slug) {
        for (String[] league : LEAGUES) {
            if (league[0].equals(slug)) {
                return true;
            }
        }
        return false;
    }

    /** Europe's leagues: their clubs also play in the Champions League. */
    static boolean european(String slug) {
        return slug.startsWith("uefa.") || slug.equals("eng.1") || slug.equals("esp.1") || slug.equals("ita.1")
                || slug.equals("ger.1") || slug.equals("fra.1");
    }


    static final class Match {
        final String id;
        final String league;
        final long time;
        final String home;
        final String homeId;
        final String away;
        final String awayId;
        final boolean live;
        /** The minute while it is played ("67'"), "HT" at half time, "FT" at the end. */
        final String clock;
        /** "pre" not started, "in" being played, "post" finished. */
        final String state;
        final String homeScore;
        final String awayScore;
        final String homeLogo;
        final String awayLogo;
        /** The last five results of each club in all competitions, newest first ("WDLWW"), as ESPN gives them. */
        String homeForm = "";
        String awayForm = "";

        Match(String id, String league, long time, String home, String homeId, String away, String awayId, boolean live, String clock) {
            this(id, league, time, home, homeId, away, awayId, live ? "in" : "pre", clock, "", "", "", "");
        }

        Match(String id, String league, long time, String home, String homeId, String away, String awayId, String state, String clock,
              String homeScore, String awayScore, String homeLogo, String awayLogo) {
            this.id = id;
            this.league = league;
            this.time = time;
            this.home = home;
            this.homeId = homeId;
            this.away = away;
            this.awayId = awayId;
            this.state = state;
            this.live = "in".equals(state);
            this.clock = clock;
            this.homeScore = homeScore;
            this.awayScore = awayScore;
            this.homeLogo = homeLogo;
            this.awayLogo = awayLogo;
        }

        boolean finished() {
            return "post".equals(state);
        }

        boolean hasScore() {
            return (live || finished()) && homeScore.length() > 0 && awayScore.length() > 0;
        }

        boolean involves(Set<String> teams) {
            return teams.contains(homeId) || teams.contains(awayId);
        }
    }

    /** A club the user follows: ESPN's id, its name, and the league it was picked from. */
    static final class Team {
        final String id;
        final String name;
        final String league;

        Team(String id, String name, String league) {
            this.id = id;
            this.name = name;
            this.league = league;
        }
    }

    private Matches() {
    }

    static String leagueName(String slug) {
        for (String[] league : LEAGUES) {
            if (league[0].equals(slug)) {
                return Lang.t(league[1]);
            }
        }
        return slug;
    }

    /** "روشن", "الإنجليزي": for the narrow card. */
    static String leagueShort(String slug) {
        for (String[] league : LEAGUES) {
            if (league[0].equals(slug)) {
                return Lang.t(league[3]);
            }
        }
        return slug;
    }

    static String channel(String slug) {
        for (String[] league : LEAGUES) {
            if (league[0].equals(slug)) {
                return Lang.t(league[2]);
            }
        }
        return "";
    }

    static boolean saudi(String slug) {
        return slug.startsWith("ksa.");
    }

    // ---------------------------------------------------------------- choices

    /** The chosen ones of the six; a choice saved before the list was cut to six keeps only what is still in it. */
    static Set<String> leagues(SharedPreferences prefs) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String part : prefs.getString(PREF_LEAGUES, DEFAULT_LEAGUES).split(",")) {
            if (part.length() > 0 && followed(part)) {
                set.add(part);
            }
        }
        return set;
    }

    static void saveLeagues(SharedPreferences prefs, Set<String> leagues) {
        prefs.edit().putString(PREF_LEAGUES, TextUtils.join(",", leagues)).putLong("matches_time", 0L).apply();
    }

    static List<Team> teams(SharedPreferences prefs) {
        ArrayList<Team> list = new ArrayList<>();
        for (String part : prefs.getString(PREF_TEAMS, "").split(";")) {
            String[] f = part.split("\\|", -1);
            if (f.length == 3 && f[0].length() > 0) {
                list.add(new Team(f[0], f[1], f[2]));
            }
        }
        return list;
    }

    static void saveTeams(SharedPreferences prefs, List<Team> teams) {
        StringBuilder text = new StringBuilder();
        for (Team team : teams) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(team.id).append('|').append(team.name.replace('|', ' ').replace(';', ' ')).append('|').append(team.league);
        }
        prefs.edit().putString(PREF_TEAMS, text.toString()).putLong("matches_time", 0L).apply();
    }

    static Set<String> teamIds(SharedPreferences prefs) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (Team team : teams(prefs)) {
            ids.add(team.id);
        }
        return ids;
    }

    /**
     * What to ask ESPN for: the chosen leagues, plus the one of the six where a favourite club also plays
     * (a Saudi club in Asia, a European one in the Champions League). Nothing outside the six.
     */
    static Set<String> toFetch(SharedPreferences prefs) {
        LinkedHashSet<String> fetch = new LinkedHashSet<>(leagues(prefs));
        for (Team team : teams(prefs)) {
            if (followed(team.league)) {
                fetch.add(team.league);
            }
            if (saudi(team.league)) {
                fetch.add("afc.champions");
            } else if (european(team.league)) {
                fetch.add("uefa.champions");
            }
        }
        if (fetch.isEmpty()) {
            fetch.add("ksa.1");
        }
        return fetch;
    }

    // ---------------------------------------------------------------- network

    static String get(String address) throws Exception {
        // tv-audit: shared helper (timeouts, overall deadline, size limit that fails instead of cutting the JSON).
        return Net.getText(address, 3_000_000, "application/json");
    }

    /** The coming ten days of every competition asked for. Off the main thread. */
    static List<Match> fetch(Set<String> leagues, long now) throws Exception {
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.US);
        day.setTimeZone(TimeZone.getTimeZone("UTC"));
        String range = day.format(new java.util.Date(now - 3 * 3600000L)) + "-" + day.format(new java.util.Date(now + 10 * 86400000L));
        java.util.LinkedHashMap<String, Match> byId = new java.util.LinkedHashMap<>();
        int worked = 0;
        Exception last = null;
        for (String league : leagues) {
            try {
                List<Match> got = parse(get(BASE + league + "/scoreboard?dates=" + range + "&limit=300"), league, now);
                if (got.isEmpty()) {
                    got = parse(get(BASE + league + "/scoreboard"), league, now);
                }
                int hilalCount = 0;
                for (Match gm : got) {
                    if (isAlHilal(gm)) hilalCount++;
                    String k = (gm.id != null && !gm.id.isEmpty()) ? gm.id : (gm.league + "_" + gm.homeId + "_" + gm.awayId + "_" + gm.time);
                    Match prev = byId.get(k);
                    if (prev == null || (gm.live && !prev.live)) byId.put(k, gm);
                }
                android.util.Log.i("SaraMatches", league + " -> total=" + got.size() + " hilal=" + hilalCount);
                worked++;
            } catch (Exception error) {
                android.util.Log.w("SaraMatches", league + " range err: " + error);
                try {
                    List<Match> got = parse(get(BASE + league + "/scoreboard"), league, now);
                    int hilalCount = 0;
                    for (Match gm : got) {
                        if (isAlHilal(gm)) hilalCount++;
                        String k = (gm.id != null && !gm.id.isEmpty()) ? gm.id : (gm.league + "_" + gm.homeId + "_" + gm.awayId + "_" + gm.time);
                        Match prev = byId.get(k);
                        if (prev == null || (gm.live && !prev.live)) byId.put(k, gm);
                    }
                    android.util.Log.i("SaraMatches", league + " fallback -> total=" + got.size() + " hilal=" + hilalCount);
                    worked++;
                } catch (Exception again) {
                    android.util.Log.w("SaraMatches", league + " fallback err: " + again);
                    last = again;
                }
            }
        }
        if (worked == 0 && last != null) {
            throw last;
        }
        ArrayList<Match> all = new ArrayList<>(byId.values());
        sort(all);
        return all;
    }

    static void sort(List<Match> matches) {
        Collections.sort(matches, (a, b) -> Long.compare(a.time, b.time));
    }

    private static long parseTime(String text) {
        String[] patterns = {"yyyy-MM-dd'T'HH:mm'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mmXXX"};
        for (String pattern : patterns) {
            try {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
                format.setTimeZone(TimeZone.getTimeZone("UTC"));
                return format.parse(text).getTime();
            } catch (Exception quiet) {
                Quiet.log("Matches:337", quiet);
            }
        }
        return 0L;
    }

    /**
     * Matches not yet started, being played, or finished in the last twelve hours (for the result).
     * Postponed and cancelled ones are left out, and so is a "scheduled" match from days ago (stale data).
     */
    static List<Match> parse(String json, String league, long now) throws Exception {
        ArrayList<Match> list = new ArrayList<>();
        JSONArray events = new JSONObject(json).optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject event = events.getJSONObject(i);
            JSONObject type = event.optJSONObject("status") != null ? event.getJSONObject("status").optJSONObject("type") : null;
            String state = type == null ? "pre" : type.optString("state", "pre");
            String name = type == null ? "" : type.optString("name", "");
            if (name.contains("POSTPONED") || name.contains("CANCELED") || name.contains("ABANDONED") || name.contains("DELAYED")) {
                continue;
            }
            long time = parseTime(event.optString("date", ""));
            boolean live = "in".equals(state);
            boolean over = "post".equals(state);
            if (time == 0L || (over && time < now - 12 * 3600000L) || (!over && !live && time < now - 15 * 60000L)
                    || (live && time < now - 4 * 3600000L)) {
                continue;
            }
            JSONArray competitions = event.optJSONArray("competitions");
            JSONArray teams = competitions == null || competitions.length() == 0 ? null
                    : competitions.getJSONObject(0).optJSONArray("competitors");
            if (teams == null || teams.length() < 2) {
                continue;
            }
            String home = null;
            String homeId = "";
            String away = null;
            String awayId = "";
            String homeScore = "";
            String awayScore = "";
            String homeLogo = "";
            String awayLogo = "";
            String homeForm = "";
            String awayForm = "";
            for (int t = 0; t < teams.length(); t++) {
                JSONObject side = teams.getJSONObject(t);
                JSONObject team = side.optJSONObject("team");
                if (team == null) {
                    continue;
                }
                String teamName = team.optString("displayName", team.optString("name", ""));
                String score = side.optString("score", "");
                String logo = team.optString("logo", "");
                if ("home".equals(side.optString("homeAway"))) {
                    home = teamName;
                    homeId = team.optString("id", "");
                    homeScore = score;
                    homeLogo = logo;
                    homeForm = form(side);
                } else {
                    away = teamName;
                    awayId = team.optString("id", "");
                    awayScore = score;
                    awayLogo = logo;
                    awayForm = form(side);
                }
            }
            if (home == null || away == null) {
                continue;
            }
            String clock = "";
            if (event.optJSONObject("status") != null) {
                clock = event.getJSONObject("status").optString("displayClock", "");
                String detail = type == null ? "" : type.optString("shortDetail", "");
                if (detail.equals("HT") || detail.equals("FT") || detail.startsWith("AET") || detail.startsWith("FT-Pens") || clock.length() == 0) {
                    clock = detail;
                }
            }
            Match match = new Match(event.optString("id", ""), league, time, home, homeId, away, awayId, live ? "in" : over ? "post" : "pre",
                    clock, homeScore, awayScore, homeLogo, awayLogo);
            match.homeForm = homeForm;
            match.awayForm = awayForm;
            list.add(match);
        }
        return list;
    }

    /** A club's last five as letters W, D and L only, newest first; anything else ESPN sends is dropped. */
    private static String form(JSONObject side) {
        StringBuilder out = new StringBuilder();
        for (char c : side.optString("form", "").toCharArray()) {
            if ((c == 'W' || c == 'D' || c == 'L') && out.length() < 5) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** The clubs of a league, as {id, name, logo} sorted by their Arabic name. Off the main thread. */
    static List<String[]> fetchTeams(String league) throws Exception {
        JSONObject root = new JSONObject(get(BASE + league + "/teams?limit=200"));
        ArrayList<String[]> list = new ArrayList<>();
        JSONArray sports = root.optJSONArray("sports");
        JSONArray leagues = sports == null || sports.length() == 0 ? null : sports.getJSONObject(0).optJSONArray("leagues");
        JSONArray teams = leagues == null || leagues.length() == 0 ? null : leagues.getJSONObject(0).optJSONArray("teams");
        for (int i = 0; teams != null && i < teams.length(); i++) {
            JSONObject team = teams.getJSONObject(i).optJSONObject("team");
            if (team != null && team.optString("id").length() > 0) {
                String logo = "";
                JSONArray logos = team.optJSONArray("logos");
                if (logos != null && logos.length() > 0 && logos.optJSONObject(0) != null) {
                    logo = logos.optJSONObject(0).optString("href", "");
                }
                list.add(new String[]{team.optString("id"), team.optString("displayName", team.optString("name", "")), logo});
            }
        }
        final java.text.Collator collator = java.text.Collator.getInstance(new Locale("ar"));
        Collections.sort(list, (a, b) -> collator.compare(arabic(a[1]), arabic(b[1])));
        return list;
    }

    // ---------------------------------------------------------------- cache

    static void store(SharedPreferences prefs, List<Match> matches, long when) {
        JSONArray array = new JSONArray();
        try {
            ArrayList<Match> ordered = new ArrayList<>();
            for (Match match : matches) {
                if (isAlHilal(match)) ordered.add(match);
            }
            for (Match match : matches) {
                if (!isAlHilal(match)) ordered.add(match);
            }
            for (Match match : ordered) {
                if (array.length() >= 150) {
                    break;
                }
                array.put(new JSONObject().put("id", match.id).put("l", match.league).put("t", match.time)
                        .put("h", match.home).put("hi", match.homeId).put("a", match.away).put("ai", match.awayId)
                        .put("s", match.state).put("c", match.clock).put("hs", match.homeScore).put("as", match.awayScore)
                        .put("hl", match.homeLogo).put("al", match.awayLogo).put("hf", match.homeForm).put("af", match.awayForm));
            }
        } catch (Exception quiet) {
            Quiet.log("Matches:480", quiet);
        }
        prefs.edit().putString("matches_json", array.toString()).putLong("matches_time", when).apply();
    }

    static List<Match> cached(SharedPreferences prefs) {
        ArrayList<Match> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString("matches_json", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                if (!followed(o.optString("l"))) {
                    continue; // saved before the list was cut to six
                }
                String state = o.has("s") ? o.optString("s") : o.optBoolean("live") ? "in" : "pre";
                Match match = new Match(o.optString("id"), o.optString("l"), o.optLong("t"), o.optString("h"), o.optString("hi"),
                        o.optString("a"), o.optString("ai"), state, o.optString("c"), o.optString("hs"), o.optString("as"),
                        o.optString("hl"), o.optString("al"));
                match.homeForm = o.optString("hf");
                match.awayForm = o.optString("af");
                list.add(match);
            }
        } catch (Exception quiet) {
            Quiet.log("Matches:503", quiet);
        }
        return list;
    }

    /**
     * What the card shows, most relevant first: a favourite club playing now, its result if the match
     * ended in the last three hours, its next match within two days, then other matches being played in
     * the chosen leagues, then everything else to come, soonest first. Other finished matches drop out.
     */
    static List<Match> upcoming(SharedPreferences prefs, List<Match> all, long now, int limit) {
        Set<String> leagues = leagues(prefs);
        Set<String> favourites = teamIds(prefs);

        // Compute local midnight boundaries: upcoming matches appear ONLY after 12:00 AM of match day
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
        cal.set(java.util.Calendar.MINUTE, 0);
        cal.set(java.util.Calendar.SECOND, 0);
        cal.set(java.util.Calendar.MILLISECOND, 0);
        long startOfToday = cal.getTimeInMillis();
        cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
        long startOfTomorrow = cal.getTimeInMillis();

        ArrayList<Match> favLive = new ArrayList<>();
        ArrayList<Match> otherLive = new ArrayList<>();
        ArrayList<Match> favToday = new ArrayList<>();
        ArrayList<Match> otherToday = new ArrayList<>();
        ArrayList<Match> favResults = new ArrayList<>();

        for (Match match : all) {
            boolean mine = match.involves(favourites) || isAlHilal(match);
            if (!mine && !leagues.contains(match.league)) {
                continue;
            }
            if (match.live) {
                if (match.time > now - 210L * 60000L) {
                    (mine ? favLive : otherLive).add(match);
                }
            } else if (match.finished()) {
                // Keep recent favorite-club results across midnight (e.g. 11 PM kickoff ending at 12:50 AM)
                if (mine && match.time > now - 210L * 60000L) {
                    favResults.add(match);
                }
            } else if (match.time >= startOfToday && match.time < startOfTomorrow && match.time >= now - 45L * 60000L) {
                // Only today's upcoming matches (after 12:00 AM on match day, drop stale unstarted matches >45m past kickoff)
                (mine ? favToday : otherToday).add(match);
            }
        }
        sort(favLive);
        sort(otherLive);
        sort(favToday);
        sort(otherToday);
        Collections.sort(favResults, (a, b) -> Long.compare(b.time, a.time));

        // Strict priority: ALL live matches first (favorites then others), then today's upcoming matches
        ArrayList<Match> result = new ArrayList<>(favLive);
        result.addAll(otherLive);
        result.addAll(favToday);
        result.addAll(otherToday);
        result.addAll(favResults);
        return result.size() > limit ? new ArrayList<>(result.subList(0, limit)) : result;
    }

    /** The next match of a favourite club that hasn't started, or null. */
    static Match nextFavourite(SharedPreferences prefs, long after) {
        Set<String> favourites = teamIds(prefs);
        Set<String> asked = reminders(prefs);
        Match best = null;
        for (Match match : cached(prefs)) {
            if ("pre".equals(match.state) && match.time > after && (match.involves(favourites) || asked.contains(match.id))
                    && (best == null || match.time < best.time)) {
                best = match;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- club crests

    static java.io.File crestFile(android.content.Context context, String teamId) {
        return new java.io.File(new java.io.File(context.getFilesDir(), "crests"), teamId.replaceAll("[^0-9A-Za-z]", "_") + ".png");
    }

    /** A crest is kept for a month. */
    static boolean hasFreshCrest(android.content.Context context, String teamId) {
        java.io.File file = crestFile(context, teamId);
        return file.exists() && System.currentTimeMillis() - file.lastModified() < 30L * 86400000L;
    }

    /** ESPN's crests are 500 pixels; its image service gives them at crisp 128px TV medallion size. */
    static String smallLogo(String url) {
        String host = "https://a.espncdn.com";
        if (url.startsWith(host + "/i/teamlogos/")) {
            return host + "/combiner/i?img=" + url.substring(host.length()) + "&w=128&h=128";
        }
        return url;
    }

    /** Downloads the crests of these matches' clubs that aren't kept yet. Off the main thread. */
    static int fetchCrests(android.content.Context context, List<Match> matches, int most) {
        int saved = 0;
        java.util.LinkedHashMap<String, String> wanted = new java.util.LinkedHashMap<>();
        for (Match match : matches) {
            if (wanted.size() >= most) {
                break;
            }
            if (match.homeLogo.length() > 0 && !hasFreshCrest(context, match.homeId)) {
                wanted.put(match.homeId, match.homeLogo);
            }
            if (match.awayLogo.length() > 0 && !hasFreshCrest(context, match.awayId)) {
                wanted.put(match.awayId, match.awayLogo);
            }
        }
        for (java.util.Map.Entry<String, String> entry : wanted.entrySet()) {
            byte[] data = download(smallLogo(entry.getValue()));
            if (data == null) {
                data = download(entry.getValue());
            }
            if (data != null && saveCrest(context, entry.getKey(), data)) {
                saved++;
            }
        }
        return saved;
    }

    /** Crests for clubs given as {id, logo address}, those not saved lately; at most {@code most}. */
    static int fetchCrests(android.content.Context context, java.util.Map<String, String> clubs, int most) {
        int saved = 0;
        int tried = 0;
        for (java.util.Map.Entry<String, String> entry : clubs.entrySet()) {
            if (tried >= most) {
                break;
            }
            if (entry.getValue() == null || entry.getValue().isEmpty() || hasFreshCrest(context, entry.getKey())) {
                continue;
            }
            tried++;
            byte[] data = download(smallLogo(entry.getValue()));
            if (data == null) {
                data = download(entry.getValue());
            }
            if (data != null && saveCrest(context, entry.getKey(), data)) {
                saved++;
            }
        }
        return saved;
    }

    /** The club's crest, saved first when it isn't kept yet; null when there is none. Off the main thread. */
    static android.graphics.Bitmap crest(android.content.Context context, String teamId, String logo) {
        if (!hasFreshCrest(context, teamId) && logo != null && logo.length() > 0) {
            byte[] data = download(smallLogo(logo));
            if (data == null) {
                data = download(logo);
            }
            if (data != null) {
                saveCrest(context, teamId, data);
            }
        }
        java.io.File file = crestFile(context, teamId);
        return file.exists() ? android.graphics.BitmapFactory.decodeFile(file.getPath()) : null;
    }

    private static byte[] download(String address) {
        try {
            return Net.get(address, 1_500_000, null);
        } catch (Exception e) {
            Net.warn("SaraMatches", "crest", e);
            return null;
        }
    }

    /** Scales the crest to 128 pixels and keeps it as a PNG. */
    static boolean saveCrest(android.content.Context context, String teamId, byte[] data) {
        try {
            android.graphics.Bitmap image = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
            if (image == null) {
                return false;
            }
            int side = Math.max(image.getWidth(), image.getHeight());
            if (side > 128) {
                float scale = 128f / side;
                image = android.graphics.Bitmap.createScaledBitmap(image, Math.max(1, Math.round(image.getWidth() * scale)),
                        Math.max(1, Math.round(image.getHeight() * scale)), true);
            }
            java.io.File file = crestFile(context, teamId);
            java.io.File folder = file.getParentFile();
            if (folder != null && !folder.exists() && !folder.mkdirs()) {
                return false;
            }
            java.io.File temp = new java.io.File(file.getPath() + ".tmp");
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(temp)) {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            }
            return temp.renameTo(file);
        } catch (Exception | OutOfMemoryError e) {
            return false;
        }
    }



    // ---------------------------------------------------------------- Arabic club names

    private static final HashMap<String, String> NAMES = new HashMap<>();

    private static void name(String english, String arabic) {
        NAMES.put(key(english), arabic);
    }

    static {
        // Saudi clubs
        // Clubs of the six competitions that had no Arabic name (checked against ESPN's club lists, 27 Nov 2026).
        name("Al-Gharafa", "الغرافة");
        name("Al-Shamal", "الشمال");
        name("Beijing Guoan", "بكين غوان");
        name("Cong An Ha Noi", "كونغ آن هانوي");
        name("Daejeon Hana Citizen FC", "دايجون هانا سيتيزن");
        name("Esteghlal FC", "استقلال طهران");
        name("Kashiwa Reysol", "كاشيوا ريسول");
        name("Kyoto Sanga", "كيوتو سانغا");
        name("Neftchi Fergana", "نفتشي فرغانة");
        name("Newcastle Jets", "نيوكاسل جيتس");
        name("Ratchaburi FC", "راتشابوري");
        name("Shanghai Port FC", "شنغهاي بورت");
        name("Coventry City", "كوفنتري سيتي");
        name("Hull City", "هال سيتي");
        name("Ipswich Town", "إيبسويتش تاون");
        name("Alavés", "ألافيس");
        name("Deportivo", "ديبورتيفو لا كورونيا");
        name("Elche", "إلتشي");
        name("Levante", "ليفانتي");
        name("Málaga", "ملقة");
        name("Racing Santander", "راسينغ سانتاندير");
        name("Frosinone", "فروزينوني");
        name("Monza", "مونزا");
        name("Sassuolo", "ساسولو");
        name("Venezia", "فينيسيا");
        name("LASK Linz", "لاسك لينتس");
        name("Al Hilal", "الهلال");
        name("Al Hilal SFC", "الهلال");
        name("Al Hilal Saudi", "الهلال");
        name("Al Hilal Riyadh", "الهلال");
        name("Al Nassr", "النصر");
        name("Al Ittihad", "الاتحاد");
        name("Al Ahli", "الأهلي");
        name("Al Shabab", "الشباب");
        name("Al Ettifaq", "الاتفاق");
        name("Al Taawoun", "التعاون");
        name("Al Fateh", "الفتح");
        name("Al Fayha", "الفيحاء");
        name("Al Feiha", "الفيحاء");
        name("Al Khaleej", "الخليج");
        name("Al Qadsiah", "القادسية");
        name("Al Qadisiyah", "القادسية");
        name("Al Riyadh", "الرياض");
        name("Al Kholood", "الخلود");
        name("Al Khulood", "الخلود");
        name("Al Okhdood", "الأخدود");
        name("Al Akhdoud", "الأخدود");
        name("Al Hazem", "الحزم");
        name("Al Najma", "النجمة");
        name("NEOM", "نيوم");
        name("Neom SC", "نيوم");
        name("Damac", "ضمك");
        name("Al Wehda", "الوحدة");
        name("Al Raed", "الرائد");
        name("Al Orobah", "العروبة");
        name("Abha", "أبها");
        name("Al Tai", "الطائي");
        name("Al Ula", "العلا");
        name("Jeddah", "جدة");
        name("Al Jabalain", "الجبلين");
        name("Al Batin", "الباطن");
        name("Al Adalah", "العدالة");
        name("Al Jandal", "الجندل");
        name("Al Arabi", "العربي");
        name("Ohod", "أحد");
        name("Al Faisaly", "الفيصلي");
        name("Al Zulfi", "الزلفي");
        name("Al Diriyah", "الدرعية");
        name("Al Bukiryah", "البكيرية");
        name("Al Safa", "الصفا");
        name("Al Ansar", "الأنصار");
        // Asia
        name("Al Sadd", "السد");
        name("Al Duhail", "الدحيل");
        name("Al Gharafa", "الغرافة");
        name("Al Rayyan", "الريان");
        name("Al Wakrah", "الوكرة");
        name("Al Shamal", "الشمال");
        name("Al Ain", "العين");
        name("Shabab Al-Ahli", "شباب الأهلي");
        name("Shabab Al Ahli", "شباب الأهلي");
        name("Al Wasl", "الوصل");
        name("Sharjah", "الشارقة");
        name("Al Wahda", "الوحدة");
        name("Al Shorta", "الشرطة");
        name("Al Zawraa", "الزوراء");
        name("Persepolis", "برسبوليس");
        name("Esteghlal", "استقلال طهران");
        name("Traktor Sazi FC", "تراكتور");
        name("Tractor", "تراكتور");
        name("Nasaf", "ناساف");
        name("Nasaf Qarshi", "ناساف");
        // Europe
        name("Real Madrid", "ريال مدريد");
        name("Barcelona", "برشلونة");
        name("Atlético Madrid", "أتلتيكو مدريد");
        name("Atletico Madrid", "أتلتيكو مدريد");
        name("Athletic Club", "أتلتيك بيلباو");
        name("Real Sociedad", "ريال سوسيداد");
        name("Sevilla", "إشبيلية");
        name("Villarreal", "فياريال");
        name("Real Betis", "ريال بيتيس");
        name("Valencia", "فالنسيا");
        name("Girona", "جيرونا");
        name("Manchester City", "مانشستر سيتي");
        name("Manchester United", "مانشستر يونايتد");
        name("Liverpool", "ليفربول");
        name("Arsenal", "آرسنال");
        name("Chelsea", "تشيلسي");
        name("Tottenham Hotspur", "توتنهام");
        name("Newcastle United", "نيوكاسل");
        name("Aston Villa", "أستون فيلا");
        name("West Ham United", "وست هام");
        name("Brighton & Hove Albion", "برايتون");
        name("Everton", "إيفرتون");
        name("Crystal Palace", "كريستال بالاس");
        name("Nottingham Forest", "نوتنغهام فورست");
        name("Fulham", "فولهام");
        name("Brentford", "برينتفورد");
        name("AFC Bournemouth", "بورنموث");
        name("Wolverhampton Wanderers", "وولفرهامبتون");
        name("Leeds United", "ليدز يونايتد");
        name("Sunderland", "سندرلاند");
        name("Bayern Munich", "بايرن ميونخ");
        name("Borussia Dortmund", "بوروسيا دورتموند");
        name("Bayer Leverkusen", "باير ليفركوزن");
        name("RB Leipzig", "لايبزيغ");
        name("Eintracht Frankfurt", "آينتراخت فرانكفورت");
        name("VfB Stuttgart", "شتوتغارت");
        name("VfL Wolfsburg", "فولفسبورغ");
        name("Borussia Mönchengladbach", "بوروسيا مونشنغلادباخ");
        name("Borussia Monchengladbach", "بوروسيا مونشنغلادباخ");
        name("SC Freiburg", "فرايبورغ");
        name("TSG Hoffenheim", "هوفنهايم");
        name("1. FC Union Berlin", "يونيون برلين");
        name("Union Berlin", "يونيون برلين");
        name("Werder Bremen", "فيردر بريمن");
        name("FC Augsburg", "أوغسبورغ");
        name("Mainz", "ماينز");
        name("1. FC Heidenheim 1846", "هايدنهايم");
        name("FC St. Pauli", "سانت باولي");
        name("Hamburg SV", "هامبورغ");
        name("1. FC Cologne", "كولن");
        name("Nice", "نيس");
        name("Lens", "لانس");
        name("Rennes", "رين");
        name("Stade Rennais", "رين");
        name("Nantes", "نانت");
        name("Strasbourg", "ستراسبورغ");
        name("Toulouse", "تولوز");
        name("Brest", "بريست");
        name("Stade Brestois 29", "بريست");
        name("Auxerre", "أوكسير");
        name("Angers", "أنجيه");
        name("Le Havre AC", "لوهافر");
        name("Lorient", "لوريان");
        name("Metz", "ميتز");
        name("Paris FC", "باريس إف سي");
        name("Juventus", "يوفنتوس");
        name("Internazionale", "إنتر");
        name("Inter Milan", "إنتر");
        name("AC Milan", "ميلان");
        name("Napoli", "نابولي");
        name("AS Roma", "روما");
        name("Lazio", "لاتسيو");
        name("Atalanta", "أتالانتا");
        name("Fiorentina", "فيورنتينا");
        name("Paris Saint-Germain", "باريس سان جيرمان");
        name("Marseille", "مرسيليا");
        name("AS Monaco", "موناكو");
        name("Monaco", "موناكو");
        name("Lyon", "ليون");
        name("Lille", "ليل");
        name("Benfica", "بنفيكا");
        name("FC Porto", "بورتو");
        name("Sporting CP", "سبورتنغ لشبونة");
        name("Galatasaray", "غلطة سراي");
        name("Fenerbahce", "فنربخشة");
        name("Ajax Amsterdam", "أياكس");
        name("PSV Eindhoven", "آيندهوفن");
        name("Celtic", "سيلتك");
        name("Club Brugge", "كلوب بروج");
        name("Feyenoord Rotterdam", "فينورد");
        name("Feyenoord", "فينورد");
        name("AZ Alkmaar", "ألكمار");
        name("FC Twente", "تفينتي");
        name("SC Braga", "براغا");
        name("Besiktas", "بشكتاش");
        name("Trabzonspor", "طرابزون سبور");
        name("Inter Miami CF", "إنتر ميامي");
        name("LA Galaxy", "لوس أنجلوس غالاكسي");
        name("LAFC", "لوس أنجلوس إف سي");
        // National teams (the Asian Cup's list).
        name("Saudi Arabia", "المنتخب السعودي");
        name("Japan", "اليابان");
        name("South Korea", "كوريا الجنوبية");
        name("North Korea", "كوريا الشمالية");
        name("Iran", "إيران");
        name("Australia", "أستراليا");
        name("Qatar", "قطر");
        name("United Arab Emirates", "الإمارات");
        name("Iraq", "العراق");
        name("Jordan", "الأردن");
        name("Oman", "عُمان");
        name("Kuwait", "الكويت");
        name("Bahrain", "البحرين");
        name("Syria", "سوريا");
        name("Palestine", "فلسطين");
        name("Lebanon", "لبنان");
        name("Yemen", "اليمن");
        name("Uzbekistan", "أوزبكستان");
        name("China PR", "الصين");
        name("China", "الصين");
        name("Vietnam", "فيتنام");
        name("Thailand", "تايلاند");
        name("Indonesia", "إندونيسيا");
        name("Tajikistan", "طاجيكستان");
        name("Kyrgyzstan", "قيرغيزستان");
        name("Kyrgyz Republic", "قيرغيزستان");
        name("Singapore", "سنغافورة");
        name("India", "الهند");
        // Additional Champions League, Europa League & European clubs
        name("Slavia Prague", "سلافيا براغ");
        name("SK Slavia Prague", "سلافيا براغ");
        name("Sparta Prague", "سبارتا براغ");
        name("AC Sparta Prague", "سبارتا براغ");
        name("Sabah", "صباح");
        name("Sabah FK", "صباح");
        name("Viking", "فايكنغ");
        name("Viking FK", "فايكنغ");
        name("Shakhtar Donetsk", "شاختار دونيتسك");
        name("Shakhtar", "شاختار");
        name("Dynamo Kyiv", "دينامو كييف");
        name("Qarabag", "قره باغ");
        name("Qarabag FK", "قره باغ");
        name("Red Star Belgrade", "النجم الأحمر");
        name("Crvena Zvezda", "النجم الأحمر");
        name("Dinamo Zagreb", "دينامو زغرب");
        name("GNK Dinamo Zagreb", "دينامو زغرب");
        name("Bodo/Glimt", "بودو غليمت");
        name("Bodo Glimt", "بودو غليمت");
        name("Copenhagen", "كوبنهاغن");
        name("FC Copenhagen", "كوبنهاغن");
        name("Midtjylland", "ميتيلاند");
        name("FC Midtjylland", "ميتيلاند");
        name("Malmo FF", "مالمو");
        name("Malmo", "مالمو");
        name("PAOK", "باوك");
        name("PAOK Salonika", "باوك");
        name("Olympiacos", "أولمبياكوس");
        name("Panathinaikos", "باناثينايكوس");
        name("AEK Athens", "أيك أثينا");
        name("Anderlecht", "أندرلخت");
        name("RSC Anderlecht", "أندرلخت");
        name("Union Saint-Gilloise", "سانت جيلواز");
        name("Royale Union Saint-Gilloise", "سانت جيلواز");
        name("Gent", "غنت");
        name("KAA Gent", "غنت");
        name("Genk", "جينك");
        name("KRC Genk", "جينك");
        name("Red Bull Salzburg", "سالزبورغ");
        name("Salzburg", "سالزبورغ");
        name("Sturm Graz", "شتورم غراتس");
        name("SK Sturm Graz", "شتورم غراتس");
        name("Young Boys", "يانغ بويز");
        name("BSC Young Boys", "يانغ بويز");
        name("Basel", "بازل");
        name("Ferencvaros", "فيرينتسفاروش");
        name("Ludogorets", "لودوغوريتس");
        name("Ludogorets Razgrad", "لودوغوريتس");
        name("Slovan Bratislava", "سلوفان براتيسلافا");
        name("Rangers", "رينجرز");
        name("Bologna", "بولونيا");
        name("Brest", "بريست");
        name("Stade Brestois", "بريست");
        name("Nice", "نيس");
        name("OGC Nice", "نيس");
        name("Rennes", "رين");
        name("Stade Rennais", "رين");
        name("Lens", "لانس");
        name("RC Lens", "لانس");
        name("Strasbourg", "ستراسبورغ");
        name("Hoffenheim", "هوفنهايم");
        name("TSG Hoffenheim", "هوفنهايم");
        name("Freiburg", "فرايبورغ");
        name("SC Freiburg", "فرايبورغ");
        name("Wolfsburg", "فولفسبورغ");
        name("VfL Wolfsburg", "فولفسبورغ");
        name("Borussia Monchengladbach", "مونشنغلادباخ");
        name("Union Berlin", "يونيون برلين");
        name("Werder Bremen", "فيردر بريمن");
        name("Mainz", "ماينز");
        name("Mainz 05", "ماينز");
        name("Augsburg", "أوغسبورغ");
        name("Osasuna", "أوساسونا");
        name("Celta Vigo", "سيلتا فيغو");
        name("Mallorca", "مايوركا");
        name("RCD Mallorca", "مايوركا");
        name("Getafe", "خيتافي");
        name("Rayo Vallecano", "رايو فاليكانو");
        name("Espanyol", "إسبانيول");
        name("Las Palmas", "لاس بالماس");
        name("Alaves", "ألافيس");
        name("Leganes", "ليغانيس");
        name("Valladolid", "بلد الوليد");
        name("Torino", "تورينو");
        name("Udinese", "أودينيزي");
        name("Genoa", "جنوى");
        name("Parma", "بارما");
        name("Como", "كومو");
        name("Lecce", "ليتشي");
        name("Cagliari", "كالياري");
        name("Empoli", "إمبولي");
        name("Hellas Verona", "هيلاس فيرونا");
        name("Viktoria Plzen", "فيكتوريا بلزن");
        name("Maccabi Tel Aviv", "مكابي تل أبيب");
        name("Elfsborg", "إلفسبورغ");
        name("RFS", "آر إف إس");
        // Additional AFC Champions League & Asian clubs
        name("Gamba Osaka", "غامبا أوساكا");
        name("Port FC", "بورت");
        name("Port", "بورت");
        name("Kashima Antlers", "كاشيما أنتلرز");
        name("Jeonbuk Hyundai Motors", "جيونبوك هيونداي");
        name("Jeonbuk Hyundai", "جيونبوك هيونداي");
        name("Jeonbuk Motors", "جيونبوك هيونداي");
        name("Jeonbuk", "جيونبوك");
        name("Ulsan HD", "أولسان");
        name("Ulsan Hyundai", "أولسان");
        name("Pohang Steelers", "بوهانغ ستيلرز");
        name("Gwangju FC", "غوانغجو");
        name("Gwangju", "غوانغجو");
        name("Yokohama F. Marinos", "يوكوهاما مارينوس");
        name("Yokohama F Marinos", "يوكوهاما مارينوس");
        name("Kawasaki Frontale", "كاواساكي فرونتالي");
        name("Vissel Kobe", "فيسيل كوبي");
        name("Urawa Red Diamonds", "أوراوا ريدز");
        name("Sanfrecce Hiroshima", "سانفريتشي هيروشيما");
        name("Cerezo Osaka", "سيريزو أوساكا");
        name("FC Tokyo", "طوكيو");
        name("Shanghai Port", "شنغهاي بورت");
        name("Shanghai Shenhua", "شنغهاي شينهوا");
        name("Shandong Taishan", "شاندونغ تايشان");
        name("Zhejiang", "تشجيانغ");
        name("Buriram United", "بوريرام يونايتد");
        name("Bangkok United", "بانكوك يونايتد");
        name("BG Pathum United", "باثوم يونايتد");
        name("Johor Darul Ta'zim", "جوهور دار التعظيم");
        name("Johor Darul Tazim", "جوهور دار التعظيم");
        name("Central Coast Mariners", "سنترال كوست");
        name("Melbourne City", "ملبورن سيتي");
        name("Sydney FC", "سيدني");
        name("Pakhtakor", "باختاكور");
        name("Sepahan", "سباهان");
        name("Al-Kuwait", "الكويت");
        name("Al Kuwait", "الكويت");
        name("Al-Hussein", "الحسين إربد");
        name("Al Hussein", "الحسين إربد");
        name("Al-Wehdat", "الوحدات");
        name("Al Wehdat", "الوحدات");
        name("Al-Quwa Al-Jawiya", "القوة الجوية");
        name("Air Force Club", "القوة الجوية");
        name("Al-Khaldiya", "الخالدية");
        name("Al Khaldiya", "الخالدية");
        name("Al-Faisaly Amman", "الفيصلي الأردني");
        name("Lion City Sailors", "لايون سيتي");
        name("Tampines Rovers", "تامبينيس روفرز");
        name("Kaya FC-Iloilo", "كايا");
        name("Eastern", "إيسترن");
        name("Lee Man", "لي مان");
        name("Mohun Bagan", "موهون باغان");
        name("Ravshan", "رافشان");
        name("Istiklol", "الاستقلال الطاجيكي");
        name("Altyn Asyr", "ألتين أسير");
        name("Ahal", "أهال");
    }

    private static String key(String english) {
        if (english == null) return "";
        String lower = english.toLowerCase(Locale.ROOT)
                .replace("é", "e").replace("è", "e").replace("ê", "e")
                .replace("á", "a").replace("à", "a").replace("â", "a").replace("ä", "a").replace("å", "a")
                .replace("í", "i").replace("î", "i").replace("ï", "i")
                .replace("ó", "o").replace("ô", "o").replace("ö", "o").replace("ø", "o")
                .replace("ú", "u").replace("û", "u").replace("ü", "u")
                .replace("ç", "c").replace("ñ", "n").replace("ş", "s").replace("ğ", "g").replace("ı", "i");
        return lower.replaceAll("[^a-z0-9&]", "").replaceFirst("^(fc|sc|fk|sk|ac|as|cf|sv|bk|if|nk|gnk|hnk)", "")
                .replaceFirst("(fc|sc|fk|sk|cf|club)$", "");
    }

    static boolean isAlHilal(Match match) {
        if (match == null) return false;
        String h = match.home == null ? "" : key(match.home);
        String a = match.away == null ? "" : key(match.away);
        return h.contains("alhilal") || a.contains("alhilal")
                || "الهلال".equals(arabic(match.home)) || "الهلال".equals(arabic(match.away));
    }

    /** The club's Arabic name when known, otherwise clean automatic Arabic transliteration (never raw English). */
    static String arabic(String english) {
        if (english == null || english.isEmpty()) return "";
        if (Lang.EN) return english; // 4.10.0-tv: the source's own (English) name
        String found = NAMES.get(key(english));
        if (found != null) return found;
        // Already Arabic? Return as-is
        for (int i = 0; i < english.length(); i++) {
            char ch = english.charAt(i);
            if (ch >= 0x0600 && ch <= 0x06FF) return english;
        }
        return transliterateToArabic(english);
    }

    private static String transliterateToArabic(String raw) {
        String cleaned = raw.replaceAll("\\b(FC|FK|SC|CF|AC|AS|SS|SV|SK|BK|IF|NK|GNK|HNK|PFC|AFC|BSC|RCD|OGC|KAA|KRC|TSG|VfL|VfB|RSC|SL|CD|UD|SD|CA|GD)\\b", " ")
                .replace("-", " ").replace("/", " ").replace(".", " ").trim().replaceAll("\\s+", " ");
        if (cleaned.isEmpty()) cleaned = raw.trim();
        String[] words = cleaned.split(" ");
        StringBuilder out = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            String lw = w.toLowerCase(Locale.ROOT);
            String mapped;
            if ("united".equals(lw)) mapped = "يونايتد";
            else if ("city".equals(lw)) mapped = "سيتي";
            else if ("real".equals(lw)) mapped = "ريال";
            else if ("inter".equals(lw)) mapped = "إنتر";
            else if ("athletic".equals(lw) || "atletico".equals(lw)) mapped = "أتلتيكو";
            else if ("sporting".equals(lw)) mapped = "سبورتنغ";
            else if ("olympic".equals(lw) || "olympique".equals(lw)) mapped = "أولمبيك";
            else if ("dynamo".equals(lw) || "dinamo".equals(lw)) mapped = "دينامو";
            else if ("sparta".equals(lw)) mapped = "سبارتا";
            else if ("slavia".equals(lw)) mapped = "سلافيا";
            else if ("red".equals(lw)) mapped = "ريد";
            else if ("star".equals(lw)) mapped = "ستار";
            else if ("royal".equals(lw) || "royale".equals(lw)) mapped = "رويال";
            else if ("saint".equals(lw) || "st".equals(lw)) mapped = "سانت";
            else if ("al".equals(lw)) mapped = "ال";
            else if ("motors".equals(lw)) mapped = "موتورز";
            else if ("rovers".equals(lw)) mapped = "روفرز";
            else if ("wanderers".equals(lw)) mapped = "واندررز";
            else if ("hotspur".equals(lw)) mapped = "هوتسبير";
            else if ("albion".equals(lw)) mapped = "ألبيون";
            else if ("forest".equals(lw)) mapped = "فورست";
            else if ("palace".equals(lw)) mapped = "بالاس";
            else mapped = transliterateWord(lw);
            if (out.length() > 0 && !out.toString().endsWith("ال")) {
                out.append(' ');
            }
            out.append(mapped);
        }
        return out.length() > 0 ? out.toString() : raw;
    }

    private static String transliterateWord(String w) {
        String s = w.replace("é", "e").replace("è", "e").replace("á", "a").replace("ä", "a").replace("å", "a")
                .replace("í", "i").replace("ó", "o").replace("ö", "o").replace("ø", "o")
                .replace("ú", "u").replace("ü", "u").replace("ç", "c").replace("ñ", "n")
                .replace("ş", "sh").replace("ğ", "gh").replace("ı", "i");
        StringBuilder sb = new StringBuilder();
        int n = s.length();
        int i = 0;
        while (i < n) {
            if (i + 1 < n) {
                String two = s.substring(i, i + 2);
                if ("sh".equals(two)) { sb.append('ش'); i += 2; continue; }
                if ("ch".equals(two)) { sb.append("تش"); i += 2; continue; }
                if ("th".equals(two)) { sb.append('ث'); i += 2; continue; }
                if ("ph".equals(two)) { sb.append('ف'); i += 2; continue; }
                if ("kh".equals(two)) { sb.append('خ'); i += 2; continue; }
                if ("gh".equals(two)) { sb.append('غ'); i += 2; continue; }
                if ("ck".equals(two)) { sb.append('ك'); i += 2; continue; }
                if ("qu".equals(two)) { sb.append("كو"); i += 2; continue; }
                if ("oo".equals(two) || "ou".equals(two) || "au".equals(two)) { sb.append('و'); i += 2; continue; }
                if ("ee".equals(two) || "ea".equals(two) || "ie".equals(two)) { sb.append('ي'); i += 2; continue; }
                if ("ai".equals(two) || "ay".equals(two) || "ei".equals(two)) { sb.append("اي"); i += 2; continue; }
                if ("ng".equals(two)) { sb.append("نغ"); i += 2; continue; }
            }
            char c = s.charAt(i);
            switch (c) {
                case 'a': sb.append(i == 0 ? 'أ' : 'ا'); break;
                case 'b': sb.append('ب'); break;
                case 'c':
                    boolean soft = (i + 1 < n) && (s.charAt(i + 1) == 'e' || s.charAt(i + 1) == 'i' || s.charAt(i + 1) == 'y');
                    sb.append(soft ? 'س' : 'ك');
                    break;
                case 'd': sb.append('د'); break;
                case 'e':
                    if (i == 0) sb.append('إ');
                    else if (i < n - 1) sb.append('ي');
                    break;
                case 'f': sb.append('ف'); break;
                case 'g': sb.append('غ'); break;
                case 'h': sb.append('ه'); break;
                case 'i': sb.append(i == 0 ? 'إ' : 'ي'); break;
                case 'j': sb.append('ج'); break;
                case 'k': sb.append('ك'); break;
                case 'l': sb.append('ل'); break;
                case 'm': sb.append('م'); break;
                case 'n': sb.append('ن'); break;
                case 'o': sb.append(i == 0 ? 'أ' : 'و'); break;
                case 'p': sb.append('ب'); break;
                case 'q': sb.append('ق'); break;
                case 'r': sb.append('ر'); break;
                case 's': sb.append('س'); break;
                case 't': sb.append('ت'); break;
                case 'u': sb.append(i == 0 ? 'أ' : 'و'); break;
                case 'v': sb.append('ف'); break;
                case 'w': sb.append('و'); break;
                case 'x': sb.append("كس"); break;
                case 'y': sb.append('ي'); break;
                case 'z': sb.append('ز'); break;
                default:
                    if (c >= '0' && c <= '9') sb.append(c);
                    break;
            }
            i++;
        }
        return sb.toString();
    }
}
