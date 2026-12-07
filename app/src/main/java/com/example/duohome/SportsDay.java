package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * «الرياضة اليوم» (4.6.1-car): on a day without a football match in the six competitions, the centre column shows the
 * day's other sport from the same results source (ESPN) — NBA basketball, Formula 1, the big tennis events and UFC — then
 * the sports news. There is no open source for volleyball, nor for the Saudi basketball and volleyball leagues.
 */
final class SportsDay {
    static final String PREF_JSON = "sport_events";
    static final String PREF_TIME = "sport_time";
    private static final String API = "https://site.api.espn.com/apis/site/v2/sports/";

    static final class Event {
        String kind = "";
        String id = "";
        long time;
        long end;
        String state = "pre";
        String name = "";
        String place = "";
        // NBA
        String homeId = "";
        String awayId = "";
        String homeAbbr = "";
        String awayAbbr = "";
        int homeColor;
        int awayColor;
        String homeScore = "";
        String awayScore = "";
        String clock = "";
        int others;
        // Formula 1: the sessions as {name, time}
        final List<String[]> sessions = new ArrayList<>();

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject().put("k", kind).put("id", id).put("t", time).put("e", end).put("s", state)
                    .put("n", name).put("pl", place).put("hi", homeId).put("ai", awayId).put("ha", homeAbbr).put("aa", awayAbbr)
                    .put("hc", homeColor).put("ac", awayColor).put("hs", homeScore).put("as", awayScore).put("c", clock).put("o", others);
            JSONArray ss = new JSONArray();
            for (String[] s : sessions) ss.put(new JSONArray().put(s[0]).put(s[1]));
            return o.put("ss", ss);
        }

        static Event from(JSONObject o) {
            Event e = new Event();
            e.kind = o.optString("k");
            e.id = o.optString("id");
            e.time = o.optLong("t");
            e.end = o.optLong("e");
            e.state = o.optString("s", "pre");
            e.name = o.optString("n");
            e.place = o.optString("pl");
            e.homeId = o.optString("hi");
            e.awayId = o.optString("ai");
            e.homeAbbr = o.optString("ha");
            e.awayAbbr = o.optString("aa");
            e.homeColor = o.optInt("hc");
            e.awayColor = o.optInt("ac");
            e.homeScore = o.optString("hs");
            e.awayScore = o.optString("as");
            e.clock = o.optString("c");
            e.others = o.optInt("o");
            JSONArray ss = o.optJSONArray("ss");
            if (ss != null) {
                for (int i = 0; i < ss.length(); i++) {
                    JSONArray s = ss.optJSONArray(i);
                    if (s != null) e.sessions.add(new String[]{s.optString(0), s.optString(1)});
                }
            }
            return e;
        }

        boolean live() {
            return "in".equals(state);
        }

