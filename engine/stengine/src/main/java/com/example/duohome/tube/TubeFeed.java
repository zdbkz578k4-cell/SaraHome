package com.example.duohome.tube;

import android.content.Context;
import android.util.Log;

import com.liskovsoft.googlecommon.common.locale.LocaleManager;
import com.liskovsoft.mediaserviceinterfaces.ContentService;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions;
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
    public static final int TRENDING = 0, NEWS = 1, SPORTS = 2, LIVE = 3, MUSIC = 4, SEARCH = 5, CHANNELS = 6;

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
    private static boolean sEnglish;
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
        sEnglish = "en".equals(language);
        LocaleManager.instance().setLanguage(language);
        LocaleManager.instance().setCountry(country);
    }

    /** A 16:9 picture of the video (YouTube's medium one, 320 × 180). */
    public static String thumbOf(String videoId) {
        return "https://i.ytimg.com/vi/" + videoId + "/mqdefault.jpg";
    }

    /** Loads one list; an earlier one still loading is dropped. */
    public void load(int kind, String query, List<String> channelIds, Callback callback) {
        load(kind, 0, query, channelIds, callback);
    }

    /**
     * {@code step} 0 is YouTube's own section; when a step gives no video, the next one stands in (see
     * {@link #source}), and the last step's answer is the list's.
     */
    private void load(int kind, int step, String query, List<String> channelIds, Callback callback) {
        cancel();
        Observable<List<MediaGroup>> source;
        try {
            source = source(kind, step, query, channelIds);
        } catch (Throwable e) {
            callback.onVideos(Collections.emptyList(), true, String.valueOf(e.getMessage()));
            return;
        }
        final String name = kind + "." + step;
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
            }
            Log.i(TAG, "list " + name + ":" + said);
            if (videos.size() >= LIMIT) {
                cancel();
                callback.onVideos(new ArrayList<>(videos), true, null);
            } else {
                callback.onVideos(new ArrayList<>(videos), false, null);
            }
        }, error -> finish(kind, step, query, channelIds, videos, String.valueOf(error.getMessage()), callback),
                () -> finish(kind, step, query, channelIds, videos, null, callback));
    }

    private void finish(int kind, int step, String query, List<String> channelIds, List<Video> videos, String error,
                        Callback callback) {
        Log.i(TAG, "list " + kind + "." + step + " done: " + videos.size() + " videos" + (error != null ? ", " + error : ""));
        // The engine says «nothing» this way (a search with no result): an empty list, not a failure.
        if (error != null && error.contains("fromNullable result is null")) error = null;
        if (videos.isEmpty() && hasStep(kind, step + 1)) load(kind, step + 1, query, channelIds, callback);
        else callback.onVideos(new ArrayList<>(videos), true, error);
    }

    public void cancel() {
        if (mJob != null) mJob.dispose();
        mJob = null;
    }

    private static boolean hasStep(int kind, int step) {
        if (kind == SEARCH || kind == CHANNELS) return step == 0;
        return step <= (kind == TRENDING ? 2 : 1);
    }

    /**
     * Without an account YouTube may answer its sections with nothing (its trending page is gone, and the home
     * and topic rows are not always given to a box that is not signed in), while its search always answers: a
     * section that comes back empty is filled from searches for it, recent videos first.
     */
    private static Observable<List<MediaGroup>> source(int kind, int step, String query, List<String> channelIds) {
        ContentService content = YouTubeServiceManager.instance().getContentService();
        if (step > 0 && !(kind == TRENDING && step == 1)) return searches(content, kind);
        switch (kind) {
            case NEWS: return content.getNewsObserve();
            case SPORTS: return content.getSportsObserve();
            case LIVE: return content.getLiveObserve();
            case MUSIC: return content.getMusicObserve();
            case SEARCH: return content.getSearchObserve(query);
            case CHANNELS:
                return content.getRssFeedObserve(channelIds.toArray(new String[0])).map(Collections::singletonList);
            case TRENDING:
            default: return step == 1 ? content.getHomeObserve() : content.getTrendingObserve();
        }
    }

    /** Two searches for the section, one after the other; one that fails or finds nothing is passed over. */
    private static Observable<List<MediaGroup>> searches(ContentService content, int kind) {
        String[] words;
        int options;
        switch (kind) {
            case NEWS:
                words = sEnglish ? new String[] {"news", "world news"} : new String[] {"أخبار السعودية", "أخبار"};
                options = SearchOptions.UPLOAD_DATE_TODAY;
                break;
            case SPORTS:
                words = sEnglish ? new String[] {"match highlights", "football"} : new String[] {"ملخص مباراة", "دوري روشن"};
                options = SearchOptions.UPLOAD_DATE_THIS_WEEK;
                break;
            case LIVE:
                words = sEnglish ? new String[] {"live", "live news"} : new String[] {"بث مباشر", "قناة مباشر"};
                options = SearchOptions.FEATURE_LIVE;
                break;
            case MUSIC:
                words = sEnglish ? new String[] {"music video", "new songs"} : new String[] {"أغاني", "أغاني خليجية"};
                options = SearchOptions.UPLOAD_DATE_THIS_MONTH;
                break;
            case TRENDING:
            default:
                words = sEnglish ? new String[] {"trending", "viral"} : new String[] {"ترند السعودية", "السعودية"};
                options = SearchOptions.UPLOAD_DATE_THIS_WEEK;
                break;
        }
        return Observable.concat(
                content.getSearchObserve(words[0], options).onErrorResumeNext(Observable.<List<MediaGroup>>empty()),
                content.getSearchObserve(words[1], options).onErrorResumeNext(Observable.<List<MediaGroup>>empty()));
    }

    private static void add(MediaGroup group, List<Video> out, Set<String> seen) {
        List<MediaItem> items = group != null ? group.getMediaItems() : null;
        if (items == null) return;
        for (MediaItem item : items) {
            if (out.size() >= LIMIT) return;
            String id = item.getVideoId();
            // Channels and playlists have no video of their own; a premiere that has not started cannot play yet;
            // Shorts are upright, for a phone held in the hand, not for the page's wide pictures.
            if (id == null || id.length() != 11 || item.isUpcoming() || item.isShorts() || !seen.add(id)) continue;
            CharSequence second = item.getSecondTitle();
            String meta = second != null && second.length() > 0 ? second.toString() : item.getAuthor();
            out.add(new Video(id, item.getTitle(), item.getAuthor(), item.getChannelId(), meta, thumbOf(id),
                    Math.max(0, item.getDurationMs()), item.isLive()));
        }
    }
}
