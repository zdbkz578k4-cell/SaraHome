package com.example.duohome;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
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
    static final String OFF = "off";
    static final int DEFAULT_COLUMNS = 8;

    private int columns() {
        return DEFAULT_COLUMNS;
    }

    final HomeActivity home;
    final FrameLayout view;
    final ScrollView scroll;
    final LinearLayout column;
    final float scale;
    final int padX;
    final int padY;
    final int contentWidth;

    final CarBackdrops.Metrics M;
    CarBackdrops.Theme theme;

    final LinearLayout moveBanner;
    final TextView moveBannerText;
    final FrameLayout appsTray;
    /** The height of the home in design units (the windows are sized from it). */
    static final float LAYOUT_HEIGHT = 392f;
    final GridLayout grid;

    final QuranPlayer quran;

    private int lastColumns = -1;
    /** The radio stations' page while it is open, kept in step with the player. */
    RadioPage radioPage;
    final QuranLibrary library;
    /** The passengers' screen on a second display. */
    final RearScreen rear;
    final Widgets widgets = new Widgets(this);
    final RamCleaner ram = new RamCleaner(this);
    /** 4.10.1-car: «استقبال الملفات» from a phone over Wi-Fi or its hotspot. */
    final FileDrop files = new FileDrop(this);
    private boolean showing;

    final List<View> tiles = new ArrayList<>();
    private final List<HomeActivity.AppEntry> tileEntries = new ArrayList<>();
    private String movingAppKey;
    private String movingOrderBackup;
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
        this.quran = new QuranPlayer(home, home.prefs);
        this.library = new QuranLibrary(this);
        this.rear = new RearScreen(this);
        this.theme = CarBackdrops.byId(CarBackdrops.resolveThemeId(home.prefs, System.currentTimeMillis()));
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
        M = new CarBackdrops.Metrics(home, scale);
        // The windows (lists, pages, «التطبيقات») keep the size they had with the dock.
        dialogScale = Math.max(0.7f, Math.min(3f, Math.min(widthDp / 960f, heightDp / 540f)));
        float density = home.getResources().getDisplayMetrics().density;
        padX = Math.round(widthDp * 0.024f * density);
        padY = Math.round(heightDp * 0.016f * density);
        contentWidth = Math.round(widthDp * density) - 2 * padX;

        view = new FrameLayout(home);
        view.setClipChildren(false);

        // The app row of old stays built (hidden): the apps window and the move mode use its tiles.
        scroll = new ScrollView(home);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setFocusable(false);
        column = new LinearLayout(home);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);
        column.setPadding(padX, padY, padX, padY);
        scroll.addView(column, new FrameLayout.LayoutParams(-1, -2));

        moveBanner = new LinearLayout(home);
        moveBanner.setOrientation(LinearLayout.HORIZONTAL);
        moveBanner.setGravity(Gravity.CENTER_VERTICAL);
        moveBanner.setPadding(M.px(16), M.px(3), M.px(5), M.px(3));
        moveBanner.setBackground(M.surface(0xF0FFD27A, 0xFFFFFFFF, CarBackdrops.Metrics.R_PILL));
        moveBanner.setVisibility(View.GONE);
        moveBannerText = text("", 12.5f, 0xFF14120A, 700);
        moveBannerText.setSingleLine(true);
        moveBannerText.setEllipsize(TextUtils.TruncateAt.END);
        moveBanner.addView(moveBannerText, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView moveSave = text(L10n.t("حفظ الترتيب"), 12.5f, 0xFFFFE6A8, 700);
        moveSave.setGravity(Gravity.CENTER);
        moveSave.setPadding(M.px(16), M.px(3), M.px(16), M.px(3));
        moveSave.setBackground(M.surface(0xFF14120A, 0xFF14120A, CarBackdrops.Metrics.R_PILL));
        moveSave.setClickable(true);
        moveSave.setOnClickListener(v -> finishMoveMode(true));
        moveBanner.addView(moveSave, new LinearLayout.LayoutParams(-2, -2));
        TextView moveCancel = text(L10n.t("إلغاء"), 12.5f, 0xFF14120A, 700);
        moveCancel.setGravity(Gravity.CENTER);
        moveCancel.setPadding(M.px(16), M.px(3), M.px(16), M.px(3));
        moveCancel.setBackground(M.surface(0x00000000, 0xFF14120A, CarBackdrops.Metrics.R_PILL));
        moveCancel.setClickable(true);
        moveCancel.setOnClickListener(v -> finishMoveMode(false));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(-2, -2);
        mcLp.setMarginStart(M.px(8));
        moveBanner.addView(moveCancel, mcLp);
        column.addView(moveBanner, new LinearLayout.LayoutParams(-1, -2));

        appsTray = new FrameLayout(home);
        grid = new GridLayout(home);
        grid.setColumnCount(columns());
        grid.setUseDefaultMargins(false);
        appsTray.addView(grid, new FrameLayout.LayoutParams(-1, -2));
        column.addView(appsTray, new LinearLayout.LayoutParams(-1, -2));
        appsTray.setVisibility(View.GONE);
        scroll.setVisibility(View.GONE);
        view.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        quran.setListener(() -> {
            if (deck != null) deck.mediaChanged();
        });

        map = MapBackdrop.create(home);
        if (map != null) view.addView(map.view, 0, new FrameLayout.LayoutParams(-1, -1));
        deck = new CarDeck(this);
        view.addView(deck.view, new FrameLayout.LayoutParams(-1, -1));
        applyBackdropTheme();
    }

    /** The box's apps in the driver's order (the home's dock shows the first ones). */
    List<HomeActivity.AppEntry> orderedApps() {
        return deduplicate(home.tvApps());
    }

    /** «التطبيقات»: every app on the box. */
    void openAllApps() {
        openAllAppsModal(deduplicate(home.tvApps()));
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
            // 5.3.2-car: while the dial shows another app, the wheel's play / pause / stop are that app's.
            if ((code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY
                    || code == KeyEvent.KEYCODE_MEDIA_PAUSE || code == KeyEvent.KEYCODE_MEDIA_STOP)
                    && deck != null && deck.showsApp()) {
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
                if (deck != null) deck.mediaStep(next);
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
     * 4.8.6-car: set just before a list is opened from another menu: its bottom button reads «رجوع» and goes back
     * there (and so does the system's back), instead of closing everything.
     */
    Runnable listBack; // package: the pages opened from the menu (MaintenancePage) set it too

    /**
     * Every list menu of the home (the quick menu, the city, the backdrop, the recent apps ...). 4.8.6-car: its look
     * follows the backdrop ({@link MenuStyle}), in Naskh; rows share one size (56 tall at least); a long list (over
     * six rows) is laid in two columns so it shows whole without scrolling; the panel's width follows the screen.
     */
    void showListDialog(String dialogTitle, String[] items, int checkedIndex,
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

        final Runnable leave = back != null ? back : onCancel;
        if (cancelLabel != null) {
            String label = back != null ? L10n.t("رجوع") : cancelLabel;
            final TextView cancelBtn = dtext(label, MenuStyle.ROW, MenuStyle.c(0xFFB0BDD6), 700);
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
    }

    void openQuickMenu() {
        // 5.1.0-car: big tiles with a coloured icon each, in the home's own day or night colours.
        boolean light = theme.light;
        String city = Places.hereName(home, home.prefs);
        Object[][] tiles = {
                {light ? DeckIcon.MOON : DeckIcon.SUN, light ? L10n.t("الوضع الليلي") : L10n.t("الوضع النهاري"), null,
                        0xFFF59E0B, (Runnable) this::toggleDayNight},
                {DeckIcon.DOWNLOAD, L10n.t("استقبال ملفات"), L10n.t("من الجوال"), 0xFF22C55E, (Runnable) files::open},
                {DeckIcon.BOLT, L10n.t("تنظيف الذاكرة"), null, 0xFFF43F5E, (Runnable) ram::open},
                {DeckIcon.WIFI, L10n.t("واي فاي"), null, 0xFF3B82F6, (Runnable) this::openWifi},
                {DeckIcon.PIN, L10n.t("مدينة الطقس"), city, 0xFF06B6D4,
                        (Runnable) () -> { listBack = this::openQuickMenu; openCityPicker(false); }},
                {DeckIcon.GEAR, L10n.t("إعدادات سارة هوم"), null, 0xFF8B5CF6,
                        (Runnable) () -> home.startActivity(new Intent(home, SettingsActivity.class))},
                {DeckIcon.SLIDERS, L10n.t("إعدادات الجهاز"), null, 0xFF64748B,
                        (Runnable) () -> launchSystemIntent(Settings.ACTION_SETTINGS, Settings.ACTION_SETTINGS)},
        };
        showTileMenu(L10n.t("القائمة"), tiles);
    }

    /** A menu of tiles, four to a row: {icon, label, small line or null, colour, action}. */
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
            int color = (Integer) t[3];
            final Runnable act = (Runnable) t[4];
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
            icon.setImageDrawable(new DeckIcon(home, (Integer) t[0], dark ? 0xFFFFFFFF : color, dpx(26)));
            GradientDrawable iBg = new GradientDrawable();
            iBg.setColor(dark ? color : (color & 0xFFFFFF) | 0x24000000);
            iBg.setCornerRadius(dpx(999));
            icon.setBackground(iBg);
            tile.addView(icon, new LinearLayout.LayoutParams(dpx(48), dpx(48)));

            TextView label = dtext((String) t[1], 15f, MenuStyle.c(0xFFF5F7FF), 700);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
            ll.topMargin = dpx(8);
            tile.addView(label, ll);
            if (t[2] != null) {
                TextView small = dtext((String) t[2], 12.5f, MenuStyle.c(0xFFB0BDD6), 400);
                small.setGravity(Gravity.CENTER);
                small.setSingleLine(true);
                small.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tile.addView(small, new LinearLayout.LayoutParams(-1, -2));
            }
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, tileH, 1f);
            if (i % cols != 0) tl.setMarginStart(dpx(12));
            row.addView(tile, tl);
        }
        // An unfinished last row keeps the tiles their size.
        int left = (cols - tiles.length % cols) % cols;
        for (int k = 0; k < left; k++) {
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, 1, 1f);
            fl.setMarginStart(dpx(12));
            row.addView(new View(home), fl);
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
     * 5.0.0-car: light by day and sea blue by night on their own; one tap fixes the other one until the next
     * sunrise or sunset would bring it anyway («تلقائي» again from the settings).
     */
    void toggleDayNight() {
        home.prefs.edit().putString(CarBackdrops.PREF_DAY_NIGHT_MODE, theme.light ? "night" : "day").apply();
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
                    if (which == 0) {
                    } else {
                        applySelectedCity(cities[which - 1]);
                    }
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

    // ---------------------------------------------------------------- Adaptive Backdrop & Contrast Engine

    private void applyBackdropTheme() {
        MenuStyle.setDark(!theme.light);
        view.setBackground(CarBackdrops.createDrawable(home, theme, false));
        if (deck != null) deck.restyle();
    }

    // ---------------------------------------------------------------- Quran Player UI, Living Wave, Favorites & Timer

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
        // 16:9 tile proportions across full-width dock
        return Math.min(tileWidth() * 9 / 16, M.px(106));
    }

    // ---------------------------------------------------------------- Live & Upcoming Matches Row

    // ---------------------------------------------------------------- «الرياضة اليوم» (4.6.1-car)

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
        // 12 The app slides into its new place and the ones between step aside, then the row is laid again.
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


    private void finishMoveMode(boolean commit) {
        if (!commit) {
            home.prefs.edit().putString(PREF_APP_ORDER, movingOrderBackup == null ? "" : movingOrderBackup).apply();
        }
        movingAppKey = null;
        movingOrderBackup = null;
        moveBanner.setVisibility(View.GONE);
        appsChanged();
        L10n.toast(home, commit ? L10n.t("تم حفظ ترتيب التطبيقات") : L10n.t("تم إلغاء النقل"), Toast.LENGTH_SHORT).show();
    }

    void appsChanged() {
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
        if (deck != null) deck.appsChanged();
    }




    View tile(final HomeActivity.AppEntry entry, String place) {
        FrameLayout tile = new FrameLayout(home);
        tile.setId(View.generateViewId());
        tile.setTag(place + entry.key);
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
        pressable(tile, M.px(CarBackdrops.Metrics.R_CARD));
        if (isMoving) {
            GradientDrawable goldRing = new GradientDrawable();
            goldRing.setColor(0x28FFD27A);
            goldRing.setCornerRadius(M.px(CarBackdrops.Metrics.R_CARD));
            goldRing.setStroke(Math.max(3, M.px(3.5f)), 0xFFFFD27A);
            tile.setForeground(goldRing);
        }
        tiles.add(tile);
        tileEntries.add(entry);
        return tile;
    }

    /** 4.8.6-car: the touch feedback of the cards and tiles (it replaces the TV edition's remote focus ring). */
    private void pressable(final View target, final int cornerRadiusPx) {
        CarUi.pressable(target, cornerRadiusPx);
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
        showListDialog(entry.label, names.toArray(new String[0]), -1,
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
        showListDialog(entry.label, names.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> actions.get(which).run());
    }

    void refreshInfo() {
        String resolved = CarBackdrops.resolveThemeId(home.prefs, System.currentTimeMillis());
        if (!resolved.equals(theme.id)) {
            theme = CarBackdrops.byId(resolved);
            applyBackdropTheme();
            appsChanged();
        }
        if (deck != null) deck.refresh();
    }

    void resume() {
        refreshInfo();
        if (lastColumns != columns()) appsChanged();
        rear.start();
        if (map != null) map.resume();
        deck.resume();
        showing = true;
        widgets.resume();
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
        if (map != null) map.pause();
        widgets.pause();
        showing = false;
        handler.removeCallbacks(tick);
        library.closeRadial();
    }

    void home() {
        scroll.smoothScrollTo(0, 0);
    }

    /** Back from OnBackInvokedCallback (Android 16+), where the Back key is no longer sent as a key. */
    void handleBack() {
        if (movingAppKey != null) {
            finishMoveMode(false);
        } else {
            back();
        }
    }

    /** The activity is going away: stop the timers and release the player. */
    void destroy() {
        files.close();
        pause();
        deck.destroy();
        if (map != null) map.destroy();
        handler.removeCallbacksAndMessages(null);
        rear.stop();
        quran.destroy();
    }

    boolean swipeHome() {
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
        if (movingAppKey != null) {
            finishMoveMode(false);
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
        tile.setBackground(CarBackdrops.createLiquidGlassDrawable(home, theme, theme.glassBgStrong, theme.activePrayerBorder, radius));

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
        pressable(tile, M.px(CarBackdrops.Metrics.R_CARD));
        tiles.add(tile);
        return tile;
    }

    private void openFolderModal(final Folders.Folder folder, final List<HomeActivity.AppEntry> members) {
        LinearLayout box = new LinearLayout(home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpx(24), dpx(20), dpx(24), dpx(20));
        box.setBackground(CarBackdrops.createLiquidGlassDrawable(home, theme, theme.light ? 0xF2FFFDF8 : 0xF0111827, theme.activePrayerBorder, dpx(22)));

        TextView head = dtext("📁 " + folder.name + " (" + home.localDigits(members.size()) + ")", 20f, theme.gold, 700);
        head.setPadding(0, 0, 0, dpx(14));
        box.addView(head);

        GridLayout fg = new GridLayout(home);
        fg.setColumnCount(3);
        int gap = dpx(10);
        final AlertDialog[] holder = new AlertDialog[1];
        for (int i = 0; i < members.size(); i++) {
            final HomeActivity.AppEntry e = members.get(i);
            FrameLayout card = new FrameLayout(home);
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
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / 3), GridLayout.spec(i % 3));
            lp.width = dpx(176);
            lp.height = dpx(99);
            lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
            fg.addView(card, lp);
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
        showListDialog(L10n.t("إضافة «") + entry.label + L10n.t("» إلى مجلد"), labels.toArray(new String[0]), -1,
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
        showListDialog(L10n.t("خيارات مجلد «") + folder.name + "»", items, -1, home.getString(R.string.cancel), null, which -> {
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

    // ================================================================ S3: Luxury 3-Column Editorial Stage (Default Layout)

    // ---------------------------------------------------------------- 4.8.1: the update alert on the brand's star

    /** A button of the windows (was the drive panel's): an icon over its word, or the word alone, gold or dark. */
    View dialogButton(int glyph, String label, boolean gold, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(home);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dpx(6), dpx(4), dpx(6), dpx(4));
        GradientDrawable face = glassBox(MenuStyle.c(gold ? 0xFFF0C66E : 0xFF222B42), MenuStyle.c(gold ? 0xFFF0C66E : 0x40F0C66E), dpx(18));
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(gold ? 0x66FFFFFF : MenuStyle.c(0x55F0C66E)), face, null));
        b.setClickable(true);
        b.setContentDescription(label);
        b.setOnClickListener(click);
        if (glyph >= 0) {
            ImageView icon = new ImageView(home);
            icon.setImageDrawable(new Glyphs(glyph, MenuStyle.c(gold ? 0xFF141008 : 0xFFF0C66E), dpx(28)));
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dpx(30), dpx(30));
            il.bottomMargin = dpx(4);
            b.addView(icon, il);
        }
        TextView t = dtext(label, 14f, MenuStyle.c(gold ? 0xFF141008 : 0xFFF5F7FF), 700);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        b.addView(t, new LinearLayout.LayoutParams(-2, -2));
        return b;
    }

    /** A favourite was starred or unstarred (the pages show it themselves now). */
    void favouriteChanged() {
    }

    // ---------------------------------------------------------------- 4.8.1: the Quran card's tools

    // ---- the sleep timer

    // ---- save the surah for the road

    private View allAppsDrawerTile(final List<HomeActivity.AppEntry> allApps) {
        FrameLayout tile = new FrameLayout(home);
        tile.setId(View.generateViewId());
        tile.setTag("drawer:all");
        tile.setClickable(true);
        final float radius = px(14);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius); }
        });
        tile.setClipToOutline(true);
        tile.setBackground(CarBackdrops.createLiquidGlassDrawable(home, theme,
                theme.light ? 0xD8EFE4D2 : 0x99162238, theme.activePrayerBorder, radius));
        ImageView iv = new ImageView(home);
        iv.setImageDrawable(new Glyphs(Glyphs.APPS, theme.gold, px(34)));
        tile.addView(iv, new FrameLayout.LayoutParams(px(36), px(36), Gravity.CENTER));
        tile.setContentDescription(L10n.t("كل التطبيقات"));
        tile.setOnClickListener(v -> openAllAppsModal(allApps));
        pressable(tile, M.px(CarBackdrops.Metrics.R_CARD));
        tiles.add(tile);
        return tile;
    }

    private void openAllAppsModal(final List<HomeActivity.AppEntry> allApps) {
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(dpx(22), dpx(18), dpx(22), dpx(18));
        root.setBackground(CarBackdrops.createLiquidGlassDrawable(home, theme,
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

}
