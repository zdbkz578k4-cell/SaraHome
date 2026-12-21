package com.example.duohome.tube;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.TextureView;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.ExoPlaybackException;
import com.google.android.exoplayer2.ExoPlayerFactory;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.ext.okhttp.OkHttpDataSourceFactory;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.dash.DashMediaSource;
import com.google.android.exoplayer2.source.dash.DefaultDashChunkSource;
import com.google.android.exoplayer2.source.dash.manifest.DashManifestParser2;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.source.ExtractorMediaSource;
import com.google.android.exoplayer2.source.sabr.DefaultSabrChunkSource;
import com.google.android.exoplayer2.source.sabr.SabrMediaSource;
import com.google.android.exoplayer2.source.sabr.manifest.SabrManifestParser;
import com.google.android.exoplayer2.source.sabr.parser.exceptions.PoTokenError;
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrBackoffError;
import com.google.android.exoplayer2.source.sabr.parser.exceptions.SabrReloadPlayerError;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DefaultDataSourceFactory;
import com.google.android.exoplayer2.upstream.DefaultLoadErrorHandlingPolicy;
import com.google.android.exoplayer2.upstream.HttpDataSource.InvalidResponseCodeException;
import com.google.android.exoplayer2.upstream.Loader.UnexpectedLoaderException;
import com.google.android.exoplayer2.ParserException;
import com.liskovsoft.googlecommon.common.helpers.DefaultHeaders;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.liskovsoft.sharedutils.prefs.GlobalPreferences;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;

/**
 * A YouTube video playing inside the home's card, through SmartTube's engine and SmartTube's own player: the engine asks YouTube
 * for the video's streams (MediaServiceCore), and the player (exoplayer-amzn-2.10.6, with SABR) draws them on the card's
 * TextureView. The stream type is chosen as SmartTube's VideoLoaderController chooses it, and the sources are built as its
 * ExoMediaSourceFactory builds them (MIT licence, engine/SmartTube/LICENSE), over OkHttp, SmartTube's other data source
 * (its default one, Cronet, is left out for its size).
 *
 * <p>Call from the main thread. {@link Listener} is called on the main thread.
 */
public final class CardTube {
    public interface Listener {
        /** The video's title and channel, once YouTube has answered. */
        void onInfo(String title, String author);
        /** Player.STATE_BUFFERING, STATE_READY or STATE_ENDED, and whether it plays. */
        void onState(int state, boolean playing);
        /** Why the video did not play, in the engine's or the player's words. */
        void onError(String reason);
        /** The picture's shape (width / height), once the first frame's size is known. */
        void onAspect(float ratio);
    }

    private static final int MAX_SEGMENTS_PER_LOAD = 1;   // as ExoMediaSourceFactory
    private static final int SABR_READ_TIMEOUT_MS = 4_000; // as ExoMediaSourceFactory
    private static final Pattern VIDEO_ID = Pattern.compile(
            "(?:v=|youtu\\.be/|/shorts/|/live/|/embed/|^)([A-Za-z0-9_-]{11})(?:[^A-Za-z0-9_-]|$)");

    private final Context mContext;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExecutorService mWorker = Executors.newSingleThreadExecutor();
    private SimpleExoPlayer mPlayer;
    private TextureView mView;
    private Listener mListener;
    private int mRequest; // a newer play() makes an older answer from YouTube stale
    private String mVideoId;

    public CardTube(Context context) {
        mContext = context.getApplicationContext();
        GlobalPreferences.instance(mContext); // the engine takes its Context from here (AppService.getContext)
    }

    public void setListener(Listener listener) {
        mListener = listener;
    }

    public void attach(TextureView view) {
        mView = view;
        if (mPlayer != null) mPlayer.setVideoTextureView(view);
    }

    /** A YouTube link (watch, youtu.be, shorts, live) or an 11-character video id; null when there is none. */
    public static String videoIdOf(String text) {
        if (text == null) return null;
        Matcher m = VIDEO_ID.matcher(text.trim());
        return m.find() ? m.group(1) : null;
    }

    public String videoId() {
        return mVideoId;
    }

    public void play(String link) {
        play(link, 0);
    }

