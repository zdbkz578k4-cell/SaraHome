package com.example.duohome;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/**
 * [agent-tv-features] «سكينة» — Sara's screensaver (Daydream) for Android TV.
 * A large clock in Eastern-Arabic digits, the Hijri and Gregorian dates, the next prayer with a countdown and a
 * short ayah that changes slowly. The whole column drifts a little every minute (burn-in safe on OLED/plasma)
 * and between Maghrib and Fajr the screen is dimmed. Reads prayer times and the Hijri date only (Prayers, HijriEvents).
 * Chosen by the user in Android TV Settings → Screen saver («سكينة — سارة هوم»).
 */
public class SaraDream extends DreamService {
    static final String PREF_AYAH_INDEX = "sara_dream_ayah";
    private static final long AYAH_EVERY = 90_000L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private SharedPreferences prefs;
    private FrameLayout root;
    private LinearLayout column;
    private TextView clock, ampm, dates, prayerName, prayerLeft, ayah, ayahRef;
    private View prayerCard;
    private int ayahIndex;
    private boolean night;

    private final Runnable minuteTick = new Runnable() {
        @Override
        public void run() {
            refresh();
            drift();
            long now = System.currentTimeMillis();
            main.postDelayed(this, 60_000L - (now % 60_000L) + 250L);
        }
    };

