package com.example.duohome;

import android.content.SharedPreferences;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Where a club stands, for the wide card of a lone match: its line in its own country's league table.
 * Two clubs of one league are read from that league's table. In a continental match each club's home league
 * is asked of ESPN once (kept a week), then its table is read (kept three hours, like every table). When a
 * club's home league isn't in ESPN (the UAE's, for one), its line in the competition itself is used instead,
 * and the label says so. Network calls are made off the main thread only.
 */
final class TeamStanding {
    private static final String SITE = "https://site.api.espn.com/apis/site/v2/sports/soccer/";
    private static final String TABLES = "https://site.api.espn.com/apis/v2/sports/soccer/";
    private static final long LEAGUE_KEEP_MS = 7L * 86400000L;

    static final class Info {
        /** The table the numbers come from: a home league ("eng.1") or the competition itself. */
        final String league;
        /** "الدوري الإنجليزي", or "أبطال آسيا · الغرب" when the home league isn't known. */
        final String label;
        final String flag;
        final boolean home;
        final int rank;
        final int played;
        final int won;
        final int drawn;
        final int lost;
        final String difference;
        final int points;

        Info(String league, String label, String flag, boolean home, int rank, int played, int won, int drawn, int lost,
             String difference, int points) {
            this.league = league;
            this.label = label;
            this.flag = flag;
            this.home = home;
            this.rank = rank;
            this.played = played;
            this.won = won;
            this.drawn = drawn;
            this.lost = lost;
            this.difference = difference;
            this.points = points;
        }
    }

    /** ESPN's id of a home league, its country's flag, and its Arabic name. */
    private static final String[][] HOME_LEAGUES = {
            {"ksa.1", "🇸🇦", "دوري روشن السعودي"},
            {"eng.1", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", "الدوري الإنجليزي"},
            {"esp.1", "🇪🇸", "الدوري الإسباني"},
            {"ita.1", "🇮🇹", "الدوري الإيطالي"},
            {"ger.1", "🇩🇪", "الدوري الألماني"},
            {"fra.1", "🇫🇷", "الدوري الفرنسي"},
            {"ned.1", "🇳🇱", "الدوري الهولندي"},
            {"por.1", "🇵🇹", "الدوري البرتغالي"},
            {"bel.1", "🇧🇪", "الدوري البلجيكي"},
            {"sco.1", "🏴󠁧󠁢󠁳󠁣󠁴󠁿", "الدوري الإسكتلندي"},
            {"tur.1", "🇹🇷", "الدوري التركي"},
            {"aut.1", "🇦🇹", "الدوري النمساوي"},
            {"sui.1", "🇨🇭", "الدوري السويسري"},
            {"gre.1", "🇬🇷", "الدوري اليوناني"},
            {"den.1", "🇩🇰", "الدوري الدنماركي"},
            {"nor.1", "🇳🇴", "الدوري النرويجي"},
            {"swe.1", "🇸🇪", "الدوري السويدي"},
            {"cze.1", "🇨🇿", "الدوري التشيكي"},
            {"cro.1", "🇭🇷", "الدوري الكرواتي"},
            {"srb.1", "🇷🇸", "الدوري الصربي"},
            {"ukr.1", "🇺🇦", "الدوري الأوكراني"},
            {"pol.1", "🇵🇱", "الدوري البولندي"},
            {"cyp.1", "🇨🇾", "الدوري القبرصي"},
            {"jpn.1", "🇯🇵", "الدوري الياباني"},
            {"kor.1", "🇰🇷", "الدوري الكوري"},
            {"chn.1", "🇨🇳", "الدوري الصيني"},
            {"aus.1", "🇦🇺", "الدوري الأسترالي"},
            {"tha.1", "🇹🇭", "الدوري التايلاندي"},
            {"qat.1", "🇶🇦", "الدوري القطري"},
            {"uae.1", "🇦🇪", "الدوري الإماراتي"},
            {"irn.1", "🇮🇷", "الدوري الإيراني"},
            {"uzb.1", "🇺🇿", "الدوري الأوزبكي"},
            {"mas.1", "🇲🇾", "الدوري الماليزي"},
    };

    private TeamStanding() {
    }

    private static String[] homeLeague(String slug) {
        for (String[] one : HOME_LEAGUES) {
            if (one[0].equals(slug)) {
                return one;
            }
        }
        return null;
    }

    /** A competition between clubs of several countries, not a home league. */
    private static boolean continental(String slug) {
        return slug.startsWith("uefa.") || slug.startsWith("afc.") || slug.startsWith("fifa.") || slug.startsWith("caf.")
                || slug.startsWith("concacaf.") || slug.startsWith("conmebol.");
    }

    /** What is kept for this club in this competition, or null; never touches the network. */
    static Info cached(SharedPreferences prefs, String teamId, String competition) {
        try {
            JSONObject o = new JSONObject(prefs.getString(key(teamId, competition), "{}"));
            if (!o.has("lg")) {
                return null;
            }
            return new Info(o.optString("lg"), o.optString("lb"), o.optString("fl"), o.optBoolean("hm"), o.optInt("r"), o.optInt("p"),
                    o.optInt("w"), o.optInt("d"), o.optInt("l"), o.optString("gd"), o.optInt("pts"));
        } catch (Exception e) {
            return null;
        }
    }

    static boolean stale(SharedPreferences prefs, String teamId, String competition, long now) {
        return now - prefs.getLong(key(teamId, competition) + "_t", 0L) > Standings.REFRESH_MS;
    }

    private static String key(String teamId, String competition) {
        return "standing_" + competition + "_" + teamId;
    }

    /**
     * Looks the club up and keeps what is found, or that nothing was (not asked again for three hours). When the
     * network fails, what was kept stays, and it is tried again in ten minutes.
     */
    static Info lookup(SharedPreferences prefs, String teamId, String competition, long now) {
        Info found;
        try {
            found = find(prefs, teamId, competition, now);
        } catch (Exception failed) {
            prefs.edit().putLong(key(teamId, competition) + "_t", now - Standings.REFRESH_MS + 10L * 60000L).apply();
            return cached(prefs, teamId, competition);
        }
        SharedPreferences.Editor edit = prefs.edit().putLong(key(teamId, competition) + "_t", now);
        if (found == null) {
            edit.remove(key(teamId, competition));
        } else {
            try {
                edit.putString(key(teamId, competition), new JSONObject().put("lg", found.league).put("lb", found.label)
                        .put("fl", found.flag).put("hm", found.home).put("r", found.rank).put("p", found.played)
                        .put("w", found.won).put("d", found.drawn).put("l", found.lost).put("gd", found.difference)
                        .put("pts", found.points).toString());
            } catch (Exception error) {
                Net.warn("TeamStanding.store", error);
            }
        }
        edit.apply();
        return found;
    }

    private static Info find(SharedPreferences prefs, String teamId, String competition, long now) throws Exception {
        if (teamId == null || teamId.isEmpty()) {
            return null;
        }
        // A home league with one table: both clubs are in it.
        if (!continental(competition)) {
            Info line = fromHomeLeague(prefs, teamId, competition, now);
            if (line != null) {
                return line;
            }
        }
        // Each club in its own country's league.
        String home = homeLeagueOf(prefs, teamId, now);
        if (home.length() > 0 && !continental(home)) {
            Info line = fromHomeLeague(prefs, teamId, home, now);
            if (line != null) {
                return line;
            }
        }
        // The home league isn't in ESPN: the club's line in the competition itself (a region or a league phase).
        return fromCompetition(teamId, competition);
    }

    private static Info fromHomeLeague(SharedPreferences prefs, String teamId, String league, long now) throws Exception {
        List<Standings.Row> rows = Standings.cached(prefs, league);
        if (rows.isEmpty() || Standings.stale(prefs, league, now)) {
            rows = Standings.fetch(league);
            if (!rows.isEmpty()) {
                Standings.store(prefs, league, rows, now);
            }
        }
        for (Standings.Row row : rows) {
            if (teamId.equals(row.teamId)) {
                String[] known = homeLeague(league);
                String name = known != null ? known[2] : prefs.getString("home_league_name_" + teamId, Matches.leagueName(league));
                return new Info(league, name, known != null ? known[1] : "", true, row.rank, row.played, row.won, row.drawn, row.lost,
                        row.difference, row.points);
            }
        }
        return null;
    }

    /** ESPN's "default league" of the club, asked once a week. */
    private static String homeLeagueOf(SharedPreferences prefs, String teamId, long now) throws Exception {
        String keyLeague = "home_league_" + teamId;
        if (now - prefs.getLong(keyLeague + "_t", 0L) < LEAGUE_KEEP_MS) {
            return prefs.getString(keyLeague, "");
        }
        JSONObject team = new JSONObject(Matches.get(SITE + "all/teams/" + teamId)).optJSONObject("team");
        JSONObject league = team == null ? null : team.optJSONObject("defaultLeague");
        String slug = league == null ? "" : league.optString("slug", "");
        prefs.edit().putString(keyLeague, slug).putLong(keyLeague + "_t", now)
                .putString("home_league_name_" + teamId, league == null ? "" : league.optString("name", "")).apply();
        return slug;
    }

    private static Info fromCompetition(String teamId, String competition) throws Exception {
        JSONObject root = new JSONObject(Matches.get(TABLES + competition + "/standings"));
        JSONArray children = root.optJSONArray("children");
        for (int c = 0; children != null && c < children.length(); c++) {
            JSONObject child = children.getJSONObject(c);
            JSONObject standings = child.optJSONObject("standings");
            if (standings == null) {
                continue;
            }
            List<Standings.Row> rows = Standings.parse(new JSONObject().put("standings", standings).toString());
            for (Standings.Row row : rows) {
                if (teamId.equals(row.teamId)) {
                    String group = child.optString("name", "");
                    String part = group.contains("West") ? L10n.t(" · الغرب") : group.contains("East") ? L10n.t(" · الشرق") : "";
                    return new Info(competition, Matches.leagueShort(competition) + part, "", false, row.rank, row.played,
                            row.won, row.drawn, row.lost, row.difference, row.points);
                }
            }
        }
        return null;
    }
}
