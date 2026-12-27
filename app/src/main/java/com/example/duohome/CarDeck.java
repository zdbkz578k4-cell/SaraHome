package com.example.duohome;

import android.Manifest;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 5.2.0-car: the home as a dial. In the middle, a round dial like the car's own gauges: what plays, its light wave
 * following the sound, a ring that fills as a surah goes on, and the buttons on its lower edge. On the start side
 * the clock and the weather; on the other, the sources (the Quran, the radio, an audio app) and what comes next.
 * Along the bottom, the box's apps. Light by day, dark blue by night; the dial takes the colour of what plays: a
 * station's own colour, the Quran's gold, a cover's.
 */
final class CarDeck implements NowPlaying.Listener {
    /** The dial's face radius and its centre's height, in points of a 1280×720 screen. */
    private static final float R = 232f, CY = 304f;
    private static final int SRC_QURAN = 0, SRC_RADIO = 1, SRC_FILES = 2;
    private static final String PREF_MIC_ASKED = "rec_audio_asked";
    static final int REQUEST_ONCE = 1002;
    /** The bottom bar goes down after a few seconds without a touch (on unless turned off in the settings). */
    static final String PREF_DOCK_HIDE = "dock_autohide";
    private static final long DOCK_IDLE_MS = 5000L;
    /** How far the bottom bar goes down to leave the screen, and the strip at the foot where a touch brings it up. */
    private static final float DOCK_DROP = 130f, DOCK_REACH = 110f;

    final FrameLayout view;
    private final CarHome tv;
    private final HomeActivity home;
    final NowPlaying np;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AudioLevel audio;
    final VideoCard video;
    /** OsmAnd's next turn, through «جسر OsmAnd», on top of the card. */
    final OsmAndLink osmand;
    private final NavStrip nav;
    /** The turns of the home's own guidance, said aloud. */
    private final TurnVoice voice;

    /** Pixels to one of the home's points: the dial's, and the part's being built ({@link #scale}). */
    private float unit = 1f, u = 1f;
    /**
     * 5.9.0-car (the approved mockup «بطاقات أكبر»): on a screen wider than 1280×720 the two cards and the bottom bar grow
     * into the room beside the dial and under it. How much larger than the dial's points each of them is.
     */
    private float cardScale = 1f, listScale = 1f, dockScale = 1f;
    /** Where the start card begins, and how low the two cards may reach above the bottom bar (pixels). */
    private int cardTop, floor;
    private int builtW, builtH;
    private boolean builtDay;
    private boolean day = true;
    private boolean resumed;
    private boolean covered;
    private boolean asked;
    /** The last sound heard was another app's: the wheel's play brings it back. */
    private boolean appLast;
    private int lastMinute = -1;

    // The colours of the moment (set by palette()).
    private int ink, sub;
    /** The cards are clear glass over the map (MapGlass) and have no ground of their own. */
    private boolean glass;
    /** The glass's slider while it is open. */
    private GlassPanel glassPanel;

    private TextView clock, ampm, date, temp, sky;
    private ImageView wxIcon;
    private DialFace dial;
    private LightRibbon ribbon;
    private FrameLayout artBox;
    private ImageView art, playBtn;
    private TextView mTitle, mSub, hush, tStart, tEnd, liveBadge, nextLine;
    private int liveColor;
    private final LinearLayout[] srcCards = new LinearLayout[3];
    /** The sources as buttons with their names; and as icons beside the dial while the map shows a way. */
    private LinearLayout srcColumn, srcSmall, nextRow;
    static final int SOURCES_WIDE = 310;
    private MatchesCard matches;
    private LinearLayout dockRow;
    private View dockBar, dockHandle;
    /** The start card's rows of the time and of the date. */
    private View clockRow, dateRow;
    /** The rows of the way the video's picture was last fitted beside ({@link #fitVideo}). */
    private int fitted;
    private boolean dockDown, revealing;
    /** The apps the bottom bar shows now, by key, in its order («كل التطبيقات» shows them first). */
    final List<String> docked = new ArrayList<>();
    // Where the name and the wave stand on the dial: lower while a reciter's drawing is behind them.
    private FrameLayout.LayoutParams ribbonPlace;
    private LinearLayout.LayoutParams titlePlace, subPlace;
    private String mediaKey;
    private int[] wave = {0xFFFFE29A, 0xFFF59E0B, 0xFFEA580C};
    private int[] deep = {0xFFB45309, 0xFFD97706, 0xFF92400E};