    private final Runnable ayahTick = new Runnable() {
        @Override
        public void run() {
            nextAyah(true);
            main.postDelayed(this, AYAH_EVERY);
        }
    };

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base)); // 4.10.0-tv: the interface language
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        Fonts.init(this);
        prefs = getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        setInteractive(false); // any remote key wakes the TV back to where it was
        setFullscreen(true);
        build();
        setContentView(root);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        ayahIndex = Math.abs(prefs.getInt(PREF_AYAH_INDEX, random.nextInt(SaraAyat.AYAT.length))) % SaraAyat.AYAT.length;
        nextAyah(false);
        main.post(minuteTick);
        main.postDelayed(ayahTick, AYAH_EVERY);
    }

    @Override
    public void onDreamingStopped() {
        main.removeCallbacksAndMessages(null);
        if (prefs != null) prefs.edit().putInt(PREF_AYAH_INDEX, ayahIndex).apply();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        main.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    private void build() {
        int dp8 = SaraTvUi.dp(this, 8);
        root = new FrameLayout(this);
        root.setLayoutDirection(Lang.dir());
        root.setBackground(SaraTvUi.backdrop(false));
        // 4.8.0: slowly drifting coral/cobalt glows (AGSL on API 33+, gradients below; still when motion is off).
        root.addView(new SaraTvGlass.AmbientGlowView(this, 0.6f, 24), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.setKeepScreenOn(true);

        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setLayoutDirection(Lang.dir());

        LinearLayout clockRow = new LinearLayout(this);
        clockRow.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        clockRow.setLayoutDirection(Lang.dir());
        clock = SaraTvUi.text(this, "", 112, SaraTvUi.WHITE, true);
        clock.setTextDirection(View.TEXT_DIRECTION_LTR); // "10:45" reads hours first
        clock.setShadowLayer(dp8 * 3, 0, 0, 0x553D6BFF);
        ampm = SaraTvUi.text(this, "", 30, SaraTvUi.WHITE_SOFT, false);
        clockRow.addView(clock);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
        ap.setMarginStart(dp8 * 2);
        ap.bottomMargin = dp8 * 3;
        clockRow.addView(ampm, ap);
        column.addView(clockRow);

        dates = SaraTvUi.text(this, "", 24, SaraTvUi.WHITE_SOFT, false);
        column.addView(dates);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setLayoutDirection(Lang.dir());
        card.setBackground(SaraTvUi.glass(this, 26));
        card.setPaddingRelative(dp8 * 4, dp8 * 2, dp8 * 4, dp8 * 2);
        prayerName = SaraTvUi.text(this, "", 26, SaraTvUi.WHITE, true);
        prayerLeft = SaraTvUi.text(this, "", 24, SaraTvUi.GOLD, false);
        card.addView(prayerName);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp8 * 3);
        card.addView(prayerLeft, lp);
        prayerCard = card;
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.topMargin = dp8 * 4;
        column.addView(card, cp);

        ayah = SaraTvUi.text(this, "", 34, 0xF2FFFFFF, false);
        ArabicText.breathe(ayah); // 4.16.0-tv: 1.7, room for the marks
        ayah.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.7f));
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(-2, -2);
        yp.topMargin = dp8 * 6;
        column.addView(ayah, yp);
        ayahRef = SaraTvUi.text(this, "", 18, SaraTvUi.WHITE_DIM, false);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
        rp.topMargin = dp8;
        column.addView(ayahRef, rp);

        TextView brand = SaraTvUi.text(this, Lang.t("سكينة · سارة هوم"), 14, 0x59FFFFFF, false);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        bp.setMarginStart(dp8 * 5);
        bp.bottomMargin = dp8 * 4;
        root.addView(brand, bp);
        root.addView(column, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    }

    private void refresh() {
        long now = System.currentTimeMillis();
        Calendar cal = Calendar.getInstance();
        boolean h24 = false; // 4.8.1-tv: 12-hour everywhere, as the home screen
        int hour = cal.get(h24 ? Calendar.HOUR_OF_DAY : Calendar.HOUR);
        if (!h24 && hour == 0) hour = 12;
        clock.setText(SaraTvUi.digits(String.format(Locale.US, h24 ? "%02d:%02d" : "%d:%02d", hour, cal.get(Calendar.MINUTE))));
        ampm.setText(h24 ? "" : (cal.get(Calendar.AM_PM) == Calendar.AM ? Lang.t("ص") : Lang.t("م")));
        dates.setText(dateLine(now));

        long[] times = null;
        try {
            times = Prayers.timesFor(prefs, now);
        } catch (Throwable quiet) {
            Quiet.log("SaraDream:175", quiet);
        }
        boolean showPrayer = prefs.getBoolean("prayer_on", true);
        try {
            if (showPrayer) {
                long[] next = Prayers.next(prefs, now);
                prayerName.setText(Lang.t("الصلاة القادمة: ") + getString(Prayers.NAMES[(int) next[0]]));
                prayerLeft.setText(SaraTvUi.digits(Prayers.countdown(this, next[1] - now)
                        + "  ·  " + Prayers.timeText(this, prefs, next[1])));
            }
        } catch (Throwable e) {
            showPrayer = false;
        }
        prayerCard.setVisibility(showPrayer ? View.VISIBLE : View.GONE);

        // Between Maghrib and Fajr: dim the panel and the content (a TV left on at night shouldn't light the room).
        boolean isNight = times != null && (now >= times[PrayerTimes.MAGHRIB] || now < times[PrayerTimes.FAJR]);
        if (times == null) {
            int h = cal.get(Calendar.HOUR_OF_DAY);
            isNight = h >= 19 || h < 5;
        }
        if (isNight != night || root.getTag() == null) {
            night = isNight;
            root.setTag(Boolean.TRUE);
            setScreenBright(!night);
            root.setBackground(SaraTvUi.backdrop(night));
            column.animate().alpha(night ? 0.55f : 1f).setDuration(2000).start();
        }
    }

    /** "الجمعة ٧ جمادى الآخرة ١٤٤٨ هـ  ·  ٢٨ نوفمبر ٢٠٢٦" */
    private String dateLine(long now) {
        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(now);
        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
        Locale ar = Locale.forLanguageTag("ar-u-nu-latn"); // 4.16.0-tv: digits 0-9
        String weekday = new java.text.SimpleDateFormat("EEEE", ar).format(new Date(now));
        String gregorian = new java.text.SimpleDateFormat("d MMMM y", ar).format(new Date(now));
        String hijri = "";
        try {
            String label = HijriEvents.hijriLabel(day.getTimeInMillis()); // expects the day's start (adds 12 h itself)
            int[] h = HijriEvents.hijri(day.getTimeInMillis() + 12L * 3600000L);
            if (!label.isEmpty()) hijri = label + " " + h[0] + Lang.t(" هـ");
        } catch (Throwable quiet) {
            Quiet.log("SaraDream:222", quiet);
        }
        return SaraTvUi.digits(weekday + "  " + (hijri.isEmpty() ? "" : hijri + "  ·  ") + gregorian);
    }

    private void nextAyah(boolean animate) {
        if (animate) ayahIndex = (ayahIndex + 1) % SaraAyat.AYAT.length;
        final int i = ayahIndex;
        if (!animate) {
            ayah.setText("﴿" + SaraAyat.AYAT[i][0] + "﴾");
            ayahRef.setText(SaraAyat.reference(i));
            return;
        }
        ayah.animate().alpha(0f).setDuration(1200).withEndAction(() -> {
            ayah.setText("﴿" + SaraAyat.AYAT[i][0] + "﴾");
            ayahRef.setText(SaraAyat.reference(i));
            ayah.animate().alpha(1f).setDuration(1600).start();
        }).start();
        ayahRef.animate().alpha(0f).setDuration(1200).withEndAction(() -> ayahRef.animate().alpha(1f).setDuration(1600).start()).start();
    }

    /** Moves the whole column by a few percent of the screen, slowly, so no pixel stays lit in one place. */
    private void drift() {
        if (root == null || column == null) return;
        int w = root.getWidth(), h = root.getHeight();
        if (w == 0 || h == 0) return;
        float dx = (random.nextFloat() * 2f - 1f) * w * 0.05f;
        float dy = (random.nextFloat() * 2f - 1f) * h * 0.06f;
        column.animate().translationX(dx).translationY(dy).setDuration(4000).start();
    }
}
