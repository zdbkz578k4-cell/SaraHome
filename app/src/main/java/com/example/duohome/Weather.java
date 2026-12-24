package com.example.duohome;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Current weather from Open-Meteo (free, no account), cached so the home screen never waits for it. */
final class Weather {
    static final long REFRESH_MS = 30L * 60000L;

    static final class Now {
        final double temp;
        final double max;
        final double min;
        final int code;
        final long time;
        /** The coming hours, soonest first (may be empty). */
        List<Hour> hours = new ArrayList<>();

        Now(double temp, double max, double min, int code, long time) {
            this.temp = temp;
            this.max = max;
            this.min = min;
            this.code = code;
            this.time = time;
        }

        /** The day's highest and lowest are known: the service answers 0 and 0 now and then. */
        boolean hasEnds() {
            return max > min;
        }
    }

    /** One hour of the forecast. */
    static final class Hour {
        final long time;
        final double temp;
        final int code;
        final boolean day;
        /** Chance of rain in percent, -1 when not known. */
        final int rain;

        Hour(long time, double temp, int code, boolean day) {
            this(time, temp, code, day, -1);
        }

        Hour(long time, double temp, int code, boolean day, int rain) {
            this.time = time;
            this.temp = temp;
            this.code = code;
            this.day = day;
            this.rain = rain;
        }
    }

    /** Rain or dust on the way: when it starts, until when, and how much (percent of rain, µg/m³ of dust). */
    static final class Alert {
        final String kind;
        final long from;
        final long until;
        final int level;

        Alert(String kind, long from, long until, int level) {
            this.kind = kind;
            this.from = from;
            this.until = until;
            this.level = level;
        }
    }

    /** Dust levels this high (µg/m³) are what the forecasts and the met services call a dusty day. */
    static final int DUST_LEVEL = 150;
    static final int PM10_LEVEL = 300;
    static final int RAIN_CHANCE = 60;

