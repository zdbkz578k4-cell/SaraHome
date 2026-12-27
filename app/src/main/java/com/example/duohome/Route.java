package com.example.duohome;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 5.7.0-car: a way to a place, as the open routing service (OSRM) gives it: its line point by point, how far each
 * point is from the start, and the turns on it. Knows where on the way a car is ({@link #find}).
 */
final class Route {

    /** A turn on the way, in OsmAnd's kinds (OsmAndLink), so the card's strip draws both the same. */
    static final class Step {
        /** Metres from the start of the way. */
        final double at;
        final int type;
        final int exit;
        final String street;
        /** It leaves the road by one of its exits. */
        final boolean leaves;

        Step(double at, int type, int exit, String street, boolean leaves) {
            this.at = at;
            this.type = type;
            this.exit = exit;
            this.street = street;
            this.leaves = leaves;
        }
    }

    /** A place on the way: metres gone, metres off the line, and the point on the line itself. */
    static final class Spot {
        double gone;
        double off = Double.MAX_VALUE;
        double lat;
        double lng;
        double bearing;
        int leg;
    }

    final double[] lat;
    final double[] lng;
    /** Metres from the start, for each point. */
    final double[] at;
    /** Seconds from the start, for each point. */
    private final double[] time;
    final List<Step> steps;
    /** The street the way ends on, or null. */
    final String end;

    private Route(double[] lat, double[] lng, double[] at, double[] time, List<Step> steps, String end) {
        this.lat = lat;
        this.lng = lng;
        this.at = at;
        this.time = time;
        this.steps = steps;
        this.end = end;
    }

    double metres() {
        return at[at.length - 1];
    }

    /** The driving time left from {@code gone} metres on. */
    int secondsLeft(double gone) {
        int i = leg(gone);
        double part = at[i + 1] > at[i] ? (gone - at[i]) / (at[i + 1] - at[i]) : 0;
        double done = time[i] + (time[i + 1] - time[i]) * Math.max(0, Math.min(1, part));
        return (int) Math.round(time[time.length - 1] - done);
    }

    /** The next turn after {@code gone} metres, or null when only the end is left. */
    Step next(double gone) {
        for (Step s : steps) {
            if (s.at > gone + 6) return s;
        }
        return null;
    }

    private int leg(double gone) {
        int lo = 0, hi = at.length - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (at[mid] <= gone) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    // ---------------------------------------------------------------- where the car is on it

    /**
     * The car's place on the way. Looked for near the last one first, then on the whole way. A part of the way that
     * runs against the car's direction (the road's other side) counts as farther. {@code heading} below 0: not known.
     */
    Spot find(double carLat, double carLng, double heading, Spot last) {
        if (last != null) {
            Spot near = find(carLat, carLng, heading, Math.max(0, last.gone - 60), last.gone + 600);
            if (near.off < 35) return near;
        }
        return find(carLat, carLng, heading, 0, metres());
    }

    private Spot find(double carLat, double carLng, double heading, double from, double to) {
        Spot best = new Spot();
        double bestCost = Double.MAX_VALUE;
        double kx = 111320 * Math.cos(Math.toRadians(carLat)), ky = 110574;
        for (int i = leg(from); i < at.length - 1 && at[i] <= to; i++) {
            double ax = (lng[i] - carLng) * kx, ay = (lat[i] - carLat) * ky;
            double bx = (lng[i + 1] - carLng) * kx, by = (lat[i + 1] - carLat) * ky;
            double dx = bx - ax, dy = by - ay, len = dx * dx + dy * dy;
            double t = len > 0 ? Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len)) : 0;
            double x = ax + dx * t, y = ay + dy * t;
            double off = Math.sqrt(x * x + y * y);
            double way = (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;
            double cost = off;
            if (heading >= 0 && len > 0 && Math.abs(((way - heading + 540) % 360) - 180) > 100) cost += 40;
            if (cost < bestCost) {
                bestCost = cost;
                best.off = off;
                best.gone = at[i] + (at[i + 1] - at[i]) * t;
                best.lat = lat[i] + (lat[i + 1] - lat[i]) * t;
                best.lng = lng[i] + (lng[i + 1] - lng[i]) * t;
                best.bearing = way;
                best.leg = i;
            }
        }
        return best;
    }

    static double metresBetween(double aLat, double aLng, double bLat, double bLng) {
        double x = (bLng - aLng) * 111320 * Math.cos(Math.toRadians((aLat + bLat) / 2)), y = (bLat - aLat) * 110574;
        return Math.sqrt(x * x + y * y);
    }

    /** What is left of the way from a place on it, as a GeoJSON line for the map. */
    String line(Spot from) {
        StringBuilder b = new StringBuilder(at.length * 20 + 80);
        b.append("{\"type\":\"LineString\",\"coordinates\":[");
        int first = 0;
        if (from != null) {
            point(b, from.lng, from.lat);
            first = from.leg + 1;
        }
        for (int i = first; i < at.length; i++) {
            if (b.charAt(b.length() - 1) == ']') b.append(',');
            point(b, lng[i], lat[i]);
        }
        return b.append("]}").toString();
    }

    private static void point(StringBuilder b, double x, double y) {
        b.append('[').append(Math.round(x * 1e6) / 1e6).append(',').append(Math.round(y * 1e6) / 1e6).append(']');
    }

    // ---------------------------------------------------------------- reading the service's answer

    /** Reads OSRM's answer (steps=true, geometries=polyline6). Throws when it holds no way. */
    static Route parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        if (!"Ok".equals(o.optString("code"))) throw new JSONException("no way: " + o.optString("code"));
        JSONArray legs = o.getJSONArray("routes").getJSONObject(0).getJSONArray("legs");
        List<double[]> pts = new ArrayList<>(); // lat, lng, metres, seconds
        List<Step> turns = new ArrayList<>();
        String end = null;
        double seconds = 0;
        for (int l = 0; l < legs.length(); l++) {
            JSONArray steps = legs.getJSONObject(l).getJSONArray("steps");
            for (int i = 0; i < steps.length(); i++) {
                JSONObject s = steps.getJSONObject(i);
                List<double[]> part = decode(s.getString("geometry"));
                for (double[] p : part) add(pts, p, seconds);
                int size = pts.size();
                // The time of the step, spread over its own points by their distance.
                double took = s.optDouble("duration", 0);
                int first = size - 1;
                while (first > 0 && pts.get(first)[3] == seconds) first--;
                if (size > 0 && took > 0) {
                    double a = pts.get(first)[2], b = pts.get(size - 1)[2];
                    for (int k = first + 1; k < size; k++) {
                        double[] p = pts.get(k);
                        p[3] = seconds + (b > a ? took * (p[2] - a) / (b - a) : took);
                    }
                }
                double start = part.isEmpty() ? (size > 0 ? pts.get(size - 1)[2] : 0) : at(pts, part.get(0));
                seconds += took;
                String street = street(s);
                JSONObject m = s.getJSONObject("maneuver");
                String type = m.optString("type");
                if (type.equals("arrive")) {
                    end = street != null ? street : end;
                    continue;
                }
                int kind = kind(type, m.optString("modifier"));
                if (kind == 0) continue;
                if ((type.equals("roundabout") || type.equals("rotary")) && i + 1 < steps.length()) {
                    // The street the roundabout is left on is named by its exit.
                    JSONObject after = steps.getJSONObject(i + 1);
                    if (after.getJSONObject("maneuver").optString("type").startsWith("exit ")) street = street(after);
                }
                turns.add(new Step(start, kind, m.optInt("exit", 0), street, type.equals("off ramp")));
            }
        }
        if (pts.size() < 2) throw new JSONException("no way: empty");
        int n = pts.size();
        double[] la = new double[n], ln = new double[n], at = new double[n], tm = new double[n];
        for (int i = 0; i < n; i++) {
            double[] p = pts.get(i);
            la[i] = p[0];
            ln[i] = p[1];
            at[i] = p[2];
            tm[i] = i > 0 ? Math.max(p[3], tm[i - 1]) : p[3];
        }
        return new Route(la, ln, at, tm, turns, end);
    }

    private static void add(List<double[]> pts, double[] p, double seconds) {
        double gone = 0;
        if (!pts.isEmpty()) {
            double[] last = pts.get(pts.size() - 1);
            double d = metresBetween(last[0], last[1], p[0], p[1]);
            if (d < 0.05) return;
            gone = last[2] + d;
        }
        pts.add(new double[]{p[0], p[1], gone, seconds});
    }

    /** Metres to a point already on the list, looked for from its end. */
    private static double at(List<double[]> pts, double[] p) {
        for (int i = pts.size() - 1; i >= 0; i--) {
            double[] q = pts.get(i);
            if (metresBetween(q[0], q[1], p[0], p[1]) < 0.05) return q[2];
        }
        return pts.isEmpty() ? 0 : pts.get(pts.size() - 1)[2];
    }

    /** The street's name, else its number, else what its signs say. */
    private static String street(JSONObject step) {
        for (String key : new String[]{"name", "ref", "destinations"}) {
            String v = step.optString(key, "").trim();
            if (v.isEmpty()) continue;
            int cut = v.indexOf(';');
            if (key.equals("destinations")) {
                if (v.indexOf(':') >= 0) v = v.substring(v.indexOf(':') + 1).trim();
                cut = v.indexOf(',');
            }
            return cut > 0 ? v.substring(0, cut).trim() : v;
        }
        return null;
    }

    /** OSRM's manoeuvre in OsmAnd's kinds; 0 for one with nothing to do (the road only changes its name). */
    static int kind(String type, String modifier) {
        switch (type) {
            case "depart":
            case "new name":
            case "notification":
            case "merge":
            case "use lane":
            case "exit roundabout":
            case "exit rotary":
                return 0;
            case "roundabout":
            case "rotary":
                return OsmAndLink.RNDB;
            case "fork":
            case "on ramp":
            case "off ramp":
                if (modifier.endsWith("left")) return modifier.equals("sharp left") ? OsmAndLink.TSHL : OsmAndLink.KL;
                if (modifier.endsWith("right")) return modifier.equals("sharp right") ? OsmAndLink.TSHR : OsmAndLink.KR;
                return 0;
            default:
                break;
        }
        switch (modifier) {
            case "left": return OsmAndLink.TL;
            case "slight left": return OsmAndLink.TSLL;
            case "sharp left": return OsmAndLink.TSHL;
            case "right": return OsmAndLink.TR;
            case "slight right": return OsmAndLink.TSLR;
            case "sharp right": return OsmAndLink.TSHR;
            case "uturn": return OsmAndLink.TU;
            default: return 0;
        }
    }

    /** Google's packed line with six decimals. */
    static List<double[]> decode(String s) {
        List<double[]> out = new ArrayList<>();
        int i = 0;
        long la = 0, ln = 0;
        while (i < s.length()) {
            long[] d = new long[2];
            for (int k = 0; k < 2; k++) {
                long v = 0;
                int shift = 0, b;
                do {
                    b = s.charAt(i++) - 63;
                    v |= (long) (b & 0x1f) << shift;
                    shift += 5;
                } while (b >= 0x20 && i < s.length());
                d[k] = (v & 1) != 0 ? ~(v >> 1) : v >> 1;
            }
            la += d[0];
            ln += d[1];
            out.add(new double[]{la / 1e6, ln / 1e6});
        }
        return out;
    }
}
