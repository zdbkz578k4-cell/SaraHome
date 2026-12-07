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
    /** 4.12.0-tv (car 4.8.1): the library tool (reciters / radios / FM stations); a FrameLayout since the car player. */
    /** 4.12.0-tv: the car player's mode pills «سور | إذاعات | FM», on a bar whose gold lens slides to the mode playing. */
    final List<TextView> luxuryModePills = new ArrayList<>();
    /** Elapsed | bar | remaining, while a surah plays or waits. */
    /** The tools under the disc: favourite, library, sleep timer, save the surah. */
    final List<FrameLayout> luxuryQuranTools = new ArrayList<>();
    /** The sleep timer: playback stops at this time (0: off), or at the end of the surah playing when armed. */
    private long sleepAt;
    private boolean sleepEndOfSurah;
    private int sleepSurah;
    final List<FrameLayout> luxuryQuranStepBtns = new ArrayList<>();
    final List<ImageView> luxuryQuranStepIcons = new ArrayList<>();
    final List<Integer> luxuryQuranStepGlyphs = new ArrayList<>();
    /** In the Quran's place of the station logo: the door to the radio stations. */
    /** The radio stations' page while it is open, kept in step with the player. */
    RadioPage radioPage;
    /** ٦ The favourite star in the card's head. */
    /** ٥ Still bars under the disc; the recited part is gold, dragging moves within the surah. */
    /** The road wird: what the card suggests when nothing plays (resume, Al-Kahf on Friday, the car khatma). */
    final QuranLibrary library;
    /** The windows' buttons (news page, radio page). */
    final TvButtons buttons;
    /**
     * The same object under the name the car edition's drive screen had: NewsPage still calls
     * {@code tv.drive.dialogButton(...)}. Remove once NewsPage uses {@link #buttons}.
     */
    final TvButtons drive;
    final List<ImageView> luxuryTopIcons = new ArrayList<>();
    final List<Integer> luxuryTopGlyphIds = new ArrayList<>();
    /** 4.11.4-tv: the word under each top button (the glass tab bar). */
    final List<TextView> luxuryTopWords = new ArrayList<>();
    /** 4.6.1-car: the news as one headline in full, its source and age, two rings and the dots; the speaker in the head. */
    /** The five newest headlines shown in the card, the sources taken in turn. */
    private List<NewsFeed.Item> newsItems = new ArrayList<>();
    NewsVoice newsVoice;
    /** A small memory of the pictures of the news (sports cards, news page). */
    final android.util.LruCache<String, android.graphics.Bitmap> newsPictures = new android.util.LruCache<>(10);
    /** 4.9.0: 4.7's ۞ before «سارة هوم»; red and pulsing while a newer version is published (OK opens it). */
    TextView luxuryUpdateStar;
    private android.animation.ObjectAnimator starPulse;
    final List<View> luxuryTopBtns = new ArrayList<>();
    final List<View> luxuryMidRail = new ArrayList<>();

    // Focus tracking for the arrows and OK of a keyboard or the box's mouse remote
    final List<View> matchCards = new ArrayList<>();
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
        newsVoice = new NewsVoice(home, () -> { });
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
        // 4.13.0-tv: design B — the brand, three words and the clock; the hero and its chips; the glass dock.
        detach(matchesEmpty);
        if (stage == null) stage = new StageB(this);
        stage.layout(topBar, heroRow);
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
                || luxuryTopBtns.contains(v) || luxuryMidRail.contains(v)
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
            try { home.tvDialog.dismiss(); } catch (Exception quiet) { Quiet.log("TvHome:713", quiet); }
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
            } catch (Exception quiet) {
                Quiet.log("TvHome:995", quiet);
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
        matchesRow.removeAllViews();
        matchCards.clear();

        long now = System.currentTimeMillis();
        List<Matches.Match> cached = Matches.cached(home.prefs);
        List<Matches.Match> shown = Matches.upcoming(home.prefs, cached, now, 10);
        if (stage == null) return; // the stage takes the matches once the layout has built it
        // 4.13.0-tv: the stage's matches (design B's pages or design A's rows); the old cards are gone.
        sportsShown = false;
        stage.matches(shown);
        wireFocus();
    }

    // ---------------------------------------------------------------- «الرياضة اليوم» (4.6.1-car)

    /** The centre column shows the day's sport now (no football match today). */
    private boolean sportsShown;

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
        final View target = !tiles.isEmpty() ? tiles.get(0) : (!matchCards.isEmpty() ? matchCards.get(0) : null);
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
    }

    /** New news fetched: the card, and the centre column when it shows the day's sport. */
    void newsArrived() {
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
            try { home.tvDialog.dismiss(); } catch (Exception quiet) { Quiet.log("TvHome:1926", quiet); }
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
            try { home.tvDialog.dismiss(); } catch (Exception quiet) { Quiet.log("TvHome:2074", quiet); }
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
        } catch (Exception quiet) {
            Quiet.log("TvHome:2097", quiet);
        }
        return "";
    }

    // ================================================================ S3: Luxury 3-Column Editorial Stage (Default Layout)

    /**
     * 4.14.1-tv: only the update star is built now: it sits in design A's and B's top bar. The old three cards
     * (the Quran player, the matches column, the prayer/news card) and the top capsule were built here but never
     * shown since design B (4.13.0-tv); the invisible disc even spun while the Quran played.
     */
    private void buildLuxuryViewsIfNeeded() {
        if (luxuryUpdateStar != null) return;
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
    }

    LinearLayout luxuryPrayerPanel;
    /** 4.12.1-tv: the three cells of today's weather under the temperature (rain, wind, humidity). */
    final TextView[] luxuryWeatherValues = new TextView[3];
    final TextView[] luxuryWeatherHeads = new TextView[3];
    LinearLayout luxuryNewsPanel;

    private void styleLuxuryCards() {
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

    /** 4.7.0-car: the warm editorial theme is on (porcelain cards, obsidian anchors, the bronze hero card). */
    private boolean ed() {
        return TvBackdrops.isEditorial(theme);
    }

    private void updateLuxuryQuranCard() {
        // 4.14.1-tv: the old card is gone; what it did for the rest of the home stays.
        checkSleepEndOfSurah();
        if (radioPage != null) radioPage.refresh();
    }


    // ---------------------------------------------------------------- 4.12.0-tv: the car player's tools (4.8.4-car)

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
        // 4.14.1-tv: the old card's badge is gone; the stage shows the timer («مؤقت الإيقاف» / the minutes left).
        if (stage != null) stage.minute();
    }

    // ---- save the surah (listen without the internet)

    /** ٦ The star of the card turns and beats once. */
    void favouriteChanged() {
        // 4.14.1-tv: the old card's star is gone; the library shows the favourites itself.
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
        } catch (Exception quiet) {
            // already gone
            Quiet.log("TvHome:3513", quiet);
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
            try { home.tvDialog.dismiss(); } catch (Exception quiet) { Quiet.log("TvHome:3697", quiet); } }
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
        // 4.14.1-tv: the old card is gone; the stage (design A or B) shows the clock, the prayer and the weather.
        if (stage != null) stage.info();
    }

    void readNews(int from, int count) {
        if (newsItems.isEmpty() || newsVoice == null) return;
        ArrayList<String> lines = new ArrayList<>();
        final int end = Math.min(newsItems.size(), from + count);
        for (int i = from; i < end; i++) {
            NewsFeed.Item it = newsItems.get(i);
            lines.add(NewsSources.name(it.source) + Lang.t("، ") + NewsFeed.age(home, it.time, System.currentTimeMillis()) + ": " + it.title);
        }
        final int start = from;
        newsVoice.read(lines, new NewsVoice.Listener() {
            @Override
            public void onItem(int index) {
                newsIndex = start + index;
            }

            @Override
            public void onDone() {
                handler.removeCallbacks(newsTurn);
                handler.postDelayed(newsTurn, NEWS_TURN_MS);
            }
        });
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
        newsVoice.read(one, new NewsVoice.Listener() {
            @Override
            public void onItem(int index) {
            }

            @Override
            public void onDone() {
            }
        });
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

    /** A score figure; when a goal changed it since it was last shown, the old figure rolls to the new (٩). */
    /** 4.8.1-tv: the score's face: bold sans with tabular figures and a little tracking, readable from the sofa. */
    static void scoreFace(TextView t) {
        t.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        t.setFontFeatureSettings("tnum");
        t.setLetterSpacing(0.04f);
    }

    /** White behind a crest, or a soft grey behind one drawn mostly in white so its shape still shows. */
    int medallionFill(String teamId) {
        return home.crestIsLight(teamId) ? 0xFFD9DFE8 : 0xFAFFFFFF;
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
        } catch (Exception quiet) {
            Quiet.log("TvHome:4118", quiet);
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
        if (stage == null) { // the stage is built with the layout; until then nothing to move to
            restoreFocus();
            return;
        }
        // 4.13.0-tv: design B (or A) places the remote: the top bar, the stage, the dock.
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
            try { home.tvDialog.dismiss(); } catch (Exception quiet) { Quiet.log("TvHome:4482", quiet); }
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