    /** Plays from startMs (where it was left), or from the start when 0. */
    public void play(String link, long startMs) {
        final String videoId = videoIdOf(link);
        if (videoId == null) {
            fail("ليس رابط يوتيوب");
            return;
        }
        mVideoId = videoId;
        final int request = ++mRequest;
        mWorker.execute(() -> {
            MediaItemFormatInfo info;
            try {
                info = YouTubeServiceManager.instance().getMediaItemService().getFormatInfo(videoId);
            } catch (Throwable e) {
                post(request, () -> fail(String.valueOf(e.getMessage())));
                return;
            }
            post(request, () -> open(info, startMs));
        });
    }

    private void post(int request, Runnable r) {
        mMain.post(() -> { if (request == mRequest) r.run(); });
    }

    private void open(MediaItemFormatInfo info, long startMs) {
        if (info == null) {
            fail("لم يرد يوتيوب");
            return;
        }
        if (mListener != null) mListener.onInfo(info.getTitle(), info.getAuthor());
        if (info.isUnplayable()) {
            fail(info.getPlayabilityReason());
            return;
        }
        MediaSource source;
        // The order of VideoLoaderController.loadFormatInfo, without its user settings
        if (info.containsDashFormats()) {
            source = dash(info);
        } else if (info.containsSabrFormats()) {
            source = sabr(info);
        } else if (info.isLive() && info.containsDashUrl()) {
            source = new DashMediaSource.Factory(new DefaultDashChunkSource.Factory(media(), MAX_SEGMENTS_PER_LOAD), media())
                    .setLoadErrorHandlingPolicy(new DashErrors())
                    .createMediaSource(Uri.parse(info.getDashManifestUrl()));
        } else if (info.isLive() && info.containsHlsUrl()) {
            source = new HlsMediaSource.Factory(media()).createMediaSource(Uri.parse(info.getHlsManifestUrl()));
        } else if (info.containsUrlFormats()) {
            source = new ExtractorMediaSource.Factory(media()).createMediaSource(Uri.parse(info.createUrlList().get(0)));
        } else {
            fail(info.getPlayabilityReason());
            return;
        }
        SimpleExoPlayer p = player();
        boolean resume = startMs > 0 && !info.isLive();
        if (resume) p.seekTo(startMs);
        p.prepare(source, !resume, true);
        p.setPlayWhenReady(true);
    }

    private MediaSource dash(MediaItemFormatInfo info) {
        return new DashMediaSource.Factory(new DefaultDashChunkSource.Factory(media(), MAX_SEGMENTS_PER_LOAD), null)
                .setLoadErrorHandlingPolicy(new DashErrors())
                .createMediaSource(new DashManifestParser2().parse(info));
    }

    private MediaSource sabr(MediaItemFormatInfo info) {
        return new SabrMediaSource.Factory(new DefaultSabrChunkSource.Factory(sabrMedia(), MAX_SEGMENTS_PER_LOAD), null)
                .setLoadErrorHandlingPolicy(new SabrErrors())
                .createMediaSource(new SabrManifestParser().parse(info));
    }

    private DataSource.Factory mMedia, mSabrMedia;

    private DataSource.Factory media() {
        if (mMedia == null) mMedia = dataSource((int) OkHttpManager.getReadTimeoutMs());
        return mMedia;
    }

    private DataSource.Factory sabrMedia() {
        if (mSabrMedia == null) mSabrMedia = dataSource(SABR_READ_TIMEOUT_MS);
        return mSabrMedia;
    }