        boolean finished() {
            return "post".equals(state);
        }
    }

    private SportsDay() {
    }

    // ---------------------------------------------------------------- fetching (off the main thread)

    /** Fetches the day's events and the NBA crests; returns whether what is kept changed. */
    static boolean refresh(Context context, SharedPreferences prefs) {
        ArrayList<Event> all = new ArrayList<>();
        LinkedHashMap<String, String> logos = new LinkedHashMap<>();
        try {
            all.addAll(nba(get(API + "basketball/nba/scoreboard"), logos));
        } catch (Exception failed) {
            Net.warn("SaraSports", "nba", failed);
        }
        try {
            all.addAll(f1(get(API + "racing/f1/scoreboard")));
        } catch (Exception failed) {
            Net.warn("SaraSports", "f1", failed);
        }
        for (String t : new String[]{"atp", "wta"}) {
            try {
                all.addAll(tennis(get(API + "tennis/" + t + "/scoreboard"), t));
            } catch (Exception failed) {
                Net.warn("SaraSports", t, failed);
            }
        }
        try {
            all.addAll(ufc(get(API + "mma/ufc/scoreboard")));
        } catch (Exception failed) {
            Net.warn("SaraSports", "ufc", failed);
        }
        Matches.fetchCrests(context, logos, 12);
        JSONArray a = new JSONArray();
        for (Event e : all) {
            try {
                a.put(e.json());
            } catch (Exception quiet) {
                Quiet.log("SportsDay:129", quiet);
            }
        }
        String before = prefs.getString(PREF_JSON, "");
        if (a.length() == 0 && !before.isEmpty()) return false; // a failed fetch keeps the last day
        prefs.edit().putString(PREF_JSON, a.toString()).apply();
        return !a.toString().equals(before);
    }

    private static JSONObject get(String address) throws Exception {
        // Without a name of its own the request is turned away (403) as a robot's: Net sends the app's User-Agent.
        return new JSONObject(Net.getText(address, 6_000_000, "application/json"));
    }

    static long time(String iso) {
        if (iso == null || iso.isEmpty()) return 0L;
        try {
            // ESPN writes 2026-11-28T00:00Z (no seconds).
            String v = iso.length() == 17 && iso.endsWith("Z") ? iso.replace("Z", ":00Z") : iso;
            return java.time.Instant.parse(v).toEpochMilli();
        } catch (Exception e) {
            return NewsFeed.date(iso);
        }
    }

    private static int color(String hex, int fallback) {
        try {
            return 0xFF000000 | Integer.parseInt(hex, 16);
        } catch (Exception e) {
            return fallback;
        }
    }

    static List<Event> nba(JSONObject d, Map<String, String> logos) {
        ArrayList<Event> out = new ArrayList<>();
        JSONArray events = d.optJSONArray("events");
        if (events == null) return out;
        for (int i = 0; i < events.length(); i++) {
            JSONObject ev = events.optJSONObject(i);
            JSONArray comps = ev == null ? null : ev.optJSONArray("competitions");
            JSONObject comp = comps == null ? null : comps.optJSONObject(0);
            if (comp == null) continue;
            Event e = new Event();
            e.kind = "nba";
            e.id = "nba" + ev.optString("id");
            e.time = time(ev.optString("date"));
            JSONObject st = ev.optJSONObject("status");
            if (st != null) {
                e.state = st.optJSONObject("type") == null ? "pre" : st.optJSONObject("type").optString("state", "pre");
                int period = st.optInt("period");
                e.clock = period > 0 ? (Lang.EN ? "Q" + period : "الربع " + period) : "";
            }
            JSONArray cs = comp.optJSONArray("competitors");
            for (int k = 0; cs != null && k < cs.length(); k++) {
                JSONObject c = cs.optJSONObject(k);
                JSONObject t = c.optJSONObject("team");
                if (t == null) continue;
                String abbr = t.optString("abbreviation").toUpperCase(Locale.ROOT);
                String id = "nba-" + abbr.toLowerCase(Locale.ROOT);
                if (t.optString("logo").length() > 0) logos.put(id, t.optString("logo"));
                if ("home".equals(c.optString("homeAway"))) {
                    e.homeId = id;
                    e.homeAbbr = abbr;
                    e.homeColor = color(t.optString("color"), 0xFF1E3A5F);
                    e.homeScore = c.optString("score");
                } else {
                    e.awayId = id;
                    e.awayAbbr = abbr;
                    e.awayColor = color(t.optString("color"), 0xFF7A1F2B);
                    e.awayScore = c.optString("score");
                }
            }
            out.add(e);
        }
        return out;
    }

    static List<Event> f1(JSONObject d) {
        ArrayList<Event> out = new ArrayList<>();
        JSONArray events = d.optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject ev = events.optJSONObject(i);
            Event e = new Event();
            e.kind = "f1";
            e.id = "f1" + ev.optString("id");
            e.name = ev.optString("name");
            e.time = time(ev.optString("date"));
            e.end = time(ev.optString("endDate"));
            JSONObject circuit = ev.optJSONObject("circuit");
            if (circuit != null && circuit.optJSONObject("address") != null) {
                e.place = circuit.optJSONObject("address").optString("city");
            }
            JSONArray comps = ev.optJSONArray("competitions");
            for (int k = 0; comps != null && k < comps.length(); k++) {
                JSONObject c = comps.optJSONObject(k);
                JSONObject type = c.optJSONObject("type");
                String abbr = type == null ? "" : type.optString("abbreviation", type.optString("text"));
                e.sessions.add(new String[]{abbr, String.valueOf(time(c.optString("date")))});
                JSONObject st = c.optJSONObject("status");
                if (st != null && st.optJSONObject("type") != null && "in".equals(st.optJSONObject("type").optString("state"))) {
                    e.state = "in";
                }
            }
            out.add(e);
        }
        return out;
    }

    static List<Event> tennis(JSONObject d, String tour) {
        ArrayList<Event> out = new ArrayList<>();
        JSONArray events = d.optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject ev = events.optJSONObject(i);
            String name = ev.optString("name");
            // Only the big events: the four majors and the finals, cups and slams.
            boolean big = ev.optBoolean("major") || name.matches("(?i).*(finals|cup|slam).*");
            if (!big) continue;
            Event e = new Event();
            e.kind = tour;
            e.id = tour + ev.optString("id");
            e.name = name;
            e.time = time(ev.optString("date"));
            e.end = time(ev.optString("endDate"));
            out.add(e);
        }
        return out;
    }

    static List<Event> ufc(JSONObject d) {
        ArrayList<Event> out = new ArrayList<>();
        JSONArray events = d.optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject ev = events.optJSONObject(i);
            Event e = new Event();
            e.kind = "ufc";
            e.id = "ufc" + ev.optString("id");
            e.name = ev.optString("name");
            e.time = time(ev.optString("date"));
            JSONArray comps = ev.optJSONArray("competitions");
            JSONObject first = comps == null ? null : comps.optJSONObject(0);
            if (first != null && first.optJSONObject("venue") != null && first.optJSONObject("venue").optJSONObject("address") != null) {
                e.place = first.optJSONObject("venue").optJSONObject("address").optString("city");
            }
            out.add(e);
        }
        return out;
    }

    // ---------------------------------------------------------------- what the column shows

    static List<Event> cached(SharedPreferences prefs) {
        ArrayList<Event> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString(PREF_JSON, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Event.from(a.getJSONObject(i)));
        } catch (Exception quiet) {
            Quiet.log("SportsDay:285", quiet);
        }
        return out;
    }

    /**
     * The events worth showing now: up to two NBA games (live first, then the coming ones, then last night's results),
     * the Formula 1 weekend near, the big tennis event and UFC within a week.
     */
    static List<Event> today(SharedPreferences prefs, long now) {
        List<Event> all = cached(prefs);
        ArrayList<Event> games = new ArrayList<>();
        ArrayList<Event> rest = new ArrayList<>();
        long week = 7L * 86400000L;
        for (Event e : all) {
            switch (e.kind) {
                case "nba":
                    if (e.time > now - 16L * 3600000L && e.time < now + 24L * 3600000L) games.add(e);
                    break;
                case "f1":
                    if (e.time < now + week && (e.end == 0L ? e.time + 4L * 86400000L : e.end) > now - 6L * 3600000L) rest.add(e);
                    break;
                case "atp":
                case "wta":
                    if (e.time < now + week && (e.end == 0L ? e.time + 86400000L : e.end) > now) rest.add(e);
                    break;
                case "ufc":
                    if (e.time < now + week && e.time > now - 12L * 3600000L) rest.add(e);
                    break;
                default:
                    break;
            }
        }
        Collections.sort(games, (a, b) -> {
            int ra = a.live() ? 0 : a.finished() ? 2 : 1;
            int rb = b.live() ? 0 : b.finished() ? 2 : 1;
            if (ra != rb) return ra - rb;
            return ra == 2 ? Long.compare(b.time, a.time) : Long.compare(a.time, b.time);
        });
        ArrayList<Event> out = new ArrayList<>();
        int shownGames = Math.min(2, games.size());
        for (int i = 0; i < shownGames; i++) {
            Event g = games.get(i);
            g.others = i == shownGames - 1 ? games.size() - shownGames : 0;
            out.add(g);
        }
        Collections.sort(rest, (a, b) -> Long.compare(a.time, b.time));
        // Formula 1 next to the first game, the rest after.
        for (Event e : rest) {
            if ("f1".equals(e.kind) && !out.isEmpty()) out.add(1, e);
            else out.add(e);
        }
        return out;
    }

    // ---------------------------------------------------------------- Arabic names

    private static final Map<String, String[]> NBA = new LinkedHashMap<>();

    static {
        String[][] teams = {
                {"ATL", "أتلانتا هوكس", "هوكس"}, {"BOS", "بوسطن سلتكس", "سلتكس"}, {"BKN", "بروكلين نتس", "نتس"},
                {"CHA", "شارلوت هورنتس", "هورنتس"}, {"CHI", "شيكاغو بولز", "بولز"}, {"CLE", "كليفلاند كافالييرز", "كافالييرز"},
                {"DAL", "دالاس مافريكس", "مافريكس"}, {"DEN", "دنفر ناغتس", "ناغتس"}, {"DET", "ديترويت بيستونز", "بيستونز"},
                {"GS", "غولدن ستايت ووريرز", "ووريرز"}, {"HOU", "هيوستن روكتس", "روكتس"}, {"IND", "إنديانا بيسرز", "بيسرز"},
                {"LAC", "لوس أنجلوس كليبرز", "كليبرز"}, {"LAL", "لوس أنجلوس ليكرز", "ليكرز"}, {"MEM", "ممفيس غريزليز", "غريزليز"},
                {"MIA", "ميامي هيت", "هيت"}, {"MIL", "ميلووكي باكس", "باكس"}, {"MIN", "مينيسوتا تمبروولفز", "تمبروولفز"},
                {"NO", "نيو أورلينز بيليكانز", "بيليكانز"}, {"NY", "نيويورك نيكس", "نيكس"}, {"OKC", "أوكلاهوما سيتي ثاندر", "ثاندر"},
                {"ORL", "أورلاندو ماجيك", "ماجيك"}, {"PHI", "فيلادلفيا سفنتي سيكسرز", "سفنتي سيكسرز"}, {"PHX", "فينيكس صنز", "صنز"},
                {"POR", "بورتلاند ترايل بليزرز", "ترايل بليزرز"}, {"SAC", "ساكرامنتو كينغز", "كينغز"}, {"SA", "سان أنتونيو سبيرز", "سبيرز"},
                {"TOR", "تورونتو رابتورز", "رابتورز"}, {"UTAH", "يوتا جاز", "جاز"}, {"WSH", "واشنطن ويزاردز", "ويزاردز"},
        };
        for (String[] t : teams) NBA.put(t[0], new String[]{t[1], t[2]});
    }

    /** «نيويورك نيكس ضد ميامي هيت», or the short names when the full ones would not fit. */
    static String matchup(Event e) {
        String[] h = NBA.get(e.homeAbbr);
        String[] a = NBA.get(e.awayAbbr);
        String hf = h == null ? e.homeAbbr : h[0];
        String af = a == null ? e.awayAbbr : a[0];
        if (Lang.EN) return e.homeAbbr + " vs " + e.awayAbbr; // 4.10.0-tv
        String full = hf + " ضد " + af;
        if (full.length() <= 28) return full;
        return (h == null ? e.homeAbbr : h[1]) + " ضد " + (a == null ? e.awayAbbr : a[1]);
    }

    static String nbaName(String abbr) {
        String[] t = NBA.get(abbr);
        return t == null || Lang.EN ? abbr : t[0];
    }

    private static final String[][] GRAND_PRIX = {
            {"qatar", "قطر"}, {"saudi", "السعودية"}, {"abu dhabi", "أبوظبي"}, {"bahrain", "البحرين"}, {"australia", "أستراليا"},
            {"chin", "الصين"}, {"japan", "اليابان"}, {"miami", "ميامي"}, {"emilia", "إميليا رومانيا"}, {"monaco", "موناكو"},
            {"madrid", "مدريد"}, {"spanish", "إسبانيا"}, {"barcelona", "برشلونة"}, {"canad", "كندا"}, {"austria", "النمسا"},
            {"british", "بريطانيا"}, {"belgi", "بلجيكا"}, {"hungar", "المجر"}, {"dutch", "هولندا"}, {"ital", "إيطاليا"},
            {"azerbaijan", "أذربيجان"}, {"singapore", "سنغافورة"}, {"united states", "الولايات المتحدة"}, {"mexic", "المكسيك"},
            {"são paulo", "ساو باولو"}, {"sao paulo", "ساو باولو"}, {"brazil", "البرازيل"}, {"las vegas", "لاس فيغاس"},
    };

    /** «جائزة قطر الكبرى». */
    static String grandPrix(String name) {
        if (Lang.EN) return name == null ? "Formula 1" : name; // 4.10.0-tv
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        int gp = n.indexOf("grand prix");
        String key = gp > 0 ? n.substring(0, gp) : n;
        // The sponsor's words come first ("Qatar Airways Qatar Grand Prix"): the last match before "Grand Prix" wins.
        String best = null;
        int bestAt = -1;
        for (String[] g : GRAND_PRIX) {
            int at = key.lastIndexOf(g[0]);
            if (at > bestAt) {
                bestAt = at;
                best = g[1];
            }
        }
        return best == null ? "سباق الفورمولا ١" : "جائزة " + best + " الكبرى";
    }

    private static final String[][] CITIES = {
            {"lusail", "حلبة لوسيل · قطر"}, {"jeddah", "حلبة كورنيش جدة"}, {"abu dhabi", "حلبة ياس · أبوظبي"},
            {"yas", "حلبة ياس · أبوظبي"}, {"sakhir", "حلبة البحرين الدولية"}, {"riyadh", "الرياض"}, {"las vegas", "لاس فيغاس"},
    };

    static String place(String city) {
        if (Lang.EN) return city == null ? "" : city;
        String c = city == null ? "" : city.toLowerCase(Locale.ROOT);
        for (String[] p : CITIES) if (c.contains(p[0])) return p[1];
        return city == null ? "" : city;
    }

    static String session(String abbr) {
        String a = abbr == null ? "" : abbr.toLowerCase(Locale.ROOT);
        if (Lang.EN) {
            if (a.equals("fp1")) return "Practice 1";
            if (a.equals("fp2")) return "Practice 2";
            if (a.equals("fp3")) return "Practice 3";
            if (a.contains("sprint") && a.contains("qual") || a.equals("sq") || a.equals("ss")) return "Sprint qualifying";
            if (a.startsWith("qual")) return "Qualifying";
            if (a.contains("sprint")) return "Sprint";
            if (a.equals("race")) return "Race";
            return abbr;
        }
        if (a.equals("fp1")) return "التجارب الحرة ١";
        if (a.equals("fp2")) return "التجارب الحرة ٢";
        if (a.equals("fp3")) return "التجارب الحرة ٣";
        if (a.startsWith("qual")) return "التأهيل";
        if (a.contains("sprint") && a.contains("qual") || a.equals("sq") || a.equals("ss")) return "تأهيل السباق السريع";
        if (a.contains("sprint")) return "السباق السريع";
        if (a.equals("race")) return "السباق";
        return abbr;
    }

    private static final String[][] TENNIS = {
            {"next gen", "نهائيات الجيل القادم"}, {"atp finals", "نهائيات رابطة المحترفين"}, {"wta finals", "نهائيات رابطة المحترفات"},
            {"australian open", "أستراليا المفتوحة"}, {"roland", "رولان غاروس"}, {"french open", "رولان غاروس"},
            {"wimbledon", "ويمبلدون"}, {"us open", "أمريكا المفتوحة"}, {"davis cup", "كأس ديفيز"}, {"six kings", "بطولة الملوك الستة"},
            {"united cup", "الكأس المتحدة"}, {"billie jean", "كأس بيلي جين كينغ"},
    };

    static String tennisName(String name) {
        if (Lang.EN) return name == null ? "" : name;
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        for (String[] t : TENNIS) if (n.contains(t[0])) return t[1];
        int by = n.indexOf(" presented by");
        return by > 0 ? name.substring(0, by) : name;
    }

    /** «Adesanya vs Magomedov» from «UFC Fight Night: Adesanya vs Magomedov». */
    static String ufcBout(String name) {
        int colon = name == null ? -1 : name.indexOf(':');
        return colon > 0 ? name.substring(colon + 1).trim() : (name == null ? "" : name);
    }
}