    static boolean rainy(int code) {
        return (code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95;
    }

    /**
     * The first rain or dust of the coming twelve hours, or null. {@code dust} rows are {time, pm10, dust};
     * when both come, the earlier one wins, and dust when they start in the same hour.
     */
    static Alert alert(Now now, List<double[]> dust, long at) {
        Alert rain = null;
        if (now != null) {
            long from = 0L;
            long until = 0L;
            int most = 0;
            for (Hour hour : now.hours) {
                if (hour.time + 3600000L <= at || hour.time > at + 12 * 3600000L) {
                    continue;
                }
                boolean wet = hour.rain >= RAIN_CHANCE || (hour.rain < 0 && rainy(hour.code)) || (rainy(hour.code) && hour.rain >= 40);
                if (wet) {
                    if (from == 0L) {
                        from = hour.time;
                    }
                    until = hour.time + 3600000L;
                    most = Math.max(most, Math.max(hour.rain, 0));
                } else if (from != 0L) {
                    break;
                }
            }
            if (from != 0L) {
                rain = new Alert("rain", from, until, most);
            }
        }
        Alert dusty = null;
        if (dust != null) {
            long from = 0L;
            long until = 0L;
            int most = 0;
            for (double[] row : dust) {
                long time = (long) row[0];
                if (time + 3600000L <= at || time > at + 12 * 3600000L) {
                    continue;
                }
                boolean thick = row[2] >= DUST_LEVEL || row[1] >= PM10_LEVEL;
                if (thick) {
                    if (from == 0L) {
                        from = time;
                    }
                    until = time + 3600000L;
                    most = (int) Math.max(most, Math.max(row[1], row[2]));
                } else if (from != 0L) {
                    break;
                }
            }
            if (from != 0L) {
                dusty = new Alert("dust", from, until, most);
            }
        }
        if (rain == null) {
            return dusty;
        }
        if (dusty == null) {
            return rain;
        }
        return dusty.from <= rain.from ? dusty : rain;
    }

    /** "أمطار متوقعة الساعة 4 م (70٪)", "غبار الآن حتى 9 م"… */
    static String alertText(android.content.Context context, Alert alert) {
        long now = System.currentTimeMillis();
        String from = android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(alert.from));
        String until = android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(alert.until));
        if (alert.kind.equals("dust")) {
            return alert.from <= now ? context.getString(R.string.wx_alert_dust_now, until)
                    : context.getString(R.string.wx_alert_dust_at, from);
        }
        if (alert.level > 0) {
            String chance = String.format(Locale.getDefault(), "%d", alert.level);
            return alert.from <= now ? context.getString(R.string.wx_alert_rain_now_chance, until, chance)
                    : context.getString(R.string.wx_alert_rain_at_chance, from, chance);
        }
        return alert.from <= now ? context.getString(R.string.wx_alert_rain_now, until) : context.getString(R.string.wx_alert_rain_at, from);
    }

    private Weather() {
    }

    static Now cached(SharedPreferences prefs) {
        long time = prefs.getLong("wx_time", 0L);
        if (time == 0L) {
            return null;
        }
        Now now = new Now(prefs.getFloat("wx_temp", 0f), prefs.getFloat("wx_max", 0f), prefs.getFloat("wx_min", 0f),
                prefs.getInt("wx_code", 0), time);
        for (String part : prefs.getString("wx_hours", "").split(";")) {
            String[] f = part.split(",");
            if (f.length == 4 || f.length == 5) {
                try {
                    now.hours.add(new Hour(Long.parseLong(f[0]), Double.parseDouble(f[1]), Integer.parseInt(f[2]), "1".equals(f[3]),
                            f.length == 5 ? Integer.parseInt(f[4]) : -1));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return now;
    }

    /** Where the stored reading is for, so a move of a few km brings a new one. */
    static void storePlace(SharedPreferences prefs, double lat, double lng) {
        prefs.edit().putFloat("wx_lat", (float) lat).putFloat("wx_lng", (float) lng).apply();
    }

    static boolean placeMoved(SharedPreferences prefs, double lat, double lng) {
        if (!prefs.contains("wx_lat")) {
            return prefs.contains("wx_time"); // a reading from before 3.5.4: we don't know where it was for
        }
        return Places.distanceKm(lat, lng, prefs.getFloat("wx_lat", 0f), prefs.getFloat("wx_lng", 0f)) > Places.MOVED_KM;
    }

    static void store(SharedPreferences prefs, Now now) {
        prefs.edit().putFloat("wx_temp", (float) now.temp).putFloat("wx_max", (float) now.max).putFloat("wx_min", (float) now.min)
                .putInt("wx_code", now.code).putLong("wx_time", now.time)
                .putString("wx_hours", hoursText(now.hours)).apply();
    }

    private static String hoursText(List<Hour> hours) {
        StringBuilder text = new StringBuilder();
        for (Hour hour : hours) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(hour.time).append(',').append(String.format(Locale.US, "%.1f", hour.temp)).append(',')
                    .append(hour.code).append(',').append(hour.day ? '1' : '0').append(',').append(hour.rain);
        }
        return text.toString();
    }

    /**
     * The place's sunrise and sunset as minutes of its own day, and that day's distance from UTC. The sun moves a minute
     * or two from one day to the next, so they serve for days without the internet.
     */
    private static void storeSun(SharedPreferences prefs, JSONObject root) {
        try {
            JSONObject daily = root.getJSONObject("daily");
            int rise = minutes(daily.getJSONArray("sunrise").getString(0)), set = minutes(daily.getJSONArray("sunset").getString(0));
            if (rise >= set) return;
            prefs.edit().putInt("sun_rise", rise).putInt("sun_set", set).putInt("sun_zone", root.getInt("utc_offset_seconds")).apply();
        } catch (Exception error) {
            Net.warn("sunrise and sunset", error);
        }
    }

    /** "2026-12-24T06:33" is 393. */
    private static int minutes(String time) {
        int t = time.indexOf('T');
        return Integer.parseInt(time.substring(t + 1, t + 3)) * 60 + Integer.parseInt(time.substring(t + 4, t + 6));
    }

    /** From 6:00 to 18:00 by the box's own zone until the service has said it once. */
    static int sunrise(SharedPreferences prefs) {
        return prefs.getInt("sun_rise", 6 * 60);
    }

    static int sunset(SharedPreferences prefs) {
        return prefs.getInt("sun_set", 18 * 60);
    }

    static boolean sunIsUp(SharedPreferences prefs, long time) {
        int zone = prefs.getInt("sun_zone", java.util.TimeZone.getDefault().getOffset(time) / 1000);
        int minute = minuteOfDay(time, zone);
        return minute >= sunrise(prefs) && minute < sunset(prefs);
    }

    static int minuteOfDay(long time, int zoneSeconds) {
        return (int) Math.floorMod(Math.floorDiv(time + zoneSeconds * 1000L, 60_000L), 24L * 60L);
    }

    /** Network call; run it off the main thread. */
    static Now fetch(SharedPreferences prefs, double lat, double lng) throws Exception {
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code"
                        + "&hourly=temperature_2m,weather_code,is_day,precipitation_probability&forecast_hours=12"
                        + "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset&timezone=auto&forecast_days=1", lat, lng);
        Net.Response answer = Net.fetch(url, Net.CONNECT_MS, Net.READ_MS, 200_000, null);
        NetClock.hear(answer.date);
        JSONObject root = new JSONObject(new String(answer.body, answer.charset));
        storeSun(prefs, root);
        return parse(root, NetClock.now());
    }

    /** Reads Open-Meteo's answer; the hours come in the place's own time, given with its UTC offset. */
    private static Now parse(JSONObject root, long fetched) throws Exception {
        JSONObject current = root.getJSONObject("current");
        JSONObject daily = root.getJSONObject("daily");
        Now now = new Now(current.getDouble("temperature_2m"),
                daily.getJSONArray("temperature_2m_max").getDouble(0),
                daily.getJSONArray("temperature_2m_min").getDouble(0),
                current.getInt("weather_code"), fetched);
        JSONObject hourly = root.optJSONObject("hourly");
        if (hourly != null) {
            JSONArray times = hourly.optJSONArray("time");
            JSONArray temps = hourly.optJSONArray("temperature_2m");
            JSONArray codes = hourly.optJSONArray("weather_code");
            JSONArray days = hourly.optJSONArray("is_day");
            JSONArray chances = hourly.optJSONArray("precipitation_probability");
            java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
            format.setTimeZone(new java.util.SimpleTimeZone(root.optInt("utc_offset_seconds", 0) * 1000, "place"));
            for (int i = 0; times != null && temps != null && codes != null && i < times.length(); i++) {
                try {
                    long time = format.parse(times.getString(i)).getTime();
                    boolean day = days == null || days.optInt(i, 1) == 1;
                    int chance = chances == null || chances.isNull(i) ? -1 : chances.optInt(i, -1);
                    now.hours.add(new Hour(time, temps.getDouble(i), codes.getInt(i), day, chance));
                } catch (Exception ignored) {
                }
            }
        }
        return now;
    }
}