    private DataSource.Factory dataSource(int readTimeoutMs) {
        OkHttpClient client = OkHttpManager.instance().getClient();
        if (readTimeoutMs != client.readTimeoutMillis()) {
            client = client.newBuilder().readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS).build(); // shares the connection pool
        }
        return new DefaultDataSourceFactory(mContext, null, new OkHttpDataSourceFactory(client, DefaultHeaders.APP_USER_AGENT));
    }

    private SimpleExoPlayer player() {
        if (mPlayer == null) {
            // ExoPlayerInitializer's medium buffer (SmartTube's default)
            DefaultLoadControl load = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 30_000, 2_500, 5_000)
                    .createDefaultLoadControl();
            mPlayer = ExoPlayerFactory.newSimpleInstance(mContext, new DefaultRenderersFactory(mContext),
                    new DefaultTrackSelector(), load);
            mPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA).setContentType(C.CONTENT_TYPE_MOVIE).build(), true);
            if (mView != null) mPlayer.setVideoTextureView(mView);
            mPlayer.addVideoListener(new com.google.android.exoplayer2.video.VideoListener() {
                @Override public void onVideoSizeChanged(int width, int height, int rotation, float pixelRatio) {
                    if (mListener != null && width > 0 && height > 0) mListener.onAspect(width * pixelRatio / height);
                }
            });
            mPlayer.addListener(new Player.EventListener() {
                @Override public void onPlayerStateChanged(boolean playWhenReady, int state) {
                    if (mListener != null) mListener.onState(state, isPlaying());
                }
                // A call or the voice assistant holds the sound for a while: the video waits, and is not shown playing.
                @Override public void onPlaybackSuppressionReasonChanged(int reason) {
                    if (mListener != null && mPlayer != null) mListener.onState(mPlayer.getPlaybackState(), isPlaying());
                }
                @Override public void onPlayerError(ExoPlaybackException error) {
                    Throwable cause = error.getCause();
                    fail(cause != null ? cause.getClass().getSimpleName() + ": " + cause.getMessage() : String.valueOf(error.getMessage()));
                }
            });
        }
        return mPlayer;
    }

    /** Heard now: meant to play, ready, and not held by a call or another app's short sound. */
    public boolean isPlaying() {
        return mPlayer != null && mPlayer.getPlayWhenReady() && mPlayer.getPlaybackState() == Player.STATE_READY
                && mPlayer.getPlaybackSuppressionReason() == Player.PLAYBACK_SUPPRESSION_REASON_NONE;
    }

    /** Still meant to play: false once paused by hand, or after another player took the sound for good. */
    public boolean wantsToPlay() {
        return mPlayer != null && mPlayer.getPlayWhenReady();
    }

    public void setPlaying(boolean play) {
        if (mPlayer != null) mPlayer.setPlayWhenReady(play);
    }

    public void seekBy(long ms) {
        if (mPlayer == null) return;
        long to = Math.max(0, mPlayer.getCurrentPosition() + ms);
        long d = mPlayer.getDuration();
        mPlayer.seekTo(d > 0 ? Math.min(to, d - 1_000) : to);
    }

    public void seekTo(long ms) {
        if (mPlayer != null) mPlayer.seekTo(Math.max(0, ms));
    }

    public long positionMs() {
        return mPlayer != null ? mPlayer.getCurrentPosition() : 0;
    }

    /** The video's length; C.TIME_UNSET while not known. */
    public long durationMs() {
        return mPlayer != null ? mPlayer.getDuration() : C.TIME_UNSET;
    }

    public void stop() {
        mRequest++;
        if (mPlayer != null) mPlayer.stop(true);
    }

    public void release() {
        mRequest++;
        if (mPlayer != null) {
            mPlayer.release();
            mPlayer = null;
        }
        mWorker.shutdownNow();
    }

    private void fail(String reason) {
        if (mListener != null) mListener.onError(reason == null || reason.isEmpty() ? "تعذّر التشغيل" : reason);
    }

    /** SmartTube's DashDefaultLoadErrorHandlingPolicy */
    private static class DashErrors extends DefaultLoadErrorHandlingPolicy {
        @Override
        public long getBlacklistDurationMsFor(int dataType, long loadDurationMs, IOException exception, int errorCount) {
            if (exception instanceof InvalidResponseCodeException) {
                int code = ((InvalidResponseCodeException) exception).responseCode;
                return code == 404 || code == 410 ? DEFAULT_TRACK_BLACKLIST_MS : C.TIME_UNSET;
            }
            return C.TIME_UNSET;
        }

        @Override
        public long getRetryDelayMsFor(int dataType, long loadDurationMs, IOException exception, int errorCount) {
            return exception instanceof ParserException || exception instanceof FileNotFoundException
                    || exception instanceof UnexpectedLoaderException ? C.TIME_UNSET : Math.min((errorCount - 1) * 1000, 5000);
        }
    }

    /** SmartTube's SabrDefaultLoadErrorHandlingPolicy */
    private static class SabrErrors extends DashErrors {
        @Override
        public long getRetryDelayMsFor(int dataType, long loadDurationMs, IOException exception, int errorCount) {
            String message = exception.getMessage();
            if (message != null && message.contains("Wait 5 sec")) return 5_000;
            Throwable cause = exception.getCause();
            if (cause instanceof SabrReloadPlayerError || cause instanceof SabrBackoffError || cause instanceof PoTokenError) {
                return C.TIME_UNSET;
            }
            return super.getRetryDelayMsFor(dataType, loadDurationMs, exception, errorCount);
        }
    }
}
