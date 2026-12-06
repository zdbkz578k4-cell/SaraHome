package com.example.duohome;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * The TV home screen: brand, date and quick buttons on top; the Quran card, matches and prayer/news cards; one row
 * of apps (the rest behind «كل التطبيقات»). Remote first: every control is reached with the D-pad in a fixed order
 * that follows the right-to-left layout (LEFT moves to what is visually on the left), OK opens, holding OK or MENU
 * gives the options, BACK returns to the first app and never leaves the launcher; the media keys drive the Quran.
 */
final class TvHome {
    static final String PREF_CITY_CHOSEN = "tv_city_chosen";
    static final String PREF_APP_ORDER = "tv_app_order";
    static final String PREF_PRAYER_BANNER = "tv_prayer_banner";
    static final String AUTO = "auto";
    static final String ON = "on";
    static final String OFF = "off";
    static final int DEFAULT_COLUMNS = 8;

    private int columns() {
        if (Edition.TV_LOOK || (StageB.ON && Edition.IS_TV)) {
            // TV: the apps row is on the home screen again; its width is the settings' «عدد أعمدة التطبيقات».
            // 4.13.0-tv (design B): seven banners in the glass dock by default, «كل التطبيقات» the last.
            return Math.max(5, Math.min(7, home.prefs.getInt(TvBackdrops.PREF_TV_COLUMNS, 7)));
        }
        return DEFAULT_COLUMNS;
    }

    /** Repeat throttle while holding Left/Right on a horizontal row. */
    private static final long SIDE_REPEAT_MS = 120L;


    final HomeActivity home;
    final FrameLayout view;
    final ScrollView scroll;
    final LinearLayout column;
    final HorizontalScrollView matchesScroll;
    final float scale;
    final int padX;
    final int padY;
    final int contentWidth;

    final TvBackdrops.Metrics M;
    TvBackdrops.Theme theme;

    final LinearLayout topBar;
    final LinearLayout heroRow;

    LinearLayout prayerBanner;
    final TextView prayerBannerText;
    final LinearLayout moveBanner;
    final TextView moveBannerText;
    final FrameLayout appsTray;
    /** The height of the home in design units, without the dock row it had before 4.6.3-car (540 with it). */
    static final float LAYOUT_HEIGHT = Edition.TV_LOOK ? 520f : 392f;
    /** TV overscan-safe margins (dp): about 5% of a 960dp-wide screen across, 27dp down (Android TV guidelines). */
    static final float TV_SAFE_X = 48f;
    static final float TV_SAFE_Y = 27f;
    /**
     * The height of the three cards in design units. 4.8.1-tv: the TV has no dock row any more (the apps are behind
     * «التطبيقات» in the top bar, as in the car since 4.6.3), so the cards take the room the row had: no clipped buttons.
     */
    static final float HERO_HEIGHT = Edition.TV_LOOK ? 430f : 326f; // 4.9.0: 4.7's 326 (no dock in 4.7 either)
    /**
     * 4.12.1-tv: the dock row of apps is back (owner's request), on transparent liquid glass ({@link SaraLiquidGlass}).
     * The home's height counts it ({@link #DOCK_BUDGET}), so it no longer clips the cards as it did in 4.8.0.
     */
    static final boolean DOCK_ROW = true;
    /** The dock's height in design units: tiles with their names, the glass padding and the gap above. */
    static final float DOCK_BUDGET = 118f;
    /** 4.12.1-tv: no news on the home (owner's request); the prayer card shows the five prayers only. */
    static final boolean NEWS_ON = false;
    final GridLayout grid;
    final LinearLayout matchesRow;
    final TextView matchesEmpty;
    private String lastAlertedPrayerKey;

    final QuranTvPlayer quran;

    private int lastColumns = -1;
    // Luxury 3-column stage views
    LinearLayout luxuryCenterCol;
    LinearLayout luxuryQuranCard;
    TextView luxuryQuranSub;
    TextView luxuryQuranPlayBtn;
    /** 4.12.0-tv (car 4.8.1): the library tool (reciters / radios / FM stations); a FrameLayout since the car player. */
    View luxuryQuranSwitchBtn;
    /** 4.12.0-tv: the car player's mode pills «سور | إذاعات | FM», on a bar whose gold lens slides to the mode playing. */
    final List<TextView> luxuryModePills = new ArrayList<>();
    GlassTabBar luxuryModeBar;
    /** Elapsed | bar | remaining, while a surah plays or waits. */
    LinearLayout luxuryBarRow;
    TextView luxuryElapsed;
    TextView luxuryRemain;
    /** The tools under the disc: favourite, library, sleep timer, save the surah. */
    final List<FrameLayout> luxuryQuranTools = new ArrayList<>();
    FrameLayout luxuryStarBtn;
    FrameLayout luxurySleepBtn;
    FrameLayout luxurySaveBtn;
    ImageView luxuryLibIcon;
    ImageView luxurySleepIcon;
    TextView luxurySleepBadge;
    CarUi.SaveRing luxurySaveRing;
    /** Surah downloads running from the card: "server|surah" → percent. */
    private final java.util.HashMap<String, Integer> cardDownloads = new java.util.HashMap<>();
    /** The sleep timer: playback stops at this time (0: off), or at the end of the surah playing when armed. */
    private long sleepAt;
    private boolean sleepEndOfSurah;
    private int sleepSurah;
    /** The bar's progress as last drawn, for the glide between two readings of the player. */
    private float barShown = -1f;
    private android.animation.ValueAnimator barGlide;
    final List<FrameLayout> luxuryQuranStepBtns = new ArrayList<>();
    final List<ImageView> luxuryQuranStepIcons = new ArrayList<>();
    final List<Integer> luxuryQuranStepGlyphs = new ArrayList<>();
    TvBackdrops.RosetteDiscView luxuryRosette;
    TvBackdrops.WaveView luxuryWave;
    ImageView luxuryStationLogo;
    /** In the Quran's place of the station logo: the door to the radio stations. */
    ImageView luxuryRadioDoor;
    /** The radio stations' page while it is open, kept in step with the player. */
    RadioPage radioPage;
    /** Whether the card's words are the radio's (they change halfway through the star's turning into the dial). */
    private boolean cardFmTexts;
    TextView luxuryQuranTitle;
    /** ٦ The favourite star in the card's head. */
    TextView luxuryQuranStar;
    /** ٥ Still bars under the disc; the recited part is gold, dragging moves within the surah. */
    CarUi.RecitationBar luxuryQuranBar;
    /** The road wird: what the card suggests when nothing plays (resume, Al-Kahf on Friday, the car khatma). */
    TextView luxuryWirdChip;
    final QuranLibrary library;
    /** The windows' buttons (news page, radio page). */
    final TvButtons buttons;
    /**
     * The same object under the name the car edition's drive screen had: NewsPage still calls
     * {@code tv.drive.dialogButton(...)}. Remove once NewsPage uses {@link #buttons}.
     */
    final TvButtons drive;
    private final Runnable barTick = new Runnable() {
        @Override public void run() {
            updateRecitationBar();
            if (quran.state() == QuranTvPlayer.STATE_PLAYING && quran.mode() == QuranTvPlayer.MODE_SURAH) {
                view.postDelayed(this, 2000);
            }
        }
    };
    TextView luxuryPrayerTitle;
    View luxuryVDiv;
    final List<ImageView> luxuryTopIcons = new ArrayList<>();
    final List<Integer> luxuryTopGlyphIds = new ArrayList<>();
    /** 4.11.4-tv: the word under each top button (the glass tab bar). */
    final List<TextView> luxuryTopWords = new ArrayList<>();
    LinearLayout luxuryPrayerNewsCard;
    LinearLayout luxuryPrayersCol;
    TextView luxuryNewsHead;
    TextView luxuryNewsBody;
    TextView luxuryWeatherFoot;
    /** 4.6.1-car: the news as one headline in full, its source and age, two rings and the dots; the speaker in the head. */
    LinearLayout luxuryNewsBox;
    TextView luxuryNewsChip;
    TextView luxuryNewsAge;
    ImageView luxuryNewsSpeaker;
    FrameLayout luxuryNewsPrev;
    FrameLayout luxuryNewsNext;
    CarUi.WormDots luxuryNewsDots;
    /** The five newest headlines shown in the card, the sources taken in turn. */
    private List<NewsFeed.Item> newsItems = new ArrayList<>();
    private String shownNewsTitle;
    NewsVoice newsVoice;
    /** The Quran was playing when the bulletin began: the card says it carries on after it. */
    private boolean newsPausedQuran;
    /** A small memory of the pictures of the news (sports cards, news page). */
    final android.util.LruCache<String, android.graphics.Bitmap> newsPictures = new android.util.LruCache<>(10);
    TextView luxuryMatchesHead;
    TextView luxuryBrandTitle;
    /** 4.9.0: 4.7's ۞ before «سارة هوم»; red and pulsing while a newer version is published (OK opens it). */
    TextView luxuryUpdateStar;
    private android.animation.ObjectAnimator starPulse;
    TextView luxuryCenterMeta;
    LinearLayout luxuryTopCapsule;
    final List<View> luxuryTopBtns = new ArrayList<>();
    final List<View> luxuryMidRail = new ArrayList<>();

