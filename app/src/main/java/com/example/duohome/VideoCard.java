package com.example.duohome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.duohome.tube.CardTube;
import com.example.duohome.tube.TubeFeed;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * 5.4.0-car: YouTube in the home's start card. SmartTube's engine and player are built into the launcher
 * (engine/stengine), so the video plays inside the card itself, not in another app's window.
 * A touch on the card opens YouTube's page (TubePage) to choose a video, which then plays on the whole screen:
 * «تصغير إلى البطاقة» puts it back in the card, «المقاطع» goes back to the list, and the list's next video follows
 * when one ends. The card: the picture, its title and time, back 10 s / play / ahead 10 s, and «ملء الشاشة».
 * The last video is remembered with where it stopped (the card's play button goes on with it).
 * The engine starts only when a video is first asked for.
 */
final class VideoCard implements CardTube.Listener {
    private static final String PREF_ID = "tube_last_id", PREF_TITLE = "tube_last_title", PREF_POS = "tube_last_pos";

    private final CarHome tv;
    private final HomeActivity home;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private CardTube tube;

    // What is known of the video, kept across the card's rebuilds.
    private String title, author, error;
    private boolean loading, playing, ended;
    /** Paused by a touch or the wheel (not by the home leaving): the wheel's play brings it back. */
    private boolean userPaused;
    private float aspect = 16f / 9f;
    /** The video as the list gave it (null for the last video taken up again), and the list it came from. */
    private TubeFeed.Video current;
    private List<TubeFeed.Video> queue;
    private int queueAt = -1;
    private int ticks;

    // The card's views (made again by build()).
    /** Pixels to one of the home's points; and, on the larger card of a wide screen, to one of the card's. */
    private float u = 1f, cardU = 1f;
    private boolean day = true;
    private int ink, sub;
    /** The ground of the small buttons under the picture. */
    private int buttons;
    private FrameLayout box;
    private AspectFrame frame;
    private TextureView screen;
    private TextView titleView, timeView, hintView;
    private ImageView playBtn;
    private LinearLayout hintBox, words, controls;

    // Full screen
    private FrameLayout full, chrome;
    private AspectFrame fullFrame;
    private ImageView fullPlay, nextThumb;
    private TextView fullTitle, fullMeta, fullPos, fullDur, fullHint, nextTitle;
    private Progress progress;
    private LinearLayout nextChip;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTime();
            // Where it is, now and then, so a box switched off with the car still knows.
            if (playing && ++ticks % 15 == 0) remember();
            if (tube != null && (playing || loading)) handler.postDelayed(this, 1000L);
        }
    };

    private final Runnable hideBar = () -> {
        if (chrome != null && playing && (progress == null || !progress.dragging)) {
            chrome.animate().alpha(0f).setDuration(250L).withEndAction(() -> {
                if (chrome != null && chrome.getAlpha() == 0f) chrome.setVisibility(View.GONE);
            }).start();
        }
    };

    VideoCard(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        title = home.prefs.getString(PREF_TITLE, null);
    }

    // ================================================================ the card

    private int px(float units) {
        return Math.round(units * u);
    }

    /** No video to show: none yet, it failed or it ended. A touch then opens YouTube's page. */
    private boolean idle() {
        return tube == null || error != null || ended;
    }

    /** The video part of the start card: the picture, the title and time, the buttons. */
    View build(float cardU, float u, boolean day, int ink, int sub, int buttons) {
        this.buttons = buttons;
        this.cardU = cardU;
        this.u = cardU; // while the card is built
        this.day = day;
        this.ink = ink;
        this.sub = sub;
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);

        box = new FrameLayout(home);
        box.setBackgroundColor(0xFF05080F);
        rounded(box, 18);
        frame = new AspectFrame(home);
        frame.setRatio(aspect);
        screen = new TextureView(home);
        frame.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        box.addView(frame, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        // Before a video, and while it loads or fails: a word over the dark picture.
        hintBox = new LinearLayout(home);
        hintBox.setOrientation(LinearLayout.VERTICAL);
        hintBox.setGravity(Gravity.CENTER);
        ImageView hi = new ImageView(home);
        hi.setImageDrawable(new DeckIcon(home, DeckIcon.VIDEO, 0xFFFF4E45, px(44)));
        hintBox.addView(hi, new LinearLayout.LayoutParams(px(44), px(44)));
        hintView = label("", 15, 0xE6FFFFFF, false);
        hintView.setGravity(Gravity.CENTER);
        hintView.setSingleLine(false);
        hintView.setMaxLines(3);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = px(8);
        hintView.setPadding(px(14), 0, px(14), 0);
        hintBox.addView(hintView, hl);
        box.addView(hintBox, new FrameLayout.LayoutParams(-1, -1));
        box.setClickable(true);
        box.setContentDescription(L10n.t("يوتيوب"));
        box.setOnClickListener(v -> {
            if (idle()) tv.tubePage.open(); else openFull();
        });
        box.setOnLongClickListener(v -> {
            tv.tubePage.open();
            return true;
        });
        col.addView(box, new LinearLayout.LayoutParams(-1, px(170)));

        LinearLayout info = new LinearLayout(home);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        titleView = label("", 17, ink, true);
        info.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));
        timeView = label("", 14, sub, false);
        timeView.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(8));
        info.addView(timeView, tl);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-1, -2);
        il.topMargin = px(10);
        col.addView(info, il);
        words = info;

        LinearLayout ctl = new LinearLayout(home);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.addView(roundBtn(DeckIcon.BACK10, L10n.t("رجوع 10 ثوانٍ"), v -> seek(-10_000), 46));
        playBtn = roundBtn(DeckIcon.PLAY, L10n.t("تشغيل المقطع أو إيقافه"), v -> {
            if (tube == null && home.prefs.getString(PREF_ID, null) != null) resumeLast();
            else if (idle()) tv.tubePage.open();
            else toggle();
        }, 52);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(52), px(52));
        pl.setMarginStart(px(10));
        pl.setMarginEnd(px(10));
        ctl.addView(playBtn, pl);
        ctl.addView(roundBtn(DeckIcon.FWD10, L10n.t("تقديم 10 ثوانٍ"), v -> seek(10_000), 46));
        ctl.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout fs = new LinearLayout(home);
        fs.setOrientation(LinearLayout.HORIZONTAL);
        fs.setGravity(Gravity.CENTER);
        fs.setPadding(px(14), 0, px(14), 0);
        fs.setBackground(fill(buttons, 999));
        ImageView fi = new ImageView(home);
        fi.setImageDrawable(new DeckIcon(home, DeckIcon.FULLSCREEN, ink, px(22)));
        fs.addView(fi, new LinearLayout.LayoutParams(px(22), px(22)));
        TextView ft = label(L10n.t("ملء الشاشة"), 15, ink, true);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-2, -2);
        fl.setMarginStart(px(6));
        fs.addView(ft, fl);
        clickable(fs, L10n.t("ملء الشاشة"), v -> openFull());
        ctl.addView(fs, new LinearLayout.LayoutParams(-2, px(46)));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = px(10);
        col.addView(ctl, cl);
        controls = ctl;

        this.u = u;
        if (tube != null && full == null) tube.attach(screen);
        paint();
        return col;
    }

    /** The picture's height on the card, in pixels. */
    void setHeight(int h) {
        if (box == null || box.getLayoutParams().height == h) return;
        box.getLayoutParams().height = h;
        box.requestLayout();
    }

    /** The card's row of the video's name and time, and its row of buttons: they make room for the way's rows. */
    View words() {
        return words;
    }

    View controls() {
        return controls;
    }

    private void rounded(View v, float radius) {
        final float r = px(radius);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        v.setClipToOutline(true);
    }

    private GradientDrawable fill(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        return g;
    }

    private TextView label(String s, float size, int color, boolean bold) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTextDirection(L10n.textDir());
        t.setGravity(L10n.startGravity() | Gravity.CENTER_VERTICAL);
        return t;
    }

    private void clickable(View v, String desc, View.OnClickListener click) {
        v.setContentDescription(desc);
        v.setClickable(true);
        v.setOnClickListener(x -> {
            CarUi.squash(x);
            click.onClick(x);
        });
    }

    private ImageView roundBtn(int icon, String desc, View.OnClickListener click, int size) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new DeckIcon(home, icon, ink, px(24)));
        b.setBackground(fill(buttons, 999));
        clickable(b, desc, click);
        b.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        return b;
    }

    /** Puts what is known of the video on the card (and on the full screen). */
    private void paint() {
        if (titleView != null) {
            String hint = null;
            if (error != null) hint = error + "\n" + L10n.t("المس لمقطع آخر");
            else if (loading) hint = L10n.t("يُحمَّل المقطع…");
            else if (tube == null) hint = title != null ? L10n.t("المس لاختيار مقطع · زر التشغيل يكمل المشاهدة")
                    : L10n.t("المس لاختيار مقطع من يوتيوب");
            else if (ended) hint = L10n.t("انتهى المقطع · المس لمقطع آخر");
            hintBox.setVisibility(hint == null ? View.GONE : View.VISIBLE);
            if (hint != null) hintView.setText(hint);
            titleView.setText(title != null ? title : L10n.t("يوتيوب"));
            int playIcon = playing || loading ? DeckIcon.PAUSE : DeckIcon.PLAY;
            playBtn.setImageDrawable(new DeckIcon(home, playIcon, 0xFFFFFFFF, Math.round(26 * cardU)));
            playBtn.setBackground(fill(0xFFEF4444, 999));
        }
        if (full != null) {
            fullTitle.setText(title != null ? title : "");
            String meta = current != null && current.meta != null && !current.meta.isEmpty() ? current.meta : author;
            fullMeta.setText(meta != null ? meta : "");
            fullMeta.setVisibility(meta == null || meta.isEmpty() ? View.GONE : View.VISIBLE);
            fullPlay.setImageDrawable(new DeckIcon(home, playing || loading ? DeckIcon.PAUSE : DeckIcon.PLAY, 0xFF0F172A, px(33)));
            String fh = error != null ? error : loading ? L10n.t("يُحمَّل المقطع…") : ended ? L10n.t("انتهى المقطع") : null;
            fullHint.setVisibility(fh == null ? View.GONE : View.VISIBLE);
            if (fh != null) fullHint.setText(fh);
            paintNext();
            // The bar stays while nothing moves on the screen, and goes a moment after the video moves.
            if (!playing) {
                showBar();
            } else {
                handler.removeCallbacks(hideBar);
                handler.postDelayed(hideBar, 3500L);
            }
        }
        updateTime();
    }

    private void updateTime() {
        String t = "";
        long d = tube != null ? tube.durationMs() : C.TIME_UNSET;
        long p = tube != null ? tube.positionMs() : 0;
        boolean known = tube != null && error == null && d != C.TIME_UNSET && d > 0;
        if (tube != null && error == null) {
            if (known) t = clock(p) + " / " + clock(d);
            else if (p > 0) t = clock(p);
        }
        if (timeView != null) timeView.setText(t);
        if (full != null) {
            boolean live = current != null && current.live;
            progress.setVisibility(known && !live ? View.VISIBLE : View.INVISIBLE);
            if (known && !progress.dragging) progress.setPart(p / (float) d);
            if (!progress.dragging) fullPos.setText(live ? "● " + L10n.t("مباشر") : known ? clock(p) : "");
            fullDur.setText(known && !live ? clock(d) : "");
        }
    }

    static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = s / 60 % 60;
        s %= 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
                : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    // ================================================================ playing

    private CardTube tube() {
        if (tube == null) {
            tube = new CardTube(home);
            tube.setListener(this);
            tube.attach(full != null ? (TextureView) fullFrame.getChildAt(0) : screen);
        }
        return tube;
    }

    /** A video chosen on YouTube's page: on the whole screen, or in the card; the rest of its list follows it. */
    void play(TubeFeed.Video v, List<TubeFeed.Video> list, boolean fullScreen) {
        current = v;
        queue = list != null ? new ArrayList<>(list) : null;
        queueAt = indexIn(queue, v.id);
        title = v.title;
        author = v.channel;
        start(v.id, tv.tubePage.memory().position(v.id));
        if (fullScreen) openFull();
        else closeFull();
    }

    /** The card's play button with no video yet: the last one, from where it stopped. */
    private void resumeLast() {
        String id = home.prefs.getString(PREF_ID, null);
        current = null;
        queue = null;
        queueAt = -1;
        author = null;
        start(id, home.prefs.getLong(PREF_POS, 0L));
    }

    private static int indexIn(List<TubeFeed.Video> list, String id) {
        if (list == null) return -1;
        for (int i = 0; i < list.size(); i++) if (list.get(i).id.equals(id)) return i;
        return -1;
    }

    private TubeFeed.Video next() {
        return queue != null && queueAt >= 0 && queueAt + 1 < queue.size() ? queue.get(queueAt + 1) : null;
    }

    /** The list's next video, in the same place (the card or the whole screen); false when the list is done. */
    private boolean playNext() {
        TubeFeed.Video v = next();
        if (v == null) return false;
        int had = silenced; // what the first video silenced is given back when the last one ends
        current = v;
        queueAt++;
        title = v.title;
        author = v.channel;
        start(v.id, tv.tubePage.memory().position(v.id));
        if (silenced == 0) silenced = had;
        return true;
    }

    private void start(String link, long startMs) {
        takeSound();
        error = null;
        userPaused = false;
        ended = false;
        loading = true;
        aspect = 16f / 9f;
        if (frame != null) frame.setRatio(aspect);
        if (fullFrame != null) fullFrame.setRatio(aspect);
        tube().play(link, startMs);
        handler.removeCallbacks(tick);
        handler.post(tick);
        paint();
    }

    private void toggle() {
        if (tube == null) return;
        boolean play = !(playing || loading);
        if (play) takeSound(); else silenced = 0;
        tube.setPlaying(play);
        userPaused = !play;
        if (!play) remember();
    }

    private void seek(long ms) {
        if (tube == null || error != null) return;
        tube.seekBy(ms);
        updateTime();
    }

    /**
     * The wheel's play / pause belong to the video while it plays, and after it was paused by hand while nothing
     * else has started (the Quran, the radio or another app).
     */
    boolean ownsKeys(boolean otherPlays) {
        if (idle()) return false;
        return playing || loading || (userPaused && !otherPlays);
    }

    void key(int code) {
        boolean play = code == KeyEvent.KEYCODE_MEDIA_PLAY
                || (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && !(playing || loading));
        if (play) takeSound(); else silenced = 0;
        tube.setPlaying(play);
        userPaused = !play;
        if (!play) remember();
    }

    /** The home is leaving the screen: the picture cannot follow, so the video stops where it is. */
    void pause() {
        if (tube != null && (playing || loading)) tube.setPlaying(false);
        silenced = 0; // the screen may be going dark: nothing starts by itself
        remember();
    }

    // ================================================================ the sound, shared

    private static final int SILENCED_DIAL = 1, SILENCED_APP = 2;
    /** Who the video silenced when it was started: the dial's Quran or radio, or another app's player. */
    private int silenced;

    private NowPlaying apps() {
        return tv.deck != null ? tv.deck.np : null;
    }

    /** The video is about to take the sound: note who had it. */
    private void takeSound() {
        if (playing || loading) return;
        NowPlaying np = apps();
        if (tv.quran.isPlayingOrBuffering()) silenced = SILENCED_DIAL;
        else if (np != null && np.has() && np.playing()) silenced = SILENCED_APP;
        else silenced = 0;
        android.util.Log.i("SaraHome", "sound: the video takes the sound from " + who(silenced));
    }

    private static String who(int s) {
        return s == SILENCED_DIAL ? "the dial" : s == SILENCED_APP ? "another app" : "no one";
    }

    /** The video ended or could not play: what it silenced plays again, unless something else plays meanwhile. */
    private void giveSoundBack() {
        int s = silenced;
        silenced = 0;
        NowPlaying np = apps();
        if (s == 0 || tv.quran.isPlayingOrBuffering() || (np != null && np.playing())) return;
        android.util.Log.i("SaraHome", "sound: the video gives the sound back to " + who(s));
        if (s == SILENCED_DIAL) tv.quran.resume();
        else if (np != null && np.has()) np.playPause();
    }

    void destroy() {
        remember();
        handler.removeCallbacksAndMessages(null);
        if (tube != null) tube.release();
        tube = null;
    }

    /** Where the video is: for the card's play button, and for «متابعة المشاهدة» on YouTube's page. */
    private void remember() {
        if (tube == null || tube.videoId() == null || error != null) return;
        String id = tube.videoId();
        long d = tube.durationMs();
        long dur = d == C.TIME_UNSET || d < 0 ? 0 : d;
        long pos = ended ? 0 : tube.positionMs();
        home.prefs.edit().putString(PREF_ID, id).putString(PREF_TITLE, title).putLong(PREF_POS, pos).apply();
        TubeFeed.Video v = current != null && id.equals(current.id) ? current
                : new TubeFeed.Video(id, title, author, null, author, TubeFeed.thumbOf(id), dur, false);
        tv.tubePage.memory().watched(v, ended ? dur : pos, dur);
    }

    @Override
    public void onInfo(String title, String author) {
        // A refused video (YouTube's checks) comes back without them: the list's title and channel stay.
        if (title != null && !title.isEmpty()) this.title = title;
        if (author != null && !author.isEmpty()) this.author = author;
        paint();
    }

    @Override
    public void onState(int state, boolean playing) {
        boolean was = this.playing, wasOn = this.playing || this.loading;
        this.playing = playing;
        loading = state == Player.STATE_BUFFERING;
        ended = state == Player.STATE_ENDED;
        if (playing || loading) {
            error = null;
            userPaused = false;
            if (!was) {
                // The video and the dial's sound are not heard together.
                if (tv.quran.isPlayingOrBuffering()) tv.quran.pause();
                handler.removeCallbacks(tick);
                handler.post(tick);
            }
        } else if (wasOn && !ended && !userPaused && tube != null) {
            // A call, the radio or another app has the sound now: the place is kept. Taken for good (the user
            // started something else), there is nothing to give back when the video is done.
            remember();
            if (!tube.wantsToPlay()) silenced = 0;
        }
        if (ended) {
            remember();
            if (playNext()) return;
            giveSoundBack();
        }
        paint();
    }

    @Override
    public void onError(String reason) {
        android.util.Log.w("SaraHome", "tube: " + reason);
        error = say(reason);
        loading = false;
        playing = false;
        giveSoundBack();
        paint();
    }

    /** YouTube's and the player's reasons, said in the home's words. */
    static String say(String reason) {
        String r = reason == null ? "" : reason;
        String low = r.toLowerCase(java.util.Locale.US);
        if (low.contains("not a bot") || low.contains("sign in to confirm")) {
            return L10n.t("يوتيوب يطلب التحقق من هذه الشبكة · جرّب شبكة أخرى");
        }
        if (low.contains("unknownhost") || low.contains("timeout") || low.contains("connect")
                || low.contains("unable to resolve")) {
            return L10n.t("لا يوجد اتصال بالإنترنت");
        }
        if (low.contains("private")) return L10n.t("المقطع خاص");
        if (low.contains("age") && (low.contains("confirm") || low.contains("restrict") || low.contains("inappropriate"))) {
            return L10n.t("المقطع مقيّد بالعمر");
        }
        if (low.contains("unavailable") || low.contains("not available") || low.contains("removed")) {
            return L10n.t("المقطع غير متاح");
        }
        for (int i = 0; i < r.length(); i++) {
            char c = r.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF) return L10n.t(r); // the engine's own words, already in Arabic
        }
        return L10n.t("تعذّر تشغيل هذا المقطع");
    }

    @Override
    public void onAspect(float ratio) {
        aspect = ratio;
        if (frame != null) frame.setRatio(ratio);
        if (fullFrame != null) fullFrame.setRatio(ratio);
    }

    // ================================================================ full screen

    /**
     * The video on the whole screen: «المقاطع», its title and channel, and «تصغير إلى البطاقة» at the top; the
     * progress (a touch moves it), back 10 s / play / ahead 10 s and the list's next video at the foot. They go
     * a moment after the video moves, and a touch brings them back.
     */
    private void openFull() {
        if (full != null) return;
        if (idle() && !loading) {
            tv.tubePage.open();
            return;
        }
        full = new FrameLayout(home);
        full.setBackgroundColor(Color.BLACK);
        full.setClickable(true);
        full.setLayoutDirection(L10n.dir());
        fullFrame = new AspectFrame(home);
        fullFrame.setRatio(aspect);
        TextureView big = new TextureView(home);
        fullFrame.addView(big, new FrameLayout.LayoutParams(-1, -1));
        full.addView(fullFrame, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        fullHint = label("", 18, 0xE6FFFFFF, false);
        fullHint.setSingleLine(false);
        fullHint.setGravity(Gravity.CENTER);
        full.addView(fullHint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        chrome = new FrameLayout(home);
        View topShade = new View(home);
        topShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xB8000000, 0x00000000}));
        chrome.addView(topShade, new FrameLayout.LayoutParams(-1, px(150), Gravity.TOP));
        View footShade = new View(home);
        footShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xCC000000}));
        chrome.addView(footShade, new FrameLayout.LayoutParams(-1, px(230), Gravity.BOTTOM));

        LinearLayout top = new LinearLayout(home);
        top.setGravity(Gravity.TOP);
        top.setPadding(px(28), px(24), px(28), 0);
        top.addView(pill(DeckIcon.LIBRARY, L10n.t("المقاطع"), false, () -> {
            closeFull();
            tv.tubePage.open();
        }), new LinearLayout.LayoutParams(-2, px(52)));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        fullTitle = label("", 26, 0xFFFFFFFF, true);
        words.addView(fullTitle, new LinearLayout.LayoutParams(-1, -2));
        fullMeta = label("", 16, 0xBFFFFFFF, false);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.topMargin = px(6);
        words.addView(fullMeta, ml);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.setMarginStart(px(22));
        wl.setMarginEnd(px(16));
        wl.topMargin = px(4);
        top.addView(words, wl);
        top.addView(pill(DeckIcon.FULL_EXIT, L10n.t("تصغير إلى البطاقة"), true, this::closeFull),
                new LinearLayout.LayoutParams(-2, px(52)));
        chrome.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout foot = new LinearLayout(home);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setPadding(px(28), 0, px(28), px(22));
        progress = new Progress(home);
        foot.addView(progress, new LinearLayout.LayoutParams(-1, px(24)));
        LinearLayout times = new LinearLayout(home);
        times.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        fullPos = label("", 15, 0xCCFFFFFF, false);
        fullPos.setTextDirection(View.TEXT_DIRECTION_LTR);
        times.addView(fullPos, new LinearLayout.LayoutParams(0, -2, 1f));
        fullDur = label("", 15, 0xCCFFFFFF, false);
        fullDur.setTextDirection(View.TEXT_DIRECTION_LTR);
        fullDur.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        times.addView(fullDur, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = px(4);
        foot.addView(times, tl);

        FrameLayout row = new FrameLayout(home);
        nextChip = nextChip();
        row.addView(nextChip, new FrameLayout.LayoutParams(-2, px(62), Gravity.START | Gravity.CENTER_VERTICAL));
        LinearLayout ctl = new LinearLayout(home);
        ctl.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); // back on the left, ahead on the right, as the progress runs
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.addView(fullBtn(DeckIcon.BACK10, L10n.t("رجوع 10 ثوانٍ"), v -> seek(-10_000)), new LinearLayout.LayoutParams(px(62), px(62)));
        fullPlay = fullBtn(DeckIcon.PAUSE, L10n.t("تشغيل المقطع أو إيقافه"), v -> {
            if (idle()) tv.tubePage.open(); else toggle();
        });
        fullPlay.setBackground(fill(0xFFFFFFFF, 999));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(84), px(84));
        pl.leftMargin = px(24);
        pl.rightMargin = px(24);
        ctl.addView(fullPlay, pl);
        ctl.addView(fullBtn(DeckIcon.FWD10, L10n.t("تقديم 10 ثوانٍ"), v -> seek(10_000)), new LinearLayout.LayoutParams(px(62), px(62)));
        row.addView(ctl, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(84));
        rl.topMargin = px(10);
        foot.addView(row, rl);
        chrome.addView(foot, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        full.addView(chrome, new FrameLayout.LayoutParams(-1, -1));
        full.setOnClickListener(v -> showBar());

        tv.view.addView(full, new FrameLayout.LayoutParams(-1, -1));
        full.setElevation(px(30));
        tube().attach(big);
        paint();
        showBar();
    }

    /** A pill on the full screen's top: «المقاطع» (dark) or «تصغير إلى البطاقة» (red). */
    private View pill(int icon, String text, boolean red, Runnable click) {
        LinearLayout p = new LinearLayout(home);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(px(20), 0, px(20), 0);
        if (red) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFF87171, 0xFFDC2626});
            g.setCornerRadius(px(999));
            p.setBackground(g);
            p.setElevation(px(6));
        } else {
            GradientDrawable g = fill(0x9E0F172A, 999);
            g.setStroke(Math.max(1, px(1)), 0x24FFFFFF);
            p.setBackground(g);
        }
        ImageView i = new ImageView(home);
        i.setScaleType(ImageView.ScaleType.CENTER);
        i.setImageDrawable(new DeckIcon(home, icon, 0xFFFFFFFF, px(red ? 26 : 24)));
        p.addView(i, new LinearLayout.LayoutParams(px(28), px(28)));
        TextView t = label(text, 18, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(9));
        p.addView(t, tl);
        clickable(p, text, v -> click.run());
        return p;
    }

    private ImageView fullBtn(int icon, String desc, View.OnClickListener click) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new DeckIcon(home, icon, 0xFFFFFFFF, px(32)));
        b.setBackground(fill(0x24FFFFFF, 999));
        clickable(b, desc, v -> {
            click.onClick(v);
            showBar();
        });
        return b;
    }

    /** «التالي تلقائيًا»: the list's next video, its picture and title; a touch plays it now. */
    private LinearLayout nextChip() {
        LinearLayout chip = new LinearLayout(home);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPaddingRelative(px(6), px(6), px(16), px(6));
        GradientDrawable g = fill(0x9E0F172A, 18);
        g.setStroke(Math.max(1, px(1)), 0x24FFFFFF);
        chip.setBackground(g);
        FrameLayout th = new FrameLayout(home);
        th.setBackgroundColor(0xFF1E293B);
        PageKit.clip(th, px(10));
        nextThumb = new ImageView(home);
        nextThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        th.addView(nextThumb, new FrameLayout.LayoutParams(-1, -1));
        chip.addView(th, new LinearLayout.LayoutParams(px(84), px(48)));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(label(L10n.t("التالي تلقائيًا"), 13, 0xB3FFFFFF, false));
        nextTitle = label("", 15, 0xFFFFFFFF, true);
        nextTitle.setMaxWidth(px(190));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.topMargin = px(4);
        words.addView(nextTitle, nl);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
        wl.setMarginStart(px(10));
        chip.addView(words, wl);
        clickable(chip, L10n.t("التالي تلقائيًا"), v -> {
            if (playNext()) showBar();
        });
        return chip;
    }

    private void paintNext() {
        if (nextChip == null) return;
        TubeFeed.Video n = next();
        nextChip.setVisibility(n == null ? View.GONE : View.VISIBLE);
        if (n == null) return;
        TubeThumbs.load(nextThumb, n.thumb);
        nextTitle.setText(n.title != null ? n.title : "");
    }

    private void showBar() {
        if (chrome == null) return;
        chrome.animate().cancel();
        chrome.setVisibility(View.VISIBLE);
        chrome.setAlpha(1f);
        handler.removeCallbacks(hideBar);
        handler.postDelayed(hideBar, 3500L);
    }

    boolean isFull() {
        return full != null;
    }

    /** «تصغير إلى البطاقة»: the video goes on in the card. */
    void closeFull() {
        if (full == null) return;
        handler.removeCallbacks(hideBar);
        ViewGroup parent = (ViewGroup) full.getParent();
        if (parent != null) parent.removeView(full);
        full = null;
        chrome = null;
        fullFrame = null;
        fullPlay = null;
        fullTitle = null;
        fullMeta = null;
        fullPos = null;
        fullDur = null;
        fullHint = null;
        progress = null;
        nextChip = null;
        nextThumb = null;
        nextTitle = null;
        if (tube != null && screen != null) tube.attach(screen);
    }

    /** The full screen's progress: red over a pale line, left to right; a touch or a drag moves the video there. */
    private final class Progress extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();
        private float part;
        boolean dragging;

        Progress(Context c) {
            super(c);
            setContentDescription(L10n.t("موضع المقطع"));
        }

        void setPart(float p) {
            part = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = px(8), h = Math.max(2, px(6)), cy = getHeight() / 2f;
            float x0 = r, x1 = getWidth() - r, x = x0 + (x1 - x0) * part;
            paint.setColor(0x40FFFFFF);
            bar.set(x0, cy - h / 2, x1, cy + h / 2);
            canvas.drawRoundRect(bar, h, h, paint);
            paint.setColor(0xFFEF4444);
            bar.set(x0, cy - h / 2, x, cy + h / 2);
            canvas.drawRoundRect(bar, h, h, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(x, cy, r, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (tube == null || error != null) return false;
            long d = tube.durationMs();
            if (d == C.TIME_UNSET || d <= 0) return false;
            float r = px(8);
            setPart((e.getX() - r) / Math.max(1f, getWidth() - 2 * r));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    break;
                case MotionEvent.ACTION_UP:
                    tube.seekTo(Math.round(part * d));
                    dragging = false;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    break;
                default:
                    break;
            }
            if (fullPos != null) fullPos.setText(clock(Math.round(part * d)));
            showBar();
            return true;
        }
    }

    /** A frame that keeps the video's shape inside the room it is given, centred (black around it). */
    static final class AspectFrame extends FrameLayout {
        private float ratio = 16f / 9f;

        AspectFrame(Context c) {
            super(c);
        }

        void setRatio(float r) {
            if (r <= 0 || Math.abs(r - ratio) < 0.01f) return;
            ratio = r;
            requestLayout();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
            if (w > 0 && h > 0) {
                if (w / (float) h > ratio) w = Math.round(h * ratio);
                else h = Math.round(w / ratio);
            }
            super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }
}
