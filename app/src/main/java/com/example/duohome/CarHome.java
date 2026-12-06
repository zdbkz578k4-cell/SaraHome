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
 * The car home screen (named from the TV edition it began as): brand, date and quick buttons on top; the Quran card,
 * matches and prayer/news cards; one row of apps. Touch first; steering-wheel media keys, and the arrows and OK of a
 * keyboard or the box's mouse remote, also work.
 */
final class CarHome {
    static final String PREF_CITY_CHOSEN = "tv_city_chosen";
    static final String PREF_APP_ORDER = "tv_app_order";
    static final String PREF_PRAYER_BANNER = "tv_prayer_banner";
    static final String AUTO = "auto";
    static final String ON = "on";
    static final String OFF = "off";
    static final int DEFAULT_COLUMNS = 8;

    private int columns() {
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
    static final float LAYOUT_HEIGHT = 392f;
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
    /** 4.8.1: the library button of the card's tools row (was the «القراء والإذاعات» pill). */
    FrameLayout luxuryQuranSwitchBtn;
    final List<TextView> luxuryModePills = new ArrayList<>();
    LinearLayout luxuryBarRow;
    TextView luxuryElapsed;
    TextView luxuryRemain;
    ImageView luxuryLibIcon;
    ImageView luxurySleepIcon;
    FrameLayout luxurySleepBtn;
    TextView luxurySleepBadge;
    CarUi.SaveRing luxurySaveRing;
    FrameLayout luxurySaveBtn;
    FrameLayout luxuryStarBtn;
    final List<FrameLayout> luxuryQuranTools = new ArrayList<>();
    private CarUi.HitTargets quranHits;
    /** The sleep timer: playback stops at this time (0: off), or at the end of the surah playing when armed. */
    private long sleepAt;
    private boolean sleepEndOfSurah;
    private int sleepSurah;
    /** The surah being saved for the road from the card: "server|surah" → percent. */
    private final java.util.Map<String, Integer> cardDownloads = new java.util.HashMap<>();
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
    /** The drive mode, «إلى أين؟» and the travel companion. */
    final DriveScreen drive;
    /** The passengers' screen on a second display. */
    final RearScreen rear;
    private final Runnable barTick = new Runnable() {
        @Override public void run() {
            checkSleepEndOfSurah();
            updateRecitationBar();
            if (drive.active()) drive.update();
            if (quran.state() == QuranTvPlayer.STATE_PLAYING && quran.mode() == QuranTvPlayer.MODE_SURAH) {
                view.postDelayed(this, 2000);
            }
        }
    };
    TextView luxuryPrayerTitle;
    View luxuryVDiv;
    final List<ImageView> luxuryTopIcons = new ArrayList<>();
    final List<Integer> luxuryTopGlyphIds = new ArrayList<>();
    LinearLayout luxuryPrayerNewsCard;
    LinearLayout luxuryPrayersCol;
    TextView luxuryNewsHead;
    TextView luxuryNewsBody;
    TextView luxuryWeatherFoot;
    /** 4.6.1-car: the news as one headline in full, its source and age, two rings and the dots; the speaker in the head. */
    LinearLayout luxuryNewsBox;
    TextView luxuryNpPill;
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
            home.refreshLocation(false);
            refreshInfo();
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
            if (!drive.moving() && (newsVoice == null || !newsVoice.speaking()) && newsItems.size() > 1) {
                newsIndex = (newsIndex + 1) % newsItems.size();
                renderNews(true);
            }
            handler.postDelayed(this, NEWS_TURN_MS);
        }
    };
    static final long NEWS_TURN_MS = 30000L;
    /** TvBackdrops.PREF_BG_STAMP when the backdrop was last drawn. */
    private int lastBgStamp;
    CarHome(HomeActivity home) {
        this.home = home;
        this.quran = new QuranTvPlayer(home, home.prefs);
        this.library = new QuranLibrary(this);
        this.drive = new DriveScreen(this);
        this.rear = new RearScreen(this);
        this.theme = TvBackdrops.byId(TvBackdrops.resolveThemeId(home.prefs, System.currentTimeMillis()));
        this.lastBgStamp = home.prefs.getInt(TvBackdrops.PREF_BG_STAMP, 0);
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
        // 4.6.3-car: no dock row (the apps are behind «التطبيقات» at the top), so the home needs 392 of the old 540 units
        // of height. On the car's wide screen the height decides the size: everything is drawn about a third larger.
        scale = Math.max(0.7f, Math.min(3f, Math.min(widthDp / 960f, heightDp / LAYOUT_HEIGHT)));
        M = new TvBackdrops.Metrics(home, scale);
        // The windows (lists, pages, «التطبيقات») keep the size they had with the dock: the larger home is for glancing,
        // and a window drawn a third larger would no longer fit the car's low screen.
        dialogScale = Math.max(0.7f, Math.min(3f, Math.min(widthDp / 960f, heightDp / 540f)));
        float density = home.getResources().getDisplayMetrics().density;
        padX = Math.round(widthDp * 0.024f * density);
        padY = Math.round(heightDp * 0.016f * density);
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
        column.setPadding(padX, padY, padX, padY);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        scroll.addView(column, new FrameLayout.LayoutParams(-1, -2));
        view.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        // 4.8.4-car: the cards follow the screen's height (see fitHeroToScreen).
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot || heroFitted == 0) v.post(this::fitHeroToScreen);
        });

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

        matchesEmpty = text(L10n.t("جارٍ تحديث جدول المباريات..."), 13, theme.textSecondary, 500);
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
        TextView moveSave = text(L10n.t("حفظ الترتيب"), 12.5f, 0xFFFFE6A8, 700);
        moveSave.setGravity(Gravity.CENTER);
        moveSave.setPadding(M.px(16), M.px(3), M.px(16), M.px(3));
        moveSave.setBackground(M.surface(0xFF14120A, 0xFF14120A, TvBackdrops.Metrics.R_PILL));
        moveSave.setClickable(true);
        moveSave.setOnClickListener(v -> finishMoveMode(true));
        moveBanner.addView(moveSave, new LinearLayout.LayoutParams(-2, -2));
        TextView moveCancel = text(L10n.t("إلغاء"), 12.5f, 0xFF14120A, 700);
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
        trayParams.topMargin = M.px(12);
        column.addView(appsTray, trayParams);
        // 4.6.3-car: the dock row is gone; its apps open from «التطبيقات» in the top bar, in the same order.
        appsTray.setVisibility(View.GONE);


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
        // 1. Balanced 3-Zone Editorial Top Bar (Brand right · Serene Date/Clock center · Unified Frosted Capsule left)
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        detach(luxuryBrandTitle);
        topBar.addView(luxuryBrandTitle, new LinearLayout.LayoutParams(-2, -2));

        detach(luxuryCenterMeta);
        luxuryCenterMeta.setGravity(Gravity.CENTER);
        topBar.addView(luxuryCenterMeta, new LinearLayout.LayoutParams(0, -2, 1f));

        detach(luxuryTopCapsule);
        luxuryTopCapsule.removeAllViews();
        detach(topTabs);
        luxuryTopCapsule.addView(topTabs, new LinearLayout.LayoutParams(-2, -2));
        // The round buttons (4.8.6-car: Wi-Fi and day/night are back beside the menu) each sit in a glass holder:
        // their own background is their focus face.
        View[] round = {luxWifiBtn, luxNightBtn, luxMenuBtn};
        for (int i = 0; i < round.length; i++) {
            if (topRoundHolders[i] == null) topRoundHolders[i] = new FrameLayout(home);
            FrameLayout holder = topRoundHolders[i];
            detach(round[i]);
            detach(holder);
            holder.removeAllViews();
            holder.addView(round[i], new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(px(58), px(58));
            mLp.setMarginStart(px(8));
            luxuryTopCapsule.addView(holder, mLp);
        }
        topBar.addView(luxuryTopCapsule, new LinearLayout.LayoutParams(-2, -2));

        // 2. Balanced 1694x596 3-Column Car Stage: 28% Quran (right) : 44% Matches (center) : 28% Prayer/News/Weather (left)
        LinearLayout.LayoutParams hLp = (LinearLayout.LayoutParams) heroRow.getLayoutParams();
        if (hLp != null) {
            hLp.height = M.px(326);
            hLp.topMargin = M.px(8);
            heroRow.setLayoutParams(hLp);
        }
        heroFitted = 0;
        scroll.post(this::fitHeroToScreen);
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
        matchesHeadRow.addView(matchesWorm, new FrameLayout.LayoutParams(px(64), px(10), Gravity.END | Gravity.CENTER_VERTICAL));
        luxuryCenterCol.addView(matchesHeadRow, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        msLp.topMargin = M.px(6);
        matchesScroll.setClipChildren(true);
        matchesScroll.setClipToPadding(true);
        matchesRow.setClipChildren(false);
        matchesRow.setClipToPadding(false);
        matchesRow.setPadding(px(2), px(2), px(2), px(2));
        luxuryCenterCol.addView(matchesScroll, msLp);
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
        if (drive.active()) {
            // On the move: the three cards give way to the drive panel (big controls only).
            heroRow.removeAllViews();
            heroRow.addView(drive.panel(), new LinearLayout.LayoutParams(-1, -1));
        }
    }

    /** The hero height last set by {@link #fitHeroToScreen} (0: not yet for this layout). */
    private int heroFitted;

    /**
     * 4.8.4-car: the cards take the height the screen has. The scale follows the width on screens less wide than
     * about 2.4:1 (16:9 and 5:3 boxes), which left a band of up to a quarter of the screen empty under the cards.
     * The row grows into it, up to 35% taller; what the cards hold stays the same size and is spread over it.
     * Runs after layout, and again only when the screen's height changes.
     */
    private void fitHeroToScreen() {
        if (heroRow == null || column == null) return;
        int vh = scroll.getHeight();
        if (vh <= 0) return;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) heroRow.getLayoutParams();
        if (lp == null) return;
        int others = column.getPaddingTop() + column.getPaddingBottom() + lp.topMargin + lp.bottomMargin;
        for (int i = 0; i < column.getChildCount(); i++) {
            View c = column.getChildAt(i);
            if (c == heroRow || c.getVisibility() == View.GONE) continue;
            ViewGroup.LayoutParams clp = c.getLayoutParams();
            others += c.getHeight();
            if (clp instanceof ViewGroup.MarginLayoutParams) {
                others += ((ViewGroup.MarginLayoutParams) clp).topMargin + ((ViewGroup.MarginLayoutParams) clp).bottomMargin;
            }
        }
        int base = M.px(326);
        // A bottom gutter like the sides' (the cards touched the screen's edge at 1920x720).
        int want = Math.max(base, Math.min(Math.round(base * 1.35f), vh - others - padX / 2));
        if (Math.abs(want - lp.height) <= 2) {
            heroFitted = want;
            return;
        }
        lp.height = want;
        heroFitted = want;
        heroRow.setLayoutParams(lp);
        refreshMatches(); // the match cards take the new height too
    }

    /** How much taller than its base the cards' row has become to fill the screen (0 before the first fit). */
    private int heroExtra() {
        return heroFitted > 0 ? Math.max(0, heroFitted - M.px(326)) : 0;
    }

    /** 4.8.5-car: the top bar (الرئيسية · بحث · المكتبة); 4.8.6-car: Wi-Fi, day/night and menu, each in a glass holder. */
    GlassTabBar topTabs;
    private final FrameLayout[] topRoundHolders = new FrameLayout[3];
    private View luxWifiBtn, luxNightBtn, luxMenuBtn;

    /** The words over the sky: dark over a light top (morning haze, golden hour), light over a dark one. */
    private boolean headerLight() {
        if (theme.sky != null) return theme.sky.lightTop;
        return theme.light;
    }

    /**
     * The tab bar's glass and colours, and the round menu button beside it, after every restyle. Over «سماء اليوم»
     * the brand and the date line take the ink of the sky's top (white over the blue noon, dark over the haze).
     */
    private void styleTopBar() {
        if (topTabs == null) return;
        boolean lightBar = headerLight();
        if (luxuryTopCapsule != null) luxuryTopCapsule.setBackground(null);
        topTabs.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme,
                lightBar ? 0xA6FCFCFC : 0x6E101829, lightBar ? 0xCCFFFFFF : 0x3DFFFFFF, px(999)));
        int accent = lightBar ? (ed() ? 0xFF8A5A2E : 0xFF9A6A1E) : (theme.sky != null || ed() ? 0xFFF5D07A : theme.gold);
        topTabs.setColors(!lightBar, lightBar ? 0xFF1C1B18 : 0xFFF5F7FF, accent);
        for (FrameLayout holder : topRoundHolders) {
            if (holder == null) continue;
            holder.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme,
                    lightBar ? 0xA6FCFCFC : 0x6E101829, lightBar ? 0xCCFFFFFF : 0x3DFFFFFF, px(999)));
        }
        if (theme.sky != null) {
            int ink = lightBar ? 0xFF1C1B18 : 0xFFFFFFFF;
            if (!lightBar) {
                brandEditorial = false;
                refreshUpdateStar();
            }
            luxuryBrandTitle.setTextColor(ink);
            luxuryCenterMeta.setTextColor(ink);
        }
    }

    private void restyleNowPlaying() {
        if (nowPlaying != null) nowPlaying.restyle();
        if (luxuryNpPill != null) {
            luxuryNpPill.setTextColor(theme.light ? 0xFF8A5A2E : 0xFFF5D07A);
            luxuryNpPill.setBackground(glassBox(theme.light ? 0x1F8A5A2E : 0x24FFFFFF, theme.activePrayerBorder, px(999)));
        }
    }

    /** A tab was chosen. الرئيسية is this screen; بحث and المكتبة open, then the selection comes home. */
    private void topTab(int index) {
        if (index == 1) {
            // Voice first (the car's way to search), then typed search, then the apps.
            String[] actions = {"android.speech.action.WEB_SEARCH", Intent.ACTION_WEB_SEARCH};
            boolean started = false;
            for (String a : actions) {
                try {
                    Intent i = new Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (i.resolveActivity(home.getPackageManager()) != null) {
                        home.startActivity(i);
                        started = true;
                        break;
                    }
                } catch (Exception ignored) {
                }
            }
            if (!started) openAllAppsModal(deduplicate(home.tvApps()));
        } else if (index == 2) {
            library.open(quran.mode() == QuranTvPlayer.MODE_RADIO ? QuranLibrary.TAB_RADIOS : QuranLibrary.TAB_RECITERS);
        }
        if (index != 0) view.postDelayed(() -> {
            if (topTabs != null) topTabs.select(0, true);
        }, 900);
    }

    /** The car started or stopped (or the setting changed): the stage is laid out again. */
    void driveModeChanged() {
        applyLayoutMode();
        updateLuxuryQuranCard();
        wireFocus();
    }

    // ---------------------------------------------------------------- Keys: steering-wheel media keys, and the arrows and OK of a keyboard or the box's mouse remote

    boolean dispatchKeyEvent(KeyEvent e) {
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

        // 2. Media keys (steering wheel, the car's media screen) control Quran Radio/Surah playback directly
        if (action == KeyEvent.ACTION_DOWN && repeat == 0) {
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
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
            // 4.8.2-car: the wheel's fast-forward / rewind move a surah by 10 s. Allowed while moving, unlike the
            // on-screen bar and buttons: the hands stay on the wheel and the eyes on the road.
            if (code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD
                    || code == KeyEvent.KEYCODE_MEDIA_REWIND || code == KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD) {
                boolean ahead = code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD;
                if (seekQuranBy((ahead ? 1 : -1) * CarUi.RecitationBar.STEP_SECONDS)) return true;
            }
        }

        // 4. Menu key (keyboard): app options if on an app tile, else the quick menu
        if (code == KeyEvent.KEYCODE_MENU && action == KeyEvent.ACTION_UP) {
            View focused = view.findFocus();
            int tileIdx = tiles.indexOf(focused);
            if (tileIdx >= 0 && tileIdx < tileEntries.size()) {
                options(tileEntries.get(tileIdx));
            } else {
                openQuickMenu();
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
        return luxuryTopBtns.contains(v) || luxuryMidRail.contains(v) || v == luxuryPrayerNewsCard
                || matchCards.contains(v) || tiles.contains(v);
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

    /** The apps row sits at the bottom of a screen that never scrolls, so a focused tile only resets the scroll. */
    private void scrollTileIntoView(View tile) {
        scroll.post(() -> scroll.smoothScrollTo(0, 0));
    }

    interface IntPick {
        void pick(int index);
    }

    /**
     * 4.8.6-car: set just before a list is opened from another menu: its bottom button reads «رجوع» and goes back
     * there (and so does the system's back), instead of closing everything.
     */
    Runnable listBack; // package: the pages opened from the menu (MaintenancePage) set it too

    /**
     * Every list menu of the home (the quick menu, the city, the backdrop, the recent apps ...). 4.8.6-car: its look
     * follows the backdrop ({@link MenuStyle}), in Naskh; rows share one size (56 tall at least); a long list (over
     * six rows) is laid in two columns so it shows whole without scrolling; the panel's width follows the screen.
     */
    void showTvListDialog(String dialogTitle, String[] items, int checkedIndex,
                                  String cancelLabel, final Runnable onCancel, final IntPick onPick) {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        MenuStyle.setDark(!theme.light);
        final Runnable back = listBack;
        listBack = null;
        final boolean twoCols = items.length > 6;
        android.util.DisplayMetrics dm = home.getResources().getDisplayMetrics();
        int panelW = twoCols ? Math.min(dpx(820), Math.round(dm.widthPixels * 0.86f))
                : Math.min(dpx(520), Math.round(dm.widthPixels * 0.62f));
        final int maxListH = Math.round(dm.heightPixels * 0.70f); // ten rows in two columns show whole on 1280 x 720

        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dpx(MenuStyle.PANEL_PAD), dpx(20), dpx(MenuStyle.PANEL_PAD), dpx(16));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(MenuStyle.c(0xF5101829));
        panelBg.setCornerRadius(dpx(MenuStyle.PANEL_RADIUS));
        panelBg.setStroke(Math.max(2, dpx(1.5f)), MenuStyle.c(0x55FFD27A));
        root.setBackground(panelBg);

        TextView hdr = dtext(dialogTitle, MenuStyle.TITLE, MenuStyle.c(0xFFFFD27A), 700);
        hdr.setTextDirection(L10n.textDir());
        hdr.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        hdr.setPadding(dpx(6), 0, dpx(6), dpx(12));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        View sep = new View(home);
        sep.setBackgroundColor(MenuStyle.c(0x28FFD27A));
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(-1, Math.max(1, dpx(1)));
        sepLp.bottomMargin = dpx(12);
        root.addView(sep, sepLp);

        final ScrollView listScroll = new ScrollView(home);
        listScroll.setVerticalScrollBarEnabled(true);
        listScroll.setClipChildren(false);
        listScroll.setClipToPadding(false);
        final LinearLayout listBox = new LinearLayout(home);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setLayoutDirection(L10n.dir());
        listBox.setPadding(dpx(2), dpx(2), dpx(2), dpx(2));
        listBox.setClipChildren(false);
        listScroll.addView(listBox, new FrameLayout.LayoutParams(-1, -2));

        final AlertDialog dialog = new AlertDialog.Builder(home).setView(root).create();
        final View[] initialFocus = new View[1];
        final int idleText = MenuStyle.c(0xFFF5F7FF);
        final int pickText = MenuStyle.c(0xFFFFD27A);
        final int focusText = MenuStyle.c(0xFFFFF0C2);

        LinearLayout pair = null;
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final boolean isChecked = (checkedIndex >= 0 && i == checkedIndex);
            String rowText = isChecked ? "✓  " + items[i] : items[i];
            final TextView itemView = dtext(rowText, MenuStyle.ROW, isChecked ? pickText : idleText, isChecked ? 700 : 600);
            itemView.setLayoutDirection(L10n.dir());
            itemView.setTextDirection(L10n.textDir());
            itemView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            itemView.setPadding(dpx(MenuStyle.ROW_PAD_H), dpx(MenuStyle.ROW_PAD_V), dpx(MenuStyle.ROW_PAD_H), dpx(MenuStyle.ROW_PAD_V));
            itemView.setMinHeight(dpx(MenuStyle.ROW_MIN_H));
            itemView.setMaxLines(2);
            itemView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            itemView.setFocusable(true);
            itemView.setClickable(true);

            final GradientDrawable idleBg = new GradientDrawable();
            idleBg.setColor(MenuStyle.c(isChecked ? 0x1EFFD27A : 0x10FFFFFF));
            idleBg.setCornerRadius(dpx(MenuStyle.ROW_RADIUS));
            idleBg.setStroke(Math.max(1, dpx(1)), MenuStyle.c(isChecked ? 0x44FFD27A : 0x14FFFFFF));

            final GradientDrawable focusedBg = new GradientDrawable();
            focusedBg.setColor(MenuStyle.c(0x3DFFD27A));
            focusedBg.setCornerRadius(dpx(MenuStyle.ROW_RADIUS));
            focusedBg.setStroke(Math.max(2, dpx(2.5f)), MenuStyle.c(0xFFFFD27A));

            // A touch shows at once (ripple): the car has no remote. The remote's focus face stays as before.
            final android.graphics.drawable.Drawable idleFace = new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(MenuStyle.c(0x55FFD27A)), idleBg, null);
            itemView.setBackground(idleFace);
            itemView.setOnFocusChangeListener((v, focused) -> {
                boolean show = focused && !v.isInTouchMode();
                v.setBackground(show ? focusedBg : idleFace);
                itemView.setTextColor(show ? focusText : (isChecked ? pickText : idleText));
                if (focused) {
                    listScroll.post(() -> {
                        View row = twoCols ? (View) v.getParent() : v;
                        int topY = row.getTop();
                        int botY = row.getBottom();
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
            if (twoCols) {
                if (i % 2 == 0) {
                    pair = new LinearLayout(home);
                    pair.setOrientation(LinearLayout.HORIZONTAL);
                    pair.setLayoutDirection(L10n.dir());
                    pair.setClipChildren(false);
                    LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, -2);
                    pLp.bottomMargin = dpx(MenuStyle.ROW_GAP);
                    listBox.addView(pair, pLp);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (i % 2 == 1) lp.setMarginStart(dpx(MenuStyle.ROW_GAP));
                pair.addView(itemView, lp);
                if (i % 2 == 0 && i == items.length - 1) {
                    // An odd last row keeps half the width.
                    LinearLayout.LayoutParams fill = new LinearLayout.LayoutParams(0, 1, 1f);
                    fill.setMarginStart(dpx(MenuStyle.ROW_GAP));
                    pair.addView(new View(home), fill);
                }
            } else {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.bottomMargin = dpx(MenuStyle.ROW_GAP);
                listBox.addView(itemView, lp);
            }
            if (isChecked || (checkedIndex < 0 && i == 0)) {
                initialFocus[0] = itemView;
            }
        }

        final LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, -2);
        root.addView(listScroll, scrollLp);
        // The list keeps its own height up to most of the screen, then scrolls (measured, not guessed per row).
        listBox.post(() -> {
            if (listBox.getHeight() > maxListH) {
                scrollLp.height = maxListH;
                listScroll.setLayoutParams(scrollLp);
            }
        });

        final Runnable leave = back != null ? back : onCancel;
        if (cancelLabel != null) {
            String label = back != null ? L10n.t("رجوع") : cancelLabel;
            final TextView cancelBtn = dtext(label, MenuStyle.ROW, MenuStyle.c(0xFFB0BDD6), 700);
            cancelBtn.setGravity(Gravity.CENTER);
            cancelBtn.setPadding(dpx(26), dpx(10), dpx(26), dpx(10));
            cancelBtn.setMinHeight(dpx(MenuStyle.ROW_MIN_H - 6));
            cancelBtn.setMinWidth(dpx(140));
            cancelBtn.setFocusable(true);
            cancelBtn.setClickable(true);
            final GradientDrawable cIdle = new GradientDrawable();
            cIdle.setColor(MenuStyle.c(0x14FFFFFF));
            cIdle.setCornerRadius(dpx(MenuStyle.ROW_RADIUS));
            final GradientDrawable cFoc = new GradientDrawable();
            cFoc.setColor(MenuStyle.c(0x3DFFD27A));
            cFoc.setCornerRadius(dpx(MenuStyle.ROW_RADIUS));
            cFoc.setStroke(Math.max(2, dpx(2)), MenuStyle.c(0xFFFFD27A));
            final android.graphics.drawable.Drawable cIdleFace = new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(MenuStyle.c(0x55FFD27A)), cIdle, null);
            cancelBtn.setBackground(cIdleFace);
            cancelBtn.setOnFocusChangeListener((v, focused) -> {
                boolean show = focused && !v.isInTouchMode();
                v.setBackground(show ? cFoc : cIdleFace);
                cancelBtn.setTextColor(show ? MenuStyle.c(0xFFFFF0C2) : MenuStyle.c(0xFFB0BDD6));
            });
            cancelBtn.setOnClickListener(v -> {
                dialog.dismiss();
                if (leave != null) leave.run();
            });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
            cLp.gravity = Gravity.END;
            cLp.topMargin = dpx(10);
            root.addView(cancelBtn, cLp);
        }
        if (back != null) {
            // The system's back goes up one menu too (a tap outside still closes everything).
            dialog.setOnKeyListener((d, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    d.dismiss();
                    back.run();
                    return true;
                }
                return false;
            });
        }

        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(panelW, WindowManager.LayoutParams.WRAP_CONTENT);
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
        final String cityName = Places.hereName(home, home.prefs);
        // 4.8.6-car: each row carries its own action, so adding or moving a row can never open the wrong thing.
        final List<String> rows = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        rows.add(L10n.t("إعدادات سارة هوم"));
        acts.add(() -> home.startActivity(new Intent(home, SettingsActivity.class)));
        rows.add(L10n.t("الشبكة (واي فاي)"));
        acts.add(this::openWifi);
        rows.add(theme.light ? L10n.t("الوضع الليلي") : L10n.t("الوضع النهاري"));
        acts.add(this::toggleDayNight);
        rows.add(L10n.t("تغيير خلفية الشاشة (") + TvBackdrops.name(theme) + ")");
        acts.add(() -> { listBack = this::openQuickMenu; openBackdropPicker(); });
        rows.add(L10n.t("التطبيقات"));
        acts.add(() -> openAllAppsModal(deduplicate(home.tvApps())));
        rows.add(L10n.t("التطبيقات الأخيرة"));
        acts.add(this::openRecentAppsDialog);
        rows.add(L10n.t("إلى أين؟ (وجهاتي والأقرب إليك)"));
        acts.add(() -> drive.openDestinations());
        rows.add(L10n.t("أين سيارتي؟"));
        acts.add(() -> ParkingPage.open(this));
        rows.add(L10n.t("لوحة الرحلة"));
        acts.add(() -> TripBoardPage.open(this));
        rows.add(L10n.t("الصيانة والوثائق"));
        acts.add(() -> MaintenancePage.open(this));
        rows.add(L10n.t("تغيير المدينة للطقس والصلاة (") + cityName + ")");
        acts.add(() -> { listBack = this::openQuickMenu; openCityPicker(false); });
        rows.add(L10n.t("تجربة تنبيه وقت الصلاة"));
        acts.add(() -> {
            long[] next = Prayers.next(home.prefs, System.currentTimeMillis());
            int idx = (int) Math.max(0, Math.min(Prayers.NAMES.length - 1, next[0]));
            showPrayerBanner(home.getString(Prayers.NAMES[idx]), cityName);
        });
        rows.add(L10n.t("إعدادات الجهاز"));
        acts.add(() -> launchSystemIntent(Settings.ACTION_SETTINGS, Settings.ACTION_SETTINGS));
        showTvListDialog(L10n.t("القائمة السريعة"), rows.toArray(new String[0]), -1, home.getString(R.string.cancel), null,
                pick -> {
                    if (pick >= 0 && pick < acts.size()) acts.get(pick).run();
                });
    }

    private void openWifi() {
        launchSystemIntent(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SETTINGS);
    }

    /**
     * 4.8.6-car: the day/night switch is back (it left in 4.8.1). One tap swaps the backdrop shown for its partner:
     * a light one is kept as the day backdrop and the night one comes (royal obsidian until another is chosen), and
     * back. It stays a manual choice: nothing changes by itself at sunset.
     */
    private void toggleDayNight() {
        android.content.SharedPreferences p = home.prefs;
        long now = System.currentTimeMillis();
        String cur = TvBackdrops.chosenId(p);
        boolean toNight = theme.light;
        String target;
        if (toNight) {
            p.edit().putString(TvBackdrops.PREF_DAY_BG, cur).apply();
            target = p.getString(TvBackdrops.PREF_NIGHT_BG, TvBackdrops.NIGHT_DEFAULT_ID);
            if (target.equals(cur) || isLightBackdrop(target, now)) target = TvBackdrops.NIGHT_DEFAULT_ID;
        } else {
            p.edit().putString(TvBackdrops.PREF_NIGHT_BG, cur).apply();
            target = p.getString(TvBackdrops.PREF_DAY_BG, TvBackdrops.EDITORIAL_ID);
            if (target.equals(cur) || !isLightBackdrop(target, now)) target = TvBackdrops.EDITORIAL_ID;
        }
        applyBackdropId(target, toNight ? L10n.t("الوضع الليلي") : L10n.t("الوضع النهاري"));
    }

    private static boolean isLightBackdrop(String id, long now) {
        return TvBackdrops.byId(SkyDay.isSky(id) ? SkyDay.resolve(now) : id).light;
    }

    // ---------------------------------------------------------------- Interactive City Picker (Prayer Times + Weather)

    void openCityPicker(boolean firstPrompt) {
        PrayerTimes.City[] cities = PrayerTimes.CITIES;
        // 4.6.3-car: the car's own place first; a city below it is for when there is no GPS.
        String[] names = new String[cities.length + 1];
        names[0] = L10n.t("📍 موقع السيارة (GPS)") + (Places.followsCar(home.prefs) && Places.hasFix(home.prefs)
                ? " · " + Places.fixName(home, home.prefs) : "");
        String currentId = home.prefs.getString("prayer_city", "riyadh");
        int checked = Places.followsCar(home.prefs) ? 0 : 1;
        for (int i = 0; i < cities.length; i++) {
            names[i + 1] = cities[i].name;
            if (!Places.followsCar(home.prefs) && cities[i].id.equals(currentId)) {
                checked = i + 1;
            }
        }
        showTvListDialog(
                firstPrompt ? L10n.t("أين أنت؟ اختر مدينتك لمواقيت الصلاة والطقس") : L10n.t("مواقيت الصلاة والطقس: موقع السيارة أو مدينة"),
                names, checked,
                firstPrompt ? L10n.t("لاحقاً") : home.getString(R.string.cancel),
                firstPrompt ? () -> home.prefs.edit().putBoolean(PREF_CITY_CHOSEN, true).apply() : null,
                which -> {
                    if (which == 0) {
                        followCar();
                    } else {
                        applySelectedCity(cities[which - 1]);
                    }
                });
    }

    /** Prayer times and weather from the car's GPS, asking Android for the location if it was never allowed. */
    void followCar() {
        Places.followCar(home.prefs);
        home.prefs.edit().putBoolean(PREF_CITY_CHOSEN, true).apply();
        if (!Places.permitted(home)) {
            home.requestStartupPermissions();
            L10n.toast(home, L10n.t("اسمح لسارة هوم بالموقع لتتبع المواقيتُ والطقسُ موقعَ السيارة"), Toast.LENGTH_LONG).show();
            return;
        }
        home.refreshLocation(true);
        refreshInfo();
        L10n.toast(home, L10n.t("صارت مواقيت الصلاة والطقس تتبع موقع السيارة"), Toast.LENGTH_SHORT).show();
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
        L10n.toast(home, L10n.t("تم ضبط مواقيت الصلاة والطقس على: ") + city.name, Toast.LENGTH_SHORT).show();
    }

    // ---------------------------------------------------------------- Adaptive Backdrop & Contrast Engine

    private void openBackdropPicker() {
        String[] names = new String[TvBackdrops.THEMES.length];
        int checked = 0;
        for (int i = 0; i < TvBackdrops.THEMES.length; i++) {
            TvBackdrops.Theme t = TvBackdrops.THEMES[i];
            names[i] = TvBackdrops.name(t) + (t.light ? L10n.t(" (مشرق نهاري)") : L10n.t(" (مشرق متوازن)"));
            if (t.id.equals(TvBackdrops.chosenId(home.prefs))) checked = i;
        }
        showTvListDialog(L10n.t("اختر خلفية الشاشة (تكيّف تلقائي للنصوص)"), names, checked,
                home.getString(R.string.cancel), null, which -> applyPickedBackdrop(TvBackdrops.THEMES[which]));
    }

    /** 4.8.1: the choice applies at once and stays (manual mode: no day/night split). */
    private void applyPickedBackdrop(TvBackdrops.Theme picked) {
        applyBackdropId(picked.id, L10n.t("تم التبديل إلى: ") + TvBackdrops.name(picked));
    }

    private void applyBackdropId(String id, String toast) {
        TvBackdrops.choose(home.prefs, id, TvBackdrops.SLOT_ALWAYS);
        lastBgStamp = home.prefs.getInt(TvBackdrops.PREF_BG_STAMP, 0);
        theme = TvBackdrops.byId(TvBackdrops.resolveThemeId(home.prefs, System.currentTimeMillis()));
        applyBackdropTheme();
        refreshInfo();
        refreshMatches();
        appsChanged();
        refreshLuxuryTopIcons();
        L10n.toast(home, toast, Toast.LENGTH_SHORT).show();
    }

    private void applyBackdropTheme() {
        MenuStyle.setDark(!theme.light);
        view.setBackground(TvBackdrops.createDrawable(home, theme, false));

        int dockFill = theme.light ? 0xC4FFFDF8 : 0x7A101829;
        int dockRim = theme.light ? 0xEEFFFFFF : 0x44FFFFFF;
        appsTray.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme, dockFill, dockRim, M.px(26)));
        matchesEmpty.setTextColor(theme.textSecondary);

        updateLuxuryQuranCard();
        styleLuxuryCards();
    }

    // ---------------------------------------------------------------- Quran Player UI, Living Wave, Favorites & Timer

    private static void detach(View v) {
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

    /** The words of the home's windows and menus; 4.8.6-car: in Naskh, like every menu. */
    TextView dtext(String value, float sizeDp, int color, int weight) {
        TextView view = home.label(value, 14, color, weight);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, Fonts.size(sizeDp) * dialogScale * home.getResources().getDisplayMetrics().scaledDensity);
        view.setTypeface(MenuStyle.font(home, weight));
        return view;
    }

    /** Stage-sized words for a menu drawn at the stage's scale («إلى أين؟»): in Naskh (4.8.6-car). */
    TextView mtext(String value, float sizeDp, int color, int weight) {
        TextView view = text(value, sizeDp, color, weight);
        view.setTypeface(MenuStyle.font(home, weight));
        return view;
    }

    TextView text(String value, float sizeDp, int color, int weight) {
        TextView view = home.label(value, 14, color, weight);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, Fonts.size(sizeDp) * scale * home.getResources().getDisplayMetrics().scaledDensity);
        return view;
    }

    int tileWidth() {
        int gap = M.px(14);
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

        sportsShown = false;
        if (shown.isEmpty() && home.prefs.getLong("matches_time", 0L) != 0L) {
            // 4.6.1-car «الرياضة اليوم»: no football today, so the day's other sport and the sports news.
            home.refreshSports(false);
            int centerW = Math.round((contentWidth - M.px(28)) * 0.44f) - px(26);
            if (buildSportsDay(Math.max(M.px(176), (centerW - px(10)) / 2), M.px(262) + heroExtra(),
                    TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL)) {
                sportsShown = true;
                matchesEmpty.setVisibility(View.GONE);
                matchesScroll.setVisibility(View.VISIBLE);
                wireFocus();
                return;
            }
        }
        if (shown.isEmpty()) {
            if (luxuryMatchesHead != null) luxuryMatchesHead.setText(L10n.t("المباريات"));
            matchesScroll.setVisibility(View.GONE);
            matchesEmpty.setVisibility(View.VISIBLE);
            matchesEmpty.setText(cached.isEmpty() ? L10n.t("جارٍ تحميل المباريات والشعارات...") : L10n.t("لا توجد مباريات اليوم\nتظهر المباريات القادمة بعد ١٢:٠٠ ص"));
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
        int cardW = Math.max(M.px(176), (centerInnerW - px(10)) / 2);
        int cardH = M.px(262) + heroExtra(); // 4.8.4-car: as tall as the row has become (fitHeroToScreen)
        boolean rtlMatches = TextUtils.getLayoutDirectionFromLocale(Locale.getDefault()) == View.LAYOUT_DIRECTION_RTL;
        if (matchesWorm != null) {
            matchesWorm.setColors(theme.gold, theme.light ? 0x33000000 : 0x44FFFFFF);
            matchesWorm.setCount(shown.size() > 2 ? (shown.size() + 1) / 2 : 0);
            matchesScroll.post(this::updateMatchesWorm);
        }
        if (luxuryMatchesHead != null) {
            if (liveCount > 0) {
                String liveSeg = L10n.t("● مباشر (") + home.localDigits(liveCount) + ")";
                String full = L10n.t("المباريات  ") + liveSeg;
                android.text.SpannableString sp = new android.text.SpannableString(full);
                int start = full.indexOf(liveSeg);
                int liveRed = theme.light ? 0xFFD92B3A : 0xFFFF4D5E;
                if (start >= 0) {
                    sp.setSpan(new android.text.style.ForegroundColorSpan(liveRed), start, start + liveSeg.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                luxuryMatchesHead.setText(sp);
            } else {
                luxuryMatchesHead.setText(L10n.t("المباريات القادمة"));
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
        if (luxuryMatchesHead != null) luxuryMatchesHead.setText(L10n.t("الرياضة اليوم"));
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
        return home.localDigits(android.text.format.DateFormat.getTimeFormat(home).format(new Date(time)));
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
        col.addView(sportPill(L10n.t("NBA · كرة السلة")), new LinearLayout.LayoutParams(-2, -2));
        LinearLayout mid = new LinearLayout(home);
        mid.setGravity(Gravity.CENTER);
        mid.addView(nbaMedallion(e.homeId, e.homeAbbr, homeCol), new LinearLayout.LayoutParams(px(58), px(58)));
        LinearLayout box = new LinearLayout(home);
        box.setGravity(Gravity.CENTER);
        box.setPadding(px(8), px(4), px(8), px(4));
        box.setBackground(glassBox(e.live() ? 0xE8101624 : 0xCC0D1220, e.live() ? 0xCCFF4D5E : 0x66FFFFFF, px(10)));
        if (e.live() || e.finished()) {
            box.addView(text(home.localDigits(e.homeScore), 15f, Color.WHITE, 700));
            box.addView(text(" - ", 13f, 0xB3FFFFFF, 700));
            box.addView(text(home.localDigits(e.awayScore), 15f, Color.WHITE, 700));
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
        if (e.live()) when = L10n.t("● مباشر") + (e.clock.isEmpty() ? "" : " · " + e.clock);
        else if (e.finished()) when = L10n.t("انتهت");
        else when = home.matchDay(e.time, now) + " " + clockOf(e.time);
        if (e.others > 0) when += L10n.t(" · و") + home.localDigits(e.others) + (e.others == 1 ? L10n.t(" مباراة أخرى") : e.others == 2 ? L10n.t(" مباراتان أخريان")
                : e.others <= 10 ? L10n.t(" مباريات أخرى") : L10n.t(" مباراة أخرى"));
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
            pill = L10n.t("الفورمولا ١ · ") + SportsDay.grandPrix(e.name).replace(" الكبرى", "").replace(" Grand Prix", "");
        } else if ("ufc".equals(e.kind)) {
            top = 0xFF3A1616;
            pill = L10n.t("UFC · الفنون القتالية");
        } else {
            top = 0xFF16352A;
            pill = L10n.t("التنس · ") + ("wta".equals(e.kind) ? "WTA" : "ATP");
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
                when = L10n.t("جارية الآن");
            } else {
                long days = Math.max(1L, (e.time - now + 86399999L) / 86400000L);
                when = L10n.t("تبدأ ") + (days == 1 ? L10n.t("غدًا") : L10n.t("بعد ") + home.localDigits((int) days) + (days <= 10 ? L10n.t(" أيام") : L10n.t(" يومًا")));
            }
            TextView w = text(when, 11.5f, 0xFFF5D07A, 700);
            w.setGravity(Gravity.CENTER);
            col.addView(w, new LinearLayout.LayoutParams(-1, -2));
            String pl = "ufc".equals(e.kind) ? SportsDay.place(e.place)
                    : new SimpleDateFormat("d MMMM", L10n.dateLocale()).format(new Date(e.time));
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
        card.setOnClickListener(v -> {
            if (drive.moving()) {
                if (newsVoice != null && newsVoice.available()) speakOne(item);
            } else {
                NewsPage.open(this, list, index);
            }
        });
        return card;
    }

    private static final int[] FALLBACK_TEAM_COLORS = {
            0xFF1D4ED8, 0xFFC8102E, 0xFF0E7C5B, 0xFFD97706,
            0xFF6D28D9, 0xFF0284C7, 0xFFBE123C, 0xFF0F766E
    };

    private int teamColor(String teamId, String raw) {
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

    private static boolean isCarSystemClutter(HomeActivity.AppEntry e) {
        String p = e.pkg == null ? "" : e.pkg.toLowerCase(Locale.ROOT);
        String l = e.label == null ? "" : e.label.toLowerCase(Locale.ROOT);
        if (p.contains("traceur") || l.contains("system tracing") || l.contains("تتبع النظام")) return true;
        if (p.contains("ota") || p.contains("fota") || p.contains("updater") || p.contains("versionupdate") || p.contains("networkupgrade")
                || l.contains("ترقية النظام") || l.contains("تحديث النظام") || l.contains("system update") || l.contains("software update")) return true;
        if (p.equals("com.android.camera2") || p.equals("com.android.messaging") || p.equals("com.android.stk")
                || p.equals("com.android.documentsui") || p.equals("com.android.contacts") || p.equals("com.android.calendar")
                || p.startsWith("com.tcl.")) return true;
        return false;
    }

    private static int carAppPriority(HomeActivity.AppEntry e) {
        String p = (e.pkg == null ? "" : e.pkg.toLowerCase(Locale.ROOT)) + " " + (e.label == null ? "" : e.label.toLowerCase(Locale.ROOT));
        if (p.contains("maps") || p.contains("خرائط")) return 1;
        if (p.contains("waze")) return 2;
        if (p.contains("youtube.music") || p.contains("spotify") || p.contains("anghami") || p.contains("apple.android.music")) return 3;
        if (p.contains("youtube")) return 4;
        if (p.contains("thmany") || p.contains("ثمانية")) return 5;
        if (p.contains("shahid") || p.contains("شاهد")) return 6;
        if (p.contains("netflix") || p.contains("prime") || p.contains("amazonvideo")) return 7;
        if (p.contains("carplay") || p.contains("androidauto") || p.contains("speedplay") || p.contains("zlink") || p.contains("autokit")) return 8;
        if (p.contains("phone") || p.contains("dialer") || p.contains("bluetooth")) return 9;
        if (p.contains("settings") || p.contains("إعدادات")) return 20;
        return e.system ? 18 : 12;
    }

    private List<HomeActivity.AppEntry> deduplicate(List<HomeActivity.AppEntry> raw) {
        String selfPkg = home.getPackageName();
        LinkedHashMap<String, HomeActivity.AppEntry> byPkg = new LinkedHashMap<>();
        for (HomeActivity.AppEntry entry : raw) {
            if (entry == null || entry.pkg == null || selfPkg.equals(entry.pkg) || isCarSystemClutter(entry)) {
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
                return Integer.compare(carAppPriority(a), carAppPriority(b));
            });
        } else {
            Collections.sort(list, (a, b) -> Integer.compare(carAppPriority(a), carAppPriority(b)));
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
        moveBannerText.setText(L10n.t("نقل «") + entry.label + L10n.t("»: المس المكان الجديد له في الصف"));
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
        L10n.toast(home, commit ? L10n.t("تم حفظ ترتيب التطبيقات") : L10n.t("تم إلغاء النقل"), Toast.LENGTH_SHORT).show();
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

        int gap = M.px(14);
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
        for (int i = 0; i < visibleApps.size() && index < maxDockApps; i++) {
            View tile = tile(visibleApps.get(i), "app:");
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
        focusFirst();
    }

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

    private void focusGrow(final View target, final float grown, final int cornerRadiusPx, final boolean isGridTile) {
        final GradientDrawable ring = new GradientDrawable();
        ring.setColor(Color.TRANSPARENT);
        ring.setCornerRadius(cornerRadiusPx);
        ring.setStroke(M.focusStroke(), ed() ? 0xFF070705 : (theme.light ? 0xFFB8862B : 0xFFFFD884));
        target.setOnFocusChangeListener((v, focused) -> {
            boolean showFocus = focused && !v.isInTouchMode();
            M.animateFocus(v, showFocus ? grown : 1f, showFocus ? 10f : 0f);
            boolean isMovingTile = movingAppKey != null && ("app:" + movingAppKey).equals(v.getTag());
            if (!isMovingTile) {
                v.setForeground(showFocus ? ring : null);
            }
            if (focused) {
                lastFocusedId = v.getId();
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
        names.add(L10n.t("اجعله أول التطبيقات"));
        actions.add(() -> {
            ArrayList<HomeActivity.AppEntry> order = new ArrayList<>(all);
            order.remove(entry);
            order.add(0, entry);
            saveCurrentAppOrder(order);
            appsChanged();
            L10n.toast(home, L10n.t("صار «") + entry.label + L10n.t("» أول التطبيقات"), Toast.LENGTH_SHORT).show();
        });
        names.add(home.getString(R.string.app_info));
        actions.add(() -> home.tvAppInfo(entry));
        if (!entry.system) {
            names.add(home.getString(R.string.uninstall));
            actions.add(() -> CarUi.swipeDialog(home, L10n.t("إلغاء تثبيت ") + entry.label,
                    L10n.t("يُحذف التطبيق من العلبة. اسحب حتى النهاية للمتابعة، ثم يطلب أندرويد تأكيده."),
                    L10n.t("اسحب لإلغاء التثبيت"), () -> home.tvUninstall(entry)));
        }
        names.add(home.getString(R.string.hide_app));
        actions.add(() -> home.tvHide(entry));
        showTvListDialog(entry.label, names.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> actions.get(which).run());
    }

    void options(final HomeActivity.AppEntry entry) {
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<Runnable> actions = new ArrayList<>();
        names.add(L10n.t("نقل التطبيق"));
        actions.add(() -> startMoveMode(entry));
        names.add(L10n.t("📁 إضافة إلى مجلد..."));
        actions.add(() -> openAddToFolderDialog(entry));
        names.add(home.getString(R.string.app_info));
        actions.add(() -> home.tvAppInfo(entry));
        if (!entry.system) {
            names.add(home.getString(R.string.uninstall));
            actions.add(() -> CarUi.swipeDialog(home, L10n.t("إلغاء تثبيت ") + entry.label,
                    L10n.t("يُحذف التطبيق من العلبة. اسحب حتى النهاية للمتابعة، ثم يطلب أندرويد تأكيده."),
                    L10n.t("اسحب لإلغاء التثبيت"), () -> home.tvUninstall(entry)));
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
        if (drive.active()) drive.update();
        applyQuranDriveCalm(quran.state() == QuranTvPlayer.STATE_PLAYING); // the disc stills once the car moves
        if (starSpan != null) refreshUpdateStar(); // the pulse comes back once the car stands again
        if (home.prefs.getBoolean("prayer_on", true)) {
            checkPrayerTimeAlert(now);
        }
        showNews();
    }

    void showPrayerBanner(String prayerName, String cityName) {
        if (prayerBanner == null || prayerBannerText == null) return;
        String loc = (cityName == null || cityName.isEmpty()) ? "" : "  ·  " + cityName;
        prayerBannerText.setText(L10n.t("🕌  حان الآن وقت صلاة ") + prayerName + loc);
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
        if (nowPlaying != null) nowPlaying.resume();
        try {
            MaintenancePage.remindOnce(home, home.prefs); // 4.8.6-car: once a day, only when something is near
        } catch (Exception e) {
            Net.warn("maintenance reminder", e);
        }
        String savedBg = TvBackdrops.resolveThemeId(home.prefs, System.currentTimeMillis());
        int bgStamp = home.prefs.getInt(TvBackdrops.PREF_BG_STAMP, 0);
        if (!savedBg.equals(theme.id) || bgStamp != lastBgStamp) {
            // A new id, or the same id drawn anew (a new photo, a restored backup): redraw now, glass included.
            lastBgStamp = bgStamp;
            TvBackdrops.invalidateGlassCache();
            theme = TvBackdrops.byId(savedBg);
            applyBackdropTheme();
            appsChanged();
        }
        if (lastColumns != columns()) {
            appsChanged();
        }
        if (drive.active() != (heroRow.getChildCount() == 1)) {
            applyLayoutMode(); // the drive setting may have changed in the settings
        }
        drive.start();
        rear.start();
        refreshInfo();
        refreshMatches();
        home.refreshMatches(Matches.cached(home.prefs).isEmpty());
        home.refreshNews(false);
        updateLuxuryQuranCard();
        wireFocus();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(newsTurn);
        long now = System.currentTimeMillis();
        handler.postDelayed(tick, 60000L - now % 60000L + 50L);
        handler.postDelayed(newsTurn, NEWS_TURN_MS);
        View focused = view.findFocus();
        if (focused == null || !isManagedFocusable(focused)) {
            restoreFocus();
        }
        // Ask the user once on TV which city they are in for Prayer Times & Weather
        if (!cityPromptScheduled && !home.prefs.getBoolean(PREF_CITY_CHOSEN, false)
                && !(Places.followsCar(home.prefs) && Places.permitted(home))) {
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
        if (nowPlaying != null) nowPlaying.pause();
        stopStarPulse(); // no pulse behind another app; it starts again on resume
        handler.removeCallbacks(tick);
        handler.removeCallbacks(newsTurn);
        if (newsVoice != null) newsVoice.stop();
        drive.stop();
        library.closeRadial();
    }

    void home() {
        scroll.smoothScrollTo(0, 0);
        focusFirst();
    }

    /** Back from OnBackInvokedCallback (Android 16+), where the Back key is no longer sent as a key. */
    void handleBack() {
        if (movingAppKey != null) {
            finishMoveMode(false);
        } else {
            back();
        }
    }

    /** The activity is going away: stop the timers and release the player (it kept playing with no screen before). */
    void destroy() {
        pause();
        stopStarPulse();
        handler.removeCallbacksAndMessages(null);
        drive.destroy();
        rear.stop();
        if (newsVoice != null) newsVoice.shutdown();
        quran.destroy();
    }

    boolean back() {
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
            TextView cap = text(tile.getContentDescription().toString(), 13f, theme.textPrimary, 700);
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
        TextView sub = text(home.localDigits(members.size()) + L10n.t(" تطبيقات"), 11f, theme.gold, 600);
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
            card.setOnFocusChangeListener((v, focused) -> {
                v.setForeground(focused ? fRing : null);
                M.animateFocus(v, focused ? 1.06f : 1f, focused ? 8f : 0f);
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / 3), GridLayout.spec(i % 3));
            lp.width = dpx(176);
            lp.height = dpx(99);
            lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            fg.addView(card, lp);
            if (firstBtn == null) firstBtn = card;
        }
        box.addView(fg);

        TextView hint = dtext(L10n.t("اضغط مطولاً على أي تطبيق لإخراجه من المجلد"), 12f, theme.textSecondary, 400);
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
        final String[] presets = {L10n.t("مشاهدة وأفلام"), L10n.t("رياضة ومباريات"), L10n.t("ألعاب"), L10n.t("أدوات وتطبيقات"), L10n.t("أطفال وعائلة")};
        for (String p : presets) {
            labels.add(L10n.t("➕ مجلد جديد: ") + p);
        }
        showTvListDialog(L10n.t("إضافة «") + entry.label + L10n.t("» إلى مجلد"), labels.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> {
                    for (Folders.Folder f : folders) f.keys.remove(entry.key);
                    if (which < folders.size()) {
                        folders.get(which).keys.add(entry.key);
                        L10n.toast(home, L10n.t("أُضيف إلى مجلد ") + folders.get(which).name, Toast.LENGTH_SHORT).show();
                    } else {
                        String name = presets[which - folders.size()];
                        Folders.Folder nf = new Folders.Folder(Folders.newId(), name);
                        nf.keys.add(entry.key);
                        folders.add(nf);
                        L10n.toast(home, L10n.t("تم إنشاء مجلد «") + name + "»", Toast.LENGTH_SHORT).show();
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
        L10n.toast(home, L10n.t("أُخرج «") + entry.label + L10n.t("» من المجلد"), Toast.LENGTH_SHORT).show();
        appsChanged();
    }

    private void openFolderOptions(final Folders.Folder folder) {
        String[] items = {L10n.t("حذف المجلد (إرجاع التطبيقات للشبكة)")};
        showTvListDialog(L10n.t("خيارات مجلد «") + folder.name + "»", items, -1, home.getString(R.string.cancel), null, which -> {
            List<Folders.Folder> folders = Folders.load(home.prefs);
            for (int i = 0; i < folders.size(); i++) {
                if (folders.get(i).id.equals(folder.id)) {
                    folders.remove(i);
                    break;
                }
            }
            Folders.save(home.prefs, folders);
            L10n.toast(home, L10n.t("تم حذف المجلد"), Toast.LENGTH_SHORT).show();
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
        TextView head = dtext(L10n.t("🗂️ التطبيقات الأخيرة"), 19f, theme.gold, 700);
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
            card.setOnFocusChangeListener((v, focused) -> {
                v.setForeground(focused ? fRing : null);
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
                return L10n.t("الذاكرة المتاحة: ") + availMb + " / " + totalMb + " MB";
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    // ================================================================ S3: Luxury 3-Column Editorial Stage (Default Layout)

    private void buildLuxuryViewsIfNeeded() {
        if (luxuryQuranCard != null) return;

        luxuryBrandTitle = text(L10n.t("سارة هوم"), 22f, theme.textPrimary, 700);
        luxuryBrandTitle.setGravity(Gravity.CENTER_VERTICAL);

        luxuryCenterMeta = text("", 16f, theme.textPrimary, 700);
        fitText(luxuryCenterMeta, 16f, 0.8f); // a long English line shrinks a little before it is cut
        luxuryCenterMeta.setGravity(Gravity.CENTER);

        luxuryTopCapsule = new LinearLayout(home);
        luxuryTopCapsule.setOrientation(LinearLayout.HORIZONTAL);
        luxuryTopCapsule.setGravity(Gravity.CENTER_VERTICAL);
        luxuryTopCapsule.setPadding(0, 0, 0, 0);
        luxuryTopCapsule.setClipChildren(false);

        luxuryTopBtns.clear();
        luxuryTopIcons.clear();
        luxuryTopGlyphIds.clear();
        // 4.8.5-car: the top bar is a Liquid Glass tab bar (الرئيسية · بحث · المكتبة) and, beside it, the round
        // quick-menu button. The network and Sara Home's settings moved into the quick menu.
        float tabText = Fonts.size(10.5f) * scale * home.getResources().getDisplayMetrics().scaledDensity;
        // 4.8.5-car: the car has no remote: touch alone, so each tab is at least 64 x 50 units (over 64 real dp on a
        // 1280 x 720 screen), and the round menu button takes its whole 58-unit circle.
        topTabs = new GlassTabBar(home, px(24), px(16), px(4));
        topTabs.setLayoutDirection(L10n.dir());
        topTabs.addTab(GlassTabBar.ICON_HOME, L10n.t("الرئيسية"), px(64), px(50), px(24), tabText, home.font(700));
        topTabs.addTab(GlassTabBar.ICON_SEARCH, L10n.t("بحث"), px(64), px(50), px(24), tabText, home.font(700));
        topTabs.addTab(GlassTabBar.ICON_LIBRARY, L10n.t("المكتبة"), px(64), px(50), px(24), tabText, home.font(700));
        topTabs.setContentDescription(L10n.t("الأقسام"));
        topTabs.setOnTab(this::topTab);
        luxWifiBtn = makeLuxuryTopIcon(Glyphs.WIFI, L10n.t("الشبكة"), v -> openWifi());
        luxNightBtn = makeLuxuryTopIcon(Glyphs.SPARK, L10n.t("التبديل بين الوضع الليلي والنهاري"),
                v -> CarUi.coinFlip(v, this::toggleDayNight));
        luxMenuBtn = makeLuxuryTopIcon(Glyphs.APPS, L10n.t("القائمة السريعة"), v -> openQuickMenu());
        for (View t : topTabs.tabViews()) {
            t.setId(View.generateViewId());
            t.setOnFocusChangeListener((v, focused) -> {
                M.animateFocus(v, focused && !v.isInTouchMode() ? 1.1f : 1f, 0f);
                if (focused) {
                    lastFocusedId = v.getId();
                    scroll.smoothScrollTo(0, 0);
                }
            });
            luxuryTopBtns.add(t);
        }
        luxuryTopBtns.add(luxWifiBtn);
        luxuryTopBtns.add(luxNightBtn);
        luxuryTopBtns.add(luxMenuBtn);

        // ---- Column 1: Classic Rotating Rosette Disc Quran Card (Wallpaper-Adaptive) ----
        // 4.8.1-car, top to bottom: the mode pills «سور | إذاعات | FM»; what plays now (name large, surah or «● مباشر»
        // under it); prev / disc with play / next; the bar with elapsed and remaining time (surahs) or the live state;
        // the tools: favourite, library, sleep timer, save for the road. The 4.7 disc, wave, colours and gold stay.
        // Every row has a fixed height, so the card never changes shape when the state changes.
        luxuryQuranCard = new LinearLayout(home);
        luxuryQuranCard.setOrientation(LinearLayout.VERTICAL);
        luxuryQuranCard.setGravity(Gravity.CENTER_HORIZONTAL);
        luxuryQuranCard.setPadding(px(14), px(10), px(14), px(8));
        luxuryQuranCard.setClipChildren(false);
        quranHits = new CarUi.HitTargets(luxuryQuranCard);
        luxuryQuranCard.setTouchDelegate(quranHits);

        // 1. Mode pills
        LinearLayout pills = new LinearLayout(home);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.setGravity(Gravity.CENTER);
        luxuryModePills.clear();
        final int[] pillModes = {QuranTvPlayer.MODE_SURAH, QuranTvPlayer.MODE_RADIO, QuranTvPlayer.MODE_FM};
        final String[] pillWords = {L10n.t("سور"), L10n.t("إذاعات"), "FM"};
        for (int i = 0; i < pillModes.length; i++) {
            final int m = pillModes[i];
            TextView pill = text(pillWords[i], 12.5f, theme.textPrimary, 700);
            pill.setGravity(Gravity.CENTER);
            pill.setSingleLine(true);
            pill.setFocusable(true);
            pill.setClickable(true);
            pill.setContentDescription(pillWords[i]);
            pill.setOnClickListener(v -> {
                CarUi.squash(v);
                if (quran.mode() != m) quran.setMode(m, false);
                updateLuxuryQuranCard();
            });
            // 4.8.4-car: as wide as the word needs (English «Quran radio» was cut), never narrower than 64.
            pill.setMinWidth(px(64));
            pill.setPadding(px(10), 0, px(10), 0);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-2, px(24));
            pLp.setMargins(px(3), 0, px(3), 0);
            pills.addView(pill, pLp);
            luxuryModePills.add(pill);
            quranHits.add(pill, dpReal(48), dpReal(40));
        }
        luxuryQuranCard.addView(pills, new LinearLayout.LayoutParams(-1, px(26)));

        // 2. Now playing: the reciter or the station, large; the surah, or «● مباشر», under it.
        luxuryQuranTitle = text(L10n.t("القرآن الكريم"), 18f, theme.textPrimary, 700);
        luxuryQuranTitle.setGravity(Gravity.CENTER);
        fitText(luxuryQuranTitle, 18f, 0.66f); // 4.8.4-car: long station names shrink before they are cut
        luxuryQuranTitle.setPadding(0, px(4), 0, 0);
        luxuryQuranCard.addView(luxuryQuranTitle, new LinearLayout.LayoutParams(-1, px(30)));
        luxuryQuranSub = text(L10n.t("إذاعة القرآن الكريم"), 13.5f, theme.textSecondary, 700);
        luxuryQuranSub.setGravity(Gravity.CENTER);
        luxuryQuranSub.setSingleLine(true);
        luxuryQuranSub.setEllipsize(TextUtils.TruncateAt.END);
        luxuryQuranCard.addView(luxuryQuranSub, new LinearLayout.LayoutParams(-1, px(22)));

        // The station's own logo: on the disc while a radio plays (no longer in the title's corner).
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
        luxuryStationLogo.setContentDescription(L10n.t("الإذاعات"));
        luxuryStationLogo.setOnClickListener(v -> RadioPage.open(this));
        // The radio door of 4.7 is replaced by the «FM» pill; kept off the screen for the morph code.
        luxuryRadioDoor = new ImageView(home);

        // 3. Prev / disc with play / next. In Arabic «التالي» is on the left and «السابق» on the right (the row is
        // right to left), and each arrow points the way it goes.
        LinearLayout discRow = new LinearLayout(home);
        discRow.setOrientation(LinearLayout.HORIZONTAL);
        discRow.setGravity(Gravity.CENTER);
        discRow.setClipChildren(false);
        boolean rtlRow = L10n.rtl();
        View qPrevBtn = makeQuranStepBtn(rtlRow ? Glyphs.NEXT : Glyphs.PREV, L10n.t("السابق"), v -> {
            stepQuran(false);
            updateLuxuryQuranCard();
        });
        discRow.addView(qPrevBtn, new LinearLayout.LayoutParams(px(44), px(44)));
        quranHits.add(qPrevBtn, dpReal(64), dpReal(64));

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
            CarUi.squash(v);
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
        quranHits.add(luxuryQuranPlayBtn, dpReal(64), dpReal(64));
        LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(px(116), px(112));
        dsLp.setMargins(px(6), 0, px(6), 0); // 4.8.4-car: 216 units, inside the card's 220 (the rings were cut)
        discRow.addView(discStage, dsLp);

        View qNextBtn = makeQuranStepBtn(rtlRow ? Glyphs.PREV : Glyphs.NEXT, L10n.t("التالي"), v -> {
            stepQuran(true);
            updateLuxuryQuranCard();
        });
        discRow.addView(qNextBtn, new LinearLayout.LayoutParams(px(44), px(44)));
        quranHits.add(qNextBtn, dpReal(64), dpReal(64));

        // 4.8.4-car: the disc's row takes any extra height of the card (fitHeroToScreen), so the pills stay at the top
        // and the tools at the bottom, and the disc sits between them.
        discRow.setMinimumHeight(px(112));
        luxuryQuranCard.addView(discRow, new LinearLayout.LayoutParams(-1, 0, 1f));

        // The sound wave: breathes while the Quran or a radio plays (still while driving).
        luxuryWave = new TvBackdrops.WaveView(home);
        LinearLayout.LayoutParams waveLp = new LinearLayout.LayoutParams(px(176), px(18));
        waveLp.gravity = Gravity.CENTER_HORIZONTAL;
        luxuryQuranCard.addView(luxuryWave, waveLp);

        // 4. The bar with elapsed | bar | remaining for a surah; the live state or the road wird's chip otherwise.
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
        luxuryQuranBar.setOnStep(this::seekQuranBy);
        luxuryBarRow.addView(luxuryQuranBar, new LinearLayout.LayoutParams(0, px(22), 1f));
        // The bar looks 22dp tall; a touch within 64 real dp of it still reaches it, at the place along it.
        quranHits.addTrack(luxuryQuranBar, dpReal(64));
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
        // One width for the chip whatever it says, so the card keeps its shape when it changes.
        barSlot.addView(luxuryWirdChip, new FrameLayout.LayoutParams(px(212), -2, Gravity.CENTER));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, px(30));
        wLp.topMargin = px(1);
        wLp.bottomMargin = px(2);
        luxuryQuranCard.addView(barSlot, wLp);

        // 5. The tools: favourite, library, sleep timer, save for the road.
        LinearLayout tools = new LinearLayout(home);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER);
        tools.setClipChildren(false);

        luxuryQuranStar = text("☆", 19f, theme.gold, 700);
        luxuryQuranStar.setGravity(Gravity.CENTER);
        luxuryQuranStar.setContentDescription(L10n.t("المفضلة"));
        luxuryStarBtn = quranTool(luxuryQuranStar, v -> {
            boolean added = quran.toggleCurrentFavorite();
            favouriteChanged();
            L10n.toast(home, added ? L10n.t("تمت الإضافة إلى المفضلة ★") : L10n.t("تمت الإزالة من المفضلة"), Toast.LENGTH_SHORT).show();
        });
        tools.addView(luxuryStarBtn, toolLp());

        luxuryLibIcon = new ImageView(home);
        luxuryLibIcon.setImageDrawable(new Glyphs(Glyphs.APPS, theme.gold, px(18)));
        luxuryQuranSwitchBtn = quranTool(luxuryLibIcon, v -> {
            if (drive.locked()) {
                // ٦ Long lists wait for the car to stop.
                L10n.toast(home, L10n.t("القوائم متاحة عند توقف السيارة"), Toast.LENGTH_SHORT).show();
                return;
            }
            if (quran.mode() == QuranTvPlayer.MODE_FM) {
                RadioPage.open(this);
            } else {
                library.open(quran.mode() == QuranTvPlayer.MODE_RADIO ? QuranLibrary.TAB_RADIOS : QuranLibrary.TAB_RECITERS);
            }
        });
        luxuryQuranSwitchBtn.setId(View.generateViewId());
        luxuryQuranSwitchBtn.setContentDescription(L10n.t("القراء والإذاعات"));
        tools.addView(luxuryQuranSwitchBtn, toolLp());

        luxurySleepIcon = new ImageView(home);
        luxurySleepIcon.setImageDrawable(new Glyphs(Glyphs.TIMER, theme.gold, px(18)));
        luxurySleepBtn = quranTool(luxurySleepIcon, v -> openSleepTimer());
        luxurySleepBtn.setContentDescription(L10n.t("مؤقت الإيقاف"));
        luxurySleepBadge = text("", 9f, 0xFF141008, 700);
        luxurySleepBadge.setGravity(Gravity.CENTER);
        luxurySleepBadge.setSingleLine(true);
        luxurySleepBadge.setPadding(px(4), 0, px(4), 0);
        luxurySleepBadge.setVisibility(View.GONE);
        luxurySleepBtn.addView(luxurySleepBadge, new FrameLayout.LayoutParams(-2, px(15), Gravity.TOP | Gravity.END));
        tools.addView(luxurySleepBtn, toolLp());

        luxurySaveRing = new CarUi.SaveRing(home);
        luxurySaveBtn = quranTool(luxurySaveRing, v -> saveCurrentSurah());
        luxurySaveBtn.setContentDescription(L10n.t("حفظ السورة للطريق"));
        tools.addView(luxurySaveBtn, toolLp());

        luxuryQuranCard.addView(tools, new LinearLayout.LayoutParams(-1, px(44)));
        quranCardMorph(cardFmTexts ? 1f : 0f); // the logo, as the card opens

        // ---- Column 2: Center Matches Header + Scroll Container ----
        luxuryCenterCol = new LinearLayout(home);
        luxuryCenterCol.setOrientation(LinearLayout.VERTICAL);
        luxuryCenterCol.setGravity(Gravity.CENTER_HORIZONTAL);
        luxuryCenterCol.setClipChildren(true);
        luxuryCenterCol.setClipToPadding(true);

        luxuryMatchesHead = text(L10n.t("المباريات القادمة"), 20f, theme.textPrimary, 700);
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
        luxuryPrayerTitle = text(L10n.t("مواقيت الصلاة والأخبار"), 16.5f, theme.textPrimary, 700);
        luxuryPrayerTitle.setGravity(Gravity.CENTER);
        // 4.8.4-car: one line, clear of the speaker in the corner (the English title ran under it).
        luxuryPrayerTitle.setPadding(px(30), 0, px(30), 0);
        fitText(luxuryPrayerTitle, 16.5f, 0.72f);
        FrameLayout pnHead = new FrameLayout(home);
        pnHead.addView(luxuryPrayerTitle, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        luxuryNewsSpeaker = new ImageView(home);
        luxuryNewsSpeaker.setScaleType(ImageView.ScaleType.CENTER);
        luxuryNewsSpeaker.setContentDescription(L10n.t("اسمع الأخبار"));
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
        luxuryNewsHead = text(L10n.t("آخر الأخبار"), 13f, theme.gold, 700);
        fitText(luxuryNewsHead, 13f, 0.75f);
        newsRow.addView(luxuryNewsHead, new LinearLayout.LayoutParams(0, -2, 1f));
        luxuryNewsChip = text("", 11f, theme.textPrimary, 700); // 4.8.4-car: 9.5 was below a glance
        luxuryNewsChip.setSingleLine(true);
        luxuryNewsChip.setGravity(Gravity.CENTER);
        luxuryNewsChip.setPadding(px(8), px(1), px(8), px(1));
        luxuryNewsChip.setTextDirection(L10n.textDir());
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-2, -2);
        chipLp.setMarginStart(px(8)); // 4.8.4-car: «آخر الأخبار» touched the source chip
        newsRow.addView(luxuryNewsChip, chipLp);
        luxuryNewsAge = text("", 11f, theme.textSecondary, 600);
        luxuryNewsAge.setSingleLine(true);
        LinearLayout.LayoutParams ageLp = new LinearLayout.LayoutParams(-2, -2);
        ageLp.setMarginStart(px(6));
        newsRow.addView(luxuryNewsAge, ageLp);
        // 4.8.6-car: «♪» turns the slot to «يُشغَّل الآن» (what Spotify, Anghami or the phone plays).
        luxuryNpPill = text("♪", 12f, theme.textPrimary, 700);
        luxuryNpPill.setGravity(Gravity.CENTER);
        luxuryNpPill.setContentDescription(L10n.t("يُشغَّل الآن"));
        luxuryNpPill.setOnClickListener(v -> {
            CarUi.squash(v);
            showNowPlaying(true);
        });
        LinearLayout.LayoutParams npLp = new LinearLayout.LayoutParams(px(30), px(24));
        npLp.setMarginStart(px(6));
        newsRow.addView(luxuryNpPill, npLp);
        luxuryNewsBox.addView(newsRow, new LinearLayout.LayoutParams(-1, -2));

        luxuryNewsBody = text(L10n.t("جارٍ تحميل الأخبار..."), 13.5f, theme.textPrimary, 700);
        luxuryNewsBody.setMaxLines(4);
        luxuryNewsBody.setLineSpacing(px(2), 1f);
        // 4.8.4-car: the headline grows into the room the card has (up to 23) instead of leaving half of it empty.
        {
            float nsp = scale * home.getResources().getDisplayMetrics().scaledDensity;
            int nMin = Math.round(Fonts.size(13.5f) * nsp);
            luxuryNewsBody.setAutoSizeTextTypeUniformWithConfiguration(nMin,
                    Math.max(nMin + 1, Math.round(Fonts.size(23f) * nsp)), 1, TypedValue.COMPLEX_UNIT_PX);
        }
        luxuryNewsBody.setEllipsize(TextUtils.TruncateAt.END);
        luxuryNewsBody.setGravity(Gravity.TOP | Gravity.START);
        luxuryNewsBody.setPadding(0, px(6), 0, 0);
        luxuryNewsBox.addView(luxuryNewsBody, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout ctl = new LinearLayout(home);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER);
        luxuryNewsPrev = newsRing(Glyphs.CHEVRON_RIGHT, L10n.t("الخبر السابق"), v -> stepNews(-1));
        ctl.addView(luxuryNewsPrev, new LinearLayout.LayoutParams(px(26), px(26)));
        luxuryNewsDots = new CarUi.WormDots(home);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(px(52), px(8));
        dLp.setMargins(px(10), 0, px(10), 0);
        ctl.addView(luxuryNewsDots, dLp);
        luxuryNewsNext = newsRing(Glyphs.CHEVRON_LEFT, L10n.t("الخبر التالي"), v -> stepNews(1));
        ctl.addView(luxuryNewsNext, new LinearLayout.LayoutParams(px(26), px(26)));
        luxuryNewsBox.addView(ctl, new LinearLayout.LayoutParams(-1, -2));
        swipeNews(luxuryNewsBox);
        // 4.8.6-car: the news and «يُشغَّل الآن» share the slot under the prayer times; one shows at a time.
        if (nowPlaying == null) {
            nowPlaying = new NowPlayingCard(this);
            nowPlaying.setOnShowNews(() -> showNowPlaying(false));
            nowPlaying.setOnStarted(() -> showNowPlaying(true));
        }
        FrameLayout slot = new FrameLayout(home);
        slot.addView(luxuryNewsBox, new FrameLayout.LayoutParams(-1, -1));
        slot.addView(nowPlaying.view, new FrameLayout.LayoutParams(-1, -1));
        luxuryPrayerNewsCard.addView(slot, new LinearLayout.LayoutParams(-1, 0, 1f));
        showNowPlaying(home.prefs.getBoolean(PREF_NP_FRONT, false));
    }

    /** 4.8.6-car: «يُشغَّل الآن» (its own file: {@link NowPlayingCard}); null until the stage is built. */
    NowPlayingCard nowPlaying;
    private static final String PREF_NP_FRONT = "np_front";

    /** The slot under the prayer times shows «يُشغَّل الآن» (true) or the news (false); the choice stays. */
    void showNowPlaying(boolean on) {
        if (nowPlaying == null) return;
        home.prefs.edit().putBoolean(PREF_NP_FRONT, on).apply();
        luxuryNewsBox.setVisibility(on ? View.GONE : View.VISIBLE);
        nowPlaying.setShown(on);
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
        if (luxuryQuranCard == null) return;
        if (ed()) {
            styleEditorialCards();
            return;
        }
        for (View v : new View[]{luxuryQuranCard, luxuryCenterCol, luxuryPrayerNewsCard}) {
            if (v != null) v.setElevation(0f);
        }
        brandEditorial = false;
        refreshUpdateStar();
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
        styleTopBar();
        restyleNowPlaying();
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
        final int olive = 0xFF5F605B;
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

        brandEditorial = true;
        refreshUpdateStar();
        luxuryCenterMeta.setTextColor(0xFF3B3C37); // 4.8.4-car: darker than the olive, read at a glance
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
        luxuryNewsAge.setTextColor(0xFF5F605B);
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
        styleTopBar();
        restyleNowPlaying();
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
        String name = L10n.t("سارة هوم");
        int space = Math.max(0, name.indexOf(' '));
        android.text.SpannableString sp = new android.text.SpannableString(name);
        sp.setSpan(new android.text.style.ForegroundColorSpan(0xFF8A8B86), 0, space, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new android.text.style.ForegroundColorSpan(0xFF020100), Math.min(name.length(), space + 1), name.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sp;
    }

    // ---------------------------------------------------------------- 4.8.1: the update alert on the brand's star

    /** Which brand is shown: the editorial two-tone name (no star in 4.7), or «۞  سارة هوم». */
    private boolean brandEditorial;
    private android.animation.ValueAnimator starPulse;
    private PulseStarSpan starSpan;
    static final int UPDATE_RED = 0xFFFF4D5E;

    /**
     * The ۞ drawn by itself, so it alone turns red and pulses (scale 1 → 1.18 and back, 1.2 s) without the line being
     * laid out again: its width stays that of the glyph, only its drawing grows.
     */
    static final class PulseStarSpan extends android.text.style.ReplacementSpan {
        float scale = 1f;
        float alpha = 1f;
        int color = UPDATE_RED;

        @Override
        public int getSize(android.graphics.Paint paint, CharSequence text, int start, int end, android.graphics.Paint.FontMetricsInt fm) {
            if (fm != null) paint.getFontMetricsInt(fm);
            return Math.round(paint.measureText(text, start, end));
        }

        @Override
        public void draw(android.graphics.Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom,
                         android.graphics.Paint paint) {
            float w = paint.measureText(text, start, end);
            int save = canvas.save();
            canvas.scale(scale, scale, x + w / 2f, (top + bottom) / 2f);
            int old = paint.getColor();
            paint.setColor(withAlpha(color, alpha));
            canvas.drawText(text, start, end, x, y, paint);
            paint.setColor(old);
            canvas.restoreToCount(save);
        }
    }

    /**
     * The brand as in 4.7 when there is no update. A newer car release found by the daily check (OtaUpdater), not yet
     * downloaded: the ۞ is red and pulses (still while driving, or with the animations off), and a touch while parked
     * opens the update. A downloaded one keeps its own «تحديث جاهز» chip, so the star stays as it is.
     */
    void refreshUpdateStar() {
        if (luxuryBrandTitle == null) return;
        boolean alert = OtaUpdater.updateFoundNotReady(home);
        // 4.8.4-car: no «۞» before the name: drawn in this font it read as a second settings gear. It comes back,
        // pulsing, only to say an update is waiting.
        CharSequence base = brandEditorial ? editorialBrand() : L10n.t("سارة هوم");
        if (!alert) {
            stopStarPulse();
            luxuryBrandTitle.setText(base);
            luxuryBrandTitle.setOnClickListener(null);
            luxuryBrandTitle.setClickable(false);
            luxuryBrandTitle.setContentDescription(null);
            return;
        }
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        sb.append("۞  ");
        sb.append(base);
        int at = sb.toString().indexOf('۞');
        if (starSpan == null) starSpan = new PulseStarSpan();
        if (at >= 0) sb.setSpan(starSpan, at, at + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        luxuryBrandTitle.setText(sb);
        luxuryBrandTitle.setContentDescription(L10n.t("يتوفر تحديث لسارة هوم"));
        luxuryBrandTitle.setClickable(true);
        luxuryBrandTitle.setOnClickListener(v -> {
            if (drive.locked() || OtaUpdater.mayBeMoving(home)) {
                L10n.toast(home, L10n.t("التحديث متاح عند توقف السيارة"), Toast.LENGTH_SHORT).show();
                return;
            }
            TvUpdater.checkNow(home, home.prefs);
        });
        boolean motion = !SaraMotion.driving() && SaraMotion.level() != SaraMotion.OFF;
        if (!motion) {
            stopStarPulse();
            return;
        }
        if (starPulse == null) {
            starPulse = android.animation.ValueAnimator.ofFloat(0f, 1f);
            starPulse.setDuration(600L);
            starPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            starPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            starPulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            starPulse.addUpdateListener(a -> {
                float f = (float) a.getAnimatedValue();
                if (SaraMotion.driving()) {
                    stopStarPulse(); // the car moved: red and still
                    return;
                }
                starSpan.scale = 1f + 0.18f * f;
                starSpan.alpha = 1f - 0.25f * f;
                luxuryBrandTitle.invalidate();
            });
        }
        if (!starPulse.isStarted()) starPulse.start();
    }

    private void stopStarPulse() {
        if (starPulse != null) starPulse.cancel();
        if (starSpan != null) {
            starSpan.scale = 1f;
            starSpan.alpha = 1f;
        }
        if (luxuryBrandTitle != null) luxuryBrandTitle.invalidate();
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
        applyQuranDriveCalm(playing);
        if (luxuryQuranStar != null) luxuryQuranStar.setText(quran.isCurrentFavorite() ? "★" : "☆");
        checkSleepEndOfSurah();
        updateRecitationBar();
        if (drive.active()) drive.update();
        if (radioPage != null) radioPage.refresh();
        rear.refresh();
        view.removeCallbacks(barTick);
        if (playing && quran.mode() == QuranTvPlayer.MODE_SURAH) {
            view.postDelayed(barTick, 2000);
        }
    }

    /**
     * The card's words for what plays now (4.8.1): the reciter or the station large, the surah under it, or
     * «● مباشر» with a red dot for a radio; the station's logo on the disc for an Arab station.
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
            sub = L10n.t("سورة ") + QuranTvPlayer.surah(quran.surahNumber() - 1);
            live = false;
        }
        luxuryQuranTitle.setText(title == null ? "" : title);
        if (live) {
            String word = L10n.t("● مباشر");
            String line = sub == null || sub.isEmpty() ? word : word + " · " + L10n.t(sub);
            android.text.SpannableString sp = new android.text.SpannableString(line);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF4D5E), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            luxuryQuranSub.setText(sp);
        } else {
            luxuryQuranSub.setText(sub);
        }
        if (luxuryQuranStar != null) luxuryQuranStar.setText(quran.isCurrentFavorite() ? "★" : "☆");
        stylePills();
        updateSaveState();
        updateSleepBadge();
        updateRecitationBar();
    }

    private GradientDrawable logoCircle(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        g.setStroke(px(1), 0x66F0C66E);
        return g;
    }

    /** The bar while a surah plays or is held; otherwise the road wird's suggestion in its place. */
    /** Moves the playing surah by whole seconds; false when there is nothing to move (a station, or no surah). */
    boolean seekQuranBy(int seconds) {
        if (!quran.stepBy(seconds)) return false;
        updateRecitationBar();
        if (drive != null) drive.update();
        return true;
    }

    private void updateRecitationBar() {
        if (luxuryQuranBar == null) return;
        if (newsPausedQuran && newsVoice != null && newsVoice.speaking()) {
            // The news is read aloud: the recitation waits and carries on from its place after it.
            luxuryBarRow.setVisibility(View.GONE);
            luxuryWirdChip.setVisibility(View.VISIBLE);
            luxuryWirdChip.setText(quran.mode() == QuranTvPlayer.MODE_FM ? L10n.t("❚❚  تعود الإذاعة بعد النشرة") : L10n.t("❚❚  تُستأنف التلاوة بعد النشرة"));
            luxuryWirdChip.setOnClickListener(v -> newsVoice.stop());
            return;
        }
        boolean radioLive = quran.mode() == QuranTvPlayer.MODE_RADIO && (quran.isPlayingOrBuffering()
                || quran.state() == QuranTvPlayer.STATE_ERROR);
        if (quran.mode() == QuranTvPlayer.MODE_FM || radioLive) {
            // A station: no progress to show, only whether it is on the air.
            int st = quran.state();
            luxuryBarRow.setVisibility(View.GONE);
            luxuryWirdChip.setVisibility(View.VISIBLE);
            luxuryWirdChip.setText(st == QuranTvPlayer.STATE_PLAYING ? L10n.t("●  بث مباشر")
                    : st == QuranTvPlayer.STATE_BUFFERING ? L10n.t("…  يتصل بالإذاعة")
                    : st == QuranTvPlayer.STATE_ERROR ? L10n.t("يعيد الاتصال…") : L10n.t("▶  تشغيل الإذاعة"));
            luxuryWirdChip.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.togglePlayPause();
            });
            return;
        }
        boolean surah = quran.mode() == QuranTvPlayer.MODE_SURAH;
        boolean active = quran.isPlayingOrBuffering() || quran.isPaused();
        if (active) {
            luxuryWirdChip.setVisibility(View.GONE);
            luxuryBarRow.setVisibility(View.VISIBLE);
            luxuryQuranBar.shapeFor(surah ? quran.surahNumber() : 0);
            int d = quran.durationMs();
            int pos = quran.positionMs();
            luxuryQuranBar.setProgress(surah && d > 0 ? pos / (float) d : (surah ? 0f : -1f));
            // Elapsed at the reading start, remaining at its end (Arabic-Indic digits in Arabic, Western in English).
            luxuryElapsed.setText(surah && d > 0 ? home.localDigits(clock(pos)) : "");
            luxuryRemain.setText(surah && d > 0 ? "−" + home.localDigits(clock(Math.max(0, d - pos))) : "");
            return;
        }
        luxuryBarRow.setVisibility(View.GONE);
        luxuryWirdChip.setVisibility(View.VISIBLE);
        int[] stop = quran.lastStop();
        if (stop != null) {
            luxuryWirdChip.setText(L10n.t("▶ أكمل سورة ") + QuranTvPlayer.surah(stop[0] - 1) + L10n.t(" من ") + home.localDigits(clock(stop[2])));
            luxuryWirdChip.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.resumeLastStop();
            });
        } else if (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.FRIDAY) {
            luxuryWirdChip.setText(L10n.t("▶ سورة الكهف · اليوم الجمعة"));
            luxuryWirdChip.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.selectSurah(18, true);
            });
        } else {
            luxuryWirdChip.setText(L10n.t("▶ ختمة السيارة: سورة ") + QuranTvPlayer.surah(quran.khatmaNext() - 1) + " · "
                    + home.localDigits(quran.khatmaDone()) + L10n.t(" من ١١٤"));
            luxuryWirdChip.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.playKhatma();
            });
        }
    }

    /** 1:23:10 or 23:10. */
    private static String clock(int ms) {
        int sec = Math.max(0, ms / 1000);
        int h = sec / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s) : String.format(Locale.US, "%d:%02d", m, s);
    }

    /** ٦ The star of the card turns and beats once. */
    void favouriteChanged() {
        if (luxuryQuranStar != null) {
            luxuryQuranStar.setText(quran.isCurrentFavorite() ? "★" : "☆");
            CarUi.pulse(luxuryQuranStar);
        }
    }

    private boolean isWifiConnected() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) home.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            android.net.Network net = cm.getActiveNetwork();
            if (net == null) return false;
            android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception ignored) {
            return false;
        }
    }

    private int luxuryTopIconColor(int glyph, boolean focused) {
        if (theme.sky != null && !focused) return headerLight() ? 0xFF1C1B18 : 0xFFF5F7FF; // 4.8.5-car: over the sky
        // 4.8.6-car: a connected Wi-Fi shows blue on the editorial day too (it was black like every icon, so «connected» never showed).
        if (ed() && !focused && glyph == Glyphs.WIFI && isWifiConnected()) return 0xFF1A73E8;
        if (ed()) return focused ? 0xFFFFFFFF : 0xFF020100;
        if (focused) {
            return theme.light ? 0xFFFFE599 : 0xFF0E111C;
        }
        if (glyph == Glyphs.WIFI && isWifiConnected()) {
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
        return glyph;
    }

    private void refreshLuxuryTopIcons() {
        for (int i = 0; i < luxuryTopIcons.size() && i < luxuryTopGlyphIds.size(); i++) {
            View parent = (View) luxuryTopIcons.get(i).getParent();
            boolean focused = parent != null && parent.isFocused() && !parent.isInTouchMode();
            int rawGlyph = luxuryTopGlyphIds.get(i);
            luxuryTopIcons.get(i).setImageDrawable(new Glyphs(resolvedLuxuryGlyph(rawGlyph), luxuryTopIconColor(rawGlyph, focused), M.px(22)));
        }
    }

    // ---------------------------------------------------------------- 4.8.1: the Quran card's tools

    /** Real dp (not the card's scale): for touch targets. */
    private int dpReal(float dp) {
        return Math.round(dp * home.getResources().getDisplayMetrics().density);
    }

    private LinearLayout.LayoutParams toolLp() {
        return new LinearLayout.LayoutParams(0, -1, 1f);
    }

    /** A tool of the card: a quarter of the row to touch, a small glass circle to see. */
    private FrameLayout quranTool(View content, final View.OnClickListener click) {
        FrameLayout b = new FrameLayout(home);
        b.setFocusable(true);
        b.setClickable(true);
        b.setClipChildren(false);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        FrameLayout face = new FrameLayout(home);
        face.setBackground(glassBox(theme.light ? 0x249A6A1E : 0x29FFFFFF, theme.activePrayerBorder, px(999)));
        boolean textual = content instanceof TextView;
        face.addView(content, textual ? new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
                : new FrameLayout.LayoutParams(px(22), px(22), Gravity.CENTER));
        b.addView(face, new FrameLayout.LayoutParams(px(38), px(38), Gravity.CENTER));
        luxuryQuranTools.add(face);
        quranHits.add(b, dpReal(48), dpReal(48));
        focusGrow(b, 1.08f, px(999), false);
        return b;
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

    /** The active mode's pill is filled with gold; the others are glass. */
    private void stylePills() {
        int mode = quran.mode();
        int[] modes = {QuranTvPlayer.MODE_SURAH, QuranTvPlayer.MODE_RADIO, QuranTvPlayer.MODE_FM};
        int gold = ed() ? 0xFFF6E7C8 : theme.gold;
        int ink = ed() ? 0xFFFFFFFF : theme.textPrimary;
        int glass = ed() ? 0x2EFFFFFF : (theme.light ? 0x249A6A1E : 0x29FFFFFF);
        int rim = ed() ? 0x59FFFFFF : theme.activePrayerBorder;
        for (int i = 0; i < luxuryModePills.size() && i < modes.length; i++) {
            TextView p = luxuryModePills.get(i);
            boolean on = modes[i] == mode;
            p.setBackground(on ? glassBox(gold, Color.TRANSPARENT, px(999)) : glassBox(glass, rim, px(999)));
            p.setTextColor(on ? 0xFF141008 : ink);
        }
    }

    /** ٦ While driving: the disc stands still and the wave stays calm; the targets grow to 64 dp. */
    private void applyQuranDriveCalm(boolean playing) {
        boolean driving = SaraMotion.driving();
        boolean motion = !driving && SaraMotion.level() != SaraMotion.OFF;
        if (luxuryRosette != null) luxuryRosette.setSpinning(playing && motion);
        if (luxuryWave != null) luxuryWave.setPlaying(playing && motion);
        if (quranHits != null) {
            int h = dpReal(driving ? 64 : 48);
            for (View tool : new View[]{luxuryStarBtn, luxuryQuranSwitchBtn, luxurySleepBtn, luxurySaveBtn}) {
                if (tool != null) quranHits.setMin(tool, dpReal(64), h);
            }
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

    private void openSleepTimer() {
        boolean on = sleepAt > 0 || sleepEndOfSurah;
        boolean surah = quran.mode() == QuranTvPlayer.MODE_SURAH;
        final java.util.List<String> items = new ArrayList<>();
        final java.util.List<Integer> choices = new ArrayList<>(); // minutes; -1 end of surah; 0 cancel
        for (int m : new int[]{15, 30, 60}) {
            items.add(m == 60 ? L10n.t("بعد ساعة") : L10n.t("بعد ") + home.localDigits(m) + L10n.t(" دقيقة"));
            choices.add(m);
        }
        if (surah) {
            items.add(L10n.t("عند نهاية السورة"));
            choices.add(-1);
        }
        if (on) {
            items.add(L10n.t("إلغاء المؤقت"));
            choices.add(0);
        }
        showTvListDialog(L10n.t("مؤقت الإيقاف: يتوقف التشغيل"), items.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> {
                    int c = choices.get(which);
                    handler.removeCallbacks(sleepTick);
                    sleepAt = 0;
                    sleepEndOfSurah = false;
                    if (c > 0) {
                        sleepAt = System.currentTimeMillis() + c * 60000L;
                        handler.postDelayed(sleepTick, 30000L);
                        L10n.toast(home, L10n.t("يتوقف التشغيل ") + items.get(which), Toast.LENGTH_SHORT).show();
                    } else if (c < 0) {
                        sleepEndOfSurah = true;
                        sleepSurah = quran.surahNumber();
                        L10n.toast(home, L10n.t("يتوقف التشغيل عند نهاية السورة"), Toast.LENGTH_SHORT).show();
                    } else {
                        L10n.toast(home, L10n.t("أُلغي مؤقت الإيقاف"), Toast.LENGTH_SHORT).show();
                    }
                    updateSleepBadge();
                });
    }

    private void sleepFire() {
        handler.removeCallbacks(sleepTick);
        sleepAt = 0;
        sleepEndOfSurah = false;
        quran.stop();
        updateSleepBadge();
        updateLuxuryQuranCard();
        L10n.toast(home, L10n.t("أوقف المؤقت التشغيل"), Toast.LENGTH_SHORT).show();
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
        if (luxurySleepBadge == null) return;
        if (sleepAt > 0) {
            long mins = Math.max(1L, (sleepAt - System.currentTimeMillis() + 59999L) / 60000L);
            luxurySleepBadge.setText(home.localDigits(String.valueOf(mins)));
            luxurySleepBadge.setVisibility(View.VISIBLE);
        } else if (sleepEndOfSurah) {
            luxurySleepBadge.setText(L10n.t("نهاية"));
            luxurySleepBadge.setVisibility(View.VISIBLE);
        } else {
            luxurySleepBadge.setVisibility(View.GONE);
        }
    }

    // ---- save the surah for the road

    private String saveKey() {
        return quran.currentReciter().server + "|" + quran.surahNumber();
    }

    private void updateSaveState() {
        if (luxurySaveBtn == null) return;
        boolean surah = quran.mode() == QuranTvPlayer.MODE_SURAH;
        luxurySaveBtn.setEnabled(surah);
        luxurySaveBtn.setAlpha(surah ? 1f : 0.5f); // 4.8.4-car: dimmed, still visible (0.35 read as missing)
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
            L10n.toast(home, L10n.t("الحفظ للطريق للسور فقط"), Toast.LENGTH_SHORT).show();
            return;
        }
        final String server = quran.currentReciter().server;
        final int surah = quran.surahNumber();
        final String k = server + "|" + surah;
        if (cardDownloads.containsKey(k)) return;
        if (SurahDownloads.saved(home, server, surah)) {
            L10n.toast(home, L10n.t("محفوظة للطريق · ") + L10n.t("سورة ") + QuranTvPlayer.surah(surah - 1), Toast.LENGTH_SHORT).show();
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
                L10n.toast(home, L10n.t("تعذّر حفظ سورة ") + QuranTvPlayer.surah(surah - 1), Toast.LENGTH_SHORT).show();
            }
        })));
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
        tile.setContentDescription(L10n.t("كل التطبيقات"));
        tile.setOnClickListener(v -> openAllAppsModal(allApps));
        focusGrow(tile, TvBackdrops.Metrics.SCALE_TILE, M.px(TvBackdrops.Metrics.R_CARD), true);
        tiles.add(tile);
        return tile;
    }

    private void openAllAppsModal(final List<HomeActivity.AppEntry> allApps) {
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dpx(22), dpx(18), dpx(22), dpx(18));
        root.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme,
                theme.light ? 0xF7FFFDF8 : 0xF50E1525, theme.gold, dpx(22)));

        LinearLayout hdr = new LinearLayout(home);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(dtext(L10n.t("التطبيقات (") + home.localDigits(allApps.size()) + ")", 18f, theme.gold, 700),
                new LinearLayout.LayoutParams(0, -2, 1f));
        final AlertDialog[] holder = new AlertDialog[1];
        TextView closeBtn = dtext(L10n.t("إغلاق"), 13f, 0xFF141008, 700);
        closeBtn.setPadding(dpx(18), dpx(7), dpx(18), dpx(7));
        closeBtn.setBackground(glassBox(theme.gold, Color.WHITE, dpx(12)));
        closeBtn.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); });
        hdr.addView(closeBtn);
        root.addView(hdr);

        ScrollView sc = new ScrollView(home);
        sc.setVerticalScrollBarEnabled(true);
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
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / perRow), GridLayout.spec(i % perRow));
            lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            g.addView(cell, lp);
        }
        sc.addView(g);
        TextView tip = dtext(L10n.t("الأوائل هم شريطك القديم بترتيبه · ضغطة طويلة على تطبيق: اجعله الأول، أو معلوماته، أو إخفاؤه"), 11f, theme.textSecondary, 500);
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
            dialog.getWindow().setLayout(dpx(870), WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private void updateLuxuryInfoCard() {
        if (luxuryPrayersCol == null) return;
        refreshLuxuryTopIcons();
        long now = System.currentTimeMillis();
        String timeStr = home.localDigits(android.text.format.DateFormat.getTimeFormat(home).format(new Date(now)));
        String day = new SimpleDateFormat(L10n.t("EEEE، d MMMM yyyy"), L10n.dateLocale()).format(new Date(now));
        String meta = day + "   ·   " + timeStr;
        if (home.prefs.getBoolean("prayer_on", true)) {
            // The time left to the next prayer ("العشاء بعد ٢٥ د"), kept from the TV layout that 4.5.14-car removed.
            meta += "   ·   " + home.localDigits(Prayers.nextText(home, home.prefs, now));
        }
        luxuryCenterMeta.setText(meta);

        Weather.Now w = Weather.cached(home.prefs);
        String city = Places.hereName(home, home.prefs);
        luxuryWeatherFoot.setTextColor(theme.textPrimary);
        if (w != null) {
            luxuryWeatherFoot.setText(city + "  " + home.localDigits((int) Math.round(w.temp)) + "°");
            if (ed()) luxuryWeatherFoot.setTextColor(0xFF5F605B);
            Drawable wIcon = new Weather.Icon(Weather.iconType(w.code, w.day), theme.gold, px(24));
            wIcon.setBounds(0, 0, px(24), px(24));
            luxuryWeatherFoot.setCompoundDrawablesRelative(wIcon, null, null, null);
            luxuryWeatherFoot.setCompoundDrawablePadding(px(7));
        } else {
            luxuryWeatherFoot.setText("📍 " + city);
            luxuryWeatherFoot.setCompoundDrawablesRelative(null, null, null, null);
        }

        luxuryPrayersCol.removeAllViews();
        long[] times = Prayers.timesFor(home.prefs, now);
        long[] next = Prayers.next(home.prefs, now);
        int nextIdx = (next != null && next.length > 0) ? (int) next[0] : -1;
        int[] indices = {0, 2, 3, 4, 5};
        for (int k = 0; k < indices.length; k++) {
            int idx = indices[k];
            boolean coming = idx == nextIdx;
            LinearLayout cell = new LinearLayout(home);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(px(3), px(4), px(3), px(4)); // 4.8.4-car: a little room by the edges (was 2)
            if (ed()) {
                if (coming) {
                    CarUi.TideDrawable tide = new CarUi.TideDrawable(0xFF070705, 0x47C6A36E, 0xFF070705, px(20), 1f);
                    tide.setLevelFraction(prayerElapsed(now, times, next));
                    cell.setBackground(tide);
                } else {
                    cell.setBackground(glassBox(0xFFEBE9E5, Color.TRANSPARENT, px(20)));
                }
            } else if (!coming) {
                // 4.8.4-car: every prayer has its cell, as in the editorial theme (the names floated loose before).
                cell.setBackground(glassBox(theme.light ? 0x12000000 : 0x14FFFFFF, Color.TRANSPARENT, px(11)));
            } else {
                // ٨ The gold rises in the coming prayer's cell with the time gone since the last prayer (redrawn each minute).
                CarUi.TideDrawable tide = new CarUi.TideDrawable(theme.light ? 0xFF3E3328 : theme.activePrayerBg,
                        (theme.gold & 0x00FFFFFF) | 0x4D000000, theme.gold, px(11), Math.max(2, px(1.2f)));
                tide.setLevelFraction(prayerElapsed(now, times, next));
                cell.setBackground(tide);
            }
            int nameInk = ed() ? (coming ? 0xFFD6BF90 : 0xFF5F605B)
                    : (coming ? (theme.light ? 0xFFFFE599 : theme.gold) : theme.textPrimary);
            TextView n = text(home.getString(Prayers.NAMES[idx]), 13.5f, nameInk, ed() ? 600 : 700);
            n.setMaxLines(1);
            n.setGravity(Gravity.CENTER);
            fitCell(n, 13.5f);
            cell.addView(n, new LinearLayout.LayoutParams(-1, -2));
            String when = Prayers.timeText(home, home.prefs, times[idx]);
            // 4.8.4-car: the cells show «4:58» / «٤:٥٨», not «4:58 AM» / «٤:٥٨ ص»: the prayer's name says the part of
            // the day, and five cells with the marker could only fit at a size too small to read in the car.
            if (L10n.isEnglish()) when = when.replaceAll("(?i)[\\s\\u00A0\\u202F]*[AP]\\.?M\\.?$", "").trim();
            else when = when.replaceAll("[\\s\\u00A0\\u202F\\u200E\\u200F]*[صم][\\u200E\\u200F]*$", "").trim(); // the same in Arabic: «٤:٥٨»
            TextView tm = text(when, 15f,
                    coming ? Color.WHITE : (ed() ? 0xFF020100 : theme.textPrimary), 700); // 4.8.4-car: full ink
            tm.setMaxLines(1);
            tm.setGravity(Gravity.CENTER);
            tm.setPadding(0, px(2), 0, 0);
            fitText(tm, 15f, 0.55f);
            cell.addView(tm, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (k > 0) cLp.setMarginStart(px(3));
            luxuryPrayersCol.addView(cell, cLp);
        }
        // Once laid out (autosize has run by then), before the frame is drawn.
        final View row = luxuryPrayersCol;
        row.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                row.getViewTreeObserver().removeOnPreDrawListener(this);
                evenPrayerCells();
                return true;
            }
        });
    }

    /**
     * 4.8.4-car: after autosize has fitted each cell, every time takes the smallest size the row needed, so the five
     * times read as one row («٤:٥٨ ص» was smaller than «٢:٤٤ م»). The names keep their own fit: one long name
     * («Maghrib») would otherwise shrink all five.
     */
    private void evenPrayerCells() {
        if (luxuryPrayersCol == null) return;
        float name = Float.MAX_VALUE, time = Float.MAX_VALUE;
        for (int i = 0; i < luxuryPrayersCol.getChildCount(); i++) {
            View c = luxuryPrayersCol.getChildAt(i);
            if (!(c instanceof LinearLayout) || ((LinearLayout) c).getChildCount() < 2) return;
            View n = ((LinearLayout) c).getChildAt(0), t = ((LinearLayout) c).getChildAt(1);
            if (!(n instanceof TextView) || !(t instanceof TextView) || n.getWidth() == 0) return;
            name = Math.min(name, ((TextView) n).getTextSize());
            time = Math.min(time, ((TextView) t).getTextSize());
        }
        for (int i = 0; i < luxuryPrayersCol.getChildCount(); i++) {
            LinearLayout c = (LinearLayout) luxuryPrayersCol.getChildAt(i);
            TextView n = (TextView) c.getChildAt(0), t = (TextView) c.getChildAt(1);
            t.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, time);
        }
    }

    /**
     * 4.8.4-car: a prayer cell's word or time shrinks (to 70%) to fit the cell rather than being cut
     * («Maghr», «4:58 A» in English on a 16:9 screen). Arabic fits at full size and does not change.
     */
    private void fitCell(TextView t, float sizeDp) {
        fitText(t, sizeDp, 0.62f);
    }

    /**
     * 4.8.4-car: one line that shrinks (down to {@code floor} of its size) before it is cut. Autosize needs maxLines,
     * not singleLine, and a width that does not wrap its content.
     */
    void fitText(TextView t, float sizeDp, float floor) {
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        float sp = scale * home.getResources().getDisplayMetrics().scaledDensity;
        int max = Math.round(Fonts.size(sizeDp) * sp);
        int min = Math.max(1, Math.round(max * floor));
        t.setAutoSizeTextTypeUniformWithConfiguration(min, Math.max(min + 1, max), 1, TypedValue.COMPLEX_UNIT_PX);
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

    private void renderNews(boolean animate) {
        if (luxuryNewsBody == null) return;
        newsItems = NewsFeed.rotation(home.prefs, NewsSources.enabled(home.prefs), 3, 5);
        if (newsItems.isEmpty()) {
            luxuryNewsBody.setText(L10n.t("جارٍ تحميل الأخبار..."));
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
            luxuryNewsAge.setText(home.localDigits(NewsFeed.age(home, item.time, System.currentTimeMillis()))); // 4.8.4-car: one digit set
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

    /** A touch on the headline: its page while the car stands; read aloud while driving (when there is an Arabic voice). */
    private void newsTapped() {
        if (newsItems.isEmpty()) return;
        if (drive.moving()) {
            if (newsVoice != null && newsVoice.available()) readNews(newsIndex, 1);
            return;
        }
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
            lines.add(NewsSources.name(it.source) + L10n.t("، ") + NewsFeed.age(home, it.time, System.currentTimeMillis()) + ": " + it.title);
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
        one.add(NewsSources.name(item.source) + L10n.t("، ") + NewsFeed.age(home, item.time, System.currentTimeMillis()) + ": "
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
        if (luxuryNewsSpeaker == null) return;
        boolean can = newsVoice != null && newsVoice.available();
        luxuryNewsSpeaker.setVisibility(can ? View.VISIBLE : View.INVISIBLE);
        boolean on = can && newsVoice.speaking();
        luxuryNewsSpeaker.setImageDrawable(new Glyphs(Glyphs.SPEAKER_LOUD, on ? (theme.light ? 0xFFFFFDF8 : 0xFF1B2233) : theme.gold, px(17)));
        luxuryNewsSpeaker.setBackground(on ? glassBox(theme.gold, theme.gold, px(15)) : null);
    }

    /** Guarantees clear diagonal color separation when both clubs share a similar primary kit color. */
    private static int resolveAwayColor(int homeCol, int awayCol) {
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
                new int[]{0x00000000, 0x8C080C16, 0xD9070B14}));
        // 4.8.4-car: tall enough for a two-line title and the time, so the names never sit on the bright stripe.
        card.addView(bottomScrim, new FrameLayout.LayoutParams(-1, px(118) + heroExtra() / 2, Gravity.BOTTOM));

        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(px(10), px(11), px(10), px(11));

        // Centered league + broadcast channel pill at top
        String ch = Matches.channel(match.league);
        String leagueTxt = (!ch.isEmpty() && !match.finished())
                ? Matches.leagueShort(match.league) + " · " + "\u2068" + ch + "\u2069" // 4.8.4-car: the Latin channel isolated
                : Matches.leagueName(match.league);
        TextView league = text(leagueTxt, 10.5f, 0xFFFDFBF7, 700);
        // 4.8.4-car: when the league and the channel do not fit the card («beIN SPOR...»), the league alone.
        int pillMax = Math.max(M.px(176), (Math.round((contentWidth - M.px(28)) * 0.44f) - px(26) - px(10)) / 2) - px(24);
        if (league.getPaint().measureText(leagueTxt) + px(20) > pillMax) {
            leagueTxt = Matches.leagueShort(match.league);
            league.setText(leagueTxt);
        }
        league.setSingleLine(true);
        league.setEllipsize(TextUtils.TruncateAt.END);
        league.setGravity(Gravity.CENTER);
        league.setPadding(px(10), px(3), px(10), px(3));
        league.setBackground(glassBox(0x66090E1A, 0x38FFFFFF, px(999)));
        col.addView(league, new LinearLayout.LayoutParams(-2, -2));
        // 4.8.4-car: in a tall card the crests and the names stay together: the free room goes above the crests,
        // a little between them and the names, none in a dead band in the middle.
        col.addView(new View(home), new LinearLayout.LayoutParams(1, 0, 1f));
        // The crests fit the card with the score between them: a live score («٥ - ٠») is wider than «VS», and two
        // 58-unit crests pushed out of a 1280-wide screen's card (cut at its edges, in 4.8.3 too).
        int cardInner = Math.max(M.px(176), (Math.round((contentWidth - M.px(28)) * 0.44f) - px(26) - px(10)) / 2) - px(20);
        int crest = Math.max(px(40), Math.min(px(58), (cardInner - px(hasScore ? 54 : 42)) / 2));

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
        mid.addView(hWrap, new LinearLayout.LayoutParams(crest, crest));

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
        mid.addView(aWrap, new LinearLayout.LayoutParams(crest, crest));

        col.addView(mid, new LinearLayout.LayoutParams(-1, -2));
        col.addView(new View(home), new LinearLayout.LayoutParams(1, 0, 0.2f));

        // Bottom: Matchup title + kickoff / live minute / finished state
        TextView title = text(homeName + L10n.t(" ضد ") + awayName, 15.5f, Color.WHITE, 700);
        // 4.8.4-car: two lines before any cut («كاشيوا ريسول ضد كونغ آ...» became «كاشيوا ريسول ضد» / «كونسادولي سابورو»).
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        title.setLineSpacing(0f, 0.92f);
        // Two lines of about the same length, not a long one and an orphan («... ضد كونغ آن» / «هانوي»).
        title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView sub;
        if (match.live) {
            String liveWord = L10n.t("● مباشر");
            String clk = home.matchClock(match.clock);
            String fullWhen = (clk != null && !clk.isEmpty() && !L10n.t("مباشر").equals(clk)) ? (liveWord + " " + clk) : liveWord;
            android.text.SpannableString sp = new android.text.SpannableString(fullWhen);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF4052), 0, liveWord.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sub = text("", 11f, 0xFFFFE6A3, 700);
            sub.setText(sp);
        } else if (match.finished()) {
            sub = text(L10n.t("انتهت"), 11f, 0xCCDFE6F5, 600);
        } else {
            String when = home.matchDay(match.time, System.currentTimeMillis()) + " "
                    + home.localDigits(android.text.format.DateFormat.getTimeFormat(home).format(new Date(match.time)));
            sub = text(when, 13f, 0xF2F2F4F8, 700); // 4.8.4-car: the kick-off, larger and brighter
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
        int pages = (matchCards.size() + 1) / 2;
        matchesWorm.setPosition(Math.max(0f, Math.min(1f, fraction)) * (pages - 1));
    }

    /** A score figure; when a goal changed it since it was last shown, the old figure rolls to the new (٩). */
    private TextView scoreText(String matchId, boolean homeSide, String value, float size) {
        String key = matchId + (homeSide ? "#h" : "#a");
        String before = shownScores.put(key, value);
        final CharSequence now = home.localDigits(value);
        boolean changed = before != null && !before.equals(value);
        final TextView t = text(changed ? home.localDigits(before) : now.toString(), size, Color.WHITE, 700);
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
            scoreBox.addView(text(home.localDigits(android.text.format.DateFormat.getTimeFormat(home).format(new Date(match.time))),
                    15f, Color.WHITE, 700));
        }
        middle.addView(scoreBox, new LinearLayout.LayoutParams(-2, -2));
        TextView state;
        if (match.live) {
            String clk = home.matchClock(match.clock);
            state = text(L10n.t("● مباشر") + (clk != null && !clk.isEmpty() && !L10n.t("مباشر").equals(clk) ? " " + clk : ""), 11.5f, 0xFFFF6070, 700);
        } else if (match.finished()) {
            state = text(L10n.t("انتهت"), 11.5f, 0xFFDFE4EC, 700);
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
            TextView both = text(L10n.t("كلاهما في ") + h.label, 10.5f, 0xFFFFE2A0, 700);
            both.setGravity(Gravity.CENTER);
            panel.addView(both, new LinearLayout.LayoutParams(-1, -2));
        } else if (h == null && a == null) {
            boolean asked = !TeamStanding.stale(home.prefs, match.homeId, match.league, System.currentTimeMillis());
            TextView none = text(asked ? L10n.t("ترتيب الفريقين غير متوفر في مصدر النتائج") : L10n.t("جارٍ جلب ترتيب الفريقين…"), 10.5f, 0xFFAAB2C2, 600);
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
        panel.addView(compareRow(L10n.t("الترتيب"), h == null ? null : home.localDigits(h.rank), a == null ? null : home.localDigits(a.rank),
                oneTable ? Integer.compare(a.rank, h.rank) : 0, false), rowLp());
        panel.addView(compareRow(L10n.t("النقاط"), h == null ? null : home.localDigits(h.points), a == null ? null : home.localDigits(a.points),
                oneTable ? Integer.compare(h.points, a.points) : 0, false), rowLp());
        panel.addView(compareRow(sameGames ? L10n.t("لعب ") + home.localDigits(h.played) + L10n.t(" · فاز · تعادل · خسر") : L10n.t("لعب · فاز · تعادل · خسر"),
                h == null ? null : record(h, !sameGames), a == null ? null : record(a, !sameGames), 0, true), rowLp());
        panel.addView(compareRow(L10n.t("فارق الأهداف"), h == null ? null : difference(h.difference), a == null ? null : difference(a.difference),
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
    private int medallionFill(String teamId) {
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
        TextView head = text(info == null ? "" : L10n.t("في ") + L10n.t(info.label) + (flag.isEmpty() ? "" : " " + flag.trim()), 10.5f, 0xFFFFE2A0, 700);
        head.setTextDirection(L10n.textDir());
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
        TextView k = text(L10n.t("آخر ٥ مباريات"), 10.5f, 0xFFAAB2C2, 600);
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
            String letter = c == 'W' ? L10n.t("ف") : c == 'D' ? L10n.t("ت") : L10n.t("خ");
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

    private View makeLuxuryTopIcon(int glyph, String desc, View.OnClickListener click) {
        FrameLayout btn = new FrameLayout(home);
        btn.setId(View.generateViewId());
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setContentDescription(desc);
        final ImageView iv = new ImageView(home);
        iv.setImageDrawable(new Glyphs(resolvedLuxuryGlyph(glyph), luxuryTopIconColor(glyph, false), M.px(22)));
        btn.addView(iv, new FrameLayout.LayoutParams(M.px(24), M.px(24), Gravity.CENTER));
        luxuryTopIcons.add(iv);
        luxuryTopGlyphIds.add(glyph);
        btn.setBackground(glassBox(Color.TRANSPARENT, Color.TRANSPARENT, px(22)));
        btn.setOnClickListener(click);
        btn.setOnFocusChangeListener((v, focused) -> {
            boolean showFoc = focused && !v.isInTouchMode();
            int fBg = ed() ? 0xFF070705 : (theme.light ? 0xFF3E3328 : 0xFFFFE08A);
            v.setBackground(glassBox(showFoc ? fBg : Color.TRANSPARENT, showFoc ? fBg : Color.TRANSPARENT, px(22)));
            iv.setImageDrawable(new Glyphs(resolvedLuxuryGlyph(glyph), luxuryTopIconColor(glyph, showFoc), M.px(22)));
            M.animateFocus(v, focused ? 1.12f : 1f, focused ? 4f : 0f);
            if (focused) {
                lastFocusedId = v.getId();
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

    /**
     * Aerial-TV-grade 100% deterministic 2D D-pad router.
     * Owns UP, DOWN, LEFT, RIGHT completely (with native TV directional sounds + edge bounce),
     * preventing Android's geometric FocusFinder or ScrollViews from ever jumping randomly.
     */
    private void handleLuxuryDpad(int code) {
        View cur = view.findFocus();
        if (cur == null || !isManagedFocusable(cur)) {
            restoreFocus();
            return;
        }
        boolean rtl = isRtl();
        boolean isForward = rtl ? (code == KeyEvent.KEYCODE_DPAD_LEFT) : (code == KeyEvent.KEYCODE_DPAD_RIGHT);
        boolean isBackward = rtl ? (code == KeyEvent.KEYCODE_DPAD_RIGHT) : (code == KeyEvent.KEYCODE_DPAD_LEFT);
        boolean isUp = (code == KeyEvent.KEYCODE_DPAD_UP);
        boolean isDown = (code == KeyEvent.KEYCODE_DPAD_DOWN);

        View target = null;

        // 1. Top Bar (tabs, Wi-Fi, day/night, quick menu)
        int topIdx = luxuryTopBtns.indexOf(cur);
        if (topIdx >= 0) {
            if (isForward && topIdx + 1 < luxuryTopBtns.size()) {
                target = luxuryTopBtns.get(topIdx + 1);
            } else if (isBackward && topIdx - 1 >= 0) {
                target = luxuryTopBtns.get(topIdx - 1);
            } else if (isDown) {
                target = !matchCards.isEmpty() ? matchCards.get(0) : luxuryQuranPlayBtn;
            }
        }
        // 2. Quran Play Button (center of Rotating Rosette Disc)
        else if (cur == luxuryQuranPlayBtn) {
            if (isUp && !luxuryTopBtns.isEmpty()) {
                target = luxuryTopBtns.get(0);
            } else if (isDown && luxuryQuranSwitchBtn != null) {
                target = luxuryQuranSwitchBtn;
            } else if (isForward && !matchCards.isEmpty()) {
                target = matchCards.get(0);
            }
        }
        // 3. Quran Switch Button ("القراء والسور" directly below Play button)
        else if (cur == luxuryQuranSwitchBtn) {
            if (isUp && luxuryQuranPlayBtn != null) {
                target = luxuryQuranPlayBtn;
            } else if (isDown && !tiles.isEmpty()) {
                target = tiles.get(0);
            } else if (isForward && !matchCards.isEmpty()) {
                target = matchCards.get(0);
            }
        }
        // 4. Center Match Cards
        else {
            int mIdx = matchCards.indexOf(cur);
            if (cur == luxuryPrayerNewsCard) {
                if (isBackward) {
                    target = !matchCards.isEmpty() ? matchCards.get(matchCards.size() - 1) : luxuryQuranPlayBtn;
                } else if (isUp && !luxuryTopBtns.isEmpty()) {
                    target = luxuryTopBtns.get(luxuryTopBtns.size() - 1);
                } else if (isDown && !tiles.isEmpty()) {
                    target = tiles.get(Math.min(tiles.size() - 1, columns() - 1));
                }
            } else if (mIdx >= 0) {
                if (isBackward) {
                    target = (mIdx == 0) ? luxuryQuranPlayBtn : matchCards.get(mIdx - 1);
                } else if (isForward) {
                    if (mIdx + 1 < matchCards.size()) {
                        target = matchCards.get(mIdx + 1);
                    } else if (luxuryPrayerNewsCard != null) {
                        target = luxuryPrayerNewsCard;
                    }
                } else if (isUp && !luxuryTopBtns.isEmpty()) {
                    target = luxuryTopBtns.get(Math.min(1, luxuryTopBtns.size() - 1));
                } else if (isDown && !tiles.isEmpty()) {
                    int cols = columns();
                    target = tiles.get(Math.min(tiles.size() - 1, Math.min(cols - 1, mIdx + 1)));
                }
            } else {
                // 5. Bottom Apps Dock Grid
                int tIdx = tiles.indexOf(cur);
                if (tIdx >= 0) {
                    int cols = columns();
                    int r = tIdx / cols;
                    int col = tIdx % cols;
                    if (isBackward && col > 0) {
                        target = tiles.get(tIdx - 1);
                    } else if (isForward && col < cols - 1 && tIdx + 1 < tiles.size()) {
                        target = tiles.get(tIdx + 1);
                    } else if (isDown && tIdx + cols < tiles.size()) {
                        target = tiles.get(tIdx + cols);
                    } else if (isUp) {
                        if (r > 0) {
                            target = tiles.get(tIdx - cols);
                        } else if (col == 0 && luxuryQuranSwitchBtn != null) {
                            target = luxuryQuranSwitchBtn;
                        } else if (col >= cols - 1 && luxuryPrayerNewsCard != null) {
                            target = luxuryPrayerNewsCard;
                        } else if (!matchCards.isEmpty()) {
                            target = matchCards.get(Math.min(matchCards.size() - 1, Math.max(0, col - 1)));
                        } else {
                            target = luxuryQuranPlayBtn;
                        }
                    }
                }
            }
        }

        if (target != null && target != cur) {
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
    void openPrayerNewsModal() {
        home.refreshNews(true);
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dpx(26), dpx(22), dpx(26), dpx(20));
        root.setBackground(TvBackdrops.createLiquidGlassDrawable(home, theme,
                theme.light ? 0xF7FFFDF8 : 0xF50E1525, theme.gold, dpx(24)));

        long now = System.currentTimeMillis();
        String city = Places.hereName(home, home.prefs);
        Weather.Now w = Weather.cached(home.prefs);
        String hijri = HijriEvents.hijriLabel(now);
        String greg = new SimpleDateFormat(L10n.t("EEEE، d MMMM yyyy"), L10n.dateLocale()).format(new Date(now));

        // Top Header: Title + City/Weather + Date
        LinearLayout header = new LinearLayout(home);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout hLeft = new LinearLayout(home);
        hLeft.setOrientation(LinearLayout.VERTICAL);
        hLeft.addView(dtext(L10n.t("🕌 مواقيت الصلاة وآخر الأخبار"), 21f, theme.gold, 700));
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
            TextView cd = dtext(L10n.t("الصلاة القادمة: ") + nextName + L10n.t("  ·  بعد ") + remain, 14.5f,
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

        // Expanded News Section
        TextView newsH = dtext(L10n.t("📰 آخر الأخبار العاجلة"), 15f, theme.gold, 700);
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
            newsList.addView(dtext(L10n.t("جاري تحديث عناوين الأخبار..."), 13f, theme.textSecondary, 500));
        }
        root.addView(newsList);

        // Action Buttons Row: Change City · Refresh · Close
        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout actions = new LinearLayout(home);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
        aLp.topMargin = dpx(16);

        TextView cityBtn = dtext(L10n.t("📍 تغيير المدينة"), 13.5f, theme.textPrimary, 700);
        cityBtn.setPadding(dpx(18), dpx(9), dpx(18), dpx(9));
        cityBtn.setFocusable(true);
        cityBtn.setClickable(true);
        cityBtn.setBackground(glassBox(theme.light ? 0x228A5B14 : 0x28FFFFFF, theme.activePrayerBorder, dpx(12)));
        cityBtn.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            openCityPicker(false);
        });
        focusGrow(cityBtn, 1.06f, dpx(12), false);

        TextView closeBtn = dtext(L10n.t("إغلاق"), 13.5f, 0xFF141008, 700);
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

        AlertDialog dialog = new AlertDialog.Builder(home).setView(root).create();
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