    private final Runnable dropDock = () -> {
        if (glassPanel == null) setDockDown(true, true);
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            int minute = (int) (System.currentTimeMillis() / 60000L);
            if (minute != lastMinute) refresh();
            else updateBar();
            navChanged();
            tv.matches.tick();
            handler.postDelayed(this, 1000L);
        }
    };

    CarDeck(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.np = new NowPlaying(home, this);
        this.video = new VideoCard(tv);
        this.osmand = new OsmAndLink(home, this::navChanged);
        this.nav = new NavStrip(home, osmand, tv.map, this::fitVideo);
        this.voice = new TurnVoice(tv);
        if (tv.map != null) tv.map.setNavListener(this::navChanged);
        this.audio = new AudioLevel(home, () -> {
            return resumed ? tv.quran.audioSessionId() : -1;
        });
        view = new FrameLayout(home) {
            // Every touch on the home holds the bottom bar up a while; with the bar down, a touch or a swipe at the
            // foot of the screen brings it back (and does nothing else).
            @Override
            public boolean onInterceptTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    if (dockDown && e.getY() > getHeight() - px(DOCK_REACH)) {
                        revealing = true;
                        setDockDown(false, true);
                        return true;
                    }
                    holdDock();
                }
                return super.onInterceptTouchEvent(e);
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                if (revealing) {
                    int a = e.getActionMasked();
                    if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) revealing = false;
                    return true;
                }
                return super.onTouchEvent(e);
            }
        };
        view.setLayoutDirection(L10n.dir());
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != builtW || b - t != builtH) v.post(this::build);
        });
    }

    // ================================================================ life

    void resume() {
        resumed = true;
        np.start();
        osmand.start();
        GoogleMaps.follow(this::navChanged);
        if (ribbon != null) ribbon.setShown(!covered);
        if (isDay(home.prefs) != builtDay || map() && MapGlass.on(home.prefs) != glass) build();
        refresh();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000L);
        setDockDown(false, false);
        askOnce();
    }

    void pause() {
        resumed = false;
        handler.removeCallbacks(dropDock);
        voice.silence();
        video.pause();
        osmand.stop();
        GoogleMaps.follow(null);
        if (ribbon != null) ribbon.setShown(false);
        handler.removeCallbacks(tick);
        np.stop();
        audio.release();
    }

    void destroy() {
        video.destroy();
    }

    void restyle() {
        builtW = 0;
        build();
    }

    /** Another app's sound started or stopped: only the wheel's keys follow it (the dial is the home's own). */
    @Override
    public void nowPlayingChanged() {
        if (np.playing()) appLast = true;
    }

    void mediaChanged() {
        if (tv.quran.isPlayingOrBuffering()) appLast = false;
        updateMedia();
    }

    /** The box's apps were added, taken away or put in another order. */
    void appsChanged() {
        if (dockRow != null) fillDock();
    }

    /**
     * Two permissions, each asked once, a moment after the home shows: «تسجيل الصوت», with which the wave follows the
     * sound (nothing is recorded), and reading the sound files. A request that came back empty (another request was
     * open) is asked again next time.
     */
    private void askOnce() {
        if (asked) return;
        final List<String> ask = new ArrayList<>();
        if (!AudioLevel.permitted(home) && !home.prefs.getBoolean(PREF_MIC_ASKED, false)) ask.add(Manifest.permission.RECORD_AUDIO);
        if (!tv.sounds.permitted() && !home.prefs.getBoolean(SoundFiles.PREF_ASKED, false)) ask.add(SoundFiles.permission());
        if (ask.isEmpty()) return;
        asked = true;
        handler.postDelayed(() -> {
            if (!resumed) {
                asked = false;
                return;
            }
            try {
                home.requestPermissions(ask.toArray(new String[0]), REQUEST_ONCE);
            } catch (Exception ignored) {
            }
        }, 2500L);
    }

    /** The answer came back (allowed or not): not asked again. */
    static void answered(HomeActivity home, String[] permissions) {
        for (String p : permissions) {
            home.prefs.edit().putBoolean(p.equals(Manifest.permission.RECORD_AUDIO) ? PREF_MIC_ASKED : SoundFiles.PREF_ASKED, true).apply();
        }
    }

    /** Day from sunrise to sunset by the internet's clock (NetClock), unless the settings fix it or the quick menu's tile was touched. */
    static boolean isDay(android.content.SharedPreferences prefs) {
        String now = stretch(prefs), tapped = prefs.getString(CarBackdrops.PREF_DAY_NIGHT_TAPPED, "");
        if (tapped.equals("day@" + now)) return true;
        if (tapped.equals("night@" + now)) return false;
        String mode = prefs.getString(CarBackdrops.PREF_DAY_NIGHT_MODE, "auto");
        if ("day".equals(mode)) return true;
        if ("night".equals(mode)) return false;
        return skyIsDay(prefs);
    }

    /** The quick menu's tile: the other colours, for the rest of this day or of this night only. */
    static void tapDayNight(android.content.SharedPreferences prefs, boolean day) {
        prefs.edit().putString(CarBackdrops.PREF_DAY_NIGHT_TAPPED, (day ? "day@" : "night@") + stretch(prefs)).apply();
    }

    private static String stretch(android.content.SharedPreferences prefs) {
        long at = prefs.getLong("sky_at", 0L);
        return stretch(skyIsDay(prefs), at > 0 ? at : NetClock.now());
    }

    /** One name for each day and each night: a night keeps the date of its evening until the sun is up. */
    static String stretch(boolean day, long time) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        if (!day) c.add(Calendar.HOUR_OF_DAY, -12);
        return (day ? "d" : "n") + c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
    }

    /** The real sky, whatever colours the screen was told to use. */
    static boolean skyIsDay(android.content.SharedPreferences prefs) {
        long at = prefs.getLong("sky_at", 0L); // the screenshot harness only
        return Weather.sunIsUp(prefs, at > 0 ? at : NetClock.now());
    }

    /** The sound's level, for the wave on the radio page. */
    LightRibbon.Levels levels() {
        return audio::level;
    }

    /** A page with a wave of its own is over the home: the home's rests until it closes. */
    void setCovered(boolean on) {
        covered = on;
        if (ribbon != null) ribbon.setShown(resumed && !covered);
    }

    // ================================================================ build

    private int px(float units) {
        return Math.round(units * u);
    }

    /** What is built from here on is so many times the dial's size; every size of it goes through px() and text(). */
    private void scale(float part) {
        u = unit * part;
    }

    private void palette() {
        if (day) {
            ink = 0xFF0F172A;
            sub = 0xFF64748B;
        } else {
            ink = 0xFFFFFFFF;
            sub = 0xA6FFFFFF;
        }
        if (glass) sub = day ? 0xFF334155 : 0xFFCBD5E1; // the streets are behind the small words
    }

    /** The ground of the small buttons on a card. */
    private int buttons() {
        if (glass) return day ? 0x8CFFFFFF : 0x24FFFFFF;
        return day ? 0xFFF1F5F9 : 0x1CFFFFFF;
    }

    void build() {
        int w = view.getWidth(), h = view.getHeight();
        if (w == 0 || h == 0) return;
        builtW = w;
        builtH = h;
        day = isDay(home.prefs);
        builtDay = day;
        unit = Math.min(w / 1280f, h / 720f);
        scale(1f);
        // From the dial to the screen's edge: 364 points on 1280×720, 684 on the box's 1920×720.
        float side = w / u / 2f - (R + 44), wide = Math.max(0f, Math.min(1f, (side - 364f) / 320f));
        cardScale = 1f + 0.42f * wide;
        listScale = 1f + 0.36f * wide;
        dockScale = 1f + 0.14f * wide;
        if (map()) {
            tv.map.setDay(day);
            glass = tv.map.useGlass(MapGlass.on(home.prefs));
        }
        palette();
        glassPanel = null;
        clockRow = null;
        mediaKey = null;
        liveColor = 0;
        view.removeAllViews();
        GradientDrawable bg = new GradientDrawable();
        bg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        bg.setGradientCenter(0.5f, 0.45f);
        bg.setGradientRadius(Math.max(w, h) * 0.62f);
        bg.setColors(day ? new int[]{0xFFFFFFFF, 0xFFEEF2F7, 0xFFDCE4EE} : new int[]{0xFF0F2440, 0xFF081426, 0xFF040A15});
        // With the live map the home is drawn over it; without (no map on this box) on its own backdrop.
        view.setBackground(tv.map != null ? null : bg);

        view.addView(dialBox(), dialParams());

        // The two cards keep near the dial and grow away from it.
        LinearLayout card = startCard();
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(px(330 * cardScale), -2, Gravity.TOP | Gravity.START);
        tl.setMarginStart(px(side + 2 - 6 * wide - 330 * cardScale));
        tl.topMargin = cardTop = px(56 - 22 * wide);
        view.addView(card, tl);

        srcColumn = sourcesColumn();
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(px(SOURCES_WIDE * listScale), -2, Gravity.TOP | Gravity.END);
        sl.setMarginEnd(px(side - 22 * (1 - wide) - SOURCES_WIDE * listScale));
        sl.topMargin = px(104 - 40 * wide); // under the compass where the screen is narrow
        view.addView(srcColumn, sl);
        srcSmall = sourcesSmall();
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(px(60), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        ml.topMargin = px(170);
        view.addView(srcSmall, ml);
        srcSmall.setTranslationX((L10n.rtl() ? -1 : 1) * px(R + 86));

        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        dl.bottomMargin = px(14 - 8 * wide);
        dockBar = dock();
        view.addView(dockBar, dl);
        dockBar.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        floor = h - dl.bottomMargin - dockBar.getMeasuredHeight() - px(10);
        dockHandle = dockHandle();
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(px(120), px(30), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = px(8);
        view.addView(dockHandle, hl);
        setDockDown(dockDown, false);
        if (glass) {
            List<MapGlass.Pane> panes = new ArrayList<>();
            panes.add(new MapGlass.Pane(card, px(28 * cardScale), false));
            panes.add(new MapGlass.Pane(srcColumn, px(28 * listScale), false));
            panes.add(new MapGlass.Pane(dockBar, px(30 * dockScale), false));
            for (int i = 0; i < srcSmall.getChildCount(); i++) panes.add(new MapGlass.Pane(srcSmall.getChildAt(i), px(20), true));
            tv.map.setPanes(panes);
        }

        fitted = -1;
        navChanged();
        refresh();
    }

    // ---------------------------------------------------------------- the glass's slider

    void matchesChanged() {
        if (matches != null) matches.update();
    }

    /** The settings' button «اضبط»: the slider opens here, over the cards it changes. */
    void openGlassPanel() {
        if (!glass || !resumed || glassPanel != null) return;
        setDockDown(false, false);
        glassPanel = new GlassPanel(home, tv.map.glass(), day, u, px(CY), this::closeGlassPanel);
        view.addView(glassPanel.view, new FrameLayout.LayoutParams(-1, -1));
    }

    /** True when it was open. */
    boolean closeGlassPanel() {
        if (glassPanel == null) return false;
        view.removeView(glassPanel.view);
        glassPanel = null;
        holdDock();
        return true;
    }

    /** The live map is behind the home: cards that are not glass are nearly solid, so no street shows through them. */
    private boolean map() {
        return tv.map != null;
    }

    private GradientDrawable fill(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        return g;
    }

    /** The ground of the two cards beside the dial; none on glass, which the map draws under them. */
    private GradientDrawable cardGround() {
        if (glass) return null;
        GradientDrawable g = fill(day ? (map() ? 0xF5FFFFFF : 0xE6FFFFFF) : (map() ? 0xEB0E1D33 : 0x14FFFFFF), 28);
        if (!day) g.setStroke(Math.max(1, px(1)), 0x17FFFFFF);
        return g;
    }

    private GradientDrawable gradient(int a, int b, float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(px(radius));
        return g;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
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

    // ---------------------------------------------------------------- the start card: the time, the weather, the video

    /**
     * 5.4.0-car: the start side is one card (the mockup «SmartTube مثبت داخل البطاقة»): the time and the weather on
     * top, small, and under them YouTube playing inside the card (VideoCard).
     */
    private LinearLayout startCard() {
        scale(cardScale);
        LinearLayout card = new LinearLayout(home);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(16), px(14), px(16), px(16));
        card.setBackground(cardGround());
        card.setElevation(px(day && !glass ? 6 : 0));
        card.setClickable(true); // its empty places are not the map's

        LinearLayout top = new LinearLayout(home);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        clock = text("", 34, ink, true);
        clock.setTextDirection(View.TEXT_DIRECTION_LTR);
        top.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        ampm = text("", 15, sub, true);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2);
        al.setMarginStart(px(6));
        top.addView(ampm, al);
        top.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout wx = new LinearLayout(home);
        wx.setOrientation(LinearLayout.HORIZONTAL);
        wx.setGravity(Gravity.CENTER_VERTICAL);
        wxIcon = new ImageView(home);
        wxIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (day) wxIcon.setColorFilter(WeatherPage.ON_LIGHT);
        wx.addView(wxIcon, new LinearLayout.LayoutParams(px(34), px(34)));
        temp = text("", 24, ink, true);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2);
        ml.setMarginStart(px(6));
        wx.addView(temp, ml);
        clickable(wx, L10n.t("الطقس"), v -> WeatherPage.open(tv));
        top.addView(wx, new LinearLayout.LayoutParams(-2, -2));
        card.addView(top, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout second = new LinearLayout(home);
        dateRow = second;
        second.setOrientation(LinearLayout.HORIZONTAL);
        date = text("", 13, sub, false);
        second.addView(date, new LinearLayout.LayoutParams(0, -2, 1f));
        sky = text("", 13, sub, false);
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(-2, -2);
        kl.setMarginStart(px(8));
        second.addView(sky, kl);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = px(4);
        card.addView(second, sl);

        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.topMargin = px(10);
        card.addView(nav.build(u, day, ink, sub, glass, buttons()), nl);

        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-1, -2);
        vl.topMargin = px(12);
        card.addView(video.build(u, unit, day, ink, sub, buttons()), vl);
        clockRow = top; // the card is whole: its rows can be measured from here on (fitVideo)
        scale(1f);
        return card;
    }

    /**
     * The way's strip on the card; and, for a way on the home's own map, the sources make room for it. The car on the map
     * stands in the free place beside them: out at the edge while the larger card is there.
     */
    private void navChanged() {
        nav.update();
        fitVideo();
        if (srcColumn == null) return;
        boolean small = tv.map != null && tv.map.guide.active();
        srcColumn.setVisibility(small ? View.GONE : View.VISIBLE);
        srcSmall.setVisibility(small ? View.VISIBLE : View.GONE);
        if (tv.map == null) return;
        tv.map.carAside(small ? 0f : (listScale - 1f) / 0.36f);
        tv.map.guided(nav.turn() != null, (view.getWidth() - dockBar.getMeasuredWidth()) / 2f);
        video.showTurn(nav.turn());
        voice.follow();
    }

    /** The next turn now, or null while nothing guides. */
    NavStrip.Turn turn() {
        return nav.turn();
    }

    /** A turn is being said: «خُفض الصوت مؤقتًا» on the dial while it plays something. */
    void hushed(boolean on) {
        if (hush != null) hush.setVisibility(on && tv.quran.isPlayingOrBuffering() ? View.VISIBLE : View.GONE);
    }

    /**
     * The video's picture takes what the card's other rows leave it above the bottom bar. Where the rows of the way leave
     * it too little, the video's name gives it its place, then the date, then the video's buttons.
     */
    private void fitVideo() {
        int rows = nav.rows();
        if (clockRow == null || rows == fitted) return;
        fitted = rows;
        scale(cardScale);
        int wide = px(330 - 32), free = floor - cardTop - px(14 + 16 + 12);
        free -= high(clockRow, wide) + (rows == 0 ? 0 : high(nav.view(), wide));
        View[] give = {video.controls(), dateRow, video.words()};
        for (View v : give) free -= high(v, wide);
        for (int i = give.length - 1; i >= 0; i--) {
            boolean stays = free >= px(84);
            give[i].setVisibility(stays ? View.VISIBLE : View.GONE);
            if (!stays) free += high(give[i], wide);
        }
        video.setHeight(Math.min(px(170), Math.max(free, px(48))));
        scale(1f);
    }

    /** A row's height on the card, with the gap over it. */
    private static int high(View row, int wide) {
        row.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        return row.getMeasuredHeight() + ((LinearLayout.LayoutParams) row.getLayoutParams()).topMargin;
    }

    // ---------------------------------------------------------------- the dial

    private FrameLayout.LayoutParams dialParams() {
        int size = px(2 * (R + 44));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        p.topMargin = px(CY - (R + 44));
        return p;
    }

    private View dialBox() {
        float half = R + 44;
        FrameLayout box = new FrameLayout(home);
        box.setClipChildren(false);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        dial = new DialFace(home);
        dial.setGeometry(R * u, u, day);
        // A touch on the dial's face is not one on the map behind it; outside the ring it is.
        dial.setOnTouchListener((v, e) -> Math.hypot(e.getX() - v.getWidth() / 2f, e.getY() - v.getHeight() / 2f) < (R + 14) * u);
        box.addView(dial, new FrameLayout.LayoutParams(-1, -1));

        // The light wave in a round window inside the face.
        FrameLayout window = new FrameLayout(home);
        window.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        window.setClipToOutline(true);
        int win = px(2 * R - 24);
        box.addView(window, new FrameLayout.LayoutParams(win, win, Gravity.CENTER));
        ribbon = new LightRibbon(home);
        ribbon.setLevels(audio::level, l -> dial.setLevel(l));
        ribbonPlace = new FrameLayout.LayoutParams(-1, px(190));
        ribbonPlace.topMargin = px(R - 12);
        window.addView(ribbon, ribbonPlace);

        // What plays: its picture, its name and the line under it.
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setGravity(Gravity.CENTER_HORIZONTAL);
        artBox = new FrameLayout(home);
        artBox.setClipToOutline(true);
        artBox.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        artBox.setElevation(px(6));
        art = new ImageView(home);
        artBox.addView(art, new FrameLayout.LayoutParams(-1, -1));
        words.addView(artBox, new LinearLayout.LayoutParams(px(84), px(84)));
        mTitle = text("", 34, 0xFFFFFFFF, true);
        mTitle.setGravity(Gravity.CENTER);
        // A long name shrinks to fit the dial before it is cut short.
        mTitle.setSingleLine(false);
        mTitle.setMaxLines(1);
        mTitle.setAutoSizeTextTypeUniformWithConfiguration(px(20), px(34), 1, TypedValue.COMPLEX_UNIT_PX);
        titlePlace = new LinearLayout.LayoutParams(-1, px(44));
        titlePlace.topMargin = px(14);
        words.addView(mTitle, titlePlace);
        mSub = text("", 18, 0xB3FFFFFF, false);
        mSub.setGravity(Gravity.CENTER);
        subPlace = new LinearLayout.LayoutParams(-1, -2);
        subPlace.topMargin = px(8);
        words.addView(mSub, subPlace);
        hush = text(L10n.t("خُفض الصوت مؤقتًا"), 17, 0xFFFFFFFF, false);
        hush.setGravity(Gravity.CENTER);
        hush.setPadding(px(18), 0, px(20), 0);
        hush.setBackground(fill(0x1FFFFFFF, 999));
        Drawable low = new DeckIcon(home, DeckIcon.SPEAKER_LOW, 0xFFFFFFFF, px(24));
        low.setBounds(0, 0, px(24), px(24));
        hush.setCompoundDrawablesRelative(low, null, null, null);
        hush.setCompoundDrawablePadding(px(9));
        hush.setVisibility(View.GONE);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-2, px(42));
        hl.topMargin = px(12);
        words.addView(hush, hl);
        clickable(words, L10n.t("يُشغَّل الآن"), v -> openSource(activeSource()));
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(px(340), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        wl.topMargin = px(44 + 44);
        box.addView(words, wl);

        // The buttons on the dial's lower edge, in the order of every player (back on the left).
        LinearLayout ctl = new LinearLayout(home);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER);
        ctl.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        ctl.setClipChildren(false);
        ctl.addView(sideBtn(DeckIcon.PREV, L10n.t("السابق"), v -> mediaStep(false)));
        playBtn = new ImageView(home);
        playBtn.setScaleType(ImageView.ScaleType.CENTER);
        playBtn.setBackground(fill(0xFFFFFFFF, 999));
        playBtn.setElevation(px(10));
        clickable(playBtn, L10n.t("تشغيل أو إيقاف"), v -> mediaPlayPause());
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(100), px(100));
        pl.leftMargin = px(26);
        pl.rightMargin = px(26);
        ctl.addView(playBtn, pl);
        ctl.addView(sideBtn(DeckIcon.NEXT, L10n.t("التالي"), v -> mediaStep(true)));
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-1, px(100), Gravity.TOP);
        cl.topMargin = px(half + R - 62);
        box.addView(ctl, cl);

        // The time gone and the length at the ring's two ends; the badge «مباشر» for a live station.
        tStart = timeLabel();
        tEnd = timeLabel();
        liveBadge = liveBadge();
        box.addView(atRingEnd(half, START_ANGLE, -12, tStart));
        box.addView(atRingEnd(half, END_ANGLE, 12, tEnd, liveBadge));

        ribbon.setShown(resumed && !covered);
        return box;
    }

    private static final float START_ANGLE = 135f, END_ANGLE = 45f;

    /** A place at one end of the ring, with the words shown there in its middle. */
    private FrameLayout atRingEnd(float half, float angle, float shift, TextView... words) {
        double a = Math.toRadians(angle);
        float x = half + (R + 44) * (float) Math.cos(a) + shift;
        float y = half + (R + 44) * (float) Math.sin(a) + 6;
        FrameLayout place = new FrameLayout(home);
        for (TextView w : words) place.addView(w, new FrameLayout.LayoutParams(-2, px(w == liveBadge ? 46 : 36), Gravity.CENTER));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(px(140), px(46), Gravity.TOP | Gravity.LEFT);
        p.leftMargin = px(x - 70);
        p.topMargin = px(y - 23);
        place.setLayoutParams(p);
        return place;
    }

    /** A time beside the ring, over the map's streets: white on a dark ground, as the badge beside it. */
    private TextView timeLabel() {
        TextView t = text("", 18, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setPadding(px(13), 0, px(13), 0);
        t.setBackground(fill(0xE605070D, 999));
        t.setVisibility(View.GONE);
        return t;
    }

    /** «مباشر», white on red while the station is heard and grey while it is stopped (the approved mockup). */
    private TextView liveBadge() {
        TextView t = text(L10n.t("مباشر"), 21, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setLayoutDirection(L10n.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        t.setPaddingRelative(px(20), 0, px(19), 0);
        GradientDrawable dot = fill(0xFFFFFFFF, 999);
        dot.setBounds(0, 0, px(11), px(11));
        t.setCompoundDrawablesRelative(dot, null, null, null);
        t.setCompoundDrawablePadding(px(9));
        t.setVisibility(View.GONE);
        return t;
    }

    private ImageView sideBtn(int icon, String desc, View.OnClickListener click) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new DeckIcon(home, icon, day ? ink : 0xFFFFFFFF, px(24)));
        b.setBackground(fill(day ? 0xFFFFFFFF : (map() ? 0xF0182A44 : 0x1FFFFFFF), 999));
        b.setElevation(px(day ? 5 : 0));
        clickable(b, desc, click);
        b.setLayoutParams(new LinearLayout.LayoutParams(px(60), px(60)));
        return b;
    }

    // ---------------------------------------------------------------- the sources

    /** The sources in one card with what comes next under them (the approved mockup «المصادر: بطاقة واحدة»). */
    private LinearLayout sourcesColumn() {
        scale(listScale);
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(12), px(12), px(12), px(12));
        col.setBackground(cardGround());
        col.setElevation(px(day && !glass ? 6 : 0));
        col.setClickable(true); // its empty places are not the map's
        srcCards[SRC_QURAN] = sourceCard(SRC_QURAN, DeckIcon.BOOK, L10n.t("القرآن"));
        srcCards[SRC_RADIO] = sourceCard(SRC_RADIO, DeckIcon.RADIO, L10n.t("الإذاعة"));
        srcCards[SRC_FILES] = sourceCard(SRC_FILES, DeckIcon.NOTE, L10n.t("ملفات الصوت"));
        for (LinearLayout c : srcCards) col.addView(c, new LinearLayout.LayoutParams(-1, px(66)));

        matches = new MatchesCard(tv, listScale, day, ink, sub, () -> showNext(String.valueOf(nextLine.getText())), () -> floor);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.topMargin = px(4);
        col.addView(matches.view, ml);

        nextRow = new LinearLayout(home);
        nextRow.setOrientation(LinearLayout.VERTICAL);
        View line = new View(home);
        line.setBackgroundColor(day ? 0x140F172A : 0x14FFFFFF);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        ll.setMargins(px(8), px(10), px(8), px(10));
        nextRow.addView(line, ll);
        LinearLayout row = new LinearLayout(home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(16), 0, px(14), 0);
        ImageView ic = new ImageView(home);
        ic.setImageDrawable(new DeckIcon(home, DeckIcon.NEXT, sub, px(20)));
        row.addView(ic, new LinearLayout.LayoutParams(px(20), px(20)));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
        wl.setMarginStart(px(10));
        row.addView(text(L10n.t("التالية:"), 16, sub, false), wl);
        nextLine = text("", 16, day ? 0xFF334155 : 0xFFE2E8F0, true);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(6));
        row.addView(nextLine, nl);
        nextRow.addView(row, new LinearLayout.LayoutParams(-1, px(32)));
        col.addView(nextRow, new LinearLayout.LayoutParams(-1, -2));
        scale(1f);
        return col;
    }

    private LinearLayout sourceCard(int which, int icon, String label) {
        LinearLayout c = new LinearLayout(home);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(18), 0, px(18), 0);
        c.setTag(icon);
        c.addView(new ImageView(home), new LinearLayout.LayoutParams(px(26), px(26)));
        // The name; under the files' one, how many there are.
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(label, 20, ink, false));
        TextView small = text("", 14, sub, false);
        small.setIncludeFontPadding(false);
        small.setVisibility(View.GONE);
        words.addView(small);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(14));
        c.addView(words, nl);
        // At the row's end: the bars of a sound while it plays, «متوقف» while it is paused.
        ImageView bars = new ImageView(home);
        bars.setImageDrawable(new DeckIcon(home, DeckIcon.EQ, 0xFFFFFFFF, px(22)));
        bars.setContentDescription(L10n.t("يعمل"));
        c.addView(bars, new LinearLayout.LayoutParams(px(22), px(22)));
        c.addView(text(L10n.t("متوقف"), 14, 0xD9FFFFFF, false), new LinearLayout.LayoutParams(-2, -2));
        ImageView folder = new ImageView(home);
        folder.setImageDrawable(new DeckIcon(home, DeckIcon.FOLDER, sub, px(24)));
        folder.setVisibility(View.GONE);
        c.addView(folder, new LinearLayout.LayoutParams(px(24), px(24)));
        clickable(c, label, v -> sourceTap(which));
        return c;
    }

    private LinearLayout sourcesSmall() {
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < srcCards.length; i++) {
            final int which = i;
            ImageView b = new ImageView(home);
            b.setScaleType(ImageView.ScaleType.CENTER);
            b.setTag(srcCards[i].getTag());
            clickable(b, String.valueOf(srcCards[i].getContentDescription()), v -> sourceTap(which));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(60), px(60));
            if (i > 0) lp.topMargin = px(12);
            col.addView(b, lp);
        }
        return col;
    }

    /** A source's ground: the colour of what plays for the one in use, the card's for the rest. */
    private void ground(View c, boolean on) {
        GradientDrawable bg;
        if (on) {
            bg = gradient(deep[0], deep[2], 20);
        } else if (glass) {
            bg = null;
        } else if (day) {
            bg = fill(map() ? 0xF2FFFFFF : 0xBFFFFFFF, 20);
        } else {
            bg = fill(map() ? 0xE60E1D33 : 0x0FFFFFFF, 20);
            bg.setStroke(Math.max(1, px(1)), 0x17FFFFFF);
        }
        c.setBackground(bg);
        c.setElevation(on ? px(8) : 0);
        if (Build.VERSION.SDK_INT >= 28) {
            c.setOutlineSpotShadowColor(on ? wave[1] : Color.BLACK);
            c.setOutlineAmbientShadowColor(on ? wave[1] : Color.BLACK);
        }
    }

    /**
     * The files' row: gone while there are none; «فلاش جديد» while a drive waits for the driver's permission (and
     * nothing of the files is heard); the count under the name while something else is heard.
     */
    private void filesRow(boolean active) {
        int n = tv.sounds.tracks().size();
        boolean drive = tv.sounds.hasNewDrive() && !active, shown = active || drive || n > 0;
        LinearLayout c = srcCards[SRC_FILES];
        ImageView icon = (ImageView) srcSmall.getChildAt(SRC_FILES);
        c.setVisibility(shown ? View.VISIBLE : View.GONE);
        icon.setVisibility(shown ? View.VISIBLE : View.GONE);
        int type = drive ? DeckIcon.DISK : DeckIcon.NOTE;
        c.setTag(type);
        icon.setTag(type);
        String name = L10n.t(drive ? "فلاش جديد" : "ملفات الصوت");
        c.setContentDescription(name);
        icon.setContentDescription(name);
        LinearLayout words = (LinearLayout) c.getChildAt(1);
        ((TextView) words.getChildAt(0)).setText(name);
        TextView small = (TextView) words.getChildAt(1);
        small.setText(drive ? L10n.t("المس لقراءة ملفاته") : SoundFiles.count(n));
        small.setVisibility(active ? View.GONE : View.VISIBLE);
        c.getChildAt(4).setVisibility(drive ? View.VISIBLE : View.GONE);
    }

    private void paintSources(int active, boolean playing, boolean paused) {
        if (srcCards[SRC_FILES] == null) return;
        filesRow(active == SRC_FILES);
        for (int i = 0; i < srcCards.length; i++) {
            LinearLayout c = srcCards[i];
            boolean on = i == active;
            int fg = on ? 0xFFFFFFFF : ink;
            ImageView small = (ImageView) srcSmall.getChildAt(i);
            ground(small, on);
            small.setImageDrawable(new DeckIcon(home, (Integer) small.getTag(), fg, px(26)));
            c.setBackground(on ? gradient(deep[0], deep[2], 20 * listScale) : null);
            ((ImageView) c.getChildAt(0)).setImageDrawable(new DeckIcon(home, (Integer) c.getTag(), fg, px(26 * listScale)));
            TextView name = (TextView) ((LinearLayout) c.getChildAt(1)).getChildAt(0);
            name.setTextColor(fg);
            name.setTypeface(Fonts.of(on ? 700 : 400));
            c.getChildAt(2).setVisibility(on && playing ? View.VISIBLE : View.GONE);
            c.getChildAt(3).setVisibility(on && paused && !playing ? View.VISIBLE : View.GONE);
        }
    }

    private static String own(String name) {
        return name.isEmpty() ? name : ArabicText.FSI + name + ArabicText.PDI;
    }

    private void showNext(String name) {
        nextLine.setText(name);
        nextRow.setVisibility(name.isEmpty() || matches.open() ? View.GONE : View.VISIBLE);
    }

    // ---------------------------------------------------------------- the apps

    private View dock() {
        scale(dockScale);
        LinearLayout bar = new LinearLayout(home);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.TOP);
        bar.setPadding(px(22), px(12), px(22), px(8));
        if (!glass) {
            GradientDrawable bg = fill(day ? (map() ? 0xEBFFFFFF : 0xB3FFFFFF) : (map() ? 0xE60B1A2E : 0x0DFFFFFF), 30);
            if (!day) bg.setStroke(Math.max(1, px(1)), 0x14FFFFFF);
            bar.setBackground(bg);
            if (day) bar.setElevation(px(6));
        }
        bar.setClickable(true); // the gaps between the apps are not the map's
        dockRow = bar;
        fillDock();
        return bar;
    }

    /** With the bar down: a small pill at the foot of the screen; a touch on it (or a swipe up) brings the bar back. */
    private View dockHandle() {
        FrameLayout h = new FrameLayout(home);
        GradientDrawable bg = fill(day ? 0xEBFFFFFF : 0xB80F172A, 999);
        if (!day) bg.setStroke(Math.max(1, px(1)), 0x24FFFFFF);
        h.setBackground(bg);
        if (day) h.setElevation(px(4));
        View bar = new View(home);
        bar.setBackground(fill(day ? 0x660F172A : 0xB3FFFFFF, 9));
        h.addView(bar, new FrameLayout.LayoutParams(px(44), Math.max(2, px(5)), Gravity.CENTER));
        h.setContentDescription(L10n.t("إظهار الشريط السفلي"));
        return h;
    }

    private boolean dockHides() {
        return home.prefs.getBoolean(PREF_DOCK_HIDE, true);
    }

    void dockSettingChanged() {
        setDockDown(false, false);
    }

    /** A touch on the home: the bar stays up for another few seconds. */
    private void holdDock() {
        handler.removeCallbacks(dropDock);
        if (resumed && !dockDown && dockHides()) handler.postDelayed(dropDock, DOCK_IDLE_MS);
    }

    /** The bottom bar down (out of the screen, the pill showing) or up; then, up, it goes down again after a while. */
    private void setDockDown(boolean down, boolean animate) {
        if (down && !dockHides()) down = false;
        dockDown = down;
        if (dockBar != null) {
            dockBar.animate().cancel();
            float y = down ? px(DOCK_DROP * dockScale) : 0f, a = down ? 0f : 1f;
            if (animate) dockBar.animate().translationY(y).alpha(a).setDuration(320L).start();
            else {
                dockBar.setTranslationY(y);
                dockBar.setAlpha(a);
            }
        }
        if (dockHandle != null) {
            dockHandle.animate().cancel();
            if (down) {
                dockHandle.setVisibility(View.VISIBLE);
                if (animate) {
                    dockHandle.setAlpha(0f);
                    dockHandle.animate().alpha(1f).setStartDelay(200L).setDuration(220L).start();
                } else {
                    dockHandle.setAlpha(1f);
                }
            } else {
                dockHandle.setVisibility(View.GONE);
            }
        }
        if (!down) holdDock();
    }

    private void fillDock() {
        scale(dockScale);
        dockRow.removeAllViews();
        docked.clear();
        List<HomeActivity.AppEntry> apps = tv.orderedApps();
        int room = Math.max(4, Math.min(9, (int) ((builtW / unit - 640f) / 98f)));
        int shown = 0;
        for (HomeActivity.AppEntry e : apps) {
            if (shown >= room) break;
            Drawable icon = home.shownIcon(e);
            if (icon == null) continue;
            ImageView iv = new ImageView(home);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageDrawable(icon);
            View item = dockItem(iv, e.label, ink);
            clickable(item, e.label, v -> home.launch(e, v));
            docked.add(e.key);
            item.setOnLongClickListener(v -> {
                tv.openAllApps();
                return true;
            });
            shown++;
        }
        View line = new View(home);
        line.setBackgroundColor(day ? 0x1F0F172A : 0x1FFFFFFF);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(Math.max(1, px(1)), px(52));
        ll.topMargin = px(4);
        ll.setMarginStart(px(20));
        dockRow.addView(line, ll);

        FrameLayout all = new FrameLayout(home);
        all.setBackground(fill(glass ? buttons() : day ? 0xFFFFFFFF : 0x12FFFFFF, 18));
        ImageView ai = new ImageView(home);
        ai.setScaleType(ImageView.ScaleType.CENTER);
        ai.setImageDrawable(new DeckIcon(home, DeckIcon.APPS, ink, px(26)));
        all.addView(ai, new FrameLayout.LayoutParams(-1, -1));
        clickable(dockItem(all, L10n.t("كل التطبيقات"), sub), L10n.t("كل التطبيقات"), v -> tv.openAllApps());

        ImageView mi = new ImageView(home);
        mi.setScaleType(ImageView.ScaleType.CENTER);
        mi.setImageDrawable(new DeckIcon(home, DeckIcon.DOTS, sub, px(24)));
        clickable(dockItem(mi, L10n.t("القائمة"), sub), L10n.t("القائمة السريعة"), v -> tv.openQuickMenu());
        scale(1f);
    }

    private View dockItem(View icon, String label, int color) {
        LinearLayout item = new LinearLayout(home);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.addView(icon, new LinearLayout.LayoutParams(px(58), px(58)));
        TextView t = text(label, 13.5f, color, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = px(6);
        item.addView(t, tl);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(78), -2);
        if (dockRow.getChildCount() > 0) lp.setMarginStart(px(20));
        dockRow.addView(item, lp);
        return item;
    }

    // ================================================================ refresh

    void refresh() {
        if (clock == null) return;
        if (isDay(home.prefs) != builtDay) {
            build();
            return;
        }
        lastMinute = (int) (System.currentTimeMillis() / 60000L);
        date.setText(L10n.local(new SimpleDateFormat("EEEE d MMMM", L10n.locale()).format(now())));
        Weather.Now w = tell(clock, ampm, wxIcon, temp);
        sky.setText(w == null ? L10n.t("الطقس بلا اتصال")
                : L10n.local(sky(w.code) + (w.hasEnds() ? " · " + Math.round(w.max) + "° / " + Math.round(w.min) + "°" : "")));
        video.clock();
        updateMedia();
        matches.update();
    }

    private Date now() {
        long at = home.prefs.getLong("sky_at", 0L);
        return new Date(at > 0 ? at : System.currentTimeMillis());
    }

    /** The time and the weather, for the start card and for the card beside the full video. */
    Weather.Now tell(TextView clock, TextView ampm, ImageView icon, TextView temp) {
        Date now = now();
        clock.setText(L10n.local(new SimpleDateFormat("h:mm", Locale.US).format(now)));
        Calendar c = Calendar.getInstance();
        c.setTime(now);
        ampm.setText(c.get(Calendar.AM_PM) == Calendar.AM ? L10n.t("ص") : L10n.t("م"));
        Weather.Now w = Weather.cached(home.prefs);
        icon.setImageResource(w == null ? com.example.duohome.R.drawable.wx_cloudy : WeatherPage.icon(w.code, skyIsDay(home.prefs)));
        temp.setText(w == null ? "--°" : L10n.local(Math.round(w.temp) + "°"));
        return w;
    }

    /** The sky in words from the forecast's weather code (WMO). */
    static String sky(int code) {
        if (code == 0) return L10n.t("صافٍ");
        if (code <= 2) return L10n.t("غائم جزئيًا");
        if (code == 3) return L10n.t("غائم");
        if (code == 45 || code == 48) return L10n.t("ضباب");
        if (code >= 51 && code <= 67) return L10n.t("مطر");
        if (code >= 71 && code <= 77) return L10n.t("ثلج");
        if (code >= 80 && code <= 82) return L10n.t("زخات مطر");
        if (code >= 95) return L10n.t("عاصفة رعدية");
        return L10n.t("غائم");
    }

    // ---------------------------------------------------------------- media

    /**
     * True while the wheel's keys are another app's: it plays, or it was the last one heard and nothing of the home's
     * own took its place. The dial itself shows and moves only the home's own sources (5.7.0-car).
     */
    boolean appHasWheel() {
        if (!np.has()) return false;
        if (np.playing()) return true;
        QuranPlayer q = tv.quran;
        return appLast && !(q.isPlayingOrBuffering() || q.isPaused());
    }

    private int activeSource() {
        int mode = tv.quran.mode();
        return mode == QuranPlayer.MODE_FM ? SRC_RADIO : mode == QuranPlayer.MODE_FILE ? SRC_FILES : SRC_QURAN;
    }

    private void updateMedia() {
        if (mTitle == null) return;
        QuranPlayer q = tv.quran;
        int mode = q.mode();
        boolean playing = q.isPlayingOrBuffering(), paused = q.isPaused(), file = mode == QuranPlayer.MODE_FILE;
        // A file's name is shown as the driver wrote it, in any language of the home, and in its own direction:
        // «01 - English lesson one» would else read «English lesson one - 01» in the Arabic home.
        mTitle.setText(file ? own(q.currentTitle()) : L10n.local(q.currentTitle()));
        mSub.setText(file ? q.currentSubtitle() : L10n.local(q.currentSubtitle()));
        showNext(file ? own(q.nextName()) : L10n.local(q.nextName()));
        playBtn.setImageDrawable(new DeckIcon(home, playing ? DeckIcon.PAUSE : DeckIcon.PLAY, 0xFF0B1220, px(38)));
        ribbon.setMoving(playing);

        // The colours: the station's own, the files' violet, or the Quran's gold.
        int logo = 0, drawing = 0;
        String key;
        int[] w, d;
        if (file) {
            w = FilesPage.WAVE;
            d = FilesPage.GROUND;
            key = "files";
        } else if (mode == QuranPlayer.MODE_FM && RadioStations.byId(q.fmId()) != null) {
            RadioStations.Station st = RadioStations.byId(q.fmId());
            int b = RadioStations.brand(st.id);
            if (b == 0) b = RadioStations.COLORS[Math.max(0, Math.min(RadioStations.COLORS.length - 1, st.tab))][0];
            int[][] bd = HomeColors.brand(b);
            w = bd[0];
            d = bd[1];
            logo = RadioStations.logo(home, st.id);
            key = "fm" + st.id;
        } else {
            w = new int[]{0xFFFFE29A, 0xFFF59E0B, 0xFFEA580C};
            d = new int[]{0xFFB45309, 0xFFD97706, 0xFF92400E};
            drawing = q.drawing();
            key = "quran" + mode + drawing;
        }
        if (!key.equals(mediaKey)) {
            mediaKey = key;
            wave = w;
            deep = d;
            ribbon.setColors(w[0], w[1], w[2]);
            dial.setColors(w[0], w[1], w[2], d[2]);
            behind(drawing, mode == QuranPlayer.MODE_RADIO);
            if (Build.VERSION.SDK_INT >= 28) {
                playBtn.setOutlineSpotShadowColor(w[1]);
                playBtn.setOutlineAmbientShadowColor(w[1]);
            }
            if (logo != 0) {
                art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                art.setImageResource(logo);
                artBox.setBackground(fill(0xFFFFFFFF, 20));
            } else {
                art.setScaleType(ImageView.ScaleType.CENTER);
                int icon = file ? DeckIcon.NOTE : mode == QuranPlayer.MODE_FM ? DeckIcon.RADIO : DeckIcon.BOOK;
                art.setImageDrawable(new DeckIcon(home, icon, 0xFFFFFFFF, px(36)));
                artBox.setBackground(file ? gradient(0xFFC084FC, 0xFF6D28D9, 20)
                        : mode == QuranPlayer.MODE_FM ? gradient(w[1], d[2], 20) : gradient(0xFFFCD34D, 0xFFD97706, 20));
            }
        }
        paintSources(activeSource(), playing, paused);
        updateBar();
    }

    /**
     * A reciter's drawing on the dial takes the small picture's place: the name comes down under his face, with the
     * wave under it. A radio's name says who he is; under a surah's name his own stays.
     */
    private void behind(int drawing, boolean radio) {
        boolean on = drawing != 0;
        dial.setDrawing(drawing);
        artBox.setVisibility(on ? View.GONE : View.VISIBLE);
        mSub.setVisibility(on && radio ? View.GONE : View.VISIBLE);
        mSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(on ? 16 : 18));
        mTitle.setAutoSizeTextTypeUniformWithConfiguration(px(18), px(on ? 28 : 34), 1, TypedValue.COMPLEX_UNIT_PX);
        mTitle.setShadowLayer(on ? px(9) : 0, 0, on ? px(1) : 0, on ? 0xFF05070D : 0);
        mSub.setShadowLayer(on ? px(7) : 0, 0, on ? px(1) : 0, on ? 0xFF05070D : 0);
        titlePlace.topMargin = px(!on ? 14 : radio ? 196 : 184);
        subPlace.topMargin = px(on ? -3 : 8);
        ribbonPlace.topMargin = px(on ? R + 10 : R - 12);
        mTitle.setLayoutParams(titlePlace);
        mSub.setLayoutParams(subPlace);
        ribbon.setLayoutParams(ribbonPlace);
    }

    private void updateBar() {
        if (dial == null) return;
        float f = -1f;
        boolean live = false;
        String a = "", b = "";
        QuranPlayer q = tv.quran;
        int d = q.durationMs();
        if (!q.holds()) {
            live = true;
        } else if (d > 0 && (q.isPlayingOrBuffering() || q.isPaused())) {
            int p = q.positionMs();
            f = p / (float) d;
            a = clockText(p);
            b = clockText(d);
        }
        dial.setProgress(f, live);
        put(tStart, a);
        tStart.setVisibility(a.isEmpty() ? View.GONE : View.VISIBLE);
        put(tEnd, b);
        tEnd.setVisibility(b.isEmpty() ? View.GONE : View.VISIBLE);
        liveBadge.setVisibility(live ? View.VISIBLE : View.GONE);
        int red = q.isPlayingOrBuffering() ? 0xFFDC2626 : 0xFF475569;
        if (live && red != liveColor) {
            liveColor = red;
            GradientDrawable bg = fill(red, 999);
            bg.setStroke(px(3), 0xFF05070D);
            liveBadge.setBackground(bg);
        }
    }

    /** New words only: the same ones again would lay the screen out once more each second. */
    static void put(TextView t, String words) {
        if (!TextUtils.equals(t.getText(), words)) t.setText(words);
    }

    /** 5:12, or 1:05:12 past the hour (Western digits, as the whole home). */
    static String clockText(long ms) {
        long s = Math.max(0L, ms / 1000L);
        if (s >= 3600) return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void mediaPlayPause() {
        tv.quran.togglePlayPause();
        handler.postDelayed(this::updateMedia, 300L);
    }

    /**
     * The wheel's play / pause / stop for another app's sound ({@link #appHasWheel}). Stop pauses: a session's
     * controls have no stop the app keeps its place with.
     */
    void appKey(int code) {
        boolean play = code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                || (code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && !np.playing());
        if (np.playing() != play) np.playPause();
    }

    /** The steering wheel's «السابق» / «التالي»: another app's while its sound is heard, else the dial's. */
    void wheelStep(boolean next) {
        if (!appHasWheel()) mediaStep(next);
        else if (next) np.next();
        else np.previous();
    }

    private void mediaStep(boolean next) {
        tv.quran.skip(next);
        handler.postDelayed(this::updateMedia, 300L);
    }

    /** A source that is not the one in use starts it; the one in use opens its list. */
    private void sourceTap(int which) {
        if (which == activeSource()) {
            openSource(which);
            return;
        }
        if (which == SRC_FILES && tv.sounds.hasNewDrive()) {
            tv.sounds.askFolder(true);
            return;
        }
        if (which == SRC_QURAN) {
            tv.quran.playQuran();
        } else if (which == SRC_RADIO) {
            tv.quran.playFm();
        } else {
            tv.quran.playFiles();
        }
        handler.postDelayed(this::updateMedia, 300L);
    }

    private void openSource(int which) {
        if (which == SRC_FILES) {
            tv.filesPage.open();
        } else if (which == SRC_RADIO) {
            tv.radioPage.open();
        } else {
            tv.library.open(QuranLibrary.tabFor(tv.quran));
        }
    }

    /** Small colour helpers for the dial. */
    static final class HomeColors {
        static int mix(int a, int b, float t) {
            int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
        }

        /**
         * A station's own colour kept close (its hue barely turned): {the wave's three, light to deep}, {three deep
         * ones for the chosen source and the face's glow}.
         */
        static int[][] brand(int c) {
            float[] hsv = new float[3];
            Color.colorToHSV(c, hsv);
            float h = hsv[0], s = Math.max(0.6f, Math.min(0.95f, hsv[1]));
            return new int[][]{
                    {hsv(h + 6, s * 0.45f, 1f), hsv(h, s, 1f), hsv(h - 10, s, 0.85f)},
                    {hsv(h, s, 0.62f), hsv(h, s, 0.72f), hsv(h - 6, s, 0.45f)}};
        }

        private static int hsv(float h, float s, float v) {
            return Color.HSVToColor(new float[]{(h + 360f) % 360f, s, v});
        }
    }
}
