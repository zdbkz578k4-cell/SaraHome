package com.example.duohome;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * 4.13.0-tv «التصميم ب» (the owner's choice): a large hero card across the screen, three glass chips under it and
 * the glass dock. The hero shows the featured match (a page for each match, with «ذكّرني قبل المباراة»), and turns
 * into the Quran player while a surah or a station plays: the cover in the four colours, a glowing wave for the
 * progress and a light wave across the screen. The top bar is the brand, three words and a large clock.
 * <p>
 * Every size is in the units of the 960×540 mockup (docs/mockups-4.12.1/18–20): {@link TvHome#px} with the scale
 * TvHome sets for this design (one unit is 1/960 of the screen's width).
 */
final class StageB {
    /** Design B is the TV home (4.13.0-tv). */
    static final boolean ON = true;

    // Google's four colours, the player's light.
    static final int G_BLUE = 0xFF4285F4;
    static final int G_RED = 0xFFEA4335;
    static final int G_YELLOW = 0xFFFBBC05;
    static final int G_GREEN = 0xFF34A853;
    static final int INK = 0xFF0C0F17;
    private static final int GOLD = 0xFFE8C47A;
    /** The brand's gold on a light wallpaper (the light gold would wash out). */
    private static final int GOLD_DARK = 0xFF8A5B14;

    /** The hero's height and the chips' (units); the chips sit 8 under the hero. */
    static final float HERO_H = 248f;
    static final float CHIPS_H = 64f;
    static final float STAGE_H = HERO_H + 8f + CHIPS_H;
    /** The coloured backdrop of the hero, from the top of the screen (units). */
    private static final float BACKDROP_H = 330f;
    private static final long PAGE_MS = 10000L;
    /** The verses of each surah (6236 in all). */
    static final int[] AYAHS = {
            7, 286, 200, 176, 120, 165, 206, 75, 129, 109, 123, 111, 43, 52, 99, 128, 111, 110, 98, 135,
            112, 78, 118, 64, 77, 227, 93, 88, 69, 60, 34, 30, 73, 54, 45, 83, 182, 88, 75, 85,
            54, 53, 89, 59, 37, 35, 38, 29, 18, 45, 60, 49, 62, 55, 78, 96, 29, 22, 24, 13,
            14, 11, 11, 18, 12, 12, 30, 52, 52, 44, 28, 28, 20, 56, 40, 31, 50, 40, 46, 42,
            29, 19, 36, 25, 22, 17, 19, 26, 30, 20, 15, 21, 11, 8, 8, 19, 5, 8, 8, 11,
            11, 8, 3, 9, 5, 4, 7, 3, 6, 3, 5, 4, 5, 6
    };

    private final TvHome tv;
    private final HomeActivity home;

    final LinearLayout root;
    private final FrameLayout hero;
    private final FrameLayout matchFace;
    private final FrameLayout playerFace;
    private final View backdrop;
    private final FlowWave flow;
    private final LinearLayout chips;

    // top bar
    TextView brand;
    TextView clock;
    /** 4.15.0-tv: the free memory beside the clock; OK cleans (the owner's remote has no MENU key). */
    TextView memBadge;
    private boolean badgeLight;
    final List<TextView> navPills = new ArrayList<>();
    /** 4.14.2-tv: the top bar's buttons on one piece of Liquid Glass, with the lens under the remote. */
    LiquidTabBar navBar;

    // match face
    private final LinearLayout crests;
    private final ImageView homeCrest;
    private final ImageView awayCrest;
    private final FrameLayout homeCrestBox;
    private final FrameLayout awayCrestBox;
    private final TextView matchLeague;
    private final TextView matchTitle;
    private final TextView matchSub;
    private final TextView remindBtn;
    private final TextView detailsBtn;
    private final TextView allBtn;
    private final LinearLayout pageDots;
    private List<Matches.Match> matches = new ArrayList<>();
    private int page;

    // player face
    private final ImageView art;
    private final TextView nowPill;
    final EqBars eq;
    final TextView playerTitle;
    final TextView playerSub;
    final WaveBar wave;
    private final TextView elapsed;
    private final TextView remain;
    private final LinearLayout timesRow;
    final FrameLayout nextBtn;
    final FrameLayout playBtn;
    final FrameLayout prevBtn;
    private final ImageView playIcon;
    private final TextView repeatBtn;
    final TextView libraryBtn;
    private final TextView sleepBtn;

    // chips
    private final FrameLayout[] chipViews = new FrameLayout[3];
    private final ImageView[] chipIcons = new ImageView[3];
    private final TextView[] chipTitles = new TextView[3];
    private final TextView[] chipSubs = new TextView[3];
    private final Runnable[] chipActions = new Runnable[3];

    private boolean playerShown;
    private boolean running;
    /** How light the wallpaper is under each part (measured; see {@link WallTone}). */
    private WallTone tone;
    private LinearLayout pillRow;
    private final AyahClock ayahs = new AyahClock();
    /** Matches already announced by the in-app banner (their reminder). */
    private final java.util.HashSet<String> announced = new java.util.HashSet<>();

    private final Runnable pageTurn = new Runnable() {
        @Override public void run() {
            View f = tv.view.findFocus();
            boolean inHero = f != null && isAncestor(matchFace, f);
            if (!playerShown && !inHero && matches.size() > 1) {
                page = (page + 1) % matches.size();
                showMatch(true);
            }
            tv.view.postDelayed(this, PAGE_MS);
        }
    };
    /** While a surah plays: the clock under the wave and the ayah, twice a second. */
    private final Runnable playTick = new Runnable() {
        @Override public void run() {
            updateProgress();
            if (running && tv.quran.state() == QuranTvPlayer.STATE_PLAYING) tv.view.postDelayed(this, 500L);
        }
    };

    StageB(TvHome tv) {
        Icon.init(tv.home);
        this.tv = tv;
        this.home = tv.home;

        root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        hero = new FrameLayout(home);
        hero.setClipChildren(false);
        hero.setClipToPadding(false);
        root.addView(hero, new LinearLayout.LayoutParams(-1, u(HERO_H)));

        // ---- the coloured backdrop and the light wave, full width from the top of the screen (behind everything)
        backdrop = new View(home);
        flow = new FlowWave();

        // ---- match face
        matchFace = new FrameLayout(home);
        matchFace.setClipChildren(false);
        hero.addView(matchFace, new FrameLayout.LayoutParams(-1, -1));

        crests = new LinearLayout(home);
        crests.setOrientation(LinearLayout.HORIZONTAL);
        crests.setGravity(Gravity.CENTER_VERTICAL);
        homeCrestBox = crestBox();
        homeCrest = (ImageView) homeCrestBox.getChildAt(0);
        awayCrestBox = crestBox();
        awayCrest = (ImageView) awayCrestBox.getChildAt(0);
        crests.addView(homeCrestBox, new LinearLayout.LayoutParams(u(92), u(92)));
        TextView times = tv.text("×", 26f, 0xE6FFFFFF, 700);
        LinearLayout.LayoutParams xLp = new LinearLayout.LayoutParams(-2, -2);
        xLp.setMargins(u(26), 0, u(26), 0);
        crests.addView(times, xLp);
        crests.addView(awayCrestBox, new LinearLayout.LayoutParams(u(92), u(92)));
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        cLp.topMargin = u(33);
        cLp.setMarginEnd(u(42));
        matchFace.addView(crests, cLp);

        LinearLayout info = new LinearLayout(home);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setClipChildren(false);
        info.setClipToPadding(false);
        matchLeague = tv.text("", 13f, GOLD, 700);
        info.addView(matchLeague, new LinearLayout.LayoutParams(-1, -2));
        matchTitle = tv.text("", 36f, Color.WHITE, 700);
        matchTitle.setSingleLine(true);
        matchTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, -2);
        tLp.topMargin = u(4);
        tLp.bottomMargin = u(4);
        info.addView(matchTitle, tLp);
        matchSub = tv.text("", 15f, 0xCCF3EFE6, 400);
        matchSub.setSingleLine(true);
        info.addView(matchSub, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout btns = new LinearLayout(home);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setClipChildren(false);
        btns.setClipToPadding(false);
        remindBtn = heroButton(Lang.t("ذكّرني قبل المباراة"), v -> toggleReminder());
        detailsBtn = heroButton(Lang.t("تفاصيل المباراة"), v -> {
            Matches.Match m = currentMatch();
            if (m != null) home.openMatch(m);
        });
        allBtn = heroButton(Lang.t("كل المباريات"), v -> openAllMatches());
        for (TextView b : new TextView[]{remindBtn, detailsBtn, allBtn}) {
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
            bLp.setMarginEnd(u(10));
            btns.addView(b, bLp);
        }
        LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(-2, -2);
        bsLp.topMargin = u(16);
        info.addView(btns, bsLp);
        FrameLayout.LayoutParams iLp = new FrameLayout.LayoutParams(u(560), -2, Gravity.TOP | Gravity.START);
        iLp.topMargin = u(34);
        matchFace.addView(info, iLp);

        pageDots = new LinearLayout(home);
        pageDots.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(-2, u(5), Gravity.TOP | Gravity.START);
        dLp.topMargin = u(234);
        matchFace.addView(pageDots, dLp);

        // ---- player face
        playerFace = new FrameLayout(home);
        playerFace.setClipChildren(false);
        playerFace.setVisibility(View.GONE);
        hero.addView(playerFace, new FrameLayout.LayoutParams(-1, -1));

        art = new ImageView(home);
        art.setScaleType(ImageView.ScaleType.FIT_XY);
        art.setElevation(u(14));
        FrameLayout.LayoutParams aLp = new FrameLayout.LayoutParams(u(190), u(190), Gravity.TOP | Gravity.END);
        aLp.topMargin = u(14);
        aLp.setMarginEnd(u(32));
        playerFace.addView(art, aLp);

        LinearLayout pinfo = new LinearLayout(home);
        pinfo.setOrientation(LinearLayout.VERTICAL);
        pinfo.setClipChildren(false);
        pinfo.setClipToPadding(false);
        pillRow = new LinearLayout(home);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER_VERTICAL);
        pillRow.setPadding(u(11), u(4), u(11), u(4));
        pillRow.setBackground(round(0x14FFFFFF, 0x2EFFFFFF, u(10)));
        eq = new EqBars();
        pillRow.addView(eq, new LinearLayout.LayoutParams(u(18), u(11)));
        nowPill = tv.text("", 12.5f, 0xFFEEF1F7, 700);
        LinearLayout.LayoutParams npLp = new LinearLayout.LayoutParams(-2, -2);
        npLp.setMarginStart(u(7));
        pillRow.addView(nowPill, npLp);
        pinfo.addView(pillRow, new LinearLayout.LayoutParams(-2, -2));
        playerTitle = tv.text("", 32f, Color.WHITE, 700);
        playerTitle.setSingleLine(true);
        playerTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(-1, -2);
        ptLp.topMargin = u(6);
        pinfo.addView(playerTitle, ptLp);
        playerSub = tv.text("", 15f, 0xC7EEF1F7, 400);
        playerSub.setSingleLine(true);
        playerSub.setEllipsize(TextUtils.TruncateAt.END);
        pinfo.addView(playerSub, new LinearLayout.LayoutParams(-1, -2));
        wave = new WaveBar();
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, u(26));
        wLp.topMargin = u(8);
        pinfo.addView(wave, wLp);
        timesRow = new LinearLayout(home);
        timesRow.setOrientation(LinearLayout.HORIZONTAL);
        elapsed = tv.text("", 12.5f, 0xBFEEF1F7, 400);
        remain = tv.text("", 12.5f, 0xBFEEF1F7, 400);
        timesRow.addView(elapsed, new LinearLayout.LayoutParams(0, -2, 1f));
        remain.setGravity(Gravity.END);
        timesRow.addView(remain, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-1, -2);
        trLp.topMargin = u(2);
        pinfo.addView(timesRow, trLp);

        LinearLayout ctl = new LinearLayout(home);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.setClipChildren(false);
        ctl.setClipToPadding(false);
        // Media controls keep their direction in Arabic too (Material): previous on the left, next on the right.
        nextBtn = roundButton(Icon.NEXT, Lang.t("التالي"), v -> tv.quran.skip(true));
        playIcon = new ImageView(home);
        playBtn = playButton();
        prevBtn = roundButton(Icon.PREV, Lang.t("السابق"), v -> tv.quran.skip(false));
        ctl.addView(nextBtn, new LinearLayout.LayoutParams(u(44), u(44)));
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(u(86), u(52));
        ppLp.setMargins(u(10), 0, u(10), 0);
        ctl.addView(playBtn, ppLp);
        ctl.addView(prevBtn, new LinearLayout.LayoutParams(u(44), u(44)));
        repeatBtn = toolPill(Icon.REPEAT, Lang.t("تكرار السورة"), v -> {
            tv.quran.setRepeatSurah(!tv.quran.repeatSurah());
            Toast.makeText(home, tv.quran.repeatSurah() ? Lang.t("تتكرر السورة حتى تغيّرها") : Lang.t("أُلغي تكرار السورة"),
                    Toast.LENGTH_SHORT).show();
        });
        libraryBtn = toolPill(Icon.LIST, Lang.t("السور والقرّاء"), v -> tv.library.open(
                tv.quran.mode() == QuranTvPlayer.MODE_SURAH ? QuranLibrary.TAB_SURAHS
                        : tv.quran.mode() == QuranTvPlayer.MODE_FM ? QuranLibrary.TAB_FM : QuranLibrary.TAB_QURAN));
        sleepBtn = toolPill(Icon.POWER, Lang.t("مؤقت الإيقاف"), v -> tv.openSleepTimer());
        for (TextView t : new TextView[]{repeatBtn, libraryBtn, sleepBtn}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, u(38));
            lp.setMarginStart(u(10));
            ctl.addView(t, lp);
        }
        LinearLayout.LayoutParams ctlLp = new LinearLayout.LayoutParams(-2, -2);
        ctlLp.topMargin = u(6);
        pinfo.addView(ctl, ctlLp);
        FrameLayout.LayoutParams piLp = new FrameLayout.LayoutParams(u(600), -2, Gravity.TOP | Gravity.START);
        piLp.topMargin = u(4);
        playerFace.addView(pinfo, piLp);

        // ---- chips
        chips = new LinearLayout(home);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setClipChildren(false);
        chips.setClipToPadding(false);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            FrameLayout chip = new FrameLayout(home);
            chip.setId(View.generateViewId());
            chip.setFocusable(true);
            chip.setClickable(true);
            chip.setLongClickable(i == 2);
            LinearLayout in = new LinearLayout(home);
            in.setOrientation(LinearLayout.HORIZONTAL);
            in.setGravity(Gravity.CENTER_VERTICAL);
            in.setPadding(u(14), 0, u(14), 0);
            ImageView icon = new ImageView(home);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            in.addView(icon, new LinearLayout.LayoutParams(u(24), u(24)));
            LinearLayout words = new LinearLayout(home);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView title = tv.text("", 14f, Color.WHITE, 700);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            TextView sub = tv.text("", 11.5f, 0xA6FFFFFF, 400);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(title, new LinearLayout.LayoutParams(-1, -2));
            words.addView(sub, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams wdLp = new LinearLayout.LayoutParams(0, -2, 1f);
            wdLp.setMarginStart(u(10));
            in.addView(words, wdLp);
            chip.addView(in, new FrameLayout.LayoutParams(-1, -1));
            chip.setBackground(new ChipGlass(false, false, 0f));
            chip.setOnFocusChangeListener((v, f) -> {
                boolean show = f && !v.isInTouchMode();
                Soft.background(v, new ChipGlass(show, chipsLight(), tone == null ? 0f : WallTone.veil(tone.chips)), show);
                grow(v, show ? 1.035f : 1f);
            });
            chip.setOnClickListener(v -> {
                if (chipActions[k] != null) chipActions[k].run();
            });
            chipViews[i] = chip;
            chipIcons[i] = icon;
            chipTitles[i] = title;
            chipSubs[i] = sub;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i > 0) lp.setMarginStart(u(12));
            chips.addView(chip, lp);
        }
        // The radio chip's long press (or MENU) opens the library.
        chipViews[2].setOnLongClickListener(v -> {
            tv.library.open(tv.quran.mode() == QuranTvPlayer.MODE_FM ? QuranLibrary.TAB_FM : QuranLibrary.TAB_QURAN);
            return true;
        });
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(-1, u(CHIPS_H));
        chLp.topMargin = u(8);
        root.addView(chips, chLp);
        a = StageA.chosen(home.prefs) ? new StageA(this, tv) : null;
    }

    /** 4.14.0-tv: design A's arrangement of these same parts, when chosen in Settings; null in design B. */
    final StageA a;

    List<Matches.Match> matchList() {
        return matches;
    }

    WallTone tone() {
        return tone;
    }

    void stylePlayIconPublic() {
        stylePlayIcon();
    }

    // ---------------------------------------------------------------- placing

    /** Puts the top bar's brand, words and clock, the stage in TvHome's hero row, and the backdrop behind them. */
    void layout(LinearLayout topBar, LinearLayout heroRow) {
        topBar.removeAllViews();
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TvHome.detach(tv.luxuryUpdateStar);
        if (tv.luxuryUpdateStar != null) {
            LinearLayout.LayoutParams starLp = new LinearLayout.LayoutParams(-2, -2);
            starLp.setMarginEnd(u(8));
            topBar.addView(tv.luxuryUpdateStar, starLp);
        }
        if (brand == null) {
            brand = tv.text(Lang.t("سارة هوم"), 17f, GOLD, 700);
            clock = tv.text("", 30f, Color.WHITE, 700);
            clock.setSingleLine(true);
            // 4.14.2-tv: without the font's extra padding the time fits the 40-unit bar; with it the tail of «ص»
            // was cut at the bottom and read as a stray comma (the emulator's shot of 4.14.1).
            clock.setIncludeFontPadding(false);
            memBadge = tv.text("", 12f, Color.WHITE, 700);
            memBadge.setId(View.generateViewId());
            memBadge.setSingleLine(true);
            memBadge.setGravity(Gravity.CENTER);
            memBadge.setIncludeFontPadding(false);
            memBadge.setPadding(u(11), u(6), u(11), u(6));
            memBadge.setFocusable(true);
            memBadge.setClickable(true);
            memBadge.setOnFocusChangeListener((v, f) -> styleMemBadge(badgeLight));
            memBadge.setOnClickListener(v -> {
                memBadge.setText(Lang.t("🧹 جارٍ التنظيف…"));
                tv.cleanMemory(null, this::refreshMemBadge);
            });
            // 4.13.1-tv: «التطبيقات» left the top bar: it opened the same list as the dock's «كل التطبيقات» tile.
            String[] words = {Lang.t("المصادر"), Lang.t("الإعدادات")};
            for (int i = 0; i < words.length; i++) {
                final int k = i;
                TextView pill = tv.text(words[i], 12.5f, Color.WHITE, 700);
                pill.setId(View.generateViewId());
                pill.setGravity(Gravity.CENTER);
                pill.setPadding(u(12), u(6), u(12), u(6));
                pill.setFocusable(true);
                pill.setClickable(true);
                pill.setOnFocusChangeListener((v, f) -> {
                    if (navBar != null && v.getParent() == navBar) navBar.onTabFocus(v, f);
                    styleNav((TextView) v, f && !v.isInTouchMode());
                });
                pill.setOnClickListener(v -> {
                    if (k == 0) tv.openSourcesDialog();
                    else home.startActivity(new android.content.Intent(home, SettingsActivity.class));
                });
                navPills.add(pill);
            }
        }
        if (a != null) {
            tone = WallTone.of(home, tv.theme);
            a.layout(topBar, heroRow);
            return;
        }
        TvHome.detach(brand);
        topBar.addView(brand, new LinearLayout.LayoutParams(-2, -2));
        topBar.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.setClipChildren(false);
        topBar.addView(navBar(12, 5, 4), new LinearLayout.LayoutParams(-2, -2));
        topBar.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        TvHome.detach(memBadge);
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(-2, -2);
        mbLp.setMarginEnd(u(12));
        topBar.addView(memBadge, mbLp);
        TvHome.detach(clock);
        topBar.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams tbLp = (LinearLayout.LayoutParams) topBar.getLayoutParams();
        if (tbLp != null) {
            tbLp.height = u(40);
            topBar.setLayoutParams(tbLp);
        }

        heroRow.removeAllViews();
        heroRow.setGravity(Gravity.TOP);
        TvHome.detach(root);
        heroRow.addView(root, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams hLp = (LinearLayout.LayoutParams) heroRow.getLayoutParams();
        if (hLp != null) {
            hLp.height = u(STAGE_H);
            hLp.topMargin = 0;
            heroRow.setLayoutParams(hLp);
        }

        TvHome.detach(backdrop);
        TvHome.detach(flow);
        tv.view.addView(backdrop, 0, new FrameLayout.LayoutParams(-1, u(BACKDROP_H), Gravity.TOP));
        tv.view.addView(flow, 1, new FrameLayout.LayoutParams(-1, u(350f), Gravity.TOP));
        tone = WallTone.of(home, tv.theme);
        applyTone();
        info();
        player();
    }

    /** The remote's places in the stage and the top bar (TvHome's D-pad router keeps to these and the dock). */
    boolean owns(View v) {
        if (a != null) return a.owns(v);
        if (v == null) return false;
        if (navPills.contains(v) || v == memBadge) return true;
        for (View c : chipViews) if (c == v) return true;
        return v == remindBtn || v == detailsBtn || v == allBtn || v == nextBtn || v == playBtn || v == prevBtn
                || v == repeatBtn || v == libraryBtn || v == sleepBtn;
    }

    View firstHeroControl() {
        if (a != null) return a.firstHeroControl();
        return playerShown ? playBtn : firstUsable(remindBtn, detailsBtn, allBtn);
    }

    // ---------------------------------------------------------------- the remote

    /**
     * Where an arrow goes from {@code cur}: rows top to bottom (the top bar, the hero's buttons, the chips, the dock),
     * left and right to the nearest on that side, up and down to the nearest across. Past the hero's last button the
     * arrow turns the match page. Null: nothing there (TvHome bounces).
     */
    View dpad(View cur, int code, List<View> tiles) {
        if (a != null) return a.dpad(cur, code, tiles);
        List<List<View>> rows = new ArrayList<>();
        rows.add(usable(new ArrayList<View>(navPills), tv.luxuryUpdateStar, memBadge));
        rows.add(playerShown
                ? usable(list(nextBtn, playBtn, prevBtn, repeatBtn, libraryBtn, sleepBtn))
                : usable(list(remindBtn, detailsBtn, allBtn)));
        rows.add(usable(list(chipViews[0], chipViews[1], chipViews[2])));
        rows.add(usable(new ArrayList<View>(tiles)));
        int r = -1;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).contains(cur)) r = i;
        if (r < 0) return null;
        boolean left = code == KeyEvent.KEYCODE_DPAD_LEFT;
        boolean right = code == KeyEvent.KEYCODE_DPAD_RIGHT;
        float cx = centerX(cur);
        if (left || right) {
            View best = null;
            float bestD = Float.MAX_VALUE;
            for (View v : rows.get(r)) {
                float d = centerX(v) - cx;
                if ((left && d < -1) || (right && d > 1)) {
                    if (Math.abs(d) < bestD) {
                        bestD = Math.abs(d);
                        best = v;
                    }
                }
            }
            if (best == null && r == 1 && !playerShown && matches.size() > 1) {
                // Past the last button: the next match to the reading direction's end, the previous back.
                boolean rtl = tv.view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                int step = (left == rtl) ? 1 : -1;
                int to = page + step;
                if (to >= 0 && to < matches.size()) {
                    page = to;
                    showMatch(true);
                    return cur;
                }
            }
            return best;
        }
        int dir = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 0;
        if (dir == 0) return null;
        for (int t = r + dir; t >= 0 && t < rows.size(); t += dir) {
            if (rows.get(t).isEmpty()) continue;
            View best = null;
            float bestD = Float.MAX_VALUE;
            for (View v : rows.get(t)) {
                float d = Math.abs(centerX(v) - cx);
                if (d < bestD) {
                    bestD = d;
                    best = v;
                }
            }
            if (t == 1 && dir > 0 && playerShown) return playBtn;
            return best;
        }
        return null;
    }

    private static List<View> list(View... views) {
        List<View> out = new ArrayList<>();
        for (View v : views) out.add(v);
        return out;
    }

    private static List<View> usable(List<View> views, View... more) {
        List<View> out = new ArrayList<>();
        for (View v : views) if (usable(v)) out.add(v);
        for (View v : more) if (usable(v)) out.add(v);
        return out;
    }

    private static boolean usable(View v) {
        return v != null && v.isShown() && v.isFocusable() && v.isEnabled() && v.getAlpha() > 0.5f;
    }

    private static View firstUsable(View... views) {
        for (View v : views) if (usable(v)) return v;
        return null;
    }

    private static float centerX(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return at[0] + v.getWidth() / 2f;
    }

    private static boolean isAncestor(View parent, View child) {
        for (Object p = child; p instanceof View; p = ((View) p).getParent()) {
            if (p == parent) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- data

    /** The matches of the hero (today's and the next ones, live first), from TvHome.refreshMatches. */
    void matches(List<Matches.Match> shown) {
        String keep = currentMatch() == null ? null : currentMatch().id;
        matches = new ArrayList<>(shown);
        page = 0;
        for (int i = 0; i < matches.size(); i++) if (matches.get(i).id.equals(keep)) page = i;
        showMatch(false);
        chooseFace();
        info();
        if (a != null) a.matches();
    }

    private Matches.Match currentMatch() {
        return matches.isEmpty() ? null : matches.get(Math.max(0, Math.min(matches.size() - 1, page)));
    }

    private void showMatch(boolean animate) {
        final Matches.Match m = currentMatch();
        if (m == null) return;
        Runnable fill = () -> fillMatch(m);
        if (animate && !SaraTvMotion.reduceMotion(home)) {
            matchFace.animate().cancel();
            matchFace.animate().alpha(0f).setDuration(140L).withEndAction(() -> {
                fill.run();
                matchFace.animate().alpha(1f).setDuration(220L).start();
            }).start();
        } else {
            fill.run();
        }
        styleDots();
    }

    private void fillMatch(Matches.Match m) {
        long now = System.currentTimeMillis();
        String homeName = Matches.arabic(m.home);
        String awayName = Matches.arabic(m.away);
        int homeCol = tv.teamColor(m.homeId, m.home);
        int awayCol = TvHome.resolveAwayColor(homeCol, tv.teamColor(m.awayId, m.away));
        homeCrest.setImageDrawable(home.crestFor(m.homeId, homeName, u(64), homeCol));
        awayCrest.setImageDrawable(home.crestFor(m.awayId, awayName, u(64), awayCol));
        ((GradientDrawable) homeCrestBox.getBackground()).setColor(tv.medallionFill(m.homeId));
        ((GradientDrawable) awayCrestBox.getBackground()).setColor(tv.medallionFill(m.awayId));
        String league = Matches.leagueShort(m.league);
        if (m.live) {
            String live = Lang.t("● مباشر");
            android.text.SpannableString sp = new android.text.SpannableString(live + " · " + league);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF4D5E), 0, live.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            matchLeague.setText(sp);
        } else {
            matchLeague.setText(league + " · " + home.matchDay(m.time, now));
        }
        matchTitle.setText(homeName + " × " + awayName);
        String channel = Matches.channel(m.league);
        StringBuilder sub = new StringBuilder();
        if (m.live || m.hasScore()) {
            sub.append(home.localDigits(m.homeScore)).append(" - ").append(home.localDigits(m.awayScore));
            sub.append(" · ").append(m.live ? home.matchClock(m.clock) : Lang.t("انتهت"));
        } else {
            sub.append(home.localDigits(ArabicText.timeFormat(home).format(new Date(m.time))));
            if (!channel.isEmpty()) sub.append(" · ").append(channel);
            if (m.time > now) sub.append(" · ").append(home.localDigits(Prayers.countdown(home, m.time - now)));
        }
        matchSub.setText(sub);
        boolean pre = !m.live && !m.finished() && m.time > now;
        remindBtn.setVisibility(pre ? View.VISIBLE : View.GONE);
        styleRemind();
        if (!playerShown) {
            // On a light wallpaper the dark stays down to the buttons before it fades (white words stay on dark).
            backdrop.setBackground(new MatchBackdrop(homeCol, awayCol, isRtl(), tone != null && tone.heroLight() ? 0.80f : 0.55f));
            flow.setVisibility(View.GONE);
        }
    }

    private void styleRemind() {
        Matches.Match m = currentMatch();
        boolean on = m != null && Matches.reminded(home.prefs, m.id);
        remindBtn.setText(on ? Lang.t("سيذكّرك قبل ") + home.localDigits(Matches.alertMinutes(home.prefs)) + Lang.t(" د")
                : Lang.t("ذكّرني قبل المباراة"));
        Drawable bell = new Icon(on ? Icon.CHECK : Icon.BELL, remindBtn.isFocused() ? INK : Color.WHITE, u(16));
        remindBtn.setCompoundDrawablesRelative(bell, null, null, null);
        remindBtn.setCompoundDrawablePadding(u(7));
    }

    private void toggleReminder() {
        Matches.Match m = currentMatch();
        if (m == null) return;
        boolean on = Matches.toggleReminder(home.prefs, m);
        try {
            ReminderReceiver.scheduleMatch(home);
        } catch (Exception quiet) {
            Quiet.log("StageB:707", quiet);
        }
        styleRemind();
        Toast.makeText(home, on ? Lang.t("سيذكّرك قبل المباراة بـ ") + home.localDigits(Matches.alertMinutes(home.prefs)) + Lang.t(" دقيقة")
                : Lang.t("أُلغي التذكير"), Toast.LENGTH_SHORT).show();
    }

    void openAllMatches() {
        if (matches.isEmpty()) return;
        final List<Matches.Match> all = new ArrayList<>(matches);
        String[] items = new String[all.size()];
        long now = System.currentTimeMillis();
        for (int i = 0; i < all.size(); i++) {
            Matches.Match m = all.get(i);
            String when = m.live ? Lang.t("مباشر") : home.matchDay(m.time, now) + " "
                    + home.localDigits(ArabicText.timeFormat(home).format(new Date(m.time)));
            items[i] = Matches.arabic(m.home) + " × " + Matches.arabic(m.away) + "  ·  " + when;
        }
        tv.showTvListDialog(Lang.t("كل المباريات"), items, page, home.getString(R.string.cancel), null, which -> {
            page = which;
            showMatch(false);
            home.openMatch(all.get(which));
        });
    }

    private void styleDots() {
        pageDots.removeAllViews();
        if (matches.size() < 2) return;
        for (int i = 0; i < matches.size() && i < 8; i++) {
            View d = new View(home);
            d.setBackground(round(i == page ? Color.WHITE : 0x4DFFFFFF, Color.TRANSPARENT, u(3)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(u(22), u(5));
            if (i > 0) lp.setMarginStart(u(6));
            pageDots.addView(d, lp);
        }
    }

    /** The clock, the next prayer and the weather (each minute, and when the weather or the place changes). */
    void info() {
        if (clock == null) return;
        long now = System.currentTimeMillis();
        clock.setText(home.localDigits(ArabicText.timeFormat(home).format(new Date(now))));
        refreshMemBadge();
        if (a != null) {
            a.info();
            announceReminders(now);
            return;
        }
        boolean cl = chipsLight();
        int chipInk = ink(cl);
        int chipGold = cl ? GOLD_DARK : GOLD;
        // chip 1: the next prayer
        long[] next = Prayers.next(home.prefs, now);
        int idx = (int) Math.max(0, Math.min(Prayers.NAMES.length - 1, next[0]));
        chipIcons[0].setImageDrawable(new Icon(Icon.MOSQUE, chipGold, u(24)));
        chipTitles[0].setText(home.getString(Prayers.NAMES[idx]) + " " + home.localDigits(Prayers.timeText(home, home.prefs, next[1])));
        boolean pausesQuran = playerShown && SaraAdhan.enabled(home.prefs) && home.prefs.getBoolean(SaraAdhan.PREF_PAUSE_AUDIO, true);
        chipSubs[0].setText(home.localDigits(Prayers.countdown(home, next[1] - now))
                + (pausesQuran ? Lang.t(" · يتوقف القرآن عند الأذان") : Lang.t(" · المواقيت كاملة")));
        chipActions[0] = tv::openPrayerNewsModal;
        // chip 2: the weather
        Weather.Now w = Weather.cached(home.prefs);
        String city = Places.hereName(home, home.prefs);
        if (w != null) {
            chipIcons[1].setImageDrawable(new Weather.Icon(Weather.iconType(w.code, w.day), chipInk, u(24)));
            chipTitles[1].setText(city + " " + home.localDigits((int) Math.round(w.temp)) + "°");
            StringBuilder sb = new StringBuilder();
            if (w.rainToday >= 0) sb.append(Lang.t("مطر ")).append(home.localDigits(w.rainToday)).append("٪");
            if (w.wind >= 0) sb.append(sb.length() > 0 ? " · " : "").append(Lang.t("رياح ")).append(home.localDigits((int) Math.round(w.wind)));
            if (w.humidity >= 0) sb.append(sb.length() > 0 ? " · " : "").append(Lang.t("رطوبة ")).append(home.localDigits(w.humidity)).append("٪");
            chipSubs[1].setText(sb.length() > 0 ? sb.toString() : Weather.skyText(w.code));
        } else {
            chipIcons[1].setImageDrawable(new Icon(Icon.PIN, chipInk, u(24)));
            chipTitles[1].setText(city);
            chipSubs[1].setText(Lang.t("جارٍ تحديث الطقس…"));
        }
        chipActions[1] = tv::openPrayerNewsModal;
        // chip 3: the radio when the hero shows a match; the match when the hero is the player
        Matches.Match m = currentMatch();
        if (playerShown && m != null) {
            chipIcons[2].setImageDrawable(new Icon(Icon.BALL, chipInk, u(24)));
            String t = m.live ? home.localDigits(m.homeScore) + " - " + home.localDigits(m.awayScore)
                    : home.localDigits(ArabicText.timeFormat(home).format(new Date(m.time)));
            chipTitles[2].setText(Matches.arabic(m.home) + " × " + Matches.arabic(m.away) + " " + t);
            chipSubs[2].setText((m.live ? home.matchClock(m.clock) : home.localDigits(Prayers.countdown(home, Math.max(60000L, m.time - now))))
                    + Lang.t(" · تفاصيل المباراة"));
            chipActions[2] = () -> home.openMatch(m);
        } else if (playerShown) {
            chipIcons[2].setImageDrawable(new Icon(Icon.APPS, chipInk, u(24)));
            chipTitles[2].setText(Lang.t("التطبيقات الأخيرة"));
            chipSubs[2].setText(Lang.t("ارجع إلى ما كنت تشاهده"));
            chipActions[2] = tv::openRecentAppsDialog;
        } else {
            chipIcons[2].setImageDrawable(new Icon(Icon.RADIO, chipGold, u(24)));
            chipTitles[2].setText(tv.quran.currentTitle());
            chipSubs[2].setText((tv.quran.mode() == QuranTvPlayer.MODE_SURAH ? tv.quran.currentReciter().name : Lang.t("مباشر"))
                    + Lang.t(" · السور والإذاعات"));
            chipActions[2] = () -> {
                if (tv.quran.isPaused()) tv.quran.resume(); else tv.quran.playCurrent();
            };
        }
        for (int i = 0; i < 3; i++) {
            chipViews[i].setContentDescription(chipTitles[i].getText() + "، " + chipSubs[i].getText());
        }
        announceReminders(now);
    }

    /** The in-app banner for a match the owner asked about, once, when its reminder time comes. */
    private void announceReminders(long now) {
        if (matches.isEmpty()) return;
        long ahead = Matches.alertMinutes(home.prefs) * 60000L;
        for (Matches.Match m : matches) {
            if (m.time > now && m.time - now <= ahead && Matches.reminded(home.prefs, m.id) && announced.add(m.id)) {
                tv.showBanner("🔔  " + Matches.arabic(m.home) + " × " + Matches.arabic(m.away) + "  ·  "
                        + home.localDigits(Prayers.countdown(home, m.time - now)));
            }
        }
    }

    // ---------------------------------------------------------------- the player

    /** The Quran player changed (TvHome's listener). */
    void player() {
        playerB();
        if (a != null) a.player();
    }

    private void playerB() {
        chooseFace();
        if (!playerShown) {
            stopMotion();
            info();
            return;
        }
        QuranTvPlayer q = tv.quran;
        int state = q.state();
        boolean surah = q.mode() == QuranTvPlayer.MODE_SURAH;
        boolean playing = state == QuranTvPlayer.STATE_PLAYING;
        nowPill.setText(state == QuranTvPlayer.STATE_BUFFERING ? Lang.t("جارٍ التحميل…")
                : playing ? (surah ? Lang.t("يعمل الآن · القرآن الكريم") : Lang.t("يعمل الآن · بث مباشر"))
                : Lang.t("متوقف مؤقتًا · القرآن الكريم"));
        eq.setRunning(playing);
        playerTitle.setText(q.currentTitle());
        art.setImageDrawable(surah ? new CoverArt(QuranTvPlayer.SURAHS[Math.max(0, Math.min(113, q.surahNumber() - 1))],
                Lang.t("سورة ") + home.localDigits(q.surahNumber()) + " · "
                + home.localDigits(AYAHS[Math.max(0, Math.min(113, q.surahNumber() - 1))]) + Lang.t(" آية"))
                : new RadioArt(stationShortName(q.currentTitle()), playing));
        stylePlayIcon();
        playBtn.setContentDescription(playing ? Lang.t("إيقاف مؤقت") : Lang.t("تشغيل"));
        repeatBtn.setVisibility(surah ? View.VISIBLE : View.GONE);
        styleTool(repeatBtn, repeatBtn.isFocused() && !repeatBtn.isInTouchMode(), surah && q.repeatSurah());
        libraryBtn.setText(surah ? Lang.t("السور والقرّاء") : Lang.t("القرآن والإذاعات"));
        styleSleep();
        wave.setLive(!surah);
        timesRow.setVisibility(View.VISIBLE);
        if (surah) ayahs.want(q.currentReciter().timingRead, q.surahNumber());
        updateProgress();
        if (playing && running) {
            startMotion();
            tv.view.removeCallbacks(playTick);
            tv.view.postDelayed(playTick, 500L);
        } else {
            stopMotion();
        }
        info();
    }

    private void updateProgress() {
        QuranTvPlayer q = tv.quran;
        boolean surah = q.mode() == QuranTvPlayer.MODE_SURAH;
        if (!surah) {
            wave.setProgress(1f);
            elapsed.setText(Lang.t("● مباشر"));
            remain.setText(q.currentSubtitle());
            playerSub.setText(q.mode() == QuranTvPlayer.MODE_FM ? q.fmPlace() : Lang.t("القرآن الكريم · بث على مدار الساعة"));
            return;
        }
        int pos = q.positionMs();
        int dur = q.durationMs();
        wave.setProgress(dur > 0 ? Math.min(1f, pos / (float) dur) : 0f);
        elapsed.setText(home.localDigits(clockOf(pos)));
        remain.setText(dur > 0 ? Lang.t("متبقٍ ") + home.localDigits(clockOf(Math.max(0, dur - pos))) : "");
        int n = AYAHS[Math.max(0, Math.min(113, q.surahNumber() - 1))];
        int ayah = ayahs.ayahAt(q.currentReciter().timingRead, q.surahNumber(), pos);
        String sub = q.currentReciter().name + " · " + (ayah > 0
                ? Lang.t("الآية ") + home.localDigits(ayah) + Lang.t(" من ") + home.localDigits(n)
                : home.localDigits(n) + Lang.t(" آية"));
        playerSub.setText(sub);
    }

    private void styleSleep() {
        String word = tv.sleepWord();
        sleepBtn.setText(word == null ? Lang.t("مؤقت الإيقاف") : word);
        styleTool(sleepBtn, sleepBtn.isFocused() && !sleepBtn.isInTouchMode(), word != null);
    }

    /** The minute: the sleep timer's minutes left. */
    void minute() {
        if (playerShown) styleSleep();
    }

    private void chooseFace() {
        QuranTvPlayer q = tv.quran;
        boolean active = q.isPlayingOrBuffering() || q.isPaused();
        boolean show = active || matches.isEmpty();
        if (show == playerShown && (playerFace.getVisibility() == View.VISIBLE) == show) return;
        View focused = tv.view.findFocus();
        boolean focusInHero = focused != null && isAncestor(hero, focused);
        playerShown = show;
        crossFade(show ? playerFace : matchFace, show ? matchFace : playerFace);
        if (show) flow.setVisibility(View.VISIBLE);
        applyTone();
        if (focusInHero) {
            View to = firstHeroControl();
            if (to != null) tv.view.post(to::requestFocus);
        }
    }

    private void crossFade(View in, View out) {
        if (SaraTvMotion.reduceMotion(home) || !in.isAttachedToWindow()) {
            out.setVisibility(View.GONE);
            in.setVisibility(View.VISIBLE);
            in.setAlpha(1f);
            return;
        }
        out.animate().cancel();
        in.animate().cancel();
        in.setAlpha(0f);
        in.setVisibility(View.VISIBLE);
        in.animate().alpha(1f).setDuration(260L).start();
        out.animate().alpha(0f).setDuration(200L).withEndAction(() -> {
            out.setVisibility(View.GONE);
            out.setAlpha(1f);
        }).start();
    }

    private void brandGradient() {
        if (brand == null) return;
        brand.setTextColor(Color.WHITE);
        float w = brand.getPaint().measureText(brand.getText().toString());
        brand.getPaint().setShader(new LinearGradient(0, 0, Math.max(1f, w), 0,
                new int[]{G_BLUE, G_RED, G_YELLOW, G_GREEN}, null, Shader.TileMode.CLAMP));
        brand.invalidate();
    }

    // ---------------------------------------------------------------- life

    void resume() {
        if ((a != null) != StageA.chosen(home.prefs)) {
            // The face was changed in Settings: the home is built again in the chosen one.
            tv.view.post(home::recreate);
            return;
        }
        running = true;
        tv.view.removeCallbacks(pageTurn);
        tv.view.postDelayed(pageTurn, PAGE_MS);
        player();
    }

    void pause() {
        running = false;
        tv.view.removeCallbacks(pageTurn);
        tv.view.removeCallbacks(playTick);
        stopMotion();
    }

    /** The wallpaper changed: measured again, and every part takes the words and glass its place needs. */
    void theme() {
        tone = WallTone.of(home, tv.theme);
        applyTone();
        info();
        if (a != null) a.theme();
    }

    // ---------------------------------------------------------------- light or dark wallpaper

    /** The top bar and the player's words are dark on a light wallpaper; a match keeps its dark backdrop. */
    private boolean topLight() {
        return a == null && playerShown && tone != null && tone.heroLight();
    }

    private boolean chipsLight() {
        return tone != null && tone.chipsLight();
    }

    /** The dock's names: dark on a light wallpaper (TvHome asks). */
    boolean dockLight() {
        return tone != null && tone.dockLight();
    }

    /** A veil to strengthen white words on a mid-grey dock band, 0..1 (TvHome's names get a shadow). */
    float dockVeil() {
        return tone == null ? 0f : WallTone.veil(tone.dock);
    }

    private static int ink(boolean light) {
        return light ? INK : Color.WHITE;
    }

    private static int ink(boolean light, int alpha) {
        return (ink(light) & 0x00FFFFFF) | (alpha << 24);
    }

    /** Gives every part the colours of its place: the top bar, the player, the chips (the match face stays dark). */
    private void applyTone() {
        if (tone == null || brand == null) return;
        boolean top = topLight();
        clock.setTextColor(ink(top));
        styleMemBadge(top);
        if (playerShown) brandGradient();
        else {
            brand.getPaint().setShader(null);
            brand.setTextColor(GOLD);
            brand.invalidate();
        }
        if (navBar != null) navBar.setTone(top, top ? 0x8CFFFFFF : 0x4D000000);
        for (TextView p : navPills) styleTab(p);
        nowPill.setTextColor(ink(top, 0xF2));
        pillRow.setBackground(round(top ? 0x99FFFFFF : 0x14FFFFFF, top ? 0x1F000000 : 0x2EFFFFFF, u(10)));
        playerTitle.setTextColor(ink(top));
        playerSub.setTextColor(ink(top, 0xC7));
        elapsed.setTextColor(ink(top, 0xBF));
        remain.setTextColor(ink(top, 0xBF));
        for (FrameLayout b : new FrameLayout[]{nextBtn, prevBtn}) styleRound(b, b.isFocused() && !b.isInTouchMode());
        playBtn.setBackground(new PlayFace(playBtn.isFocused() && !playBtn.isInTouchMode(), top));
        stylePlayIcon();
        for (TextView t : new TextView[]{repeatBtn, libraryBtn, sleepBtn}) {
            styleTool(t, t.isFocused() && !t.isInTouchMode(), t == repeatBtn ? tv.quran.repeatSurah()
                    : t == sleepBtn && tv.sleepWord() != null);
        }
        wave.setLight(top);
        flow.setLight(top);
        if (playerShown) backdrop.setBackground(new PlayerBackdrop(isRtl(), tone.hero));
        else if (currentMatch() != null) fillMatch(currentMatch());
        boolean cl = chipsLight();
        for (int i = 0; i < 3; i++) {
            chipViews[i].setBackground(new ChipGlass(chipViews[i].isFocused() && !chipViews[i].isInTouchMode(), cl, WallTone.veil(tone.chips)));
            chipTitles[i].setTextColor(ink(cl));
            chipSubs[i].setTextColor(ink(cl, 0xA6));
        }
    }

    private void styleNav(TextView pill, boolean focused) {
        styleTab(pill);
    }

    /**
     * Builds the top bar's Liquid Glass group around the two buttons (A and B; 4.14.2-tv, the owner's reference):
     * {@code padX} units inside each button, {@code gap} between them, {@code rim} of glass around them.
     */
    LiquidTabBar navBar(float padX, float padY, float rim) {
        navBar = new LiquidTabBar(home, u(rim), u(3), u(1));
        for (int i = 0; i < navPills.size(); i++) {
            TextView pill = navPills.get(i);
            TvHome.detach(pill);
            pill.setPadding(u(padX), u(padY), u(padX), u(padY));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) lp.setMarginStart(u(2));
            navBar.addView(pill, lp);
            styleTab(pill);
        }
        return navBar;
    }

    /** A button of the glass group: no plate of its own (the bar's lens shows the focus), one colour of word. */
    void styleTab(TextView pill) {
        pill.setBackground(null);
        pill.setForeground(null);
        pill.setTextColor(navBar != null && navBar.light() ? INK : Color.WHITE);
    }

    /** The badge's words: the free memory now (each minute with the clock, and after a clean). */
    void refreshMemBadge() {
        if (memBadge == null) return;
        try {
            long[] m = RamCleaner.memoryMb(home);
            memBadge.setText(home.localDigits(RamCleaner.badge(m[0])));
        } catch (Exception quiet) {
            Quiet.log("StageB:memBadge", quiet);
        }
    }

    /** Glass at rest on the top bar's place, white (dark on a light place) under the remote, as the hero buttons. */
    void styleMemBadge(boolean light) {
        if (memBadge == null) return;
        badgeLight = light;
        boolean f = memBadge.isFocused() && !memBadge.isInTouchMode();
        styleFlat(memBadge, f, light ? 0x66FFFFFF : 0x24FFFFFF, light ? 0x33000000 : 0x47FFFFFF, u(14), light);
    }

    private void stylePlayIcon() {
        int state = tv.quran.state();
        boolean pause = state == QuranTvPlayer.STATE_PLAYING || state == QuranTvPlayer.STATE_BUFFERING;
        playIcon.setImageDrawable(new Icon(pause ? Icon.PAUSE : Icon.PLAY, topLight() ? Color.WHITE : INK, u(26)));
    }

    private void startMotion() {
        boolean rich = SaraTvMotion.richMotion(home);
        flow.setAnimating(rich);
        wave.setAnimating(rich);
        eq.setRunning(!SaraTvMotion.reduceMotion(home));
    }

    private void stopMotion() {
        flow.setAnimating(false);
        wave.setAnimating(false);
        eq.setRunning(false);
    }

    // ---------------------------------------------------------------- pieces

    private int u(float units) {
        return tv.px(units);
    }

    private boolean isRtl() {
        return tv.view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                || home.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    private static String clockOf(int ms) {
        int s = Math.max(0, ms / 1000);
        int h = s / 3600;
        int m = (s / 60) % 60;
        int sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(Locale.US, "%d:%02d", m, sec);
    }

    private static GradientDrawable round(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (stroke != Color.TRANSPARENT) d.setStroke(Math.max(1, radius / 10), stroke);
        return d;
    }

    /** 4.15.0-tv: the shadow grows with the size (it used to jump), on the home's one curve (Soft). */
    void grow(View v, float to) {
        Soft.grow(v, to, u(6));
    }

    /** A flat pill or button: glass at rest, white with dark words under the remote (the mockups' focus). */
    void styleFlat(TextView t, boolean focused, int restFill, int restRim, int radius, boolean light) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(radius);
        if (focused) {
            d.setColor(light ? INK : Color.WHITE);
            Soft.textColor(t, light ? Color.WHITE : INK, true);
        } else {
            d.setColor(restFill);
            if (restRim != Color.TRANSPARENT) d.setStroke(Math.max(1, u(1)), restRim);
            Soft.textColor(t, ink(light), false);
        }
        Soft.background(t, d, focused);
        grow(t, focused ? 1.06f : 1f);
        if (focused) {
            GradientDrawable halo = new GradientDrawable();
            halo.setColor(Color.TRANSPARENT);
            halo.setCornerRadius(radius + u(4));
            halo.setStroke(u(4), light ? 0x590C0F17 : 0x59FFFFFF);
            // outside the button, as the mockup's «box-shadow: 0 0 0 4px» (the parents do not clip)
            Soft.ring(t, new android.graphics.drawable.InsetDrawable(halo, -u(4)), true);
        } else {
            Soft.ring(t, null, false);
        }
    }

    private FrameLayout crestBox() {
        FrameLayout box = new FrameLayout(home);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.WHITE);
        box.setBackground(circle);
        box.setElevation(u(10));
        box.setPadding(u(14), u(14), u(14), u(14));
        ImageView crest = new ImageView(home);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        box.addView(crest, new FrameLayout.LayoutParams(-1, -1));
        return box;
    }

    private TextView heroButton(String word, View.OnClickListener click) {
        final TextView b = tv.text(word, 14f, Color.WHITE, 700);
        b.setId(View.generateViewId());
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setPadding(u(20), u(9), u(20), u(9));
        b.setFocusable(true);
        b.setClickable(true);
        // The match face keeps its dark backdrop on any wallpaper: its buttons are the dark-place ones.
        styleFlat(b, false, 0x1FFFFFFF, 0x33FFFFFF, u(12), false);
        b.setOnFocusChangeListener((v, f) -> {
            styleFlat(b, f && !v.isInTouchMode(), 0x1FFFFFFF, 0x33FFFFFF, u(12), false);
            if (b == remindBtn) styleRemind();
        });
        b.setOnClickListener(click);
        return b;
    }

    private FrameLayout roundButton(int icon, String desc, View.OnClickListener click) {
        final FrameLayout b = new FrameLayout(home);
        b.setId(View.generateViewId());
        b.setFocusable(true);
        b.setClickable(true);
        b.setContentDescription(desc);
        b.setTag(icon);
        final ImageView iv = new ImageView(home);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        b.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        styleRound(b, false);
        b.setOnFocusChangeListener((v, f) -> styleRound(b, f && !v.isInTouchMode()));
        b.setOnClickListener(click);
        return b;
    }

    /** A round button: a faint disc at rest; under the remote the opposite of the place (white on dark, dark on light). */
    private void styleRound(FrameLayout b, boolean focused) {
        boolean light = topLight();
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        int fg;
        if (focused) {
            bg.setColor(light ? INK : Color.WHITE);
            fg = light ? Color.WHITE : INK;
        } else {
            bg.setColor(light ? 0x1A000000 : 0x1AFFFFFF);
            fg = ink(light);
        }
        Soft.background(b, bg, focused);
        Soft.image((ImageView) b.getChildAt(0), new Icon((Integer) b.getTag(), fg, u(18)), focused);
        grow(b, focused ? 1.1f : 1f);
    }

    private FrameLayout playButton() {
        final FrameLayout b = new FrameLayout(home);
        b.setId(View.generateViewId());
        b.setFocusable(true);
        b.setClickable(true);
        b.setClipChildren(false);
        playIcon.setScaleType(ImageView.ScaleType.CENTER);
        b.addView(playIcon, new FrameLayout.LayoutParams(-1, -1));
        b.setBackground(new PlayFace(false, false));
        b.setOnFocusChangeListener((v, f) -> {
            boolean show = f && !v.isInTouchMode();
            Soft.background(b, new PlayFace(show, topLight()), show);
            grow(v, show ? 1.06f : 1f);
        });
        b.setOnClickListener(v -> {
            QuranTvPlayer q = tv.quran;
            if (q.isPlayingOrBuffering()) q.togglePlayPause();
            else if (q.isPaused()) q.resume();
            else q.playCurrent();
        });
        return b;
    }

    private TextView toolPill(int icon, String word, View.OnClickListener click) {
        final TextView t = tv.text(word, 13f, 0xFFEEF1F7, 700);
        t.setId(View.generateViewId());
        t.setTag(icon);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(u(13), 0, u(13), 0);
        t.setFocusable(true);
        t.setClickable(true);
        styleTool(t, false, false);
        t.setOnFocusChangeListener((v, f) -> styleTool(t, f && !v.isInTouchMode(), t == repeatBtn
                ? tv.quran.repeatSurah() : t == sleepBtn && tv.sleepWord() != null));
        t.setOnClickListener(click);
        return t;
    }

    /** A tool pill: an outline at rest, filled blue when its feature is on, white under the remote. */
    private void styleTool(TextView t, boolean focused, boolean on) {
        boolean light = topLight();
        int blue = light ? 0xFF1A73E8 : 0xFF8AB4F8; // Google's blue for a light and a dark place
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(u(19));
        if (focused) {
            d.setColor(light ? INK : Color.WHITE);
        } else {
            d.setColor(on ? (blue & 0x00FFFFFF) | 0x33000000 : (light ? 0x66FFFFFF : Color.TRANSPARENT));
            d.setStroke(Math.max(1, u(1.5f)), on ? (blue & 0x00FFFFFF) | 0xCC000000 : (light ? 0x33000000 : 0x38FFFFFF));
        }
        Soft.background(t, d, focused);
        int words = focused ? (light ? Color.WHITE : INK) : ink(light, 0xF2);
        Soft.textColor(t, words, focused);
        Object tag = t.getTag();
        if (tag instanceof Integer) {
            Drawable ic = new Icon((Integer) tag, focused ? words : (on ? blue : words), u(15));
            Soft.startIcon(t, ic, focused);
            t.setCompoundDrawablePadding(u(6));
        }
        grow(t, focused ? 1.06f : 1f);
    }

    // ================================================================ drawings

    /** The hero behind a match: the two clubs' colours split on the diagonal, dark where the words are, fading down. */
    private final class MatchBackdrop extends Drawable {
        private final int homeCol;
        private final int awayCol;
        private final boolean rtl;
        private final float fadeFrom;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        MatchBackdrop(int homeCol, int awayCol, boolean rtl, float fadeFrom) {
            this.homeCol = homeCol;
            this.awayCol = awayCol;
            this.rtl = rtl;
            this.fadeFrom = fadeFrom;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            int save = c.saveLayer(b.left, b.top, b.right, b.bottom, null);
            // The away club's colour where the crests are (the end side), the home club's toward the words.
            int startCol = rtl ? awayCol : homeCol;
            int endCol = rtl ? homeCol : awayCol;
            paint.setShader(new LinearGradient(0, 0, w, h * 1.4f,
                    new int[]{darken(startCol), darken(startCol), 0xFFE8E8E8, darken(endCol), darken(endCol)},
                    new float[]{0f, 0.48f, 0.485f, 0.49f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(b, paint);
            // Dark where the words sit (the start side: the right in Arabic).
            float ax = rtl ? w : 0;
            float bx = rtl ? 0 : w;
            paint.setShader(new LinearGradient(ax, 0, bx, 0,
                    new int[]{0xD90B1230, 0xD90B1230, 0x000B1230},
                    new float[]{0f, 0.25f, 0.70f}, Shader.TileMode.CLAMP));
            c.drawRect(b, paint);
            // Fades into the wallpaper toward the chips.
            paint.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF000000, 0xFF000000, 0x00000000},
                    new float[]{0f, fadeFrom, 1f}, Shader.TileMode.CLAMP));
            paint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
            c.drawRect(b, paint);
            paint.setXfermode(null);
            paint.setShader(null);
            c.restoreToCount(save);
        }

        private int darken(int col) {
            float[] hsv = new float[3];
            Color.colorToHSV(col, hsv);
            hsv[2] = Math.min(hsv[2], 0.72f);
            return Color.HSVToColor(hsv);
        }

        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * The hero behind the player, fading down into the wallpaper: on a dark wallpaper a navy veil (stronger on a
     * mid-grey one) with a quiet light where the cover is; on a light wallpaper a white veil with a faint blue.
     */
    private static final class PlayerBackdrop extends Drawable {
        private final boolean rtl;
        private final float lum;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PlayerBackdrop(boolean rtl, float lum) {
            this.rtl = rtl;
            this.lum = lum;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            int save = c.saveLayer(b.left, b.top, b.right, b.bottom, null);
            paint.setShader(null);
            float cx = rtl ? w * 0.30f : w * 0.70f;
            if (lum > WallTone.LIGHT_ABOVE) {
                int a = Math.round(255 * (0.45f + 0.35f * WallTone.lightVeil(lum)));
                paint.setColor((a << 24) | 0xF4F6FA);
                c.drawRect(b, paint);
                paint.setShader(new RadialGradient(cx, h * 0.30f, Math.max(w, h) * 0.55f,
                        new int[]{0x55C9D8F2, 0x22C9D8F2, 0x00C9D8F2}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            } else {
                int a = Math.round(255 * (0.60f + 0.30f * WallTone.veil(lum)));
                paint.setColor((a << 24) | 0x0C0F17);
                c.drawRect(b, paint);
                paint.setShader(new RadialGradient(cx, h * 0.30f, Math.max(w, h) * 0.55f,
                        new int[]{0xFF1A2233, 0x661A2233, 0x001A2233}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            }
            c.drawRect(b, paint);
            paint.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF000000, 0xFF000000, 0x00000000},
                    new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            paint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
            c.drawRect(b, paint);
            paint.setXfermode(null);
            paint.setShader(null);
            c.restoreToCount(save);
        }

        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A chip's glass: a soft white gradient, a hairline rim and a light top edge; brighter under the remote. */
    private final class ChipGlass extends Drawable {
        private final boolean focused;
        private final boolean light;
        private final float veil;
        private LiquidCard glass;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        /** {@code light}: frosted white glass with dark words; else clear glass, darker under on a mid-grey place. */
        ChipGlass(boolean focused, boolean light, float veil) {
            this.focused = focused;
            this.light = light;
            this.veil = veil;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0) return;
            float rad = u(18);
            r.set(b);
            paint.setStyle(Paint.Style.FILL);
            if (!light) {
                // 4.14.2-tv: Liquid Glass (the owner's request), as A's cards and the top bar
                if (veil > 0f) {
                    paint.setShader(null);
                    paint.setColor(Math.round(0x80 * veil) << 24 | 0x0C0F17);
                    c.drawRoundRect(r, rad, rad, paint);
                }
                if (glass == null) { // made once (4.14.3-tv, performance), not on every draw
                    glass = new LiquidCard(rad, focused ? 0x47FFFFFF : 0x29FFFFFF,
                            focused ? 0x1AFFFFFF : 0x08FFFFFF, focused, u(1));
                }
                if (!glass.getBounds().equals(b)) glass.setBounds(b);
                glass.draw(c);
                return;
            }
            paint.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                    focused ? 0xFFFFFFFF : 0xD9FFFFFF, focused ? 0xF2FFFFFF : 0xB3FFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            float sw = focused ? Math.max(2, u(2)) : Math.max(1, u(1));
            paint.setStrokeWidth(sw);
            paint.setColor(focused ? INK : 0x1F000000);
            r.inset(sw / 2f, sw / 2f);
            c.drawRoundRect(r, rad, rad, paint);
            if (!focused) {
                // the light top edge (inset 0 1px 0 rgba(255,255,255,.2))
                paint.setColor(0xB3FFFFFF);
                paint.setStrokeWidth(Math.max(1, u(1)));
                c.drawLine(b.left + rad, b.top + sw, b.right - rad, b.top + sw, paint);
            }
        }

        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** The play button: white; under the remote a ring in the four colours and their glow. */
    private final class PlayFace extends Drawable {
        private final boolean focused;
        private final boolean light;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        /** {@code light}: on a light wallpaper the button is dark with a white sign (white on white would vanish). */
        PlayFace(boolean focused, boolean light) {
            this.focused = focused;
            this.light = light;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.width() <= 0) return;
            float rad = u(20);
            r.set(b);
            if (focused) {
                // the glow (box-shadow 0 0 22px blue, 0 0 34px red)
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(null);
                if (Build.VERSION.SDK_INT >= 28) {
                    paint.setMaskFilter(new BlurMaskFilter(u(14), BlurMaskFilter.Blur.OUTER));
                    paint.setColor(0x8C4285F4);
                    c.drawRoundRect(r, rad, rad, paint);
                    paint.setMaskFilter(null);
                }
                paint.setStyle(Paint.Style.STROKE);
                float sw = u(3);
                paint.setStrokeWidth(sw);
                paint.setShader(new LinearGradient(b.left, 0, b.right, 0,
                        new int[]{G_BLUE, G_RED, G_YELLOW, G_GREEN}, null, Shader.TileMode.CLAMP));
                RectF ring = new RectF(r);
                ring.inset(-u(4) + sw / 2f, -u(4) + sw / 2f);
                c.drawRoundRect(ring, rad + u(4), rad + u(4), paint);
                paint.setShader(null);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(light ? INK : Color.WHITE);
            c.drawRoundRect(r, rad, rad, paint);
        }

        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * The cover: a rounded square in the four colours (a sweep from blue through green, yellow and red), a dark glass
     * inside with the eight-point lines, the surah's name large and its number and verses under it.
     */
    private final class CoverArt extends Drawable {
        private final String name;
        private final String caption;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path p = new Path();

        CoverArt(String name, String caption) {
            this.name = name;
            this.caption = caption;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width();
            if (w <= 0) return;
            float k = w / 190f; // the mockup's 190-unit cover
            RectF r = new RectF(b);
            paint.setStyle(Paint.Style.FILL);
            SweepGradient sweep = new SweepGradient(b.centerX(), b.centerY(),
                    new int[]{G_BLUE, G_GREEN, G_YELLOW, G_RED, G_BLUE}, null);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setRotate(110f, b.centerX(), b.centerY());
            sweep.setLocalMatrix(m);
            paint.setShader(sweep);
            c.drawRoundRect(r, 36 * k, 36 * k, paint);
            paint.setShader(null);
            RectF in = new RectF(r);
            in.inset(10 * k, 10 * k);
            paint.setColor(0xB30C0F17);
            c.drawRoundRect(in, 28 * k, 28 * k, paint);
            // the lines: two circles and two squares, one turned (an eight-point star)
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, 1.6f * k));
            paint.setColor(0x59FFFFFF);
            float cx = b.centerX();
            float cy = b.centerY();
            c.drawCircle(cx, cy, 76 * k, paint);
            c.drawCircle(cx, cy, 55 * k, paint);
            float s = 76 * k;
            p.reset();
            p.moveTo(cx, cy - s);
            p.lineTo(cx + s * 0.7f, cy);
            p.lineTo(cx, cy + s);
            p.lineTo(cx - s * 0.7f, cy);
            p.close();
            p.moveTo(cx - s, cy);
            p.lineTo(cx, cy - s * 0.7f);
            p.lineTo(cx + s, cy);
            p.lineTo(cx, cy + s * 0.7f);
            p.close();
            c.drawPath(p, paint);
            // the words
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            paint.setTypeface(Fonts.of(700));
            paint.setTextAlign(Paint.Align.CENTER);
            float size = 54 * k;
            paint.setTextSize(size);
            while (paint.measureText(name) > w - 34 * k && size > 18 * k) {
                size -= 2 * k;
                paint.setTextSize(size);
            }
            Paint.FontMetrics fm = paint.getFontMetrics();
            c.drawText(name, cx, cy - (fm.ascent + fm.descent) / 2f, paint);
            paint.setTextSize(12 * k);
            paint.setColor(0xCCFFFFFF);
            c.drawText(caption, cx, b.bottom - 20 * k, paint);
        }

        @Override public int getIntrinsicWidth() { return u(190); }
        @Override public int getIntrinsicHeight() { return u(190); }
        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** "إذاعة الشيخ ماهر المعيقلي" -> "ماهر المعيقلي"; "إذاعة القرآن الكريم — تلاوات متنوعة" -> "القرآن الكريم". */
    static String stationShortName(String title) {
        String t = title == null ? "" : title.trim();
        int dash = t.indexOf('—');
        if (dash > 0) t = t.substring(0, dash).trim();
        for (String prefix : new String[]{"إذاعة الشيخ ", "إذاعة القارئ ", "إذاعة "}) {
            if (t.startsWith(prefix) && t.length() > prefix.length()) {
                t = t.substring(prefix.length()).trim();
                break;
            }
        }
        return t;
    }

    /**
     * 4.13.1-tv: the radio's cover, redesigned. A night-glass tile with a thin edge in the four colours; in its upper
     * half the broadcast mark (a white point between three arcs a side, blue, red, yellow, green), the station's name
     * below it in up to two lines, and a "live" pill at the foot, its point red while the station plays.
     */
    private final class RadioArt extends Drawable {
        private final String station;
        private final boolean onAir;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        RadioArt(String station, boolean onAir) {
            this.station = station;
            this.onAir = onAir;
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width();
            if (w <= 0) return;
            float k = w / 190f;
            float cx = b.exactCenterX();
            RectF r = new RectF(b);
            float rad = 40 * k;
            // the tile: deep night glass, a soft colour glow from below
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, b.top, 0, b.bottom, 0xFF161C33, 0xFF0B0F1C, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, paint);
            paint.setShader(new RadialGradient(cx, b.bottom + 10 * k, 120 * k,
                    new int[]{0x664285F4, 0x2234A853, 0x00000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, paint);
            paint.setShader(new RadialGradient(cx, b.top + 58 * k, 70 * k,
                    new int[]{0x33FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, paint);
            // the edge: a thin ring in the four colours
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.2f * k);
            SweepGradient sweep = new SweepGradient(cx, b.exactCenterY(), new int[]{G_BLUE, G_GREEN, G_YELLOW, G_RED, G_BLUE}, null);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setRotate(-90f, cx, b.exactCenterY());
            sweep.setLocalMatrix(m);
            paint.setShader(sweep);
            RectF edge = new RectF(r);
            edge.inset(1.6f * k, 1.6f * k);
            c.drawRoundRect(edge, rad - 1.6f * k, rad - 1.6f * k, paint);
            paint.setShader(null);
            // the broadcast mark
            float my = b.top + 62 * k;
            paint.setStrokeCap(Paint.Cap.ROUND);
            int[] arcs = {G_BLUE, G_RED, G_YELLOW};
            int[] arcsEnd = {G_BLUE, G_GREEN, G_YELLOW};
            for (int i = 0; i < 3; i++) {
                float ar = (17 + i * 13) * k;
                RectF o = new RectF(cx - ar, my - ar, cx + ar, my + ar);
                paint.setStrokeWidth((5.2f - i * 0.7f) * k);
                paint.setColor(arcs[i]);
                paint.setAlpha(onAir ? 255 - i * 40 : 150 - i * 30);
                c.drawArc(o, 180 - 38, 76, false, paint);
                paint.setColor(arcsEnd[i]);
                paint.setAlpha(onAir ? 255 - i * 40 : 150 - i * 30);
                c.drawArc(o, -38, 76, false, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            c.drawCircle(cx, my, 8.5f * k, paint);
            // the station's name, up to two lines, as large as fits
            paint.setTypeface(Fonts.of(700));
            paint.setTextAlign(Paint.Align.CENTER);
            float maxW = w - 30 * k;
            float size = 26 * k;
            String[] lines = {station};
            paint.setTextSize(size);
            if (paint.measureText(station) > maxW) {
                int sp = station.lastIndexOf(' ', station.length() / 2 + 3);
                if (sp < 0) sp = station.indexOf(' ');
                if (sp > 0) lines = new String[]{station.substring(0, sp), station.substring(sp + 1)};
                size = 22 * k;
                paint.setTextSize(size);
                for (String line : lines) {
                    while (paint.measureText(line) > maxW && size > 12 * k) {
                        size -= 1 * k;
                        paint.setTextSize(size);
                    }
                }
            }
            float lineH = size * 1.18f;
            float textTop = lines.length == 1 ? b.top + 125 * k : b.top + 105 * k;
            for (int i = 0; i < lines.length; i++) {
                c.drawText(lines[i], cx, textTop + i * lineH + size * 0.34f, paint);
            }
            // the live pill
            paint.setTextSize(11.5f * k);
            paint.setTypeface(Fonts.of(600));
            String live = Lang.t("مباشر");
            float tw = paint.measureText(live);
            float pw = tw + 30 * k;
            float ph = 22 * k;
            float py = b.bottom - 16 * k - ph;
            RectF pill = new RectF(cx - pw / 2f, py, cx + pw / 2f, py + ph);
            paint.setColor(0x26FFFFFF);
            c.drawRoundRect(pill, ph / 2f, ph / 2f, paint);
            paint.setColor(onAir ? 0xFFFF4D5E : 0x99FFFFFF);
            boolean rtl = isRtl();
            float dotX = rtl ? pill.right - 11 * k : pill.left + 11 * k;
            c.drawCircle(dotX, pill.centerY(), 3.6f * k, paint);
            paint.setColor(0xE6FFFFFF);
            float textX = rtl ? pill.right - 19 * k - tw / 2f : pill.left + 19 * k + tw / 2f;
            Paint.FontMetrics fm = paint.getFontMetrics();
            c.drawText(live, textX, pill.centerY() - (fm.ascent + fm.descent) / 2f, paint);
        }

        @Override public int getIntrinsicWidth() { return u(190); }
        @Override public int getIntrinsicHeight() { return u(190); }
        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** One animation clock for the waves and the bars: about 30 frames a second while a surah or station plays. */
    abstract class Moving extends View {
        boolean animating;
        long t0 = System.currentTimeMillis();
        /** The time between frames: 33 ms (30 a second); a slow motion asks for fewer (4.14.3-tv, performance). */
        long frameMs = 33L;

        Moving() {
            super(home);
            setWillNotDraw(false);
        }

        void setAnimating(boolean on) {
            if (on == animating) return;
            animating = on;
            invalidate();
        }

        float time() {
            return (System.currentTimeMillis() - t0) / 1000f;
        }

        void nextFrame() {
            if (animating && running && isShown()) postInvalidateDelayed(frameMs);
        }
    }

    /** The progress as a glowing wave in the four colours on the part heard; a straight line on the rest. */
    final class WaveBar extends Moving {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private float progress;
        private boolean live;
        private boolean light;

        void setLight(boolean light) {
            if (this.light != light) {
                this.light = light;
                invalidate();
            }
        }

        WaveBar() {
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeCap(Paint.Cap.ROUND);
        }

        /**
         * 4.14.3-tv (performance): the colours are made again only when the wave's ends move by a pixel or more,
         * not on every frame; and the glow is two soft strokes drawn by the GPU, not a blur mask (which Android
         * draws on the CPU and uploads again on every frame, because the wave's path changes each frame).
         */
        private Shader colours;
        private float shaderFrom = Float.NaN, shaderTo = Float.NaN;

        private Shader colours(float from, float to) {
            if (colours == null || Math.abs(from - shaderFrom) >= 1f || Math.abs(to - shaderTo) >= 1f) {
                shaderFrom = from;
                shaderTo = to;
                colours = new LinearGradient(from, 0, to, 0, new int[]{G_BLUE, G_RED, G_YELLOW, G_GREEN},
                        new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP);
            }
            return colours;
        }

        void setProgress(float p) {
            if (Math.abs(p - progress) > 0.0005f) {
                progress = p;
                invalidate();
            }
        }

        void setLive(boolean live) {
            if (this.live != live) {
                this.live = live;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0) return;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float mid = h / 2f;
            float amp = (live ? 3.5f : 5f) * h / 26f;
            float period = 9f * h / 26f;
            float phase = animating ? time() * 3.2f : 0f;
            float played = live ? w : w * Math.max(0f, Math.min(1f, progress));
            float edge = rtl ? w - played : played; // where heard meets unheard
            // the unheard part: a straight line
            line.setShader(null);
            line.setColor(light ? 0x2E000000 : 0x29FFFFFF);
            // 4.14.2-tv: every thickness follows the bar's height (B's is 26 units, A's radio bar 16): the fixed
            // sizes made a smeared block in A's short bar, and the wave had been hidden there for it.
            float s = Math.min(1f, h / u(26));
            line.setStrokeWidth(Math.max(2f, u(4) * s));
            if (!live && played < w) {
                if (rtl) c.drawLine(u(2), mid, edge, mid, line);
                else c.drawLine(edge, mid, w - u(2), mid, line);
            }
            if (played < 1f) return;
            // the heard part: the wave, measured from the start side
            path.reset();
            float x0 = rtl ? w : 0f;
            float step = 2f * h / 26f;
            for (float d = 0; d <= played; d += step) {
                float x = rtl ? x0 - d : x0 + d;
                float y = mid + amp * (float) Math.sin(d / period - phase);
                if (d == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            float ex = rtl ? x0 - played : x0 + played;
            path.lineTo(ex, mid + amp * (float) Math.sin(played / period - phase));
            Shader colours = colours(x0, ex);
            glow.setShader(colours);
            // the glow: a wide faint stroke under a narrower brighter one
            glow.setStrokeWidth(u(13) * s);
            glow.setAlpha(light ? 28 : 46);
            c.drawPath(path, glow);
            glow.setStrokeWidth(u(8) * s);
            glow.setAlpha(light ? 60 : 96);
            c.drawPath(path, glow);
            line.setShader(colours);
            line.setStrokeWidth(Math.max(2f, u(4.5f) * s));
            c.drawPath(path, line);
            if (!live) {
                knob.setColor(0x6634A853);
                c.drawCircle(edge, mid, u(10) * s, knob);
                knob.setColor(light ? INK : Color.WHITE);
                c.drawCircle(edge, mid, u(7) * s, knob);
            }
            nextFrame();
        }
    }

    /** The light wave across the screen under the player: a glowing line in the four colours and a fainter one. */
    private final class FlowWave extends Moving {
        private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path a = new Path();
        private final Path b = new Path();
        private int lastW;
        private boolean light;

        void setLight(boolean light) {
            if (this.light != light) {
                this.light = light;
                invalidate();
            }
        }

        FlowWave() {
            setVisibility(GONE);
            for (Paint p : new Paint[]{soft, core, white}) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
            }
            // 4.14.3-tv (performance): the wave breathes slowly (a cycle of about 7 s, 8 units at most), so 20
            // frames a second look the same as 30. Its glow is soft strokes for the GPU, not blur masks: Android
            // draws a blurred path on the CPU and uploads it again every frame, across the whole screen's width.
            frameMs = 50L;
        }

        private final float[] GLOW_W = {30f, 25f, 20f, 16f, 12f, 8f};
        private final int[] GLOW_A = {11, 13, 15, 18, 20, 26};

        @Override protected void onDraw(Canvas c) {
            float w = getWidth();
            if (w <= 0) return;
            if (lastW != (int) w) {
                lastW = (int) w;
                Shader s = new LinearGradient(0, 0, w, 0, new int[]{G_GREEN, G_YELLOW, G_RED, G_BLUE},
                        new float[]{0f, 0.33f, 0.66f, 1f}, Shader.TileMode.CLAMP);
                soft.setShader(s);
                core.setShader(s);
            }
            float t = animating ? time() : 0f;
            float k = w / 960f;
            float uy = u(1);
            // M0 300 C 160 284, 300 316, 480 298 S 800 282, 960 296 — the control points breathe slowly.
            float s1 = (float) Math.sin(t * 0.9f) * 8f;
            float s2 = (float) Math.sin(t * 0.7f + 1.3f) * 8f;
            wavePath(a, k, uy, 300 + s2 * 0.4f, 284 - s1, 316 + s1, 298 + s2 * 0.5f, 282 - s2, 296 + s1 * 0.4f);
            wavePath(b, k, uy, 310 - s1 * 0.4f, 296 + s2, 322 - s2, 306 - s1 * 0.5f, 292 + s1, 306 - s2 * 0.4f);
            // the glow: six strokes, each narrower and a little brighter, so it fades outward without visible steps
            // (as the 18-unit blur it replaces; compared side by side in docs/perf-4.14.3.png)
            for (int i = 0; i < GLOW_W.length; i++) {
                soft.setStrokeWidth(u(GLOW_W[i]));
                soft.setAlpha(light ? GLOW_A[i] * 7 / 10 : GLOW_A[i]);
                c.drawPath(a, soft);
            }
            core.setStrokeWidth(Math.max(2, u(light ? 3.5f : 3)));
            core.setAlpha(light ? 255 : 242);
            c.drawPath(a, core);
            if (!light) {
                // the white-hot core reads on a dark place only
                white.setColor(0x99FFFFFF);
                white.setStrokeWidth(Math.max(1, u(1)));
                c.drawPath(a, white);
            }
            core.setStrokeWidth(Math.max(1, u(1.6f)));
            core.setAlpha(115);
            c.drawPath(b, core);
            nextFrame();
        }

        private void wavePath(Path p, float k, float uy, float y0, float c1, float c2, float y1, float c3, float y2) {
            p.reset();
            p.moveTo(0, y0 * uy);
            p.cubicTo(160 * k, c1 * uy, 300 * k, c2 * uy, 480 * k, y1 * uy);
            // S 800 c3, 960 y2: the first control point mirrors the last one about (480, y1)
            p.cubicTo(660 * k, (2 * y1 - c2) * uy, 800 * k, c3 * uy, 960 * k, y2 * uy);
        }
    }

    /** «يعمل الآن»'s four bars in the four colours, moving while it plays. */
    final class EqBars extends Moving {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] colours = {G_BLUE, G_RED, G_YELLOW, G_GREEN};
        private final float[] rest = {0.55f, 1f, 0.72f, 0.9f};
        private final RectF bar = new RectF(); // 4.14.3-tv: one rectangle for every frame, not four new ones

        void setRunning(boolean on) {
            setAnimating(on);
        }

        @Override protected void onDraw(Canvas c) {
            float h = getHeight();
            float bw = u(3);
            float gap = u(2);
            float t = animating ? time() : 0f;
            for (int i = 0; i < 4; i++) {
                float f = animating ? 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(t * (5.5f + i * 1.7f) + i * 1.9f)) : rest[i];
                paint.setColor(colours[i]);
                float x = i * (bw + gap);
                bar.set(x, h * (1 - f), x + bw, h);
                c.drawRoundRect(bar, bw / 2f, bw / 2f, paint);
            }
            nextFrame();
        }
    }

    /** Small filled drawings for the stage (no emoji: a TV's emoji font differs from the mockup). */
    static final class Icon extends Drawable {
        static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREV = 3, REPEAT = 4, LIST = 5, POWER = 6, BELL = 7,
                MOSQUE = 8, BALL = 9, CHECK = 10, PIN = 11, APPS = 12, RADIO = 13;
        /** Google's Material Symbols (Rounded, filled, weight 500; Apache 2.0), subset to these glyphs (5 KB):
         *  assets/fonts/symbols.ttf. Indexed by type; CHECK is the "reminder on" bell. Hand-drawn shapes stay
         *  as the fallback if the font cannot load. */
        private static final char[] GLYPH = {'\ue037', '\ue034', '\ue044', '\ue045', '\ue040', '\ue030', '\uf159',
                '\ue7f5', '\ueab2', '\uea2f', '\ue7f7', '\uf1db', '\ue5c3', '\ue03e'};
        private static Typeface symbols;
        private static boolean symbolsTried;

        static void init(Context c) {
            if (symbolsTried) return;
            symbolsTried = true;
            try {
                symbols = Typeface.createFromAsset(c.getAssets(), "fonts/symbols.ttf");
            } catch (Exception e) {
                symbols = null;
            }
        }

        private final int type;
        private final int size;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path p = new Path();

        Icon(int type, int color, int sizePx) {
            this.type = type;
            this.size = sizePx;
            fill.setColor(color);
            line.setColor(color);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            line.setStrokeWidth(Math.max(1.5f, sizePx * 0.09f));
            setBounds(0, 0, sizePx, sizePx);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            if (symbols != null && type >= 0 && type < GLYPH.length) {
                fill.setTypeface(symbols);
                fill.setTextSize(s);
                fill.setTextAlign(Paint.Align.CENTER);
                // Material Symbols draw in a 960-unit square whose centre sits half an em above the baseline.
                c.drawText(String.valueOf(GLYPH[type]), b.exactCenterX(), b.exactCenterY() + s / 2f, fill);
                return;
            }

            float u = s / 24f;
            c.save();
            c.translate(b.left + (b.width() - s) / 2f, b.top + (b.height() - s) / 2f);
            p.reset();
            switch (type) {
                case PLAY:
                case RADIO: // fallback for the radio glyph: the play triangle
                    p.moveTo(7 * u, 4.5f * u);
                    p.lineTo(19.5f * u, 12 * u);
                    p.lineTo(7 * u, 19.5f * u);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                case PAUSE:
                    c.drawRoundRect(new RectF(5.5f * u, 4 * u, 10 * u, 20 * u), u, u, fill);
                    c.drawRoundRect(new RectF(14 * u, 4 * u, 18.5f * u, 20 * u), u, u, fill);
                    break;
                case NEXT:
                case PREV: {
                    boolean next = type == NEXT;
                    float d = next ? 1 : -1;
                    float o = next ? 0 : 24 * u;
                    p.moveTo(o + d * 4 * u, 6 * u);
                    p.lineTo(o + d * 12 * u, 12 * u);
                    p.lineTo(o + d * 4 * u, 18 * u);
                    p.close();
                    p.moveTo(o + d * 11 * u, 6 * u);
                    p.lineTo(o + d * 19 * u, 12 * u);
                    p.lineTo(o + d * 11 * u, 18 * u);
                    p.close();
                    c.drawPath(p, fill);
                    float bx = o + d * 19.5f * u;
                    c.drawRect(Math.min(bx, bx + d * 2 * u), 6 * u, Math.max(bx, bx + d * 2 * u), 18 * u, fill);
                    break;
                }
                case REPEAT: {
                    RectF r = new RectF(4 * u, 6 * u, 20 * u, 18 * u);
                    c.drawArc(r, 200, 250, false, line);
                    p.moveTo(14.5f * u, 2.8f * u);
                    p.lineTo(18.2f * u, 6.2f * u);
                    p.lineTo(14 * u, 9 * u);
                    c.drawPath(p, line);
                    break;
                }
                case LIST:
                    for (int i = 0; i < 3; i++) {
                        float y = (7 + i * 5) * u;
                        c.drawCircle(5 * u, y, 1.3f * u, fill);
                        c.drawLine(9 * u, y, 20 * u, y, line);
                    }
                    break;
                case POWER:
                    c.drawArc(new RectF(5 * u, 5.5f * u, 19 * u, 19.5f * u), -60, 300, false, line);
                    c.drawLine(12 * u, 3.5f * u, 12 * u, 11 * u, line);
                    break;
                case BELL:
                    p.moveTo(6 * u, 17 * u);
                    p.lineTo(6 * u, 11 * u);
                    p.cubicTo(6 * u, 7 * u, 8.5f * u, 4.5f * u, 12 * u, 4.5f * u);
                    p.cubicTo(15.5f * u, 4.5f * u, 18 * u, 7 * u, 18 * u, 11 * u);
                    p.lineTo(18 * u, 17 * u);
                    p.lineTo(20 * u, 18.5f * u);
                    p.lineTo(4 * u, 18.5f * u);
                    p.close();
                    c.drawPath(p, fill);
                    c.drawCircle(12 * u, 20.5f * u, 1.8f * u, fill);
                    break;
                case MOSQUE:
                    // a dome on a hall and a minaret
                    p.moveTo(4 * u, 21 * u);
                    p.lineTo(4 * u, 13 * u);
                    p.cubicTo(4 * u, 9 * u, 8 * u, 7.5f * u, 10.5f * u, 5 * u);
                    p.cubicTo(13 * u, 7.5f * u, 17 * u, 9 * u, 17 * u, 13 * u);
                    p.lineTo(17 * u, 21 * u);
                    p.close();
                    c.drawPath(p, fill);
                    c.drawRect(18.5f * u, 8 * u, 21 * u, 21 * u, fill);
                    c.drawCircle(19.75f * u, 6.5f * u, 1.3f * u, fill);
                    c.drawCircle(10.5f * u, 3.2f * u, 1f * u, fill);
                    break;
                case BALL: {
                    c.drawCircle(12 * u, 12 * u, 9 * u, line);
                    p.moveTo(12 * u, 8.2f * u);
                    p.lineTo(15.6f * u, 10.8f * u);
                    p.lineTo(14.2f * u, 15 * u);
                    p.lineTo(9.8f * u, 15 * u);
                    p.lineTo(8.4f * u, 10.8f * u);
                    p.close();
                    c.drawPath(p, fill);
                    c.drawLine(12 * u, 8.2f * u, 12 * u, 3.2f * u, line);
                    c.drawLine(15.6f * u, 10.8f * u, 20.5f * u, 9.4f * u, line);
                    c.drawLine(8.4f * u, 10.8f * u, 3.5f * u, 9.4f * u, line);
                    c.drawLine(14.2f * u, 15 * u, 17.2f * u, 19.2f * u, line);
                    c.drawLine(9.8f * u, 15 * u, 6.8f * u, 19.2f * u, line);
                    break;
                }
                case CHECK:
                    p.moveTo(5 * u, 12.5f * u);
                    p.lineTo(10 * u, 17.5f * u);
                    p.lineTo(19.5f * u, 7 * u);
                    c.drawPath(p, line);
                    break;
                case PIN:
                    p.moveTo(12 * u, 21.5f * u);
                    p.cubicTo(7 * u, 15.5f * u, 5 * u, 12.5f * u, 5 * u, 9.5f * u);
                    p.cubicTo(5 * u, 5.5f * u, 8 * u, 3 * u, 12 * u, 3 * u);
                    p.cubicTo(16 * u, 3 * u, 19 * u, 5.5f * u, 19 * u, 9.5f * u);
                    p.cubicTo(19 * u, 12.5f * u, 17 * u, 15.5f * u, 12 * u, 21.5f * u);
                    p.close();
                    c.drawPath(p, line);
                    c.drawCircle(12 * u, 9.5f * u, 2.4f * u, fill);
                    break;
                case APPS:
                default:
                    for (int i = 0; i < 2; i++) {
                        for (int j = 0; j < 2; j++) {
                            c.drawRoundRect(new RectF((4 + i * 9) * u, (4 + j * 9) * u, (11 + i * 9) * u, (11 + j * 9) * u),
                                    2 * u, 2 * u, line);
                        }
                    }
                    break;
            }
            c.restore();
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int a) { fill.setAlpha(a); line.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); line.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /**
     * Which ayah is being recited: mp3quran's timings of the recitation (its {@code timingRead} id), fetched once a
     * surah and kept in memory. A reciter with no timings (id 0) shows the surah's number of verses instead.
     */
    final class AyahClock {
        private final HashMap<String, int[][]> known = new HashMap<>();
        private final java.util.HashSet<String> asked = new java.util.HashSet<>();

        void want(final int read, final int surah) {
            if (read <= 0) return;
            final String key = read + ":" + surah;
            if (known.containsKey(key) || !asked.add(key)) return;
            Net.background("SaraAyat", () -> {
                int[][] t = null;
                try {
                    String body = Net.getText("https://www.mp3quran.net/api/v3/ayat_timing?surah=" + surah + "&read=" + read,
                            512 * 1024, "application/json");
                    t = parse(body);
                } catch (Exception e) {
                    Net.warn("SaraAyat", "timings " + key, e);
                }
                final int[][] got = t;
                tv.view.post(() -> {
                    if (got != null) known.put(key, got); else asked.remove(key);
                    if (playerShown) updateProgress();
                });
            });
        }

        /** {ayah, start ms} pairs from the API's list of {"ayah", "start_time", "end_time"}; the opening (0) left out. */
        private int[][] parse(String body) throws Exception {
            JSONArray arr = body.trim().startsWith("[") ? new JSONArray(body) : new JSONObject(body).optJSONArray("data");
            if (arr == null) return null;
            List<int[]> out = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                int ayah = o.optInt("ayah", -1);
                long start = o.optLong("start_time", -1L);
                if (ayah > 0 && start >= 0) out.add(new int[]{ayah, (int) start});
            }
            return out.isEmpty() ? null : out.toArray(new int[0][]);
        }

        /** The ayah at {@code ms}, or 0 when not known. */
        int ayahAt(int read, int surah, int ms) {
            int[][] t = known.get(read + ":" + surah);
            if (t == null) return 0;
            int ayah = 0;
            for (int[] a : t) {
                if (a[1] <= ms) ayah = a[0]; else break;
            }
            return ayah;
        }
    }
}
