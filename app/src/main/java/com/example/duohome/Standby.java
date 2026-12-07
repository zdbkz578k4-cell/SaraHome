package com.example.duohome;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Random;

/**
 * 4.9.0-car: the standby screen. When the car stands and nobody has touched the screen for a few minutes (three by
 * default), the home gives way to a large clock on black, the screen dimmed; the words move a little every minute so
 * nothing burns into the screen. Any touch brings the home back (that touch does nothing else).
 */
final class Standby {
    static final String PREF_MIN = "standby_min"; // 0 off; 3 by default
    static final int[] CHOICES = {0, 1, 3, 5, 10};

    private final CarHome tv;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private FrameLayout overlay;
    private LinearLayout box;
    private TextView clock, line, playing;
    private boolean resumed;
    private boolean swallowing;
    private long lastTouch;

    Standby(CarHome tv) {
        this.tv = tv;
    }

    /** The home's units: the 1280×720 layout the design was drawn on. */
    private int px(float v) {
        int w = tv.view.getWidth(), h = tv.view.getHeight();
        float u = w > 0 && h > 0 ? Math.min(w / 1280f, h / 720f) : 1f;
        return Math.round(v * u);
    }

    static int minutes(android.content.SharedPreferences p) {
        return p.getInt(PREF_MIN, 3);
    }

    private final Runnable check = this::check;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (overlay == null) return;
            fill();
            // A small move each minute keeps the screen from keeping a ghost of the clock.
            int dx = px(60), dy = px(40);
            box.animate().translationX(random.nextInt(2 * dx + 1) - dx).translationY(random.nextInt(2 * dy + 1) - dy)
                    .setDuration(CarUi.still() ? 0 : 1500).start();
            handler.postDelayed(this, 60000L - System.currentTimeMillis() % 60000L + 50L);
        }
    };

    void resume() {
        resumed = true;
        touched();
    }

    void pause() {
        resumed = false;
        handler.removeCallbacks(check);
        hide();
    }

    /** Every touch and key: the timer starts again. */
    void touched() {
        lastTouch = SystemClock.uptimeMillis();
        handler.removeCallbacks(check);
        int m = minutes(tv.home.prefs);
        if (resumed && m > 0) handler.postDelayed(check, m * 60000L);
    }

    /** Called with every touch on the home; true when the standby takes it (the touch that wakes the home). */
    boolean intercept(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            touched();
            if (overlay != null) {
                hide();
                swallowing = true;
                return true;
            }
            swallowing = false;
            return false;
        }
        if (swallowing) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallowing = false;
            return true;
        }
        return false;
    }

    boolean showing() {
        return overlay != null;
    }

    private void check() {
        int m = minutes(tv.home.prefs);
        if (!resumed || m <= 0 || overlay != null) return;
        long idle = SystemClock.uptimeMillis() - lastTouch;
        boolean busy = tv.drive.kmh() >= 5f
                || (tv.home.tvDialog != null && tv.home.tvDialog.isShowing());
        if (idle < m * 60000L - 500L || busy) {
            handler.postDelayed(check, busy ? 30000L : Math.max(1000L, m * 60000L - idle));
            return;
        }
        show();
    }

    private void show() {
        overlay = new FrameLayout(tv.home);
        overlay.setBackgroundColor(Color.BLACK);
        overlay.setClickable(true);
        overlay.setLayoutDirection(L10n.dir());
        overlay.setContentDescription(L10n.t("شاشة الانتظار"));
        box = new LinearLayout(tv.home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        clock = new TextView(tv.home);
        clock.setTextColor(0xFFCFC8B8);
        clock.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(150));
        clock.setTypeface(Fonts.of(600));
        clock.setIncludeFontPadding(false);
        clock.setGravity(Gravity.CENTER);
        box.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        line = small(0xFF77726A, 22);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = px(14);
        box.addView(line, lp);
        playing = small(0xFF5E5A53, 18);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-2, -2);
        pp.topMargin = px(30);
        box.addView(playing, pp);
        overlay.addView(box, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        fill();
        tv.view.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        overlay.setElevation(px(40));
        brightness(0.05f);
        if (!CarUi.still()) {
            overlay.setAlpha(0f);
            overlay.animate().alpha(1f).setDuration(900).start();
        }
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 60000L - System.currentTimeMillis() % 60000L + 50L);
    }

    private TextView small(int color, float size) {
        TextView t = new TextView(tv.home);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(400));
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        return t;
    }

    private void fill() {
        Date now = new Date();
        clock.setText(L10n.local(new SimpleDateFormat("h:mm", L10n.locale()).format(now)));
        StringBuilder s = new StringBuilder(new SimpleDateFormat(L10n.t("EEEE، d MMMM"), L10n.dateLocale()).format(now));
        Weather.Now w = Weather.cached(tv.home.prefs);
        if (w != null) s.append("  ·  ").append(Math.round(w.temp)).append("°");
        line.setText(L10n.local(s.toString()));
        String p = tv.deck.playingTitle();
        playing.setText(TextUtils.isEmpty(p) ? "" : "♪  " + p);
        playing.setVisibility(TextUtils.isEmpty(p) ? View.GONE : View.VISIBLE);
    }

    void hide() {
        handler.removeCallbacks(tick);
        if (overlay == null) return;
        tv.view.removeView(overlay);
        overlay = null;
        brightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
    }

    private void brightness(float b) {
        try {
            WindowManager.LayoutParams lp = tv.home.getWindow().getAttributes();
            lp.screenBrightness = b;
            tv.home.getWindow().setAttributes(lp);
        } catch (Exception ignored) {
        }
    }
}
