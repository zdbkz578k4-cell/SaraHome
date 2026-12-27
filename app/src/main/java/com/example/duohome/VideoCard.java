package com.example.duohome;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.TextureView;
import android.view.View;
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

    /** The whole screen's page while the video is on it. */
    private FullVideo full;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTime();
            // Where it is, now and then, so a box switched off with the car still knows.
            if (playing && ++ticks % 15 == 0) remember();
            if (tube != null && (playing || loading)) handler.postDelayed(this, 1000L);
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
            else playPause();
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
        if (full != null) full.restyle();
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
        if (full != null) full.paint();
        updateTime();
    }

    private void updateTime() {
        long d = length(), p = tube != null && error == null ? tube.positionMs() : 0;
        if (timeView != null) timeView.setText(d > 0 ? clock(p) + " / " + clock(d) : p > 0 ? clock(p) : "");
        boolean live = current != null && current.live;
        if (full != null) full.time(p, live ? 0 : d, live);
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
            tube.attach(full != null ? full.picture() : screen);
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

    TubeFeed.Video next() {
        return queue != null && queueAt >= 0 && queueAt + 1 < queue.size() ? queue.get(queueAt + 1) : null;
    }

    /** The list's next video, in the same place (the card or the whole screen); false when the list is done. */
    boolean playNext() {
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
        if (full != null) full.setRatio(aspect);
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

    void seek(long ms) {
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
        if (full != null) full.setRatio(ratio);
    }

    // ================================================================ full screen

    /** The video on the whole screen (FullVideo). */
    private void openFull() {
        if (full != null) return;
        if (idle() && !loading) {
            tv.tubePage.open();
            return;
        }
        full = new FullVideo(tv, this, aspect);
        tube().attach(full.picture());
        updateTime();
    }

    boolean isFull() {
        return full != null;
    }

    /** «تصغير إلى البطاقة»: the video goes on in the card. */
    void closeFull() {
        if (full == null) return;
        full.close();
        full = null;
        if (tube != null && screen != null) tube.attach(screen);
    }

    /** The next turn, for the map beside the full video. */
    void showTurn(NavStrip.Turn t) {
        if (full != null) full.showTurn(t);
    }

    /** The minute or the weather changed. */
    void clock() {
        if (full != null) full.clock();
    }

    // What the full screen shows and does.

    boolean playing() {
        return playing;
    }

    /** It plays, or will as soon as it is loaded. */
    boolean moving() {
        return playing || loading;
    }

    String title() {
        return title != null ? title : "";
    }

    String meta() {
        String m = current != null && current.meta != null && !current.meta.isEmpty() ? current.meta : author;
        return m != null ? m : "";
    }

    String fullHint() {
        return error != null ? error : loading ? L10n.t("يُحمَّل المقطع…") : ended ? L10n.t("انتهى المقطع") : null;
    }

    void playPause() {
        if (idle()) tv.tubePage.open();
        else toggle();
    }

    /** The video's length in milliseconds; 0 while it is not known, and when it did not play. */
    long length() {
        long d = tube != null && error == null ? tube.durationMs() : 0;
        return d == C.TIME_UNSET ? 0 : Math.max(0, d);
    }

    void seekTo(long ms) {
        if (tube != null) tube.seekTo(ms);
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
