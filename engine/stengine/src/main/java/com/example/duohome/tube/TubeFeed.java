package com.example.duohome.tube;

import android.content.Context;
import android.util.Log;

import com.liskovsoft.googlecommon.common.locale.LocaleManager;
import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.sharedutils.rx.RxHelper;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.Observable;
import io.reactivex.disposables.Disposable;

/**
 * The lists of YouTube's page in the launcher, through SmartTube's engine and without signing in: what is trending,
 * the news, sport, live and music sections, a search, and the newest videos of the channels followed on the box
 * (their public feeds). Each list comes as plain {@link Video}s, for the page to draw.
 *
 * <p>Call from the main thread; {@link Callback} is called on the main thread (the engine answers there).
 */
public final class TubeFeed {
    public static final int TRENDING = 0, NEWS = 1, SPORTS = 2, LIVE = 3, MUSIC = 4, SEARCH = 5, CHANNELS = 6, HOME = 7;

    /** Enough to fill the page a few times over, without waiting for every row of a long section. */
    private static final int LIMIT = 48;

    public static final class Video {
        public final String id, title, channel, channelId, meta, thumb;
        public final long durationMs;
        public final boolean live;

        public Video(String id, String title, String channel, String channelId, String meta, String thumb,
                     long durationMs, boolean live) {
            this.id = id;
            this.title = title;
            this.channel = channel;
            this.channelId = channelId;
            this.meta = meta;
            this.thumb = thumb;
            this.durationMs = durationMs;
            this.live = live;
        }
    }

    public interface Callback {
        /** The list so far; {@code done} once nothing more comes. {@code error} is the engine's reason when it failed. */
        void onVideos(List<Video> videos, boolean done, String error);
    }

    private static final String TAG = "SaraHome";
    private static boolean sErrorsHandled;
    private Disposable mJob;

    public TubeFeed(Context context) {
        GlobalPreferences.instance(context.getApplicationContext()); // the engine takes its Context from here
        if (!sErrorsHandled) {
            // A list dropped while the engine still works on it may fail afterwards, with no one left to tell:
            // SmartTube's own handler logs such errors instead of letting them end the app.
            RxHelper.setupGlobalErrorHandler();
            sErrorsHandled = true;
        }
    }

    /** The language of the titles (the launcher's) and the country whose trends are shown. */
    public static void setRegion(String language, String country) {
        LocaleManager.instance().setLanguage(language);
        LocaleManager.instance().setCountry(country);
    }

    /** A 16:9 picture of the video (YouTube's medium one, 320 × 180). */
    public static String thumbOf(String videoId) {
        return "https://i.ytimg.com/vi/" + videoId + "/mqdefault.jpg";
    }

    /** Loads one list; an earlier one still loading is dropped. */
    public void load(int kind, String query, List<String> channelIds, Callback callback) {
        cancel();
        Observable<List<MediaGroup>> source;
        try {
            source = source(kind, query, channelIds);
        } catch (Throwable e) {
            callback.onVideos(Collections.emptyList(), true, String.valueOf(e.getMessage()));
            return;
        }
        final List<Video> videos = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        mJob = source.subscribe(groups -> {
            StringBuilder said = new StringBuilder();
            for (MediaGroup g : groups) {
                int before = videos.size();
                List<MediaItem> items = g != null ? g.getMediaItems() : null;
                add(g, videos, seen);
                said.append(" [").append(g == null ? "null" : g.getType() + " «" + g.getTitle() + "» "
                        + (items == null ? "no items" : items.size() + " items") + " → " + (videos.size() - before)).append(']');
                if (items != null && !items.isEmpty() && videos.size() == before) {
                    MediaItem first = items.get(0);
                    said.append(" first: type ").append(first.getType()).append(" id ").append(first.getVideoId())
                            .append(" upcoming ").append(first.isUpcoming());
                }
            }
            Log.i(TAG, "list " + kind + ":" + said);
            if (videos.size() >= LIMIT) {
                cancel();
                callback.onVideos(new ArrayList<>(videos), true, null);
            } else {
                callback.onVideos(new ArrayList<>(videos), false, null);
            }
        }, error -> finish(kind, videos, String.valueOf(error.getMessage()), callback),
                () -> finish(kind, videos, null, callback));
    }

    /** YouTube has been folding its trending page into others: when it gives nothing, its home's suggestions stand in. */
    private void finish(int kind, List<Video> videos, String error, Callback callback) {
        Log.i(TAG, "list " + kind + " done: " + videos.size() + " videos" + (error != null ? ", " + error : ""));
        // The engine says «nothing» this way (a search with no result): an empty list, not a failure.
        if (error != null && error.contains("fromNullable result is null")) error = null;
        if (kind == TRENDING && videos.isEmpty()) load(HOME, null, null, callback);
        else callback.onVideos(new ArrayList<>(videos), true, error);
    }

    public void cancel() {
        if (mJob != null) mJob.dispose();
        mJob = null;
    }

    private static Observable<List<MediaGroup>> source(int kind, String query, List<String> channelIds) {
        ContentService content = YouTubeServiceManager.instance().getContentService();
        switch (kind) {
            case NEWS: return content.getNewsObserve();
            case SPORTS: return content.getSportsObserve();
            case LIVE: return content.getLiveObserve();
            case MUSIC: return content.getMusicObserve();
            case HOME: return content.getHomeObserve();
            case SEARCH: return content.getSearchObserve(query);
            case CHANNELS:
                return content.getRssFeedObserve(channelIds.toArray(new String[0])).map(Collections::singletonList);
            case TRENDING:
            default: return content.getTrendingObserve();
        }
    }

    private static void add(MediaGroup group, List<Video> out, Set<String> seen) {
        List<MediaItem> items = group != null ? group.getMediaItems() : null;
        if (items == null) return;
        for (MediaItem item : items) {
            if (out.size() >= LIMIT) return;
            String id = item.getVideoId();
            // Channels and playlists have no video of their own; a premiere that has not started cannot play yet.
            if (id == null || id.length() != 11 || item.isUpcoming() || !seen.add(id)) continue;
            CharSequence second = item.getSecondTitle();
            String meta = second != null && second.length() > 0 ? second.toString() : item.getAuthor();
            out.add(new Video(id, item.getTitle(), item.getAuthor(), item.getChannelId(), meta, thumbOf(id),
                    Math.max(0, item.getDurationMs()), item.isLive()));
        }
    }
}
