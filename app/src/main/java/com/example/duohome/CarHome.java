package com.example.duohome;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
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
    final HomeActivity home;
    final FrameLayout view;
    final float scale;

    CarBackdrops.Theme theme;

    /** The height of the home in design units (the windows are sized from it). */
    static final float LAYOUT_HEIGHT = 392f;
    final QuranPlayer quran;

    /** The radio stations' page while it is open, kept in step with the player. */
    final RadioPage radioPage;
    /** The sound files of the drive, the card and the box, and their page. */
    final SoundFiles sounds;
    final FilesPage filesPage;
    /** 5.8.0-car: the settings, a page of the home. */
    final SettingsPage settingsPage;
    /** 5.8.0-car: the matches: a line in the sources' card and a page by dates. */
    final Matches matches;
    final LeagueTables tables;
    final MatchesPage matchesPage;
    final QuranLibrary library;
    /** The passengers' screen on a second display. */
    final RearScreen rear;
    final Widgets widgets = new Widgets(this);
    final RamCleaner ram = new RamCleaner(this);
    /** 5.6.0-car: «تطوير العلبة»: what no screen of the box offers, over a link to the box itself. */
    final BoxPage boxPage;
    final AppsPage appsPage = new AppsPage(this);
    /** 5.9.0-car: «إلى أين؟», over the live map. */
    final SearchPage searchPage;
    /** 5.5.0-car: YouTube's page, opened from the video card. */
    final TubePage tubePage = new TubePage(this);
    /** 4.10.1-car: «استقبال الملفات» from a phone over Wi-Fi or its hotspot. */
    final FileDrop files = new FileDrop(this);
    private boolean showing;

    private boolean cityPromptScheduled;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            home.refreshLocation(false);
            refreshInfo();
            home.refreshWeather(false);
            long now = System.currentTimeMillis();
            handler.postDelayed(this, 60000L - now % 60000L + 50L);
        }
    };

    /** 5.0.0-car: the home drawn from nothing (CarDeck). */
    CarDeck deck;
    /** The live map behind the home; null where it cannot be drawn. */
    MapBackdrop map;

    CarHome(HomeActivity home) {
        this.home = home;
        this.boxPage = new BoxPage(this);
        this.searchPage = new SearchPage(this);
        this.quran = new QuranPlayer(home, home.prefs);
        this.library = new QuranLibrary(this);
        this.radioPage = new RadioPage(this);
        this.sounds = new SoundFiles(home, this::soundFilesChanged);
        quran.setFiles(sounds);
        this.filesPage = new FilesPage(this);
        this.settingsPage = new SettingsPage(this);
        this.matchesPage = new MatchesPage(this);
        this.matches = new Matches(home, this::matchesChanged, new GoalBanner(this)::show);
        this.tables = new LeagueTables(home.getApplicationContext(), this.matchesPage::refresh);
        this.rear = new RearScreen(this);
        this.theme = CarBackdrops.now(home.prefs);
        if (!home.prefs.getBoolean("car_v500_cleanup", false)) {
            // 5.0.0-car: the prayer times, the car's pages, the drivers, the drive screen, the news and the sport
            // are gone: forget what they kept.
            SharedPreferences.Editor ed = home.prefs.edit().putBoolean("car_v500_cleanup", true);
            for (String k : home.prefs.getAll().keySet()) {
                if ((k.startsWith("prayer_") && !k.equals("prayer_city") && !k.equals("prayer_gps")) || k.startsWith("news_") || k.startsWith("matches") || k.startsWith("table_")
                        || k.startsWith("trip_") || k.startsWith("fuel_") || k.startsWith("care_") || k.startsWith("park_")
                        || k.startsWith("valet") || k.startsWith("profile") || k.startsWith("reminder") || k.startsWith("drive_")
                        || k.startsWith("sport") || k.startsWith("strip") || k.equals("tv_backdrop_id")) {
                    ed.remove(k);
                }
            }
            ed.apply();
        }

        Configuration config = home.getResources().getConfiguration();
        float widthDp = config.screenWidthDp > 0 ? config.screenWidthDp : 960f;
        float heightDp = config.screenHeightDp > 0 ? config.screenHeightDp : 540f;
        scale = Math.max(0.7f, Math.min(3f, Math.min(widthDp / 960f, heightDp / LAYOUT_HEIGHT)));
        // The windows (lists, pages, «التطبيقات») keep the size they had with the dock.
        dialogScale = Math.max(0.7f, Math.min(3f, Math.min(widthDp / 960f, heightDp / 540f)));

        view = new FrameLayout(home);
        view.setClipChildren(false);

        quran.setListener(() -> {
            if (deck != null) deck.mediaChanged();
            library.refresh();
            radioPage.refresh();
            filesPage.refresh();
        });

        map = MapBackdrop.create(home);
        if (map != null) {
            view.addView(map.view, 0, new FrameLayout.LayoutParams(-1, -1));
            map.setSearch(searchPage::open);
        }
        deck = new CarDeck(this);
        view.addView(deck.view, new FrameLayout.LayoutParams(-1, -1));
        applyBackdropTheme();
        view.post(boxPage::unanswered);
        sounds.start();
    }

    private void matchesChanged() {
        deck.matchesChanged();
        matchesPage.refresh();
    }

    /** A sound file came or went (a card, a drive, a folder): the player first, then what shows them. */
    private void soundFilesChanged() {
        quran.filesChanged();
        deck.mediaChanged();
        filesPage.filesChanged();
    }

    /** The box's apps in the driver's order (the home's dock shows the first ones). */
    List<HomeActivity.AppEntry> orderedApps() {
        return deduplicate(home.tvApps());
    }

    /** «كل التطبيقات»: every app on the box. */
    void openAllApps() {
        appsPage.open();
    }

    /** «اجعله الأول»: the app goes to the front of the order (and of the bottom bar). */
    void moveAppFirst(HomeActivity.AppEntry entry) {
        ArrayList<HomeActivity.AppEntry> order = new ArrayList<>(orderedApps());
        order.remove(entry);
        order.add(0, entry);
        saveCurrentAppOrder(order);
        appsChanged();
    }

    // ---------------------------------------------------------------- Keys: the steering wheel's media keys

    /**
     * 4.8.6-car: the steering wheel's (and the car's media screen's) media keys play the Quran card. The TV edition's
     * arrows, OK and menu key (remote and keyboard navigation) are gone: the car home is used by touch.
     */
    boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        int action = e.getAction();
        int repeat = e.getRepeatCount();

        // Media keys (steering wheel, the car's media screen) control Quran Radio/Surah playback directly
        if (action == KeyEvent.ACTION_DOWN && repeat == 0) {
            // 5.4.0-car: while the card's video plays (or was paused by hand), the wheel's play / pause are its.
            if ((code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY
                    || code == KeyEvent.KEYCODE_MEDIA_PAUSE) && deck != null
                    && deck.video.ownsKeys(quran.isPlayingOrBuffering() || deck.np.playing())) {
                deck.video.key(code);
                return true;
            }
            // While another app's sound is heard, the wheel's play / pause / stop are that app's.
            if ((code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY
                    || code == KeyEvent.KEYCODE_MEDIA_PAUSE || code == KeyEvent.KEYCODE_MEDIA_STOP)
                    && deck != null && deck.appHasWheel()) {
                deck.appKey(code);
                return true;
            }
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
            // 5.3.1-car: the wheel's next / previous do what the dial's buttons do (5.0.0 kept the key but lost the
            // step, so the wheel did nothing while the home was in front).
            if (code == KeyEvent.KEYCODE_MEDIA_NEXT || code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                boolean next = code == KeyEvent.KEYCODE_MEDIA_NEXT;
                if (deck != null) deck.wheelStep(next);
                else quran.skip(next);
                return true;
            }
            // 4.8.2-car: the wheel's fast-forward / rewind move a surah by 10 s. Allowed while moving, unlike the
            // on-screen bar and buttons: the hands stay on the wheel and the eyes on the road.
            if (code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD
                    || code == KeyEvent.KEYCODE_MEDIA_REWIND || code == KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD) {
                boolean ahead = code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD;
                if (quran.stepBy((ahead ? 1 : -1) * 10)) return true;
            }
        }

        return false;
    }

    interface IntPick {
        void pick(int index);
    }

    /**
     * Every list menu of the home (the quick menu, the city, the backdrop, the recent apps ...). 4.8.6-car: its look
     * follows the backdrop ({@link MenuStyle}); rows share one size (56 tall at least); a long list (over
     * six rows) is laid in two columns so it shows whole without scrolling; the panel's width follows the screen.
     */
    void showListDialog(String dialogTitle, String[] items, int checkedIndex,
                                  String cancelLabel, final Runnable onCancel, final IntPick onPick) {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        MenuStyle.setDark(!theme.light);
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
        final int idleText = MenuStyle.c(0xFFF5F7FF);
        final int pickText = MenuStyle.c(0xFFFFD27A);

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
            itemView.setClickable(true);

            final GradientDrawable idleBg = new GradientDrawable();
            idleBg.setColor(MenuStyle.c(isChecked ? 0x1EFFD27A : 0x10FFFFFF));
            idleBg.setCornerRadius(dpx(MenuStyle.ROW_RADIUS));
            idleBg.setStroke(Math.max(1, dpx(1)), MenuStyle.c(isChecked ? 0x44FFD27A : 0x14FFFFFF));

            // A touch shows at once (ripple).
            final android.graphics.drawable.Drawable idleFace = new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(MenuStyle.c(0x55FFD27A)), idleBg, null);
            itemView.setBackground(idleFace);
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

        if (cancelLabel != null) {
            final TextView cancelBtn = dtext(cancelLabel, MenuStyle.ROW, MenuStyle.c(0xFFB0BDD6), 700);
            cancelBtn.setGravity(Gravity.CENTER);
            cancelBtn.setPadding(dpx(26), dpx(10), dpx(26), dpx(10));
            cancelBtn.setMinHeight(dpx(MenuStyle.ROW_MIN_H - 6));
            cancelBtn.setMinWidth(dpx(140));
            cancelBtn.setClickable(true);
            final GradientDrawable cIdle = new GradientDrawable();
            cIdle.setColor(MenuStyle.c(0x14FFFFFF));
            cIdle.setCornerRadius(dpx(MenuStyle.ROW_RADIUS));
            final android.graphics.drawable.Drawable cIdleFace = new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(MenuStyle.c(0x55FFD27A)), cIdle, null);
            cancelBtn.setBackground(cIdleFace);
            cancelBtn.setOnClickListener(v -> {
                dialog.dismiss();
                if (onCancel != null) onCancel.run();
            });
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
            cLp.gravity = Gravity.END;
            cLp.topMargin = dpx(10);
            root.addView(cancelBtn, cLp);
        }
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(panelW, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    void openQuickMenu() {
        // 5.1.0-car: big tiles with a coloured icon each, in the home's own day or night colours.
        boolean light = theme.light;
        Object[][] tiles = {
                {light ? DeckIcon.MOON : DeckIcon.SUN, L10n.t(light ? "الوضع الليلي" : "الوضع النهاري"), 0xFFF59E0B, (Runnable) this::toggleDayNight},
                {DeckIcon.DOWNLOAD, L10n.t("استقبال ملفات"), 0xFF22C55E, (Runnable) files::open},
                {DeckIcon.NOTE, L10n.t("ملفات الصوت"), 0xFFA855F7, (Runnable) filesPage::open},
                {DeckIcon.WIFI, L10n.t("واي فاي"), 0xFF3B82F6, (Runnable) this::openWifi},
                {DeckIcon.BOLT, L10n.t("تنظيف الذاكرة"), 0xFFF43F5E, (Runnable) ram::open},
                {DeckIcon.CHIP, L10n.t("تطوير العلبة"), 0xFF6366F1, (Runnable) boxPage::open},
                {DeckIcon.GEAR, L10n.t("الإعدادات"), 0xFF8B5CF6, (Runnable) settingsPage::open},
                {DeckIcon.SLIDERS, L10n.t("إعدادات الجهاز"), 0xFF64748B,
                        (Runnable) () -> launchSystemIntent(Settings.ACTION_SETTINGS, Settings.ACTION_SETTINGS)},
        };
        showTileMenu(L10n.t("القائمة"), tiles);
    }

    /** A menu of tiles, four to a row: {icon, label, colour, action}. */
    private void showTileMenu(String title, Object[][] tiles) {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        MenuStyle.setDark(!theme.light);
        boolean dark = MenuStyle.dark();
        android.util.DisplayMetrics dm = home.getResources().getDisplayMetrics();
        int panelW = Math.min(dpx(860), Math.round(dm.widthPixels * 0.84f));

        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dpx(MenuStyle.PANEL_PAD), dpx(18), dpx(MenuStyle.PANEL_PAD), dpx(MenuStyle.PANEL_PAD));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(MenuStyle.c(0xF5101829));
        panelBg.setCornerRadius(dpx(28));
        panelBg.setStroke(Math.max(1, dpx(1)), dark ? 0x2667E8F9 : 0x140F172A);
        root.setBackground(panelBg);

        final AlertDialog dialog = new AlertDialog.Builder(home).setView(root).create();

        LinearLayout head = new LinearLayout(home);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(L10n.dir());
        TextView hdr = dtext(title, 20f, MenuStyle.c(0xFFF5F7FF), 700);
        hdr.setTextDirection(L10n.textDir());
        hdr.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        head.addView(hdr, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView close = new ImageView(home);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setImageDrawable(new DeckIcon(home, DeckIcon.CLOSE, MenuStyle.c(0xFFB0BDD6), dpx(24)));
        GradientDrawable cBg = new GradientDrawable();
        cBg.setColor(MenuStyle.c(0x14FFFFFF));
        cBg.setCornerRadius(dpx(999));
        close.setBackground(cBg);
        close.setContentDescription(L10n.t("إغلاق"));
        close.setClickable(true);
        close.setOnClickListener(v -> dialog.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(dpx(44), dpx(44)));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.bottomMargin = dpx(12);
        root.addView(head, hl);

        final int cols = 4;
        // Two rows of tiles always fit the window, whatever the screen's height.
        int rows = (tiles.length + cols - 1) / cols;
        int room = Math.round(dm.heightPixels * 0.80f) - dpx(18 + 48 + 14 + MenuStyle.PANEL_PAD) - dpx(12) * (rows - 1);
        final int tileH = Math.max(dpx(84), Math.min(dpx(118), room / Math.max(1, rows)));
        LinearLayout row = null;
        for (int i = 0; i < tiles.length; i++) {
            Object[] t = tiles[i];
            int color = (Integer) t[2];
            final Runnable act = (Runnable) t[3];
            if (i % cols == 0) {
                row = new LinearLayout(home);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(L10n.dir());
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) rl.topMargin = dpx(12);
                root.addView(row, rl);
            }
            LinearLayout tile = new LinearLayout(home);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dpx(6), dpx(10), dpx(6), dpx(8));
            GradientDrawable tBg = new GradientDrawable();
            tBg.setColor(dark ? 0x14FFFFFF : 0xFFF1F5F9);
            tBg.setCornerRadius(dpx(22));
            tile.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf((color & 0xFFFFFF) | 0x40000000), tBg, null));
            tile.setClickable(true);
            tile.setContentDescription((String) t[1]);
            tile.setOnClickListener(v -> {
                dialog.dismiss();
                act.run();
            });

            ImageView icon = new ImageView(home);
            icon.setScaleType(ImageView.ScaleType.CENTER);
            icon.setImageDrawable(new DeckIcon(home, (Integer) t[0], 0xFFFFFFFF, dpx(28)));
            GradientDrawable iBg = new GradientDrawable();
            iBg.setColor(color);
            iBg.setCornerRadius(dpx(999));
            icon.setBackground(iBg);
            tile.addView(icon, new LinearLayout.LayoutParams(dpx(50), dpx(50)));

            TextView label = dtext((String) t[1], 15f, MenuStyle.c(0xFFF5F7FF), 700);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
            ll.topMargin = dpx(8);
            tile.addView(label, ll);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, tileH, 1f);
            if (i % cols != 0) tl.setMarginStart(dpx(12));
            row.addView(tile, tl);
        }
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(panelW, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    void openWifi() {
        launchSystemIntent(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SETTINGS);
    }

    /**
     * 5.0.0-car: light by day and sea blue by night on their own; one tap shows the other one until the next
     * sunrise or sunset. (5.7.1: it was kept for good, so one tap at night left the screen dark at noon.)
     */
    void toggleDayNight() {
        CarDeck.tapDayNight(home.prefs, !theme.light);
        refreshInfo();
    }

    // ---------------------------------------------------------------- Interactive City Picker (Prayer Times + Weather)

    void openCityPicker(boolean firstPrompt) {
        Cities.City[] cities = Cities.CITIES;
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
        showListDialog(
                firstPrompt ? L10n.t("أين أنت؟ اختر مدينتك للطقس") : L10n.t("الطقس: موقع السيارة أو مدينة"),
                names, checked,
                firstPrompt ? L10n.t("لاحقاً") : home.getString(R.string.cancel),
                firstPrompt ? () -> home.prefs.edit().putBoolean(PREF_CITY_CHOSEN, true).apply() : null,
                which -> {
                    if (which == 0) followCar();
                    else applySelectedCity(cities[which - 1]);
                });
    }

    private void applySelectedCity(Cities.City city) {
        home.prefs.edit()
                .putString("prayer_city", city.id)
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
        L10n.toast(home, L10n.t("تم ضبط الطقس على: ") + city.name, Toast.LENGTH_SHORT).show();
    }

    /** The weather and the sun's times go by the car's own place, from its next fix. */
    void followCar() {
        Places.followCar(home.prefs);
        home.prefs.edit().putBoolean(PREF_CITY_CHOSEN, true).apply();
        if (Places.permitted(home)) home.refreshLocation(true);
        else home.requestStartupPermissions();
        L10n.toast(home, L10n.t("صار الطقس يتبع موقع السيارة"), Toast.LENGTH_SHORT).show();
        refreshInfo();
    }

    // ---------------------------------------------------------------- Adaptive Backdrop & Contrast Engine

    private void applyBackdropTheme() {
        MenuStyle.setDark(!theme.light);
        view.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, theme.sky));
        if (deck != null) deck.restyle();
    }

    // ---------------------------------------------------------------- Top Action Capsule

    GradientDrawable glassBox(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (stroke != Color.TRANSPARENT) {
            d.setStroke(Math.max(1, Math.round(home.getResources().getDisplayMetrics().density)), stroke);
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

    /** The words of the home's windows and menus. */
    TextView dtext(String value, float sizeDp, int color, int weight) {
        TextView view = home.label(value, 14, color, weight);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, Fonts.size(sizeDp) * dialogScale * home.getResources().getDisplayMetrics().scaledDensity);
        view.setTypeface(Fonts.of(weight));
        return view;
    }

    TextView text(String value, float sizeDp, int color, int weight) {
        TextView view = home.label(value, 14, color, weight);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, Fonts.size(sizeDp) * scale * home.getResources().getDisplayMetrics().scaledDensity);
        return view;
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

    void appsChanged() {
        if (deck != null) deck.appsChanged();
        appsPage.refresh();
        settingsPage.refresh();
    }

    void refreshInfo() {
        CarBackdrops.Theme now = CarBackdrops.now(home.prefs);
        if (now != theme) {
            theme = now;
            applyBackdropTheme();
            appsChanged();
            boxPage.tweaks.night(theme.light);
        }
        if (deck != null) deck.refresh();
        settingsPage.infoChanged();
        matchesPage.refresh();
        searchPage.refresh();
    }

    void resume() {
        refreshInfo();
        rear.start();
        if (map != null) map.resume();
        deck.resume();
        radioPage.setShown(true);
        filesPage.setShown(true);
        settingsPage.refresh();
        showing = true;
        widgets.resume();
        boxPage.resumed();
        // The network refreshes wait for the first frame, so the home shows at once and fills in after.
        handler.removeCallbacks(networkLater);
        handler.postDelayed(networkLater, 400L);
        handler.removeCallbacks(tick);
        long now = System.currentTimeMillis();
        handler.postDelayed(tick, 60000L - now % 60000L + 50L);
        // Ask once which city the car is in for the weather (when the GPS does not follow the car).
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

    private final Runnable networkLater = new Runnable() {
        @Override
        public void run() {
            if (!showing) return;
            refreshInfo();
            home.refreshWeather(false);
        }
    };

    void pause() {
        handler.removeCallbacks(networkLater);
        deck.pause();
        radioPage.setShown(false);
        filesPage.setShown(false);
        if (map != null) map.pause();
        widgets.pause();
        showing = false;
        handler.removeCallbacks(tick);
    }

    void home() {
        deck.closeGlassPanel();
    }

    /** Back from OnBackInvokedCallback (Android 16+), where the Back key is no longer sent as a key. */
    void handleBack() {
        back();
    }

    /** The activity is going away: stop the timers and release the player. */
    void destroy() {
        files.close();
        boxPage.close();
        pause();
        sounds.destroy();
        matches.destroy();
        deck.destroy();
        if (map != null) map.destroy();
        handler.removeCallbacksAndMessages(null);
        rear.stop();
        quran.destroy();
    }

    boolean swipeHome(long downTime) {
        // 5.7.0-car: a finger that came down on the map moves the map; from the dial or the cards it opens the widgets.
        if (map != null && map.took(downTime)) return false;
        return home.hasWindowFocus() && !widgets.showing() && !ram.showing() && !files.showing()
                && !pageOpen();
    }

    /** Any other full-screen page over the deck (a library, a list…). */
    private boolean pageOpen() {
        int at = view.indexOfChild(deck.view);
        for (int i = at + 1; i < view.getChildCount(); i++) {
            View c = view.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            if (c.getWidth() >= view.getWidth() && c.getHeight() >= view.getHeight()) return true;
        }
        return false;
    }

    boolean back() {
        if (deck != null && deck.video.isFull()) {
            deck.video.closeFull();
            return true;
        }
        if (deck != null && deck.closeGlassPanel()) return true;
        // The home's full pages close with Back (the apps page's menu first).
        if (searchPage.showing()) {
            searchPage.close();
        } else if (tubePage.showing()) {
            tubePage.back();
        } else if (appsPage.showing()) {
            appsPage.back();
        } else if (library.showing()) {
            library.close();
        } else if (radioPage.showing()) {
            radioPage.back();
        } else if (filesPage.showing()) {
            filesPage.back();
        } else if (settingsPage.showing()) {
            settingsPage.close();
        } else if (matchesPage.showing()) {
            matchesPage.close();
        } else if (boxPage.showing()) {
            boxPage.back();
        } else if (ram.showing()) {
            ram.close();
        } else if (files.showing()) {
            files.close();
        } else if (widgets.showing()) {
            widgets.close();
        }
        return true;
    }
}
