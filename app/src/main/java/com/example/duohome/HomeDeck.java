package com.example.duohome;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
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

/**
 * 4.8.7-car: the redesigned car home («الواجهة الجديدة»). One skeleton for parked and driving, built from the
 * approved mockups: a quiet top strip (brand, city, three round buttons), the clock card (date, time, weather, the
 * latest headline, the next prayer with the day's five times), the media card (whatever plays: any audio app, or the
 * Quran card's player), «إلى أين؟», the next match, and a dock of six labelled buttons in the driver's reach.
 * While driving the media card grows, the speed and the way home stand beside it, and the dock keeps four buttons.
 *
 * Sizes are in the mockup's units (a 1280×720 screen) scaled to the real one: four type sizes (118 clock, 26–28
 * titles, 18 body, 14 labels), corners 28 for cards and 22 for buttons, a 16 gap, touch targets of 58 and more
 * (84 while driving). One accent per backdrop: gold at night, bronze by day.
 *
 * Every figure comes from the launcher's own data (prayer times, weather, matches, destinations, the trip). Nothing
 * here is invented: distances are straight-line («≈»), since the launcher has no traffic data.
 */
final class HomeDeck implements NowPlaying.Listener {
    static final String PREF_ON = "home_deck";

    final CarHome tv;
    final HomeActivity home;
    final FrameLayout view;
    final NowPlaying np;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private float u = 1f;
    private int builtW, builtH;
    private boolean builtDriving, builtLight;
    /** 4.10.0-car: «سارة هوم الحيّة» shows: translucent cards and an open lower stage. */
    private boolean live;
    private boolean resumed;
    private int lastMinute = -1;

    // The palette (night or day tokens of the mockup).
    private boolean light;
    private int ink, sub, acc, accInk, card, s2, line;

