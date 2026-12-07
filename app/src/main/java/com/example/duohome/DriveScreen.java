package com.example.duohome;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Driving: the drive mode (big controls only, once the car has gone above 15 km/h for ten seconds, back to the full
 * screen after two minutes standing), «إلى أين؟» (saved destinations and the nearest mosque, station, pharmacy and
 * café), and the travel companion's four moments on a journey (the travel supplication, the prayer ahead, a rest,
 * the arrival). Positions come from the GPS once a second while the home screen shows, and nowhere else.
 */
final class DriveScreen implements LocationListener, TripTracker.Moments {
    static final String PREF_MODE = "drive_mode";            // auto | always | off
    static final String PREF_COMPANION = "trip_companion";
    static final String PREF_DESTINATIONS = "destinations";
    /** Drive safety (default on): while the car moves, no match details, no news pages, no long text; big targets only. */
    static final String PREF_SAFETY = "drive_safety";
    /** The smallest touch target on the drive screens, in real dp (not scaled by the home's layout). */
    private static final float MIN_TOUCH_DP = 64f;
    /** Az-Zukhruf 13 (its end) and 14, in the Uthmani text of Quran.com. */
    static final String DUA_AYAT = "﴿سُبْحَـٰنَ ٱلَّذِى سَخَّرَ لَنَا هَـٰذَا وَمَا كُنَّا لَهُۥ مُقْرِنِينَ\nوَإِنَّآ إِلَىٰ رَبِّنَا لَمُنقَلِبُونَ﴾";

    private final CarHome tv;
    private final HomeActivity home;
    private final QuranPlayer quran;
    private final SharedPreferences prefs;
    final TripTracker trip;
    private boolean listening;
    private boolean driving;
    private long fastSince;
    private long slowSince;
    private Location last;
    private float lastKmh;
    /** A detail window (a match's page) opened while standing, closed when the car starts to move. */
    private AlertDialog detail;

    private LinearLayout panel;
    private TextView qTitle;
    private TextView qLabel;
    private TextView qFavLabel;
    private LinearLayout qFavs;
    private View qTopGap, qBottomGap;
    private View qTimes;
    private TextView qSub;
    private TextView qPlay;
    private TextView qNext;
    private TextView qElapsed;
    private TextView qTotal;
    private CarUi.RecitationBar qBar;
    /** «رجوع ١٠ ث» and «تقديم ١٠ ث»: big buttons for what the bar does by dragging (a surah only). */
    private View qBack;
    private View qAhead;
    private LinearLayout qBarRow;
    private TextView pName;
    private TextView pTime;
    private TextView pLeft;
    private TextView pThen;
    private FrameLayout banner;
    private MediaPlayer duaPlayer;
    private final Runnable hideBanner = this::closeBanner;

    DriveScreen(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.quran = tv.quran;
        this.prefs = home.prefs;
        this.trip = new TripTracker(prefs, this);
    }

    private int px(float dp) {
        return tv.px(dp);
    }

    static String mode(SharedPreferences prefs) {
        return prefs.getString(PREF_MODE, "auto");
    }

    /** Whether the screen shows the drive panel now. */
    boolean active() {
        String m = mode(prefs);
        return "always".equals(m) || ("auto".equals(m) && driving);
    }

    /**
     * The car is moving now, by the same reading as the drive mode (over 15 km/h for ten seconds; under 5 km/h for two
     * minutes to stop). Without a location this is false.
     */
    boolean moving() {
        return driving;
    }

    /** 4.8.7-car: the last speed read, in km/h (0 without a fix in the last ten seconds). */
    float kmh() {
        if (last == null || System.currentTimeMillis() - last.getTime() > 10000L) return 0f;
        return lastKmh;
    }

    /** The drive safety lock: on by the setting and the car moving. */
    boolean locked() {
        return driving && prefs.getBoolean(PREF_SAFETY, true);
    }

    /**
     * Whether something may interrupt the driver now (an update, a confirmation): not in drive state, and the last
     * reading is under 3 km/h. The drive state itself waits two minutes before it ends, so this is the stricter one.
     */
    boolean safeToInterrupt() {
        return !driving && (last == null || lastKmh < 3f);
    }

    /** Keeps a detail window to close it when the car starts to move. */
    void trackDetail(AlertDialog d) {
        detail = d;
    }

    /** The car started to move with the lock on: details and long texts leave the screen. */
    private void closeDetails() {
        try {
            if (detail != null && detail.isShowing()) detail.dismiss();
        } catch (Exception ignored) {
        }
        detail = null;
        AlertDialog d = home.tvDialog;
        // «إلى أين؟» stays (navigation); every other window of the home (news page, lists…) closes.
        if (d != null && d != destinations && d.isShowing()) {
            try {
                d.dismiss();
            } catch (Exception ignored) {
            }
        }
    }

    /** A touch target of at least 64 real dp, whatever the home's scale. */
    private int touch(float dp) {
        return Math.max(px(dp), Math.round(MIN_TOUCH_DP * home.getResources().getDisplayMetrics().density));
    }

