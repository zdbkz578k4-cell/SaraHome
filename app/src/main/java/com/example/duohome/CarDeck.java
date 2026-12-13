package com.example.duohome;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

/**
 * 5.0.0-car: the home, drawn again from nothing. Big plain cards for a glance from the driver's seat:
 * what plays (two thirds of the screen, its buttons large), the clock and the weather on the other side, and
 * one row of tabs. Light by day, sea blue by night; the media card takes the colour of what plays.
 */
final class CarDeck implements NowPlaying.Listener {

    final FrameLayout view;
    private final CarHome tv;
    private final HomeActivity home;
    final NowPlaying np;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private float u = 1f;
    private int builtW, builtH;
    private boolean builtDay;
    private boolean day = true;
    private boolean resumed;
    private int lastMinute = -1;

    // The colours of the moment (set by palette()).
    private int ink, sub;

    private TextView clock, ampm, date, temp, sky, wxIcon;
    private FrameLayout mediaBox;
    private TextView mSrc, mTitle, mSub;
    private ImageView art, playBtn;
    private LightRibbon ribbon;
    private View mDot;
    private FrameLayout artBox;
    private View barFill;
    private FrameLayout barTrack;
    private String mediaKey;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            if (ribbon != null) ribbon.setShown(!tv.standby.showing());
            int minute = (int) (System.currentTimeMillis() / 60000L);
            if (minute != lastMinute) refresh();
            else updateBar();
            handler.postDelayed(this, tv.standby.showing() ? 5000L : 1000L);
        }
    };

    CarDeck(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.np = new NowPlaying(home, home.prefs, this);
        view = new FrameLayout(home);
        view.setLayoutDirection(L10n.dir());
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != builtW || b - t != builtH) v.post(this::build);
        });
    }

    // ================================================================ life

    void resume() {
        resumed = true;
        np.start();
        if (ribbon != null) ribbon.setShown(true);
        if (isDay(home.prefs) != builtDay) build();
        refresh();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000L);
    }

    void pause() {
        resumed = false;
        if (ribbon != null) ribbon.setShown(false);
        handler.removeCallbacks(tick);
        np.stop();
    }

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

    /** Day from sunrise to sunset as the forecast last said; 6:00 to 18:00 when it has not said yet. */
    static boolean isDay(android.content.SharedPreferences prefs) {
        String mode = prefs.getString(CarBackdrops.PREF_DAY_NIGHT_MODE, "auto");
        if ("day".equals(mode)) return true;
        if ("night".equals(mode)) return false;
        return skyIsDay(prefs);
    }

    /** The real sky, whatever colours the screen was told to use. */
    static boolean skyIsDay(android.content.SharedPreferences prefs) {
        long at = prefs.getLong("sky_at", 0L); // the screenshot harness only
        long now = at > 0 ? at : System.currentTimeMillis();
        Weather.Now w = Weather.cached(prefs);
        if (at <= 0 && w != null && now - w.time < 3 * 3600_000L) return w.day;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int h = c.get(Calendar.HOUR_OF_DAY);
        return h >= 6 && h < 18;
    }

    // ================================================================ build

    private int px(float units) {
        return Math.round(units * u);
    }

    private void palette() {
        if (day) {
            ink = 0xFF0F172A;
            sub = 0xFF64748B;
        } else {
            ink = 0xFFFFFFFF;
            sub = 0xCCFFFFFF;
        }
    }

    void build() {
        int w = view.getWidth(), h = view.getHeight();
        if (w == 0 || h == 0) return;
        builtW = w;
        builtH = h;
        day = isDay(home.prefs);
        builtDay = day;
        u = Math.min(w / 1280f, h / 720f);
        palette();
        mediaKey = null;
        view.removeAllViews();
        view.setBackground(day ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFF3F6FA, 0xFFE6ECF3})
                : new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0B3B5C, 0xFF0E7490}));

        LinearLayout page = new LinearLayout(home);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(px(24), px(24), px(24), px(20));
        view.addView(page, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout stage = new LinearLayout(home);
        stage.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));

        // The start side (the right in Arabic): the clock over the weather.
        LinearLayout side = new LinearLayout(home);
        side.setOrientation(LinearLayout.VERTICAL);
        stage.addView(side, new LinearLayout.LayoutParams(px(440), -1));
        side.addView(clockCard(), new LinearLayout.LayoutParams(-1, 0, 330f));
        View gap = new View(home);
        side.addView(gap, new LinearLayout.LayoutParams(-1, px(16)));
        side.addView(weatherCard(), new LinearLayout.LayoutParams(-1, 0, 206f));

        View g2 = new View(home);
        stage.addView(g2, new LinearLayout.LayoutParams(px(16), -1));
        stage.addView(mediaCard(), new LinearLayout.LayoutParams(0, -1, 1f));

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, px(104));
        tLp.topMargin = px(20);
        page.addView(tabs(), tLp);

        refresh();
    }

    private GradientDrawable fill(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        return g;
    }

    private GradientDrawable gradient(int a, int b, float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(px(radius));
        return g;
    }

    private void card(View v, GradientDrawable bg, boolean shadow) {
        v.setBackground(bg);
        v.setClipToOutline(true);
        v.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        if (shadow) v.setElevation(px(day ? 6 : 2));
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

    // ---------------------------------------------------------------- the clock

    private View clockCard() {
        FrameLayout c = new FrameLayout(home);
        int cInk = day ? ink : 0xFFFFFFFF;
        card(c, day ? fill(0xFFFFFFFF, 32) : gradient(0xFF14B8A6, 0xFF0F766E, 32), true);
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(38), px(34), px(38), px(30));
        date = text("", 20, day ? sub : 0xD9FFFFFF, false);
        col.addView(date, new LinearLayout.LayoutParams(-1, -2));
        clock = text("", 122, cInk, true);
        clock.setTextDirection(View.TEXT_DIRECTION_LTR);
        clock.setGravity(L10n.startGravity() | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, 0, 1f);
        col.addView(clock, cl);
        ampm = text("", 30, day ? sub : 0xB3FFFFFF, false);
        col.addView(ampm, new LinearLayout.LayoutParams(-1, -2));
        c.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // The quick menu (files from the phone, memory, settings) behind three dots in the corner.
        ImageView dots = new ImageView(home);
        dots.setScaleType(ImageView.ScaleType.CENTER);
        dots.setImageDrawable(new DeckIcon(DeckIcon.DOTS, day ? sub : 0xE6FFFFFF, px(26)));
        dots.setBackground(fill(day ? 0x0F0F172A : 0x26FFFFFF, 999));
        dots.setContentDescription(L10n.t("القائمة السريعة"));
        dots.setClickable(true);
        dots.setOnClickListener(v -> {
            CarUi.squash(v);
            tv.openQuickMenu();
        });
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(px(56), px(56), Gravity.TOP | Gravity.END);
        dl.topMargin = px(22);
        dl.setMarginEnd(px(22));
        c.addView(dots, dl);
        c.setClickable(true);
        c.setOnClickListener(v -> tv.standby.show());
        return c;
    }

    // ---------------------------------------------------------------- the weather

    private View weatherCard() {
        LinearLayout c = new LinearLayout(home);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(34), px(20), px(34), px(20));
        int wInk = day ? 0xFF0C2A43 : 0xFF3B2A00;
        card(c, day ? gradient(0xFF7DD3FC, 0xFF38BDF8, 32) : gradient(0xFFFACC15, 0xFFEAB308, 32), true);
        wxIcon = text("", 76, wInk, false);
        wxIcon.setGravity(Gravity.CENTER);
        c.addView(wxIcon, new LinearLayout.LayoutParams(px(110), -2));
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, -2, 1f);
        colLp.setMarginStart(px(18));
        c.addView(col, colLp);
        temp = text("", 64, wInk, true);
        col.addView(temp, new LinearLayout.LayoutParams(-1, -2));
        sky = text("", 19, (wInk & 0xFFFFFF) | 0xC0000000, false);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = px(10);
        col.addView(sky, sl);
        c.setContentDescription(L10n.t("الطقس"));
        c.setClickable(true);
        c.setOnClickListener(v -> WeatherPage.open(tv));
        return c;
    }

    // ---------------------------------------------------------------- what plays

    private View mediaCard() {
        // 5.1.0-car: a dark screen with a coloured light wave, whatever the hour; the wave takes the colours of what plays.
        FrameLayout c = new FrameLayout(home);
        mediaBox = c;
        card(c, gradient(0xFF140A1F, 0xFF05060B, 32), true);

        ribbon = new LightRibbon(home);
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(-1, -1);
        rl.topMargin = px(150);
        rl.bottomMargin = px(130);
        c.addView(ribbon, rl);

        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(36), px(32), px(36), px(28));
        c.addView(col, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(home);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));
        artBox = new FrameLayout(home);
        artBox.setBackground(fill(0x26FFFFFF, 24));
        artBox.setClipToOutline(true);
        artBox.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        art = new ImageView(home);
        artBox.addView(art, new FrameLayout.LayoutParams(-1, -1));
        head.addView(artBox, new LinearLayout.LayoutParams(px(112), px(112)));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.setMarginStart(px(26));
        head.addView(words, wl);

        // The source and its state in a small pill, a coloured dot first.
        LinearLayout pill = new LinearLayout(home);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(px(14), px(7), px(16), px(7));
        pill.setBackground(fill(0x1FFFFFFF, 999));
        mDot = new View(home);
        mDot.setBackground(fill(0xFFF472B6, 999));
        pill.addView(mDot, new LinearLayout.LayoutParams(px(10), px(10)));
        mSrc = text("", 17, 0xE6FFFFFF, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.setMarginStart(px(10));
        pill.addView(mSrc, sp);
        words.addView(pill, new LinearLayout.LayoutParams(-2, -2));
        mTitle = text("", 40, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = px(12);
        words.addView(mTitle, tl);
        mSub = text("", 22, 0xB3FFFFFF, false);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.topMargin = px(8);
        words.addView(mSub, ml);
        head.setClickable(true);
        head.setOnClickListener(v -> openMediaSource());

        col.addView(new View(home), new LinearLayout.LayoutParams(-1, 0, 1f));

        barTrack = new FrameLayout(home);
        barTrack.setBackground(fill(0x26FFFFFF, 999));
        barFill = new View(home);
        barFill.setBackground(fill(0xFFFFFFFF, 999));
        barTrack.addView(barFill, new FrameLayout.LayoutParams(0, -1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, px(6));
        bl.bottomMargin = px(18);
        col.addView(barTrack, bl);

        LinearLayout ctl = new LinearLayout(home);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER);
        col.addView(ctl, new LinearLayout.LayoutParams(-1, px(104)));
        ctl.addView(roundBtn(DeckIcon.PREV, 80, false, L10n.t("السابق"), v -> mediaStep(false)));
        playBtn = roundBtn(DeckIcon.PLAY, 104, true, L10n.t("تشغيل أو إيقاف"), v -> mediaPlayPause());
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(104), px(104));
        pl.setMarginStart(px(44));
        pl.setMarginEnd(px(44));
        ctl.addView(playBtn, pl);
        ctl.addView(roundBtn(DeckIcon.NEXT, 80, false, L10n.t("التالي"), v -> mediaStep(true)));
        ribbon.setShown(resumed);
        return c;
    }

    private ImageView roundBtn(int icon, int size, boolean main, String desc, View.OnClickListener click) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new DeckIcon(icon, main ? 0xFF1F2937 : 0xFFFFFFFF, px(size * 0.38f)));
        GradientDrawable bg = fill(main ? 0xFFFFFFFF : 0x1FFFFFFF, 999);
        if (!main) bg.setStroke(Math.max(1, px(1.5f)), 0x33FFFFFF);
        b.setBackground(bg);
        if (main) b.setElevation(px(8));
        b.setContentDescription(desc);
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        if (!main) b.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        return b;
    }

    // ---------------------------------------------------------------- the tabs

    private View tabs() {
        LinearLayout bar = new LinearLayout(home);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        tab(bar, DeckIcon.PHONE, L10n.t("الهاتف"), false, v -> openPhone());
        tab(bar, DeckIcon.BOOK, L10n.t("القرآن"), false, v -> tv.library.open(QuranLibrary.TAB_RECITERS));
        tab(bar, DeckIcon.RADIO, L10n.t("الإذاعة"), false, v -> RadioPage.open(tv));
        tab(bar, DeckIcon.APPS, L10n.t("التطبيقات"), false, v -> tv.openAllApps());
        tab(bar, DeckIcon.NAV, L10n.t("الخرائط"), true, v -> openMaps());
        return bar;
    }

    private void tab(LinearLayout bar, int icon, String label, boolean maps, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(home);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        int fg = maps || !day ? 0xFFFFFFFF : ink;
        GradientDrawable bg;
        if (maps) bg = fill(day ? 0xFF2563EB : 0xFFF97316, 28);
        else if (day) bg = fill(0xFFFFFFFF, 28);
        else {
            bg = fill(0x1FFFFFFF, 28);
            bg.setStroke(Math.max(1, px(1)), 0x33FFFFFF);
        }
        card(b, bg, day || maps);
        ImageView iv = new ImageView(home);
        iv.setImageDrawable(new DeckIcon(icon, fg, px(32)));
        b.addView(iv, new LinearLayout.LayoutParams(px(32), px(32)));
        TextView t = text(label, 20, fg, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.topMargin = px(8);
        b.addView(t, tl);
        b.setContentDescription(label);
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, maps ? 1.4f : 1f);
        if (bar.getChildCount() > 0) lp.setMarginStart(px(14));
        bar.addView(b, lp);
    }

    private void start(Intent intent, String fallback) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            home.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            L10n.toast(home, fallback, Toast.LENGTH_SHORT).show();
        }
    }

    void openPhone() {
        start(new Intent(Intent.ACTION_DIAL), L10n.t("لا يوجد تطبيق هاتف في العلبة"));
    }

    /** The nearest of a kind, searched by the maps app around the car. */
    void nearby(String what) {
        start(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(what))), L10n.t("لا يوجد تطبيق خرائط في العلبة"));
    }

    void openMaps() {
        Intent maps = home.getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
        start(maps != null ? maps : new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")), L10n.t("لا يوجد تطبيق خرائط في العلبة"));
    }

    // ================================================================ refresh

    void refresh() {
        if (clock == null) return;
        if (isDay(home.prefs) != builtDay) {
            build();
            return;
        }
        lastMinute = (int) (System.currentTimeMillis() / 60000L);
        long at = home.prefs.getLong("sky_at", 0L);
        Date now = new Date(at > 0 ? at : System.currentTimeMillis());
        clock.setText(L10n.local(new SimpleDateFormat("h:mm", java.util.Locale.US).format(now)));
        Calendar c = Calendar.getInstance();
        c.setTime(now);
        ampm.setText(c.get(Calendar.AM_PM) == Calendar.AM ? L10n.t("صباحًا") : L10n.t("مساءً"));
        date.setText(L10n.local(new SimpleDateFormat("EEEE d MMMM", L10n.locale()).format(now)));
        updateWeather();
        updateMedia();
    }

    private void updateWeather() {
        Weather.Now w = Weather.cached(home.prefs);
        if (w == null) {
            wxIcon.setText("☁");
            temp.setText("--°");
            sky.setText(L10n.t("الطقس بلا اتصال"));
            return;
        }
        wxIcon.setText(WeatherPage.emoji(w.code, skyIsDay(home.prefs)));
        temp.setText(L10n.local(Math.round(w.temp) + "°"));
        sky.setText(L10n.local(sky(w.code) + " · " + L10n.t("العظمى") + " " + Math.round(w.max)
                + " · " + L10n.t("الصغرى") + " " + Math.round(w.min)));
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

    /** True: an app or an outside source (its session); false: the launcher's own player. */
    private boolean showsApp() {
        if (!np.has()) return false;
        if (np.playing()) return true;
        QuranPlayer q = tv.quran;
        return !(q.isPlayingOrBuffering() || q.isPaused());
    }

    /** What plays now (for the standby screen), or null. */
    String playingTitle() {
        if (showsApp()) return np.playing() ? nonEmpty(np.title(), "") : null;
        QuranPlayer q = tv.quran;
        return q.isPlayingOrBuffering() ? L10n.local(q.currentTitle()) : null;
    }

    private static String nonEmpty(String s, String fallback) {
        return TextUtils.isEmpty(s) ? fallback : s;
    }

    private void updateMedia() {
        if (mTitle == null) return;
        boolean app = showsApp();
        boolean playing;
        Bitmap bmp = null;
        QuranPlayer q = tv.quran;
        int mode = q.mode();
        String src;
        if (app) {
            playing = np.playing();
            src = np.label(np.source());
            mTitle.setText(nonEmpty(np.title(), src));
            mSub.setText(nonEmpty(np.artist(), ""));
            bmp = np.art();
        } else {
            playing = q.isPlayingOrBuffering();
            src = mode == QuranPlayer.MODE_FM ? L10n.t("الإذاعة") : L10n.t("القرآن الكريم");
            mTitle.setText(L10n.local(q.currentTitle()));
            mSub.setText(L10n.local(q.currentSubtitle()));
        }
        mSrc.setText(src + "  ·  " + (playing ? L10n.t("يُشغَّل الآن") : (app || q.isPaused()) ? L10n.t("متوقف") : L10n.t("جاهز")));
        playBtn.setImageDrawable(new DeckIcon(playing ? DeckIcon.PAUSE : DeckIcon.PLAY, 0xFF111827, px(104 * 0.38f)));
        ribbon.setMoving(playing);

        // The wave's colours: the cover's, the station's, the Quran's gold, or pink and violet.
        int base;
        int[] wave;
        String key;
        int logo = 0;
        if (bmp != null) {
            base = HomeColors.cover(bmp);
            wave = HomeColors.triad(base);
            key = "cover" + System.identityHashCode(bmp);
        } else if (!app && mode == QuranPlayer.MODE_FM && RadioStations.byId(q.fmId()) != null) {
            RadioStations.Station st = RadioStations.byId(q.fmId());
            int[] t = RadioStations.COLORS[Math.max(0, Math.min(RadioStations.COLORS.length - 1, st.tab))];
            base = HomeColors.deepen(t[0]);
            wave = HomeColors.triad(base);
            logo = RadioStations.logo(home, q.fmId());
            key = "fm" + q.fmId();
        } else if (!app && (mode == QuranPlayer.MODE_RADIO || mode == QuranPlayer.MODE_SURAH)) {
            base = 0xFFD99A2B;
            wave = new int[]{0xFFFFE29A, 0xFFF59E0B, 0xFFEA580C};
            key = "quran";
        } else {
            base = 0xFFA855F7;
            wave = new int[]{0xFFF472B6, 0xFFA855F7, 0xFF3B82F6};
            key = "plain" + mode + app;
        }
        if (!key.equals(mediaKey)) {
            mediaKey = key;
            mediaBox.setBackground(gradient(HomeColors.mix(base, 0xFF05060B, 0.80f), HomeColors.mix(base, 0xFF05060B, 0.94f), 32));
            ribbon.setColors(wave[0], wave[1], wave[2]);
            mDot.setBackground(fill(wave[0], 999));
            GradientDrawable bf = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{wave[2], wave[1], wave[0]});
            bf.setCornerRadius(px(999));
            barFill.setBackground(bf);
            if (bmp != null) {
                art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                art.setImageBitmap(bmp);
                artBox.setBackground(fill(0x26FFFFFF, 24));
            } else if (logo != 0) {
                art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                art.setImageResource(logo);
                artBox.setBackground(fill(0xFFFFFFFF, 24));
            } else {
                art.setScaleType(ImageView.ScaleType.CENTER);
                int icon = key.equals("quran") ? DeckIcon.BOOK : mode == QuranPlayer.MODE_FM ? DeckIcon.RADIO : DeckIcon.NOTE;
                art.setImageDrawable(new DeckIcon(icon, 0xFFFFFFFF, px(50)));
                artBox.setBackground(gradient(wave[1], wave[2], 24));
            }
        } else if (bmp != null) {
            art.setImageBitmap(bmp);
        }
        updateBar();
    }

    private void updateBar() {
        if (barFill == null) return;
        float f = -1f;
        if (showsApp()) {
            long d = np.duration();
            if (d > 0) f = np.position() / (float) d;
        } else {
            QuranPlayer q = tv.quran;
            int d = q.durationMs();
            if (q.mode() == QuranPlayer.MODE_SURAH && d > 0 && (q.isPlayingOrBuffering() || q.isPaused())) f = q.positionMs() / (float) d;
        }
        barTrack.setVisibility(f < 0 ? View.INVISIBLE : View.VISIBLE);
        if (f < 0) return;
        int w = barTrack.getWidth();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) barFill.getLayoutParams();
        int want = Math.round(w * Math.max(0f, Math.min(1f, f)));
        if (lp.width != want) {
            lp.width = want;
            barFill.setLayoutParams(lp);
        }
    }

    private void mediaPlayPause() {
        if (showsApp()) np.playPause();
        else tv.quran.togglePlayPause();
        handler.postDelayed(this::updateMedia, 300L);
    }

    private void mediaStep(boolean next) {
        if (showsApp()) {
            if (next) np.next();
            else np.previous();
        } else {
            tv.quran.skip(next);
        }
        handler.postDelayed(this::updateMedia, 300L);
    }

    private void openMediaSource() {
        if (showsApp()) {
            np.openSource(np.source());
        } else if (tv.quran.mode() == QuranPlayer.MODE_FM) {
            RadioPage.open(tv);
        } else {
            tv.library.open(QuranLibrary.TAB_RECITERS);
        }
    }

    /** Small colour helpers for the cards. */
    static final class HomeColors {
        static int mix(int a, int b, float t) {
            int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
        }

        static double luminance(int c) {
            return (0.299 * ((c >> 16) & 0xFF) + 0.587 * ((c >> 8) & 0xFF) + 0.114 * (c & 0xFF)) / 255.0;
        }

        /** Three bright neighbours of one colour for the light wave: itself lit up, and its hue turned each way. */
        static int[] triad(int c) {
            float[] hsv = new float[3];
            Color.colorToHSV(c, hsv);
            float sat = Math.max(0.55f, Math.min(0.9f, hsv[1] + 0.2f));
            int[] out = new int[3];
            float[] turn = {0f, 38f, -42f};
            float[] val = {1f, 0.95f, 0.9f};
            for (int i = 0; i < 3; i++) {
                out[i] = Color.HSVToColor(new float[]{(hsv[0] + turn[i] + 360f) % 360f, i == 0 ? sat * 0.8f : sat, val[i]});
            }
            return out;
        }

        /** Dark enough for white words. */
        static int deepen(int c) {
            return luminance(c) > 0.5 ? mix(c, 0xFF000000, 0.4f) : c | 0xFF000000;
        }

        /** A cover's colour: the average of its colourful pixels (a 24×24 sample), deepened for white words. */
        static int cover(Bitmap b) {
            try {
                Bitmap s = Bitmap.createScaledBitmap(b, 24, 24, true);
                long r = 0, g = 0, bl = 0, n = 0;
                for (int y = 0; y < 24; y++) {
                    for (int x = 0; x < 24; x++) {
                        int c = s.getPixel(x, y);
                        int cr = Color.red(c), cg = Color.green(c), cb = Color.blue(c);
                        int weight = 1 + (Math.max(cr, Math.max(cg, cb)) - Math.min(cr, Math.min(cg, cb))) / 16;
                        r += cr * weight;
                        g += cg * weight;
                        bl += cb * weight;
                        n += weight;
                    }
                }
                return deepen(0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (bl / n));
            } catch (Exception e) {
                return 0xFF6D28D9;
            }
        }
    }
}