    // Focus tracking for the arrows and OK of a keyboard or the box's mouse remote
    final List<View> matchCards = new ArrayList<>();
    CarUi.WormDots matchesWorm;
    /** The score last shown of each match side, so a goal rolls the figure (٩) and nothing else does. */
    private final java.util.HashMap<String, String> shownScores = new java.util.HashMap<>();
    final List<View> tiles = new ArrayList<>();
    private final List<HomeActivity.AppEntry> tileEntries = new ArrayList<>();
    private String movingAppKey;
    private String movingOrderBackup;
    private int lastFocusedId = View.NO_ID;
    private long lastSideMove;
    private boolean cityPromptScheduled;
    private final Runnable hidePrayerBanner = () -> {
        if (prayerBanner != null && prayerBanner.getVisibility() == View.VISIBLE) {
            prayerBanner.animate().alpha(0f).translationY(-px(24)).setDuration(350L)
                    .withEndAction(() -> prayerBanner.setVisibility(View.GONE)).start();
        }
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int newsIndex;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refreshInfo();
            calm.minute();
            if (stage != null) stage.minute();
            if (smartDockStale()) appsChanged(); // 4.12.1-tv: a new part of the day, or «تابع» expired
            home.refreshDeviceLocation(false); // 4.12.1-tv: the place every ten minutes (throttled in TvLocation)
            home.refreshWeather(false);
            home.refreshMatches(false);
            // The home may stay on the screen for the whole trip: the news comes afresh every quarter hour,
            // and on a day without football the day's sport every half hour (each call is throttled).
            home.refreshNews(false);
            if (sportsShown) home.refreshSports(false);
            long now = System.currentTimeMillis();
            handler.postDelayed(this, 60000L - now % 60000L + 50L);
        }
    };
    /**
     * The news turns by itself every 30 seconds while the car stands (4.6.1-car), with one change of under half a
     * second; while driving it never changes in front of the driver.
     */
    private final Runnable newsTurn = new Runnable() {
        @Override
        public void run() {
            if ((newsVoice == null || !newsVoice.speaking()) && newsItems.size() > 1) {
                newsIndex = (newsIndex + 1) % newsItems.size();
                renderNews(true);
            }
            handler.postDelayed(this, NEWS_TURN_MS);
        }
    };
    static final long NEWS_TURN_MS = 30000L;
    TvHome(HomeActivity home) {
        this.home = home;
        this.quran = new QuranTvPlayer(home, home.prefs);
        this.library = new QuranLibrary(this);
        this.buttons = new TvButtons(this);
        this.drive = buttons;
        this.theme = TvBackdrops.byId(TvBackdrops.resolveThemeId(home.prefs, System.currentTimeMillis()));
        if (!home.prefs.getBoolean("car_tv_cleanup_v4513", false)) {
            // 4.5.13-car removed the TV-only features (HDMI cards, remote button mapper, screensaver): forget their settings.
            home.prefs.edit()
                    .putBoolean("car_tv_cleanup_v4513", true)
                    .remove("tv_pinned_hdmi")
                    .remove("tv_remote_map_1x").remove("tv_remote_map_2x").remove("tv_remote_map_3x")
                    .remove("tv_ambient_minutes").remove("tv_ambient_depth")
                    .remove("tv_mode")
                    .apply();
        }
        if (!home.prefs.getBoolean("car_tv_cleanup_v4514", false)) {
            // 4.5.14-car removed the hidden TV home layout (its two layouts and the five old Quran console styles).
            home.prefs.edit()
                    .putBoolean("car_tv_cleanup_v4514", true)
                    .remove("tv_home_layout").remove("tv_clear_ps_v451")
                    .remove("tv_quran_style")
                    .apply();
        }
        if (!home.prefs.getBoolean("car_six_leagues_v4515", false)) {
            // 4.5.15-car follows six competitions only, all of them on.
            SharedPreferences.Editor edit = home.prefs.edit()
                    .putBoolean("car_six_leagues_v4515", true)
                    .putString(Matches.PREF_LEAGUES, Matches.DEFAULT_LEAGUES)
                    .putLong("matches_time", 0L);
            for (String gone : new String[]{"ger.1", "fra.1", "ned.1", "por.1", "tur.1"}) {
                edit.remove("table_" + gone).remove("table_time_" + gone);
            }
            edit.apply();
        }

        Configuration config = home.getResources().getConfiguration();
        float widthDp = config.screenWidthDp > 0 ? config.screenWidthDp : 960f;
        float heightDp = config.screenHeightDp > 0 ? config.screenHeightDp : 540f;
        // Car (4.6.3-car): no dock row, 392 units of height, drawn about a third larger on the wide screen.
        // TV: the apps row is back (LAYOUT_HEIGHT) and the scale fits inside the overscan-safe margins of a 16:9 screen.
        float safeX = Edition.TV_LOOK ? TV_SAFE_X : 0f;
        float safeY = Edition.TV_LOOK ? TV_SAFE_Y : 0f;
        float layoutHeight = LAYOUT_HEIGHT + (Edition.IS_TV && DOCK_ROW ? DOCK_BUDGET : 0f);
        scale = StageB.ON && Edition.IS_TV
                // 4.13.0-tv (design B): the mockup's 960×540 units across the whole screen, its margins included.
                ? Math.max(0.7f, Math.min(3f, Math.min(widthDp / 960f, heightDp / 540f)))
                : Math.max(0.7f, Math.min(3f, Math.min((widthDp - 2 * safeX) / 960f, (heightDp - 2 * safeY) / layoutHeight)));
        M = new TvBackdrops.Metrics(home, scale);
        // The windows (lists, pages, «التطبيقات») keep the size they had with the dock: the larger home is for glancing,
        // and a window drawn a third larger would no longer fit the car's low screen.
        dialogScale = Math.max(0.7f, Math.min(3f, Math.min(widthDp / 960f, heightDp / 540f)));
        float density = home.getResources().getDisplayMetrics().density;
        padX = StageB.ON && Edition.IS_TV ? Math.round(48f * scale * density)
                : Edition.TV_LOOK ? Math.round(TV_SAFE_X * density) : Math.round(widthDp * 0.024f * density);
        padY = StageB.ON && Edition.IS_TV ? Math.round(22f * scale * density)
                : Edition.TV_LOOK ? Math.round(TV_SAFE_Y * density) : Math.round(heightDp * 0.016f * density);
        contentWidth = Math.round(widthDp * density) - 2 * padX;

        view = new FrameLayout(home);
        view.setClipChildren(false);
        view.setBackground(TvBackdrops.createDrawable(home, theme, false));

        scroll = new ScrollView(home);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        scroll.setClipToPadding(false);
        scroll.setClipChildren(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setFocusable(false);

        column = new LinearLayout(home);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);
        column.setPaddingRelative(padX, padY, padX, padY);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        scroll.addView(column, new FrameLayout.LayoutParams(-1, -2));
        view.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        // ---------------------------------------------------------------- Zone 1: Clean Minimal Header Bar
        LinearLayout top = new LinearLayout(home);
        this.topBar = top;
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setClipChildren(false);

        column.addView(top, new LinearLayout.LayoutParams(-1, -2));

        // ---------------------------------------------------------------- Zone 2: the three cards (filled by applyLayoutMode)
        LinearLayout heroRow = new LinearLayout(home);
        this.heroRow = heroRow;
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setClipChildren(false);
        heroRow.setClipToPadding(false);
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(-1, M.px(108));
        heroLp.topMargin = M.px(8);

        column.addView(heroRow, heroLp);

        // ---------------------------------------------------------------- Zone 3: Redesigned Matches Row

        matchesScroll = new HorizontalScrollView(home);
        matchesScroll.setHorizontalScrollBarEnabled(false);
        matchesScroll.setClipToPadding(false);
        matchesScroll.setClipChildren(false);
        matchesScroll.setFocusable(false);
        matchesRow = new LinearLayout(home);
        matchesRow.setOrientation(LinearLayout.HORIZONTAL);
        matchesRow.setGravity(Gravity.CENTER_VERTICAL);
        matchesRow.setClipChildren(false);
        matchesRow.setClipToPadding(false);
        matchesRow.setPadding(px(4), px(6), px(4), px(6));
        matchesScroll.addView(matchesRow, new FrameLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams mScrollParams = new LinearLayout.LayoutParams(-1, -2);
        mScrollParams.topMargin = px(2);
        column.addView(matchesScroll, mScrollParams);

        matchesEmpty = text(Lang.t("جارٍ تحديث جدول المباريات..."), 13, theme.textSecondary, 500);
        matchesEmpty.setPadding(px(6), px(4), px(6), px(4));
        column.addView(matchesEmpty, new LinearLayout.LayoutParams(-1, -2));


        // Move mode by touch: tap the place the app should go to, then save or cancel here. (The arrows and OK of a
        // keyboard or the box's mouse remote still work too.)
        moveBanner = new LinearLayout(home);
        moveBanner.setOrientation(LinearLayout.HORIZONTAL);
        moveBanner.setGravity(Gravity.CENTER_VERTICAL);
        moveBanner.setPadding(M.px(16), M.px(3), M.px(5), M.px(3));
        moveBanner.setBackground(M.surface(0xF0FFD27A, 0xFFFFFFFF, TvBackdrops.Metrics.R_PILL));
        moveBanner.setVisibility(View.GONE);
        moveBannerText = text("", 12.5f, 0xFF14120A, 700);
        moveBannerText.setSingleLine(true);
        moveBannerText.setEllipsize(TextUtils.TruncateAt.END);
        moveBanner.addView(moveBannerText, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView moveSave = text(Lang.t("حفظ الترتيب"), 12.5f, 0xFFFFE6A8, 700);
        moveSave.setGravity(Gravity.CENTER);
        moveSave.setPadding(M.px(16), M.px(3), M.px(16), M.px(3));
        moveSave.setBackground(M.surface(0xFF14120A, 0xFF14120A, TvBackdrops.Metrics.R_PILL));
        moveSave.setClickable(true);
        moveSave.setOnClickListener(v -> finishMoveMode(true));
        moveBanner.addView(moveSave, new LinearLayout.LayoutParams(-2, -2));
        TextView moveCancel = text(Lang.t("إلغاء"), 12.5f, 0xFF14120A, 700);
        moveCancel.setGravity(Gravity.CENTER);
        moveCancel.setPadding(M.px(16), M.px(3), M.px(16), M.px(3));
        moveCancel.setBackground(M.surface(0x00000000, 0xFF14120A, TvBackdrops.Metrics.R_PILL));
        moveCancel.setClickable(true);
        moveCancel.setOnClickListener(v -> finishMoveMode(false));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(-2, -2);
        mcLp.setMarginStart(M.px(8));
        moveBanner.addView(moveCancel, mcLp);
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(-1, -2);
        mbLp.topMargin = M.px(6);
        column.addView(moveBanner, mbLp);

        appsTray = new FrameLayout(home);
        appsTray.setClipChildren(false);
        appsTray.setClipToPadding(false);
        appsTray.setElevation(M.px(8));
        appsTray.setPadding(M.px(14), M.px(10), M.px(14), M.px(8));

        grid = new GridLayout(home);
        grid.setColumnCount(columns());
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        grid.setUseDefaultMargins(false);
        appsTray.addView(grid, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams trayParams = new LinearLayout.LayoutParams(-1, -2);
        trayParams.topMargin = M.px(StageB.ON && Edition.IS_TV ? 22 : 12);
        column.addView(appsTray, trayParams);
        // The glass draws the wallpaper that is under it: draw again when the dock moves.
        scroll.getViewTreeObserver().addOnScrollChangedListener(appsTray::invalidate);
        appsTray.addOnLayoutChangeListener((tv, l, t, r, b, ol, ot, or, ob) -> {
            if (t != ot || l != ol) tv.invalidate();
        });
        // 4.6.3-car hid the dock row (its apps behind «التطبيقات» in the top bar). On TV the row is the heart of a
        // launcher and the D-pad's home position, so it is shown again.
        appsTray.setVisibility(Edition.IS_TV && DOCK_ROW ? View.VISIBLE : View.GONE);

        // 4.12.1-tv: the widgets row («حديث اليوم» · «البودكاست») is removed.


        // Gentle Floating Prayer-Time Alert Banner (non-focusable, slides down for 12s)
        prayerBanner = new LinearLayout(home);
        prayerBanner.setOrientation(LinearLayout.HORIZONTAL);
        prayerBanner.setGravity(Gravity.CENTER);
        prayerBanner.setPadding(M.px(22), M.px(10), M.px(22), M.px(10));
        prayerBanner.setFocusable(false);
        prayerBanner.setClickable(false);
        prayerBanner.setElevation(M.px(18));
        prayerBanner.setVisibility(View.GONE);
        GradientDrawable pbBg = new GradientDrawable();
        pbBg.setColor(0xF20D1424);
        pbBg.setCornerRadius(M.px(22));
        pbBg.setStroke(Math.max(2, M.px(2)), 0xFFFFD27A);
        prayerBanner.setBackground(pbBg);
        prayerBannerText = text("", 15f, 0xFFFFF3C4, 700);
        prayerBannerText.setSingleLine(true);
        prayerBanner.addView(prayerBannerText, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams pbLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pbLp.topMargin = M.px(14);
        view.addView(prayerBanner, pbLp);

        quran.setListener(() -> {
            updateLuxuryQuranCard();
            if (stage != null) stage.player();
            wireFocus();
        });

        applyLayoutMode();
        applyBackdropTheme();
        // 4.6.1-car: the Arabic voice for «اسمع الأخبار»; the speaker shows only once the box says it has one.
        newsVoice = new NewsVoice(home, this::styleNewsSpeaker);
        if (!home.prefs.getBoolean("car_news_v461", false)) {
            // The old keys kept only the headlines; the news is now kept with its time, summary and picture.
            SharedPreferences.Editor ed = home.prefs.edit().putBoolean("car_news_v461", true).remove("news_time");
            for (NewsSources.Source src : NewsSources.ALL) {
                for (int i = 0; i < 5; i++) ed.remove("news_" + src.id + "_" + i + "_title");
            }
            ed.apply();
        }
        // refreshInfo() and refreshMatches() run in resume(), which always follows onCreate().
        wireFocus();
    }

    /** Lays out the car home: brand, date and buttons on top, then the Quran, matches and prayer/news cards. */
    private void applyLayoutMode() {
        topBar.removeAllViews();
        heroRow.removeAllViews();
        detach(matchesScroll);

        buildLuxuryViewsIfNeeded();
        if (StageB.ON && Edition.IS_TV) {
            // 4.13.0-tv: design B — the brand, three words and the clock; the hero and its chips; the glass dock.
            detach(matchesEmpty);
            if (stage == null) stage = new StageB(this);
            stage.layout(topBar, heroRow);
            styleLuxuryCards();
            return;
        }
        // 1. Balanced 3-Zone Editorial Top Bar (Brand right · Serene Date/Clock center · Unified Frosted Capsule left)
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        detach(luxuryUpdateStar);
        LinearLayout.LayoutParams starLp = new LinearLayout.LayoutParams(-2, -2);
        starLp.setMarginEnd(px(9)); // the two spaces of 4.7's «۞  سارة هوم»
        topBar.addView(luxuryUpdateStar, starLp);
        detach(luxuryBrandTitle);
        topBar.addView(luxuryBrandTitle, new LinearLayout.LayoutParams(-2, -2));

        detach(luxuryCenterMeta);
        luxuryCenterMeta.setGravity(Gravity.CENTER);
        topBar.addView(luxuryCenterMeta, new LinearLayout.LayoutParams(0, -2, 1f));

        detach(luxuryTopCapsule);
        luxuryTopCapsule.removeAllViews();
        for (int i = 0; i < luxuryTopBtns.size(); i++) {
            View b = luxuryTopBtns.get(i);
            detach(b);
            // 4.8.1-tv: room for the word under each icon.
            LinearLayout.LayoutParams bLp = Edition.TV_LOOK
                    ? new LinearLayout.LayoutParams(-2, px(52)) : new LinearLayout.LayoutParams(-2, px(50));
            if (i > 0) bLp.setMarginStart(px(Edition.TV_LOOK ? 8 : 2));
            luxuryTopCapsule.addView(b, bLp);
        }
        topBar.addView(luxuryTopCapsule, new LinearLayout.LayoutParams(-2, -2));

        // 2. Balanced 1694x596 3-Column Car Stage: 28% Quran (right) : 44% Matches (center) : 28% Prayer/News/Weather (left)
        LinearLayout.LayoutParams hLp = (LinearLayout.LayoutParams) heroRow.getLayoutParams();
        if (hLp != null) {
            hLp.height = M.px(HERO_HEIGHT);
            hLp.topMargin = M.px(8);
            heroRow.setLayoutParams(hLp);
        }
        heroRow.setGravity(Gravity.CENTER_VERTICAL);

        detach(luxuryQuranCard);
        heroRow.addView(luxuryQuranCard, new LinearLayout.LayoutParams(0, -1, 0.28f));

        detach(luxuryCenterCol);
        luxuryCenterCol.removeAllViews();
        luxuryCenterCol.setPadding(px(10), px(10), px(10), px(10));
        luxuryCenterCol.setClipChildren(true);
        luxuryCenterCol.setClipToPadding(true);
        detach(luxuryMatchesHead);
        // ١٠ The pages of the match row: dots at the end of the heading, the gold one stretching while swiping.
        FrameLayout matchesHeadRow = new FrameLayout(home);
        matchesHeadRow.addView(luxuryMatchesHead, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        if (matchesWorm == null) {
            matchesWorm = new CarUi.WormDots(home);
            matchesScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> updateMatchesWorm());
        }
        detach(matchesWorm);
        if (!Edition.TV_LOOK) {
            matchesHeadRow.addView(matchesWorm, new FrameLayout.LayoutParams(px(64), px(10), Gravity.END | Gravity.CENTER_VERTICAL));
        }
        luxuryCenterCol.addView(matchesHeadRow, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        msLp.topMargin = M.px(6);
        matchesScroll.setClipChildren(true);
        matchesScroll.setClipToPadding(true);
        matchesRow.setClipChildren(false);
        matchesRow.setClipToPadding(false);
        matchesRow.setPadding(px(2), px(2), px(2), px(2));
        luxuryCenterCol.addView(matchesScroll, msLp);
        if (Edition.TV_LOOK) {
            // 4.8.1-tv: the pages' dots under the card, the same place as the news' (owner's photo: two places).
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(px(72), px(10));
            wLp.gravity = Gravity.CENTER_HORIZONTAL;
            wLp.topMargin = px(8);
            luxuryCenterCol.addView(matchesWorm, wLp);
        }
        detach(matchesEmpty);
        matchesEmpty.setGravity(Gravity.CENTER);
        matchesEmpty.setPadding(px(18), px(20), px(18), px(20));
        LinearLayout.LayoutParams meLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        meLp.topMargin = M.px(6);
        luxuryCenterCol.addView(matchesEmpty, meLp);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -1, 0.44f);
        cLp.setMarginStart(M.px(14));
        cLp.setMarginEnd(M.px(14));
        heroRow.addView(luxuryCenterCol, cLp);

        detach(luxuryPrayerNewsCard);
        heroRow.addView(luxuryPrayerNewsCard, new LinearLayout.LayoutParams(0, -1, 0.28f));

        styleLuxuryCards();
    }

    // ---------------------------------------------------------------- Keys: the TV remote (D-pad, OK, BACK, MENU, media keys)

    /** 4.12.1-tv «وضع الهدوء». */
    final CalmMode calm = new CalmMode(this);

    /** 4.13.0-tv: design B's stage (the hero, its chips and the top bar's words); null in the old layout. */
    StageB stage;

    boolean isMovingApp() {
        return movingAppKey != null;
    }

    boolean dispatchKeyEvent(KeyEvent e) {
        // 4.12.1-tv: every key resets the calm screen's wait; while it shows, the first key only closes it.
        if (calm.key(e)) return true;
        int code = e.getKeyCode();
        int action = e.getAction();
        int repeat = e.getRepeatCount();

        // 1. App Move / Reorder Mode owns D-pad + OK + Back until committed or cancelled
        if (movingAppKey != null) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                        || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    moveActiveApp(code);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                    finishMoveMode(true);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BACK) {
                    finishMoveMode(false);
                    return true;
                }
            }
            return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                    || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_BACK;
        }

        // 1b. The play button's radial (hold OK / MENU on play) owns the arrows and BACK while it is open.
        if (library.radialKey(e)) {
            return true;
        }

        // 2. The remote's media keys control the Quran / radio directly (behind other apps the MediaSession does).
        if (action == KeyEvent.ACTION_DOWN && repeat == 0) {
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_HEADSETHOOK) {
                quran.togglePlayPause();
                return true;
            }
            if (code == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                quran.pause();
                return true;
            }
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY) {
                if (quran.isPaused()) quran.resume(); else if (!quran.isPlayingOrBuffering()) quran.playCurrent();
                return true;
            }
            if (code == KeyEvent.KEYCODE_MEDIA_STOP) {
                quran.stop();
                return true;
            }
            if (code == KeyEvent.KEYCODE_MEDIA_NEXT || code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                stepQuran(code == KeyEvent.KEYCODE_MEDIA_NEXT);
                return true;
            }
        }

        // 3. Fast-forward / rewind: half a minute within a surah (the remote's equivalent of dragging the bar).
        if (action == KeyEvent.ACTION_DOWN && (code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == KeyEvent.KEYCODE_MEDIA_REWIND)) {
            quran.seekBy(code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ? 30000 : -30000);
            updateRecitationBar();
            return true;
        }

        // 4.9.1-tv: the remote's «source» button, when the TV passes it to the home, opens «مصادر التلفاز».
        if (code == KeyEvent.KEYCODE_TV_INPUT) {
            if (action == KeyEvent.ACTION_UP) openSourcesDialog();
            return true;
        }

        // 4. MENU (or holding OK, which Android turns into a long click): the options of what is focused — an app's
        // options on an app tile, a folder's on a folder; elsewhere the quick menu.
        if (code == KeyEvent.KEYCODE_MENU) {
            if (action == KeyEvent.ACTION_UP) {
                View focused = view.findFocus();
                Object tag = focused == null ? null : focused.getTag();
                HomeActivity.AppEntry entry = tag instanceof String && ((String) tag).startsWith("app:")
                        ? entryForKey(((String) tag).substring(4)) : null;
                if (entry != null) {
                    options(entry);
                } else if (focused != null && focused.isLongClickable() && isManagedFocusable(focused)) {
                    focused.performLongClick();
                } else {
                    openQuickMenu();
                }
            }
            return true;
        }

        // 5. Focus Recovery: if focus was ever lost, any D-pad or OK key restores it immediately
        if (action == KeyEvent.ACTION_DOWN && isDpadOrOk(code)) {
            View focused = view.findFocus();
            if (focused == null || !isManagedFocusable(focused)) {
                restoreFocus();
                return true;
            }
        }

        // 6. Fixed 4-way arrow moves between the cards (Android's own focus search jumps unpredictably here)
        if ((code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (repeat > 0 && e.getEventTime() - lastSideMove < SIDE_REPEAT_MS) {
                    return true;
                }
                handleLuxuryDpad(code);
                lastSideMove = e.getEventTime();
            }
            return true;
        }

        return false;
    }

    private static boolean isDpadOrOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
    }

    private boolean isManagedFocusable(View v) {
        return (stage != null && stage.owns(v))
                || luxuryTopBtns.contains(v) || luxuryMidRail.contains(v) || v == luxuryPrayerNewsCard
                || (v != null && v == luxuryUpdateStar)
                || matchCards.contains(v) || tiles.contains(v) || cardControls.contains(v);
    }

    /** The small controls inside the cards (Quran prev/next, star, radio door, wird chip; news speaker and arrows). */
    final List<View> cardControls = new ArrayList<>();

    private HomeActivity.AppEntry entryForKey(String key) {
        for (HomeActivity.AppEntry e : tileEntries) {
            if (e.key.equals(key)) return e;
        }
        return null;
    }

    private boolean isRtl() {
        return column.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                || home.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    void wireFocus() {
        wireLuxuryFocus();
    }

    private void scrollMatchIntoView(View card) {
        matchesScroll.post(() -> {
            int center = card.getLeft() + card.getWidth() / 2;
            int targetX = Math.max(0, center - matchesScroll.getWidth() / 2);
            matchesScroll.smoothScrollTo(targetX, 0);
        });
    }

    /**
     * The apps row sits at the bottom of the screen: a focused tile is scrolled into view (with the overscan margin
     * under it) when a small or zoomed TV makes the home a little taller than the screen; otherwise nothing moves.
     */
    private void scrollTileIntoView(View tile) {
        scroll.post(() -> {
            android.graphics.Rect r = new android.graphics.Rect();
            tile.getDrawingRect(r);
            try {
                scroll.offsetDescendantRectToMyCoords(tile, r);
            } catch (IllegalArgumentException notInside) {
                return;
            }
            int bottom = r.bottom + padY;
            int target = Math.max(0, bottom - scroll.getHeight());
            scroll.smoothScrollTo(0, target);
        });
    }

    interface IntPick {
        void pick(int index);
    }

    void showTvListDialog(String dialogTitle, String[] items, int checkedIndex,
                                  String cancelLabel, final Runnable onCancel, final IntPick onPick) {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(dpx(22), dpx(20), dpx(22), dpx(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF5101829);
        panelBg.setCornerRadius(dpx(22));
        panelBg.setStroke(Math.max(2, dpx(1.5f)), 0x55FFD27A);
        root.setBackground(panelBg);

        TextView hdr = dtext(dialogTitle, 17, 0xFFFFD27A, 700);
        hdr.setTextDirection(Lang.textDir());
        hdr.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        hdr.setPadding(dpx(8), 0, dpx(8), dpx(12));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        View sep = new View(home);
        sep.setBackgroundColor(0x28FFD27A);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(-1, Math.max(1, dpx(1)));
        sepLp.bottomMargin = dpx(10);
        root.addView(sep, sepLp);

        final ScrollView listScroll = new ScrollView(home);
        listScroll.setVerticalScrollBarEnabled(true);
        listScroll.setClipChildren(false);
        listScroll.setClipToPadding(false);
        LinearLayout listBox = new LinearLayout(home);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setLayoutDirection(Lang.dir());
        listBox.setPadding(dpx(4), dpx(4), dpx(4), dpx(4));
        listBox.setClipChildren(false);
        listScroll.addView(listBox, new FrameLayout.LayoutParams(-1, -2));

        final AlertDialog dialog = new AlertDialog.Builder(home).setView(root).create();
        final View[] initialFocus = new View[1];

        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final boolean isChecked = (checkedIndex >= 0 && i == checkedIndex);
            String rowText = isChecked ? "✓  " + items[i] : items[i];
            final TextView itemView = dtext(rowText, 14.5f, isChecked ? 0xFFFFD27A : 0xFFF5F7FF, isChecked ? 700 : 500);
            itemView.setLayoutDirection(Lang.dir());
            itemView.setTextDirection(Lang.textDir());
            itemView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            itemView.setPadding(dpx(16), dpx(12), dpx(16), dpx(12));
            itemView.setFocusable(true);
            itemView.setClickable(true);

            final GradientDrawable idleBg = new GradientDrawable();
            idleBg.setColor(isChecked ? 0x1EFFD27A : 0x10FFFFFF);
            idleBg.setCornerRadius(dpx(14));
            idleBg.setStroke(Math.max(1, dpx(1)), isChecked ? 0x44FFD27A : 0x14FFFFFF);

            final GradientDrawable focusedBg = new GradientDrawable();
            focusedBg.setColor(0x3DFFD27A);
            focusedBg.setCornerRadius(dpx(14));
            focusedBg.setStroke(Math.max(2, dpx(2.5f)), 0xFFFFD27A);

            itemView.setBackground(idleBg);
            itemView.setOnFocusChangeListener((v, focused) -> {
                v.setBackground(focused ? focusedBg : idleBg);
                itemView.setTextColor(focused ? 0xFFFFF0C2 : (isChecked ? 0xFFFFD27A : 0xFFF5F7FF));
                float grow = Edition.TV_LOOK ? 1.03f : 1.015f; // 4.9.0: 4.7's
                v.setScaleX(focused ? grow : 1f);
                v.setScaleY(focused ? grow : 1f);
                if (focused) {
                    listScroll.post(() -> {
                        int topY = v.getTop();
                        int botY = v.getBottom();
                        int h = listScroll.getHeight();
                        if (h <= 0) return;
                        int curY = listScroll.getScrollY();
                        if (topY - dpx(12) < curY) {
                            listScroll.smoothScrollTo(0, Math.max(0, topY - dpx(12)));
                        } else if (botY + dpx(12) > curY + h) {
                            listScroll.smoothScrollTo(0, Math.max(0, botY + dpx(12) - h));
                        }
                    });
                }
            });
            itemView.setOnClickListener(v -> {
                dialog.dismiss();
                if (onPick != null) onPick.pick(idx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dpx(7);
            listBox.addView(itemView, lp);
            if (isChecked || (checkedIndex < 0 && i == 0)) {
                initialFocus[0] = itemView;
            }
        }

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, items.length > 7 ? dpx(310) : -2);
        root.addView(listScroll, scrollLp);

        if (cancelLabel != null) {
            final TextView cancelBtn = dtext(cancelLabel, 13.5f, 0xFFB0BDD6, 600);
            cancelBtn.setGravity(Gravity.CENTER);
            cancelBtn.setPadding(dpx(22), dpx(9), dpx(22), dpx(9));
            cancelBtn.setFocusable(true);
            cancelBtn.setClickable(true);
            final GradientDrawable cIdle = new GradientDrawable();
            cIdle.setColor(0x14FFFFFF);
            cIdle.setCornerRadius(dpx(12));
            final GradientDrawable cFoc = new GradientDrawable();
            cFoc.setColor(0x3DFFD27A);
            cFoc.setCornerRadius(dpx(12));
            cFoc.setStroke(Math.max(2, dpx(2)), 0xFFFFD27A);
            cancelBtn.setBackground(cIdle);
            cancelBtn.setOnFocusChangeListener((v, focused) -> {
                v.setBackground(focused ? cFoc : cIdle);
                cancelBtn.setTextColor(focused ? 0xFFFFF0C2 : 0xFFB0BDD6);
            });
            cancelBtn.setOnClickListener(v -> {
                dialog.dismiss();
                if (onCancel != null) onCancel.run();
            });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
            cLp.gravity = Gravity.END;
            cLp.topMargin = dpx(8);
            root.addView(cancelBtn, cLp);
        }

        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dpx(460), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        if (initialFocus[0] != null) {
            final View target = initialFocus[0];
            root.post(() -> target.requestFocus());
        }
    }

    private void stepQuran(boolean next) {
        quran.skip(next);
    }

    private void openQuickMenu() {
        String cityName = Places.hereName(home, home.prefs);
        String[] items = {
                Lang.t("🗂️ التطبيقات الأخيرة"),
                Lang.t("📶 الشبكة"), // 4.13.0-tv: the Wi-Fi button left the top bar (design B)
                Lang.t("تغيير المدينة للطقس والصلاة (") + cityName + ")",
                Lang.t("تغيير خلفية الشاشة (") + theme.arabicName + ")",
                Lang.t("🕌 تجربة تنبيه وقت الصلاة"),
                Lang.t("إعدادات سارة هوم"),
                Lang.t("إعدادات الجهاز"),
                Lang.EN ? "🌐 العربية" : "🌐 English" // 4.10.0-tv
        };
        showTvListDialog(Lang.t("القائمة السريعة"), items, -1, home.getString(R.string.cancel), null, which -> {
            if (which == 0) {
                openRecentAppsDialog();
            } else if (which == 1) {
                launchSystemIntent(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SETTINGS);
            } else if (which == 2) {
                openCityPicker(false);
            } else if (which == 3) {
                openBackdropPicker();
            } else if (which == 4) {
                long[] next = Prayers.next(home.prefs, System.currentTimeMillis());
                int idx = (int) Math.max(0, Math.min(Prayers.NAMES.length - 1, next[0]));
                showPrayerBanner(home.getString(Prayers.NAMES[idx]), cityName);
            } else if (which == 5) {
                home.startActivity(new Intent(home, SettingsActivity.class));
            } else if (which == 6) {
                launchSystemIntent(Settings.ACTION_SETTINGS, Settings.ACTION_SETTINGS);
            } else if (which == 7) {
                Lang.set(home, !Lang.EN);
                Lang.restart(home);
            }
        });
    }

    // ---------------------------------------------------------------- Interactive City Picker (Prayer Times + Weather)

    /** TV edition: prayer times and weather come from a chosen city (a TV has no GPS of its own). */
    void openCityPicker(boolean firstPrompt) {
        PrayerTimes.City[] cities = PrayerTimes.CITIES;
        String[] names = new String[cities.length];
        String currentId = home.prefs.getString("prayer_city", "riyadh");
        int checked = -1;
        for (int i = 0; i < cities.length; i++) {
            names[i] = cities[i].name;
            if (cities[i].id.equals(currentId)) {
                checked = i;
            }
        }
        showTvListDialog(
                firstPrompt ? Lang.t("أين أنت؟ اختر مدينتك لمواقيت الصلاة والطقس") : Lang.t("مدينة مواقيت الصلاة والطقس"),
                names, checked,
                firstPrompt ? Lang.t("لاحقاً") : home.getString(R.string.cancel),
                firstPrompt ? () -> home.prefs.edit().putBoolean(PREF_CITY_CHOSEN, true).apply() : null,
                which -> applySelectedCity(cities[which]));
    }

    private void applySelectedCity(PrayerTimes.City city) {
        home.prefs.edit()
                .putString("prayer_city", city.id)
                .putBoolean(Places.PREF_PRAYER_GPS, false)
                .putBoolean(Places.PREF_WEATHER_GPS, false)
                .putString("loc_name", city.name)
                .putFloat("loc_lat", (float) city.lat)
                .putFloat("loc_lng", (float) city.lng)
                .putString("loc_country", "SA")
                .putBoolean(PREF_CITY_CHOSEN, true)
                .remove("wx_time")
                .remove("wx_lat")
                .remove("wx_lng")
                .apply();
        refreshInfo();
        home.refreshWeather(true);
        Toast.makeText(home, Lang.t("تم ضبط مواقيت الصلاة والطقس على: ") + city.name, Toast.LENGTH_SHORT).show();
    }

    // ---------------------------------------------------------------- Adaptive Backdrop & Contrast Engine

    private void openBackdropPicker() {
        String[] names = new String[TvBackdrops.THEMES.length];
        int checked = 0;
        for (int i = 0; i < TvBackdrops.THEMES.length; i++) {
            TvBackdrops.Theme t = TvBackdrops.THEMES[i];
            if (t.id.equals(theme.id)) checked = i;
            names[i] = t.arabicName;
        }
        showTvListDialog(Lang.t("اختر خلفية الشاشة (تكيّف تلقائي للنصوص)"), names, checked,
                home.getString(R.string.cancel), null, which -> {
                    theme = TvBackdrops.THEMES[which];
                    // 4.10.1-tv: any background, chosen once, shows now and stays (manual mode).
                    TvBackdrops.pick(home.prefs, theme);
                    applyBackdropTheme();
                    refreshInfo();
                    refreshMatches();
                    appsChanged();
                    Toast.makeText(home, Lang.t("الخلفية: ") + theme.arabicName, Toast.LENGTH_SHORT).show();
                });
    }

    private void applyBackdropTheme() {
        view.setBackground(TvBackdrops.createDrawable(home, theme, false));

        // 4.12.1-tv: transparent liquid glass (the wallpaper under the dock, blurred and bent at the rim).
        // 4.13.0-tv: the stage measures the new wallpaper first; the dock's glass and names follow what is under it.
        if (stage != null) stage.theme();
        appsTray.setBackground(stage != null
                ? SaraLiquidGlass.dock(home, theme, appsTray, view, M.px(24), stage.dockLight())
                : SaraLiquidGlass.dock(home, theme, appsTray, view, M.px(26)));
        matchesEmpty.setTextColor(theme.textSecondary);

        updateLuxuryQuranCard();
        styleLuxuryCards();
    }

    // ---------------------------------------------------------------- Quran Player UI, Living Wave, Favorites & Timer

    static void detach(View v) {
        if (v != null && v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    // ---------------------------------------------------------------- Top Action Capsule

    GradientDrawable glassBox(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (stroke != Color.TRANSPARENT) {
            d.setStroke(M.hairline(), stroke);
        }
        return d;
    }

    private void launchSystemIntent(String primaryAction, String fallbackAction) {
        try {
            home.startActivity(new Intent(primaryAction));
        } catch (Exception e) {
            try {
                home.startActivity(new Intent(fallbackAction));
            } catch (Exception ignored) {
            }
        }
    }

    int px(float dp) {
        return Math.round(dp * scale * home.getResources().getDisplayMetrics().density);
    }

    /** Sizes inside the home's windows (4.6.3-car): as before the dock row was taken away. */
    float dialogScale;

    int dpx(float dp) {
        return Math.round(dp * dialogScale * home.getResources().getDisplayMetrics().density);
    }

    TextView dtext(String value, float sizeDp, int color, int weight) {
        TextView view = home.label(value, 14, color, weight);
        // 4.8.1-tv: nothing smaller than 12 design units, read from a sofa (owner's photo: «قبل ١١ دقيقة» was too small).
        if (Edition.TV_LOOK) sizeDp = Math.max(sizeDp, 12f);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, Fonts.size(sizeDp) * dialogScale * home.getResources().getDisplayMetrics().scaledDensity);
        return view;
    }

    TextView text(String value, float sizeDp, int color, int weight) {
        TextView view = home.label(value, 14, color, weight);
        // 4.8.1-tv: nothing smaller than 12 design units, read from a sofa (owner's photo: «قبل ١١ دقيقة» was too small).
        if (Edition.TV_LOOK) sizeDp = Math.max(sizeDp, 12f);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, Fonts.size(sizeDp) * scale * home.getResources().getDisplayMetrics().scaledDensity);
        return view;
    }

    int tileWidth() {
        int gap = M.px(StageB.ON && Edition.IS_TV ? 11 : 14); // 4.13.0-tv: design B's dock gap
        int innerWidth = contentWidth - M.px(28);
        return (innerWidth - gap * (columns() - 1)) / columns();
    }

    int tileHeight() {
        // Exact TV 16:9 tile proportions across full-width dock
        return Math.min(tileWidth() * 9 / 16, M.px(106));
    }

    // ---------------------------------------------------------------- Live & Upcoming Matches Row

    void refreshMatches() {
        View focused = view.findFocus();
        Object focusedTag = focused == null ? null : focused.getTag();
        matchesRow.removeAllViews();
        matchCards.clear();

        long now = System.currentTimeMillis();
        List<Matches.Match> cached = Matches.cached(home.prefs);
        List<Matches.Match> shown = Matches.upcoming(home.prefs, cached, now, 10);
        if (stage != null) {
            // 4.13.0-tv: the hero's pages; the old cards are not built.
            sportsShown = false;
            stage.matches(shown);
            wireFocus();
            return;
        }

        sportsShown = false;
        if (shown.isEmpty() && home.prefs.getLong("matches_time", 0L) != 0L) {
            // 4.6.1-car «الرياضة اليوم»: no football today, so the day's other sport and the sports news.
            home.refreshSports(false);
            int centerW = Math.round((contentWidth - M.px(28)) * 0.44f) - px(26);
            if (buildSportsDay(Math.max(M.px(176), (centerW - px(10)) / 2), M.px(262),
                    TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL)) {
                sportsShown = true;
                matchesEmpty.setVisibility(View.GONE);
                matchesScroll.setVisibility(View.VISIBLE);
                wireFocus();
                return;
            }
        }
        if (shown.isEmpty()) {
            if (luxuryMatchesHead != null) luxuryMatchesHead.setText(Lang.t("المباريات"));
            matchesScroll.setVisibility(View.GONE);
            matchesEmpty.setVisibility(View.VISIBLE);
            matchesEmpty.setText(cached.isEmpty() ? Lang.t("جارٍ تحميل المباريات والشعارات...") : Lang.t("لا توجد مباريات اليوم\nتظهر المباريات القادمة بعد ١٢:٠٠ ص"));
            int eFill = theme.light ? 0xD8FFFDF8 : theme.glassBgStrong;
            int eRim = theme.light ? 0xE6FFFFFF : theme.glassBorder;
            matchesEmpty.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, eFill, eRim, px(22)));
            wireFocus();
            return;
        }

        matchesEmpty.setVisibility(View.GONE);
        matchesScroll.setVisibility(View.VISIBLE);
        int liveCount = 0;
        for (Matches.Match m : shown) {
            if (m.live) liveCount++;
        }
        int centerInnerW = Math.round((contentWidth - M.px(28)) * 0.44f) - px(26);
        // 4.8.1-tv: one match (or event) per page at the full width and the taller height the cards now have; two side
        // by side in two styles read as clipped (owner's photo).
        int cardW = Edition.TV_LOOK ? Math.max(M.px(176), centerInnerW) : Math.max(M.px(176), (centerInnerW - px(10)) / 2);
        int cardH = M.px(Edition.TV_LOOK ? 336 : 262);
        boolean rtlMatches = TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL;
        if (matchesWorm != null) {
            matchesWorm.setColors(theme.gold, theme.light ? 0x33000000 : 0x44FFFFFF);
            int perPage = Edition.TV_LOOK ? 1 : 2;
            matchesWorm.setCount(shown.size() > perPage ? (shown.size() + perPage - 1) / perPage : 0);
            matchesScroll.post(this::updateMatchesWorm);
        }
        if (luxuryMatchesHead != null) {
            if (liveCount > 0) {
                String liveSeg = Lang.t("● مباشر (") + home.localDigits(liveCount) + ")";
                String full = Lang.t("المباريات  ") + liveSeg;
                android.text.SpannableString sp = new android.text.SpannableString(full);
                int start = full.indexOf(liveSeg);
                int liveRed = theme.light ? 0xFFD92B3A : 0xFFFF4D5E;
                if (start >= 0) {
                    sp.setSpan(new android.text.style.ForegroundColorSpan(liveRed), start, start + liveSeg.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                luxuryMatchesHead.setText(sp);
            } else {
                luxuryMatchesHead.setText(Lang.t("المباريات القادمة"));
            }
        }
        if (shown.size() == 1) {
            // A lone match takes the whole column, with both clubs' standing under it.
            matchesRow.addView(buildWideMatchCard(shown.get(0), rtlMatches), new LinearLayout.LayoutParams(centerInnerW, cardH));
            fetchStandingsFor(shown.get(0));
        }
        for (int i = 0; i < shown.size() && shown.size() > 1; i++) {
            View card = buildLuxuryMatchCard(shown.get(i), rtlMatches);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, cardH);
            if (i < shown.size() - 1) {
                lp.setMarginEnd(px(12));
            }
            matchesRow.addView(card, lp);
        }

        wireFocus();

        if (focusedTag instanceof String && ((String) focusedTag).startsWith("match:")) {
            View again = view.findViewWithTag(focusedTag);
            if (again != null) {
                again.requestFocus();
            }
        } else if (liveCount > 0) {
            // 4.9.1-tv: live matches come first and stay in view until they end: unless the remote is in the
            // matches, every refresh brings the row back to its start (the live page).
            final boolean rtl = rtlMatches;
            matchesScroll.post(() -> matchesScroll.scrollTo(rtl ? Math.max(0, matchesRow.getWidth() - matchesScroll.getWidth()) : 0, 0));
            matchesScroll.post(this::updateMatchesWorm);
        }
    }

    // ---------------------------------------------------------------- «الرياضة اليوم» (4.6.1-car)

    /** The centre column shows the day's sport now (no football match today). */
    private boolean sportsShown;

    /** The day's events then the sports news, two cards a page with the dots of the matches. False when there is nothing. */
    private boolean buildSportsDay(int cardW, int cardH, boolean rtl) {
        long now = System.currentTimeMillis();
        ArrayList<View> cards = new ArrayList<>();
        for (SportsDay.Event e : SportsDay.today(home.prefs, now)) {
            View c = "nba".equals(e.kind) ? buildNbaCard(e, rtl, now) : buildEventCard(e, now);
            if (c != null) cards.add(c);
        }
        final List<NewsFeed.Item> sport = NewsFeed.rotation(home.prefs, NewsSources.sport(), 2, 4);
        for (int i = 0; i < sport.size(); i++) {
            cards.add(buildSportNewsCard(sport, i, now));
        }
        if (cards.isEmpty()) return false;
        if (luxuryMatchesHead != null) luxuryMatchesHead.setText(Lang.t("الرياضة اليوم"));
        for (int i = 0; i < cards.size(); i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, cardH);
            if (i < cards.size() - 1) lp.setMarginEnd(px(12));
            matchesRow.addView(cards.get(i), lp);
            matchCards.add(cards.get(i));
        }
        if (matchesWorm != null) {
            matchesWorm.setColors(theme.gold, theme.light ? 0x33000000 : 0x44FFFFFF);
            matchesWorm.setCount(cards.size() > 2 ? (cards.size() + 1) / 2 : 0);
            matchesScroll.post(this::updateMatchesWorm);
        }
        return true;
    }

    private FrameLayout sportShell(String tag) {
        FrameLayout card = new FrameLayout(home);
        card.setId(View.generateViewId());
        card.setTag("sport:" + tag);
        card.setFocusable(true);
        final float radius = px(20);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        card.setClipToOutline(true);
        focusGrow(card, TvBackdrops.Metrics.SCALE_CARD, px(20), false);
        return card;
    }

    private TextView sportPill(String value) {
        TextView pill = text(value, 10.5f, 0xFFFDFBF7, 700);
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(px(10), px(3), px(10), px(3));
        pill.setBackground(glassBox(0x66090E1A, 0x38FFFFFF, px(999)));
        return pill;
    }

    private void sportScrim(FrameLayout card, int height) {
        View s = new View(home);
        s.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x55080C16, 0xCC070B14}));
        card.addView(s, new FrameLayout.LayoutParams(-1, px(height), Gravity.BOTTOM));
    }

    private String clockOf(long time) {
        return home.localDigits(ArabicText.timeFormat(home).format(new Date(time)));
    }

    /** An NBA game drawn as the football cards are: the clubs' colours, white medallions with the crests, VS or the score. */
    private View buildNbaCard(SportsDay.Event e, boolean rtl, long now) {
        FrameLayout card = sportShell(e.id);
        int homeCol = e.homeColor == 0 ? 0xFF1E3A5F : e.homeColor;
        int awayCol = resolveAwayColor(homeCol, e.awayColor == 0 ? 0xFF7A1F2B : e.awayColor);
        card.setBackground(TvBackdrops.createMatchCardBg("clash", homeCol, awayCol, e.live(), false, rtl, px(20), px(2)));
        sportScrim(card, 84);
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(px(10), px(11), px(10), px(11));
        col.addView(sportPill(Lang.t("NBA · كرة السلة")), new LinearLayout.LayoutParams(-2, -2));
        LinearLayout mid = new LinearLayout(home);
        mid.setGravity(Gravity.CENTER);
        mid.addView(nbaMedallion(e.homeId, e.homeAbbr, homeCol), new LinearLayout.LayoutParams(px(58), px(58)));
        LinearLayout box = new LinearLayout(home);
        box.setGravity(Gravity.CENTER);
        box.setPadding(px(8), px(4), px(8), px(4));
        box.setBackground(glassBox(e.live() ? 0xE8101624 : 0xCC0D1220, e.live() ? 0xCCFF4D5E : 0x66FFFFFF, px(10)));
        if (e.live() || e.finished()) {
            TextView hs = text(Edition.TV_LOOK ? e.homeScore : home.localDigits(e.homeScore), Edition.TV_LOOK ? 19f : 15f, Color.WHITE, 700);
            TextView as = text(Edition.TV_LOOK ? e.awayScore : home.localDigits(e.awayScore), Edition.TV_LOOK ? 19f : 15f, Color.WHITE, 700);
            if (Edition.TV_LOOK) { scoreFace(hs); scoreFace(as); }
            box.addView(hs);
            box.addView(text(" - ", 13f, 0xB3FFFFFF, 700));
            box.addView(as);
        } else {
            box.addView(text("VS", 12.5f, Color.WHITE, 700));
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
        bl.setMargins(px(5), 0, px(5), 0);
        mid.addView(box, bl);
        mid.addView(nbaMedallion(e.awayId, e.awayAbbr, awayCol), new LinearLayout.LayoutParams(px(56), px(56)));
        col.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView title = text(SportsDay.matchup(e), 13f, Color.WHITE, 700);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));
        String when;
        if (e.live()) when = Lang.t("● مباشر") + (e.clock.isEmpty() ? "" : " · " + e.clock);
        else if (e.finished()) when = Lang.t("انتهت");
        else when = home.matchDay(e.time, now) + " " + clockOf(e.time);
        if (e.others > 0) when += Lang.t(" · و") + home.localDigits(e.others) + (e.others == 1 ? Lang.t(" مباراة أخرى") : e.others == 2 ? Lang.t(" مباراتان أخريان")
                : e.others <= 10 ? Lang.t(" مباريات أخرى") : Lang.t(" مباراة أخرى"));
        TextView sub = text(when, 11f, e.live() ? 0xFFFFE6A3 : 0xE6F2F4F8, 600);
        sub.setSingleLine(true);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, px(3), 0, 0);
        col.addView(sub, new LinearLayout.LayoutParams(-1, -2));
        card.addView(col, new FrameLayout.LayoutParams(-1, -1));
        return card;
    }

    private View nbaMedallion(String id, String abbr, int color) {
        FrameLayout wrap = new FrameLayout(home);
        wrap.setBackground(glassBox(medallionFill(id), 0xFFFFFFFF, px(30)));
        wrap.setElevation(px(6));
        wrap.setPadding(px(6), px(6), px(6), px(6));
        ImageView crest = new ImageView(home);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        crest.setImageDrawable(home.crestFor(id, SportsDay.nbaName(abbr), px(44), color));
        wrap.addView(crest, new FrameLayout.LayoutParams(-1, -1));
        return wrap;
    }

    /** Formula 1, tennis or UFC: a dark card with the pill, the event and its times. */
    private View buildEventCard(SportsDay.Event e, long now) {
        FrameLayout card = sportShell(e.id);
        int top;
        String pill;
        if ("f1".equals(e.kind)) {
            top = 0xFF3A1D2A;
            pill = Lang.t("الفورمولا ١ · ") + SportsDay.grandPrix(e.name).replace(" الكبرى", "");
        } else if ("ufc".equals(e.kind)) {
            top = 0xFF3A1616;
            pill = Lang.t("UFC · الفنون القتالية");
        } else {
            top = 0xFF16352A;
            pill = Lang.t("التنس · ") + ("wta".equals(e.kind) ? "WTA" : "ATP");
        }
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{top, 0xFF1B1622, 0xFF121522});
        bg.setCornerRadius(px(20));
        card.setBackground(bg);
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(px(12), px(11), px(12), px(11));
        col.addView(sportPill(pill), new LinearLayout.LayoutParams(-2, -2));
        if ("f1".equals(e.kind)) {
            LinearLayout rows = new LinearLayout(home);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setPadding(0, px(8), 0, 0);
            boolean marked = false;
            for (String[] s : e.sessions) {
                long t;
                try {
                    t = Long.parseLong(s[1]);
                } catch (Exception ex) {
                    continue;
                }
                boolean next = !marked && t > now - 2L * 3600000L;
                if (next) marked = true;
                LinearLayout r = new LinearLayout(home);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(px(next ? 8 : 2), 0, px(next ? 8 : 2), 0);
                if (next) r.setBackground(glassBox(0x1FF5D07A, 0xFFF5D07A, px(9)));
                TextView n = text(SportsDay.session(s[0]), 10.5f, next ? 0xFFF5D07A : Color.WHITE, 700);
                r.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView w = text(home.matchDay(t, now) + " " + clockOf(t), 10f, next ? 0xFFF5D07A : 0xFFDFE4EC, 600);
                r.addView(w);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(next ? 24 : 21));
                rl.topMargin = px(3);
                rows.addView(r, rl);
            }
            col.addView(rows, new LinearLayout.LayoutParams(-1, 0, 1f));
            TextView place = text(SportsDay.place(e.place), 11f, 0xE6F2F4F8, 600);
            place.setGravity(Gravity.CENTER);
            place.setSingleLine(true);
            col.addView(place, new LinearLayout.LayoutParams(-1, -2));
        } else {
            String big = "ufc".equals(e.kind) ? SportsDay.ufcBout(e.name) : SportsDay.tennisName(e.name);
            TextView title = text(big, 15f, Color.WHITE, 700);
            title.setGravity(Gravity.CENTER);
            title.setMaxLines(3);
            title.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, 0, 1f);
            title.setGravity(Gravity.CENTER);
            col.addView(title, tl);
            String when;
            if ("ufc".equals(e.kind)) {
                when = home.matchDay(e.time, now) + " " + clockOf(e.time);
            } else if (e.time <= now) {
                when = Lang.t("جارية الآن");
            } else {
                long days = Math.max(1L, (e.time - now + 86399999L) / 86400000L);
                when = Lang.t("تبدأ ") + (days == 1 ? Lang.t("غدًا") : Lang.t("بعد ") + home.localDigits((int) days) + (days <= 10 ? Lang.t(" أيام") : Lang.t(" يومًا")));
            }
            TextView w = text(when, 11.5f, 0xFFF5D07A, 700);
            w.setGravity(Gravity.CENTER);
            col.addView(w, new LinearLayout.LayoutParams(-1, -2));
            String pl = "ufc".equals(e.kind) ? SportsDay.place(e.place)
                    : new SimpleDateFormat("d MMMM", Locale.getDefault()).format(new Date(e.time));
            TextView place = text(home.localDigits(pl), 11f, 0xE6F2F4F8, 600);
            place.setGravity(Gravity.CENTER);
            place.setPadding(0, px(3), 0, 0);
            col.addView(place, new LinearLayout.LayoutParams(-1, -2));
        }
        card.addView(col, new FrameLayout.LayoutParams(-1, -1));
        return card;
    }

    /** A sports headline in the shape of a match card: its picture, the source's pill, the headline and its age. */
    private View buildSportNewsCard(final List<NewsFeed.Item> list, final int index, long now) {
        final NewsFeed.Item item = list.get(index);
        FrameLayout card = sportShell("news" + index);
        card.setClickable(true);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF3B4866, 0xFF222B42, 0xFF161D30});
        bg.setCornerRadius(px(20));
        card.setBackground(bg);
        final ImageView pic = new ImageView(home);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        final TextView big = text(NewsSources.name(item.source), 24f, 0xD9F5D07A, 700);
        big.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams bigLp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        bigLp.topMargin = px(70);
        card.addView(big, bigLp);
        if (!item.image.isEmpty()) {
            android.graphics.Bitmap kept = newsPictures.get(item.image);
            if (kept != null) {
                pic.setImageBitmap(kept);
                big.setVisibility(View.GONE);
            } else {
                NewsPage.loadPicture(this, item.image, px(240), b -> {
                    if (b != null) {
                        pic.setImageBitmap(b);
                        big.setVisibility(View.GONE);
                    }
                });
            }
        }
        sportScrim(card, 150);
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(px(10), px(11), px(10), px(11));
        col.addView(sportPill(NewsSources.name(item.source)), new LinearLayout.LayoutParams(-2, -2));
        col.addView(new View(home), new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView title = text(home.localDigits(item.title), 12.5f, Color.WHITE, 700);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(px(1), 1f);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView age = text(NewsFeed.age(home, item.time, now), 10.5f, 0xE6F2F4F8, 600);
        age.setGravity(Gravity.CENTER);
        age.setPadding(0, px(3), 0, 0);
        col.addView(age, new LinearLayout.LayoutParams(-1, -2));
        card.addView(col, new FrameLayout.LayoutParams(-1, -1));
        card.setOnClickListener(v -> NewsPage.open(this, list, index));
        return card;
    }

    private static final int[] FALLBACK_TEAM_COLORS = {
            0xFF1D4ED8, 0xFFC8102E, 0xFF0E7C5B, 0xFFD97706,
            0xFF6D28D9, 0xFF0284C7, 0xFFBE123C, 0xFF0F766E
    };

    int teamColor(String teamId, String raw) {
        int known = knownTeamColor(raw);
        if (known != 0) return known;
        int fallback = (raw == null || raw.isEmpty()) ? 0xFF1E3A5F
                : FALLBACK_TEAM_COLORS[Math.abs(raw.toLowerCase(Locale.ROOT).hashCode()) % FALLBACK_TEAM_COLORS.length];
        return home.crestDominantColor(teamId, fallback);
    }

    /** Returns each club's authentic broadcast kit color (0 if unknown so real crest color is extracted). */
    private static int knownTeamColor(String raw) {
        if (raw == null || raw.isEmpty()) return 0;
        String s = raw.toLowerCase(Locale.ROOT);
        // Saudi Pro League & Saudi clubs (authentic primary kit colors)
        if (s.contains("hilal") || s.contains("الهلال")) return 0xFF0055D4;
        if (s.contains("nassr") || s.contains("النصر")) return 0xFFEAB308;
        if (s.contains("ittihad") || s.contains("الاتحاد")) return 0xFFD99B00;
        if (s.contains("ahli") || s.contains("الأهلي") || s.contains("الاهلي")) return 0xFF00843D;
        if (s.contains("shabab") || s.contains("الشباب")) return 0xFF1C2026;
        if (s.contains("ettifaq") || s.contains("الاتفاق")) return 0xFF0E7C5B;
        if (s.contains("taawoun") || s.contains("التعاون")) return 0xFFD4A017;
        if (s.contains("fateh") || s.contains("الفتح")) return 0xFF0057B8;
        if (s.contains("qadsiah") || s.contains("القادسية")) return 0xFFC8102E;
        if (s.contains("damac") || s.contains("ضمك")) return 0xFFB91C1C;
        if (s.contains("raed") || s.contains("الرائد")) return 0xFFDC2626;
        if (s.contains("fayha") || s.contains("الفيحاء")) return 0xFFEA580C;
        if (s.contains("khaleej") || s.contains("الخليج")) return 0xFF15803D;
        if (s.contains("kholood") || s.contains("khulood") || s.contains("الخلود")) return 0xFF15803D;
        if (s.contains("okhdood") || s.contains("akhdoud") || s.contains("الأخدود")) return 0xFF2563EB;
        if (s.contains("hazem") || s.contains("الحزم")) return 0xFFD97706;
        if (s.contains("orobah") || s.contains("العروبة")) return 0xFFEAB308;
        if (s.contains("neom") || s.contains("نيوم")) return 0xFF0D9488;
        if (s.contains("wehda") || s.contains("الوحدة")) return 0xFF991B1B;
        if (s.contains("riyadh") || s.contains("الرياض")) return 0xFFB91C1C;
        if (s.contains("faisaly") || s.contains("الفيصلي")) return 0xFF7F1D1D;
        if (s.contains("abha") || s.contains("أبها")) return 0xFFC8102E;
        if (s.contains("diriyah") || s.contains("الدرعية")) return 0xFF854D0E;
        // European & Asian clubs
        if (s.contains("real madrid") || s.contains("ريال مدريد")) return 0xFFE5E0D5;
        if (s.contains("barcelona") || s.contains("برشلونة")) return 0xFFA50044;
        if (s.contains("manchester city") || s.contains("مانشستر سيتي")) return 0xFF0EA5E9;
        if (s.contains("liverpool") || s.contains("ليفربول")) return 0xFFC8102E;
        if (s.contains("arsenal") || s.contains("أرسنال")) return 0xFFDC2626;
        if (s.contains("chelsea") || s.contains("تشيلسي")) return 0xFF034694;
        if (s.contains("manchester united") || s.contains("مانشستر يونايتد")) return 0xFFDA291C;
        if (s.contains("bayern") || s.contains("بايرن")) return 0xFFDC052D;
        if (s.contains("paris") || s.contains("باريس") || s.contains("psg")) return 0xFF004170;
        if (s.contains("juventus") || s.contains("يوفنتوس")) return 0xFF1C2026;
        if (s.contains("newcastle") || s.contains("نيوكاسل")) return 0xFF1C2026;
        if (s.contains("inter") || s.contains("إنتر")) return 0xFF0052A5;
        if (s.contains("milan") || s.contains("ميلان")) return 0xFFB91C1C;
        if (s.contains("roma") || s.contains("روما")) return 0xFF8E1F2F;
        if (s.contains("napoli") || s.contains("نابولي")) return 0xFF0284C7;
        if (s.contains("atletico") || s.contains("أتلتيكو")) return 0xFFCB3524;
        if (s.contains("dortmund") || s.contains("دورتموند")) return 0xFFEAB308;
        return 0;
    }

    // ---------------------------------------------------------------- Deduplicated Apps Grid

    /**
     * The first-run order of the TV's apps (until the user moves one): streaming and video first, then music, then
     * the rest, the TV's own settings last. The car edition's filter of head-unit system apps is not used on TV:
     * a TV launcher lists every app that has a launcher entry (the user can hide any of them).
     */
    private static int tvAppPriority(HomeActivity.AppEntry e) {
        String p = (e.pkg == null ? "" : e.pkg.toLowerCase(Locale.ROOT)) + " " + (e.label == null ? "" : e.label.toLowerCase(Locale.ROOT));
        if (p.contains("youtube") && !p.contains("music")) return 1;
        if (p.contains("shahid") || p.contains("شاهد")) return 2;
        if (p.contains("netflix")) return 3;
        if (p.contains("thmany") || p.contains("ثمانية")) return 4;
        if (p.contains("primevideo") || p.contains("amazonvideo") || p.contains("disney") || p.contains("osn") || p.contains("starzplay")) return 5;
        if (p.contains("ssc") || p.contains("bein")) return 6;
        if (p.contains("youtube.music") || p.contains("spotify") || p.contains("anghami")) return 7;
        if (p.contains("vending") || p.contains("play store") || p.contains("متجر")) return 9;
        if (p.contains("settings") || p.contains("إعدادات")) return 20;
        return e.system ? 18 : 12;
    }

    List<HomeActivity.AppEntry> deduplicate(List<HomeActivity.AppEntry> raw) {
        String selfPkg = home.getPackageName();
        LinkedHashMap<String, HomeActivity.AppEntry> byPkg = new LinkedHashMap<>();
        for (HomeActivity.AppEntry entry : raw) {
            if (entry == null || entry.pkg == null || selfPkg.equals(entry.pkg)) {
                continue;
            }
            HomeActivity.AppEntry existing = byPkg.get(entry.pkg);
            if (existing == null || (existing.banner == null && entry.banner != null)) {
                byPkg.put(entry.pkg, entry);
            }
        }
        ArrayList<HomeActivity.AppEntry> list = new ArrayList<>(byPkg.values());
        String saved = home.prefs.getString(PREF_APP_ORDER, "");
        if (saved != null && !saved.isEmpty()) {
            final LinkedHashMap<String, Integer> rank = new LinkedHashMap<>();
            String[] parts = saved.split(",");
            for (int i = 0; i < parts.length; i++) {
                if (!parts[i].isEmpty()) rank.put(parts[i], i);
            }
            Collections.sort(list, (a, b) -> {
                Integer ra = rank.get(a.key);
                Integer rb = rank.get(b.key);
                if (ra != null && rb != null) return Integer.compare(ra, rb);
                if (ra != null) return -1;
                if (rb != null) return 1;
                return Integer.compare(tvAppPriority(a), tvAppPriority(b));
            });
        } else {
            Collections.sort(list, (a, b) -> Integer.compare(tvAppPriority(a), tvAppPriority(b)));
        }
        return list;
    }

    private void saveCurrentAppOrder(List<HomeActivity.AppEntry> entries) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(entries.get(i).key);
        }
        home.prefs.edit().putString(PREF_APP_ORDER, sb.toString()).apply();
    }

    private void startMoveMode(HomeActivity.AppEntry entry) {
        movingAppKey = entry.key;
        movingOrderBackup = home.prefs.getString(PREF_APP_ORDER, "");
        saveCurrentAppOrder(tileEntries);
        moveBannerText.setText(Lang.t("نقل «") + entry.label + Lang.t("»: حرّكه بالأسهم، ثم «موافق» للحفظ أو «رجوع» للإلغاء"));
        moveBanner.setVisibility(View.VISIBLE);
        appsChanged();
        View target = view.findViewWithTag("app:" + movingAppKey);
        if (target != null) {
            target.requestFocus();
        }
    }

    /** Move mode by touch: the app being moved takes the place of the tapped app. */
    private void placeMovingAppAt(HomeActivity.AppEntry target) {
        if (movingAppKey == null || movingAppKey.equals(target.key)) return;
        int from = -1;
        int to = -1;
        for (int i = 0; i < tileEntries.size(); i++) {
            String key = tileEntries.get(i).key;
            if (movingAppKey.equals(key)) from = i;
            if (target.key.equals(key)) to = i;
        }
        if (from < 0 || to < 0 || snapping) return;
        final ArrayList<HomeActivity.AppEntry> reordered = new ArrayList<>(tileEntries);
        HomeActivity.AppEntry moved = reordered.remove(from);
        reordered.add(to, moved);
        Runnable commit = () -> {
            snapping = false;
            saveCurrentAppOrder(reordered);
            appsChanged();
        };
        // ١٢ The app slides into its new place and the ones between step aside, then the row is laid again.
        if (CarUi.still() || from >= tiles.size() || to >= tiles.size()) {
            commit.run();
            return;
        }
        snapping = true;
        View movingTile = tiles.get(from);
        View targetTile = tiles.get(to);
        int step = from < to ? 1 : -1;
        for (int i = from + step; i != to + step; i += step) {
            View t = tiles.get(i);
            View before = tiles.get(i - step);
            t.animate().translationX(before.getX() - t.getX()).translationY(before.getY() - t.getY()).setDuration(220).start();
        }
        movingTile.setTranslationZ(px(6));
        movingTile.animate().translationX(targetTile.getX() - movingTile.getX()).translationY(targetTile.getY() - movingTile.getY())
                .setDuration(240).setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).withEndAction(commit).start();
    }

    private boolean snapping;

    private void moveActiveApp(int keyCode) {
        if (movingAppKey == null || tileEntries.size() < 2) return;
        int idx = -1;
        for (int i = 0; i < tileEntries.size(); i++) {
            if (movingAppKey.equals(tileEntries.get(i).key)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return;
        boolean rtl = isRtl();
        int targetIdx = idx;
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            targetIdx = idx + (rtl ? -1 : 1);
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            targetIdx = idx + (rtl ? 1 : -1);
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            targetIdx = idx - columns();
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            targetIdx = idx + columns();
        }
        if (targetIdx < 0 || targetIdx >= tileEntries.size() || targetIdx == idx) return;
        ArrayList<HomeActivity.AppEntry> reordered = new ArrayList<>(tileEntries);
        HomeActivity.AppEntry moved = reordered.remove(idx);
        reordered.add(targetIdx, moved);
        saveCurrentAppOrder(reordered);
        appsChanged();
        View focusedTile = view.findViewWithTag("app:" + movingAppKey);
        if (focusedTile != null) {
            focusedTile.requestFocus();
        }
    }

    private void finishMoveMode(boolean commit) {
        String keyToFocus = movingAppKey;
        if (!commit) {
            home.prefs.edit().putString(PREF_APP_ORDER, movingOrderBackup == null ? "" : movingOrderBackup).apply();
        }
        movingAppKey = null;
        movingOrderBackup = null;
        moveBanner.setVisibility(View.GONE);
        appsChanged();
        if (keyToFocus != null) {
            View target = view.findViewWithTag("app:" + keyToFocus);
            if (target != null) target.requestFocus();
        }
        Toast.makeText(home, commit ? Lang.t("تم حفظ ترتيب التطبيقات") : Lang.t("تم إلغاء النقل"), Toast.LENGTH_SHORT).show();
    }

    void appsChanged() {
        View focused = view.findFocus();
        Object focusedKey = focused == null ? null : focused.getTag();
        int cols = columns();
        lastColumns = cols;
        grid.removeAllViews();
        grid.setColumnCount(cols);
        tiles.clear();
        tileEntries.clear();
        if (!DOCK_ROW) {
            // 4.8.1-tv: no dock row. Nothing is built that could take the focus out of sight; the apps open from
            // «التطبيقات» in the top bar. The D-pad's home position becomes the first card.
            wireFocus();
            if (!view.isInTouchMode()) {
                View again = focusedKey == null ? null : view.findViewWithTag(focusedKey);
                if (again != null && again.isShown()) again.requestFocus(); else focusFirst();
            }
            return;
        }

        int gap = M.px(StageB.ON && Edition.IS_TV ? 11 : 14); // 4.13.0-tv: design B's dock gap
        int index = 0;
        List<HomeActivity.AppEntry> allApps = deduplicate(home.tvApps());
        java.util.HashMap<String, HomeActivity.AppEntry> byKey = new java.util.HashMap<>();
        for (HomeActivity.AppEntry e : allApps) {
            byKey.put(e.key, e);
            byKey.put(e.pkg, e);
        }

        // 1. Folder cards (9-icon miniature grid preview), leaving room for at least the «All apps» tile
        int maxDockApps = Math.max(1, cols - 1);
        java.util.HashSet<String> folderedKeys = new java.util.HashSet<>();
        List<Folders.Folder> folders = Folders.load(home.prefs);
        for (Folders.Folder folder : folders) {
            ArrayList<HomeActivity.AppEntry> members = new ArrayList<>();
            for (String k : folder.keys) {
                HomeActivity.AppEntry e = byKey.get(k);
                if (e != null && !members.contains(e)) {
                    members.add(e);
                    folderedKeys.add(e.key);
                }
            }
            if (!members.isEmpty() && index < maxDockApps) {
                View fTile = folderTile(folder, members);
                addGridTile(fTile, index++, cols, gap);
            }
        }

        // 2. Regular app tiles: fit 5 driving apps + 1 'All Apps' drawer tile in a single full-viewport row (zero bottom clipping)
        ArrayList<HomeActivity.AppEntry> visibleApps = new ArrayList<>();
        for (HomeActivity.AppEntry entry : allApps) {
            if (folderedKeys.contains(entry.key)) continue;
            visibleApps.add(entry);
        }
        // 4.12.1-tv «الدوك الذكي»: the app to continue first, then this time of day's apps (unless ordered by hand).
        List<HomeActivity.AppEntry> dockApps = visibleApps;
        dockContinueKey = null;
        if (SmartDock.on(home.prefs) && movingAppKey == null) {
            long nowMs = System.currentTimeMillis();
            String manual = home.prefs.getString(PREF_APP_ORDER, "");
            dockApps = SmartDock.order(home.prefs, visibleApps, nowMs, manual == null || manual.isEmpty());
            dockContinueKey = SmartDock.continueKey(home.prefs, nowMs);
            dockPart = SmartDock.part(nowMs);
        }
        for (int i = 0; i < dockApps.size() && index < maxDockApps; i++) {
            View tile = tile(dockApps.get(i), "app:");
            addGridTile(tile, index++, cols, gap);
        }
        // Dedicated 'كل التطبيقات' drawer tile at the end of the dock row
        View allAppsTile = allAppsDrawerTile(visibleApps);
        addGridTile(allAppsTile, index++, cols, gap);

        wireFocus();

        if (view.isInTouchMode()) {
            return;
        }
        View again = focusedKey == null ? null : view.findViewWithTag(focusedKey);
        if (again != null) {
            again.requestFocus();
        } else {
            focusFirst();
        }
    }

    void restoreFocus() {
        if (lastFocusedId != View.NO_ID) {
            View prev = view.findViewById(lastFocusedId);
            if (prev != null && prev.isShown() && prev.isFocusable() && prev.requestFocus()) {
                return;
            }
        }
        // The tiles are rebuilt with new ids when the apps change; their tags («app:…», «folder:…») stay.
        if (lastFocusedTag != null) {
            View prev = view.findViewWithTag(lastFocusedTag);
            if (prev != null && prev.isShown() && prev.isFocusable() && prev.requestFocus()) {
                return;
            }
        }
        focusFirst();
    }

    /** The tag of the last focused tile, to find it again after the row was rebuilt. */
    private Object lastFocusedTag;

    private int focusRetries;

    void focusFirst() {
        if (view.isInTouchMode()) {
            return;
        }
        final View target = !tiles.isEmpty() ? tiles.get(0) : (!matchCards.isEmpty() ? matchCards.get(0) : luxuryQuranPlayBtn);
        if (target == null) return;
        if (!target.isAttachedToWindow()) {
            // Wait for the view to be attached, but only a few frames: never spin on the main thread.
            if (focusRetries++ < 5) {
                view.post(() -> {
                    View now = view.findFocus();
                    if (now == null || !isManagedFocusable(now)) {
                        focusFirst();
                    }
                });
            }
            return;
        }
        focusRetries = 0;
        if (!target.requestFocus()) {
            target.requestFocusFromTouch();
        }
    }

    View tile(final HomeActivity.AppEntry entry, String place) {
        FrameLayout tile = new FrameLayout(home);
        tile.setId(View.generateViewId());
        tile.setTag(place + entry.key);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setLongClickable(true);
        final float radius = px(14);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        tile.setClipToOutline(true);
        tile.setBackground(glassBox(theme.glassBg, theme.glassBorder, px(14)));

        ImageView art = new ImageView(home);
        art.setImageDrawable(TileArt.tileFor(home, entry, entry.icon, theme.light));
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tile.addView(art, new FrameLayout.LayoutParams(-1, -1));

        tile.setContentDescription(entry.label);
        if ("app:".equals(place) && SmartDock.on(home.prefs)) smartBadges(tile, entry);
        // Car edition: the Quran keeps playing when an app opens (maps over the radio). An app that plays sound
        // of its own takes the audio focus, and the player stops by itself then.
        tile.setOnClickListener(v -> {
            if (movingAppKey != null) {
                placeMovingAppAt(entry);
            } else {
                home.launch(entry, v);
            }
        });
        tile.setOnLongClickListener(v -> {
            if (movingAppKey == null) {
                options(entry);
            }
            return true;
        });
        boolean isMoving = movingAppKey != null && movingAppKey.equals(entry.key);
        focusGrow(tile, isMoving ? 1.08f : TvBackdrops.Metrics.SCALE_TILE, M.px(TvBackdrops.Metrics.R_CARD), true);
        if (isMoving) {
            GradientDrawable goldRing = new GradientDrawable();
            goldRing.setColor(0x28FFD27A);
            goldRing.setCornerRadius(M.px(TvBackdrops.Metrics.R_CARD));
            goldRing.setStroke(Math.max(3, M.px(3.5f)), 0xFFFFD27A);
            tile.setForeground(goldRing);
        }
        tiles.add(tile);
        tileEntries.add(entry);
        return tile;
    }

    /** 4.12.1-tv: the key of the dock's «تابع» app at the last build, or null. */
    private String dockContinueKey;
    /** 4.12.1-tv: the part of the day the dock was ordered for (-1 before the first build). */
    private int dockPart = -1;

    /** True when the smart dock would look different now: another app to continue, or another part of the day. */
    private boolean smartDockStale() {
        if (!DOCK_ROW || !SmartDock.on(home.prefs) || movingAppKey != null) return false;
        long now = System.currentTimeMillis();
        String go = SmartDock.continueKey(home.prefs, now);
        boolean sameGo = go == null ? dockContinueKey == null : go.equals(dockContinueKey);
        return !sameGo || SmartDock.part(now) != dockPart;
    }

    /** 4.12.1-tv: «تابع» on the app opened last, a green dot on an app installed or updated in the last three days. */
    private void smartBadges(FrameLayout tile, HomeActivity.AppEntry entry) {
        boolean go = dockContinueKey != null && (dockContinueKey.equals(entry.key) || dockContinueKey.equals(entry.pkg));
        if (go) {
            TextView chip = text(Lang.t("تابع"), 10.5f, Color.WHITE, 700);
            chip.setPadding(px(8), px(1), px(8), px(2));
            chip.setBackground(glassBox(0xE6865D45, 0x66FFFFFF, px(9)));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
            lp.setMargins(0, px(5), px(5), 0);
            tile.addView(chip, lp);
            tile.setContentDescription(Lang.t("تابع") + ": " + entry.label);
        }
        if (SmartDock.fresh(entry, System.currentTimeMillis())) {
            View dot = new View(home);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(0xFF2ECC71);
            g.setStroke(Math.max(1, px(1.5f)), Color.WHITE);
            dot.setBackground(g);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(10), px(10), Gravity.TOP | Gravity.LEFT);
            lp.setMargins(px(7), px(7), 0, 0);
            tile.addView(dot, lp);
        }
    }

    private void focusGrow(final View target, final float grown, final int cornerRadiusPx, final boolean isGridTile) {
        final GradientDrawable ring = new GradientDrawable();
        ring.setColor(Color.TRANSPARENT);
        ring.setCornerRadius(cornerRadiusPx);
        ring.setStroke(M.focusStroke(), ed() ? 0xFF070705 : (theme.light ? 0xFFB8862B : 0xFFFFD884));
        // TV: the identity's focus ring (cobalt glow, coral line), readable on every backdrop from across the room.
        final Drawable shownRing = Edition.TV_LOOK ? TvFocus.ring(target, cornerRadiusPx) : ring;
        final float scaleTo = grown; // 4.8.2: the 4.7 sizes again (4.8.0 capped every TV focus at 1.08)
        target.setOnFocusChangeListener((v, focused) -> {
            boolean showFocus = focused && !v.isInTouchMode();
            M.animateFocus(v, showFocus ? scaleTo : 1f, showFocus ? 10f : 0f);
            boolean isMovingTile = movingAppKey != null && ("app:" + movingAppKey).equals(v.getTag());
            if (!isMovingTile) {
                v.setForeground(showFocus ? shownRing : null);
            }
            if (focused) {
                lastFocusedId = v.getId();
                if (v.getTag() != null) lastFocusedTag = v.getTag();
                if (isGridTile) {
                    scrollTileIntoView(v);
                } else {
                    scroll.smoothScrollTo(0, 0);
                    scrollMatchIntoView(v);
                }
                if (v.getParent() instanceof ViewGroup) {
                    ((ViewGroup) v.getParent()).invalidate();
                }
            }
        });
    }

    /** The long press in «التطبيقات» (4.6.3-car): to the front of the order, its information, uninstall or hide. */
    private void appOptions(final HomeActivity.AppEntry entry, final List<HomeActivity.AppEntry> all) {
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<Runnable> actions = new ArrayList<>();
        names.add(Lang.t("اجعله أول التطبيقات"));
        actions.add(() -> {
            ArrayList<HomeActivity.AppEntry> order = new ArrayList<>(all);
            order.remove(entry);
            order.add(0, entry);
            saveCurrentAppOrder(order);
            appsChanged();
            Toast.makeText(home, Lang.t("صار «") + entry.label + Lang.t("» أول التطبيقات"), Toast.LENGTH_SHORT).show();
        });
        names.add(home.getString(R.string.app_info));
        actions.add(() -> home.tvAppInfo(entry));
        if (!entry.system) {
            names.add(home.getString(R.string.uninstall));
            actions.add(() -> CarUi.swipeDialog(home, Lang.t("إلغاء تثبيت ") + entry.label,
                    Lang.t("يُحذف التطبيق من الجهاز. اسحب حتى النهاية للمتابعة، ثم يطلب أندرويد تأكيده."),
                    Lang.t("اسحب لإلغاء التثبيت"), () -> home.tvUninstall(entry)));
        }
        names.add(home.getString(R.string.hide_app));
        actions.add(() -> home.tvHide(entry));
        showTvListDialog(entry.label, names.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> actions.get(which).run());
    }

    void options(final HomeActivity.AppEntry entry) {
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<Runnable> actions = new ArrayList<>();
        names.add(Lang.t("نقل التطبيق"));
        actions.add(() -> startMoveMode(entry));
        names.add(Lang.t("📁 إضافة إلى مجلد..."));
        actions.add(() -> openAddToFolderDialog(entry));
        names.add(home.getString(R.string.app_info));
        actions.add(() -> home.tvAppInfo(entry));
        if (!entry.system) {
            names.add(home.getString(R.string.uninstall));
            actions.add(() -> CarUi.swipeDialog(home, Lang.t("إلغاء تثبيت ") + entry.label,
                    Lang.t("يُحذف التطبيق من الجهاز. اسحب حتى النهاية للمتابعة، ثم يطلب أندرويد تأكيده."),
                    Lang.t("اسحب لإلغاء التثبيت"), () -> home.tvUninstall(entry)));
        }
        names.add(home.getString(R.string.hide_app));
        actions.add(() -> home.tvHide(entry));
        showTvListDialog(entry.label, names.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> actions.get(which).run());
    }

    void refreshInfo() {
        long now = System.currentTimeMillis();
        String resolvedBg = TvBackdrops.resolveThemeId(home.prefs, now);
        if (!resolvedBg.equals(theme.id)) {
            theme = TvBackdrops.byId(resolvedBg);
            applyBackdropTheme();
            refreshMatches();
            appsChanged();
        }
        updateLuxuryInfoCard();
        if (home.prefs.getBoolean("prayer_on", true)) {
            checkPrayerTimeAlert(now);
        }
        showNews();
    }

    void showPrayerBanner(String prayerName, String cityName) {
        String loc = (cityName == null || cityName.isEmpty()) ? "" : "  ·  " + cityName;
        showBanner(Lang.t("🕌  حان الآن وقت صلاة ") + prayerName + loc);
    }

    /** The floating banner at the top for twelve seconds (the prayer's time; 4.13.0-tv a match reminded of). */
    void showBanner(String words) {
        if (prayerBanner == null || prayerBannerText == null) return;
        prayerBannerText.setText(words);
        handler.removeCallbacks(hidePrayerBanner);
        prayerBanner.animate().cancel();
        prayerBanner.setAlpha(0f);
        prayerBanner.setTranslationY(-px(24));
        prayerBanner.setVisibility(View.VISIBLE);
        prayerBanner.bringToFront();
        prayerBanner.animate().alpha(1f).translationY(0f).setDuration(380L).start();
        handler.postDelayed(hidePrayerBanner, 12000L);
    }

    private void checkPrayerTimeAlert(long now) {
        if (!home.prefs.getBoolean(PREF_PRAYER_BANNER, true)) return;
        long[] times = Prayers.timesFor(home.prefs, now);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        String dayKey = c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
        for (int i = 0; i < times.length && i < Prayers.NAMES.length; i++) {
            if (i == 1) continue;
            long diff = now - times[i];
            if (diff >= -20000L && diff <= 65000L) {
                String key = dayKey + "_" + i;
                if (!key.equals(lastAlertedPrayerKey)) {
                    lastAlertedPrayerKey = key;
                    showPrayerBanner(home.getString(Prayers.NAMES[i]), Places.hereName(home, home.prefs));
                }
                break;
            }
        }
    }

    /** Draws the news again (each minute the ages move on); it never turns the headline. */
    void showNews() {
        renderNews(false);
    }

    /** New news fetched: the card, and the centre column when it shows the day's sport. */
    void newsArrived() {
        renderNews(false);
        if (sportsShown) refreshMatches();
    }

    void resume() {
        String savedBg = TvBackdrops.resolveThemeId(home.prefs, System.currentTimeMillis());
        if (!savedBg.equals(theme.id)) {
            theme = TvBackdrops.byId(savedBg);
            applyBackdropTheme();
            appsChanged();
        }
        if (lastColumns != columns() || smartDockStale()) {
            appsChanged();
        }
        calm.resume();
        if (stage != null) stage.resume();
        refreshInfo();
        watchNetwork();
        refreshUpdateStar();
        TvUpdater.peek(home, this::refreshUpdateStar); // 4.9.0: is a newer version published? (every few hours)
        refreshMatches();
        home.refreshMatches(Matches.cached(home.prefs).isEmpty());
        home.refreshNews(false);
        updateLuxuryQuranCard();
        wireFocus();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(newsTurn);
        long now = System.currentTimeMillis();
        handler.postDelayed(tick, 60000L - now % 60000L + 50L);
        if (NEWS_ON) handler.postDelayed(newsTurn, NEWS_TURN_MS);
        View focused = view.findFocus();
        if (focused == null || !isManagedFocusable(focused)) {
            restoreFocus();
        }
        // Ask the user once on TV which city they are in for Prayer Times & Weather
        if (!cityPromptScheduled && !home.prefs.getBoolean(PREF_CITY_CHOSEN, false)) {
            cityPromptScheduled = true;
            handler.postDelayed(() -> {
                if (!home.isFinishing() && !home.isDestroyed()
                        && !home.prefs.getBoolean(PREF_CITY_CHOSEN, false)
                        && (home.tvDialog == null || !home.tvDialog.isShowing())) {
                    openCityPicker(true);
                }
            }, 900L);
        }
    }

    void pause() {
        calm.pause();
        if (stage != null) stage.pause();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(newsTurn);
        if (newsVoice != null) newsVoice.stop();
        library.closeRadial();
        stopStarPulse();
        unwatchNetwork();
    }

    void home() {
        scroll.smoothScrollTo(0, 0);
        focusFirst();
    }

    /** Back from OnBackInvokedCallback (Android 16+), where the Back key is no longer sent as a key. */
    void handleBack() {
        if (calm.showing()) {
            calm.hide();
        } else if (library.radialOpen()) {
            library.closeRadial();
        } else if (movingAppKey != null) {
            finishMoveMode(false);
        } else {
            back();
        }
    }

    /** The activity is going away: stop the timers and release the player (it kept playing with no screen before). */
    void destroy() {
        pause();
        handler.removeCallbacksAndMessages(null);
        if (newsVoice != null) newsVoice.shutdown();
        quran.destroy();
    }

    boolean back() {
        if (calm.showing()) {
            calm.hide();
            return true;
        }
        if (library.radialOpen()) {
            library.closeRadial();
            return true;
        }
        View focused = view.findFocus();
        if (focused != null && !tiles.isEmpty() && focused != tiles.get(0)) {
            home();
            return true;
        }
        return true;
    }

    // ================================================================ S1: Grid and Folders

    private void addGridTile(View tile, int index, int cols, int gap) {
        int tw = tileWidth();
        int th = tileHeight();
        // The car home has one row of apps; anything past it lives in «كل التطبيقات».
        if (index >= cols) return;
        int localIdx = index;
        if (tile.getContentDescription() != null && tile.getContentDescription().length() > 0) {
            LinearLayout wrap = new LinearLayout(home);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setGravity(Gravity.CENTER_HORIZONTAL);
            wrap.setClipChildren(false);
            wrap.addView(tile, new LinearLayout.LayoutParams(tw, th));
            boolean b = stage != null;
            boolean lightDock = b && stage.dockLight();
            TextView cap = text(tile.getContentDescription().toString(), b ? 12f : 13f,
                    b ? (lightDock ? 0xE60C0F17 : 0xD9FFFFFF) : theme.textPrimary, 700);
            if (b && !lightDock) {
                // 4.13.0-tv: white names keep a soft shadow, stronger over a mid-grey wallpaper.
                cap.setShadowLayer(px(3), 0, px(1), (Math.round(0x66 + 0x80 * stage.dockVeil()) << 24) | 0x000000);
            }
            cap.setSingleLine(true);
            cap.setEllipsize(TextUtils.TruncateAt.END);
            cap.setGravity(Gravity.CENTER);
            cap.setPadding(px(4), px(6), px(4), 0);
            wrap.addView(cap, new LinearLayout.LayoutParams(tw, -2));
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                    GridLayout.spec(localIdx / cols), GridLayout.spec(localIdx % cols));
            params.width = tw;
            params.height = th + px(27);
            params.setMarginEnd(localIdx % cols == cols - 1 ? 0 : gap);
            grid.addView(wrap, params);
            return;
        }
        GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                GridLayout.spec(localIdx / cols), GridLayout.spec(localIdx % cols));
        params.width = tw;
        params.height = th;
        params.setMarginEnd(localIdx % cols == cols - 1 ? 0 : gap);
        grid.addView(tile, params);
    }

    private View folderTile(final Folders.Folder folder, final List<HomeActivity.AppEntry> members) {
        FrameLayout tile = new FrameLayout(home);
        tile.setId(View.generateViewId());
        tile.setTag("folder:" + folder.id);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setLongClickable(true);
        final float radius = px(14);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        tile.setClipToOutline(true);
        tile.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, theme.glassBgStrong, theme.activePrayerBorder, radius));

        LinearLayout row = new LinearLayout(home);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(12), px(10), px(12), px(10));

        // 3x3 miniature icon preview box (up to 9 icons)
        GridLayout mini = new GridLayout(home);
        mini.setColumnCount(3);
        mini.setRowCount(3);
        int miniBox = Math.round(tileHeight() * 0.72f);
        int cell = Math.max(px(14), (miniBox - px(10)) / 3);
        mini.setPadding(px(4), px(4), px(4), px(4));
        mini.setBackground(glassBox(theme.light ? 0x33000000 : 0x38FFFFFF, Color.TRANSPARENT, px(10)));
        int showCount = Math.min(9, members.size());
        for (int i = 0; i < showCount; i++) {
            ImageView iv = new ImageView(home);
            iv.setImageDrawable(home.shownIcon(members.get(i)));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / 3), GridLayout.spec(i % 3));
            lp.width = cell;
            lp.height = cell;
            lp.setMargins(px(1), px(1), px(1), px(1));
            mini.addView(iv, lp);
        }
        row.addView(mini, new LinearLayout.LayoutParams(miniBox, miniBox));

        LinearLayout meta = new LinearLayout(home);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setPadding(px(10), 0, px(4), 0);
        TextView name = text(folder.name, 14f, theme.textPrimary, 700);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(name);
        TextView sub = text(home.localDigits(members.size()) + Lang.t(" تطبيقات"), 11f, theme.gold, 600);
        sub.setPadding(0, px(3), 0, 0);
        meta.addView(sub);
        row.addView(meta, new LinearLayout.LayoutParams(0, -2, 1f));

        tile.addView(row, new FrameLayout.LayoutParams(-1, -1));
        tile.setContentDescription(folder.name);
        tile.setOnClickListener(v -> openFolderModal(folder, members));
        tile.setOnLongClickListener(v -> {
            openFolderOptions(folder);
            return true;
        });
        focusGrow(tile, TvBackdrops.Metrics.SCALE_TILE, M.px(TvBackdrops.Metrics.R_CARD), true);
        tiles.add(tile);
        return tile;
    }

    private void openFolderModal(final Folders.Folder folder, final List<HomeActivity.AppEntry> members) {
        LinearLayout box = new LinearLayout(home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpx(24), dpx(20), dpx(24), dpx(20));
        box.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, theme.light ? 0xF2FFFDF8 : 0xF0111827, theme.activePrayerBorder, dpx(22)));

        TextView head = dtext("📁 " + folder.name + " (" + home.localDigits(members.size()) + ")", 20f, theme.gold, 700);
        head.setPadding(0, 0, 0, dpx(14));
        box.addView(head);

        GridLayout fg = new GridLayout(home);
        fg.setColumnCount(3);
        int gap = dpx(10);
        final AlertDialog[] holder = new AlertDialog[1];
        View firstBtn = null;
        for (int i = 0; i < members.size(); i++) {
            final HomeActivity.AppEntry e = members.get(i);
            FrameLayout card = new FrameLayout(home);
            card.setFocusable(true);
            card.setClickable(true);
            card.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dpx(12)); }
            });
            card.setClipToOutline(true);
            ImageView iv = new ImageView(home);
            iv.setImageDrawable(TileArt.tileFor(home, e, e.icon, theme.light));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            card.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                home.launch(e, v);
            });
            card.setOnLongClickListener(v -> {
                removeAppFromFolder(folder, e);
                if (holder[0] != null) holder[0].dismiss();
                return true;
            });
            final GradientDrawable fRing = new GradientDrawable();
            fRing.setColor(Color.TRANSPARENT);
            fRing.setCornerRadius(dpx(12));
            fRing.setStroke(M.focusStroke(), theme.light ? 0xFF1F1912 : 0xFFFFD27A);
            final Drawable cardRing = Edition.TV_LOOK ? TvFocus.ring(card, dpx(12)) : fRing;
            card.setOnFocusChangeListener((v, focused) -> {
                v.setForeground(focused ? cardRing : null);
                M.animateFocus(v, focused ? 1.06f : 1f, focused ? 8f : 0f);
            });
            TvFocus.menuIsLongPress(card);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / 3), GridLayout.spec(i % 3));
            lp.width = dpx(176);
            lp.height = dpx(99);
            lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            fg.addView(card, lp);
            if (firstBtn == null) firstBtn = card;
        }
        box.addView(fg);

        TextView hint = dtext(Lang.t("اضغط مطولاً على «موافق» (أو زر القائمة) فوق تطبيق لإخراجه من المجلد"), 12f, theme.textSecondary, 400);
        hint.setPadding(0, dpx(12), 0, 0);
        box.addView(hint);

        AlertDialog dialog = new AlertDialog.Builder(home).setView(box).create();
        holder[0] = dialog;
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dpx(620), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        if (firstBtn != null) {
            final View t = firstBtn;
            box.post(t::requestFocus);
        }
    }

    private void openAddToFolderDialog(final HomeActivity.AppEntry entry) {
        final List<Folders.Folder> folders = Folders.load(home.prefs);
        final ArrayList<String> labels = new ArrayList<>();
        for (Folders.Folder f : folders) {
            labels.add("📁 " + f.name + " (" + f.keys.size() + ")");
        }
        final String[] presets = {Lang.t("مشاهدة وأفلام"), Lang.t("رياضة ومباريات"), Lang.t("ألعاب"), Lang.t("أدوات وتطبيقات"), Lang.t("أطفال وعائلة")};
        for (String p : presets) {
            labels.add(Lang.t("➕ مجلد جديد: ") + p);
        }
        showTvListDialog(Lang.t("إضافة «") + entry.label + Lang.t("» إلى مجلد"), labels.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> {
                    for (Folders.Folder f : folders) f.keys.remove(entry.key);
                    if (which < folders.size()) {
                        folders.get(which).keys.add(entry.key);
                        Toast.makeText(home, Lang.t("أُضيف إلى مجلد ") + folders.get(which).name, Toast.LENGTH_SHORT).show();
                    } else {
                        String name = presets[which - folders.size()];
                        Folders.Folder nf = new Folders.Folder(Folders.newId(), name);
                        nf.keys.add(entry.key);
                        folders.add(nf);
                        Toast.makeText(home, Lang.t("تم إنشاء مجلد «") + name + "»", Toast.LENGTH_SHORT).show();
                    }
                    Folders.save(home.prefs, folders);
                    appsChanged();
                });
    }

    private void removeAppFromFolder(Folders.Folder folder, HomeActivity.AppEntry entry) {
        List<Folders.Folder> folders = Folders.load(home.prefs);
        for (Folders.Folder f : folders) {
            if (f.id.equals(folder.id)) {
                f.keys.remove(entry.key);
                break;
            }
        }
        Folders.save(home.prefs, folders);
        Toast.makeText(home, Lang.t("أُخرج «") + entry.label + Lang.t("» من المجلد"), Toast.LENGTH_SHORT).show();
        appsChanged();
    }

    private void openFolderOptions(final Folders.Folder folder) {
        String[] items = {Lang.t("حذف المجلد (إرجاع التطبيقات للشبكة)")};
        showTvListDialog(Lang.t("خيارات مجلد «") + folder.name + "»", items, -1, home.getString(R.string.cancel), null, which -> {
            List<Folders.Folder> folders = Folders.load(home.prefs);
            for (int i = 0; i < folders.size(); i++) {
                if (folders.get(i).id.equals(folder.id)) {
                    folders.remove(i);
                    break;
                }
            }
            Folders.save(home.prefs, folders);
            Toast.makeText(home, Lang.t("تم حذف المجلد"), Toast.LENGTH_SHORT).show();
            appsChanged();
        });
    }

    // ================================================================ S2: Now Playing Bar, Recent Apps + RAM Cleaner & Remote Actions

    void openRecentAppsDialog() {
        LinearLayout box = new LinearLayout(home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpx(24), dpx(20), dpx(24), dpx(20));
        box.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, theme.light ? 0xF5FFFDF8 : 0xF2101829, theme.gold, dpx(22)));

        // Header + live RAM status
        LinearLayout headRow = new LinearLayout(home);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView head = dtext(Lang.t("🗂️ التطبيقات الأخيرة"), 19f, theme.gold, 700);
        headRow.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));

        final TextView ramLabel = dtext(ramStatusText(), 13f, theme.textSecondary, 600);
        headRow.addView(ramLabel);
        box.addView(headRow);

        // Build recent apps list (fallback to the first 6 apps if no launch history yet)
        List<HomeActivity.AppEntry> all = deduplicate(home.tvApps());
        java.util.HashMap<String, HomeActivity.AppEntry> byKey = new java.util.HashMap<>();
        for (HomeActivity.AppEntry e : all) {
            byKey.put(e.key, e);
            byKey.put(e.pkg, e);
        }
        ArrayList<HomeActivity.AppEntry> recents = new ArrayList<>();
        String saved = home.prefs.getString("tv_recent_apps", "");
        for (String tok : saved.split("\\|")) {
            HomeActivity.AppEntry e = byKey.get(tok);
            if (e != null && !recents.contains(e) && recents.size() < 9) recents.add(e);
        }
        if (recents.isEmpty()) {
            for (int i = 0; i < Math.min(6, all.size()); i++) recents.add(all.get(i));
        }

        GridLayout rg = new GridLayout(home);
        rg.setColumnCount(3);
        int gap = dpx(10);
        final AlertDialog[] holder = new AlertDialog[1];
        for (int i = 0; i < recents.size(); i++) {
            final HomeActivity.AppEntry e = recents.get(i);
            FrameLayout card = new FrameLayout(home);
            card.setFocusable(true);
            card.setClickable(true);
            card.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dpx(12)); }
            });
            card.setClipToOutline(true);
            ImageView iv = new ImageView(home);
            iv.setImageDrawable(TileArt.tileFor(home, e, e.icon, theme.light));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            card.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                home.launch(e, v);
            });
            final GradientDrawable fRing = new GradientDrawable();
            fRing.setColor(Color.TRANSPARENT);
            fRing.setCornerRadius(dpx(12));
            fRing.setStroke(M.focusStroke(), theme.light ? 0xFF1F1912 : 0xFFFFD27A);
            final Drawable cardRing = Edition.TV_LOOK ? TvFocus.ring(card, dpx(12)) : fRing;
            card.setOnFocusChangeListener((v, focused) -> {
                v.setForeground(focused ? cardRing : null);
                M.animateFocus(v, focused ? 1.06f : 1f, focused ? 8f : 0f);
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / 3), GridLayout.spec(i % 3));
            lp.width = dpx(176);
            lp.height = dpx(99);
            lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            rg.addView(card, lp);
        }
        box.addView(rg);

        AlertDialog dialog = new AlertDialog.Builder(home).setView(box).create();
        holder[0] = dialog;
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dpx(620), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        box.post(() -> {
            if (rg.getChildCount() > 0) rg.getChildAt(0).requestFocus();
        });
    }

    private String ramStatusText() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) home.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                long availMb = mi.availMem / (1024L * 1024L);
                long totalMb = mi.totalMem / (1024L * 1024L);
                return Lang.t("الذاكرة المتاحة: ") + availMb + " / " + totalMb + " MB";
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    // ================================================================ S3: Luxury 3-Column Editorial Stage (Default Layout)

    private void buildLuxuryViewsIfNeeded() {
        if (luxuryQuranCard != null) return;

        // 4.9.0: 4.7's brand, «۞  سارة هوم» at 22; the ۞ is its own view so it can tell about an update.
        luxuryBrandTitle = text(Lang.t("سارة هوم"), Edition.TV_LOOK ? 24f : 22f, theme.textPrimary, 700);
        luxuryBrandTitle.setGravity(Gravity.CENTER_VERTICAL);
        luxuryUpdateStar = text(Lang.t("۞"), 22f, theme.textPrimary, 700);
        luxuryUpdateStar.setGravity(Gravity.CENTER);
        luxuryUpdateStar.setId(View.generateViewId());
        luxuryUpdateStar.setClickable(true);
        luxuryUpdateStar.setFocusable(false);
        luxuryUpdateStar.setOnClickListener(v -> {
            if (TvUpdater.updateWaiting(home)) TvUpdater.checkNow(home, home.prefs);
        });
        TvFocus.decorate(luxuryUpdateStar, px(999), TvFocus.SCALE_MAX);
        luxuryUpdateStar.setFocusable(false); // decorate made it focusable: only while an update waits (refreshUpdateStar)

        luxuryCenterMeta = text("", Edition.TV_LOOK ? 15f : 16.5f, theme.textPrimary, 700); // 4.9.1-tv: a little larger
        luxuryCenterMeta.setSingleLine(true); // 4.11.1-tv: one line always (two in English pushed the home down)
        luxuryCenterMeta.setEllipsize(TextUtils.TruncateAt.END);
        fit(luxuryCenterMeta);
        luxuryCenterMeta.setGravity(Gravity.CENTER);

        // 4.11.4-tv: the glass tab bar (the owner's «TabBar»): a word under each icon and a glass lens on the button
        // the remote is on. TV_LOOK keeps its own capsule.
        luxuryTopCapsule = Edition.TV_LOOK ? new LinearLayout(home) : new GlassTabBar(home);
        luxuryTopCapsule.setOrientation(LinearLayout.HORIZONTAL);
        luxuryTopCapsule.setGravity(Gravity.CENTER_VERTICAL);
        luxuryTopCapsule.setPadding(px(Edition.TV_LOOK ? 6 : 5), px(Edition.TV_LOOK ? 3 : 4), px(Edition.TV_LOOK ? 6 : 5), px(Edition.TV_LOOK ? 3 : 4));
        if (luxuryTopCapsule instanceof GlassTabBar) {
            ((GlassTabBar) luxuryTopCapsule).setMoveMs(SaraTvMotion.reduceMotion(home) ? 0L : TvBackdrops.Metrics.FOCUS_ANIM_MS);
        }
        luxuryTopCapsule.setClipChildren(false);

        luxuryTopBtns.clear();
        luxuryTopIcons.clear();
        luxuryTopGlyphIds.clear();
        luxuryTopWords.clear();
        View luxDayNight = makeLuxuryTopIcon(Glyphs.SPARK, Lang.t("التبديل بين الوضع الليلي والنهاري"),
                v -> CarUi.coinFlip(v, this::toggleDayNightQuick));
        luxDayNight.setOnLongClickListener(v -> {
            home.prefs.edit().putString(TvBackdrops.PREF_DAY_NIGHT_MODE, "auto").apply();
            theme = TvBackdrops.byId(TvBackdrops.resolveThemeId(home.prefs, System.currentTimeMillis()));
            applyBackdropTheme();
            refreshMatches();
            appsChanged();
            Toast.makeText(home, Lang.t("التبديل التلقائي: ليلي من المغرب حتى الفجر"), Toast.LENGTH_SHORT).show();
            return true;
        });
        View luxWifi = makeLuxuryTopIcon(Glyphs.WIFI, Lang.t("الشبكة"), v -> launchSystemIntent(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SETTINGS));
        View luxSettings = makeLuxuryTopIcon(Glyphs.SETTINGS, Lang.t("الإعدادات"), v -> home.startActivity(new Intent(home, SettingsActivity.class)));
        View luxMenu = makeLuxuryTopIcon(Glyphs.APPS, Lang.t("القائمة السريعة"), v -> openQuickMenu());
        View luxApps = makeLuxuryTopIcon(Glyphs.ARRANGE, Lang.t("التطبيقات"), v -> openAllAppsModal(deduplicate(home.tvApps())));
        // 4.9.1-tv: the TV's sources (HDMI...), as 4.5.6-tv had them
        View luxSources = makeLuxuryTopIcon(Glyphs.INPUT, Lang.t("مصادر التلفاز"), v -> openSourcesDialog());
        luxuryTopBtns.add(luxApps);
        luxuryTopBtns.add(luxSources);
        luxuryTopBtns.add(luxDayNight);
        luxuryTopBtns.add(luxWifi);
        luxuryTopBtns.add(luxSettings);
        luxuryTopBtns.add(luxMenu);

        // ---- Column 1: the Quran player (4.12.0-tv: the car's player of 4.8.4-car, for the remote) ----
        // Top to bottom: the mode pills «سور | إذاعات | FM» on a bar whose gold lens slides to the mode playing; what
        // plays now (the reciter or the station large, the surah or «● مباشر» under it); previous / the disc with play /
        // next; the wave; elapsed | bar | remaining (a surah) or the live state / the wird; the tools: favourite,
        // library, sleep timer, save the surah. The 4.7 disc, wave, colours and gold stay. Every row keeps one height.
        luxuryQuranCard = new LinearLayout(home);
        luxuryQuranCard.setOrientation(LinearLayout.VERTICAL);
        luxuryQuranCard.setGravity(Gravity.CENTER_HORIZONTAL);
        luxuryQuranCard.setPadding(px(14), px(10), px(14), px(8));
        luxuryQuranCard.setClipChildren(false);

        // 1. Mode pills
        luxuryModeBar = new GlassTabBar(home);
        luxuryModeBar.setOrientation(LinearLayout.HORIZONTAL);
        luxuryModeBar.setGravity(Gravity.CENTER);
        luxuryModeBar.setClipChildren(false);
        luxuryModeBar.setPadding(px(2), px(1), px(2), px(1));
        luxuryModeBar.setMoveMs(SaraTvMotion.reduceMotion(home) ? 0L : 190L);
        luxuryModePills.clear();
        final int[] pillModes = {QuranTvPlayer.MODE_SURAH, QuranTvPlayer.MODE_RADIO, QuranTvPlayer.MODE_FM};
        final String[] pillWords = {Lang.t("سور"), Lang.t("إذاعات"), "FM"};
        for (int i = 0; i < pillModes.length; i++) {
            final int m = pillModes[i];
            TextView pill = text(pillWords[i], 12.5f, theme.textPrimary, 700);
            pill.setGravity(Gravity.CENTER);
            pill.setSingleLine(true);
            pill.setFocusable(true);
            pill.setClickable(true);
            pill.setId(View.generateViewId());
            pill.setContentDescription(pillWords[i]);
            pill.setOnClickListener(v -> {
                CarUi.squash(v);
                if (quran.mode() != m) quran.setMode(m, false);
                updateLuxuryQuranCard();
            });
            pill.setMinWidth(px(62));
            pill.setPadding(px(10), 0, px(10), 0);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-2, px(24));
            pLp.setMargins(px(2), 0, px(2), 0);
            luxuryModeBar.addView(pill, pLp);
            luxuryModePills.add(pill);
        }
        luxuryQuranCard.addView(luxuryModeBar, new LinearLayout.LayoutParams(-2, px(26)));

        // 2. Now playing: the reciter or the station, large; the surah, or «● مباشر», under it.
        luxuryQuranTitle = text(Lang.t("القرآن الكريم"), 18f, theme.textPrimary, 700);
        luxuryQuranTitle.setGravity(Gravity.CENTER);
        luxuryQuranTitle.setSingleLine(true);
        fit(luxuryQuranTitle);
        luxuryQuranTitle.setPadding(0, px(4), 0, 0);
        luxuryQuranCard.addView(luxuryQuranTitle, new LinearLayout.LayoutParams(-1, px(30)));
        luxuryQuranSub = text(Lang.t("إذاعة القرآن الكريم"), 13.5f, theme.textSecondary, 700);
        luxuryQuranSub.setGravity(Gravity.CENTER);
        luxuryQuranSub.setSingleLine(true);
        luxuryQuranSub.setEllipsize(TextUtils.TruncateAt.END);
        luxuryQuranCard.addView(luxuryQuranSub, new LinearLayout.LayoutParams(-1, px(22)));

        // The station's own logo: on the disc while an FM station plays.
        luxuryStationLogo = new ImageView(home);
        luxuryStationLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        luxuryStationLogo.setPadding(px(3), px(3), px(3), px(3));
        GradientDrawable logoBg = new GradientDrawable();
        logoBg.setShape(GradientDrawable.OVAL);
        logoBg.setColor(0xFFFFFFFF);
        logoBg.setStroke(px(1), 0x66F0C66E);
        luxuryStationLogo.setBackground(logoBg);
        luxuryStationLogo.setClipToOutline(true);
        luxuryStationLogo.setAlpha(0f);
        luxuryStationLogo.setFocusable(false);
        luxuryStationLogo.setContentDescription(Lang.t("الإذاعات"));
        luxuryStationLogo.setOnClickListener(v -> RadioPage.open(this));
        // 4.7's radio door is replaced by the «FM» pill; kept off the screen for the morph code.
        luxuryRadioDoor = new ImageView(home);

        // 3. Previous / the disc with play / next. In Arabic «التالي» is on the left and «السابق» on the right (the row
        // is right to left), and each arrow points the way it goes.
        LinearLayout discRow = new LinearLayout(home);
        discRow.setOrientation(LinearLayout.HORIZONTAL);
        discRow.setGravity(Gravity.CENTER);
        discRow.setClipChildren(false);
        boolean rtlRow = Lang.dir() == View.LAYOUT_DIRECTION_RTL;
        View qPrevBtn = makeQuranStepBtn(rtlRow ? Glyphs.NEXT : Glyphs.PREV, Lang.t("السابق"), v -> {
            stepQuran(false);
            updateLuxuryQuranCard();
        });
        discRow.addView(qPrevBtn, new LinearLayout.LayoutParams(px(42), px(42)));

        FrameLayout discStage = new FrameLayout(home);
        discStage.setClipChildren(false);
        luxuryRosette = new TvBackdrops.RosetteDiscView(home);
        cardFmTexts = quran.mode() == QuranTvPlayer.MODE_FM;
        luxuryRosette.setMorph(cardFmTexts ? 1f : 0f);
        luxuryRosette.morphListener = m -> {
            boolean fm = m >= 0.5f;
            if (fm != cardFmTexts) {
                cardFmTexts = fm;
                applyQuranCardWords();
            }
            quranCardMorph(m);
        };
        discStage.addView(luxuryRosette, new FrameLayout.LayoutParams(px(108), px(108), Gravity.CENTER));

        luxuryQuranPlayBtn = text("▶", 18f, 0xFFFFFBF2, 700);
        luxuryQuranPlayBtn.setId(View.generateViewId());
        luxuryQuranPlayBtn.setGravity(Gravity.CENTER);
        luxuryQuranPlayBtn.setFocusable(true);
        luxuryQuranPlayBtn.setClickable(true);
        luxuryQuranPlayBtn.setOnClickListener(v -> {
            playPress(v);
            quran.togglePlayPause();
            updateLuxuryQuranCard();
        });
        luxuryQuranPlayBtn.setOnLongClickListener(v -> {
            library.openRadial(v);
            return true;
        });
        focusGrow(luxuryQuranPlayBtn, 1.12f, px(25), false);
        discStage.addView(luxuryQuranPlayBtn, new FrameLayout.LayoutParams(px(50), px(50), Gravity.CENTER));
        discStage.addView(luxuryStationLogo, new FrameLayout.LayoutParams(px(30), px(30), Gravity.TOP | Gravity.END));
        LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(px(116), px(112));
        dsLp.setMargins(px(6), 0, px(6), 0);
        discRow.addView(discStage, dsLp);

        View qNextBtn = makeQuranStepBtn(rtlRow ? Glyphs.PREV : Glyphs.NEXT, Lang.t("التالي"), v -> {
            stepQuran(true);
            updateLuxuryQuranCard();
        });
        discRow.addView(qNextBtn, new LinearLayout.LayoutParams(px(42), px(42)));
        // The disc's row takes any extra height, so the pills stay at the top and the tools at the bottom.
        discRow.setMinimumHeight(px(108));
        luxuryQuranCard.addView(discRow, new LinearLayout.LayoutParams(-1, 0, 1f));

        // The sound wave: breathes while the Quran or a radio plays.
        luxuryWave = new TvBackdrops.WaveView(home);
        LinearLayout.LayoutParams waveLp = new LinearLayout.LayoutParams(px(176), px(18));
        waveLp.gravity = Gravity.CENTER_HORIZONTAL;
        luxuryQuranCard.addView(luxuryWave, waveLp);

        // 4. Elapsed | bar | remaining for a surah; the live state or the wird's chip otherwise.
        FrameLayout barSlot = new FrameLayout(home);
        luxuryBarRow = new LinearLayout(home);
        luxuryBarRow.setOrientation(LinearLayout.HORIZONTAL);
        luxuryBarRow.setGravity(Gravity.CENTER_VERTICAL);
        luxuryElapsed = text("", 10.5f, theme.textSecondary, 600);
        luxuryElapsed.setGravity(Gravity.CENTER);
        luxuryElapsed.setSingleLine(true);
        luxuryBarRow.addView(luxuryElapsed, new LinearLayout.LayoutParams(px(46), -2));
        luxuryQuranBar = new CarUi.RecitationBar(home);
        luxuryQuranBar.setOnSeek(fraction -> {
            int d = quran.durationMs();
            if (d > 0) quran.seekTo(Math.round(d * fraction));
        });
        luxuryBarRow.addView(luxuryQuranBar, new LinearLayout.LayoutParams(0, px(22), 1f));
        luxuryRemain = text("", 10.5f, theme.textSecondary, 600);
        luxuryRemain.setGravity(Gravity.CENTER);
        luxuryRemain.setSingleLine(true);
        luxuryBarRow.addView(luxuryRemain, new LinearLayout.LayoutParams(px(46), -2));
        barSlot.addView(luxuryBarRow, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        luxuryWirdChip = text("", 13f, theme.textPrimary, 700);
        luxuryWirdChip.setGravity(Gravity.CENTER);
        luxuryWirdChip.setSingleLine(true);
        luxuryWirdChip.setEllipsize(TextUtils.TruncateAt.END);
        luxuryWirdChip.setPadding(px(12), px(3), px(12), px(3));
        luxuryWirdChip.setFocusable(true);
        luxuryWirdChip.setClickable(true);
        barSlot.addView(luxuryWirdChip, new FrameLayout.LayoutParams(px(212), -2, Gravity.CENTER));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, px(30));
        wLp.topMargin = px(1);
        wLp.bottomMargin = px(2);
        luxuryQuranCard.addView(barSlot, wLp);

        // 5. The tools: favourite, library, sleep timer, save the surah.
        LinearLayout tools = new LinearLayout(home);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER);
        tools.setClipChildren(false);
        luxuryQuranTools.clear();

        luxuryQuranStar = text("☆", 19f, theme.gold, 700);
        luxuryQuranStar.setGravity(Gravity.CENTER);
        luxuryStarBtn = quranTool(tools, luxuryQuranStar, Lang.t("المفضلة"), v -> {
            boolean added = quran.toggleCurrentFavorite();
            favouriteChanged();
            Toast.makeText(home, added ? Lang.t("تمت الإضافة إلى المفضلة ★") : Lang.t("تمت الإزالة من المفضلة"), Toast.LENGTH_SHORT).show();
        });

        luxuryLibIcon = new ImageView(home);
        luxuryLibIcon.setImageDrawable(new Glyphs(Glyphs.APPS, theme.gold, px(18)));
        luxuryQuranSwitchBtn = quranTool(tools, luxuryLibIcon, Lang.t("القراء والإذاعات"), v -> {
            if (quran.mode() == QuranTvPlayer.MODE_FM) {
                RadioPage.open(this);
            } else {
                library.open(quran.mode() == QuranTvPlayer.MODE_RADIO ? QuranLibrary.TAB_RADIOS : QuranLibrary.TAB_RECITERS);
            }
        });
        luxuryQuranSwitchBtn.setId(View.generateViewId());

        luxurySleepIcon = new ImageView(home);
        luxurySleepIcon.setImageDrawable(new Glyphs(Glyphs.TIMER, theme.gold, px(18)));
        luxurySleepBtn = quranTool(tools, luxurySleepIcon, Lang.t("مؤقت الإيقاف"), v -> openSleepTimer());
        luxurySleepBadge = text("", 9f, 0xFF141008, 700);
        luxurySleepBadge.setGravity(Gravity.CENTER);
        luxurySleepBadge.setSingleLine(true);
        luxurySleepBadge.setPadding(px(4), 0, px(4), 0);
        luxurySleepBadge.setVisibility(View.GONE);
        ((FrameLayout) luxurySleepBtn.getParent()).addView(luxurySleepBadge,
                new FrameLayout.LayoutParams(-2, px(15), Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        luxurySaveRing = new CarUi.SaveRing(home);
        luxurySaveBtn = quranTool(tools, luxurySaveRing, Lang.t("حفظ السورة"), v -> saveCurrentSurah());

        luxuryQuranCard.addView(tools, new LinearLayout.LayoutParams(-1, px(44)));
        quranCardMorph(cardFmTexts ? 1f : 0f); // the logo, as the card opens

        // ---- Column 2: Center Matches Header + Scroll Container ----
        luxuryCenterCol = new LinearLayout(home);
        luxuryCenterCol.setOrientation(LinearLayout.VERTICAL);
        luxuryCenterCol.setGravity(Gravity.CENTER_HORIZONTAL);
        luxuryCenterCol.setClipChildren(true);
        luxuryCenterCol.setClipToPadding(true);

        luxuryMatchesHead = text(Lang.t("المباريات القادمة"), 20f, theme.textPrimary, 700);
        luxuryMatchesHead.setGravity(Gravity.CENTER);

        // ---- Column 3: prayer times and news in rows (4.6.1-car): the five prayers across the top, the news under them ----
        luxuryPrayerNewsCard = new LinearLayout(home);
        luxuryPrayerNewsCard.setId(View.generateViewId());
        luxuryPrayerNewsCard.setOrientation(LinearLayout.VERTICAL);
        luxuryPrayerNewsCard.setPadding(px(14), px(12), px(14), px(12));
        luxuryPrayerNewsCard.setFocusable(true);
        luxuryPrayerNewsCard.setClickable(true);
        luxuryPrayerNewsCard.setOnClickListener(v -> openPrayerNewsModal());
        focusGrow(luxuryPrayerNewsCard, 1.035f, px(22), false);

        // The head: the title, and in the corner where the Quran card keeps its star, the speaker («اسمع الأخبار»).
        luxuryPrayerTitle = text(Lang.t("مواقيت الصلاة والأخبار"), 16.5f, theme.textPrimary, 700);
        luxuryPrayerTitle.setGravity(Gravity.CENTER);
        FrameLayout pnHead = new FrameLayout(home);
        pnHead.addView(luxuryPrayerTitle, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        luxuryNewsSpeaker = new ImageView(home);
        luxuryNewsSpeaker.setScaleType(ImageView.ScaleType.CENTER);
        luxuryNewsSpeaker.setContentDescription(Lang.t("اسمع الأخبار"));
        luxuryNewsSpeaker.setClickable(true);
        luxuryNewsSpeaker.setFocusable(true);
        luxuryNewsSpeaker.setVisibility(View.INVISIBLE);
        luxuryNewsSpeaker.setOnClickListener(v -> {
            CarUi.pulse(v);
            toggleNewsVoice();
        });
        pnHead.addView(luxuryNewsSpeaker, new FrameLayout.LayoutParams(px(30), px(30), Gravity.END | Gravity.CENTER_VERTICAL));
        pnHead.setPadding(0, 0, 0, px(4));
        luxuryPrayerNewsCard.addView(pnHead, new LinearLayout.LayoutParams(-1, -2));

        luxuryWeatherFoot = text("", 13f, theme.textPrimary, 700);
        // One line that shrinks to fit (down to 10) so the town and the temperature are not cut off ("الريا...").
        luxuryWeatherFoot.setMaxLines(1);
        luxuryWeatherFoot.setEllipsize(TextUtils.TruncateAt.END);
        float sp = scale * home.getResources().getDisplayMetrics().scaledDensity;
        luxuryWeatherFoot.setAutoSizeTextTypeUniformWithConfiguration(
                Math.round(10f * sp), Math.max(Math.round(10f * sp) + 1, Math.round(13f * sp)), 1, TypedValue.COMPLEX_UNIT_PX);
        luxuryWeatherFoot.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        LinearLayout.LayoutParams wfLp = new LinearLayout.LayoutParams(-2, px(24));
        wfLp.gravity = Gravity.END;
        wfLp.setMarginEnd(px(8));
        wfLp.bottomMargin = px(6);
        luxuryPrayerNewsCard.addView(luxuryWeatherFoot, wfLp);
        if (!NEWS_ON) {
            // 4.12.1-tv: today's weather with the prayers: rain, wind and humidity under the temperature.
            luxuryWeatherFoot.setGravity(Gravity.CENTER);
            wfLp.width = -1; // the line shrinks to fit (auto-size needs a fixed width)
            wfLp.gravity = Gravity.CENTER_HORIZONTAL;
            wfLp.setMarginEnd(0);
            wfLp.height = px(26);
            wfLp.bottomMargin = px(4);
            luxuryWeatherStats = new LinearLayout(home);
            luxuryWeatherStats.setOrientation(LinearLayout.HORIZONTAL);
            luxuryWeatherStats.setBaselineAligned(false);
            String[] heads = {Lang.t("المطر"), Lang.t("الرياح"), Lang.t("الرطوبة")};
            for (int i = 0; i < 3; i++) {
                LinearLayout cell = new LinearLayout(home);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                TextView v = text("—", 13f, theme.textPrimary, 700);
                v.setSingleLine(true);
                v.setGravity(Gravity.CENTER);
                fit(v);
                TextView h = text(heads[i], 10f, theme.textSecondary, 600);
                h.setSingleLine(true);
                h.setGravity(Gravity.CENTER);
                cell.addView(v, new LinearLayout.LayoutParams(-1, -2));
                cell.addView(h, new LinearLayout.LayoutParams(-1, -2));
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (i > 0) sLp.setMarginStart(px(4));
                luxuryWeatherStats.addView(cell, sLp);
                luxuryWeatherValues[i] = v;
                luxuryWeatherHeads[i] = h;
            }
            LinearLayout.LayoutParams wsLp = new LinearLayout.LayoutParams(-1, px(40));
            wsLp.bottomMargin = px(8);
            luxuryPrayerNewsCard.addView(luxuryWeatherStats, wsLp);
        }

        // The day as one line: from the dawn prayer on the right to the night prayer on the left.
        luxuryPrayersCol = new LinearLayout(home);
        luxuryPrayersCol.setOrientation(LinearLayout.HORIZONTAL);
        luxuryPrayersCol.setBaselineAligned(false);
        luxuryPrayerNewsCard.addView(luxuryPrayersCol, new LinearLayout.LayoutParams(-1, px(62)));

        luxuryVDiv = new View(home);
        luxuryVDiv.setBackgroundColor(theme.light ? 0x24000000 : 0x2EFFFFFF);
        LinearLayout.LayoutParams hdLp = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        hdLp.setMargins(px(6), px(7), px(6), px(5));
        luxuryPrayerNewsCard.addView(luxuryVDiv, hdLp);

        // The news: one headline in full, its source and age; the two rings and the dots under it.
        luxuryNewsBox = new LinearLayout(home);
        luxuryNewsBox.setOrientation(LinearLayout.VERTICAL);
        luxuryNewsBox.setClickable(true);
        luxuryNewsBox.setOnClickListener(v -> newsTapped());
        LinearLayout newsRow = new LinearLayout(home);
        newsRow.setOrientation(LinearLayout.HORIZONTAL);
        newsRow.setGravity(Gravity.CENTER_VERTICAL);
        luxuryNewsHead = text(Lang.t("آخر الأخبار"), 12f, theme.gold, 700);
        newsRow.addView(luxuryNewsHead, new LinearLayout.LayoutParams(0, -2, 1f));
        luxuryNewsChip = text("", 9.5f, theme.textPrimary, 700);
        luxuryNewsChip.setSingleLine(true);
        luxuryNewsChip.setGravity(Gravity.CENTER);
        luxuryNewsChip.setPadding(px(8), px(1), px(8), px(1));
        luxuryNewsChip.setTextDirection(View.TEXT_DIRECTION_RTL);
        newsRow.addView(luxuryNewsChip, new LinearLayout.LayoutParams(-2, -2));
        luxuryNewsAge = text("", 9.5f, theme.textSecondary, 600);
        luxuryNewsAge.setSingleLine(true);
        LinearLayout.LayoutParams ageLp = new LinearLayout.LayoutParams(-2, -2);
        ageLp.setMarginStart(px(6));
        newsRow.addView(luxuryNewsAge, ageLp);
        luxuryNewsBox.addView(newsRow, new LinearLayout.LayoutParams(-1, -2));

        luxuryNewsBody = text(Lang.t("جارٍ تحميل الأخبار..."), 13.5f, theme.textPrimary, 700);
        luxuryNewsBody.setMaxLines(4);
        luxuryNewsBody.setLineSpacing(px(2), 1f);
        luxuryNewsBody.setEllipsize(TextUtils.TruncateAt.END);
        luxuryNewsBody.setGravity(Gravity.TOP | Gravity.START);
        luxuryNewsBody.setPadding(0, px(6), 0, 0);
        luxuryNewsBox.addView(luxuryNewsBody, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout ctl = new LinearLayout(home);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER);
        luxuryNewsPrev = newsRing(Glyphs.CHEVRON_RIGHT, Lang.t("الخبر السابق"), v -> stepNews(-1));
        ctl.addView(luxuryNewsPrev, new LinearLayout.LayoutParams(px(26), px(26)));
        luxuryNewsDots = new CarUi.WormDots(home);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(px(52), px(8));
        dLp.setMargins(px(10), 0, px(10), 0);
        ctl.addView(luxuryNewsDots, dLp);
        luxuryNewsNext = newsRing(Glyphs.CHEVRON_LEFT, Lang.t("الخبر التالي"), v -> stepNews(1));
        ctl.addView(luxuryNewsNext, new LinearLayout.LayoutParams(px(26), px(26)));
        luxuryNewsBox.addView(ctl, new LinearLayout.LayoutParams(-1, -2));
        swipeNews(luxuryNewsBox);
        luxuryPrayerNewsCard.addView(luxuryNewsBox, new LinearLayout.LayoutParams(-1, 0, 1f));
        if (!NEWS_ON) {
            // 4.12.1-tv: the news is gone; the five prayers take the card as rows.
            luxuryPrayerTitle.setText(Lang.t("مواقيت الصلاة"));
            luxuryVDiv.setVisibility(View.GONE);
            luxuryNewsBox.setVisibility(View.GONE);
            luxuryNewsSpeaker.setVisibility(View.GONE);
            luxuryNewsSpeaker.setFocusable(false);
            luxuryPrayersCol.setOrientation(LinearLayout.VERTICAL);
            luxuryPrayersCol.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        } else if (Edition.TV_LOOK) splitPrayerAndNews();
        wireCardControlsForRemote();
    }

    LinearLayout luxuryPrayerPanel;
    /** 4.12.1-tv: the three cells of today's weather under the temperature (rain, wind, humidity). */
    LinearLayout luxuryWeatherStats;
    final TextView[] luxuryWeatherValues = new TextView[3];
    final TextView[] luxuryWeatherHeads = new TextView[3];
    LinearLayout luxuryNewsPanel;

    /**
     * 4.8.1-tv: the prayers and the news as two cards, one over the other, instead of one card with a line between
     * (owner's photo: the news squeezed into the prayer card). The outer view stays the focusable unit, so the remote
     * and the router behave as before; it only stops drawing a card of its own ({@link #styleSplitPanels()}).
     */
    private void splitPrayerAndNews() {
        luxuryPrayerTitle.setText(Lang.t("مواقيت الصلاة"));
        luxuryVDiv.setVisibility(View.GONE);
        luxuryPrayerPanel = new LinearLayout(home);
        luxuryPrayerPanel.setOrientation(LinearLayout.VERTICAL);
        luxuryPrayerPanel.setPadding(px(14), px(12), px(14), px(12));
        luxuryNewsPanel = new LinearLayout(home);
        luxuryNewsPanel.setOrientation(LinearLayout.VERTICAL);
        luxuryNewsPanel.setPadding(px(14), px(10), px(14), px(10));
        java.util.ArrayList<View> kids = new java.util.ArrayList<>();
        for (int i = 0; i < luxuryPrayerNewsCard.getChildCount(); i++) kids.add(luxuryPrayerNewsCard.getChildAt(i));
        luxuryPrayerNewsCard.removeAllViews();
        for (View k : kids) {
            ViewGroup.LayoutParams lp = k.getLayoutParams();
            if (k == luxuryNewsBox) {
                TextView newsTitle = text(Lang.t("آخر الأخبار"), 15f, theme.textPrimary, 700);
                newsTitle.setGravity(Gravity.CENTER);
                luxuryNewsPanel.addView(newsTitle, new LinearLayout.LayoutParams(-1, -2));
                luxuryNewsPanel.addView(k, new LinearLayout.LayoutParams(-1, 0, 1f));
            } else if (k != luxuryVDiv) {
                luxuryPrayerPanel.addView(k, lp);
            }
        }
        luxuryPrayerNewsCard.setPadding(0, 0, 0, 0);
        luxuryPrayerNewsCard.addView(luxuryPrayerPanel, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, 0, 1f);
        nl.topMargin = px(12);
        luxuryPrayerNewsCard.addView(luxuryNewsPanel, nl);
    }

    /** 4.8.1-tv: moves the outer card's glass onto the two panels (called after every theme styling). */
    private void styleSplitPanels() {
        if (luxuryPrayerPanel == null || luxuryPrayerNewsCard == null) return;
        Drawable bg = luxuryPrayerNewsCard.getBackground();
        if (bg == null) return;
        luxuryPrayerNewsCard.setBackground(null);
        luxuryPrayerNewsCard.setElevation(0f);
        Drawable.ConstantState cs = bg.getConstantState();
        luxuryPrayerPanel.setBackground(bg);
        luxuryNewsPanel.setBackground(cs != null ? cs.newDrawable().mutate() : null);
    }

    /**
     * TV: the small controls inside the cards were touch targets in the car edition. Here each is reachable with the
     * D-pad (see handleLuxuryDpad) and shows the TV focus ring; the news swipe has the arrows as its remote twin, and
     * the recitation bar's drag has the remote's fast-forward / rewind keys.
     */
    private void wireCardControlsForRemote() {
        cardControls.clear();
        cardControls.addAll(luxuryQuranStepBtns);
        // 4.12.0-tv: the car player's pills and tools (the star, the door and the logo of the head are gone).
        cardControls.addAll(luxuryModePills);
        for (View t : quranTools()) cardControls.add(t);
        cardControls.add(luxuryWirdChip);
        cardControls.add(luxuryNewsSpeaker);
        cardControls.add(luxuryNewsPrev);
        cardControls.add(luxuryNewsNext);
        for (View v : luxuryQuranStepBtns) TvFocus.decorate(v, px(20), TvFocus.SCALE_MAX);
        for (View p : luxuryModePills) TvFocus.decorate(p, px(12), 1.08f);
        for (View t : quranTools()) TvFocus.decorate(t, px(999), TvFocus.SCALE_MAX);
        TvFocus.decorate(luxuryWirdChip, px(999), TvFocus.SCALE);
        TvFocus.decorate(luxuryNewsSpeaker, px(15), TvFocus.SCALE_MAX);
        TvFocus.decorate(luxuryNewsPrev, px(13), TvFocus.SCALE_MAX);
        TvFocus.decorate(luxuryNewsNext, px(13), TvFocus.SCALE_MAX);
        for (View v : cardControls) {
            if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
            View.OnFocusChangeListener shown = v.getOnFocusChangeListener();
            v.setOnFocusChangeListener((view, focused) -> {
                if (shown != null) shown.onFocusChange(view, focused);
                if (focused) {
                    lastFocusedId = view.getId();
                    lastFocusedTag = null;
                }
            });
        }
    }

    /** A ring like the Quran card's next and previous, smaller, with an arrow. */
    private FrameLayout newsRing(int glyph, String desc, View.OnClickListener click) {
        FrameLayout b = new FrameLayout(home);
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription(desc);
        ImageView iv = new ImageView(home);
        iv.setImageDrawable(new Glyphs(glyph, theme.gold, px(14)));
        b.addView(iv, new FrameLayout.LayoutParams(px(16), px(16), Gravity.CENTER));
        b.setBackground(glassBox(theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, px(13)));
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        return b;
    }

    /** Swiping the news sideways turns it, as the match pages turn. */
    private void swipeNews(View target) {
        final android.view.GestureDetector g = new android.view.GestureDetector(home, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(vx) < Math.abs(vy) * 1.5f || Math.abs(b.getX() - a.getX()) < px(24)) return false;
                // In a right-to-left card, a finger moving to the right brings the next item.
                stepNews(b.getX() > a.getX() ? 1 : -1);
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                newsTapped();
                return true;
            }
        });
        target.setOnTouchListener((v, e) -> g.onTouchEvent(e));
    }

    private void styleLuxuryCards() {
        styleLuxuryCardsOnly();
        styleSplitPanels(); // 4.8.1-tv
        TvFocus.lightTheme = theme.light;
        refreshUpdateStar();
    }

    /** 4.11.1-tv: a one-line text shrinks (down to 60 %) to fit its width instead of being cut. */
    static void fit(TextView t) {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        int max = Math.max(2, Math.round(t.getTextSize()));
        t.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1, Math.round(max * 0.6f)), max, 1,
                android.util.TypedValue.COMPLEX_UNIT_PX);
    }

    /** 4.11.1-tv: an Arabic name inside an English line, isolated so the line keeps its order. */
    static String iso(String s) {
        return Lang.EN ? "\u2068" + s + "\u2069" : s;
    }

    void handlerPost(Runnable r, long delayMs) {
        handler.postDelayed(r, delayMs);
    }

    void handlerRemove(Runnable r) {
        handler.removeCallbacks(r);
    }

    /**
     * 4.9.0: the ۞ by the brand. A newer published version (TvUpdater.peek, or the daily job's download): red, pulsing,
     * reachable with the remote (RIGHT from the first top button), OK opens the update. Otherwise 4.7's ۞ in the
     * brand's colour (none on the editorial theme, whose brand never had it).
     */
    void refreshUpdateStar() {
        if (luxuryUpdateStar == null) return;
        boolean waiting = TvUpdater.updateWaiting(home);
        luxuryUpdateStar.setFocusable(waiting);
        if (waiting) {
            luxuryUpdateStar.setVisibility(View.VISIBLE);
            luxuryUpdateStar.setTextColor(0xFFFF3B30);
            luxuryUpdateStar.setContentDescription(Lang.t("يتوفر تحديث لسارة هوم"));
            if (starPulse == null && !SaraTvMotion.reduceMotion(home)) {
                starPulse = android.animation.ObjectAnimator.ofPropertyValuesHolder(luxuryUpdateStar,
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.3f),
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.3f),
                        android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.55f));
                starPulse.setDuration(650L);
                starPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                starPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                starPulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                starPulse.start();
            }
        } else {
            stopStarPulse();
            luxuryUpdateStar.setTextColor(theme.textPrimary);
            luxuryUpdateStar.setContentDescription(null);
            luxuryUpdateStar.setVisibility(ed() || Edition.TV_LOOK ? View.GONE : View.VISIBLE);
            if (luxuryUpdateStar.isFocused()) restoreFocus();
        }
    }

    private void stopStarPulse() {
        if (starPulse != null) {
            starPulse.cancel();
            starPulse = null;
        }
        if (luxuryUpdateStar != null) {
            luxuryUpdateStar.setScaleX(1f);
            luxuryUpdateStar.setScaleY(1f);
            luxuryUpdateStar.setAlpha(1f);
        }
    }

    private void styleLuxuryCardsOnly() {
        if (luxuryQuranCard == null) return;
        if (ed()) {
            styleEditorialCards();
            return;
        }
        for (View v : new View[]{luxuryQuranCard, luxuryCenterCol, luxuryPrayerNewsCard}) {
            if (v != null) v.setElevation(0f);
        }
        luxuryBrandTitle.setText(Lang.t("سارة هوم"));
        int glassFill = theme.light ? 0xD8FFFDF8 : theme.glassBgStrong;
        int glassRim = theme.light ? 0xE6FFFFFF : theme.glassBorder;
        int quranTint = theme.light ? 0xCCFAF0DE : theme.glassBgStrong;
        luxuryQuranCard.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, quranTint, theme.light ? 0xCCE2C48C : theme.activePrayerBorder, px(22)));
        if (luxuryCenterCol != null) {
            int centerFill = theme.light ? 0xB8FFFDF8 : 0x660B1120;
            luxuryCenterCol.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, centerFill, glassRim, px(22)));
        }
        luxuryPrayerNewsCard.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, glassFill, glassRim, px(22)));
        if (luxuryTopCapsule != null) {
            luxuryTopCapsule.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme,
                    theme.light ? 0xB8FFFDF8 : 0x6E101829, theme.light ? 0xEEFFFFFF : 0x3DFFFFFF, px(999)));
        }
        luxuryBrandTitle.setTextColor(theme.textPrimary);
        luxuryCenterMeta.setTextColor(theme.textPrimary);
        luxuryMatchesHead.setTextColor(theme.textPrimary);
        if (luxuryQuranTitle != null) luxuryQuranTitle.setTextColor(theme.textPrimary);
        if (luxuryPrayerTitle != null) luxuryPrayerTitle.setTextColor(theme.textPrimary);
        if (luxuryVDiv != null) luxuryVDiv.setBackgroundColor(theme.light ? 0x24000000 : 0x2EFFFFFF);
        luxuryQuranSub.setTextColor(theme.textSecondary);
        styleQuranTools(theme.gold, theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, theme.textPrimary);
        for (int i = 0; i < luxuryQuranStepBtns.size() && i < luxuryQuranStepIcons.size() && i < luxuryQuranStepGlyphs.size(); i++) {
            luxuryQuranStepBtns.get(i).setBackground(glassBox(theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, px(20)));
            luxuryQuranStepIcons.get(i).setImageDrawable(new Glyphs(luxuryQuranStepGlyphs.get(i), theme.gold, px(18)));
        }
        luxuryNewsHead.setTextColor(theme.gold);
        luxuryNewsBody.setTextColor(theme.textPrimary);
        luxuryWeatherFoot.setTextColor(theme.textSecondary);
        luxuryNewsChip.setTextColor(theme.textPrimary);
        luxuryNewsChip.setBackground(glassBox(theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, px(999)));
        luxuryNewsAge.setTextColor(theme.textSecondary);
        for (FrameLayout ring : new FrameLayout[]{luxuryNewsPrev, luxuryNewsNext}) {
            ring.setBackground(glassBox(theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, px(13)));
            ((ImageView) ring.getChildAt(0)).setImageDrawable(new Glyphs(ring == luxuryNewsPrev ? Glyphs.CHEVRON_RIGHT : Glyphs.CHEVRON_LEFT,
                    theme.gold, px(14)));
        }
        styleNewsSpeaker();
        renderNews(false);
        refreshLuxuryTopIcons();
        if (luxuryRosette != null) luxuryRosette.setThemeColors(theme.light, theme.gold);
        if (luxuryWave != null) luxuryWave.setThemeColors(theme.light, theme.gold);
        if (luxuryQuranStar != null) luxuryQuranStar.setTextColor(theme.gold);
        if (luxuryRadioDoor != null) luxuryRadioDoor.setImageDrawable(new Glyphs(Glyphs.HOTSPOT, theme.gold, px(22)));
        if (luxuryQuranBar != null) luxuryQuranBar.setColors(theme.gold, theme.light ? 0x33000000 : 0x40FFFFFF);
        if (luxuryWirdChip != null) {
            luxuryWirdChip.setTextColor(theme.textPrimary);
            luxuryWirdChip.setBackground(glassBox(theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, px(999)));
        }
        updateLuxuryQuranCard();
        updateLuxuryInfoCard();
        renderNews(false);
    }

    /**
     * 4.7.0-car, warm editorial: the Quran card is the featured hero (bronze mesh, white words, frosted controls);
     * the matches and the prayers sit on porcelain; the top capsule is frosted glass; black only for the anchors.
     */
    private void styleEditorialCards() {
        final int ink = 0xFF020100;
        final int olive = 0xFF8A8B86;
        final int greige = 0xFFE4E5E0;
        final int onHero = 0xFFFFFFFF;
        final int onHeroSoft = 0xD9FFFFFF;
        final int heroGlass = 0x2EFFFFFF;
        final int heroRim = 0x59FFFFFF;

        luxuryQuranCard.setBackground(new TvBackdrops.MeshHeroDrawable(px(28)));
        luxuryQuranCard.setElevation(px(8));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            luxuryQuranCard.setOutlineAmbientShadowColor(0x66564940);
            luxuryQuranCard.setOutlineSpotShadowColor(0x55564940);
        }
        if (luxuryCenterCol != null) porcelain(luxuryCenterCol, 28);
        porcelain(luxuryPrayerNewsCard, 28);
        if (luxuryTopCapsule != null) {
            luxuryTopCapsule.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, 0x8CFCFCFC, 0xB3FFFFFF, px(999)));
        }

        luxuryBrandTitle.setText(editorialBrand());
        luxuryCenterMeta.setTextColor(ink); // 4.9.1-tv: the olive read faded (owner's photo)
        luxuryMatchesHead.setTextColor(ink);
        luxuryPrayerTitle.setTextColor(ink);
        luxuryVDiv.setBackgroundColor(0x1A070705);

        // The hero: white words over the bronze, frosted controls.
        luxuryQuranTitle.setTextColor(onHero);
        luxuryQuranSub.setTextColor(onHeroSoft);
        styleQuranTools(onHero, heroGlass, heroRim, onHero);
        for (int i = 0; i < luxuryQuranStepBtns.size() && i < luxuryQuranStepIcons.size() && i < luxuryQuranStepGlyphs.size(); i++) {
            luxuryQuranStepBtns.get(i).setBackground(glassBox(heroGlass, heroRim, px(20)));
            luxuryQuranStepIcons.get(i).setImageDrawable(new Glyphs(luxuryQuranStepGlyphs.get(i), onHero, px(18)));
        }
        luxuryQuranStar.setTextColor(onHero);
        luxuryRadioDoor.setImageDrawable(new Glyphs(Glyphs.HOTSPOT, onHero, px(22)));
        luxuryRosette.setThemeColors(false, 0xFFF6E7C8);
        luxuryWave.setThemeColors(false, 0xFFF6E7C8);
        luxuryQuranBar.setColors(onHero, 0x40FFFFFF);
        luxuryWirdChip.setTextColor(onHero);
        luxuryWirdChip.setBackground(glassBox(heroGlass, heroRim, px(999)));

        // The porcelain side: black words, greige pills, terracotta for the small accents.
        luxuryNewsHead.setTextColor(theme.gold);
        luxuryNewsBody.setTextColor(ink);
        luxuryWeatherFoot.setTextColor(olive);
        luxuryNewsChip.setTextColor(ink);
        luxuryNewsChip.setBackground(glassBox(greige, Color.TRANSPARENT, px(999)));
        luxuryNewsAge.setTextColor(0xFF9D9D9D);
        for (FrameLayout ring : new FrameLayout[]{luxuryNewsPrev, luxuryNewsNext}) {
            ring.setBackground(glassBox(greige, Color.TRANSPARENT, px(13)));
            ((ImageView) ring.getChildAt(0)).setImageDrawable(new Glyphs(ring == luxuryNewsPrev ? Glyphs.CHEVRON_RIGHT : Glyphs.CHEVRON_LEFT,
                    ink, px(14)));
        }
        styleNewsSpeaker();
        renderNews(false);
        refreshLuxuryTopIcons();
        updateLuxuryQuranCard();
        updateLuxuryInfoCard();
        renderNews(false);
    }

    /**
     * One frame of the change between the Quran and a radio (m: 0 the star, 1 the dial). The words fade out in the first
     * half and the new ones in during the second; the logo grows in with them. Nothing changes size.
     */
    void quranCardMorph(float m) {
        float a = Math.abs(1f - 2f * m);
        luxuryQuranTitle.setAlpha(a);
        luxuryQuranSub.setAlpha(a);
        int heroInk = ed() ? 0xFFFFFFFF : theme.textPrimary;
        luxuryWirdChip.setTextColor(withAlpha(heroInk, a));
        float l = Math.max(0f, (m - 0.5f) * 2f);
        luxuryStationLogo.setAlpha(l);
        luxuryStationLogo.setClickable(l > 0.5f);
        luxuryRadioDoor.setAlpha(Math.max(0f, (0.5f - m) * 2f));
        luxuryRadioDoor.setClickable(m < 0.5f);
        luxuryStationLogo.setScaleX(0.6f + 0.4f * l);
        luxuryStationLogo.setScaleY(0.6f + 0.4f * l);
    }

    /** 4.7.0-car: the warm editorial theme is on (porcelain cards, obsidian anchors, the bronze hero card). */
    private boolean ed() {
        return TvBackdrops.isEditorial(theme);
    }

    /** A porcelain card with an ultra-soft warm ambient shadow. */
    private void porcelain(View v, float radiusDp) {
        v.setBackground(glassBox(0xFFFCFCFC, 0x0D070705, px(radiusDp)));
        v.setElevation(px(5));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            v.setOutlineAmbientShadowColor(0x40564940);
            v.setOutlineSpotShadowColor(0x30564940);
        }
    }

    /** The brand in two tones: the muted olive-grey word, then the deep black one. */
    private CharSequence editorialBrand() {
        android.text.SpannableString sp = new android.text.SpannableString(Lang.t("سارة هوم"));
        sp.setSpan(new android.text.style.ForegroundColorSpan(0xFF8A8B86), 0, 4, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new android.text.style.ForegroundColorSpan(0xFF020100), 5, 8, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sp;
    }

    private static int withAlpha(int color, float a) {
        return ((int) (((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, a))) << 24) | (color & 0x00FFFFFF);
    }

    private void updateLuxuryQuranCard() {
        if (luxuryQuranCard == null) return;
        int st = quran.state();
        boolean playing = (st == QuranTvPlayer.STATE_PLAYING);
        boolean buffering = (st == QuranTvPlayer.STATE_BUFFERING);
        boolean fm = quran.mode() == QuranTvPlayer.MODE_FM;
        if (luxuryRosette != null && luxuryRosette.morph() != (fm ? 1f : 0f)) {
            // The star turns into the dial (or back) once, in 0.45 s, only when the card is on the screen.
            luxuryRosette.showDial(fm, luxuryQuranCard.isShown());
        }
        applyQuranCardWords();
        luxuryQuranPlayBtn.setText(playing ? "❚❚" : (buffering ? "…" : "▶"));
        int playBg = playing ? (theme.light ? 0xFF8A5B14 : 0xFFE5B54D) : (theme.light ? 0xFF5A4326 : 0xFF1F2A40);
        int playInk = (playing && !theme.light) ? 0xFF141008 : 0xFFFFFBF2;
        int playRim = 0xE6FFF3D1;
        if (ed()) {
            // The primary action: the obsidian button, porcelain when it plays.
            playBg = playing ? 0xFFFCFCFC : 0xFF070705;
            playInk = playing ? 0xFF070705 : 0xFFFFFFFF;
            playRim = 0x80FFFFFF;
        }
        luxuryQuranPlayBtn.setTextColor(playInk);
        luxuryQuranPlayBtn.setBackground(glassBox(playBg, playRim, px(25)));
        if (luxuryRosette != null) luxuryRosette.setSpinning(playing);
        if (luxuryWave != null) luxuryWave.setPlaying(playing);
        if (luxuryQuranStar != null) luxuryQuranStar.setText(quran.isCurrentFavorite() ? "★" : "☆");
        checkSleepEndOfSurah();
        updateRecitationBar();
        if (radioPage != null) radioPage.refresh();
        view.removeCallbacks(barTick);
        if (playing && quran.mode() == QuranTvPlayer.MODE_SURAH) {
            view.postDelayed(barTick, 2000);
        }
    }

    /**
     * The card's words for what plays now (car 4.8.1): the reciter or the station large, the surah under it, or
     * «● مباشر» with a red dot for a radio; the station's logo on the disc for an FM station. 4.12.0-tv: a change of
     * words slides in (the old fade up and out, the new rise in) instead of jumping.
     */
    private void applyQuranCardWords() {
        if (luxuryQuranCard == null) return;
        int mode = quran.mode();
        String title;
        String sub;
        boolean live;
        if (mode == QuranTvPlayer.MODE_FM) {
            RadioStations.Station st = quran.fmStation();
            title = st.name;
            sub = st.note;
            live = true;
            int logo = RadioStations.logo(home, st.id);
            if (logo != 0) {
                luxuryStationLogo.setImageResource(logo);
                luxuryStationLogo.setBackground(logoCircle(0xFFFFFFFF));
            } else {
                luxuryStationLogo.setImageDrawable(null);
                int[] c = RadioStations.COLORS[st.tab];
                luxuryStationLogo.setBackground(logoCircle(c[0]));
            }
        } else if (mode == QuranTvPlayer.MODE_RADIO) {
            title = quran.currentTitle();
            sub = "";
            live = true;
        } else {
            title = quran.currentReciter().name;
            sub = Lang.t("سورة ") + QuranTvPlayer.SURAHS[Math.max(0, Math.min(113, quran.surahNumber() - 1))];
            live = false;
        }
        CharSequence subLine;
        if (live) {
            String word = Lang.t("● مباشر");
            String line = sub == null || sub.isEmpty() ? word : word + " · " + Lang.t(sub);
            android.text.SpannableString sp = new android.text.SpannableString(line);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF4D5E), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            subLine = sp;
        } else {
            subLine = sub;
        }
        swapText(luxuryQuranTitle, title == null ? "" : title, 0L);
        swapText(luxuryQuranSub, subLine, 40L);
        if (luxuryQuranStar != null) luxuryQuranStar.setText(quran.isCurrentFavorite() ? "★" : "☆");
        stylePills();
        updateSaveState();
        updateSleepBadge();
        updateRecitationBar();
    }

    private final java.util.HashSet<TextView> swapping = new java.util.HashSet<>();

    /** 4.12.0-tv: new words slide up into place (the old ones lift away), only when they change and are on the screen. */
    private void swapText(final TextView t, final CharSequence now, long delay) {
        if (t == null) return;
        if (now.toString().contentEquals(t.getText())) {
            if (now instanceof android.text.Spanned) t.setText(now); // same words, the red dot kept
            return;
        }
        boolean morphing = luxuryRosette != null && luxuryRosette.morph() > 0f && luxuryRosette.morph() < 1f;
        if (!t.isShown() || morphing || SaraTvMotion.reduceMotion(home) || swapping.contains(t)) {
            // Off the screen, inside the star ↔ dial turn (which fades the words itself), or mid-swap: at once.
            if (swapping.remove(t)) {
                t.animate().cancel();
                t.setAlpha(morphing ? t.getAlpha() : 1f);
            }
            t.setText(now);
            t.setTranslationY(0f);
            return;
        }
        final float rise = px(6);
        swapping.add(t);
        t.animate().cancel();
        t.animate().translationY(-rise).alpha(0f).setStartDelay(delay).setDuration(110L)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> {
                    t.setText(now);
                    t.setTranslationY(rise);
                    t.animate().translationY(0f).alpha(1f)
                            .setStartDelay(0L).setDuration(220L)
                            .setInterpolator(TvBackdrops.Metrics.FOCUS_EASE)
                            .withEndAction(() -> swapping.remove(t)).start();
                }).start();
    }

    private GradientDrawable logoCircle(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        g.setStroke(px(1), 0x66F0C66E);
        return g;
    }

    /**
     * The bar with elapsed and remaining time while a surah plays or waits; otherwise the live state of a station or the
     * wird's suggestion in its place. 4.12.0-tv: the bar glides between two readings of the player (it jumped every
     * two seconds) and the bar and the chip cross-fade when one takes the other's place.
     */
    private void updateRecitationBar() {
        if (luxuryQuranBar == null) return;
        if (newsPausedQuran && newsVoice != null && newsVoice.speaking()) {
            // The news is read aloud: the recitation waits and carries on from its place after it.
            showBarOrChip(false);
            luxuryWirdChip.setText(quran.mode() == QuranTvPlayer.MODE_FM ? Lang.t("❚❚  تعود الإذاعة بعد النشرة") : Lang.t("❚❚  تُستأنف التلاوة بعد النشرة"));
            luxuryWirdChip.setOnClickListener(v -> newsVoice.stop());
            return;
        }
        boolean radioLive = quran.mode() == QuranTvPlayer.MODE_RADIO && (quran.isPlayingOrBuffering()
                || quran.state() == QuranTvPlayer.STATE_ERROR);
        if (quran.mode() == QuranTvPlayer.MODE_FM || radioLive) {
            // A station: no progress to show, only whether it is on the air.
            int st = quran.state();
            showBarOrChip(false);
            luxuryWirdChip.setText(st == QuranTvPlayer.STATE_PLAYING ? Lang.t("●  بث مباشر")
                    : st == QuranTvPlayer.STATE_BUFFERING ? Lang.t("…  يتصل بالإذاعة")
                    : st == QuranTvPlayer.STATE_ERROR ? Lang.t("يعيد الاتصال…") : Lang.t("▶  تشغيل الإذاعة"));
            luxuryWirdChip.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.togglePlayPause();
            });
            return;
        }
        boolean surah = quran.mode() == QuranTvPlayer.MODE_SURAH;
        boolean active = quran.isPlayingOrBuffering() || quran.isPaused();
        if (active) {
            showBarOrChip(true);
            luxuryQuranBar.shapeFor(surah ? quran.surahNumber() : 0);
            int d = quran.durationMs();
            int pos = quran.positionMs();
            glideBar(surah && d > 0 ? pos / (float) d : (surah ? 0f : -1f),
                    quran.state() == QuranTvPlayer.STATE_PLAYING && surah && d > 0 ? Math.min(2000f / d, 0.05f) : 0f);
            // Elapsed at the reading's start, remaining at its end (Arabic-Indic digits in Arabic, Western in English).
            luxuryElapsed.setText(surah && d > 0 ? home.localDigits(clock(pos)) : "");
            luxuryRemain.setText(surah && d > 0 ? "−" + home.localDigits(clock(Math.max(0, d - pos))) : "");
            return;
        }
        showBarOrChip(false);
        int[] stop = quran.lastStop();
        if (stop != null) {
            luxuryWirdChip.setText(Lang.t("▶ أكمل سورة ") + iso(QuranTvPlayer.SURAHS[stop[0] - 1]) + Lang.t(" من ") + home.localDigits(clock(stop[2])));
            luxuryWirdChip.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.resumeLastStop();
            });
        } else if (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.FRIDAY) {
            luxuryWirdChip.setText(Lang.t("▶ سورة الكهف · اليوم الجمعة"));
            luxuryWirdChip.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.selectSurah(18, true);
            });
        } else {
            luxuryWirdChip.setText(Lang.t("▶ الختمة: سورة ") + iso(QuranTvPlayer.SURAHS[quran.khatmaNext() - 1]) + " · "
                    + home.localDigits(quran.khatmaDone()) + Lang.t(" من ١١٤"));
            luxuryWirdChip.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.playKhatma();
            });
        }
    }

    /** 4.12.0-tv: the bar row or the chip, cross-fading (160 ms) when one replaces the other. */
    private void showBarOrChip(boolean bar) {
        View in = bar ? luxuryBarRow : luxuryWirdChip;
        View out = bar ? luxuryWirdChip : luxuryBarRow;
        if (!bar) {
            if (barGlide != null) barGlide.cancel();
            barShown = -1f;
        }
        if (in.getVisibility() == View.VISIBLE && out.getVisibility() != View.VISIBLE) return;
        boolean animate = luxuryQuranCard.isShown() && !SaraTvMotion.reduceMotion(home);
        boolean focusWasOut = out.hasFocus();
        out.animate().cancel();
        in.animate().cancel();
        out.setVisibility(View.GONE);
        out.setAlpha(1f);
        in.setVisibility(View.VISIBLE);
        if (animate) {
            in.setAlpha(0f);
            in.setScaleX(0.96f);
            in.animate().alpha(1f).scaleX(1f).setDuration(160L).setInterpolator(TvBackdrops.Metrics.FOCUS_EASE).start();
        }
        if (focusWasOut) {
            // The chip had the remote and went away: the play button takes it.
            luxuryQuranPlayBtn.requestFocus();
        }
    }

    /**
     * 4.12.0-tv: the bar moves to {@code to} and, while a surah plays, keeps moving at the reading's pace until the next
     * reading ({@code ahead}: how far it goes in the 2 s between them), so it advances smoothly instead of in steps.
     */
    private void glideBar(float to, float ahead) {
        if (barGlide != null) barGlide.cancel();
        if (to < 0f || SaraTvMotion.reduceMotion(home) || !luxuryQuranBar.isShown() || barShown < 0f
                || Math.abs(to - barShown) > 0.08f) {
            barShown = to;
            luxuryQuranBar.setProgress(to);
            if (to < 0f || ahead <= 0f || SaraTvMotion.reduceMotion(home)) return;
        }
        final float from = barShown;
        final float end = Math.min(1f, to + ahead);
        barGlide = android.animation.ValueAnimator.ofFloat(0f, 1f);
        barGlide.setDuration(ahead > 0f ? 2000L : 300L);
        barGlide.setInterpolator(new android.view.animation.LinearInterpolator());
        barGlide.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            // First catch up with the reading (the first sixth), then carry on at its pace.
            float v = f < 0.15f ? from + (to - from) * (f / 0.15f) : to + (end - to) * ((f - 0.15f) / 0.85f);
            barShown = ahead > 0f ? v : from + (to - from) * f;
            luxuryQuranBar.setProgress(barShown);
        });
        barGlide.start();
    }

    /** 1:23:10 or 23:10. */
    private static String clock(int ms) {
        int sec = Math.max(0, ms / 1000);
        int h = sec / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s) : String.format(Locale.US, "%d:%02d", m, s);
    }

    // ---------------------------------------------------------------- 4.12.0-tv: the car player's tools (4.8.4-car)

    /** The four tools the remote can reach, in reading order. */
    private View[] quranTools() {
        return new View[]{luxuryStarBtn, luxuryQuranSwitchBtn, luxurySleepBtn, luxurySaveBtn};
    }

    /** A tool of the card: a small glass circle in a quarter of the row; the circle is what the remote lands on. */
    private FrameLayout quranTool(LinearLayout row, View content, String desc, final View.OnClickListener click) {
        FrameLayout slot = new FrameLayout(home);
        slot.setClipChildren(false);
        FrameLayout face = new FrameLayout(home);
        face.setFocusable(true);
        face.setClickable(true);
        face.setId(View.generateViewId());
        face.setContentDescription(desc);
        face.setBackground(glassBox(theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, px(999)));
        face.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        boolean textual = content instanceof TextView;
        face.addView(content, textual ? new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
                : new FrameLayout.LayoutParams(px(22), px(22), Gravity.CENTER));
        slot.addView(face, new FrameLayout.LayoutParams(px(38), px(38), Gravity.CENTER));
        row.addView(slot, new LinearLayout.LayoutParams(0, -1, 1f));
        luxuryQuranTools.add(face);
        return face;
    }

    private void styleQuranTools(int ink, int glass, int rim, int text) {
        for (FrameLayout face : luxuryQuranTools) face.setBackground(glassBox(glass, rim, px(999)));
        if (luxuryLibIcon != null) luxuryLibIcon.setImageDrawable(new Glyphs(Glyphs.APPS, ink, px(18)));
        if (luxurySleepIcon != null) luxurySleepIcon.setImageDrawable(new Glyphs(Glyphs.TIMER, ink, px(18)));
        if (luxuryElapsed != null) luxuryElapsed.setTextColor(withAlpha(text, 0.8f));
        if (luxuryRemain != null) luxuryRemain.setTextColor(withAlpha(text, 0.8f));
        if (luxurySleepBadge != null) luxurySleepBadge.setBackground(glassBox(ed() ? 0xFFF6E7C8 : theme.gold, Color.TRANSPARENT, px(999)));
        stylePills();
    }

    /**
     * The mode pills: glass, the active one under the bar's gold lens. 4.12.0-tv: the lens slides (and stretches like a
     * drop) to the new mode instead of the gold jumping from one pill to the other.
     */
    private void stylePills() {
        if (luxuryModeBar == null) return;
        int mode = quran.mode();
        int[] modes = {QuranTvPlayer.MODE_SURAH, QuranTvPlayer.MODE_RADIO, QuranTvPlayer.MODE_FM};
        int gold = ed() ? 0xFFF6E7C8 : theme.gold;
        int ink = ed() ? 0xFFFFFFFF : theme.textPrimary;
        int glass = ed() ? 0x2EFFFFFF : (theme.light ? 0x249A6A1E : 0x29FFFFFF);
        int rim = ed() ? 0x59FFFFFF : theme.activePrayerBorder;
        luxuryModeBar.setBackground(glassBox(glass, rim, px(999)));
        luxuryModeBar.lensColors(gold, withAlpha(gold, 0.86f), withAlpha(0xFFFFFFFF, 0.55f), Math.max(1, px(1)), 0x59FFFFFF);
        TextView on = null;
        for (int i = 0; i < luxuryModePills.size() && i < modes.length; i++) {
            TextView p = luxuryModePills.get(i);
            boolean active = modes[i] == mode;
            p.setBackground(null);
            p.setTextColor(active ? 0xFF141008 : ink);
            if (active) on = p;
        }
        luxuryModeBar.focusOn(on);
    }

    /** 4.12.0-tv: the play button sinks a little and springs back, a ring of gold spreading from it. */
    private void playPress(View v) {
        if (SaraTvMotion.reduceMotion(home)) return;
        v.animate().cancel();
        v.animate().scaleX(0.86f).scaleY(0.86f).setDuration(80L).withEndAction(() ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(260L)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start()).start();
        if (luxuryRosette != null) {
            luxuryRosette.animate().cancel();
            luxuryRosette.setScaleX(1f);
            luxuryRosette.setScaleY(1f);
            luxuryRosette.animate().scaleX(1.06f).scaleY(1.06f).setDuration(120L).withEndAction(() ->
                    luxuryRosette.animate().scaleX(1f).scaleY(1f).setDuration(320L)
                            .setInterpolator(TvBackdrops.Metrics.FOCUS_EASE).start()).start();
        }
    }

    // ---- the sleep timer

    private final Runnable sleepTick = new Runnable() {
        @Override public void run() {
            if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
                sleepFire();
                return;
            }
            updateSleepBadge();
            if (sleepAt > 0) {
                long left = sleepAt - System.currentTimeMillis();
                handler.postDelayed(this, Math.max(1000L, Math.min(30000L, left)));
            }
        }
    };

    void openSleepTimer() {
        boolean on = sleepAt > 0 || sleepEndOfSurah;
        boolean surah = quran.mode() == QuranTvPlayer.MODE_SURAH;
        final List<String> items = new ArrayList<>();
        final List<Integer> choices = new ArrayList<>(); // minutes; -1 end of surah; 0 cancel
        for (int m : new int[]{15, 30, 60}) {
            items.add(m == 60 ? Lang.t("بعد ساعة") : Lang.t("بعد ") + home.localDigits(m) + Lang.t(" دقيقة"));
            choices.add(m);
        }
        if (surah) {
            items.add(Lang.t("عند نهاية السورة"));
            choices.add(-1);
        }
        if (on) {
            items.add(Lang.t("إلغاء المؤقت"));
            choices.add(0);
        }
        showTvListDialog(Lang.t("مؤقت الإيقاف: يتوقف التشغيل"), items.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> {
                    int c = choices.get(which);
                    handler.removeCallbacks(sleepTick);
                    sleepAt = 0;
                    sleepEndOfSurah = false;
                    if (c > 0) {
                        sleepAt = System.currentTimeMillis() + c * 60000L;
                        handler.postDelayed(sleepTick, 30000L);
                        Toast.makeText(home, Lang.t("يتوقف التشغيل ") + items.get(which), Toast.LENGTH_SHORT).show();
                    } else if (c < 0) {
                        sleepEndOfSurah = true;
                        sleepSurah = quran.surahNumber();
                        Toast.makeText(home, Lang.t("يتوقف التشغيل عند نهاية السورة"), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(home, Lang.t("أُلغي مؤقت الإيقاف"), Toast.LENGTH_SHORT).show();
                    }
                    updateSleepBadge();
                });
    }

    /** 4.13.0-tv: the sleep timer in words for design B's pill («إيقاف بعد ٣٠ د»), or null when it is off. */
    String sleepWord() {
        if (sleepAt > 0) {
            long mins = Math.max(1L, (sleepAt - System.currentTimeMillis() + 59999L) / 60000L);
            return Lang.t("إيقاف بعد ") + home.localDigits(String.valueOf(mins)) + Lang.t(" د");
        }
        return sleepEndOfSurah ? Lang.t("إيقاف عند نهاية السورة") : null;
    }

    private void sleepFire() {
        handler.removeCallbacks(sleepTick);
        sleepAt = 0;
        sleepEndOfSurah = false;
        quran.stop();
        updateSleepBadge();
        updateLuxuryQuranCard();
        Toast.makeText(home, Lang.t("أوقف المؤقت التشغيل"), Toast.LENGTH_SHORT).show();
    }

    /** The end-of-surah timer: the surah ended (another began, the mode changed) or the playback stopped. */
    private void checkSleepEndOfSurah() {
        if (!sleepEndOfSurah) return;
        if (quran.mode() != QuranTvPlayer.MODE_SURAH || quran.surahNumber() != sleepSurah) {
            sleepFire();
            return;
        }
        int d = quran.durationMs();
        if (d > 0 && quran.state() == QuranTvPlayer.STATE_PLAYING && quran.positionMs() >= d - 700) sleepFire();
    }

    private void updateSleepBadge() {
        if (stage != null) stage.minute();
        if (luxurySleepBadge == null) return;
        boolean was = luxurySleepBadge.getVisibility() == View.VISIBLE;
        if (sleepAt > 0) {
            long mins = Math.max(1L, (sleepAt - System.currentTimeMillis() + 59999L) / 60000L);
            luxurySleepBadge.setText(home.localDigits(String.valueOf(mins)));
            luxurySleepBadge.setVisibility(View.VISIBLE);
        } else if (sleepEndOfSurah) {
            luxurySleepBadge.setText(Lang.t("نهاية"));
            luxurySleepBadge.setVisibility(View.VISIBLE);
        } else {
            luxurySleepBadge.setVisibility(View.GONE);
        }
        if (!was && luxurySleepBadge.getVisibility() == View.VISIBLE && !SaraTvMotion.reduceMotion(home)) {
            // 4.12.0-tv: the badge pops in.
            luxurySleepBadge.setScaleX(0.4f);
            luxurySleepBadge.setScaleY(0.4f);
            luxurySleepBadge.animate().scaleX(1f).scaleY(1f).setDuration(260L)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
        }
    }

    // ---- save the surah (listen without the internet)

    private String saveKey() {
        return quran.currentReciter().server + "|" + quran.surahNumber();
    }

    private void updateSaveState() {
        if (luxurySaveBtn == null) return;
        boolean surah = quran.mode() == QuranTvPlayer.MODE_SURAH;
        luxurySaveBtn.setAlpha(surah ? 1f : 0.5f);
        if (!surah) {
            luxurySaveRing.setState(-2);
            return;
        }
        Integer running = cardDownloads.get(saveKey());
        luxurySaveRing.setState(running != null ? running
                : SurahDownloads.saved(home, quran.currentReciter().server, quran.surahNumber()) ? 100 : -2);
    }

    private void saveCurrentSurah() {
        if (quran.mode() != QuranTvPlayer.MODE_SURAH) {
            Toast.makeText(home, Lang.t("الحفظ للسور فقط"), Toast.LENGTH_SHORT).show();
            return;
        }
        final String server = quran.currentReciter().server;
        final int surah = quran.surahNumber();
        final String k = server + "|" + surah;
        if (cardDownloads.containsKey(k)) return;
        final String name = QuranTvPlayer.SURAHS[Math.max(0, Math.min(113, surah - 1))];
        if (SurahDownloads.saved(home, server, surah)) {
            Toast.makeText(home, Lang.t("محفوظة على الجهاز · ") + Lang.t("سورة ") + name, Toast.LENGTH_SHORT).show();
            return;
        }
        cardDownloads.put(k, 0);
        updateSaveState();
        home.background(() -> SurahDownloads.download(home, server, surah, percent -> home.runOnUiThread(() -> {
            if (percent < 0 || percent >= 100) {
                cardDownloads.remove(k);
            } else {
                cardDownloads.put(k, percent);
            }
            if (k.equals(saveKey()) && luxurySaveRing != null) luxurySaveRing.setState(percent);
            if (percent < 0) {
                Toast.makeText(home, Lang.t("تعذّر حفظ سورة ") + name, Toast.LENGTH_SHORT).show();
            }
        })));
    }

    /** ٦ The star of the card turns and beats once. */
    void favouriteChanged() {
        if (luxuryQuranStar != null) {
            luxuryQuranStar.setText(quran.isCurrentFavorite() ? "★" : "☆");
            CarUi.pulse(luxuryQuranStar);
        }
    }

    private int luxuryTopIconColor(int glyph, boolean focused) {
        if (!Edition.TV_LOOK) focused = false; // 4.11.4-tv: the lens shows the focus; the icon keeps its colour (Wi-Fi its state)
        if (ed() && !(glyph == Glyphs.WIFI && !focused)) return focused ? 0xFFFFFFFF : 0xFF020100;
        if (focused) {
            return theme.light ? 0xFFFFE599 : 0xFF0E111C;
        }
        if (glyph == Glyphs.WIFI) {
            // 4.9.1-tv: blue connected, amber connected without internet, red not connected
            int n = networkState();
            if (n == NET_NONE) return theme.light ? 0xFFD92B3A : 0xFFFF4D5E;
            if (n == NET_NO_INTERNET) return theme.light ? 0xFFC77700 : 0xFFFFB020;
            return theme.light ? 0xFF1A73E8 : 0xFF4DA3FF;
        }
        if (glyph == Glyphs.SPARK) {
            return theme.light ? 0xFF283A66 : 0xFFFFD27A;
        }
        return theme.textPrimary;
    }

    private int resolvedLuxuryGlyph(int glyph) {
        if (glyph == Glyphs.SPARK) {
            return theme.light ? Glyphs.MOON : Glyphs.SUN;
        }
        if (glyph == Glyphs.WIFI) {
            // 4.9.1-tv: the network button shows the connection: Wi-Fi, cable, or none (a struck-through Wi-Fi).
            int n = networkState();
            return n == NET_NONE ? Glyphs.WIFI_OFF : n == NET_CABLE ? Glyphs.ETHERNET : Glyphs.WIFI;
        }
        return glyph;
    }

    static final int NET_NONE = 0, NET_WIFI = 1, NET_CABLE = 2, NET_NO_INTERNET = 3;
    private int netState = -1;
    private android.net.ConnectivityManager.NetworkCallback netWatch;

    /** 4.9.1-tv: the connection now (kept fresh by {@link #watchNetwork}). */
    private int networkState() {
        if (netState < 0) netState = readNetworkState();
        return netState;
    }

    private int readNetworkState() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) home.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network net = cm == null ? null : cm.getActiveNetwork();
            android.net.NetworkCapabilities caps = net == null ? null : cm.getNetworkCapabilities(net);
            if (caps == null) return NET_NONE;
            if (!caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return NET_NO_INTERNET;
            return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ? NET_WIFI : NET_CABLE;
        } catch (Exception ignored) {
            return NET_NONE;
        }
    }

    /** 4.9.1-tv: the network button follows the connection live (on resume; stopped on pause). */
    private void watchNetwork() {
        netState = readNetworkState();
        refreshLuxuryTopIcons();
        if (netWatch != null) return;
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) home.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            netWatch = new android.net.ConnectivityManager.NetworkCallback() {
                private void changed() {
                    handler.post(() -> {
                        int now = readNetworkState();
                        if (now != netState) {
                            netState = now;
                            refreshLuxuryTopIcons();
                        }
                    });
                }

                @Override public void onAvailable(android.net.Network n) { changed(); }
                @Override public void onLost(android.net.Network n) { changed(); }
                @Override public void onCapabilitiesChanged(android.net.Network n, android.net.NetworkCapabilities c) { changed(); }
            };
            cm.registerDefaultNetworkCallback(netWatch);
        } catch (Exception failed) {
            netWatch = null;
            Net.warn("SaraNet", "watch", failed);
        }
    }

    private void unwatchNetwork() {
        if (netWatch == null) return;
        try {
            ((android.net.ConnectivityManager) home.getSystemService(Context.CONNECTIVITY_SERVICE)).unregisterNetworkCallback(netWatch);
        } catch (Exception ignored) {
            // already gone
        }
        netWatch = null;
    }

    // ---------------------------------------------------------------- «مصادر التلفاز» (4.9.1-tv)

    void openSourcesDialog() {
        final List<TvSources.Source> sources = TvSources.list(home);
        final boolean live = TvSources.liveTvLaunch(home) != null;
        final List<String> items = new ArrayList<>();
        for (TvSources.Source src : sources) {
            items.add(src.label + (src.connected ? "" : Lang.t("  (غير موصول)")));
        }
        if (live) items.add(Lang.t("البث التلفزيوني المباشر (Live TV)"));
        items.add(Lang.t("كل المصادر (قائمة التلفاز)"));
        String title = sources.isEmpty() ? Lang.t("مصادر التلفاز — لا توجد مداخل HDMI في هذا الجهاز") : Lang.t("مصادر التلفاز");
        showTvListDialog(title, items.toArray(new String[0]), -1, home.getString(R.string.cancel), null, which -> {
            boolean ok;
            if (which < sources.size()) {
                ok = TvSources.open(home, sources.get(which));
            } else if (live && which == sources.size()) {
                ok = TvSources.openLiveTv(home);
            } else {
                ok = TvSources.openSystemInputs(home);
            }
            if (!ok) Toast.makeText(home, Lang.t("تعذّر فتح المصدر على هذا الجهاز"), Toast.LENGTH_SHORT).show();
        });
    }

    private void refreshLuxuryTopIcons() {
        for (int i = 0; i < luxuryTopIcons.size() && i < luxuryTopGlyphIds.size(); i++) {
            View parent = (View) luxuryTopIcons.get(i).getParent();
            boolean focused = parent != null && parent.isFocused() && !parent.isInTouchMode();
            int rawGlyph = luxuryTopGlyphIds.get(i);
            luxuryTopIcons.get(i).setImageDrawable(new Glyphs(resolvedLuxuryGlyph(rawGlyph), luxuryTopIconColor(rawGlyph, focused), M.px(22)));
            if (i < luxuryTopWords.size()) {
                TextView w = luxuryTopWords.get(i);
                w.setText(topWord(resolvedLuxuryGlyph(rawGlyph), w.getText().toString()));
                int ink = ed() ? 0xFF020100 : theme.textPrimary;
                w.setTextColor(focused ? ink : (ink & 0x00FFFFFF) | 0xA6000000);
            }
        }
        styleTopLens();
    }

    /** 4.11.4-tv: the lens of the glass tab bar, to suit the bar's glass (light or dark). */
    private void styleTopLens() {
        if (!(luxuryTopCapsule instanceof GlassTabBar)) return;
        boolean lightBar = ed() || theme.light;
        int rim = Math.max(2, px(1.6f));
        if (lightBar) {
            ((GlassTabBar) luxuryTopCapsule).lensColors(0x40B8862B, 0x14B8862B, 0xE6B8862B, rim, 0x66FFFFFF);
        } else {
            ((GlassTabBar) luxuryTopCapsule).lensColors(0x5CFFFFFF, 0x1AFFFFFF, 0xE6FFD884, rim, 0x8CFFFFFF);
        }
    }

    private View makeQuranStepBtn(int glyph, String desc, View.OnClickListener click) {
        FrameLayout btn = new FrameLayout(home);
        btn.setId(View.generateViewId());
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setContentDescription(desc);
        ImageView iv = new ImageView(home);
        iv.setImageDrawable(new Glyphs(glyph, theme.gold, px(18)));
        btn.addView(iv, new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));
        btn.setBackground(glassBox(theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, px(20)));
        btn.setOnClickListener(click);
        luxuryQuranStepBtns.add(btn);
        luxuryQuranStepIcons.add(iv);
        luxuryQuranStepGlyphs.add(glyph);
        return btn;
    }

    private View allAppsDrawerTile(final List<HomeActivity.AppEntry> allApps) {
        FrameLayout tile = new FrameLayout(home);
        tile.setId(View.generateViewId());
        tile.setTag("drawer:all");
        tile.setFocusable(true);
        tile.setClickable(true);
        final float radius = px(14);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        tile.setClipToOutline(true);
        tile.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme,
                theme.light ? 0xD8EFE4D2 : 0x99162238, theme.activePrayerBorder, radius));
        ImageView iv = new ImageView(home);
        iv.setImageDrawable(new Glyphs(Glyphs.APPS, theme.gold, px(34)));
        tile.addView(iv, new FrameLayout.LayoutParams(px(36), px(36), Gravity.CENTER));
        tile.setContentDescription(Lang.t("كل التطبيقات"));
        tile.setOnClickListener(v -> openAllAppsModal(allApps));
        focusGrow(tile, TvBackdrops.Metrics.SCALE_TILE, M.px(TvBackdrops.Metrics.R_CARD), true);
        tiles.add(tile);
        return tile;
    }

    void openAllAppsModal(final List<HomeActivity.AppEntry> allApps) {
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(dpx(22), dpx(18), dpx(22), dpx(18));
        root.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme,
                theme.light ? 0xF7FFFDF8 : 0xF50E1525, theme.gold, dpx(22)));

        LinearLayout hdr = new LinearLayout(home);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(dtext(Lang.t("التطبيقات (") + home.localDigits(allApps.size()) + ")", 18f, theme.gold, 700),
                new LinearLayout.LayoutParams(0, -2, 1f));
        final AlertDialog[] holder = new AlertDialog[1];
        TextView closeBtn = dtext(Lang.t("إغلاق"), 13f, 0xFF141008, 700);
        closeBtn.setPadding(dpx(18), dpx(7), dpx(18), dpx(7));
        closeBtn.setBackground(glassBox(theme.gold, Color.WHITE, dpx(12)));
        closeBtn.setClickable(true);
        closeBtn.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); });
        TvFocus.decorate(closeBtn, dpx(12));
        hdr.addView(closeBtn);
        root.addView(hdr);

        ScrollView sc = new ScrollView(home);
        sc.setVerticalScrollBarEnabled(true);
        sc.setClipToPadding(false);
        sc.setPadding(0, dpx(6), 0, dpx(6));
        final View[] firstCell = new View[1];
        GridLayout g = new GridLayout(home);
        final int perRow = 6;
        g.setColumnCount(perRow);
        int gap = dpx(10);
        for (int i = 0; i < allApps.size(); i++) {
            final HomeActivity.AppEntry e = allApps.get(i);
            LinearLayout cell = new LinearLayout(home);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dpx(4), dpx(6), dpx(4), dpx(6));
            cell.setClickable(true);
            FrameLayout iconBox = new FrameLayout(home);
            iconBox.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dpx(12)); }
            });
            iconBox.setClipToOutline(true);
            ImageView iv = new ImageView(home);
            iv.setImageDrawable(TileArt.tileFor(home, e, e.icon, theme.light));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iconBox.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            cell.addView(iconBox, new LinearLayout.LayoutParams(dpx(116), dpx(62)));
            TextView nm = dtext(e.label, 11.5f, theme.textPrimary, 700);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            nm.setGravity(Gravity.CENTER);
            nm.setPadding(0, dpx(4), 0, 0);
            cell.addView(nm, new LinearLayout.LayoutParams(dpx(116), -2));
            cell.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                home.launch(e, v);
            });
            cell.setLongClickable(true);
            cell.setOnLongClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                appOptions(e, allApps);
                return true;
            });
            // TV: reachable with the D-pad (the window scrolls to the focused app), MENU = long press.
            TvFocus.decorate(cell, dpx(14));
            TvFocus.menuIsLongPress(cell);
            if (firstCell[0] == null) firstCell[0] = cell;
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / perRow), GridLayout.spec(i % perRow));
            lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            g.addView(cell, lp);
        }
        sc.addView(g);
        TextView tip = dtext(Lang.t("الأوائل هم صفّك بترتيبه · اضغط مطولاً على «موافق» أو زر القائمة: اجعله الأول، أو معلوماته، أو إخفاؤه"), 11f, theme.textSecondary, 500);
        tip.setPadding(dpx(4), dpx(8), dpx(4), 0);
        root.addView(tip);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(-1, dpx(300));
        scLp.topMargin = dpx(12);
        root.addView(sc, scLp);

        AlertDialog dialog = new AlertDialog.Builder(home).setView(root).create();
        holder[0] = dialog;
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {} }
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int maxW = home.getResources().getDisplayMetrics().widthPixels - 2 * padX;
            dialog.getWindow().setLayout(Math.min(dpx(870), maxW), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        if (firstCell[0] != null) {
            final View first = firstCell[0];
            root.post(first::requestFocus);
        }
    }

    private void updateLuxuryInfoCard() {
        if (stage != null) stage.info();
        if (luxuryPrayersCol == null) return;
        refreshLuxuryTopIcons();
        long now = System.currentTimeMillis();
        String timeStr = home.localDigits(ArabicText.timeFormat(home).format(new Date(now)));
        String day = new SimpleDateFormat(Lang.t("EEEE، d MMMM yyyy"), Locale.getDefault()).format(new Date(now));
        // 4.8.1-tv: a clear hierarchy — the clock large, the day, then the next prayer with its countdown in the
        // accent colour (owner's photo: one flat line with three time formats).
        android.text.SpannableStringBuilder meta = new android.text.SpannableStringBuilder();
        if (Edition.TV_LOOK) {
            meta.append(timeStr);
            meta.setSpan(new android.text.style.RelativeSizeSpan(1.75f), 0, meta.length(), android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            meta.append("    ").append(day);
            if (home.prefs.getBoolean("prayer_on", true)) {
                int from = meta.length() + 5;
                meta.append("    ·    ").append(home.localDigits(Prayers.nextText(home, home.prefs, now)));
                meta.setSpan(new android.text.style.ForegroundColorSpan(theme.gold), from, meta.length(), android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        } else {
            // 4.9.0: 4.7's one line — the day, the time, the time left to the next prayer.
            meta.append(day).append("   ·   ").append(timeStr);
            if (home.prefs.getBoolean("prayer_on", true)) {
                meta.append("   ·   ").append(home.localDigits(Prayers.nextText(home, home.prefs, now)));
            }
        }
        luxuryCenterMeta.setText(meta);

        Weather.Now w = Weather.cached(home.prefs);
        String city = Places.hereName(home, home.prefs);
        luxuryWeatherFoot.setTextColor(theme.textPrimary);
        if (w != null) {
            String line = city + "  " + home.localDigits((int) Math.round(w.temp)) + "°";
            if (!NEWS_ON) {
                line += "   " + Lang.t("العظمى") + " " + home.localDigits((int) Math.round(w.max)) + "°"
                        + "  " + Lang.t("الصغرى") + " " + home.localDigits((int) Math.round(w.min)) + "°";
            }
            luxuryWeatherFoot.setText(line);
            if (ed()) luxuryWeatherFoot.setTextColor(0xFF8A8B86);
            Drawable wIcon = new Weather.Icon(Weather.iconType(w.code, w.day), theme.gold, px(24));
            wIcon.setBounds(0, 0, px(24), px(24));
            luxuryWeatherFoot.setCompoundDrawablesRelative(wIcon, null, null, null);
            luxuryWeatherFoot.setCompoundDrawablePadding(px(7));
        } else {
            luxuryWeatherFoot.setText("📍 " + city);
            luxuryWeatherFoot.setCompoundDrawablesRelative(null, null, null, null);
        }

        showWeatherStats(w);
        luxuryPrayersCol.removeAllViews();
        long[] times = Prayers.timesFor(home.prefs, now);
        long[] next = Prayers.next(home.prefs, now);
        int nextIdx = (next != null && next.length > 0) ? (int) next[0] : -1;
        int[] indices = {0, 2, 3, 4, 5};
        for (int k = 0; k < indices.length; k++) {
            int idx = indices[k];
            boolean coming = idx == nextIdx;
            LinearLayout cell = new LinearLayout(home);
            cell.setOrientation(NEWS_ON ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER);
            if (NEWS_ON) cell.setPadding(px(2), px(4), px(2), px(4));
            else cell.setPadding(px(12), 0, px(12), 0);
            if (ed()) {
                if (coming) {
                    CarUi.TideDrawable tide = new CarUi.TideDrawable(0xFF070705, 0x47C6A36E, 0xFF070705, px(20), 1f);
                    tide.setLevelFraction(prayerElapsed(now, times, next));
                    cell.setBackground(tide);
                } else {
                    cell.setBackground(glassBox(0xFFEBE9E5, Color.TRANSPARENT, px(20)));
                }
            } else if (coming) {
                // ٨ The gold rises in the coming prayer's cell with the time gone since the last prayer (redrawn each minute).
                CarUi.TideDrawable tide = new CarUi.TideDrawable(theme.light ? 0xFF3E3328 : theme.activePrayerBg,
                        (theme.gold & 0x00FFFFFF) | 0x4D000000, theme.gold, px(11), Math.max(2, px(1.2f)));
                tide.setLevelFraction(prayerElapsed(now, times, next));
                cell.setBackground(tide);
            }
            int nameInk = ed() ? (coming ? 0xFFD6BF90 : 0xFF8A8B86)
                    : (coming ? (theme.light ? 0xFFFFE599 : theme.gold) : theme.textPrimary);
            TextView n = text(home.getString(Prayers.NAMES[idx]), NEWS_ON ? 12.5f : 14.5f, nameInk, ed() ? 600 : 700);
            n.setSingleLine(true);
            n.setGravity(NEWS_ON ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
            fit(n); // 4.11.1-tv: «Maghrib» and «5:39 PM» fit their cell instead of being cut
            cell.addView(n, NEWS_ON ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(0, -2, 1f));
            TextView tm = text(Prayers.timeText(home, home.prefs, times[idx]), NEWS_ON ? 11.5f : 14f,
                    coming ? Color.WHITE : (ed() ? 0xFF020100 : theme.textSecondary), (coming || ed()) ? 700 : 600);
            tm.setSingleLine(true);
            tm.setGravity(Gravity.CENTER);
            tm.setPadding(0, NEWS_ON ? px(2) : 0, 0, 0);
            fit(tm);
            cell.addView(tm, NEWS_ON ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(-2, -2));
            LinearLayout.LayoutParams cLp = NEWS_ON ? new LinearLayout.LayoutParams(0, -1, 1f) : new LinearLayout.LayoutParams(-1, 0, 1f);
            if (k > 0) {
                if (NEWS_ON) cLp.setMarginStart(px(3)); else cLp.topMargin = px(4);
            }
            luxuryPrayersCol.addView(cell, cLp);
        }
    }

    /** 4.12.1-tv: today's rain chance, the wind and the humidity in the prayer card; a dash when not known. */
    private void showWeatherStats(Weather.Now w) {
        if (luxuryWeatherStats == null) return;
        String[] values = {"—", "—", "—"};
        if (w != null) {
            if (w.rainToday >= 0) values[0] = home.localDigits(w.rainToday) + "٪";
            if (w.wind >= 0) values[1] = home.localDigits((int) Math.round(w.wind)) + " " + Lang.t("كم/س");
            if (w.humidity >= 0) values[2] = home.localDigits(w.humidity) + "٪";
        }
        int fill = theme.light ? 0x149A6A1E : 0x1AFFFFFF;
        for (int i = 0; i < 3; i++) {
            luxuryWeatherValues[i].setText(values[i]);
            luxuryWeatherValues[i].setTextColor(i == 0 && w != null && w.rainToday >= Weather.RAIN_CHANCE ? theme.gold : theme.textPrimary);
            luxuryWeatherHeads[i].setTextColor(theme.textSecondary);
            ((View) luxuryWeatherValues[i].getParent()).setBackground(glassBox(fill, Color.TRANSPARENT, px(10)));
        }
        luxuryWeatherStats.setContentDescription(Lang.t("المطر") + " " + values[0] + "، " + Lang.t("الرياح") + " " + values[1]
                + "، " + Lang.t("الرطوبة") + " " + values[2]);
    }

    /** How much of the time between the last prayer and the next has gone, 0..1. */
    private float prayerElapsed(long now, long[] times, long[] next) {
        if (next == null || next.length < 2) return 0f;
        long prev = 0L;
        int[] order = {PrayerTimes.FAJR, PrayerTimes.DHUHR, PrayerTimes.ASR, PrayerTimes.MAGHRIB, PrayerTimes.ISHA};
        for (int idx : order) {
            if (times[idx] <= now && times[idx] > prev) prev = times[idx];
        }
        if (prev == 0L) {
            prev = Prayers.timesFor(home.prefs, now - 86400000L)[PrayerTimes.ISHA];
        }
        long span = next[1] - prev;
        return span <= 0 ? 0f : Math.max(0f, Math.min(1f, (now - prev) / (float) span));
    }

    /** 4.13.0-tv: no day/night switch any more (design B adapts to any wallpaper); the button opens the wallpapers. */
    private void toggleDayNightQuick() {
        openBackdropPicker();
    }

    private void renderNews(boolean animate) {
        if (!NEWS_ON || luxuryNewsBody == null) return;
        newsItems = NewsFeed.rotation(home.prefs, NewsSources.enabled(home.prefs), 3, 5);
        if (newsItems.isEmpty()) {
            luxuryNewsBody.setText(Lang.t("جارٍ تحميل الأخبار..."));
            luxuryNewsChip.setVisibility(View.GONE);
            luxuryNewsAge.setText("");
            luxuryNewsDots.setCount(0);
            luxuryNewsPrev.setVisibility(View.INVISIBLE);
            luxuryNewsNext.setVisibility(View.INVISIBLE);
            shownNewsTitle = null;
            return;
        }
        if (newsIndex >= newsItems.size() || newsIndex < 0) newsIndex = 0;
        final NewsFeed.Item item = newsItems.get(newsIndex);
        boolean changed = shownNewsTitle != null && !shownNewsTitle.equals(item.title);
        shownNewsTitle = item.title;
        luxuryNewsPrev.setVisibility(newsItems.size() > 1 ? View.VISIBLE : View.INVISIBLE);
        luxuryNewsNext.setVisibility(newsItems.size() > 1 ? View.VISIBLE : View.INVISIBLE);
        luxuryNewsDots.setColors(theme.gold, theme.light ? 0x33000000 : 0x44FFFFFF);
        luxuryNewsDots.setCount(newsItems.size());
        luxuryNewsDots.setPosition(newsIndex);
        Runnable fill = () -> {
            luxuryNewsChip.setVisibility(View.VISIBLE);
            luxuryNewsChip.setText(NewsSources.name(item.source));
            luxuryNewsAge.setText(NewsFeed.age(home, item.time, System.currentTimeMillis()));
            luxuryNewsBody.setText(home.localDigits(item.title));
            boolean reading = newsVoice != null && newsVoice.speaking();
            luxuryNewsBody.setTextColor(reading ? theme.gold : theme.textPrimary);
        };
        if (animate && changed && !CarUi.still()) {
            // One change of under half a second, then still.
            luxuryNewsBody.animate().cancel();
            luxuryNewsBody.animate().alpha(0f).setDuration(130).withEndAction(() -> {
                fill.run();
                luxuryNewsBody.animate().alpha(1f).setDuration(220).start();
            }).start();
        } else {
            luxuryNewsBody.setAlpha(1f);
            fill.run();
        }
    }

    /** The rings and the swipe: the next or previous headline; the 30-second clock starts again. */
    private void stepNews(int delta) {
        if (newsItems.size() < 2) return;
        if (newsVoice != null && newsVoice.speaking()) newsVoice.stop();
        newsIndex = ((newsIndex + delta) % newsItems.size() + newsItems.size()) % newsItems.size();
        renderNews(true);
        handler.removeCallbacks(newsTurn);
        handler.postDelayed(newsTurn, NEWS_TURN_MS);
    }

    /** OK (or a touch) on the headline: its page. */
    private void newsTapped() {
        if (newsItems.isEmpty()) return;
        List<NewsFeed.Item> all = NewsFeed.rotation(home.prefs, NewsSources.enabled(home.prefs), 3, 12);
        int at = Math.max(0, all.indexOf(findSame(all, newsItems.get(newsIndex))));
        NewsPage.open(this, all, at);
    }

    private static NewsFeed.Item findSame(List<NewsFeed.Item> list, NewsFeed.Item item) {
        for (NewsFeed.Item i : list) if (i.title.equals(item.title)) return i;
        return item;
    }

    /** The speaker: the five newest read aloud, from the newest; a second touch stops. */
    private void toggleNewsVoice() {
        if (newsVoice == null || !newsVoice.available()) return;
        if (newsVoice.speaking()) {
            newsVoice.stop();
            return;
        }
        readNews(0, newsItems.size());
    }

    void readNews(int from, int count) {
        if (newsItems.isEmpty() || newsVoice == null) return;
        ArrayList<String> lines = new ArrayList<>();
        final int end = Math.min(newsItems.size(), from + count);
        for (int i = from; i < end; i++) {
            NewsFeed.Item it = newsItems.get(i);
            lines.add(NewsSources.name(it.source) + Lang.t("، ") + NewsFeed.age(home, it.time, System.currentTimeMillis()) + ": " + it.title);
        }
        newsPausedQuran = quran.isPlayingOrBuffering();
        final int start = from;
        newsVoice.read(lines, new NewsVoice.Listener() {
            @Override
            public void onItem(int index) {
                newsIndex = start + index;
                renderNews(true);
                styleNewsSpeaker();
            }

            @Override
            public void onDone() {
                newsPausedQuran = false;
                renderNews(false);
                styleNewsSpeaker();
                updateRecitationBar();
                handler.removeCallbacks(newsTurn);
                handler.postDelayed(newsTurn, NEWS_TURN_MS);
            }
        });
        styleNewsSpeaker();
        renderNews(false);
        updateRecitationBar();
    }

    /** «اسمعه» on a news page: that headline alone. */
    void speakOne(NewsFeed.Item item) {
        if (newsVoice == null || !newsVoice.available()) return;
        if (newsVoice.speaking()) {
            newsVoice.stop();
            return;
        }
        ArrayList<String> one = new ArrayList<>();
        one.add(NewsSources.name(item.source) + Lang.t("، ") + NewsFeed.age(home, item.time, System.currentTimeMillis()) + ": "
                + item.title + (NewsFeed.hasSummary(item) ? ". " + item.summary : ""));
        newsPausedQuran = quran.isPlayingOrBuffering();
        newsVoice.read(one, new NewsVoice.Listener() {
            @Override
            public void onItem(int index) {
                styleNewsSpeaker();
            }

            @Override
            public void onDone() {
                newsPausedQuran = false;
                styleNewsSpeaker();
                updateRecitationBar();
            }
        });
        styleNewsSpeaker();
        updateRecitationBar();
    }

    /** The speaker in the head: gold rim and glyph; filled gold while reading. Hidden where there is no Arabic voice. */
    void styleNewsSpeaker() {
        if (luxuryNewsSpeaker == null || !NEWS_ON) return;
        boolean can = newsVoice != null && newsVoice.available();
        luxuryNewsSpeaker.setVisibility(can ? View.VISIBLE : View.INVISIBLE);
        boolean on = can && newsVoice.speaking();
        luxuryNewsSpeaker.setImageDrawable(new Glyphs(Glyphs.SPEAKER_LOUD, on ? (theme.light ? 0xFFFFFDF8 : 0xFF1B2233) : theme.gold, px(17)));
        luxuryNewsSpeaker.setBackground(on ? glassBox(theme.gold, theme.gold, px(15)) : null);
    }

    /** Guarantees clear diagonal color separation when both clubs share a similar primary kit color. */
    static int resolveAwayColor(int homeCol, int awayCol) {
        float[] hHsv = new float[3];
        float[] aHsv = new float[3];
        Color.colorToHSV(homeCol, hHsv);
        Color.colorToHSV(awayCol, aHsv);
        float hueDiff = Math.abs(hHsv[0] - aHsv[0]);
        if (hueDiff > 180f) hueDiff = 360f - hueDiff;
        boolean bothNeutral = hHsv[1] < 0.22f && aHsv[1] < 0.22f;
        if (bothNeutral || (hueDiff < 18f && Math.abs(hHsv[2] - aHsv[2]) < 0.25f)) {
            return (hHsv[0] >= 185f && hHsv[0] <= 265f) ? 0xFFB8860B : 0xFF1E293B;
        }
        return awayCol;
    }

    private View buildLuxuryMatchCard(final Matches.Match match, boolean rtl) {
        FrameLayout card = new FrameLayout(home);
        card.setId(View.generateViewId());
        card.setTag("match:" + match.id);
        card.setFocusable(true);
        card.setClickable(true);
        final float radius = px(20);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        card.setClipToOutline(true);

        String homeName = Matches.arabic(match.home);
        String awayName = Matches.arabic(match.away);
        int homeCol = teamColor(match.homeId, match.home);
        int awayCol = resolveAwayColor(homeCol, teamColor(match.awayId, match.away));
        boolean hilal = Matches.isAlHilal(match);
        boolean hasScore = match.live || match.hasScore();

        card.setBackground(TvBackdrops.createMatchCardBg("clash", homeCol, awayCol, match.live, hilal, rtl, radius, px(2)));

        // Subtle bottom dark scrim so club names & kickoff time always have razor-sharp contrast
        View bottomScrim = new View(home);
        bottomScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x55080C16, 0xCC070B14}));
        card.addView(bottomScrim, new FrameLayout.LayoutParams(-1, px(84), Gravity.BOTTOM));

        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(px(10), px(11), px(10), px(11));

        // Centered league + broadcast channel pill at top
        String ch = Matches.channel(match.league);
        String leagueTxt = (!ch.isEmpty() && !match.finished())
                ? Matches.leagueShort(match.league) + " · " + ch
                : Matches.leagueName(match.league);
        TextView league = text(leagueTxt, 10.5f, 0xFFFDFBF7, 700);
        league.setSingleLine(true);
        league.setEllipsize(TextUtils.TruncateAt.END);
        league.setGravity(Gravity.CENTER);
        league.setPadding(px(10), px(3), px(10), px(3));
        league.setBackground(glassBox(0x66090E1A, 0x38FFFFFF, px(999)));
        col.addView(league, new LinearLayout.LayoutParams(-2, -2));

        // Symmetrical center row: Luminous circular medallion crests + RTL-safe score/VS badge
        LinearLayout mid = new LinearLayout(home);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setGravity(Gravity.CENTER);

        FrameLayout hWrap = new FrameLayout(home);
        hWrap.setBackground(glassBox(medallionFill(match.homeId), 0xFFFFFFFF, px(30)));
        hWrap.setElevation(px(6));
        hWrap.setPadding(px(6), px(6), px(6), px(6));
        ImageView hCrest = new ImageView(home);
        hCrest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        hCrest.setImageDrawable(home.crestFor(match.homeId, homeName, px(44), homeCol));
        hWrap.addView(hCrest, new FrameLayout.LayoutParams(-1, -1));
        mid.addView(hWrap, new LinearLayout.LayoutParams(px(58), px(58)));

        // RTL-safe score pill: Home score stays next to Home crest, Away score stays next to Away crest
        LinearLayout scoreBox = new LinearLayout(home);
        scoreBox.setOrientation(LinearLayout.HORIZONTAL);
        scoreBox.setGravity(Gravity.CENTER);
        scoreBox.setPadding(px(8), px(4), px(8), px(4));
        scoreBox.setBackground(glassBox(match.live ? 0xE8101624 : 0xCC0D1220, match.live ? 0xCCFF4D5E : 0x66FFFFFF, px(10)));
        if (hasScore) {
            TextView hs = scoreText(match.id, true, match.homeScore, 15f);
            TextView dash = text(" - ", 13f, 0xB3FFFFFF, 700);
            TextView as = scoreText(match.id, false, match.awayScore, 15f);
            scoreBox.addView(hs);
            scoreBox.addView(dash);
            scoreBox.addView(as);
        } else {
            TextView vs = text("VS", 12.5f, Color.WHITE, 700);
            scoreBox.addView(vs);
        }
        LinearLayout.LayoutParams vsLp = new LinearLayout.LayoutParams(-2, -2);
        vsLp.setMargins(px(5), 0, px(5), 0);
        mid.addView(scoreBox, vsLp);

        FrameLayout aWrap = new FrameLayout(home);
        aWrap.setBackground(glassBox(medallionFill(match.awayId), 0xFFFFFFFF, px(30)));
        aWrap.setElevation(px(6));
        aWrap.setPadding(px(6), px(6), px(6), px(6));
        ImageView aCrest = new ImageView(home);
        aCrest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        aCrest.setImageDrawable(home.crestFor(match.awayId, awayName, px(44), awayCol));
        aWrap.addView(aCrest, new FrameLayout.LayoutParams(-1, -1));
        mid.addView(aWrap, new LinearLayout.LayoutParams(px(56), px(56)));

        col.addView(mid, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Bottom: Matchup title + kickoff / live minute / finished state
        TextView title = text(homeName + Lang.t(" ضد ") + awayName, 13f, Color.WHITE, 700);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView sub;
        if (match.live) {
            String liveWord = Lang.t("● مباشر");
            String clk = home.matchClock(match.clock);
            String fullWhen = (clk != null && !clk.isEmpty() && !"مباشر".equals(clk)) ? (liveWord + " " + clk) : liveWord;
            android.text.SpannableString sp = new android.text.SpannableString(fullWhen);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF4052), 0, liveWord.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sub = text("", 11f, 0xFFFFE6A3, 700);
            sub.setText(sp);
        } else if (match.finished()) {
            sub = text(Lang.t("انتهت"), 11f, 0xCCDFE6F5, 600);
        } else {
            String when = home.matchDay(match.time, System.currentTimeMillis()) + " "
                    + home.localDigits(ArabicText.timeFormat(home).format(new Date(match.time)));
            sub = text(when, 11f, 0xE6F2F4F8, 600);
        }
        sub.setPadding(0, px(3), 0, 0);
        sub.setGravity(Gravity.CENTER);
        col.addView(sub, new LinearLayout.LayoutParams(-1, -2));

        card.addView(col, new FrameLayout.LayoutParams(-1, -1));
        card.setOnClickListener(v -> home.openMatch(match));
        focusGrow(card, TvBackdrops.Metrics.SCALE_CARD, px(20), false);
        matchCards.add(card);
        return card;
    }

    private boolean standingsBusy;

    private void updateMatchesWorm() {
        if (matchesWorm == null || matchesWorm.getVisibility() != View.VISIBLE) return;
        int max = matchesRow.getWidth() - matchesScroll.getWidth();
        if (max <= 0) {
            matchesWorm.setPosition(0f);
            return;
        }
        float x = matchesScroll.getScrollX();
        // A right-to-left row starts scrolled to its right end.
        float fraction = CarUi.rtl(matchesScroll) ? (max - x) / max : x / max;
        int pages = Edition.TV_LOOK ? matchCards.size() : (matchCards.size() + 1) / 2;
        matchesWorm.setPosition(Math.max(0f, Math.min(1f, fraction)) * (pages - 1));
    }

    /** A score figure; when a goal changed it since it was last shown, the old figure rolls to the new (٩). */
    /** 4.8.1-tv: the score's face: bold sans with tabular figures and a little tracking, readable from the sofa. */
    static void scoreFace(TextView t) {
        t.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        t.setFontFeatureSettings("tnum");
        t.setLetterSpacing(0.04f);
    }

    private TextView scoreText(String matchId, boolean homeSide, String value, float size) {
        String key = matchId + (homeSide ? "#h" : "#a");
        String before = shownScores.put(key, value);
        // 4.8.1-tv: scores in Latin figures and a plain bold face: in the display font «١٧ - ١٧» read as «IV - IV».
        final CharSequence now = Edition.TV_LOOK ? value : home.localDigits(value);
        boolean changed = before != null && !before.equals(value);
        final TextView t = text(changed ? (Edition.TV_LOOK ? before : home.localDigits(before)) : now.toString(),
                Edition.TV_LOOK ? size * 1.25f : size, Color.WHITE, 700);
        if (Edition.TV_LOOK) scoreFace(t);
        if (changed) {
            t.post(() -> CarUi.roll(t, now));
        }
        return t;
    }

    /** Asks for the two clubs' standing once every three hours at most, off the main thread, then redraws. */
    private void fetchStandingsFor(final Matches.Match match) {
        final long now = System.currentTimeMillis();
        final boolean homeDue = TeamStanding.stale(home.prefs, match.homeId, match.league, now);
        final boolean awayDue = TeamStanding.stale(home.prefs, match.awayId, match.league, now);
        if (standingsBusy || (!homeDue && !awayDue)) {
            return;
        }
        standingsBusy = true;
        home.background(() -> {
            if (homeDue) TeamStanding.lookup(home.prefs, match.homeId, match.league, now);
            if (awayDue) TeamStanding.lookup(home.prefs, match.awayId, match.league, now);
            home.runOnUiThread(() -> {
                standingsBusy = false;
                if (matchCards.size() == 1) {
                    refreshMatches();
                }
            });
        });
    }

    /**
     * The card of a lone match, as wide as the column. The top keeps the clubs' colours, crests and score; under it
     * a dark panel sets the two clubs side by side: rank, points, wins, draws and losses, goal difference and the last
     * five results. Two clubs of one league are compared on its table and the better figure is gold; clubs of two
     * countries each show their own league's line, named with its flag, and nothing is marked better.
     */
    private View buildWideMatchCard(final Matches.Match match, boolean rtl) {
        FrameLayout card = new FrameLayout(home);
        card.setId(View.generateViewId());
        card.setTag("match:" + match.id);
        card.setFocusable(true);
        card.setClickable(true);
        final float radius = px(16);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        card.setClipToOutline(true);

        String homeName = Matches.arabic(match.home);
        String awayName = Matches.arabic(match.away);
        int homeCol = teamColor(match.homeId, match.home);
        int awayCol = resolveAwayColor(homeCol, teamColor(match.awayId, match.away));
        boolean hasScore = match.live || match.hasScore();
        card.setBackground(TvBackdrops.createMatchCardBg("clash", homeCol, awayCol, match.live, Matches.isAlHilal(match), rtl, radius, px(2)));

        LinearLayout stack = new LinearLayout(home);
        stack.setOrientation(LinearLayout.VERTICAL);

        // ---- top: league, the two clubs and the score
        LinearLayout hero = new LinearLayout(home);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(px(10), px(8), px(10), px(4));
        String ch = Matches.channel(match.league);
        TextView league = text(!ch.isEmpty() && !match.finished() ? Matches.leagueShort(match.league) + " · " + ch
                : Matches.leagueName(match.league), 11f, 0xFFFDFBF7, 700);
        league.setSingleLine(true);
        league.setPadding(px(10), px(2), px(10), px(2));
        league.setBackground(glassBox(0x73090E1A, 0x38FFFFFF, px(999)));
        hero.addView(league, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout clubs = new LinearLayout(home);
        clubs.setOrientation(LinearLayout.HORIZONTAL);
        clubs.setGravity(Gravity.CENTER_VERTICAL);
        clubs.addView(wideClub(match.homeId, homeName, homeCol), new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout middle = new LinearLayout(home);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout scoreBox = new LinearLayout(home);
        scoreBox.setOrientation(LinearLayout.HORIZONTAL);
        scoreBox.setGravity(Gravity.CENTER);
        scoreBox.setPadding(px(12), px(3), px(12), px(3));
        scoreBox.setBackground(glassBox(0xDB0D1220, match.live ? 0xCCFF4D5E : 0x66FFFFFF, px(9)));
        if (hasScore) {
            scoreBox.addView(scoreText(match.id, true, match.homeScore, 19f));
            scoreBox.addView(text("  -  ", 14f, 0x99FFFFFF, 700));
            scoreBox.addView(scoreText(match.id, false, match.awayScore, 19f));
        } else {
            scoreBox.addView(text(home.localDigits(ArabicText.timeFormat(home).format(new Date(match.time))),
                    15f, Color.WHITE, 700));
        }
        middle.addView(scoreBox, new LinearLayout.LayoutParams(-2, -2));
        TextView state;
        if (match.live) {
            String clk = home.matchClock(match.clock);
            state = text(Lang.t("● مباشر") + (clk != null && !clk.isEmpty() && !"مباشر".equals(clk) ? " " + clk : ""), 11.5f, 0xFFFF6070, 700);
        } else if (match.finished()) {
            state = text(Lang.t("انتهت"), 11.5f, 0xFFDFE4EC, 700);
        } else {
            state = text(home.matchDay(match.time, System.currentTimeMillis()), 11.5f, 0xFFFFE2A0, 700);
        }
        state.setSingleLine(true);
        state.setPadding(px(8), px(1), px(8), px(1));
        state.setBackground(glassBox(0xD10D1220, Color.TRANSPARENT, px(999)));
        LinearLayout.LayoutParams stateLp = new LinearLayout.LayoutParams(-2, -2);
        stateLp.topMargin = px(6);
        middle.addView(state, stateLp);
        clubs.addView(middle, new LinearLayout.LayoutParams(-2, -2));
        clubs.addView(wideClub(match.awayId, awayName, awayCol), new LinearLayout.LayoutParams(0, -2, 1f));
        hero.addView(clubs, new LinearLayout.LayoutParams(-1, 0, 1f));
        stack.addView(hero, new LinearLayout.LayoutParams(-1, 0, 0.92f));

        // ---- bottom: the two clubs side by side
        TeamStanding.Info h = TeamStanding.cached(home.prefs, match.homeId, match.league);
        TeamStanding.Info a = TeamStanding.cached(home.prefs, match.awayId, match.league);
        boolean oneTable = h != null && a != null && h.home && a.home && h.league.equals(a.league);
        LinearLayout panel = new LinearLayout(home);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(13), px(5), px(13), px(5));
        GradientDrawable dark = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF121A2C, 0xFF0C1220});
        panel.setBackground(dark);

        if (oneTable) {
            TextView both = text(Lang.t("كلاهما في ") + h.label, 10.5f, 0xFFFFE2A0, 700);
            both.setGravity(Gravity.CENTER);
            panel.addView(both, new LinearLayout.LayoutParams(-1, -2));
        } else if (h == null && a == null) {
            boolean asked = !TeamStanding.stale(home.prefs, match.homeId, match.league, System.currentTimeMillis());
            TextView none = text(asked ? Lang.t("ترتيب الفريقين غير متوفر في مصدر النتائج") : Lang.t("جارٍ جلب ترتيب الفريقين…"), 10.5f, 0xFFAAB2C2, 600);
            none.setGravity(Gravity.CENTER);
            panel.addView(none, new LinearLayout.LayoutParams(-1, -2));
        } else {
            LinearLayout heads = new LinearLayout(home);
            heads.setOrientation(LinearLayout.HORIZONTAL);
            heads.addView(leagueHead(h, Gravity.START), new LinearLayout.LayoutParams(0, -2, 1f));
            heads.addView(leagueHead(a, Gravity.END), new LinearLayout.LayoutParams(0, -2, 1f));
            panel.addView(heads, new LinearLayout.LayoutParams(-1, -2));
        }

        boolean sameGames = oneTable && h.played == a.played;
        panel.addView(compareRow(Lang.t("الترتيب"), h == null ? null : home.localDigits(h.rank), a == null ? null : home.localDigits(a.rank),
                oneTable ? Integer.compare(a.rank, h.rank) : 0, false), rowLp());
        panel.addView(compareRow(Lang.t("النقاط"), h == null ? null : home.localDigits(h.points), a == null ? null : home.localDigits(a.points),
                oneTable ? Integer.compare(h.points, a.points) : 0, false), rowLp());
        panel.addView(compareRow(sameGames ? Lang.t("لعب ") + home.localDigits(h.played) + Lang.t(" · فاز · تعادل · خسر") : Lang.t("لعب · فاز · تعادل · خسر"),
                h == null ? null : record(h, !sameGames), a == null ? null : record(a, !sameGames), 0, true), rowLp());
        panel.addView(compareRow(Lang.t("فارق الأهداف"), h == null ? null : difference(h.difference), a == null ? null : difference(a.difference),
                0, false), rowLp());
        panel.addView(formRow(match.homeForm, match.awayForm), rowLp());
        stack.addView(panel, new LinearLayout.LayoutParams(-1, 0, 1.08f));

        card.addView(stack, new FrameLayout.LayoutParams(-1, -1));
        card.setOnClickListener(v -> home.openMatch(match));
        focusGrow(card, 1.02f, px(16), false);
        matchCards.add(card);
        return card;
    }

    private LinearLayout.LayoutParams rowLp() {
        return new LinearLayout.LayoutParams(-1, 0, 1f);
    }

    /** White behind a crest, or a soft grey behind one drawn mostly in white so its shape still shows. */
    int medallionFill(String teamId) {
        return home.crestIsLight(teamId) ? 0xFFD9DFE8 : 0xFAFFFFFF;
    }

    private View wideClub(String teamId, String name, int color) {
        LinearLayout club = new LinearLayout(home);
        club.setOrientation(LinearLayout.VERTICAL);
        club.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout wrap = new FrameLayout(home);
        wrap.setBackground(glassBox(medallionFill(teamId), 0xFFFFFFFF, px(30)));
        wrap.setElevation(px(5));
        wrap.setPadding(px(8), px(8), px(8), px(8));
        ImageView crest = new ImageView(home);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        crest.setImageDrawable(home.crestFor(teamId, name, px(44), color));
        wrap.addView(crest, new FrameLayout.LayoutParams(-1, -1));
        club.addView(wrap, new LinearLayout.LayoutParams(px(56), px(56)));
        TextView label = text(name, 15f, Color.WHITE, 700);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setShadowLayer(px(3), 0, px(1), 0x99000000);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(4);
        club.addView(label, lp);
        return club;
    }

    /** "🏴 في الدوري الإنجليزي" over a club's figures; nothing when its standing isn't known. */
    private View leagueHead(TeamStanding.Info info, int gravity) {
        String flag = info == null || info.flag.isEmpty() ? "" : info.flag + " ";
        // The flag after the words: a flag's letters are left-to-right and would turn the line around.
        TextView head = text(info == null ? "" : Lang.t("في ") + info.label + (flag.isEmpty() ? "" : " " + flag.trim()), 10.5f, 0xFFFFE2A0, 700);
        head.setTextDirection(Lang.textDir());
        head.setSingleLine(true);
        head.setEllipsize(TextUtils.TruncateAt.END);
        head.setGravity(gravity | Gravity.CENTER_VERTICAL);
        return head;
    }

    /** The wins in green, the draws in grey, the losses in red; with the games played first when asked. */
    private CharSequence record(TeamStanding.Info info, boolean withPlayed) {
        android.text.SpannableStringBuilder out = new android.text.SpannableStringBuilder();
        if (withPlayed) {
            out.append(home.localDigits(info.played)).append("   ");
        }
        int[] values = {info.won, info.drawn, info.lost};
        int[] colors = {0xFF7FE0A8, 0xFFC3CAD6, 0xFFFF8A93};
        for (int i = 0; i < 3; i++) {
            int start = out.length();
            out.append(home.localDigits(values[i]));
            out.setSpan(new android.text.style.ForegroundColorSpan(colors[i]), start, out.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (i < 2) out.append("   ");
        }
        return out;
    }

    /** ESPN's "+8" or "-11", kept left to right with a true minus sign. */
    private String difference(String raw) {
        if (raw == null || raw.isEmpty()) return "—";
        String sign = raw.startsWith("-") ? "−" : raw.startsWith("+") ? "+" : "";
        String digits = raw.replace("-", "").replace("+", "");
        return "\u2066" + sign + home.localDigits(digits) + "\u2069";
    }

    /**
     * One line of the comparison: the home club's figure on the start side, the label in the middle, the away club's on
     * the end side. better: positive marks the home figure gold, negative the away one, zero neither.
     */
    private View compareRow(String label, CharSequence homeValue, CharSequence awayValue, int better, boolean coloured) {
        LinearLayout row = new LinearLayout(home);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(topRule());
        TextView h = text("", 13.5f, better > 0 ? 0xFFF0C66E : 0xFFEEF0F4, 700);
        h.setText(homeValue == null ? "—" : homeValue);
        h.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        h.setPadding(px(8), 0, px(8), 0);
        TextView k = text(label, 10.5f, 0xFFAAB2C2, 600);
        k.setGravity(Gravity.CENTER);
        k.setSingleLine(true);
        TextView a = text("", 13.5f, better < 0 ? 0xFFF0C66E : 0xFFEEF0F4, 700);
        a.setText(awayValue == null ? "—" : awayValue);
        a.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        a.setPadding(px(8), 0, px(8), 0);
        row.addView(h, new LinearLayout.LayoutParams(0, -1, 1f));
        row.addView(k, new LinearLayout.LayoutParams(px(118), -2));
        row.addView(a, new LinearLayout.LayoutParams(0, -1, 1f));
        return row;
    }

    /** A hairline along the top of a comparison line. */
    private Drawable topRule() {
        final android.graphics.Paint paint = new android.graphics.Paint();
        paint.setColor(0x17FFFFFF);
        final int thick = Math.max(1, px(0.6f));
        return new Drawable() {
            @Override public void draw(android.graphics.Canvas canvas) {
                android.graphics.Rect b = getBounds();
                canvas.drawRect(b.left, b.top, b.right, b.top + thick, paint);
            }
            @Override public void setAlpha(int alpha) { }
            @Override public void setColorFilter(android.graphics.ColorFilter filter) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** The last five of each club as coloured rounds, the newest on the start side: ف won, ت drawn, خ lost. */
    private View formRow(String homeForm, String awayForm) {
        LinearLayout row = new LinearLayout(home);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(topRule());
        row.addView(formDots(homeForm, Gravity.START), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView k = text(Lang.t("آخر ٥ مباريات"), 10.5f, 0xFFAAB2C2, 600);
        k.setGravity(Gravity.CENTER);
        row.addView(k, new LinearLayout.LayoutParams(px(118), -2));
        row.addView(formDots(awayForm, Gravity.END), new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private View formDots(String form, int gravity) {
        LinearLayout dots = new LinearLayout(home);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(gravity | Gravity.CENTER_VERTICAL);
        dots.setPadding(px(6), 0, px(6), 0);
        if (form == null || form.isEmpty()) {
            dots.addView(text("—", 13.5f, 0xFFEEF0F4, 700));
            return dots;
        }
        for (char c : form.toCharArray()) {
            String letter = c == 'W' ? Lang.t("ف") : c == 'D' ? Lang.t("ت") : Lang.t("خ");
            int colour = c == 'W' ? 0xFF2FA86A : c == 'D' ? 0xFF8B93A3 : 0xFFD64550;
            TextView dot = text(letter, 9f, Color.WHITE, 700);
            dot.setGravity(Gravity.CENTER);
            dot.setIncludeFontPadding(false);
            GradientDrawable round = new GradientDrawable();
            round.setShape(GradientDrawable.OVAL);
            round.setColor(colour);
            dot.setBackground(round);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(15), px(15));
            lp.setMarginEnd(px(3));
            dots.addView(dot, lp);
        }
        return dots;
    }

    /** 4.8.1-tv: the short word under a top button. */
    private static String topWord(int glyph, String desc) {
        if (glyph == Glyphs.SUN) return Lang.t("النهار"); // 4.11.4-tv: the word says what the icon shows
        if (glyph == Glyphs.MOON) return Lang.t("الليل");
        if (glyph == Glyphs.INPUT) return Lang.t("المصادر");
        if (glyph == Glyphs.APPS && !Edition.TV_LOOK) return Lang.t("المزيد");
        if (glyph == Glyphs.SPARK) return Lang.t("الوضع");
        if (glyph == Glyphs.WIFI) return Lang.t("الشبكة");
        if (glyph == Glyphs.SETTINGS) return Lang.t("الإعدادات");
        if (glyph == Glyphs.APPS) return Lang.t("القائمة");
        if (glyph == Glyphs.ARRANGE) return Lang.t("التطبيقات");
        return desc;
    }

    private View makeLuxuryTopIcon(int glyph, String desc, View.OnClickListener click) {
        FrameLayout btn = new FrameLayout(home);
        btn.setId(View.generateViewId());
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setContentDescription(desc);
        final ImageView iv = new ImageView(home);
        iv.setImageDrawable(new Glyphs(resolvedLuxuryGlyph(glyph), luxuryTopIconColor(glyph, false), M.px(22)));
        // 4.8.1-tv: every top button says what it is under its icon (the photo showed two sun-like icons side by side).
        if (Edition.TV_LOOK) {
            btn.addView(iv, new FrameLayout.LayoutParams(M.px(24), M.px(24), Gravity.CENTER_HORIZONTAL | Gravity.TOP));
            TextView word = text(topWord(glyph, desc), 10.5f, theme.textSecondary, 600);
            word.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            btn.addView(word, wl);
            btn.setMinimumWidth(M.px(58));
            btn.setPadding(px(8), px(5), px(8), px(4));
        } else {
            // 4.11.4-tv: the glass tab bar — the icon and its word under it (4.7 had the icon alone).
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(M.px(22), M.px(22), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
            il.topMargin = px(5);
            btn.addView(iv, il);
            TextView word = text(topWord(resolvedLuxuryGlyph(glyph), desc), 10f, theme.textSecondary, 700);
            word.setGravity(Gravity.CENTER);
            word.setSingleLine(true);
            FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            wl.bottomMargin = px(4);
            btn.addView(word, wl);
            btn.setMinimumWidth(px(58));
            btn.setPadding(px(6), 0, px(6), 0);
            luxuryTopWords.add(word);
        }
        luxuryTopIcons.add(iv);
        luxuryTopGlyphIds.add(glyph);
        btn.setBackground(glassBox(Color.TRANSPARENT, Color.TRANSPARENT, px(22)));
        btn.setOnClickListener(click);
        btn.setOnFocusChangeListener((v, focused) -> {
            boolean showFoc = focused && !v.isInTouchMode();
            if (luxuryTopCapsule instanceof GlassTabBar) {
                // 4.11.4-tv: the lens moves to the button; the word under it brightens.
                ((GlassTabBar) luxuryTopCapsule).focusOn(showFoc ? v : null);
                refreshLuxuryTopIcons();
            } else {
                int fBg = ed() ? 0xFF070705 : (theme.light ? 0xFF3E3328 : 0xFFFFE08A);
                v.setBackground(glassBox(showFoc ? fBg : Color.TRANSPARENT, showFoc ? fBg : Color.TRANSPARENT, px(22)));
            }
            iv.setImageDrawable(new Glyphs(resolvedLuxuryGlyph(glyph), luxuryTopIconColor(glyph, showFoc), M.px(22)));
            // 4.9.1-tv: the circle stays inside the capsule (the owner's photo showed it bigger than the capsule); the
            // icon in it pops instead, with 4.7's timing.
            float pop = Edition.TV_LOOK ? 1.16f : 1.1f;
            iv.animate().scaleX(focused ? pop : 1f).scaleY(focused ? pop : 1f)
                    .setDuration(SaraTvMotion.reduceMotion(home) ? 0L : TvBackdrops.Metrics.FOCUS_ANIM_MS)
                    .setInterpolator(TvBackdrops.Metrics.FOCUS_EASE).start();
            if (focused) {
                lastFocusedId = v.getId();
                lastFocusedTag = null;
                scroll.smoothScrollTo(0, 0);
            }
        });
        return btn;
    }

    /**
     * 100% deterministic 2D D-pad router for the Luxury 3-column layout.
     * Owns UP, DOWN, LEFT, RIGHT completely so Android's geometric FocusFinder never jumps randomly.
     */
    private void playNavSound(int code, boolean moved) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) home.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            if (!moved) {
                am.playSoundEffect(android.media.AudioManager.FX_KEYPRESS_INVALID);
                return;
            }
            int fx = android.media.AudioManager.FX_FOCUS_NAVIGATION_RIGHT;
            if (code == KeyEvent.KEYCODE_DPAD_UP) fx = android.media.AudioManager.FX_FOCUS_NAVIGATION_UP;
            else if (code == KeyEvent.KEYCODE_DPAD_DOWN) fx = android.media.AudioManager.FX_FOCUS_NAVIGATION_DOWN;
            else if (code == KeyEvent.KEYCODE_DPAD_LEFT) fx = android.media.AudioManager.FX_FOCUS_NAVIGATION_LEFT;
            am.playSoundEffect(fx);
        } catch (Exception ignored) {
        }
    }

    /** Aerial-TV style edge bounce feedback when hitting a row/column boundary (never jumps randomly!). */
    private void bounceEdge(final View v, int code) {
        if (v == null) return;
        float dx = (code == KeyEvent.KEYCODE_DPAD_LEFT) ? -px(6) : (code == KeyEvent.KEYCODE_DPAD_RIGHT ? px(6) : 0f);
        float dy = (code == KeyEvent.KEYCODE_DPAD_UP) ? -px(5) : (code == KeyEvent.KEYCODE_DPAD_DOWN ? px(5) : 0f);
        v.animate().cancel();
        v.animate().translationX(dx).translationY(dy).setDuration(70L).withEndAction(() ->
                v.animate().translationX(0f).translationY(0f).setDuration(110L).start()
        ).start();
    }

    /** A view the D-pad may land on now: on the screen, focusable, and not faded out (the radio door/logo swap). */
    private static boolean usable(View v) {
        return v != null && v.isShown() && v.isFocusable() && v.isEnabled() && v.getAlpha() > 0.5f;
    }

    /** The first usable of the candidates, in order. */
    private static View firstUsable(View... candidates) {
        for (View v : candidates) {
            if (usable(v)) return v;
        }
        return null;
    }

    private View quranPrev() {
        return luxuryQuranStepBtns.size() > 0 ? luxuryQuranStepBtns.get(0) : null;
    }

    private View quranNext() {
        return luxuryQuranStepBtns.size() > 1 ? luxuryQuranStepBtns.get(1) : null;
    }

    /** 4.12.0-tv: the pill of the mode playing (where the remote goes up to from the disc). */
    private View activeModePill() {
        int[] modes = {QuranTvPlayer.MODE_SURAH, QuranTvPlayer.MODE_RADIO, QuranTvPlayer.MODE_FM};
        for (int i = 0; i < luxuryModePills.size() && i < modes.length; i++) {
            if (modes[i] == quran.mode()) return luxuryModePills.get(i);
        }
        return null;
    }

    private View firstMatch() {
        return matchCards.isEmpty() ? null : matchCards.get(0);
    }

    private View lastMatch() {
        return matchCards.isEmpty() ? null : matchCards.get(matchCards.size() - 1);
    }

    private View firstTop() {
        return luxuryTopBtns.isEmpty() ? null : luxuryTopBtns.get(0);
    }

    private View lastTop() {
        return luxuryTopBtns.isEmpty() ? null : luxuryTopBtns.get(luxuryTopBtns.size() - 1);
    }

    /** 4.11.0-tv: what is under a card — the apps row if shown (0 start, 1 middle, 2 end). */
    private View below(int where) {
        if (!tiles.isEmpty()) return tileAt(where == 0 ? 0 : where == 2 ? columns() - 1 : Math.min(columns() - 1, 1));
        return null;
    }

    private View tileAt(int index) {
        return tiles.isEmpty() ? null : tiles.get(Math.max(0, Math.min(tiles.size() - 1, index)));
    }

    /**
     * Deterministic D-pad router of the home (Android's geometric focus search jumps between the cards here).
     * Right-to-left: "forward" is LEFT, so LEFT always lands on what is visually to the left. The layout it walks:
     * <pre>
     *   top bar ......................................... [apps · day/night · wifi · settings · menu]
     *   Quran card                 | matches / sport     | prayers & news card
     *     [door/logo]      [star]  |                     |   [speaker]
     *     [prev] [play] [next]     |  card card card ... |   (card: OK opens prayers & news)
     *     [wird chip]              |                     |   [prev news] [next news]
     *     [reciters & radios]      |                     |
     *   apps row: tile tile tile ... «كل التطبيقات»
     * </pre>
     * At an edge it bounces and plays the "invalid" sound instead of jumping.
     */
    private void handleLuxuryDpad(int code) {
        View cur = view.findFocus();
        if (cur == null || !isManagedFocusable(cur)) {
            restoreFocus();
            return;
        }
        if (stage != null) {
            // 4.13.0-tv: design B's rows (top bar · hero · chips · dock).
            View to = stage.dpad(cur, code, tiles);
            if (to == cur) {
                playNavSound(code, true); // the hero turned a match page
            } else if (to != null && usable(to)) {
                to.requestFocus();
                playNavSound(code, true);
            } else {
                bounceEdge(cur, code);
                playNavSound(code, false);
            }
            return;
        }
        boolean rtl = isRtl();
        boolean fwd = rtl ? (code == KeyEvent.KEYCODE_DPAD_LEFT) : (code == KeyEvent.KEYCODE_DPAD_RIGHT);
        boolean back = rtl ? (code == KeyEvent.KEYCODE_DPAD_RIGHT) : (code == KeyEvent.KEYCODE_DPAD_LEFT);
        boolean up = (code == KeyEvent.KEYCODE_DPAD_UP);
        boolean down = (code == KeyEvent.KEYCODE_DPAD_DOWN);
        int cols = columns();

        View prev = quranPrev();
        View next = quranNext();
        View wird = firstUsable(luxuryWirdChip);
        View belowDisc = firstUsable(luxuryWirdChip, luxuryQuranSwitchBtn);
        // 4.12.0-tv: the car player — pills on top, tools at the bottom.
        View activePill = activeModePill();
        View firstPill = luxuryModePills.isEmpty() ? null : luxuryModePills.get(0);
        View lastPill = luxuryModePills.isEmpty() ? null : luxuryModePills.get(luxuryModePills.size() - 1);
        View[] qTools = quranTools();
        int pIdx = luxuryModePills.indexOf(cur);
        int qIdx = -1;
        for (int k = 0; k < qTools.length; k++) if (qTools[k] == cur) qIdx = k;
        View centre = firstUsable(firstMatch(), luxuryPrayerNewsCard);
        View target = null;

        int topIdx = luxuryTopBtns.indexOf(cur);
        int mIdx = matchCards.indexOf(cur);
        int tIdx = tiles.indexOf(cur);
        if (topIdx >= 0) {
            // 1. Top bar
            if (fwd && topIdx + 1 < luxuryTopBtns.size()) target = luxuryTopBtns.get(topIdx + 1);
            else if (back && topIdx > 0) target = luxuryTopBtns.get(topIdx - 1);
            else if (back && topIdx == 0) target = firstUsable(luxuryUpdateStar); // 4.9.0: the update star
            else if (down) target = firstUsable(luxuryNewsSpeaker, luxuryPrayerNewsCard, firstMatch(), luxuryQuranPlayBtn);
        } else if (cur == luxuryUpdateStar) {
            // 4.9.0: the update star at the brand
            if (fwd) target = firstTop();
            else if (down) target = firstUsable(activePill, luxuryQuranPlayBtn);
        } else if (pIdx >= 0) {
            // 2. (4.12.0-tv) The mode pills «سور | إذاعات | FM»
            if (fwd) target = pIdx + 1 < luxuryModePills.size() ? luxuryModePills.get(pIdx + 1) : centre;
            else if (back && pIdx > 0) target = luxuryModePills.get(pIdx - 1);
            else if (up) target = firstUsable(luxuryUpdateStar, firstTop());
            else if (down) target = luxuryQuranPlayBtn;
        } else if (cur == luxuryQuranPlayBtn) {
            // 3. Previous · play · next
            if (back) target = firstUsable(prev);
            else if (fwd) target = firstUsable(next, centre);
            else if (up) target = firstUsable(activePill, firstPill, firstTop());
            else if (down) target = belowDisc;
        } else if (cur == prev || cur == next) {
            boolean isPrev = cur == prev;
            if (isPrev && fwd) target = luxuryQuranPlayBtn;
            else if (!isPrev && back) target = luxuryQuranPlayBtn;
            else if (!isPrev && fwd) target = centre;
            else if (up) target = isPrev ? firstUsable(firstPill, firstTop()) : firstUsable(lastPill, firstTop());
            else if (down) target = belowDisc;
        } else if (cur == wird) {
            if (up) target = luxuryQuranPlayBtn;
            else if (down) target = firstUsable(luxuryQuranSwitchBtn, luxuryStarBtn);
            else if (fwd) target = centre;
        } else if (qIdx >= 0) {
            // (4.12.0-tv) The tools: favourite · library · sleep timer · save
            if (fwd) {
                for (int k = qIdx + 1; k < qTools.length && target == null; k++) target = firstUsable(qTools[k]);
                if (target == null) target = centre;
            } else if (back) {
                for (int k = qIdx - 1; k >= 0 && target == null; k--) target = firstUsable(qTools[k]);
            } else if (up) {
                target = firstUsable(wird, qIdx == 0 ? prev : (qIdx == qTools.length - 1 ? next : luxuryQuranPlayBtn), luxuryQuranPlayBtn);
            } else if (down) {
                target = below(0);
            }
        } else if (mIdx >= 0) {
            // 4. Match / sport cards
            if (back) target = mIdx == 0 ? firstUsable(next, luxuryQuranPlayBtn) : matchCards.get(mIdx - 1);
            else if (fwd) target = mIdx + 1 < matchCards.size() ? matchCards.get(mIdx + 1) : luxuryPrayerNewsCard;
            else if (up) target = luxuryTopBtns.isEmpty() ? null : luxuryTopBtns.get(Math.min(1, luxuryTopBtns.size() - 1));
            else if (down) target = tiles.isEmpty() ? below(1) : tileAt(Math.min(cols - 1, mIdx + 1));
        } else if (cur == luxuryPrayerNewsCard) {
            // 5. The prayers & news card and its controls
            if (back) target = firstUsable(lastMatch(), next, luxuryQuranPlayBtn);
            else if (up) target = firstUsable(luxuryNewsSpeaker, lastTop());
            else if (down) target = firstUsable(luxuryNewsPrev, luxuryNewsNext, below(2));
        } else if (cur == luxuryNewsSpeaker) {
            if (up) target = lastTop();
            else if (down) target = luxuryPrayerNewsCard;
            else if (back) target = firstUsable(lastMatch(), luxuryQuranPlayBtn);
        } else if (cur == luxuryNewsPrev || cur == luxuryNewsNext) {
            boolean isPrev = cur == luxuryNewsPrev;
            if (isPrev && fwd) target = firstUsable(luxuryNewsNext);
            else if (!isPrev && back) target = firstUsable(luxuryNewsPrev);
            else if (isPrev && back) target = firstUsable(lastMatch(), luxuryQuranPlayBtn);
            else if (up) target = luxuryPrayerNewsCard;
            else if (down) target = below(2);
        } else if (tIdx >= 0) {
            // 6. The apps row (one row on the home; the rest is in «كل التطبيقات»)
            int r = tIdx / cols;
            int col = tIdx % cols;
            if (back && col > 0) {
                target = tiles.get(tIdx - 1);
            } else if (fwd && col < cols - 1 && tIdx + 1 < tiles.size()) {
                target = tiles.get(tIdx + 1);
            } else if (down && tIdx + cols < tiles.size()) {
                target = tiles.get(tIdx + cols);
            } else if (up) {
                if (r > 0) {
                    target = tiles.get(tIdx - cols);
                } else if (col == 0) {
                    target = firstUsable(luxuryQuranSwitchBtn, luxuryQuranPlayBtn);
                } else if (col >= cols - 1 || col >= tiles.size() - 1) {
                    target = firstUsable(luxuryNewsNext, luxuryNewsPrev, luxuryPrayerNewsCard);
                } else if (!matchCards.isEmpty()) {
                    target = matchCards.get(Math.min(matchCards.size() - 1, Math.max(0, col - 1)));
                } else {
                    target = firstUsable(luxuryPrayerNewsCard, luxuryQuranPlayBtn);
                }
            }
        }

        if (target != null && target != cur && usable(target)) {
            target.requestFocus();
            if (matchCards.contains(target)) {
                scrollMatchIntoView(target);
            }
            playNavSound(code, true);
        } else {
            bounceEdge(cur, code);
            playNavSound(code, false);
        }
    }

    /** Clean 3-tier Aerial-TV-style focus wiring for Luxury Layout: Top Bar <-> (Quran + Matches) <-> Apps Dock. */
    private void wireLuxuryFocus() {
        luxuryMidRail.clear();
        if (luxuryQuranPlayBtn != null) luxuryMidRail.add(luxuryQuranPlayBtn);
        if (luxuryQuranSwitchBtn != null) luxuryMidRail.add(luxuryQuranSwitchBtn);
        luxuryMidRail.addAll(matchCards);

        View topAnchor = !luxuryTopBtns.isEmpty() ? luxuryTopBtns.get(0) : null;
        View midAnchor = !luxuryMidRail.isEmpty() ? luxuryMidRail.get(0) : null;
        View tileAnchor = !tiles.isEmpty() ? tiles.get(0) : null;

        // Tier 1: Top bar -> Down to Mid rail
        for (int i = 0; i < luxuryTopBtns.size(); i++) {
            View cur = luxuryTopBtns.get(i);
            cur.setNextFocusUpId(cur.getId());
            if (midAnchor != null) cur.setNextFocusDownId(midAnchor.getId());
        }

        // Tier 2: Mid rail (Quran Play + Switch + Match Cards) -> Up to Top bar, Down to Apps Dock
        for (int i = 0; i < luxuryMidRail.size(); i++) {
            View cur = luxuryMidRail.get(i);
            if (topAnchor != null) cur.setNextFocusUpId(topAnchor.getId());
            if (tileAnchor != null) cur.setNextFocusDownId(tileAnchor.getId());
        }

        // Tier 3: Apps Dock grid -> Top row Up goes straight to Mid rail!
        int cols = columns();
        int g = tiles.size();
        for (int j = 0; j < g; j++) {
            View cur = tiles.get(j);
            int r = j / cols;
            int col = j % cols;
            if (r == 0) {
                // Map right columns to Quran, center/left columns to Matches!
                View upTarget = (col == 0 && luxuryQuranPlayBtn != null) ? luxuryQuranPlayBtn
                        : (!matchCards.isEmpty() ? matchCards.get(Math.min(matchCards.size() - 1, Math.max(0, col - 1))) : midAnchor);
                if (upTarget != null) cur.setNextFocusUpId(upTarget.getId());
            } else {
                cur.setNextFocusUpId(tiles.get(j - cols).getId());
            }
            if (j + cols < g) {
                cur.setNextFocusDownId(tiles.get(j + cols).getId());
            } else {
                cur.setNextFocusDownId(cur.getId());
            }
        }
    }

    /** Expanded Liquid Glass Prayer Times, Weather & Full Arabic News Modal (opened by clicking Prayer/News card). */
    /**
     * 4.12.1-tv: today's weather in the prayer window — now (sky, temperature, feels-like, high and low), the rain,
     * the wind with where it comes from and the humidity, the coming hours with their rain, and the air.
     */
    private void addWeatherSection(LinearLayout root) {
        Weather.Now w = Weather.cached(home.prefs);
        long now = System.currentTimeMillis();
        TextView head = dtext(Lang.t("الطقس الآن والساعات القادمة"), 15f, theme.gold, 700);
        head.setPadding(0, dpx(14), 0, dpx(6));
        root.addView(head);
        if (w == null) {
            root.addView(dtext(Lang.t("جارٍ تحميل الطقس..."), 13f, theme.textSecondary, 500));
            return;
        }
        int cellFill = theme.light ? 0x148A5B14 : 0x1AFFFFFF;

        // Now: icon, temperature, the sky and feels-like · high · low; then rain, wind, humidity.
        LinearLayout nowRow = new LinearLayout(home);
        nowRow.setOrientation(LinearLayout.HORIZONTAL);
        nowRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(home);
        icon.setImageDrawable(new Weather.Icon(Weather.iconType(w.code, w.day), theme.gold, dpx(40)));
        nowRow.addView(icon, new LinearLayout.LayoutParams(dpx(44), dpx(44)));
        TextView temp = dtext(home.localDigits((int) Math.round(w.temp)) + "°", 34f, theme.textPrimary, 700);
        temp.setPadding(dpx(10), 0, dpx(12), 0);
        nowRow.addView(temp);
        LinearLayout sky = new LinearLayout(home);
        sky.setOrientation(LinearLayout.VERTICAL);
        sky.addView(dtext(Weather.skyText(w.code), 14.5f, theme.textPrimary, 700));
        String more = Lang.t("العظمى") + " " + home.localDigits((int) Math.round(w.max)) + "°  ·  "
                + Lang.t("الصغرى") + " " + home.localDigits((int) Math.round(w.min)) + "°";
        if (!Double.isNaN(w.feels)) more += "  ·  " + Lang.t("الإحساس") + " " + home.localDigits((int) Math.round(w.feels)) + "°";
        sky.addView(dtext(more, 12f, theme.textSecondary, 600));
        nowRow.addView(sky, new LinearLayout.LayoutParams(0, -2, 1f));
        String[][] stats = {
                {w.rainToday >= 0 ? home.localDigits(w.rainToday) + "٪" : "—", Lang.t("المطر اليوم")},
                {w.wind >= 0 ? home.localDigits((int) Math.round(w.wind)) + " " + Lang.t("كم/س") : "—",
                        Lang.t("الرياح") + (w.windFrom >= 0 ? " · " + Weather.windFromText(w.windFrom) : "")},
                {w.humidity >= 0 ? home.localDigits(w.humidity) + "٪" : "—", Lang.t("الرطوبة")}};
        for (String[] st : stats) {
            LinearLayout c = new LinearLayout(home);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dpx(12), dpx(6), dpx(12), dpx(6));
            c.setBackground(glassBox(cellFill, Color.TRANSPARENT, dpx(12)));
            c.addView(dtext(st[0], 14f, theme.textPrimary, 700));
            c.addView(dtext(st[1], 11f, theme.textSecondary, 600));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginStart(dpx(8));
            nowRow.addView(c, lp);
        }
        root.addView(nowRow, new LinearLayout.LayoutParams(-1, -2));

        // The coming hours: time, sky, temperature, a bar and the chance of rain.
        List<Weather.Hour> hours = Weather.upcoming(w, now - 3600000L, 9);
        if (!hours.isEmpty()) {
            LinearLayout strip = new LinearLayout(home);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            java.text.SimpleDateFormat hf = new java.text.SimpleDateFormat("h a", Lang.locale());
            hf.setTimeZone(Places.zone(home.prefs));
            for (int i = 0; i < hours.size(); i++) {
                Weather.Hour hr = hours.get(i);
                boolean current = hr.time <= now;
                LinearLayout c = new LinearLayout(home);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.setPadding(0, dpx(6), 0, dpx(6));
                c.setBackground(glassBox(current ? (theme.light ? 0xFF3E3328 : theme.activePrayerBg) : cellFill,
                        current ? theme.gold : Color.TRANSPARENT, dpx(12)));
                c.addView(dtext(current ? Lang.t("الآن") : home.localDigits(hf.format(new java.util.Date(hr.time))), 11.5f,
                        current ? 0xFFFFE599 : theme.textSecondary, 600));
                ImageView hi = new ImageView(home);
                hi.setImageDrawable(new Weather.Icon(Weather.iconType(hr.code, hr.day), current ? 0xFFFFE599 : theme.gold, dpx(20)));
                LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(dpx(22), dpx(22));
                hiLp.topMargin = dpx(3);
                c.addView(hi, hiLp);
                c.addView(dtext(home.localDigits((int) Math.round(hr.temp)) + "°", 13.5f, current ? Color.WHITE : theme.textPrimary, 700));
                int chance = Math.max(0, hr.rain);
                View bar = new View(home);
                bar.setBackground(glassBox(0xFF4A8FD6, Color.TRANSPARENT, dpx(3)));
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dpx(10), Math.max(dpx(2), dpx(22) * chance / 100));
                bLp.topMargin = dpx(22) - bLp.height + dpx(3);
                c.addView(bar, bLp);
                c.addView(dtext(hr.rain >= 0 ? home.localDigits(chance) + "٪" : "—", 11f, current ? 0xFFB9D8FF : 0xFF2F6FAE, 700));
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
                if (i > 0) cLp.setMarginStart(dpx(6));
                strip.addView(c, cLp);
            }
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = dpx(10);
            root.addView(strip, sLp);
        }

        // The air: its grade and the dust, when the air-quality server answered.
        if (w.aqi >= 0) {
            String air = Lang.t("جودة الهواء:") + " " + Weather.airText(w.aqi);
            if (w.dust >= 0) air += "  ·  " + Lang.t("الغبار") + " " + home.localDigits((int) Math.round(w.dust)) + " " + Lang.t("ميكروغرام/م³");
            int ink = w.aqi <= 40 ? 0xFF2E9D5B : w.aqi <= 60 ? 0xFFB7791F : 0xFFC0392B;
            TextView airLine = dtext(air, 12.5f, ink, 700);
            airLine.setPadding(0, dpx(8), 0, 0);
            root.addView(airLine);
        }
    }

    void openPrayerNewsModal() {
        if (StageB.ON && Edition.IS_TV && !NEWS_ON) { // 4.13.1-tv: design B's sheet (fits the screen, no scrolling)
            PrayerWeatherB.show(this);
            return;
        }
        home.refreshNews(true);
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(dpx(26), dpx(22), dpx(26), dpx(20));
        root.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme,
                theme.light ? 0xF7FFFDF8 : 0xF50E1525, theme.gold, dpx(24)));

        long now = System.currentTimeMillis();
        String city = Places.hereName(home, home.prefs);
        Weather.Now w = Weather.cached(home.prefs);
        String hijri = HijriEvents.hijriLabel(now);
        String greg = new SimpleDateFormat(Lang.t("EEEE، d MMMM yyyy"), Locale.getDefault()).format(new Date(now));

        // Top Header: Title + City/Weather + Date
        LinearLayout header = new LinearLayout(home);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout hLeft = new LinearLayout(home);
        hLeft.setOrientation(LinearLayout.VERTICAL);
        hLeft.addView(dtext(NEWS_ON ? Lang.t("🕌 مواقيت الصلاة وآخر الأخبار") : Lang.t("🕌 مواقيت الصلاة وطقس اليوم"), 21f, theme.gold, 700));
        hLeft.addView(dtext(greg + (hijri.isEmpty() ? "" : "  ·  " + hijri), 12.5f, theme.textSecondary, 500));
        header.addView(hLeft, new LinearLayout.LayoutParams(0, -2, 1f));

        String wBadge = "📍 " + city + (w != null ? "  ·  " + home.localDigits((int) Math.round(w.temp)) + "°" : "");
        TextView weatherPill = dtext(wBadge, 14f, theme.textPrimary, 700);
        weatherPill.setPadding(dpx(14), dpx(7), dpx(14), dpx(7));
        weatherPill.setBackground(glassBox(theme.light ? 0x229A6A1E : 0x26FFFFFF, theme.activePrayerBorder, dpx(999)));
        header.addView(weatherPill);
        root.addView(header);

        // Next Prayer Live Countdown Banner
        long[] times = Prayers.timesFor(home.prefs, now);
        long[] next = Prayers.next(home.prefs, now);
        int nextIdx = (next != null && next.length > 0) ? (int) next[0] : -1;
        if (next != null && next.length >= 2) {
            String nextName = home.getString(Prayers.NAMES[nextIdx]);
            String remain = home.shortCountdown(Math.max(60_000L, next[1] - now));
            TextView cd = dtext(Lang.t("الصلاة القادمة: ") + nextName + Lang.t("  ·  بعد ") + remain, 14.5f,
                    theme.light ? 0xFFFFE599 : 0xFFFFE599, 700);
            cd.setGravity(Gravity.CENTER);
            cd.setPadding(dpx(16), dpx(9), dpx(16), dpx(9));
            cd.setBackground(glassBox(theme.light ? 0xFF3E3328 : 0xCC1E293B, theme.gold, dpx(12)));
            LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(-1, -2);
            cdLp.topMargin = dpx(14);
            cdLp.bottomMargin = dpx(14);
            root.addView(cd, cdLp);
        }

        // Full 6 Prayer Times Horizontal Strip (Fajr, Sunrise, Dhuhr, Asr, Maghrib, Isha)
        LinearLayout pStrip = new LinearLayout(home);
        pStrip.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 6 && i < times.length; i++) {
            boolean coming = (i == nextIdx);
            LinearLayout cell = new LinearLayout(home);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dpx(8), dpx(10), dpx(8), dpx(10));
            cell.setBackground(glassBox(
                    coming ? (theme.light ? 0xFF3E3328 : theme.activePrayerBg) : (theme.light ? 0x188A5B14 : 0x1EFFFFFF),
                    coming ? theme.gold : Color.TRANSPARENT, dpx(12)));
            cell.addView(dtext(home.getString(Prayers.NAMES[i]), 12.5f,
                    coming ? 0xFFFFE599 : theme.textSecondary, coming ? 700 : 600));
            TextView tvT = dtext(Prayers.timeText(home, home.prefs, times[i]), 14f,
                    coming ? Color.WHITE : theme.textPrimary, 700);
            tvT.setPadding(0, dpx(4), 0, 0);
            cell.addView(tvT);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i < 5) cLp.setMarginEnd(dpx(8));
            pStrip.addView(cell, cLp);
        }
        root.addView(pStrip);

        if (NEWS_ON) {
            // Expanded News Section
            TextView newsH = dtext(Lang.t("📰 آخر الأخبار العاجلة"), 15f, theme.gold, 700);
            newsH.setPadding(0, dpx(16), 0, dpx(8));
            root.addView(newsH);

            LinearLayout newsList = new LinearLayout(home);
            newsList.setOrientation(LinearLayout.VERTICAL);
            newsList.setPadding(dpx(14), dpx(10), dpx(14), dpx(10));
            newsList.setBackground(glassBox(theme.light ? 0x148A5B14 : 0x1AFFFFFF, theme.glassBorder, dpx(14)));

            int shownNews = 0;
            // 4.6.3-car: from the news kept since 4.6.1 (the old headline keys are gone), newest first, sources in turn.
            ArrayList<String> freshNews = new ArrayList<>();
            for (NewsFeed.Item it : NewsFeed.rotation(home.prefs, NewsSources.enabled(home.prefs), 3, 5)) {
                freshNews.add(it.title + " · " + NewsSources.name(it.source));
            }
            for (int i = 0; i < Math.min(5, freshNews.size()); i++) {
                TextView item = dtext("•  " + freshNews.get(i), 13.5f, theme.textPrimary, 500);
                item.setMaxLines(2);
                item.setEllipsize(TextUtils.TruncateAt.END);
                item.setPadding(0, dpx(5), 0, dpx(5));
                newsList.addView(item);
                shownNews++;
            }
            if (shownNews == 0) {
                newsList.addView(dtext(Lang.t("جاري تحديث عناوين الأخبار..."), 13f, theme.textSecondary, 500));
            }
            root.addView(newsList);
        }

        if (!NEWS_ON) addWeatherSection(root);

        // Action Buttons Row: Change City · Refresh · Close
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout actions = new LinearLayout(home);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
        aLp.topMargin = dpx(16);

        TextView cityBtn = dtext(Lang.t("📍 تغيير المدينة"), 13.5f, theme.textPrimary, 700);
        cityBtn.setPadding(dpx(18), dpx(9), dpx(18), dpx(9));
        cityBtn.setFocusable(true);
        cityBtn.setClickable(true);
        cityBtn.setBackground(glassBox(theme.light ? 0x228A5B14 : 0x28FFFFFF, theme.activePrayerBorder, dpx(12)));
        cityBtn.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            openCityPicker(false);
        });
        focusGrow(cityBtn, 1.06f, dpx(12), false);

        TextView closeBtn = dtext(Lang.t("إغلاق"), 13.5f, 0xFF141008, 700);
        closeBtn.setPadding(dpx(24), dpx(9), dpx(24), dpx(9));
        closeBtn.setFocusable(true);
        closeBtn.setClickable(true);
        closeBtn.setBackground(glassBox(theme.gold, Color.WHITE, dpx(12)));
        closeBtn.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        focusGrow(closeBtn, 1.06f, dpx(12), false);

        LinearLayout.LayoutParams bGap = new LinearLayout.LayoutParams(-2, -2);
        bGap.setMarginEnd(dpx(10));
        actions.addView(cityBtn, bGap);
        actions.addView(closeBtn);
        root.addView(actions, aLp);

        // 4.12.1-tv: with the weather the window can be taller than a small screen: it scrolls then.
        ScrollView frame = new ScrollView(home);
        frame.setFillViewport(true);
        frame.addView(root, new ScrollView.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(home).setView(frame).create();
        holder[0] = dialog;
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(dpx(760), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        root.post(closeBtn::requestFocus);
    }
}
