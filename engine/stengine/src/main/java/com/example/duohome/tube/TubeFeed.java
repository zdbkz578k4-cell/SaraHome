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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.Observable;
import io.reactivex.Single;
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
        /** When it was published (ms), for the page to write in its own words; 0 where {@link #meta} says it already. */
        public final long published;

        public Video(String id, String title, String channel, String channelId, String meta, String thumb,
                     long durationMs, boolean live) {
            this(id, title, channel, channelId, meta, thumb, durationMs, live, 0);
        }

        Video(String id, String title, String channel, String channelId, String meta, String thumb,
              long durationMs, boolean live, long published) {
            this.id = id;
            this.title = title;
            this.channel = channel;
            this.channelId = channelId;
            this.meta = meta;
            this.thumb = thumb;
            this.durationMs = durationMs;
            this.live = live;
            this.published = published;
        }
    }

    public interface Callback {
        /** The list so far; {@code done} once nothing more comes. {@code error} is the engine's reason when it failed. */
        void onVideos(List<Video> videos, boolean done, String error);
    }

    public interface ChannelCallback {
        /** The video's channel and its name; both null when YouTube did not say. */
        void onChannel(String channelId, String name);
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

    /** The channel of a video, asked of YouTube: a search's videos may come without it. Not dropped by {@link #cancel}. */
    public static void channelOf(String videoId, ChannelCallback callback) {
        try {
            YouTubeServiceManager.instance().getMediaItemService().getMetadataObserve(videoId).subscribe(
                    m -> callback.onChannel(m.getChannelId(), m.getAuthor()),
                    error -> {
                        Log.i(TAG, "channel of " + videoId + ": " + error.getMessage());
                        callback.onChannel(null, null);
                    });
        } catch (Throwable e) {
            callback.onChannel(null, null);
        }
    }

    public void cancel() {
        if (mJob != null) mJob.dispose();
        mJob = null;
    }

    private static boolean hasStep(int kind, int step) {
        if (kind == SEARCH || kind == CHANNELS) return step == 0;
        return step <= (kind == TRENDING ? 3 : 1);
    }

    /**
     * Without an account YouTube may answer some of its lists with nothing: its trending page is gone, and its home
     * is not always given to a box that is not signed in. What is trending is then made of what YouTube puts at
     * the head of its news, sport, music and live sections, taken in turn. A section that comes back empty is filled
     * from searches for it: recent videos, most viewed first.
     */
    private static Observable<List<MediaGroup>> source(int kind, int step, String query, List<String> channelIds) {
        ContentService content = YouTubeServiceManager.instance().getContentService();
        if (kind == TRENDING) {
            switch (step) {
                case 0: return content.getTrendingObserve();
                case 1: return content.getHomeObserve();
                case 2: return heads(content);
                default: return searches(kind);
            }
        }
        if (step > 0) return searches(kind);
        switch (kind) {
            case NEWS: return content.getNewsObserve();
            case SPORTS: return content.getSportsObserve();
            case LIVE: return content.getLiveObserve();
            case MUSIC: return content.getMusicObserve();
            case SEARCH: return content.getSearchObserve(query);
            case CHANNELS:
            default:
                return content.getRssFeedObserve(channelIds.toArray(new String[0])).map(Collections::singletonList);
        }
    }

    /** The rows of the news, sport, music and live sections, asked together, then taken in turn: a row of each. */
    private static Observable<List<MediaGroup>> heads(ContentService content) {
        return Single.zip(rows(content.getNewsObserve()), rows(content.getSportsObserve()),
                rows(content.getMusicObserve()), rows(content.getLiveObserve()), (news, sport, music, live) -> {
                    List<List<MediaGroup>> sections = Arrays.asList(news, sport, music, live);
                    List<MediaGroup> out = new ArrayList<>();
                    for (int i = 0; ; i++) {
                        boolean more = false;
                        for (List<MediaGroup> rows : sections) {
                            if (i < rows.size()) {
                                out.add(rows.get(i));
                                more = true;
                            }
                        }
                        if (!more) return out;
                    }
                }).toObservable();
    }

    /** All the rows a section gives (none when it fails). */
    private static Single<List<MediaGroup>> rows(Observable<List<MediaGroup>> section) {
        return section.onErrorResumeNext(Observable.<List<MediaGroup>>empty())
                .collect(() -> new ArrayList<MediaGroup>(), List::addAll);
    }

    /** Two searches for the section, most viewed first; one that fails or finds nothing is passed over. */
    private static Observable<List<MediaGroup>> searches(int kind) {
        String[] words;
        String filter;
        switch (kind) {
            case NEWS:
                words = sEnglish ? new String[] {"news", "world news"} : new String[] {"أخبار السعودية", "أخبار"};
                filter = TubeSearch.TODAY;
                break;
            case SPORTS:
                words = sEnglish ? new String[] {"match highlights", "football"} : new String[] {"ملخص مباراة", "دوري روشن"};
                filter = TubeSearch.WEEK;
                break;
            case LIVE:
                words = sEnglish ? new String[] {"live", "live news"} : new String[] {"بث مباشر", "قناة مباشر"};
                filter = TubeSearch.LIVE;
                break;
            case MUSIC:
                words = sEnglish ? new String[] {"music video", "new songs"} : new String[] {"أغاني", "أغاني خليجية"};
                filter = TubeSearch.MONTH;
                break;
            case TRENDING:
            default:
                words = sEnglish ? new String[] {"trending", "viral"} : new String[] {"السعودية", "ترند"};
                filter = TubeSearch.WEEK;
                break;
        }
        return Observable.concat(
                TubeSearch.observe(words[0], filter).onErrorResumeNext(Observable.<List<MediaGroup>>empty()),
                TubeSearch.observe(words[1], filter).onErrorResumeNext(Observable.<List<MediaGroup>>empty()));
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
            // A channel's public feed gives the hour itself; the engine would write it as «1.4K • Sun Dec 27 2026».
            long published = Math.max(0, item.getPublishedDate());
            String line = dotted(published > 0 ? item.getAuthor() : item.getSecondTitle());
            out.add(new Video(id, item.getTitle(), item.getAuthor(), item.getChannelId(), line.isEmpty() ? item.getAuthor() : line, thumbOf(id),
                    Math.max(0, item.getDurationMs()), item.isLive(), published));
        }
    }

    /**
     * YouTube's line: the channel, the views and the hour. In some of its lists they are parted with blanks, where the others
     * have a dot. A mark of the page's direction after each part keeps a number beside its word after a name in other letters.
     * (Not isolates: with two of them in a line, Android 13 turns the second one's words round, AndroidBidi.directions.)
     */
    static String dotted(CharSequence line) {
        if (line == null) return "";
        StringBuilder out = new StringBuilder();
        String plain = line.toString().replaceAll("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]", ""); // its own marks of direction
        for (String part : plain.split("•|[\\s\\p{Zs}]{2,}")) {
            part = part.trim();
            if (part.isEmpty()) continue;
            boolean first = out.length() == 0; // the channel, whose name may be a number too
            if (!first && part.matches("\\d{3}|\\d[\\d.,]*[\\s\\p{Zs}]?(ألف|آلاف|مليون|مليار|[KMB])")) part += sEnglish ? " views" : " مشاهدة";
            if (part.matches(".*[A-Za-z\u00C0-\u024F][^\\p{L}\\p{N}]+")) part += '\u200E'; // «Wham!»: a sign at the end stays with its letters
            if (!first) out.append(" • ");
            out.append(part).append(sEnglish ? '\u200E' : '\u200F');
        }
        return out.toString();
    }
}
