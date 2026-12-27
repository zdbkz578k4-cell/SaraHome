package com.example.duohome;

import android.location.Address;
import android.location.Geocoder;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * 5.9.0-car: «إلى أين؟»: places by their name, near the car (the approved mockup).
 *
 * Two services are asked at once, neither with a key: the box's own (Android's Geocoder, where the box has one) and
 * Nominatim, OpenStreetMap's free search. What both found is one list without doubles, the best fit first and then the
 * nearest by road; how far each is comes from the road service of the home's own ways, in one question.
 *
 * Nominatim is free under rules (operations.osmfoundation.org/policies/nominatim), kept here: it is asked only for words
 * the driver has sent, never while they write; once a second at most; under the home's own name; what it answered is kept
 * on the box and not asked for again; the map's credit names it; a home it turns away leaves it alone for a week and goes
 * on with the box's own search; and it can be changed for another service, or left, without a new version of the home
 * ({@link #look}).
 */
final class PlaceSearch {
    private static final String OPEN = "https://nominatim.openstreetmap.org/search";
    /** Not there while Nominatim is the one; else the address of another service of its kind, or «off». */
    private static final String INSTEAD = "https://raw.githubusercontent.com/" + CarUpdater.REPO + "/HEAD/places.txt";
    private static final String PREF_RECENT = "places_recent", PREF_REST = "places_rest", PREF_LOOKED = "places_looked", PREF_OPEN = "places_open";
    /** «Near» is a box of so many degrees round the car; and so many places at most are shown, and kept as recent. */
    private static final double NEAR = 0.45;
    private static final int MOST = 8, RECENT = 6, KEPT = 40;
    /** An answer is good for a month, for a car within so many kilometres of where it was asked. */
    private static final long KEEP_MS = 30L * 86400_000L;
    private static final double KEEP_KM = 10;

    /** One place: its name, the street and the quarter it is in, and the way to it once that is known. */
    static final class Place {
        final String name, where;
        final double lat, lng;
        /** A street, a quarter or a town: one name for much more than one spot. */
        final boolean wide;
        /** The way to it from the car; below 0 while it is not known. */
        int metres = -1, seconds = -1;
        /** When it was last driven to, for a recent one. */
        long used;
        /** The box's search gave its address only: it stands under the words it was asked for with. */
        boolean unnamed;

        Place(String name, String where, double lat, double lng, boolean wide) {
            this.name = name;
            this.where = where;
            this.lat = lat;
            this.lng = lng;
            this.wide = wide;
        }

        private JSONArray row() throws JSONException {
            return new JSONArray().put(name).put(where).put(lat).put(lng).put(wide).put(used);
        }

        private static Place of(JSONArray r) throws JSONException {
            Place p = new Place(r.getString(0), r.getString(1), r.getDouble(2), r.getDouble(3), r.getBoolean(4));
            p.used = r.optLong(5);
            return p;
        }
    }

    interface Listener {
        /**
         * The places, the best first; an empty list when there is none by that name; null when nobody answered. The same list
         * comes once more when the ways to them were known later.
         */
        void found(List<Place> places);
    }

    private final HomeActivity home;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Which search is the last one: an older one's answer is dropped. */
    private volatile int asked;
    private static long openAt;

    PlaceSearch(HomeActivity home) {
        this.home = home;
    }

    /** The page opened: once a day the home's own repository is asked whether the free search is still Nominatim. */
    void look() {
        final long now = System.currentTimeMillis();
        if (now - home.prefs.getLong(PREF_LOOKED, 0L) < 86400_000L) return;
        Net.run("places' service", () -> {
            String instead = "";
            try {
                instead = Net.text(INSTEAD, 500).trim();
            } catch (IOException e) {
                if (!"HTTP 404".equals(e.getMessage())) return;
            }
            home.prefs.edit().putLong(PREF_LOOKED, now).putString(PREF_OPEN, instead).apply();
        });
    }

    /** Looks for the words near the car; {@code live}: its place is known, so the ways to what is found are too. */
    void find(String words, double lat, double lng, boolean live, Listener told) {
        final int mine = ++asked;
        Net.run("places", () -> {
            List<Place> got = kept(words, lat, lng);
            if (got == null) {
                got = ask(mine, words, lat, lng);
                if (got != null && !got.isEmpty()) keep(words, lat, lng, got);
            }
            answer(mine, got, words, lat, lng, live, told);
        });
    }

    /** A place already known (a recent one): only the way to it is asked for. */
    void way(Place p, double lat, double lng, boolean live, Listener told) {
        final int mine = ++asked;
        final List<Place> one = new ArrayList<>();
        one.add(p);
        Net.run("places", () -> answer(mine, one, p.name, lat, lng, live, told));
    }

    /** The page is closed: whatever is still on its way is not wanted. */
    void forget() {
        asked++;
    }

    private void answer(int mine, List<Place> got, String words, double lat, double lng, boolean live, Listener told) {
        if (mine != asked) return;
        if (got == null || got.isEmpty() || !live) {
            main.post(() -> {
                if (mine == asked) told.found(got);
            });
            return;
        }
        // The list is not held back by a service that is silent: what it says later is written beside the places as they stand.
        final boolean[] without = new boolean[1];
        final FutureTask<int[][]> ways = new FutureTask<>(() -> ways(got, lat, lng));
        new Thread(() -> {
            ways.run();
            final int[][] late = wait("places' ways", ways, 0);
            main.post(() -> {
                if (late == null || mine != asked || !without[0]) return;
                far(got, late);
                told.found(got);
            });
        }, "SaraWays").start();
        final int[][] known = wait("places' ways", ways, 5500);
        far(got, known);
        order(got, words, lat, lng);
        main.post(() -> {
            if (mine != asked) return;
            without[0] = known == null;
            told.found(got);
        });
    }

    /** The answer of a question asked beside this one, or null when it does not come in time. */
    private static <T> T wait(String what, FutureTask<T> own, long ms) {
        try {
            return own.get(ms, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            Net.warn(what, e);
            return null;
        }
    }

    // ---------------------------------------------------------------- the two services

    private List<Place> ask(int mine, String words, double lat, double lng) {
        // The box's own search has no time limit: it gets a thread of its own, and is waited for only so long.
        FutureTask<List<Place>> own = new FutureTask<>(() -> askBox(words, lat, lng));
        new Thread(own, "SaraPlaces").start();
        List<Place> open = askOpen(mine, words, lat, lng, own);
        List<Place> box = wait("places of the box", own, open == null || open.isEmpty() ? 11_000 : 2500);
        if (open == null && box == null) return null;
        return merge(open, box, words, lat, lng);
    }

    /** Android's own search, which most boxes have from Google; null when this one has none or it did not answer. */
    @SuppressWarnings("deprecation")
    private List<Place> askBox(String words, double lat, double lng) throws IOException {
        if (!Geocoder.isPresent()) return null;
        Geocoder g = new Geocoder(home, L10n.dateLocale().stripExtensions()); // «ar»: the wish for its digits is ours alone
        List<Address> rows;
        try {
            rows = near(g, words, lat, lng);
        } catch (IOException e) {
            // Google's first connection may take longer than the five seconds it gives itself: once more, if there is internet.
            ConnectivityManager net = home.getSystemService(ConnectivityManager.class);
            if (net == null || net.getActiveNetwork() == null) throw e;
            rows = near(g, words, lat, lng);
        }
        boolean near = rows != null && !rows.isEmpty();
        if (!near) rows = g.getFromLocationName(words, 5);
        List<Place> out = new ArrayList<>();
        if (rows == null) return out;
        String country = Places.country(home.prefs);
        for (Address a : rows) {
            if (!a.hasLatitude() || !a.hasLongitude()) continue;
            double km = Places.distanceKm(lat, lng, a.getLatitude(), a.getLongitude());
            if (km > 3000) continue; // «كارفور»: a town in Haiti
            Place p = ofBox(words, some(a.getFeatureName()), some(a.getSubThoroughfare()), some(a.getThoroughfare()), some(a.getSubLocality()),
                    first(a.getLocality(), a.getSubAdminArea(), a.getAdminArea()), a.getMaxAddressLineIndex() >= 0 ? some(a.getAddressLine(0)) : "",
                    a.getLatitude(), a.getLongitude(), km > 40,
                    near || country.equalsIgnoreCase(a.getCountryCode()));
            if (p != null) out.add(p);
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private static List<Address> near(Geocoder g, String words, double lat, double lng) throws IOException {
        return g.getFromLocationName(words, MOST, lat - NEAR, lng - NEAR, lat + NEAR, lng + NEAR);
    }

    /**
     * One answer of the box's search as a place, or null when it is not what was asked for. Of many a place it gives the
     * address alone («مول العرب»: طريق المدينة المنورة، النزهة): it then stands under the words themselves. {@code here}: it is
     * near the car or in its country; elsewhere the search makes do with a part of the words («مطعم الملك»: a street in Egypt).
     */
    static Place ofBox(String words, String name, String number, String road, String quarter, String town, String line,
                       double la, double lo, boolean far, boolean here) {
        // A building may have its number for a name, a code («C6C4+64W») or the short address of the Saudi post («JCAB8231»).
        boolean code = name.matches("\\d.*|.*\\+.*|[A-Z]{4}\\d{4}.*"), building = code || !number.isEmpty();
        if (name.isEmpty() || code) name = first(road, quarter, line.split("[,،]")[0].trim());
        if (name.isEmpty()) return null;
        String all = name + " " + line, loose = looser(words);
        boolean unnamed = fit(all, words) > 2 && (loose == null || fit(all, loose) > 2);
        if (unnamed) {
            // A town, or the street or the quarter that is in the words themselves, is not the place asked for.
            if (!here || !building && (road.isEmpty() && quarter.isEmpty() || part(name, words) || part(road, words) || part(quarter, words))) return null;
            name = words;
        }
        Place p = new Place(name, where(name, road, quarter, town, far), la, lo, name.equals(road) || name.equals(quarter) || name.equals(town));
        p.unnamed = unnamed;
        return p;
    }

    /** Whether a name is no more than a part of the words: «شارع فلسطين» for «مدرسة شارع فلسطين». */
    private static boolean part(String name, String words) {
        String of = " " + key(words) + " ";
        boolean any = false;
        for (String w : key(name).split(" ")) {
            if (w.isEmpty() || w.matches("شارع|طريق|حي|st|street|rd|road|district")) continue;
            if (!of.contains(" " + w + " ")) return false;
            any = true;
        }
        return any;
    }

    /** Nominatim: near the car first, then with looser words, then anywhere in the country; null when it did not answer. */
    private List<Place> askOpen(int mine, String words, double lat, double lng, FutureTask<List<Place>> own) {
        String service = home.prefs.getString(PREF_OPEN, "");
        if (service.isEmpty()) service = OPEN;
        if (service.equals("off") || home.prefs.getLong(PREF_REST, 0L) > System.currentTimeMillis()) return null;
        service += "?format=jsonv2&addressdetails=1&limit=12&accept-language=" + (L10n.isEnglish() ? "en" : "ar") + "&q=";
        String near = String.format(Locale.US, "&bounded=1&viewbox=%.2f,%.2f,%.2f,%.2f", lng - NEAR, lat + NEAR, lng + NEAR, lat - NEAR);
        String country = Places.country(home.prefs).toLowerCase(Locale.ROOT), loose = looser(words);
        String[][] tries = {{words, near}, {loose, near}, {words, country.isEmpty() ? "" : "&countrycodes=" + country}};
        List<Place> got = null;
        for (String[] t : tries) {
            if (t[0] == null) continue;
            if (mine != asked) return null;
            if (got != null && own.isDone()) {
                List<Place> box = wait("places of the box", own, 0);
                if (box != null && !box.isEmpty()) break; // the box found it: the free service is not asked again
            }
            try {
                turn();
                got = parse(Net.text(service + URLEncoder.encode(t[0], "UTF-8") + t[1], 512 * 1024, "application/json"), lat, lng);
                if (!got.isEmpty()) break;
            } catch (IOException | JSONException | InterruptedException e) {
                Net.warn("places", e);
                String why = String.valueOf(e.getMessage());
                if (why.equals("HTTP 403") || why.equals("HTTP 429")) {
                    home.prefs.edit().putLong(PREF_REST, System.currentTimeMillis() + 7 * 86400_000L).apply();
                }
                break;
            }
        }
        return got;
    }

    /** Waits until a second has passed since the free service was last asked. */
    private static synchronized void turn() throws InterruptedException {
        long wait = openAt == 0 ? 0 : openAt + 1100L - SystemClock.elapsedRealtime();
        if (wait > 0) Thread.sleep(wait);
        openAt = SystemClock.elapsedRealtime();
    }

    /** Nominatim's answer (jsonv2). */
    static List<Place> parse(String json, double lat, double lng) throws JSONException {
        JSONArray rows = new JSONArray(json);
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.getJSONObject(i), a = r.optJSONObject("address");
            if (a == null) a = new JSONObject();
            String name = word(r, "name"), road = word(a, "road"), kind = word(r, "category");
            if (name.isEmpty()) name = road;
            if (name.isEmpty()) continue;
            double la = Double.parseDouble(r.getString("lat")), lo = Double.parseDouble(r.getString("lon"));
            boolean far = Places.distanceKm(lat, lng, la, lo) > 40;
            String town = word(a, "city", "town", "village", "municipality", "county");
            if (far && (town.isEmpty() || town.equals(name))) town = word(a, "state");
            out.add(new Place(name, where(name, road, word(a, "neighbourhood", "quarter", "suburb", "city_district"), town, far), la, lo,
                    kind.equals("highway") || kind.equals("place") || kind.equals("boundary") || kind.equals("landuse")));
        }
        return out;
    }

    // ---------------------------------------------------------------- one list of both

    /** What both found, without doubles: of two answers for one place, the one that says more of where it is. */
    static List<Place> merge(List<Place> open, List<Place> box, String words, double lat, double lng) {
        List<Place> all = new ArrayList<>(), out = new ArrayList<>();
        if (open != null) all.addAll(open);
        if (box != null) all.addAll(box);
        // An address stands for a place that nobody knows by its name, not beside it.
        for (Place p : new ArrayList<>(all)) {
            if (!p.unnamed && fit(p.name, words) < 3) all.removeIf(q -> q.unnamed);
            else if (!p.unnamed) all.removeIf(q -> q.unnamed && Places.distanceKm(p.lat, p.lng, q.lat, q.lng) < 0.4);
        }
        order(all, words, lat, lng);
        for (Place p : all) {
            int twin = -1;
            for (int i = 0; i < out.size(); i++) {
                if (same(p, out.get(i))) twin = i;
            }
            if (twin >= 0) {
                if (p.where.length() > out.get(twin).where.length()) out.set(twin, p);
            } else if (out.size() < MOST) {
                out.add(p);
            }
        }
        return out;
    }

    /** One place given twice: under one name, or one name in the other on the same spot. */
    static boolean same(Place p, Place q) {
        double km = Places.distanceKm(p.lat, p.lng, q.lat, q.lng);
        String a = key(p.name), b = key(q.name);
        return a.equals(b) ? km < (p.wide || q.wide ? 10 : 0.5) : km < 0.1 && (a.contains(b) || b.contains(a));
    }

    /** The best fit first, then the one soonest reached (as the crow flies while the ways are not known). */
    private static void order(List<Place> list, String words, double lat, double lng) {
        list.sort((p, q) -> {
            int by = Integer.compare(fit(p.name, words), fit(q.name, words));
            return by != 0 ? by : Double.compare(far(p, lat, lng), far(q, lat, lng));
        });
    }

    private static double far(Place p, double lat, double lng) {
        return p.seconds >= 0 ? p.seconds : Places.distanceKm(lat, lng, p.lat, p.lng) * 75; // some 48 km an hour
    }

    /**
     * How a name answers the words: 0 it is them, 1 it begins with them, 2 it has them all, 3 it was found by another name.
     * One word is of a kind, and any of its kind will do («مول»: the nearest first); with its article it is the one known by
     * it («المطار»: the airport before a station that has the airport in its name).
     */
    static int fit(String name, String words) {
        String n = " " + key(name), w = key(words);
        if (n.equals(" " + w)) return 0;
        String[] parts = w.split(" ");
        if ((parts.length > 1 || words.trim().startsWith("ال")) && n.startsWith(" " + w)) return 1;
        for (String part : parts) {
            if (!n.contains(" " + part)) return 3;
        }
        return 2;
    }

    /** A name as it is compared: «مطار الملك عبد العزيز» and «مطار الملك عبدالعزيز», «الصفا» and «الصفاء» are one. */
    static String key(String s) {
        StringBuilder b = new StringBuilder();
        for (String t : RadioPage.plain(s).split("[^\\p{L}\\p{N}]+")) {
            String of = t.startsWith("عبدال") ? "عبد" : "";
            t = t.substring(of.length());
            t = of + (t.startsWith("ال") && t.length() > 4 ? t.substring(2) : t);
            if (t.length() > 2 && t.endsWith("ء")) t = t.substring(0, t.length() - 1);
            if (t.isEmpty()) continue;
            boolean joined = b.length() >= 3 && b.substring(b.length() - 3).equals("عبد") && (b.length() == 3 || b.charAt(b.length() - 4) == ' ');
            if (b.length() > 0 && !joined) b.append(' ');
            b.append(t);
        }
        return b.toString();
    }

    /** «حي الصفا» is «الصفا» on the map, and «المطار» is a «مطار»; null when the words have nothing to drop. */
    static String looser(String words) {
        String w = words.trim();
        if (w.startsWith("حي ")) return w.substring(3).trim();
        return w.startsWith("ال") && w.length() > 4 && w.indexOf(' ') < 0 ? w.substring(2) : null;
    }

    /** «طريق الأمير ماجد، حي الفيحاء»; with the town when it is far from the car, or when nothing else is known. */
    private static String where(String name, String road, String quarter, String town, boolean far) {
        List<String> parts = new ArrayList<>();
        if (!road.isEmpty() && !road.equals(name)) parts.add(road);
        if (!quarter.isEmpty() && !quarter.equals(name)) parts.add(arabic(quarter) && quarter.indexOf(' ') < 0 ? "حي " + quarter : quarter);
        if (!town.isEmpty() && !town.equals(name) && (far || parts.isEmpty())) parts.add(town);
        return String.join(L10n.isEnglish() ? ", " : "، ", parts);
    }

    private static boolean arabic(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) >= 0x0621 && s.charAt(i) <= 0x064A) return true;
        }
        return false;
    }

    private static String word(JSONObject from, String... names) {
        for (String n : names) {
            String s = from.isNull(n) ? "" : from.optString(n).trim();
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    /** Without what the box's search leaves at a name's end («طريق الملك عبدالعزيز،», «شارع الكيال، حي»). */
    private static String some(String s) {
        return s == null ? "" : s.trim().replaceAll("([,،]\\s*حي)?[\\s,،]*$", "");
    }

    private static String first(String... words) {
        for (String s : words) {
            if (!some(s).isEmpty()) return some(s);
        }
        return "";
    }

    // ---------------------------------------------------------------- how far each is

    /** The metres and the seconds to each place by road, in one question; null when nobody answers it. */
    private static int[][] ways(List<Place> list, double lat, double lng) {
        StringBuilder at = new StringBuilder(String.format(Locale.US, "%.5f,%.5f", lng, lat));
        for (Place p : list) at.append(String.format(Locale.US, ";%.5f,%.5f", p.lng, p.lat));
        boolean silent = false;
        for (String server : NavGuide.servers()) {
            try {
                JSONObject r = new JSONObject(new String(Net.bytes(server.replace("/route/", "/table/") + at
                        + "?sources=0&annotations=duration,distance", 5000, 6000, 256 * 1024), StandardCharsets.UTF_8));
                JSONArray s = r.getJSONArray("durations").getJSONArray(0), m = r.getJSONArray("distances").getJSONArray(0);
                int[][] known = new int[list.size()][];
                for (int i = 0; i < known.length; i++) {
                    if (!s.isNull(i + 1) && !m.isNull(i + 1)) {
                        known[i] = new int[]{(int) Math.round(m.getDouble(i + 1)), (int) Math.round(s.getDouble(i + 1))};
                    }
                }
                if (silent) NavGuide.answers(server);
                return known;
            } catch (IOException | JSONException e) {
                Net.warn("places' ways", e);
                silent = NavGuide.silent(e);
            }
        }
        return null;
    }

    private static void far(List<Place> list, int[][] known) {
        for (int i = 0; known != null && i < known.length; i++) {
            if (known[i] == null) continue;
            list.get(i).metres = known[i][0];
            list.get(i).seconds = known[i][1];
        }
    }

    // ---------------------------------------------------------------- what is kept on the box

    /** The places last driven to, the newest first. */
    List<Place> recent() {
        List<Place> out = new ArrayList<>();
        try {
            JSONArray rows = new JSONArray(home.prefs.getString(PREF_RECENT, "[]"));
            for (int i = 0; i < rows.length(); i++) out.add(Place.of(rows.getJSONArray(i)));
        } catch (JSONException e) {
            Net.warn("recent places", e);
        }
        return out;
    }

    /** The driver goes there now. */
    void driven(Place p) {
        List<Place> list = recent();
        for (Iterator<Place> i = list.iterator(); i.hasNext(); ) {
            if (same(i.next(), p)) i.remove();
        }
        Place now = new Place(p.name, p.where, p.lat, p.lng, p.wide);
        now.used = NetClock.now();
        list.add(0, now);
        try {
            JSONArray rows = new JSONArray();
            for (int i = 0; i < Math.min(RECENT, list.size()); i++) rows.put(list.get(i).row());
            home.prefs.edit().putString(PREF_RECENT, rows.toString()).apply();
        } catch (JSONException e) {
            Net.warn("recent places", e);
        }
    }

    private File file() {
        return new File(home.getFilesDir(), "places.json");
    }

    private JSONObject readKept() {
        try {
            if (file().exists()) return new JSONObject(new String(Files.readAllBytes(file().toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            Net.warn("places kept", e);
        }
        return new JSONObject();
    }

    private static String keptAs(String words) {
        return (L10n.isEnglish() ? "en " : "ar ") + RadioPage.plain(words);
    }

    /** What these words found here before, or null. */
    private synchronized List<Place> kept(String words, double lat, double lng) {
        JSONObject e = readKept().optJSONObject(keptAs(words));
        if (e == null || System.currentTimeMillis() - e.optLong("at") > KEEP_MS
                || Places.distanceKm(lat, lng, e.optDouble("lat"), e.optDouble("lng")) > KEEP_KM) return null;
        List<Place> out = new ArrayList<>();
        try {
            JSONArray rows = e.getJSONArray("places");
            for (int i = 0; i < rows.length(); i++) out.add(Place.of(rows.getJSONArray(i)));
        } catch (JSONException x) {
            Net.warn("places kept", x);
            return null;
        }
        return out;
    }

    private synchronized void keep(String words, double lat, double lng, List<Place> places) {
        JSONObject all = readKept();
        try {
            JSONArray rows = new JSONArray();
            for (Place p : places) rows.put(p.row());
            all.remove(keptAs(words));
            while (all.length() >= KEPT) {
                String oldest = null;
                for (Iterator<String> i = all.keys(); i.hasNext(); ) {
                    String k = i.next();
                    if (oldest == null || all.getJSONObject(k).optLong("at") < all.getJSONObject(oldest).optLong("at")) oldest = k;
                }
                all.remove(oldest);
            }
            all.put(keptAs(words), new JSONObject().put("at", System.currentTimeMillis()).put("lat", lat).put("lng", lng).put("places", rows));
            Files.write(file().toPath(), all.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            Net.warn("places kept", e);
        }
    }
}