    private boolean permitted() {
        return home.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || home.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Starts listening to the GPS when the drive mode is automatic or the companion is on. */
    void start() {
        boolean wanted = "auto".equals(mode(prefs)) || prefs.getBoolean(PREF_COMPANION, true);
        if (!wanted || listening || !permitted()) return;
        LocationManager lm = (LocationManager) home.getSystemService(android.content.Context.LOCATION_SERVICE);
        if (lm == null) return;
        String provider = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER
                : lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : null;
        if (provider == null) return;
        try {
            lm.requestLocationUpdates(provider, 1000L, 0f, this, Looper.getMainLooper());
            listening = true;
        } catch (SecurityException | IllegalArgumentException ignored) {
        }
    }

    void stop() {
        if (!listening) return;
        LocationManager lm = (LocationManager) home.getSystemService(android.content.Context.LOCATION_SERVICE);
        if (lm != null) lm.removeUpdates(this);
        listening = false;
    }

    @Override
    public void onLocationChanged(Location l) {
        long now = SystemClock.elapsedRealtime();
        float kmh;
        if (l.hasSpeed()) {
            kmh = l.getSpeed() * 3.6f;
        } else if (last != null && l.getTime() > last.getTime()) {
            kmh = last.distanceTo(l) / ((l.getTime() - last.getTime()) / 1000f) * 3.6f;
        } else {
            kmh = 0f;
        }
        boolean was = active();
        if (kmh > 15f) {
            slowSince = 0L;
            if (fastSince == 0L) fastSince = now;
            if (!driving && now - fastSince >= 10000L) {
                driving = true;
                TripService.start(home); // 4.8.6-car: the trip board and where the car was left keep counting behind the map
            }
        } else if (kmh < 5f) {
            fastSince = 0L;
            if (slowSince == 0L) slowSince = now;
            if (driving && now - slowSince >= 120000L) driving = false;
        } else {
            fastSince = 0L;
            slowSince = 0L;
        }
        last = l;
        lastKmh = kmh;
        tv.valet.speed(kmh);
        tv.reminders.onFix(l.getLatitude(), l.getLongitude());
        boolean wasLocked = lockedBefore;
        lockedBefore = locked();
        if (lockedBefore && !wasLocked) closeDetails();
        if (driving != reportedMoving) {
            reportedMoving = driving;
            SaraMotion.setDriving(driving); // 4.8.0: calm motion (≤200 ms, no overshoot, no loops) while moving
            OtaUpdater.setMoving(home, driving);
        }
        // The «تحديث جاهز» chip follows the car: a label while moving, a button once it stands.
        boolean calm = safeToInterrupt();
        if (calm != reportedCalm) {
            reportedCalm = calm;
            OtaUpdater.refreshChip(home);
        }
        trip.onFix(l.getLatitude(), l.getLongitude(), System.currentTimeMillis(), kmh > 15f, prefs.getBoolean(PREF_COMPANION, true));
        if (was != active()) tv.driveModeChanged();
    }

    private boolean lockedBefore;
    private boolean reportedMoving;
    private boolean reportedCalm = true;

    // Older Android versions call these; they were abstract before Android 11.
    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onProviderEnabled(String provider) { }
    @Override public void onProviderDisabled(String provider) { }

    // ================================================================ the drive panel

    /** Glass pane in the colours of the home's cards. */
    private LinearLayout pane() {
        LinearLayout p = new LinearLayout(home);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        p.setPadding(px(14), px(12), px(14), px(12));
        p.setBackground(tv.glassBox(tv.theme.light ? 0xE6FFFFFF : 0xCC0E1424, tv.theme.light ? 0x33000000 : 0x40F0C66E, px(22)));
        return p;
    }

    /** ١٦ A big button that answers a touch with one ripple from where the finger landed. */
    View bigButton(int glyph, String label, boolean gold, View.OnClickListener click) {
        return bigButton(glyph, label, gold, false, click);
    }

    /** sideways: the icon beside the label (a low button) instead of above it (a tall one). */
    View bigButton(int glyph, String label, boolean gold, boolean sideways, View.OnClickListener click) {
        return button(glyph, label, gold, sideways, false, click);
    }

    /** The same button at the size of the home's windows (4.6.3-car). */
    View dialogButton(int glyph, String label, boolean gold, View.OnClickListener click) {
        return button(glyph, label, gold, false, true, click);
    }

    View dialogButton(int glyph, String label, boolean gold, boolean sideways, View.OnClickListener click) {
        return button(glyph, label, gold, sideways, true, click);
    }

    private int bpx(boolean window, float dp) {
        return window ? tv.dpx(dp) : px(dp);
    }

    private TextView btext(boolean window, String value, float size, int color, int weight) {
        return window ? tv.dtext(value, size, color, weight) : tv.text(value, size, color, weight);
    }

    private View button(int glyph, String label, boolean gold, boolean sideways, boolean window, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(home);
        b.setOrientation(sideways ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(bpx(window, 6), bpx(window, 4), bpx(window, 6), bpx(window, 4));
        // 4.8.4-car: the dark tiles a shade lighter than the pane, with a firmer gold edge, so they read as buttons.
        GradientDrawable face = tv.glassBox(gold ? 0xFFF0C66E : 0xF0182134, gold ? 0xFFF0C66E : 0x8CF0C66E, bpx(window, 18));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(gold ? 0x66FFFFFF : 0x55F0C66E), face, null));
        b.setClickable(true);
        b.setContentDescription(label);
        b.setOnClickListener(click);
        if (glyph >= 0) {
            ImageView icon = new ImageView(home);
            // 4.8.4-car: the drive panel's tall tiles get a larger icon (28 read small in a tile this size).
            float glyphDp = sideways ? 22 : (window ? 28 : 36);
            float boxDp = sideways ? 24 : (window ? 30 : 40);
            icon.setImageDrawable(new Glyphs(glyph, gold ? 0xFF1B2233 : 0xFFF0C66E, bpx(window, glyphDp)));
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(bpx(window, boxDp), bpx(window, boxDp));
            if (!sideways) il.bottomMargin = bpx(window, 4);
            if (sideways) il.setMarginEnd(bpx(window, 8));
            b.addView(icon, il);
        }
        TextView t = btext(window, label, window ? 14f : (sideways ? 17f : 19f), gold ? 0xFF1B2233 : 0xFFF5F7FF, 700);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        b.addView(t, new LinearLayout.LayoutParams(-2, -2));
        return b;
    }