    // Views that change.
    private TextView meta, dateLabel, clock, clockAmPm, weather;
    /** 4.10.3-car: where the news line was: now and the next four hours. */
    private LinearLayout hoursRow;
    private TextView prayerLeft, prayerName, prayerTime;
    private View prayerFill;
    private LinearLayout prayerDots;
    private ImageView wifiIcon, dayNightIcon;
    private FrameLayout artBox;
    /** 4.10.4-car: the destination buttons on the live scene, the favourite stations, the wave without a cover. */
    private LinearLayout destRow, favRow;
    private String favKey;
    private WaveView wave;
    private ImageView art;
    /** The Quran card's golden disc, shown in the art square when the Quran plays (approved 4.8.7-car). */
    private CarBackdrops.RosetteDiscView rosette;
    private TextView srcChip, mTitle, mArtist;
    private View mBarTrack, mBarFill;
    private ImageView playIcon;
    private LinearLayout placesBox;
    /** 4.10.0-car: the panoramic strip in the top bar, and what it shows (rebuilt only when this changes). */
    private LinearLayout strip;
    private String stripKey, islandKey = "-";
    static final String PREF_STRIP = "strip_items";
    private static final String STRIP_DEFAULT = "match,place,hijri";
    private static final String[] STRIP_IDS = {"weather", "prayer", "match", "place", "hijri"};
    private static final String[] STRIP_NAMES = {"الطقس", "الصلاة القادمة", "المباراة", "أقرب وجهة", "التاريخ الهجري"};
    /** The track that last changed and when, for the island's few seconds of «♪». */
    private String lastTrack = "";
    private long trackAt;
    /** The media card, and the cover colour its glow takes. */
    private LinearLayout mediaBox;
    private Object coverOf;
    private int coverColor;
    private LinearLayout matchBox;
    private TextView speed, tripRow, homeBig, homeRow, homeLabel;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            int minute = (int) (System.currentTimeMillis() / 60000L);
            // 4.10.0-car: one timer; under the standby screen only the minute's work runs, every 5 s.
            boolean asleep = tv.standby.showing();
            if (minute != lastMinute) refresh();
            else if (!asleep) fastRefresh();
            handler.postDelayed(this, asleep ? 5000L : 1000L);
        }
    };

    HomeDeck(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.np = new NowPlaying(home, home.prefs, this);
        view = new FrameLayout(home);
        view.setLayoutDirection(L10n.dir());
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != builtW || b - t != builtH) v.post(this::build);
        });
    }

    static boolean enabled(android.content.SharedPreferences prefs) {
        return prefs.getBoolean(PREF_ON, true);
    }

    // ================================================================ life

    void resume() {
        resumed = true;
        np.start();
        if (builtDriving != tv.drive.active() || builtLight != tv.theme.light) build();
        refresh();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000L);
    }

    void pause() {
        resumed = false;
        handler.removeCallbacks(tick);
        np.stop();
    }

    /** The backdrop or the drive state changed: the deck is laid out again in the new colours. */
    void restyle() {
        builtW = 0;
        build();
    }

    @Override
    public void nowPlayingChanged() {
        updateMedia();
    }

    void mediaChanged() {
        updateMedia();
    }

    // ================================================================ build

    private void palette() {
        light = tv.theme.light;
        if (light) {
            ink = 0xFF1B1915;
            sub = 0xFF6C665B;
            acc = 0xFF8A5A2E;
            accInk = 0xFFFFFFFF;
            card = 0xEBFFFFFF;
            s2 = 0xFFFFFFFF;
            line = 0x1A3C280A;
        } else {
            ink = 0xFFF4F1EA;
            sub = 0xFF9AA6BD;
            acc = 0xFFF2C46D;
            accInk = 0xFF1A1408;
            card = 0xEB141C2D;
            s2 = 0x1AFFFFFF;
            line = 0x17FFFFFF;
        }
        if (tv.theme.scene) {
            card = light ? 0x9EFFFFFF : 0x99101830;
            line = light ? 0x33FFFFFF : 0x26FFFFFF;
        }
    }

    private int px(float units) {
        return Math.round(units * u);
    }

    /** 4.10.4-car: one set of corners for the whole home: the cards, what sits inside them, and the pills. */
    private static final int R_CARD = 28, R_INNER = 20, R_PILL = 999;

    void build() {
        int w = view.getWidth();
        int h = view.getHeight();
        if (w == 0 || h == 0) return;
        builtW = w;
        builtH = h;
        builtDriving = tv.drive.active();
        builtLight = tv.theme.light;
        live = tv.theme.scene;
        placesBox = null;
        matchBox = null;
        destRow = null;
        favRow = null;
        favKey = null;
        u = Math.min(w / 1280f, h / 720f);
        palette();
        view.removeAllViews();

        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        // Wider screens (the car's 1920×720): the height sets the size, the stage takes the extra width.
        int sidePad = px(28);
        root.setPadding(sidePad, px(22), sidePad, px(20));
        root.setClipChildren(false);
        root.setClipToPadding(false);
        view.addView(root, new FrameLayout.LayoutParams(-1, -1));

        root.addView(topBar(), new LinearLayout.LayoutParams(-1, px(48)));

        LinearLayout main = row();
        LinearLayout.LayoutParams mainLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        mainLp.topMargin = px(14);
        root.addView(main, mainLp);
        if (builtDriving) {
            main.addView(bigMedia(), new LinearLayout.LayoutParams(0, -1, 1f));
            LinearLayout side = column();
            side.addView(speedCard(), new LinearLayout.LayoutParams(-1, 0, 1f));
            side.addView(gap(true));
            side.addView(homeCard(), new LinearLayout.LayoutParams(-1, 0, 1f));
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(px(400), -1);
            sLp.setMarginStart(px(16));
            main.addView(side, sLp);
        } else {
            // The clock card keeps the mockup's share of the width (470 of 1224), so a wide screen widens both.
            int inner = w - 2 * sidePad;
            main.addView(clockCard(), new LinearLayout.LayoutParams(Math.max(px(470), Math.round(inner * 0.384f)), -1));
            LinearLayout stage = column();
            // 4.10.5-car (seen on the emulator): with the destination buttons under it, a weighted share made the
            // card shorter than its own content and cut the play buttons; on the live scene it takes its own height.
            stage.addView(mediaCard(), live ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(-1, 0, 1.2f));
            if (live) {
                // 4.10.0-car: «سارة هوم الحيّة»: the lower half stays open on the scene (the road and the car);
                // the destination and the match ride in the strip at the top.
                // 4.10.4-car: under the media card, the destinations as glass buttons; the scene stays open below.
                destRow = row();
                destRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, px(56));
                dLp.topMargin = px(14);
                stage.addView(destRow, dLp);
                stage.addView(new View(home), new LinearLayout.LayoutParams(-1, 0, 1f));
            } else {
                stage.addView(gap(true));
                LinearLayout pair = row();
                pair.addView(placesCard(), new LinearLayout.LayoutParams(0, -1, 1f));
                pair.addView(gap(false));
                pair.addView(matchCard(), new LinearLayout.LayoutParams(0, -1, 1f));
                stage.addView(pair, new LinearLayout.LayoutParams(-1, 0, 1f));
            }
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, -1, 1f);
            stLp.setMarginStart(px(16));
            main.addView(stage, stLp);
        }

        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(-1, px(84));
        dockLp.topMargin = px(16);
        root.addView(dock(), dockLp);
        lastMinute = -1;
        refresh();
    }

    // ---------------------------------------------------------------- top strip

    private View topBar() {
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = text("", 20, ink, true);
        SpannableStringBuilder b = new SpannableStringBuilder(L10n.t("سارة") + " ");
        int s = b.length();
        b.append(L10n.t("هوم"));
        b.setSpan(new ForegroundColorSpan(acc), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        brand.setText(b);
        top.addView(brand, new LinearLayout.LayoutParams(-2, -2));
        meta = text("", 16, sub, false);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(builtDriving ? 0 : -2, -2, builtDriving ? 1f : 0f);
        mLp.setMarginStart(px(18));
        top.addView(meta, mLp);
        if (!builtDriving) {
            meta.setOnClickListener(v -> tv.openCityPicker(false));
            CarUi.pressable(meta, px(12));
            // 4.10.0-car: the panoramic strip (the owner's chosen glances) and the live island in front of it.
            strip = row();
            strip.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
            strip.setLongClickable(true);
            strip.setOnLongClickListener(v -> {
                chooseStrip();
                return true;
            });
            stripKey = null;
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, px(44), 1f);
            sLp.setMarginStart(px(12));
            sLp.setMarginEnd(px(12));
            top.addView(strip, sLp);
        } else {
            strip = null;
        }

        if (builtDriving) {
            TextView chip = text(L10n.t("●  وضع القيادة"), 15, acc, true);
            chip.setPadding(px(14), px(8), px(14), px(8));
            chip.setBackground(round(s2Solid(), 0, px(R_PILL)));
            top.addView(chip, new LinearLayout.LayoutParams(-2, -2));
            // 4.9.1-car: the voice while driving: one large microphone beside the chip.
            LinearLayout micBox = row();
            micBox.setPadding(px(5), px(5), px(5), px(5));
            glass(micBox, light ? 0x61FFFFFF : 0x1AFFFFFF);
            micBox.addView(topIcon(DeckIcon.MIC, L10n.t("الأوامر الصوتية"), v -> tv.voice.listen()), new LinearLayout.LayoutParams(px(64), px(40)));
            LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(-2, -2);
            mbLp.setMarginStart(px(12));
            top.addView(micBox, mbLp);
            return top;
        }
        LinearLayout icons = row();
        icons.setPadding(px(5), px(5), px(5), px(5));
        glass(icons, light ? 0x61FFFFFF : 0x1AFFFFFF);
        icons.addView(topIcon(DeckIcon.MIC, L10n.t("الأوامر الصوتية"), v -> tv.voice.listen()), iconLp(false));
        wifiIcon = topIcon(DeckIcon.WIFI, L10n.t("الشبكة"), v -> tv.openWifi());
        icons.addView(wifiIcon, iconLp(true));
        dayNightIcon = topIcon(light ? DeckIcon.MOON : DeckIcon.SUN, light ? L10n.t("الوضع الليلي") : L10n.t("الوضع النهاري"),
                v -> tv.toggleDayNight());
        icons.addView(dayNightIcon, iconLp(true));
        icons.addView(topIcon(DeckIcon.DOTS, L10n.t("القائمة السريعة"), v -> tv.openQuickMenu()), iconLp(true));
        top.addView(icons, new LinearLayout.LayoutParams(-2, -2));
        return top;
    }

    private LinearLayout.LayoutParams iconLp(boolean gapBefore) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(52), px(40));
        if (gapBefore) lp.setMarginStart(px(6));
        return lp;
    }

    private ImageView topIcon(int type, String desc, View.OnClickListener click) {
        ImageView iv = new ImageView(home);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setImageDrawable(new DeckIcon(type, light ? ink : 0xFFFFFFFF, px(22)));
        iv.setContentDescription(desc);
        iv.setClickable(true);
        iv.setOnClickListener(click);
        CarUi.pressable(iv, px(20));
        return iv;
    }

    // ---------------------------------------------------------------- the clock card

    private View clockCard() {
        LinearLayout c = cardBox();
        c.setPadding(px(30), px(26), px(30), px(26));
        dateLabel = text("", 14, sub, true);
        c.addView(dateLabel, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout clockRow = row();
        clockRow.setGravity(Gravity.BOTTOM);
        clock = text("", 118, ink, true);
        clock.setLetterSpacing(-0.02f);
        clockRow.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        clockAmPm = text("", 30, sub, true);
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(-2, -2);
        apLp.setMarginStart(px(10));
        apLp.bottomMargin = px(14);
        clockRow.addView(clockAmPm, apLp);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(-1, -2);
        crLp.topMargin = px(2);
        c.addView(clockRow, crLp);

        weather = text("", 17, sub, false);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, -2);
        wLp.topMargin = px(10);
        c.addView(weather, wLp);
        weather.setOnClickListener(v -> WeatherPage.open(tv)); // 4.9.0-car: the coming hours
        weather.setContentDescription(L10n.t("الطقس في الساعات القادمة"));

        // 4.10.3-car: the news left the home (owner's request); the coming hours take its place.
        hoursRow = row();
        hoursRow.setBaselineAligned(false);
        hoursRow.setPadding(px(4), px(8), px(4), px(8));
        hoursRow.setBackground(round(s2Solid(), 0, px(R_INNER)));
        hoursRow.setClickable(true);
        hoursRow.setOnClickListener(v -> WeatherPage.open(tv));
        hoursRow.setContentDescription(L10n.t("الطقس في الساعات القادمة"));
        CarUi.pressable(hoursRow, px(R_INNER));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
        hLp.topMargin = px(12);
        c.addView(hoursRow, hLp);
        hoursRow.setVisibility(View.GONE);

        c.addView(new View(home), new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout p = column();
        p.setPadding(px(20), px(16), px(20), px(16));
        p.setBackground(round(s2Solid(), 0, px(R_INNER)));
        p.setOnLongClickListener(v -> { // 4.9.8-car: try the prayer alert (was in the quick menu)
            tv.testPrayerBanner();
            return true;
        });
        LinearLayout r1 = row();
        r1.setGravity(Gravity.CENTER_VERTICAL);
        r1.addView(text(L10n.t("الصلاة القادمة"), 14, sub, true), new LinearLayout.LayoutParams(0, -2, 1f));
        prayerLeft = text("", 17, sub, false);
        r1.addView(prayerLeft, new LinearLayout.LayoutParams(-2, -2));
        p.addView(r1, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout r2 = row();
        r2.setGravity(Gravity.BOTTOM);
        prayerName = text("", 26, ink, true);
        r2.addView(prayerName, new LinearLayout.LayoutParams(-2, -2));
        prayerTime = text("", 26, acc, true);
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(-2, -2);
        ptLp.setMarginStart(px(10));
        r2.addView(prayerTime, ptLp);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(-1, -2);
        r2Lp.topMargin = px(4);
        p.addView(r2, r2Lp);
        FrameLayout track = new FrameLayout(home);
        track.setBackground(round(line, 0, px(9)));
        prayerFill = new View(home);
        prayerFill.setBackground(round(acc, 0, px(9)));
        track.addView(prayerFill, new FrameLayout.LayoutParams(0, -1, Gravity.START));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, px(6));
        tLp.topMargin = px(14);
        p.addView(track, tLp);
        prayerDots = row();
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
        dLp.topMargin = px(8);
        p.addView(prayerDots, dLp);
        p.setOnClickListener(v -> tv.openPrayerNewsModal());
        CarUi.pressable(p, px(R_INNER));
        c.addView(p, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    // ---------------------------------------------------------------- media

    private View mediaCard() {
        LinearLayout c = cardBox();
        mediaBox = c;
        coverOf = null;
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(24), px(22), px(24), px(22));
        c.addView(artBox(150), new LinearLayout.LayoutParams(px(150), px(150)));
        LinearLayout t = column();
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, -2, 1f);
        tLp.setMarginStart(px(22));
        c.addView(t, tLp);
        mediaTexts(t, 26);
        LinearLayout ctl = controls(58, 72, 14);
        // 4.10.4-car: a live station has no progress to show: the favourite stations ride beside the buttons.
        ctl.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        favRow = row();
        favRow.setGravity(Gravity.CENTER_VERTICAL);
        favRow.setVisibility(View.GONE);
        ctl.addView(favRow, new LinearLayout.LayoutParams(-2, px(48)));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
        cLp.topMargin = px(14);
        t.addView(ctl, cLp);
        return c;
    }

    private View bigMedia() {
        LinearLayout c = cardBox();
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(34), px(30), px(34), px(30));
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(artBox(210), new LinearLayout.LayoutParams(px(210), px(210)));
        LinearLayout t = column();
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, -2, 1f);
        tLp.setMarginStart(px(28));
        top.addView(t, tLp);
        mediaTexts(t, 36);
        c.addView(top, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout ctl = controls(84, 104, 34);
        ctl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
        cLp.topMargin = px(40);
        c.addView(ctl, cLp);
        return c;
    }

    private View artBox(int size) {
        artBox = new FrameLayout(home);
        final float r = px(R_INNER);
        artBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
            }
        });
        artBox.setClipToOutline(true);
        artBox.setElevation(px(10));
        artBox.setBackground(new ArtGlow());
        art = new ImageView(home);
        art.setScaleType(ImageView.ScaleType.CENTER);
        artBox.addView(art, new FrameLayout.LayoutParams(-1, -1));
        wave = new WaveView(home);
        wave.setVisibility(View.GONE);
        artBox.addView(wave, new FrameLayout.LayoutParams(-1, -1));
        rosette = new CarBackdrops.RosetteDiscView(home);
        rosette.setVisibility(View.GONE);
        artBox.addView(rosette, new FrameLayout.LayoutParams(-1, -1));
        artBox.setClickable(true);
        artBox.setOnClickListener(v -> openMediaSource());
        CarUi.pressable(artBox, r);
        return artBox;
    }

    private void mediaTexts(LinearLayout t, float titleSize) {
        srcChip = text("", 13, sub, true);
        srcChip.setPadding(px(12), px(6), px(12), px(6));
        srcChip.setBackground(round(s2Solid(), 0, px(R_PILL)));
        srcChip.setCompoundDrawablePadding(px(8));
        srcChip.setContentDescription(L10n.t("المصادر"));
        srcChip.setMaxWidth(px(360));
        srcChip.setOnClickListener(v -> {
            if (tv.nowPlaying != null) tv.nowPlaying.openSources();
        });
        CarUi.pressable(srcChip, px(R_PILL));
        t.addView(srcChip, new LinearLayout.LayoutParams(-2, -2));
        mTitle = text("", titleSize, ink, true);
        mTitle.setSingleLine(false);
        mTitle.setMaxLines(2);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = px(10);
        t.addView(mTitle, tl);
        mArtist = text("", 18, sub, false);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = px(4);
        t.addView(mArtist, al);
        FrameLayout bar = new FrameLayout(home);
        bar.setBackground(round(line, 0, px(9)));
        mBarFill = new View(home);
        mBarFill.setBackground(round(ink, 0, px(9)));
        bar.addView(mBarFill, new FrameLayout.LayoutParams(0, -1, Gravity.START));
        mBarTrack = bar;
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, px(5));
        bl.topMargin = px(16);
        t.addView(bar, bl);
    }

    private LinearLayout controls(int small, int big, int gapUnits) {
        LinearLayout ctl = row();
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.addView(roundButton(DeckIcon.PREV, small, false, L10n.t("السابق"), v -> mediaStep(false)),
                new LinearLayout.LayoutParams(px(small), px(small)));
        View play = roundButton(DeckIcon.PLAY, big, true, L10n.t("تشغيل أو إيقاف"), v -> mediaPlayPause());
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(big), px(big));
        pl.setMarginStart(px(gapUnits));
        pl.setMarginEnd(px(gapUnits));
        ctl.addView(play, pl);
        ctl.addView(roundButton(DeckIcon.NEXT, small, false, L10n.t("التالي"), v -> mediaStep(true)),
                new LinearLayout.LayoutParams(px(small), px(small)));
        return ctl;
    }

    private View roundButton(int type, int size, boolean main, String desc, View.OnClickListener click) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new DeckIcon(type, main ? accInk : ink, px(size * 0.4f)));
        b.setBackground(round(main ? acc : s2Solid(), 0, px(size)));
        b.setContentDescription(desc);
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        if (main) playIcon = b;
        return b;
    }

    // ---------------------------------------------------------------- «إلى أين؟» and the next match

    private View placesCard() {
        LinearLayout c = tileBox();
        c.addView(text(L10n.t("إلى أين؟"), 14, sub, true), new LinearLayout.LayoutParams(-1, -2));
        placesBox = column();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1f);
        lp.topMargin = px(6);
        c.addView(placesBox, lp);
        c.setOnClickListener(v -> tv.drive.openDestinations());
        CarUi.pressable(c, px(R_CARD));
        return c;
    }

    private View matchCard() {
        LinearLayout c = tileBox();
        matchBox = c;
        return c;
    }

    private View speedCard() {
        LinearLayout c = tileBox();
        c.addView(text(L10n.t("السرعة"), 14, sub, true), new LinearLayout.LayoutParams(-1, -2));
        c.addView(new View(home), new LinearLayout.LayoutParams(-1, 0, 1f));
        speed = text("", 76, ink, true);
        c.addView(speed, new LinearLayout.LayoutParams(-1, -2));
        tripRow = text("", 17, sub, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(10);
        c.addView(tripRow, lp);
        c.setOnClickListener(v -> TripBoardPage.open(tv));
        CarUi.pressable(c, px(R_CARD));
        return c;
    }

    private View homeCard() {
        LinearLayout c = tileBox();
        homeLabel = text(L10n.t("إلى البيت"), 14, sub, true);
        c.addView(homeLabel, new LinearLayout.LayoutParams(-1, -2));
        homeBig = text("", 30, ink, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = px(8);
        c.addView(homeBig, lp);
        homeRow = text("", 17, sub, false);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = px(10);
        c.addView(homeRow, rl);
        CarUi.pressable(c, px(R_CARD));
        return c;
    }

    // ---------------------------------------------------------------- the dock

    private View dock() {
        // 4.8.9-car (liquid glass, approved mockup): one floating pane of glass holds the tabs, icon over one word,
        // in one colour; the one prominent action, the maps, stands on its own gold pane at the end of the row
        // (the left in Arabic: the driver's side).
        FrameLayout wrap = new FrameLayout(home);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        LinearLayout d = row();
        d.setClipChildren(false);
        d.setClipToPadding(false);
        LinearLayout bar = row();
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        bar.setPadding(px(10), 0, px(10), 0);
        glass(bar, light ? 0x61FFFFFF : 0x1AFFFFFF);
        addTab(bar, wrap, DeckIcon.PHONE, L10n.t("الهاتف"), v -> tv.drive.openPhone());
        addTab(bar, wrap, DeckIcon.BOOK, L10n.t("القرآن"), v -> tv.library.open(QuranLibrary.TAB_RECITERS));
        addTab(bar, wrap, DeckIcon.RADIO, L10n.t("الإذاعة"), v -> RadioPage.open(tv));
        addTab(bar, wrap, DeckIcon.NOTE, L10n.t("أغاني"), v -> tv.music.open()); // 4.9.3-car: «مكتبتي الغنائية»
        if (!builtDriving) {
            addTab(bar, wrap, DeckIcon.CAR, L10n.t("سيارتي"), v -> openMyCar());
            addTab(bar, wrap, DeckIcon.APPS, L10n.t("التطبيقات"), v -> tv.openAllApps());
        }
        d.addView(bar, new LinearLayout.LayoutParams(0, -1, 1f));

        LinearLayout maps = row();
        maps.setGravity(Gravity.CENTER);
        ImageView iv = new ImageView(home);
        iv.setImageDrawable(new DeckIcon(DeckIcon.NAV, accInk, px(28)));
        maps.addView(iv, new LinearLayout.LayoutParams(px(28), px(28)));
        TextView t = text(L10n.t("الخرائط"), 20, accInk, true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(12));
        maps.addView(t, tl);
        glass(maps, light ? 0xDB8A5A2E : 0xD1F2C46D);
        maps.setContentDescription(L10n.t("الخرائط"));
        maps.setClickable(true);
        maps.setOnClickListener(v -> tv.drive.openMaps());
        CarUi.pressable(maps, px(R_PILL));
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(px(builtDriving ? 300 : 250), -1);
        mLp.setMarginStart(px(14));
        d.addView(maps, mLp);
        wrap.addView(d, new FrameLayout.LayoutParams(-1, -1));
        return wrap;
    }

    /** Puts the liquid glass under {@code v}: the backdrop behind it, blurred, with rims, a highlight and a shadow. */
    private void glass(View v, int tint) {
        v.setBackground(new LiquidGlass.Pane(v, backdrop(), light, tint, px(R_PILL), px(14), false));
        LiquidGlass.Pane.shadow(v, px(R_PILL), px(builtDriving ? 4 : 10));
    }

    private static LiquidGlass.Backdrop baked;
    private static String bakedKey;

    /** The blurred backdrop of the whole home, baked once per backdrop and size. */
    private LiquidGlass.Backdrop backdrop() {
        String key = tv.theme.id + "|" + tv.theme.light + "|" + builtW + "x" + builtH;
        if (baked == null || !key.equals(bakedKey) || baked.root != view) {
            baked = LiquidGlass.Backdrop.bake(home, tv.theme, builtW, builtH, view);
            bakedKey = key;
        }
        return baked;
    }

    private void addTab(LinearLayout bar, FrameLayout wrap, int icon, String label, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(home);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        ImageView iv = new ImageView(home);
        iv.setImageDrawable(new DeckIcon(icon, light ? ink : 0xFFFFFFFF, px(28)));
        b.addView(iv, new LinearLayout.LayoutParams(px(28), px(28)));
        TextView t = text(label, 16, light ? ink : 0xFFFFFFFF, true);
        t.setSingleLine(true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.topMargin = px(4);
        b.addView(t, tl);
        b.setContentDescription(label);
        b.setClickable(true);
        b.setOnClickListener(click);
        b.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) showLens(wrap, v);
            else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) hideLens(v);
            return false;
        });
        bar.addView(b, new LinearLayout.LayoutParams(0, -1, 1f));
    }

    private View lens;

    /** The press lens: a clear drop of glass over the pressed tab, a little taller and wider than the bar. */
    private void showLens(FrameLayout wrap, View tab) {
        if (lens != null) wrap.removeView(lens);
        int[] at = new int[2], w0 = new int[2];
        tab.getLocationInWindow(at);
        wrap.getLocationInWindow(w0);
        int padV = px(9), padH = px(22);
        lens = new View(home);
        lens.setBackground(new LiquidGlass.Pane(lens, backdrop(), light, light ? 0x1FFFFFFF : 0x0DFFFFFF, px(R_PILL), px(16), true));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(tab.getWidth() + 2 * padH, wrap.getHeight() + 2 * padV);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = at[0] - w0[0] - padH;
        lp.topMargin = -padV;
        lens.setLayoutParams(lp);
        lens.setClickable(false);
        lens.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Clear in the middle, the lens lies over the tab: the icon and the word show through it.
        wrap.addView(lens);
        boolean motion = SaraMotion.level() == SaraMotion.FULL && !builtDriving;
        if (motion) {
            lens.setScaleX(0.9f);
            lens.setScaleY(0.9f);
            lens.setAlpha(0f);
            lens.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(140).start();
            tab.animate().scaleX(1.14f).scaleY(1.14f).setDuration(140).start();
        }
    }

    private void hideLens(View tab) {
        final View l = lens;
        lens = null;
        tab.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
        if (l == null) return;
        l.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            if (l.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) l.getParent()).removeView(l);
        }).start();
    }

    private void openMyCar() {
        final List<String> rows = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        rows.add(L10n.t("أين سيارتي؟"));
        acts.add(() -> ParkingPage.open(tv));
        rows.add(L10n.t("لوحة الرحلة"));
        acts.add(() -> TripBoardPage.open(tv));
        rows.add(L10n.t("الصيانة والوثائق"));
        acts.add(() -> MaintenancePage.open(tv));
        rows.add(L10n.t("تذكيراتي"));
        acts.add(tv.reminders::open);
        rows.add(L10n.t("تقرير الأسبوع"));
        acts.add(() -> WeekPage.open(tv));
        rows.add(L10n.t("سجل الوقود"));
        acts.add(() -> FuelPage.open(tv));
        rows.add(L10n.t("إلى أين؟ (وجهاتي والأقرب إليك)"));
        acts.add(() -> tv.drive.openDestinations());
        tv.showListDialog(L10n.t("سيارتي"), rows.toArray(new String[0]), -1, home.getString(R.string.cancel), null,
                pick -> {
                    if (pick >= 0 && pick < acts.size()) acts.get(pick).run();
                });
    }

    // ================================================================ data

    void refresh() {
        if (clock == null && speed == null) return;
        lastMinute = (int) (System.currentTimeMillis() / 60000L);
        try {
            updateTime();
            updateWeatherAndNews();
            updatePrayer();
            updatePlaces();
            updateDestRow();
            updateMatch();
            updateMedia();
            updateDrive();
            updateTopIcons();
            updateStrip();
        } catch (Exception e) {
            Net.warn("home deck refresh", e);
        }
    }

    private void fastRefresh() {
        try {
            updateMediaProgress();
            updateDrive();
            // Each second only the island is checked (cheap); the chips are rebuilt with the minute or when it changes.
            String[] isl = strip == null ? null : island(System.currentTimeMillis());
            String ik = isl == null ? "-" : isl[1];
            if (strip != null && !ik.equals(islandKey)) {
                islandKey = ik;
                stripKey = null;
                updateStrip();
            }
        } catch (Exception e) {
            Net.warn("home deck tick", e);
        }
    }

    private void updateTopIcons() {
        if (wifiIcon != null) {
            // 4.9.8-car: connected = a clear blue disc with a white icon; offline = the plain icon, dimmed.
            boolean on = tv.isWifiConnected();
            wifiIcon.setImageDrawable(new DeckIcon(DeckIcon.WIFI, on ? 0xFFFFFFFF : (light ? 0x80000000 : 0x80FFFFFF), px(22)));
            if (on) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                g.setColor(0xFF1E88FF);
                g.setStroke(Math.max(1, px(2)), 0x5590C8FF);
                android.graphics.drawable.InsetDrawable disc = new android.graphics.drawable.InsetDrawable(g, px(3));
                wifiIcon.setBackground(disc);
            } else {
                wifiIcon.setBackground(null);
            }
            wifiIcon.setContentDescription(on ? L10n.t("الشبكة: متصل") : L10n.t("الشبكة: غير متصل"));
        }
    }

    private void updateTime() {
        long now = System.currentTimeMillis();
        Date d = new Date(now);
        boolean h24 = android.text.format.DateFormat.is24HourFormat(home);
        String hm = new SimpleDateFormat(h24 ? "H:mm" : "h:mm", java.util.Locale.US).format(d);
        String ap = h24 ? "" : (Calendar.getInstance().get(Calendar.AM_PM) == Calendar.AM ? L10n.t("ص") : L10n.t("م"));
        String date = new SimpleDateFormat("EEEE d MMMM", L10n.dateLocale()).format(d);
        String prayerSoon = home.prefs.getBoolean("prayer_on", true) ? Prayers.nextText(home, home.prefs, now) : "";
        if (clock != null) {
            final CharSequence styled = clockText(L10n.local(hm), now);
            String was = clock.getText().toString();
            boolean roll = !was.isEmpty() && !was.equals(styled.toString()) && !builtDriving
                    && SaraMotion.level() != SaraMotion.OFF && !SaraMotion.driving();
            if (roll) {
                // 4.10.0-car: the minute rolls: the old time slides up and fades, the new one rises in with a spring.
                final float dy = clock.getHeight() * 0.35f;
                clock.animate().cancel();
                clock.animate().translationY(-dy).alpha(0f).setDuration(170).withEndAction(() -> {
                    clock.setText(styled);
                    clock.setTranslationY(dy);
                    clock.animate().translationY(0f).alpha(1f).setDuration(420)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.4f)).start();
                }).start();
            } else {
                clock.setText(styled);
            }
            clockAmPm.setText(ap);
            dateLabel.setText(L10n.local(date));
        }
        if (meta != null) {
            if (builtDriving) {
                meta.setText(L10n.local(hm + (ap.isEmpty() ? "" : " " + ap) + (prayerSoon.isEmpty() ? "" : "  ·  " + prayerSoon)));
            } else {
                meta.setText(Places.hereName(home, home.prefs));
            }
        }
    }

    private void updateWeatherAndNews() {
        if (weather == null) return;
        Weather.Now w = Weather.cached(home.prefs);
        if (w != null) {
            SpannableStringBuilder s = new SpannableStringBuilder();
            s.append(L10n.local(Math.round(w.temp) + "°"));
            s.setSpan(new android.text.style.AbsoluteSizeSpan(px(22)), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(ink), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.append("  ").append(sky(w.code)).append(L10n.local(" · " + L10n.t("العظمى") + " " + Math.round(w.max)
                    + " · " + L10n.t("الصغرى") + " " + Math.round(w.min)));
            weather.setText(s);
        } else {
            // 4.10.6-car: a quiet word, not a sentence, while the box is offline.
            weather.setText(L10n.t("الطقس بلا اتصال"));
        }
        fillHours(w);
    }

    /** Now and the next four hours: the hour, its sky and its heat; the hour with rain gets its chance in blue. */
    private void fillHours(Weather.Now w) {
        if (hoursRow == null) return;
        hoursRow.removeAllViews();
        if (w == null || w.hours == null) {
            hoursRow.setVisibility(View.GONE);
            return;
        }
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat hf = new java.text.SimpleDateFormat("h a", L10n.locale());
        // 4.10.6-car: the heat of now is already in the line above: the row starts at the next hour.
        int shown = 0;
        for (Weather.Hour h : w.hours) {
            if (shown >= 4) break;
            if (h.time <= now) continue;
            hoursCell(L10n.local(hf.format(new java.util.Date(h.time))), h.code, h.day, h.temp, h.rain, shown == 0);
            shown++;
        }
        hoursRow.setVisibility(shown > 0 ? View.VISIBLE : View.GONE);
    }

    private void hoursCell(String when, int code, boolean day, double temp, int rain, boolean first) {
        // Two short lines, so the card keeps its room for the prayer: the hour, then its sky and heat side by side.
        LinearLayout cell = column();
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t = text(when, 12, first ? ink : sub, first);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        cell.addView(t, new LinearLayout.LayoutParams(-2, -2));
        boolean wet = rain >= 30;
        SpannableStringBuilder v = new SpannableStringBuilder(WeatherPage.emoji(code, day) + " ");
        int at = v.length();
        v.append(L10n.local(wet ? rain + "%" : Math.round(temp) + "°"));
        if (wet) v.setSpan(new ForegroundColorSpan(0xFF4FA3FF), at, v.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView d = text("", 17, ink, true);
        d.setText(v);
        d.setGravity(Gravity.CENTER);
        d.setSingleLine(true);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-2, -2);
        dLp.topMargin = px(2);
        cell.addView(d, dLp);
        hoursRow.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
    }

    /** The sky in words from the forecast's weather code (WMO). */
    static String sky(int code) {
        if (code == 0) return L10n.t("صافٍ");
        if (code <= 2) return L10n.t("غائم جزئيًا");
        if (code == 3) return L10n.t("غائم");
        if (code == 45 || code == 48) return L10n.t("ضباب");
        if (code >= 51 && code <= 57) return L10n.t("رذاذ");
        if (code >= 61 && code <= 67) return L10n.t("مطر");
        if (code >= 71 && code <= 77) return L10n.t("ثلج");
        if (code >= 80 && code <= 82) return L10n.t("زخات مطر");
        if (code >= 95) return L10n.t("عواصف رعدية");
        return L10n.t("غائم");
    }

    private void updatePrayer() {
        if (prayerName == null) return;
        long now = System.currentTimeMillis();
        long[] times = Prayers.timesFor(home.prefs, now);
        long[] next = Prayers.next(home.prefs, now);
        int idx = (int) next[0];
        prayerName.setText(home.getString(Prayers.NAMES[idx]));
        prayerTime.setText(L10n.local(Prayers.timeText(home, home.prefs, next[1])));
        prayerLeft.setText(L10n.local(Prayers.countdown(home, next[1] - now)));
        // The bar: how far the time has gone from the last prayer to the next.
        long prev = 0;
        int[] order = {PrayerTimes.FAJR, PrayerTimes.DHUHR, PrayerTimes.ASR, PrayerTimes.MAGHRIB, PrayerTimes.ISHA};
        for (int i : order) if (times[i] <= now) prev = times[i];
        if (prev == 0) prev = Prayers.timesFor(home.prefs, now - 86400000L)[PrayerTimes.ISHA];
        float f = next[1] > prev ? (now - prev) / (float) (next[1] - prev) : 0f;
        f = Math.max(0.02f, Math.min(1f, f));
        View track = (View) prayerFill.getParent();
        final float frac = f;
        track.post(() -> {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) prayerFill.getLayoutParams();
            lp.width = Math.round(track.getWidth() * frac);
            prayerFill.setLayoutParams(lp);
        });
        prayerDots.removeAllViews();
        for (int k = 0; k < order.length; k++) {
            int i = order[k];
            boolean coming = i == idx;
            SimpleDateFormat hm = new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(home) ? "H:mm" : "h:mm", java.util.Locale.US);
            hm.setTimeZone(Places.zone(home.prefs));
            String t = hm.format(new Date(times[i]));
            TextView cell = text(home.getString(Prayers.NAMES[i]) + " " + L10n.local(t), 13, coming ? ink : sub, coming);
            cell.setEllipsize(null);
            if (k > 0) prayerDots.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
            prayerDots.addView(cell, new LinearLayout.LayoutParams(-2, -2));
        }
    }

    private void updatePlaces() {
        if (placesBox == null) return;
        placesBox.removeAllViews();
        List<DriveScreen.Destination> list = DriveScreen.destinations(home.prefs);
        if (list.isEmpty()) {
            TextView h = text(L10n.t("أضف وجهاتك"), 22, ink, true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(4);
            placesBox.addView(h, lp);
            TextView s = text(L10n.t("البيت والعمل… بلمسة تبدأ الملاحة"), 17, sub, false);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
            sl.topMargin = px(8);
            placesBox.addView(s, sl);
            return;
        }
        double[] here = Places.here(home.prefs);
        for (int i = 0; i < Math.min(3, list.size()); i++) {
            final DriveScreen.Destination dest = list.get(i);
            LinearLayout r = row();
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, px(i == 0 ? 2 : 6), 0, px(6));
            TextView name = text(dest.name, i == 0 ? 22 : 17, i == 0 ? ink : sub, i == 0);
            r.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            r.addView(text(distance(here, dest), 17, ink, true), new LinearLayout.LayoutParams(-2, -2));
            r.setClickable(true);
            r.setOnClickListener(v -> tv.drive.navigateTo(dest.lat, dest.lng, dest.name));
            CarUi.pressable(r, px(12));
            placesBox.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    /** «≈ 12 كم» in a straight line (the launcher has no traffic data, so no travel time is guessed). */
    private static String distance(double[] here, DriveScreen.Destination d) {
        if (here == null) return "";
        double km = Places.distanceKm(here[0], here[1], d.lat, d.lng);
        if (km < 0.5) return L10n.t("قريب منك");
        String n = km < 10 ? String.format(java.util.Locale.US, "%.1f", km) : String.valueOf(Math.round(km));
        return L10n.local("≈ " + n + " " + L10n.t("كم"));
    }

    private void updateMatch() {
        if (matchBox == null) return;
        matchBox.removeAllViews();
        long now = System.currentTimeMillis();
        List<Matches.Match> up = Matches.upcoming(home.prefs, Matches.cached(home.prefs), now, 1);
        if (up.isEmpty()) {
            matchBox.addView(text(L10n.t("المباريات"), 14, sub, true), new LinearLayout.LayoutParams(-1, -2));
            TextView none = text(L10n.t("لا مباريات قريبة في الدوريات التي تتابعها"), 17, sub, false);
            none.setSingleLine(false);
            none.setMaxLines(3);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(10);
            matchBox.addView(none, lp);
            matchBox.setOnClickListener(null);
            return;
        }
        final Matches.Match m = up.get(0);
        matchBox.addView(text(L10n.t("المباراة القادمة") + " · " + Matches.leagueShort(m.league), 14, sub, true),
                new LinearLayout.LayoutParams(-1, -2));
        LinearLayout teams = row();
        teams.setGravity(Gravity.CENTER_VERTICAL);
        teams.addView(crest(m.homeId, m.home), new LinearLayout.LayoutParams(px(40), px(40)));
        TextView vs = text(L10n.t("ضد"), 14, sub, true);
        vs.setPadding(px(12), 0, px(12), 0);
        teams.addView(vs, new LinearLayout.LayoutParams(-2, -2));
        teams.addView(crest(m.awayId, m.away), new LinearLayout.LayoutParams(px(40), px(40)));
        teams.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        String ch = Matches.channel(m.league);
        if (!TextUtils.isEmpty(ch)) {
            TextView chip = text(ch, 13, sub, true);
            chip.setPadding(px(10), px(5), px(10), px(5));
            chip.setBackground(round(s2Solid(), 0, px(R_PILL)));
            chip.setMaxWidth(px(130));
            teams.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        }
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = px(12);
        matchBox.addView(teams, tl);
        matchBox.addView(new View(home), new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView title = text(team(m.home) + " " + L10n.t("ضد") + " " + team(m.away), 20, ink, true);
        matchBox.addView(title, new LinearLayout.LayoutParams(-1, -2));
        String when;
        if (m.live) {
            when = L10n.t("مباشر الآن") + (TextUtils.isEmpty(m.homeScore) ? "" : "  ·  " + m.homeScore + " - " + m.awayScore);
        } else {
            when = dayWord(m.time) + " " + Prayers.timeText(home, home.prefs, m.time);
        }
        TextView whenTv = text(L10n.local(when), 16, m.live ? acc : sub, m.live);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-1, -2);
        wl.topMargin = px(2);
        matchBox.addView(whenTv, wl);
        matchBox.setOnClickListener(v -> home.openMatch(m));
        CarUi.pressable(matchBox, px(R_CARD));
    }

    /** The club's Arabic name in Arabic (as the classic match cards show it). */
    private static String team(String name) {
        return L10n.isEnglish() ? name : Matches.arabic(name);
    }

    private String dayWord(long t) {
        Calendar a = Calendar.getInstance();
        Calendar b = Calendar.getInstance();
        b.setTimeInMillis(t);
        int days = (int) ((startOfDay(b) - startOfDay(a)) / 86400000L);
        if (days == 0) return L10n.t("اليوم");
        if (days == 1) return L10n.t("غدًا");
        return new SimpleDateFormat("EEEE", L10n.dateLocale()).format(new Date(t));
    }

    private static long startOfDay(Calendar c) {
        Calendar d = (Calendar) c.clone();
        d.set(Calendar.HOUR_OF_DAY, 12);
        d.set(Calendar.MINUTE, 0);
        d.set(Calendar.SECOND, 0);
        d.set(Calendar.MILLISECOND, 0);
        return d.getTimeInMillis();
    }

    /** The club's crest when it is on the box, else its initials on its colour. */
    private View crest(String teamId, String name) {
        ImageView iv = new ImageView(home);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        iv.setClipToOutline(true);
        Bitmap bmp = null;
        try {
            java.io.File f = Matches.crestFile(home, teamId);
            if (f != null && f.exists()) bmp = BitmapFactory.decodeFile(f.getPath());
        } catch (Exception ignored) {
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (bmp != null) {
            bg.setColor(0xFFFFFFFF);
            iv.setBackground(bg);
            iv.setPadding(px(4), px(4), px(4), px(4));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(bmp);
            return iv;
        }
        TextView t = text(initials(name), 13, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        bg.setColor(tv.teamColor(teamId, name));
        t.setBackground(bg);
        return t;
    }

    private static String initials(String name) {
        if (name == null) return "";
        String s = name.trim();
        return s.length() <= 2 ? s : s.substring(0, 2);
    }

    // ---------------------------------------------------------------- media: which source shows

    /** True: an app or an outside source (its session); false: the launcher's own Quran player. */
    /** What plays now (for the standby screen), or null. */
    String playingTitle() {
        if (showsApp()) return np.playing() ? nonEmpty(np.title(), "") : null;
        QuranPlayer q = tv.quran;
        return q.isPlayingOrBuffering() ? L10n.local(q.currentTitle()) : null;
    }

    private boolean showsApp() {
        if (!np.has()) return false;
        if (np.playing()) return true;
        QuranPlayer q = tv.quran;
        return !(q.isPlayingOrBuffering() || q.isPaused());
    }

    private void updateMedia() {
        if (mTitle == null) return;
        boolean app = showsApp();
        boolean playing;
        Bitmap bmp = null;
        if (app) {
            playing = np.playing();
            String src = np.label(np.source());
            srcChip.setText(src + "  ·  " + (playing ? L10n.t("يُشغَّل الآن") : L10n.t("متوقف")));
            mTitle.setText(nonEmpty(np.title(), src));
            mArtist.setText(nonEmpty(np.artist(), ""));
            bmp = np.art();
        } else {
            QuranPlayer q = tv.quran;
            playing = q.isPlayingOrBuffering();
            String srcName = q.mode() == QuranPlayer.MODE_MUSIC ? L10n.t("مكتبتي الغنائية") : L10n.t("القرآن الكريم");
            srcChip.setText(srcName + "  ·  " + (playing ? L10n.t("يُشغَّل الآن") : q.isPaused() ? L10n.t("متوقف") : L10n.t("جاهز")));
            mTitle.setText(L10n.local(q.currentTitle()));
            mArtist.setText(L10n.local(q.currentSubtitle()));
        }
        Drawable dot = new DotDrawable(playing ? 0xFF1DB954 : sub, px(8));
        dot.setBounds(0, 0, px(8), px(8));
        srcChip.setCompoundDrawablesRelative(dot, null, null, null);
        // The Quran shows its golden disc (it turns while reciting, and stands still while the car moves).
        boolean disc = !app && tv.quran.mode() != QuranPlayer.MODE_MUSIC;
        rosette.setVisibility(disc ? View.VISIBLE : View.GONE);
        art.setVisibility(disc ? View.GONE : View.VISIBLE);
        artBox.setBackground(disc ? null : new ArtGlow());
        artBox.setClipToOutline(!disc);
        artBox.setElevation(disc ? 0 : px(10));
        if (disc) {
            rosette.setThemeColors(tv.theme.light, tv.theme.gold);
            rosette.setSpinning(playing && !SaraMotion.driving() && SaraMotion.level() != SaraMotion.OFF);
        } else {
            rosette.setSpinning(false);
        }
        if (disc) {
            // nothing more: the disc is the art
        } else if (bmp != null) {
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.setImageBitmap(bmp);
        } else if (playing) {
            // 4.10.4-car: no cover: a sound wave in the station's own colours instead of an empty square.
            art.setImageDrawable(null);
        } else {
            art.setScaleType(ImageView.ScaleType.CENTER);
            int size = artBox.getLayoutParams() != null && artBox.getLayoutParams().width > 0 ? artBox.getLayoutParams().width : px(150);
            art.setImageDrawable(new DeckIcon(app || tv.quran.mode() == QuranPlayer.MODE_MUSIC ? DeckIcon.NOTE : (tv.quran.mode() == QuranPlayer.MODE_SURAH ? DeckIcon.BOOK : DeckIcon.RADIO),
                    0xD9FFFFFF, Math.round(size * 0.47f)));
        }
        boolean waving = !disc && bmp == null && playing;
        wave.setVisibility(waving ? View.VISIBLE : View.GONE);
        wave.setRunning(waving && !SaraMotion.driving() && SaraMotion.level() != SaraMotion.OFF);
        if (waving) {
            int[] tone = stationTone(app);
            if (tone != null) {
                artBox.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, tone));
            }
        }
        updateFavRow(app);
        // 4.10.0-car: the island shows a new track for a few seconds.
        String track = mTitle.getText() + "|" + mArtist.getText();
        if (playing && !track.equals(lastTrack)) {
            if (!lastTrack.isEmpty()) trackAt = System.currentTimeMillis();
            lastTrack = track;
        }
        // 4.10.0-car: «ألوان الغلاف»: the media card glows in the cover's own colour.
        // 4.10.6-car: and with no cover, in the colour of what plays: the Quran's gold, the station's own tone.
        if (mediaBox != null && !builtDriving) {
            int glow = 0;
            Object key = null;
            if (!disc && bmp != null) {
                key = bmp;
            } else if (disc && playing) {
                key = "disc";
                glow = SkyDay.mix(tv.theme.gold, 0xFF000000, 0.42f);
            } else if (!disc && playing) {
                int[] tone = stationTone(app);
                if (tone != null) {
                    key = "fm" + tone[0];
                    glow = SkyDay.luminance(tone[0]) > 0.45 ? SkyDay.mix(tone[0], 0xFF000000, 0.45f) : tone[0];
                }
            }
            if (key != null) {
                if (!key.equals(coverOf)) {
                    coverOf = key;
                    coverColor = bmp != null && key == bmp ? coverColor(bmp) : glow;
                    GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                            new int[]{(0xCC << 24) | (coverColor & 0xFFFFFF), (0x99 << 24) | (SkyDay.mix(coverColor, 0xFF000000, 0.55f) & 0xFFFFFF)});
                    g.setCornerRadius(px(R_CARD));
                    g.setStroke(Math.max(1, px(1)), 0x33FFFFFF);
                    mediaBox.setBackground(g);
                    mTitle.setTextColor(0xFFFFFFFF);
                    mArtist.setTextColor(0xD9FFFFFF);
                }
            } else if (coverOf != null) {
                coverOf = null;
                cardSkin(mediaBox);
                mTitle.setTextColor(ink);
                mArtist.setTextColor(sub);
            }
        }
        if (playIcon != null) {
            int size = playIcon.getLayoutParams() != null ? playIcon.getLayoutParams().width : px(72);
            playIcon.setImageDrawable(new DeckIcon(playing ? DeckIcon.PAUSE : DeckIcon.PLAY, accInk, Math.round(size * 0.4f)));
        }
        updateMediaProgress();
    }

    private void updateMediaProgress() {
        if (mBarFill == null) return;
        float f = -1f;
        if (showsApp()) {
            long d = np.duration();
            if (d > 0) f = np.position() / (float) d;
        } else {
            QuranPlayer q = tv.quran;
            int d = q.durationMs();
            if ((q.mode() == QuranPlayer.MODE_SURAH || q.mode() == QuranPlayer.MODE_MUSIC) && d > 0 && (q.isPlayingOrBuffering() || q.isPaused())) f = q.positionMs() / (float) d;
        }
        mBarTrack.setVisibility(f < 0 ? View.INVISIBLE : View.VISIBLE);
        if (f < 0) return;
        final float frac = Math.max(0f, Math.min(1f, f));
        int w = mBarTrack.getWidth();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mBarFill.getLayoutParams();
        int want = Math.round(w * frac);
        if (lp.width != want) {
            lp.width = want;
            mBarFill.setLayoutParams(lp);
        }
    }

    private static String nonEmpty(String s, String fallback) {
        return TextUtils.isEmpty(s) ? fallback : s;
    }

    private void mediaPlayPause() {
        if (showsApp()) np.playPause();
        else tv.quran.togglePlayPause();
        handler.postDelayed(this::updateMedia, 300L);
    }

    private void mediaStep(boolean next) {
        if (showsApp()) {
            if (next) np.next(); else np.previous();
        } else {
            tv.quran.skip(next);
        }
        handler.postDelayed(this::updateMedia, 300L);
    }

    private void openMediaSource() {
        if (showsApp()) {
            np.openSource(np.source());
        } else if (tv.quran.mode() == QuranPlayer.MODE_MUSIC) {
            tv.music.open();
        } else {
            tv.library.open(tv.quran.mode() == QuranPlayer.MODE_RADIO ? QuranLibrary.TAB_RADIOS : QuranLibrary.TAB_RECITERS);
        }
    }

    // ---------------------------------------------------------------- driving

    private void updateDrive() {
        if (speed == null) return;
        float kmh = tv.drive.kmh();
        SpannableStringBuilder s = new SpannableStringBuilder(L10n.local(String.valueOf(Math.round(kmh))));
        int n = s.length();
        s.append(" ").append(L10n.t("كم/س"));
        s.setSpan(new android.text.style.AbsoluteSizeSpan(px(20)), n, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(sub), n, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        speed.setText(s);
        TripStats st = TripService.stats(home);
        TripStats.Period p = st.trip;
        String km = String.format(java.util.Locale.US, "%.1f", p.km);
        long min = p.movingMs / 60000L;
        tripRow.setText(L10n.local(L10n.t("هذه الرحلة") + "   " + km + " " + L10n.t("كم") + " · " + min + " " + L10n.t("د")));

        List<DriveScreen.Destination> list = DriveScreen.destinations(home.prefs);
        DriveScreen.Destination target = null;
        for (DriveScreen.Destination d : list) {
            String n2 = d.name == null ? "" : d.name;
            if (n2.contains("البيت") || n2.contains("المنزل") || n2.toLowerCase(java.util.Locale.US).contains("home")) {
                target = d;
                break;
            }
        }
        if (target == null && !list.isEmpty()) target = list.get(0);
        if (target == null) {
            homeLabel.setText(L10n.t("إلى أين؟"));
            homeBig.setText(L10n.t("أضف وجهاتك"));
            homeRow.setText(L10n.t("حين تقف السيارة"));
            ((View) homeBig.getParent()).setOnClickListener(v -> tv.drive.openDestinations());
            return;
        }
        final DriveScreen.Destination t = target;
        homeLabel.setText(L10n.t("إلى") + " " + t.name);
        homeBig.setText(distance(Places.here(home.prefs), t));
        homeRow.setText(L10n.t("بخط مستقيم · المس للملاحة"));
        ((View) homeBig.getParent()).setOnClickListener(v -> tv.drive.navigateTo(t.lat, t.lng, t.name));
    }

    // ================================================================ 4.10.4-car: destinations, stations, wave

    private void updateDestRow() {
        if (destRow == null) return;
        destRow.removeAllViews();
        List<DriveScreen.Destination> list = DriveScreen.destinations(home.prefs);
        if (list.isEmpty()) {
            destRow.addView(destPill("📍  " + L10n.t("أضف وجهاتك: البيت والعمل"), v -> tv.drive.openDestinations()),
                    new LinearLayout.LayoutParams(-2, -1));
            return;
        }
        double[] here = Places.here(home.prefs);
        for (int i = 0; i < Math.min(3, list.size()); i++) {
            final DriveScreen.Destination d = list.get(i);
            String icon = d.name.contains(L10n.t("البيت")) || d.name.contains("بيت") ? "🏠" : d.name.contains("دوام") || d.name.contains("عمل") ? "💼" : "📍";
            String dist = distance(here, d);
            TextView t = destPill(icon + "  " + d.name + (dist.isEmpty() ? "" : "  ·  " + dist), v -> tv.drive.navigateTo(d.lat, d.lng, d.name));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
            if (i > 0) lp.setMarginStart(px(10));
            destRow.addView(t, lp);
        }
        TextView more = destPill("＋", v -> tv.drive.openDestinations());
        more.setContentDescription(L10n.t("إلى أين؟"));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(px(56), -1);
        ml.setMarginStart(px(10));
        destRow.addView(more, ml);
    }

    private TextView destPill(String label, View.OnClickListener click) {
        TextView t = text(label, 17, ink, true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMaxWidth(px(300));
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(18), 0, px(18), 0);
        glass(t, light ? 0x8CFFFFFF : 0x40101830);
        t.setClickable(true);
        t.setOnClickListener(click);
        CarUi.pressable(t, px(R_PILL));
        return t;
    }

    private static final String[] FAV_DEFAULT = {"saudia", "riyadh", "mbcfm", "khaleejiya"};

    /** Up to four stations (the favourites, else four well-known ones); the one playing wears a ring. */
    private void updateFavRow(boolean app) {
        if (favRow == null) return;
        QuranPlayer q = tv.quran;
        boolean show = !app && (q.mode() == QuranPlayer.MODE_FM || q.mode() == QuranPlayer.MODE_RADIO);
        if (!show) {
            favRow.setVisibility(View.GONE);
            favKey = null;
            return;
        }
        List<String> ids = new ArrayList<>();
        for (String id : q.fmFavorites()) if (RadioStations.byId(id) != null && ids.size() < 4) ids.add(id);
        for (String id : FAV_DEFAULT) if (ids.size() < 4 && !ids.contains(id) && RadioStations.byId(id) != null) ids.add(id);
        String current = q.mode() == QuranPlayer.MODE_FM ? q.fmId() : "";
        String key = ids + "|" + current + "|" + light;
        favRow.setVisibility(View.VISIBLE);
        if (key.equals(favKey)) return;
        favKey = key;
        favRow.removeAllViews();
        for (int i = 0; i < ids.size(); i++) {
            final String id = ids.get(i);
            RadioStations.Station st = RadioStations.byId(id);
            FrameLayout disc = new FrameLayout(home);
            int[] tone = RadioStations.COLORS[Math.max(0, Math.min(RadioStations.COLORS.length - 1, st.tab))];
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(light ? tone[0] : tone[1]);
            if (id.equals(current)) bg.setStroke(px(3), acc);
            disc.setBackground(bg);
            disc.setClipToOutline(true);
            disc.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            int logo = RadioStations.logo(home, id);
            if (logo != 0) {
                ImageView iv = new ImageView(home);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageResource(logo);
                int inset = id.equals(current) ? px(4) : 0;
                FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(-1, -1);
                il.setMargins(inset, inset, inset, inset);
                disc.addView(iv, il);
            } else {
                TextView l = text(st.shortName.substring(0, 1), 18, 0xFFFFFFFF, true);
                l.setGravity(Gravity.CENTER);
                disc.addView(l, new FrameLayout.LayoutParams(-1, -1));
            }
            disc.setContentDescription(st.name);
            disc.setClickable(true);
            disc.setOnClickListener(v -> {
                CarUi.squash(v);
                tv.quran.selectFm(id, true);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(48), px(48));
            if (i > 0) lp.setMarginStart(px(10));
            favRow.addView(disc, lp);
        }
    }

    /** The colours of the station playing (its group's pair), or null for the warm default glow. */
    private int[] stationTone(boolean app) {
        if (app || tv.quran.mode() != QuranPlayer.MODE_FM) return null;
        RadioStations.Station st = RadioStations.byId(tv.quran.fmId());
        if (st == null) return null;
        int[] t = RadioStations.COLORS[Math.max(0, Math.min(RadioStations.COLORS.length - 1, st.tab))];
        return new int[]{t[0], t[1]};
    }

    /** Seven soft bars that rise and fall like a voice; still (and drawn once) while driving or calm. */
    private static final class WaveView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();
        private boolean running;
        private long start = android.os.SystemClock.uptimeMillis();

        WaveView(android.content.Context c) {
            super(c);
            p.setColor(0xF2FFFFFF);
        }

        void setRunning(boolean on) {
            if (running == on) return;
            running = on;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0) return;
            int n = 7;
            float bw = w * 0.07f, gap = w * 0.045f;
            float total = n * bw + (n - 1) * gap;
            float x = (w - total) / 2f;
            double t = (android.os.SystemClock.uptimeMillis() - start) / 1000.0;
            for (int i = 0; i < n; i++) {
                double shape = 0.35 + 0.65 * Math.sin(Math.PI * (i + 0.5) / n); // taller in the middle
                double move = running ? 0.55 + 0.45 * Math.sin(t * (2.1 + i * 0.37) + i * 1.3) : 0.55;
                float bh = (float) (h * 0.62 * shape * move) + bw;
                bar.set(x, (h - bh) / 2f, x + bw, (h + bh) / 2f);
                c.drawRoundRect(bar, bw / 2f, bw / 2f, p);
                x += bw + gap;
            }
            if (running && isAttachedToWindow()) postInvalidateDelayed(40); // ~25 frames a second, on a small square
        }
    }

    // ================================================================ 4.10.0-car: the clock's styles

    static final String PREF_CLOCK = "clock_style";

    /** A span that sets a typeface (TypefaceSpan(Typeface) needs Android 9; the car boxes start at 8). */
    private static final class FaceSpan extends android.text.style.MetricAffectingSpan {
        private final Typeface face;

        FaceSpan(Typeface face) {
            this.face = face;
        }

        @Override
        public void updateDrawState(android.text.TextPaint p) {
            p.setTypeface(face);
            p.setFakeBoldText(false);
        }

        @Override
        public void updateMeasureState(android.text.TextPaint p) {
            p.setTypeface(face);
            p.setFakeBoldText(false);
        }
    }

    /**
     * classic: as before. duo: the hour heavy, the minutes thin. thin: all thin. auto: thin in the morning, regular by
     * day, heavy in the evening and at night.
     */
    private CharSequence clockText(String hm, long now) {
        String style = home.prefs.getString(PREF_CLOCK, tv.theme.scene ? "duo" : "classic");
        if ("classic".equals(style)) return hm;
        Typeface thin = Typeface.create("sans-serif-thin", Typeface.NORMAL);
        Typeface black = Typeface.create("sans-serif-black", Typeface.NORMAL);
        SpannableStringBuilder b = new SpannableStringBuilder(hm);
        int colon = hm.indexOf(':');
        if ("duo".equals(style) && colon > 0) {
            b.setSpan(new FaceSpan(black), 0, colon, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new FaceSpan(thin), colon, hm.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else if ("thin".equals(style)) {
            b.setSpan(new FaceSpan(thin), 0, hm.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else {
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            Typeface f = hour >= 5 && hour < 12 ? thin : hour < 17 ? Typeface.create("sans-serif-light", Typeface.NORMAL) : black;
            b.setSpan(new FaceSpan(f), 0, hm.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    // ================================================================ 4.10.0-car: the strip and the island

    /** A cover's colour: the average of its saturated pixels (a 24×24 sample), deepened so white words read on it. */
    static int coverColor(Bitmap b) {
        try {
            Bitmap s = Bitmap.createScaledBitmap(b, 24, 24, true);
            long r = 0, g = 0, bl = 0, n = 0;
            for (int y = 0; y < 24; y++) {
                for (int x = 0; x < 24; x++) {
                    int c = s.getPixel(x, y);
                    int cr = (c >> 16) & 0xFF, cg = (c >> 8) & 0xFF, cb = c & 0xFF;
                    int max = Math.max(cr, Math.max(cg, cb)), min = Math.min(cr, Math.min(cg, cb));
                    int weight = 1 + (max - min) / 16; // colourful pixels count more than greys
                    r += cr * weight;
                    g += cg * weight;
                    bl += cb * weight;
                    n += weight;
                }
            }
            int c = 0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (bl / n);
            return SkyDay.luminance(c) > 0.45 ? SkyDay.mix(c, 0xFF000000, 0.45f) : c;
        } catch (Exception e) {
            return 0xFF2C2366;
        }
    }

    private java.util.List<String> stripItems() {
        // 4.10.4-car: the heat and the prayer already have their place in the clock card: once, not twice.
        if (!home.prefs.getBoolean("strip_v4104", false)) {
            String old = home.prefs.getString(PREF_STRIP, null);
            android.content.SharedPreferences.Editor e = home.prefs.edit().putBoolean("strip_v4104", true);
            if (old != null) {
                StringBuilder kept = new StringBuilder();
                for (String k : old.split(",")) {
                    k = k.trim();
                    if (k.isEmpty() || k.equals("weather") || k.equals("prayer")) continue;
                    kept.append(kept.length() == 0 ? "" : ",").append(k);
                }
                e.putString(PREF_STRIP, kept.toString());
            }
            e.apply();
        }
        String saved = home.prefs.getString(PREF_STRIP, STRIP_DEFAULT);
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String k : saved.split(",")) {
            k = k.trim();
            if (k.isEmpty()) continue;
            if (live && !builtDriving && k.equals("place")) continue; // the destinations have their own buttons
            out.add(k);
        }
        return out;
    }

    private void chooseStrip() {
        final java.util.List<String> cur = stripItems();
        final boolean[] on = new boolean[STRIP_IDS.length];
        String[] names = new String[STRIP_IDS.length];
        for (int i = 0; i < on.length; i++) {
            on[i] = cur.contains(STRIP_IDS[i]);
            names[i] = L10n.t(STRIP_NAMES[i]);
        }
        new android.app.AlertDialog.Builder(home, MenuStyle.dialogTheme(home)).setTitle(L10n.t("الشريط العلوي"))
                .setMultiChoiceItems(names, on, (d, which, checked) -> on[which] = checked)
                .setPositiveButton(L10n.t("حفظ"), (d, w) -> {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < on.length; i++) if (on[i]) b.append(b.length() == 0 ? "" : ",").append(STRIP_IDS[i]);
                    home.prefs.edit().putString(PREF_STRIP, b.toString()).apply();
                    stripKey = null;
                    updateStrip();
                }).setNegativeButton(L10n.t("إلغاء"), null).show();
    }

    /** What the island has to say now, by priority: the next turn, a prayer within 15 minutes, a new track. */
    private String[] island(long now) {
        String nav = SaraMediaListener.navigation();
        if (!nav.isEmpty()) return new String[]{"↰", nav, "nav"};
        if (home.prefs.getBoolean("prayer_on", true)) {
            long[] next = Prayers.next(home.prefs, now);
            if (next[1] - now > 0 && next[1] - now <= 15 * 60000L) {
                return new String[]{"🕌", L10n.local(Prayers.nextText(home, home.prefs, now)), "prayer"};
            }
        }
        if (trackAt > 0 && now - trackAt < 8000L && !lastTrack.isEmpty()) {
            String[] p = lastTrack.split("\\|", 2);
            return new String[]{"♪", p[0] + (p.length > 1 && !p[1].isEmpty() ? " — " + p[1] : ""), "track"};
        }
        return null;
    }

    private void updateStrip() {
        if (strip == null) return;
        long now = System.currentTimeMillis();
        String[] isl = island(now);
        java.util.List<String> items = stripItems();
        // The key: the island's words, the chips' words; the strip is rebuilt only when it changes.
        StringBuilder key = new StringBuilder(isl == null ? "-" : isl[1]);
        java.util.List<Object[]> chips = new java.util.ArrayList<>();
        for (String id : items) {
            Object[] c = chip(id, now);
            if (c != null) {
                chips.add(c);
                key.append('|').append(c[0]);
            }
        }
        if (key.toString().equals(stripKey)) return;
        stripKey = key.toString();
        strip.removeAllViews();
        int room = isl == null ? 6 : 2;
        if (isl != null) {
            LinearLayout pill = row();
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding(px(6), px(4), px(18), px(4));
            pill.setBackground(round(0xF2000000, 0x33FFFFFF, px(R_PILL)));
            pill.setElevation(px(8));
            TextView ic = text(isl[0], 18, 0xFFFFFFFF, true);
            ic.setGravity(Gravity.CENTER);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor("nav".equals(isl[2]) ? 0xFF1E88FF : "prayer".equals(isl[2]) ? 0xFF2F8A62 : 0xFF8C3A64);
            ic.setBackground(dot);
            pill.addView(ic, new LinearLayout.LayoutParams(px(34), px(34)));
            TextView t = text(isl[1], 16, 0xFFFFFFFF, true);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setMaxWidth(px(420));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.setMarginStart(px(10));
            pill.addView(t, tl);
            if ("nav".equals(isl[2])) {
                pill.setClickable(true);
                pill.setOnClickListener(v -> tv.drive.openMaps());
            }
            strip.addView(pill, new LinearLayout.LayoutParams(-2, -1));
            pill.setScaleX(0.86f);
            pill.setScaleY(0.86f);
            pill.setAlpha(0f);
            pill.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f)).start();
        }
        for (int i = 0; i < chips.size() && i < room; i++) {
            Object[] c = chips.get(i);
            TextView t = text((String) c[0], 15, ink, true);
            t.setSingleLine(true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(px(14), 0, px(14), 0);
            glass(t, light ? 0x61FFFFFF : 0x1AFFFFFF);
            if (c[1] != null) {
                t.setClickable(true);
                t.setOnClickListener((View.OnClickListener) c[1]);
                CarUi.pressable(t, px(R_PILL));
            }
            t.setLongClickable(true);
            t.setOnLongClickListener(v -> {
                chooseStrip();
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
            lp.setMarginStart(px(8));
            strip.addView(t, lp);
        }
    }

    /** One glance: {words, click or null}, or null when it has nothing to show. */
    private Object[] chip(String id, long now) {
        switch (id) {
            case "weather": {
                Weather.Now w = Weather.cached(home.prefs);
                if (w == null) return null;
                return new Object[]{L10n.local(WeatherPage.emoji(w.code, CarBackdrops.isDayNow(home.prefs, now)) + " " + Math.round(w.temp) + "°"),
                        (View.OnClickListener) v -> WeatherPage.open(tv)};
            }
            case "prayer":
                if (!home.prefs.getBoolean("prayer_on", true)) return null;
                return new Object[]{"🕌 " + L10n.local(Prayers.nextText(home, home.prefs, now)), null};
            case "match": {
                List<Matches.Match> up = Matches.upcoming(home.prefs, Matches.cached(home.prefs), now, 1);
                if (up.isEmpty()) return null;
                final Matches.Match m = up.get(0);
                if (!m.live && m.time - now > 24 * 3600000L) return null;
                String w = m.live && !TextUtils.isEmpty(m.homeScore)
                        ? team(m.home) + " " + m.homeScore + "-" + m.awayScore + " " + team(m.away)
                        : team(m.home) + " · " + Prayers.timeText(home, home.prefs, m.time);
                return new Object[]{"⚽ " + L10n.local(w), (View.OnClickListener) v -> home.openMatch(m)};
            }
            case "place": {
                List<DriveScreen.Destination> list = DriveScreen.destinations(home.prefs);
                if (list.isEmpty()) return null;
                final DriveScreen.Destination d = list.get(0);
                return new Object[]{"🏠 " + d.name + " " + distance(Places.here(home.prefs), d),
                        (View.OnClickListener) v -> tv.drive.navigateTo(d.lat, d.lng, d.name)};
            }
            case "hijri":
                return new Object[]{"📅 " + L10n.local(HijriEvents.hijriLabel(now)), null};
            default:
                return null;
        }
    }

    // ================================================================ small makers

    private int s2Solid() {
        return light ? 0xFFF1ECE3 : s2;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(home);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setLayoutDirection(L10n.dir());
        return l;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(home);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutDirection(L10n.dir());
        return l;
    }

    private View gap(boolean vertical) {
        View g = new View(home);
        g.setLayoutParams(vertical ? new LinearLayout.LayoutParams(-1, px(16)) : new LinearLayout.LayoutParams(px(16), -1));
        return g;
    }

    private LinearLayout cardBox() {
        LinearLayout c = column();
        cardSkin(c);
        return c;
    }

    /** The card's own surface (also given back to the media card when its cover colour goes). */
    private void cardSkin(View c) {
        if (live && !builtDriving) {
            // 4.10.4-car: on the live scene the cards are the same frosted glass as the strip and the dock.
            c.setBackground(new LiquidGlass.Pane(c, backdrop(), light, card, px(R_CARD), px(14), false));
            LiquidGlass.Pane.shadow(c, px(R_CARD), px(8));
        } else {
            c.setBackground(round(card, line, px(R_CARD)));
            c.setElevation(light ? px(3) : 0);
        }
    }

    private LinearLayout tileBox() {
        LinearLayout c = cardBox();
        c.setPadding(px(22), px(20), px(22), px(20));
        c.setClickable(true);
        return c;
    }

    private GradientDrawable round(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (stroke != 0) g.setStroke(Math.max(1, px(1)), stroke);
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

    // ================================================================ drawables

    /** The art square when a source has no picture: a warm glow over the night blue, as in the mockup. */
    private static final class ArtGlow extends Drawable {
        private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            if (b.width() <= 0) return;
            base.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, 0xFF7A4B1F, 0xFF1F2A44, Shader.TileMode.CLAMP));
            c.drawRect(b, base);
            float r = b.width() * 0.8f;
            glow.setShader(new RadialGradient(b.left + b.width() * 0.3f, b.top + b.height() * 0.3f, r,
                    new int[]{0xFFE7B866, 0x00E7B866}, new float[]{0f, 0.7f}, Shader.TileMode.CLAMP));
            c.drawRect(b, glow);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private static final class DotDrawable extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;

        DotDrawable(int color, int size) {
            p.setColor(color);
            this.size = size;
        }

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            c.drawCircle(b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()) / 2f, p);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** The mockup's line icons (24-unit grid, 2-unit round strokes), drawn in code. */
    static final class DeckIcon extends Drawable {
        static final int NAV = 0, PHONE = 1, BOOK = 2, RADIO = 3, CAR = 4, APPS = 5, DOTS = 6, WIFI = 7, SUN = 8,
                MOON = 9, PLAY = 10, PAUSE = 11, PREV = 12, NEXT = 13, NOTE = 14, MIC = 15;
        private final int type;
        private final int size;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        DeckIcon(int type, int color, int size) {
            this.type = type;
            this.size = Math.max(1, size);
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(2f);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float s = Math.min(b.width(), b.height()) / 24f;
            if (s <= 0) return;
            c.save();
            c.translate(b.exactCenterX() - 12 * s, b.exactCenterY() - 12 * s);
            c.scale(s, s);
            // The play controls keep the mockup's left-to-right drawing in Arabic too.
            Path p = new Path();
            switch (type) {
                case NAV:
                    p.moveTo(12, 2); p.lineTo(4, 21); p.lineTo(12, 17); p.lineTo(20, 21); p.close();
                    c.drawPath(p, stroke);
                    break;
                case PHONE:
                    // 4.10.5-car: a cleaner handset (the classic outline: earpiece top left, mouthpiece bottom right).
                    p.moveTo(22, 16.92f); p.lineTo(22, 19.92f); p.quadTo(22, 22.05f, 19.82f, 21.92f);
                    p.quadTo(15.2f, 21.4f, 11.19f, 18.85f); p.quadTo(7.7f, 16.4f, 5.19f, 12.85f);
                    p.quadTo(2.9f, 9.3f, 2.12f, 4.18f); p.quadTo(2.0f, 2.0f, 4.11f, 2); p.lineTo(7.11f, 2);
                    p.quadTo(8.9f, 2.0f, 9.11f, 3.72f); p.quadTo(9.3f, 5.2f, 9.81f, 6.53f); p.quadTo(10.1f, 7.7f, 9.36f, 8.64f);
                    p.lineTo(8.09f, 9.91f); p.quadTo(10.4f, 13.6f, 14.09f, 15.91f); p.lineTo(15.36f, 14.64f);
                    p.quadTo(16.3f, 13.8f, 17.47f, 14.19f); p.quadTo(18.8f, 14.7f, 20.28f, 14.89f); p.quadTo(22, 15.2f, 22, 16.92f);
                    p.close();
                    c.drawPath(p, stroke);
                    break;
                case BOOK:
                    p.moveTo(4, 5); p.quadTo(4, 3, 6, 3); p.lineTo(19, 3); p.lineTo(19, 19); p.lineTo(6, 19);
                    p.quadTo(4, 19, 4, 21); p.close(); p.moveTo(4, 19); p.lineTo(4, 5);
                    c.drawPath(p, stroke);
                    break;
                case RADIO: {
                    c.drawCircle(12, 12, 2, stroke);
                    RectF r6 = new RectF(6, 6, 18, 18), r10 = new RectF(2, 2, 22, 22);
                    c.drawArc(r6, 135, 90, false, stroke);
                    c.drawArc(r6, -45, 90, false, stroke);
                    c.drawArc(r10, 135, 90, false, stroke);
                    c.drawArc(r10, -45, 90, false, stroke);
                    break;
                }
                case CAR:
                    p.moveTo(5, 16); p.lineTo(5, 11); p.lineTo(7, 6); p.lineTo(17, 6); p.lineTo(19, 11); p.lineTo(19, 16);
                    c.drawPath(p, stroke);
                    c.drawRoundRect(new RectF(3, 16, 21, 19), 0.5f, 0.5f, stroke);
                    c.drawCircle(7.5f, 13, 1.1f, fill);
                    c.drawCircle(16.5f, 13, 1.1f, fill);
                    break;
                case APPS:
                    c.drawRoundRect(new RectF(4, 4, 10, 10), 1.5f, 1.5f, stroke);
                    c.drawRoundRect(new RectF(14, 4, 20, 10), 1.5f, 1.5f, stroke);
                    c.drawRoundRect(new RectF(4, 14, 10, 20), 1.5f, 1.5f, stroke);
                    c.drawRoundRect(new RectF(14, 14, 20, 20), 1.5f, 1.5f, stroke);
                    break;
                case DOTS:
                    for (int y = 5; y <= 19; y += 7) for (int x = 5; x <= 19; x += 7) c.drawCircle(x, y, 1.6f, fill);
                    break;
                case MIC: {
                    android.graphics.RectF cap = new android.graphics.RectF(9, 3, 15, 15);
                    c.drawRoundRect(cap, 3, 3, stroke);
                    p.moveTo(6, 11.5f); p.quadTo(6, 18, 12, 18); p.quadTo(18, 18, 18, 11.5f);
                    p.moveTo(12, 18); p.lineTo(12, 21.5f);
                    c.drawPath(p, stroke);
                    break;
                }
                case WIFI:
                    p.moveTo(2, 9); p.quadTo(12, 1.5f, 22, 9);
                    p.moveTo(5, 12.5f); p.quadTo(12, 6.5f, 19, 12.5f);
                    p.moveTo(8.5f, 16); p.quadTo(12, 13.2f, 15.5f, 16);
                    c.drawPath(p, stroke);
                    c.drawCircle(12, 19.5f, 1.2f, fill);
                    break;
                case SUN:
                    c.drawCircle(12, 12, 4, stroke);
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI / 4 * i;
                        float cx = (float) Math.cos(a), cy = (float) Math.sin(a);
                        c.drawLine(12 + cx * 8, 12 + cy * 8, 12 + cx * 10, 12 + cy * 10, stroke);
                    }
                    break;
                case MOON: {
                    Path outer = new Path();
                    outer.addCircle(11, 13, 8, Path.Direction.CW);
                    Path bite = new Path();
                    bite.addCircle(16.5f, 8, 6.5f, Path.Direction.CW);
                    outer.op(bite, Path.Op.DIFFERENCE);
                    c.drawPath(outer, stroke);
                    break;
                }
                case PLAY:
                    p.moveTo(8, 5); p.lineTo(19, 12); p.lineTo(8, 19); p.close();
                    c.drawPath(p, fill);
                    break;
                case PAUSE:
                    c.drawRect(7, 5, 11, 19, fill);
                    c.drawRect(13, 5, 17, 19, fill);
                    break;
                case PREV:
                    c.drawRect(6, 6, 8, 18, fill);
                    p.moveTo(9.5f, 12); p.lineTo(18, 6); p.lineTo(18, 18); p.close();
                    c.drawPath(p, fill);
                    break;
                case NEXT:
                    c.drawRect(16, 6, 18, 18, fill);
                    p.moveTo(14.5f, 12); p.lineTo(6, 18); p.lineTo(6, 6); p.close();
                    c.drawPath(p, fill);
                    break;
                case NOTE:
                default:
                    p.moveTo(9, 18); p.lineTo(9, 5); p.lineTo(21, 3); p.lineTo(21, 16);
                    c.drawPath(p, stroke);
                    c.drawCircle(6, 18, 3, stroke);
                    c.drawCircle(18, 16, 3, stroke);
                    break;
            }
            c.restore();
        }

        @Override public void setAlpha(int a) { stroke.setAlpha(a); fill.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { stroke.setColorFilter(f); fill.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
