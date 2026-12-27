package com.example.duohome;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 5.9.0-car: the tables of the six competitions (the approved mockup «ناديك أولًا»), from the same service as the matches
 * and only when the page asks for one; it is asked for again after an hour. The last ones are kept on the box. Their
 * clubs are also the ones the driver chooses the own club from.
 */
final class LeagueTables {
    private static final String SERVICE = "https://site.api.espn.com/apis/v2/sports/soccer/";
    private static final long HOUR = 3_600_000L, RETRY = 15_000L;

    static final class Row {
        Matches.Club club;
        int rank, played, points;
        /** Goals for less goals against, with its sign: «+33». */
        String ahead;
    }

    /** The whole of a competition, or one of its regions (the Asian one has two). */
    static final class Group {
        final String name;
        final List<Row> rows;

        Group(String name, List<Row> rows) {
            this.name = name;
            this.rows = rows;
        }
    }

    private final Context context;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());

    // The screen's thread only.
    private final List<List<Group>> tables = new ArrayList<>();
    private final long[] readAt = new long[Matches.SLUGS.length];
    private final long[] askAgain = new long[Matches.SLUGS.length];
    private final boolean[] failed = new boolean[Matches.SLUGS.length];

    LeagueTables(Context context, Runnable changed) {
        this.context = context;
        this.changed = changed;
        for (int i = 0; i < Matches.SLUGS.length; i++) tables.add(null);
        Net.run("the tables kept", () -> {
            final List<List<Group>> kept = new ArrayList<>();
            final long[] at = new long[Matches.SLUGS.length];
            readKept(kept, at);
            main.post(() -> {
                for (int i = 0; i < kept.size(); i++) {
                    if (tables.get(i) != null) continue;
                    tables.set(i, kept.get(i));
                    readAt[i] = at[i];
                }
            });
        });
    }

    /** The competition's table, or null while it is not here: it is asked for, and {@code changed} runs once it came. */
    List<Group> of(int league) {
        long now = NetClock.now(), up = SystemClock.elapsedRealtime();
        if ((tables.get(league) == null || Math.abs(now - readAt[league]) > HOUR) && up >= askAgain[league]) {
            askAgain[league] = up + RETRY;
            Net.run("a table", () -> read(league, now));
        }
        return tables.get(league);
    }

    /** It was asked for and did not come; the page asks again every few seconds while it waits for it. */
    boolean failed(int league) {
        return failed[league];
    }

    /** The own league of a club: the first whose table has it, a country's before the continents'; -1 while none has. */
    int leagueOf(String club) {
        for (int league : new int[]{0, 1, 2, 5, 3, 4}) {
            if (tables.get(league) == null) continue;
            for (Group g : tables.get(league)) for (Row r : g.rows) if (r.club.id.equals(club)) return league;
        }
        return -1;
    }

    private void read(int league, long now) {
        List<Group> got = null;
        try {
            got = parse(new JSONObject(Net.text(SERVICE + Matches.SLUGS[league] + "/standings", 4_000_000)));
        } catch (Exception | OutOfMemoryError e) {
            Net.warn("table " + Matches.SLUGS[league], e);
        }
        final List<Group> table = got == null || got.isEmpty() ? null : got;
        main.post(() -> {
            failed[league] = table == null;
            if (table != null) {
                tables.set(league, table);
                readAt[league] = now;
                final List<List<Group>> all = new ArrayList<>(tables);
                final long[] at = readAt.clone();
                Net.run("the tables kept", () -> keep(all, at));
            } else {
                askAgain[league] = SystemClock.elapsedRealtime() + RETRY;
                main.postDelayed(changed, RETRY + 100L);
            }
            changed.run();
        });
    }

    private static List<Group> parse(JSONObject answer) throws JSONException {
        List<Group> out = new ArrayList<>();
        JSONArray groups = answer.getJSONArray("children");
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.getJSONObject(i);
            JSONArray entries = g.getJSONObject("standings").getJSONArray("entries");
            List<Row> rows = new ArrayList<>();
            for (int k = 0; k < entries.length(); k++) {
                JSONObject entry = entries.getJSONObject(k), t = entry.getJSONObject("team");
                JSONArray logos = t.optJSONArray("logos"), stats = entry.getJSONArray("stats");
                Row r = new Row();
                String name = t.getString("displayName");
                r.club = new Matches.Club(t.getString("id"), name, t.optString("shortDisplayName", name),
                        logos == null || logos.length() == 0 ? "" : logos.getJSONObject(0).optString("href"), 0xFF64748B, 0xFF94A3B8);
                r.ahead = "";
                for (int s = 0; s < stats.length(); s++) {
                    JSONObject stat = stats.getJSONObject(s);
                    switch (stat.optString("name")) {
                        case "rank": r.rank = stat.optInt("value"); break;
                        case "gamesPlayed": r.played = stat.optInt("value"); break;
                        case "points": r.points = stat.optInt("value"); break;
                        case "pointDifferential": r.ahead = stat.optString("displayValue"); break;
                        default: break;
                    }
                }
                rows.add(r);
            }
            rows.sort(Comparator.comparingInt(r -> r.rank));
            if (!rows.isEmpty()) out.add(new Group(g.optString("name"), rows));
        }
        out.sort(Comparator.comparing(g -> !g.name.startsWith("West"))); // Asia's west first: the Saudi clubs are there
        return out;
    }

    // ================================================================ what is kept on the box

    private File file() {
        return new File(context.getFilesDir(), "tables.json");
    }

    private void keep(List<List<Group>> all, long[] at) {
        try {
            JSONArray out = new JSONArray();
            for (int i = 0; i < all.size(); i++) {
                JSONArray groups = new JSONArray();
                if (all.get(i) != null) for (Group g : all.get(i)) {
                    JSONArray rows = new JSONArray();
                    for (Row r : g.rows) {
                        rows.put(new JSONArray().put(r.club.id).put(r.club.name).put(r.club.small).put(r.club.crest).put(r.rank).put(r.played).put(r.ahead).put(r.points));
                    }
                    groups.put(new JSONArray().put(g.name).put(rows));
                }
                out.put(new JSONArray().put(at[i]).put(groups));
            }
            Matches.write(file(), out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Net.warn("tables kept", e);
        }
    }

    private void readKept(List<List<Group>> out, long[] at) {
        if (!file().exists()) return;
        try {
            JSONArray all = new JSONArray(new String(Files.readAllBytes(file().toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < at.length; i++) {
                JSONArray groups = all.getJSONArray(i).getJSONArray(1);
                List<Group> table = new ArrayList<>();
                for (int k = 0; k < groups.length(); k++) {
                    JSONArray rows = groups.getJSONArray(k).getJSONArray(1);
                    List<Row> list = new ArrayList<>();
                    for (int n = 0; n < rows.length(); n++) {
                        JSONArray one = rows.getJSONArray(n);
                        Row r = new Row();
                        r.club = new Matches.Club(one.getString(0), one.getString(1), one.getString(2), one.getString(3), 0xFF64748B, 0xFF94A3B8);
                        r.rank = one.getInt(4);
                        r.played = one.getInt(5);
                        r.ahead = one.getString(6);
                        r.points = one.getInt(7);
                        list.add(r);
                    }
                    table.add(new Group(groups.getJSONArray(k).getString(0), list));
                }
                at[i] = all.getJSONArray(i).getLong(0);
                out.add(table.isEmpty() ? null : table);
            }
        } catch (JSONException | IOException e) {
            Net.warn("tables kept", e);
            out.clear();
        }
    }
}