    private TextView roundButton(String mark, int size, boolean gold, View.OnClickListener click) {
        TextView b = tv.text(mark, gold ? 26f : 18f, gold ? 0xFF1B2233 : 0xFFF0C66E, 700);
        b.setGravity(Gravity.CENTER);
        // On a light pane a see-through face vanished (white on white): there it is dark like the panel's other buttons.
        int faceColor = gold ? 0xFFF0C66E : (tv.theme.light ? 0xE60E1424 : 0x1AFFFFFF);
        GradientDrawable face = tv.glassBox(faceColor, gold ? 0xFFF0C66E : (tv.theme.light ? 0x66F0C66E : 0x99F0C66E), size / 2);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), face, null));
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        return b;
    }

    /** Moves the reading by whole seconds; held back while the car moves, like dragging the bar. */
    private void seekBy(int seconds) {
        if (locked()) {
            L10n.toast(home, L10n.t("التقديم والرجوع متاحان عند توقف السيارة"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        int d = quran.durationMs();
        if (d <= 0) return;
        quran.seekTo(Math.max(0, Math.min(d - 1000, quran.positionMs() + seconds * 1000)));
        update();
    }

    /** Gold for words on a pane: the bright gold on dark panes; on light ones a deep gold (4.61:1), the bright one was 1.57:1. */
    private int goldInk() {
        return tv.theme.light ? 0xFF9A6A12 : 0xFFF0C66E;
    }

    /** A 64dp square beside the recitation bar: two short lines, dark face, as the panel's other buttons. */
    private View seekButton(String label, int seconds) {
        TextView b = tv.text(label, 13.5f, 0xFFF5F7FF, 700);
        b.setGravity(Gravity.CENTER);
        b.setMaxLines(2);
        b.setLineSpacing(0f, 0.92f);
        GradientDrawable face = tv.glassBox(0xE60E1424, 0x66F0C66E, px(18));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55F0C66E), face, null));
        b.setClickable(true);
        b.setContentDescription(label.replace('\n', ' '));
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            seekBy(seconds);
        });
        return b;
    }

    View panel() {
        if (panel != null) {
            update();
            return panel;
        }
        panel = new LinearLayout(home);
        panel.setOrientation(LinearLayout.HORIZONTAL);

        // The Quran: what plays, and three big controls.
        LinearLayout q = pane();
        qLabel = tv.text(L10n.t("القرآن الكريم"), 15f, goldInk(), 700);
        q.addView(qLabel);
        // 4.8.4-car: without the FM favourites, the player sits in the middle of its pane (it hung at the top).
        qTopGap = new View(home);
        q.addView(qTopGap, new LinearLayout.LayoutParams(1, 0, 1f));
        qTitle = tv.text("", 24f, tv.theme.textPrimary, 700);
        tv.fitText(qTitle, 24f, 0.7f); // 4.8.4-car: a long station name shrinks before it is cut
        qTitle.setGravity(Gravity.CENTER);
        q.addView(qTitle, new LinearLayout.LayoutParams(-1, -2));
        qSub = tv.text("", 15f, tv.theme.textSecondary, 500);
        qSub.setSingleLine(true);
        qSub.setGravity(Gravity.CENTER);
        q.addView(qSub, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout controls = new LinearLayout(home);
        controls.setGravity(Gravity.CENTER);
        // Drive safety: 64dp at least for every control (car-features).
        final int side = touch(64);
        final int big = Math.max(touch(76), side);
        TextView prev = roundButton("⏮", side, false, v -> quran.skip(false));
        qPlay = roundButton("▶", big, true, v -> {
            quran.togglePlayPause();
            update();
        });
        TextView next = roundButton("⏭", side, false, v -> quran.skip(true));
        // In the right-to-left row the first is on the right: «السابق» on the right as on the card.
        controls.addView(prev, new LinearLayout.LayoutParams(side, side));
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(big, big);
        playLp.setMarginStart(px(18));
        playLp.setMarginEnd(px(18));
        controls.addView(qPlay, playLp);
        controls.addView(next, new LinearLayout.LayoutParams(side, side));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
        cLp.topMargin = px(10);
        q.addView(controls, cLp);
        qBar = new CarUi.RecitationBar(home);
        // On the light pane the bright gold and the grey were the same lightness (1.00:1): a deep gold over a pale
        // grey shows how far the reading is (4.61:1 against the pane, 3.72:1 against the rest). Dark panes unchanged.
        qBar.setColors(tv.theme.light ? 0xFF9A6A12 : 0xFFF0C66E, tv.theme.light ? 0x1A000000 : 0x40FFFFFF);
        qBar.setOnSeek(f -> {
            if (locked()) return;   // no fine dragging while moving
            int d = quran.durationMs();
            if (d > 0) quran.seekTo(Math.round(d * f));
        });
        qBar.setOnStep(this::seekBy);
        // The bars keep their 20dp look; the view (and its touch area) is 64dp tall.
        qBar.setBandHeight(px(20));
        // «رجوع ١٠ ث» | bar | «تقديم ١٠ ث» in one row: the buttons sit beside the bar, the card keeps its height.
        final int seekSide = touch(64);
        LinearLayout barRow = new LinearLayout(home);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        qBack = seekButton(L10n.t("رجوع\n١٠ ث"), -CarUi.RecitationBar.STEP_SECONDS);
        qAhead = seekButton(L10n.t("تقديم\n١٠ ث"), CarUi.RecitationBar.STEP_SECONDS);
        // In the right-to-left row the first is on the right: «رجوع» on the right, the side the reading came from.
        barRow.addView(qBack, new LinearLayout.LayoutParams(seekSide, seekSide));
        LinearLayout.LayoutParams qbLp = new LinearLayout.LayoutParams(0, touch(20), 1f);
        qbLp.setMarginStart(px(8));
        qbLp.setMarginEnd(px(8));
        barRow.addView(qBar, qbLp);
        barRow.addView(qAhead, new LinearLayout.LayoutParams(seekSide, seekSide));
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(-1, -2);
        brLp.topMargin = px(6);
        q.addView(barRow, brLp);
        qBarRow = barRow;
        LinearLayout times = new LinearLayout(home);
        qElapsed = tv.text("", 15f, tv.theme.textSecondary, 600);
        qTotal = tv.text("", 15f, tv.theme.textSecondary, 600);
        qTotal.setGravity(Gravity.END);
        times.addView(qElapsed, new LinearLayout.LayoutParams(0, -2, 1f));
        times.addView(qTotal, new LinearLayout.LayoutParams(0, -2, 1f));
        // The times sit under the bar itself, between the two buttons' columns.
        times.setPaddingRelative(touch(64) + px(8), 0, touch(64) + px(8), 0);
        q.addView(times, new LinearLayout.LayoutParams(-1, -2));
        qNext = tv.text("", 15f, tv.theme.textSecondary, 600);
        qNext.setGravity(Gravity.CENTER);
        q.addView(qNext, new LinearLayout.LayoutParams(-1, -2));
        qTimes = times;
        // 4.6.2-car: with a station, the first four favourites in big buttons, one touch each.
        qFavLabel = tv.text(L10n.t("المفضلة · لمسة واحدة"), 14f, tv.theme.textSecondary, 700);
        LinearLayout.LayoutParams flLp = new LinearLayout.LayoutParams(-1, -2);
        flLp.topMargin = px(8);
        q.addView(qFavLabel, flLp);
        qFavs = new LinearLayout(home);
        qFavs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        fLp.topMargin = px(6);
        q.addView(qFavs, fLp);
        qBottomGap = new View(home);
        q.addView(qBottomGap, new LinearLayout.LayoutParams(1, 0, 1f));
        panel.addView(q, new LinearLayout.LayoutParams(0, -1, 0.38f));

        // The next prayer, large, and the nearest mosque.
        LinearLayout pr = pane();
        pr.addView(tv.text(L10n.t("الصلاة القادمة"), 15f, goldInk(), 700));
        // 4.8.4-car: the prayer sits in the middle of its pane, larger, rather than at the top over an empty half.
        pr.addView(new View(home), new LinearLayout.LayoutParams(1, 0, 1f));
        pName = tv.text("", 36f, goldInk(), 700);
        pName.setGravity(Gravity.CENTER);
        pr.addView(pName, new LinearLayout.LayoutParams(-1, -2));
        pTime = tv.text("", 28f, tv.theme.textPrimary, 700);
        pTime.setGravity(Gravity.CENTER);
        pr.addView(pTime, new LinearLayout.LayoutParams(-1, -2));
        // 4.8.4-car: the time left is the second thing the driver wants: larger, on a firmer gold.
        pLeft = tv.text("", 19f, tv.theme.textPrimary, 700);
        pLeft.setPadding(px(14), px(4), px(14), px(4));
        pLeft.setBackground(tv.glassBox(0x40F0C66E, 0x99F0C66E, px(999)));
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-2, -2);
        lLp.topMargin = px(6);
        pr.addView(pLeft, lLp);
        pThen = tv.text("", 15f, tv.theme.textSecondary, 600);
        // Not needed at a glance, and it gives the larger type its room.
        pThen.setVisibility(View.GONE);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
        tLp.topMargin = px(6);
        pr.addView(pThen, tLp);
        View spacer = new View(home);
        pr.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));
        pr.addView(bigButton(Glyphs.LOCATION, L10n.t("أقرب مسجد"), true, true, v -> nearby(L10n.t("مسجد"))), new LinearLayout.LayoutParams(-1, touch(60)));
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(0, -1, 0.30f);
        prLp.setMarginStart(px(12));
        prLp.setMarginEnd(px(12));
        panel.addView(pr, prLp);

        // Four big doors.
        LinearLayout grid = new LinearLayout(home);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row1 = new LinearLayout(home);
        LinearLayout row2 = new LinearLayout(home);
        row1.addView(bigButton(Glyphs.LOCATION, L10n.t("وجهاتي"), false, v -> openDestinations()), cell(false));
        row1.addView(bigButton(Glyphs.NAVIGATE, L10n.t("الخرائط"), false, v -> openMaps()), cell(true));
        row2.addView(bigButton(Glyphs.PHONE, L10n.t("الهاتف"), false, v -> openPhone()), cell(false));
        row2.addView(bigButton(Glyphs.SPEAKER_LOUD, L10n.t("الإذاعات"), false, v -> RadioPage.open(tv)), cell(true));
        grid.addView(row1, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(-1, 0, 1f);
        r2.topMargin = px(10);
        grid.addView(row2, r2);
        panel.addView(grid, new LinearLayout.LayoutParams(0, -1, 0.32f));
        update();
        return panel;
    }

    private LinearLayout.LayoutParams cell(boolean second) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        if (second) lp.setMarginStart(px(10));
        return lp;
    }

    /** Fills the panel from the player and the prayer times; called on every change and once a minute. */
    void update() {
        if (panel == null) return;
        boolean surah = quran.mode() == QuranPlayer.MODE_SURAH;
        boolean fm = quran.mode() == QuranPlayer.MODE_FM;
        qLabel.setText(fm ? L10n.t("الإذاعات") : L10n.t("القرآن الكريم"));
        qBarRow.setVisibility(fm ? View.GONE : View.VISIBLE);
        // The buttons only for a surah; with a station they keep their place, so the bar doesn't jump.
        int seekVis = surah && quran.durationMs() > 0 ? View.VISIBLE : View.INVISIBLE;
        qBack.setVisibility(seekVis);
        qAhead.setVisibility(seekVis);
        qTimes.setVisibility(fm ? View.GONE : View.VISIBLE);
        // «التالية» isn't needed at a glance; the larger type takes its room.
        qNext.setVisibility(View.GONE);
        qFavLabel.setVisibility(fm ? View.VISIBLE : View.GONE);
        qFavs.setVisibility(fm ? View.VISIBLE : View.GONE);
        qTopGap.setVisibility(fm ? View.GONE : View.VISIBLE);
        qBottomGap.setVisibility(fm ? View.GONE : View.VISIBLE);
        if (fm) fillFavs();
        qTitle.setText(quran.currentTitle());
        qSub.setText(home.localDigits(quran.currentSubtitle())); // 4.8.4-car: «24 ساعة» in the digits of the rest
        boolean playing = quran.isPlayingOrBuffering();
        qPlay.setText(playing ? "❚❚" : "▶");
        int d = quran.durationMs();
        int p = quran.positionMs();
        qBar.shapeFor(surah ? quran.surahNumber() : 0);
        qBar.setProgress(surah && d > 0 ? p / (float) d : (surah ? 0f : -1f));
        qElapsed.setText(surah && d > 0 ? home.localDigits(clock(p)) : "");
        qTotal.setText(surah && d > 0 ? home.localDigits(clock(d)) : (surah ? "" : L10n.t("بث مباشر")));
        // 4.8.4-car: «بث مباشر» alone sits under the controls' centre (it hung in the end half of the row).
        qElapsed.setVisibility(surah ? View.VISIBLE : View.GONE);
        qTotal.setGravity(surah ? Gravity.END : Gravity.CENTER);
        qNext.setText(surah ? L10n.t("التالية: سورة ") + QuranPlayer.surah(quran.surahNumber() >= 114 ? 0 : quran.surahNumber()) : "");
        long now = System.currentTimeMillis();
        long[] next = Prayers.next(prefs, now);
        pName.setText(home.getString(Prayers.NAMES[(int) next[0]]));
        pTime.setText(home.localDigits(Prayers.timeText(home, prefs, next[1])));
        long left = Math.max(0L, next[1] - now);
        long mins = (left + 59999L) / 60000L;
        pLeft.setText(L10n.t("⏱ بعد ") + (mins >= 60 ? digits(mins / 60) + L10n.t(" س ") + digits(mins % 60) + L10n.t(" د")
                : digits(mins) + L10n.t(" دقيقة")));
        long[] after = Prayers.next(prefs, next[1] + 60000L);
        pThen.setText(L10n.t("ثم ") + home.getString(Prayers.NAMES[(int) after[0]]) + " " + home.localDigits(Prayers.timeText(home, prefs, after[1])));
    }

    private void fillFavs() {
        qFavs.removeAllViews();
        java.util.List<String> favs = quran.fmFavorites();
        for (int i = 0; i < 4; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i > 0) lp.setMarginStart(px(6));
            if (i >= favs.size()) {
                qFavs.addView(new View(home), lp);
                continue;
            }
            final RadioStations.Station st = RadioStations.byId(favs.get(i));
            if (st == null) continue;
            boolean on = st.id.equals(quran.fmId());
            LinearLayout b = new LinearLayout(home);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            // On a light pane white names on a see-through face were 1.04:1: there the face is a faint grey and the ink dark.
            boolean light = tv.theme.light;
            b.setBackground(light
                    ? tv.glassBox(on ? 0x33F0C66E : 0x0D000000, on ? 0xFF9A6A12 : 0x26000000, px(16))
                    : tv.glassBox(on ? 0x24F0C66E : 0x12FFFFFF, on ? 0xFFF0C66E : 0x22FFFFFF, px(16)));
            b.setMinimumHeight(touch(64));
            b.setClickable(true);
            b.setOnClickListener(v -> {
                CarUi.squash(v);
                quran.selectFm(st.id, true);
            });
            FrameLayout logoBox = new FrameLayout(home);
            ImageView logo = new ImageView(home);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setPadding(px(3), px(3), px(3), px(3));
            logo.setClipToOutline(true);
            android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
            ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            int res = RadioStations.logo(home, st.id);
            ring.setColor(res != 0 ? 0xFFFFFFFF : RadioStations.COLORS[st.tab][1]);
            ring.setStroke(px(1), 0x8CF0C66E);
            logo.setBackground(ring);
            if (res != 0) logo.setImageResource(res);
            logoBox.addView(logo, new FrameLayout.LayoutParams(-1, -1));
            if (res == 0) {
                TextView mono = tv.text(st.shortName, 9f, 0xFFFFFFFF, 700);
                mono.setGravity(Gravity.CENTER);
                logoBox.addView(mono, new FrameLayout.LayoutParams(-1, -1));
            }
            b.addView(logoBox, new LinearLayout.LayoutParams(px(38), px(38)));
            TextView n = tv.text(st.shortName, 14f, light ? 0xFF020100 : (on ? 0xFFF0C66E : 0xFFF5F7FF), 700);
            n.setSingleLine(true);
            n.setGravity(Gravity.CENTER);
            b.addView(n, new LinearLayout.LayoutParams(-1, -2));
            qFavs.addView(b, lp);
        }
    }

    private String digits(long value) {
        return home.localDigits(String.valueOf(value));
    }

    private static String clock(int ms) {
        int sec = Math.max(0, ms / 1000);
        int h = sec / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, s) : String.format(Locale.US, "%d:%02d", m, s);
    }

    // ================================================================ doors to other apps

    private void start(Intent intent, String fallbackToast) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            home.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            L10n.toast(home, fallbackToast, Toast.LENGTH_SHORT).show();
        }
    }

    /** The nearest of a kind, searched by the maps app around the car. */
    void nearby(String what) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(what)));
        start(i, L10n.t("لا يوجد تطبيق خرائط في العلبة"));
    }

    void navigateTo(double lat, double lng, String name) {
        Intent g = new Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f", lat, lng)));
        g.setPackage("com.google.android.apps.maps");
        if (g.resolveActivity(home.getPackageManager()) != null) {
            start(g, L10n.t("تعذر فتح الخرائط"));
            return;
        }
        start(new Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lng, lat, lng,
                Uri.encode(name)))), L10n.t("لا يوجد تطبيق خرائط في العلبة"));
    }

    void openMaps() {
        Intent maps = home.getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
        start(maps != null ? maps : new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")), L10n.t("لا يوجد تطبيق خرائط في العلبة"));
    }

    void openPhone() {
        start(new Intent(Intent.ACTION_DIAL), L10n.t("لا يوجد تطبيق هاتف في العلبة"));
    }

    // ================================================================ «إلى أين؟»

    static final class Destination {
        final String name;
        final double lat;
        final double lng;

        Destination(String name, double lat, double lng) {
            this.name = name;
            this.lat = lat;
            this.lng = lng;
        }
    }

    static List<Destination> destinations(SharedPreferences prefs) {
        ArrayList<Destination> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString(PREF_DESTINATIONS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Destination(o.optString("n"), o.optDouble("lat"), o.optDouble("lng")));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void saveDestinations(List<Destination> list) {
        JSONArray a = new JSONArray();
        try {
            for (Destination d : list) a.put(new JSONObject().put("n", d.name).put("lat", d.lat).put("lng", d.lng));
        } catch (Exception ignored) {
        }
        prefs.edit().putString(PREF_DESTINATIONS, a.toString()).apply();
    }

    /** Where the car is: the GPS fix of this drive, else the last place the launcher knew. */
    private double[] here() {
        if (last != null) return new double[]{last.getLatitude(), last.getLongitude()};
        return Places.here(prefs);
    }

    private AlertDialog destinations;

    void openDestinations() {
        MenuStyle.refresh(home);
        if (destinations != null && destinations.isShowing()) destinations.dismiss();
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(px(20), px(16), px(20), px(14));
        root.setBackground(tv.glassBox(MenuStyle.c(0xF5101829), MenuStyle.c(0x55FFD27A), px(22)));
        TextView hdr = tv.mtext(L10n.t("إلى أين؟"), 18f, MenuStyle.c(0xFFFFD27A), 700);
        root.addView(hdr);

        TextView mine = tv.mtext(L10n.t("وجهاتي"), 12.5f, MenuStyle.c(0xFF8F98AA), 700);
        mine.setPadding(0, px(8), 0, px(6));
        root.addView(mine);
        List<Destination> list = destinations(prefs);
        double[] here = here();
        LinearLayout cards = new LinearLayout(home);
        cards.setOrientation(LinearLayout.VERTICAL);
        LinearLayout rowView = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % 4 == 0) {
                rowView = new LinearLayout(home);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(84));
                if (i > 0) rl.topMargin = px(8);
                cards.addView(rowView, rl);
            }
            final Destination d = list.get(i);
            double km = Places.distanceKm(here[0], here[1], d.lat, d.lng);
            LinearLayout card = new LinearLayout(home);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setBackground(new RippleDrawable(ColorStateList.valueOf(MenuStyle.c(0x55F0C66E)), tv.glassBox(MenuStyle.c(0x14FFFFFF), MenuStyle.c(0x33F0C66E), px(16)), null));
            card.setClickable(true);
            TextView n = tv.mtext(d.name, 15f, MenuStyle.c(0xFFF5F7FF), 700);
            n.setSingleLine(true);
            n.setGravity(Gravity.CENTER);
            card.addView(n, new LinearLayout.LayoutParams(-1, -2));
            TextView k = tv.mtext(km < 1 ? L10n.t("أقل من كيلو") : digits(Math.round(km)) + L10n.t(" كم"), 11.5f, MenuStyle.c(0xFF8F98AA), 600);
            k.setGravity(Gravity.CENTER);
            card.addView(k, new LinearLayout.LayoutParams(-1, -2));
            if (km > 100) {
                // The weather there, for a far place.
                final TextView w = tv.mtext("…", 11.5f, MenuStyle.c(0xFFFFD27A), 700);
                w.setGravity(Gravity.CENTER);
                card.addView(w, new LinearLayout.LayoutParams(-1, -2));
                home.background(() -> {
                    try {
                        Weather.Now now = Weather.fetch(d.lat, d.lng);
                        home.runOnUiThread(() -> w.setText(digits(Math.round(now.temp)) + L10n.t("° هناك")));
                    } catch (Exception e) {
                        home.runOnUiThread(() -> w.setText(""));
                    }
                });
            }
            card.setOnClickListener(v -> {
                destinations.dismiss();
                navigateTo(d.lat, d.lng, d.name);
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % 4 > 0) cl.setMarginStart(px(8));
            rowView.addView(card, cl);
        }
        if (rowView != null) {
            for (int pad = list.size() % 4; pad > 0 && pad < 4; pad++) {
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
                cl.setMarginStart(px(8));
                rowView.addView(new View(home), cl);
            }
        }
        if (list.isEmpty()) {
            TextView none = tv.mtext(L10n.t("لا وجهات محفوظة بعد. احفظ موقعك الحالي باسم (البيت، العمل…) فتصل إليه بلمسة."), 12.5f, MenuStyle.c(0xFF8F98AA), 600);
            none.setPadding(0, px(4), 0, px(4));
            cards.addView(none);
        }
        root.addView(cards, new LinearLayout.LayoutParams(-1, -2));

        TextView near = tv.mtext(L10n.t("الأقرب إليك الآن"), 12.5f, MenuStyle.c(0xFF8F98AA), 700);
        near.setPadding(0, px(12), 0, px(6));
        root.addView(near);
        LinearLayout nearRow = new LinearLayout(home);
        String[][] kinds = {{L10n.t("مسجد"), L10n.t("مسجد")}, {L10n.t("محطة وقود"), L10n.t("محطة وقود")}, {L10n.t("صيدلية"), L10n.t("صيدلية")}, {L10n.t("مقهى"), L10n.t("مقهى")}};
        for (int i = 0; i < kinds.length; i++) {
            final String q = kinds[i][1];
            View b = bigButton(i == 0 ? Glyphs.LOCATION : -1, kinds[i][0], false, true, v -> {
                destinations.dismiss();
                nearby(q);
            });
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, touch(50), 1f);
            if (i > 0) nl.setMarginStart(px(8));
            nearRow.addView(b, nl);
        }
        root.addView(nearRow, new LinearLayout.LayoutParams(-1, -2));
        TextView note = tv.mtext(L10n.t("تفتح الخرائط بالاتجاهات مباشرة، بلا كتابة."), 11f, MenuStyle.c(0xFF8F98AA), 500);
        note.setPadding(0, px(8), 0, 0);
        root.addView(note);

        LinearLayout bottom = new LinearLayout(home);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        View save = bigButton(-1, L10n.t("احفظ موقعي الحالي وجهة"), true, v -> askName());
        bottom.addView(save, new LinearLayout.LayoutParams(0, touch(48), 1f));
        View edit = bigButton(-1, L10n.t("تعديل الوجهات"), false, v -> editDestinations());
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(0, touch(48), 0.7f);
        el.setMarginStart(px(8));
        bottom.addView(edit, el);
        View close = bigButton(-1, L10n.t("إغلاق"), false, v -> destinations.dismiss());
        LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(0, touch(48), 0.45f);
        xl.setMarginStart(px(8));
        bottom.addView(close, xl);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = px(12);
        root.addView(bottom, bl);

        ScrollView sv = new ScrollView(home);
        sv.addView(root);
        destinations = new AlertDialog.Builder(home).setView(sv).create();
        home.tvDialog = destinations;
        destinations.show();
        if (destinations.getWindow() != null) {
            destinations.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            destinations.getWindow().setLayout(px(820), WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /** The name of the place saved now: a few ready names (no typing while parked is needed), or one typed. */
    private void askName() {
        final double[] here = here();
        if (here == null || (here[0] == 0 && here[1] == 0)) {
            L10n.toast(home, L10n.t("الموقع غير معروف بعد"), Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] ready = {L10n.t("البيت"), L10n.t("العمل"), L10n.t("بيت الوالد"), L10n.t("المسجد"), L10n.t("النادي"), L10n.t("المدرسة"), L10n.t("اسم آخر…")};
        new AlertDialog.Builder(home, MenuStyle.dialogTheme(home)).setTitle(L10n.t("اسم الوجهة")).setItems(ready, (dlg, which) -> {
            if (which < ready.length - 1) {
                addDestination(ready[which], here);
                return;
            }
            final EditText input = new EditText(home);
            input.setInputType(InputType.TYPE_CLASS_TEXT);
            input.setHint(L10n.t("مثلًا: استراحة الخرج"));
            new AlertDialog.Builder(home, MenuStyle.dialogTheme(home)).setTitle(L10n.t("اسم الوجهة")).setView(input)
                    .setPositiveButton(L10n.t("حفظ"), (d2, w2) -> {
                        String n = input.getText().toString().trim();
                        if (!n.isEmpty()) addDestination(n, here);
                    }).setNegativeButton(L10n.t("إلغاء"), null).show();
        }).show();
    }

    private void addDestination(String name, double[] at) {
        List<Destination> list = destinations(prefs);
        list.add(new Destination(name, at[0], at[1]));
        while (list.size() > 8) list.remove(0);
        saveDestinations(list);
        L10n.toast(home, L10n.t("حُفظت «") + name + L10n.t("» في وجهاتي"), Toast.LENGTH_SHORT).show();
        openDestinations();
    }

    private void editDestinations() {
        final List<Destination> list = destinations(prefs);
        if (list.isEmpty()) return;
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = L10n.t("حذف «") + list.get(i).name + "»";
        new AlertDialog.Builder(home, MenuStyle.dialogTheme(home)).setTitle(L10n.t("تعديل الوجهات")).setItems(names, (d, which) -> {
            String gone = list.remove(which).name;
            saveDestinations(list);
            L10n.toast(home, L10n.t("حُذفت «") + gone + "»", Toast.LENGTH_SHORT).show();
            openDestinations();
        }).setNegativeButton(L10n.t("إغلاق"), null).show();
    }

    // ================================================================ the travel companion's moments

    @Override
    public void moment(int kind, long a, long b, String text) {
        if (kind == TripTracker.DUA) {
            showBanner(L10n.t("دعاء السفر"), L10n.t("انطلقت في سفر. قال تعالى:"), DUA_AYAT, L10n.t("الزخرف · الآيتان ١٣ و١٤"),
                    L10n.t("▶ استمع"), this::playDua, L10n.t("إخفاء"), null);
        } else if (kind == TripTracker.PRAYER) {
            long mins = Math.max(1L, (b - System.currentTimeMillis() + 59999L) / 60000L);
            showBanner(L10n.t("تقترب صلاة ") + home.getString(Prayers.NAMES[(int) a]), L10n.t("بعد ") + mins(mins)
                    + L10n.t(". أقرب مسجد على الطريق؟"), null, null, L10n.t("أقرب مسجد"), () -> nearby(L10n.t("مسجد")), L10n.t("لاحقًا"), null);
        } else if (kind == TripTracker.REST) {
            showBanner(L10n.t("قدت ") + hours(a) + L10n.t(" متواصلة"), L10n.t("استرح قليلًا؛ الراحة على الطريق سلامة."), null, null,
                    L10n.t("أقرب محطة"), () -> nearby(L10n.t("محطة وقود")), L10n.t("ذكّرني بعد ٣٠ دقيقة"), trip::restLater);
        } else if (kind == TripTracker.ARRIVAL) {
            showBanner(L10n.t("حمدًا لله على السلامة"), L10n.t("وصلت بعد ") + hours(a) + L10n.t("، ونحو ") + digits(b) + L10n.t(" كم."), null, null,
                    L10n.t("تم"), null, null, null);
        }
    }

    private String hours(long minutes) {
        long h = minutes / 60;
        long m = minutes % 60;
        String hs = h == 1 ? L10n.t("ساعة") : h == 2 ? L10n.t("ساعتين") : h <= 10 ? digits(h) + L10n.t(" ساعات") : digits(h) + L10n.t(" ساعة");
        if (h == 0) return mins(minutes);
        return m < 5 ? hs : hs + L10n.t(" و") + mins(m);
    }

    /** «دقيقة»، «دقيقتين»، «٥ دقائق»، «١٥ دقيقة». */
    private String mins(long m) {
        if (m == 1) return L10n.t("دقيقة");
        if (m == 2) return L10n.t("دقيقتين");
        return digits(m) + (m <= 10 ? L10n.t(" دقائق") : L10n.t(" دقيقة"));
    }

    /** A card at the top of the screen with one or two buttons; it leaves by itself after 45 seconds. */
    void showBanner(String title, String body, String ayat, String source, String primary, Runnable onPrimary,
                    String secondary, Runnable onSecondary) {
        closeBanner();
        banner = new FrameLayout(home);
        LinearLayout box = new LinearLayout(home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(14), px(20), px(14));
        box.setBackground(tv.glassBox(0xF2101829, 0xAAF0C66E, px(20)));
        box.setElevation(px(10));
        TextView t = tv.text(title, 17f, 0xFFFFD27A, 700);
        box.addView(t);
        TextView bd = tv.text(body, 13.5f, 0xFFDCE2EC, 500);
        bd.setPadding(0, px(4), 0, px(4));
        box.addView(bd);
        if (ayat != null) {
            TextView q = tv.text(ayat, 17f, 0xFFF5F7FF, 600);
            q.setGravity(Gravity.CENTER);
            q.setLineSpacing(px(4), 1f);
            q.setPadding(px(6), px(6), px(6), px(2));
            box.addView(q, new LinearLayout.LayoutParams(-1, -2));
            if (source != null) {
                TextView s = tv.text(source, 11f, 0xFF8F98AA, 600);
                s.setGravity(Gravity.CENTER);
                box.addView(s, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        LinearLayout buttons = new LinearLayout(home);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        View first = bigButton(-1, primary, true, v -> {
            closeBanner();
            if (onPrimary != null) onPrimary.run();
        });
        buttons.addView(first, new LinearLayout.LayoutParams(0, touch(44), 1f));
        if (secondary != null) {
            View second = bigButton(-1, secondary, false, v -> {
                closeBanner();
                if (onSecondary != null) onSecondary.run();
            });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, touch(44), 0.7f);
            sl.setMarginStart(px(10));
            buttons.addView(second, sl);
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = px(10);
        box.addView(buttons, bl);
        banner.addView(box, new FrameLayout.LayoutParams(px(560), -2, Gravity.CENTER_HORIZONTAL));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = px(64);
        tv.view.addView(banner, lp);
        if (!CarUi.still()) {
            box.setAlpha(0f);
            box.setTranslationY(-px(20));
            box.animate().alpha(1f).translationY(0f).setDuration(320).start();
        }
        tv.view.removeCallbacks(hideBanner);
        tv.view.postDelayed(hideBanner, 45000L);
    }

    void closeBanner() {
        if (banner != null) {
            tv.view.removeView(banner);
            banner = null;
        }
        tv.view.removeCallbacks(hideBanner);
    }

    /** The two ayahs of the supplication in the voice of the reciter chosen (Mishary Alafasy when that one has none). */
    private void playDua() {
        final boolean wasPlaying = quran.state() == QuranPlayer.STATE_PLAYING && quran.mode() == QuranPlayer.MODE_SURAH;
        if (quran.isPlayingOrBuffering()) {
            if (wasPlaying) quran.pause(); else quran.stop();
        }
        final String folder = everyAyahFolder(quran.currentReciter().server);
        releaseDua();
        playAyah(folder, 13, () -> playAyah(folder, 14, () -> {
            releaseDua();
            if (wasPlaying) quran.resume();
        }));
    }

    private void playAyah(String folder, int ayah, Runnable done) {
        try {
            releaseDua();
            duaPlayer = new MediaPlayer();
            duaPlayer.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            duaPlayer.setDataSource(String.format(Locale.US, "https://everyayah.com/data/%s/043%03d.mp3", folder, ayah));
            duaPlayer.setOnPreparedListener(MediaPlayer::start);
            duaPlayer.setOnCompletionListener(mp -> done.run());
            duaPlayer.setOnErrorListener((mp, w, x) -> {
                releaseDua();
                L10n.toast(home, L10n.t("تعذر تشغيل الآيتين"), Toast.LENGTH_SHORT).show();
                return true;
            });
            duaPlayer.prepareAsync();
        } catch (Exception e) {
            releaseDua();
        }
    }

    private void releaseDua() {
        if (duaPlayer != null) {
            try { duaPlayer.release(); } catch (Exception ignored) {}
            duaPlayer = null;
        }
    }

    /** everyayah.com's folder of the same reciter (checked 27 Nov 2026); Alafasy for the two it lacks. */
    static String everyAyahFolder(String server) {
        String[][] map = {
                {"/maher/", "MaherAlMuaiqly128kbps"}, {"/afs/", "Alafasy_128kbps"}, {"/sds/", "Abdurrahmaan_As-Sudais_192kbps"},
                {"/shur/", "Saood_ash-Shuraym_128kbps"}, {"/yasser/", "Yasser_Ad-Dussary_128kbps"}, {"/qtm/", "Nasser_Alqatami_128kbps"},
                {"/s_gmd/", "Ghamadi_40kbps"}, {"/basit/", "Abdul_Basit_Murattal_192kbps"}, {"/minsh/", "Minshawy_Murattal_128kbps"},
                {"/husr/", "Husary_128kbps"}, {"/ajm/", "Ahmed_ibn_Ali_al-Ajamy_128kbps_ketaballah.net"},
                {"/jhn/", "Abdullaah_3awwaad_Al-Juhaynee_128kbps"},
        };
        for (String[] m : map) {
            if (server.contains(m[0])) return m[1];
        }
        return "Alafasy_128kbps";
    }

    void destroy() {
        stop();
        releaseDua();
        closeBanner();
    }
}
