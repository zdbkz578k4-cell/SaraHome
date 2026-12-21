package com.example.duohome;

import android.content.SharedPreferences;

import com.example.duohome.tube.TubeFeed;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What YouTube's page keeps on the box, with no account: the channels followed («قنواتي», their public feeds) and
 * what was watched, with where it stopped («متابعة المشاهدة»). Both live in the home's preferences as JSON.
 */
final class TubeMemory {
    static final String PREF_CHANNELS = "tube_channels", PREF_HISTORY = "tube_history";
    private static final int HISTORY_MAX = 40;

    static final class Channel {
        final String id, name;

        Channel(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private final SharedPreferences prefs;

    TubeMemory(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    // ---------------------------------------------------------------- channels

    List<Channel> channels() {
        List<Channel> out = new ArrayList<>();
        JSONArray a = array(PREF_CHANNELS);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("id").isEmpty()) out.add(new Channel(o.optString("id"), o.optString("name")));
        }
        return out;
    }

    List<String> channelIds() {
        List<String> ids = new ArrayList<>();
        for (Channel c : channels()) ids.add(c.id);
        return ids;
    }

    boolean follows(String channelId) {
        if (channelId == null) return false;
        for (Channel c : channels()) if (c.id.equals(channelId)) return true;
        return false;
    }

    /** The id of the followed channel with this name, for a video that came without its channel's id. */
    String followedNamed(String name) {
        if (name == null || name.isEmpty()) return null;
        for (Channel c : channels()) if (name.equals(c.name)) return c.id;
        return null;
    }

    void follow(String channelId, String name) {
        if (channelId == null || follows(channelId)) return;
        JSONArray a = array(PREF_CHANNELS);
        try {
            a.put(new JSONObject().put("id", channelId).put("name", name == null ? "" : name));
        } catch (Exception ignored) {
            return;
        }
        prefs.edit().putString(PREF_CHANNELS, a.toString()).apply();
    }

    void unfollow(String channelId) {
        JSONArray a = array(PREF_CHANNELS), kept = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("id").equals(channelId)) kept.put(o);
        }
        prefs.edit().putString(PREF_CHANNELS, kept.toString()).apply();
    }

    // ---------------------------------------------------------------- watched

    /** What was watched, the latest first. */
    List<TubeFeed.Video> history() {
        List<TubeFeed.Video> out = new ArrayList<>();
        JSONArray a = array(PREF_HISTORY);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || o.optString("id").length() != 11) continue;
            String id = o.optString("id");
            out.add(new TubeFeed.Video(id, o.optString("title"), o.optString("channel"), emptyToNull(o.optString("cid")),
                    o.optString("channel"), TubeFeed.thumbOf(id), o.optLong("dur"), o.optBoolean("live")));
        }
        return out;
    }

    /** The video was watched up to posMs of durMs: it goes first in «متابعة المشاهدة». */
    void watched(TubeFeed.Video v, long posMs, long durMs) {
        if (v == null || v.id == null) return;
        JSONArray a = array(PREF_HISTORY), next = new JSONArray();
        try {
            next.put(new JSONObject().put("id", v.id).put("title", v.title == null ? "" : v.title)
                    .put("channel", v.channel == null ? "" : v.channel).put("cid", v.channelId == null ? "" : v.channelId)
                    .put("dur", Math.max(0, durMs > 0 ? durMs : v.durationMs)).put("pos", Math.max(0, posMs))
                    .put("live", v.live));
        } catch (Exception ignored) {
            return;
        }
        for (int i = 0; i < a.length() && next.length() < HISTORY_MAX; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("id").equals(v.id)) next.put(o);
        }
        prefs.edit().putString(PREF_HISTORY, next.toString()).apply();
    }

    void forget(String videoId) {
        JSONArray a = array(PREF_HISTORY), kept = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("id").equals(videoId)) kept.put(o);
        }
        prefs.edit().putString(PREF_HISTORY, kept.toString()).apply();
    }

    /** Where the video was left, to go on from there; 0 when it was not started, was finished or is live. */
    long position(String videoId) {
        JSONObject o = entry(videoId);
        if (o == null || o.optBoolean("live")) return 0;
        long pos = o.optLong("pos"), dur = o.optLong("dur");
        return dur > 0 && pos > dur - 15_000 ? 0 : pos;
    }

    /** How much of the video was watched, 0 to 1 (0 when unknown). */
    float watchedPart(String videoId) {
        JSONObject o = entry(videoId);
        if (o == null || o.optBoolean("live")) return 0f;
        long pos = o.optLong("pos"), dur = o.optLong("dur");
        return dur > 0 ? Math.max(0f, Math.min(1f, pos / (float) dur)) : 0f;
    }

    private JSONObject entry(String videoId) {
        JSONArray a = array(PREF_HISTORY);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optString("id").equals(videoId)) return o;
        }
        return null;
    }

    private JSONArray array(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
