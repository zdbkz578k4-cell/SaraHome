package com.example.duohome;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Random;

/**
 * 4.12.1-tv «وضع الهدوء»: after some minutes on the home with no key pressed, the cards give way to the wallpaper
 * with a large clock, the date, and three glass chips — today's weather, the match on now (or next), and the app to
 * continue with. Any key brings the home back (that key does nothing else). The text drifts a few pixels every
 * minute so nothing stays on one spot of the panel. Nothing here is religious; the «سكينة» screen saver is separate.
 */
final class CalmMode {
    static final String PREF_ON = "tv_calm_mode";
    static final String PREF_MINUTES = "tv_calm_minutes";
    private static final long CHECK_MS = 30_000L;

    private final TvHome tv;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private FrameLayout layer;
    private View backdrop;
    private LinearLayout content;
    private TextView clock;
    private TextView date;
    private LinearLayout chips;
    private long lastKey = System.currentTimeMillis();
    private int swallowUp = -1;
    private boolean running;

    CalmMode(TvHome tv) {
        this.tv = tv;
    }

    static boolean on(SharedPreferences prefs) {
        return prefs.getBoolean(PREF_ON, true);
    }

    static int minutes(SharedPreferences prefs) {
        return Math.max(2, Math.min(60, prefs.getInt(PREF_MINUTES, 10)));
    }

    boolean showing() {
        return layer != null;
    }

    private final Runnable check = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            long now = System.currentTimeMillis();
            if (layer == null && on(tv.home.prefs) && now - lastKey >= minutes(tv.home.prefs) * 60_000L && quiet()) {
                show();
            }
            handler.postDelayed(this, CHECK_MS);
        }
    };

    /** No window, menu or move mode open over the home. */
    private boolean quiet() {
        if (tv.home.tvDialog != null && tv.home.tvDialog.isShowing()) return false;
        if (tv.isMovingApp()) return false;
        return tv.view.isAttachedToWindow() && tv.view.hasWindowFocus();
    }

    void resume() {
        running = true;
        lastKey = System.currentTimeMillis();
        handler.removeCallbacks(check);
        handler.postDelayed(check, CHECK_MS);
    }

    void pause() {
        running = false;
        handler.removeCallbacks(check);
        hide();
    }

    /** Each key resets the wait; while the calm screen shows, the first key only closes it. */
    boolean key(KeyEvent e) {
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            return false; // the volume changes without waking the home
        }
        lastKey = System.currentTimeMillis();
        if (e.getAction() == KeyEvent.ACTION_UP && e.getKeyCode() == swallowUp) {
            swallowUp = -1;
            return true;
        }
        if (layer == null) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            swallowUp = e.getKeyCode();
            hide();
        }
        return true;
    }

    private void show() {
        layer = new FrameLayout(tv.home);
        layer.setClickable(true);
        layer.setOnClickListener(v -> hide());
        layer.setLayoutDirection(Lang.dir());
        backdrop = new View(tv.home);
        backdrop.setBackground(TvBackdrops.createDrawable(tv.home, tv.theme, false));
        layer.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
        View veil = new View(tv.home);
        veil.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x14000000, 0x33000000, 0x9E000000}));
        layer.addView(veil, new FrameLayout.LayoutParams(-1, -1));

        content = new LinearLayout(tv.home);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.START | Gravity.BOTTOM);
        content.setPadding(tv.px(70), tv.px(40), tv.px(70), tv.px(40));
        clock = tv.text("", 92f, Color.WHITE, 700);
        clock.setShadowLayer(tv.px(14), 0, tv.px(3), 0x66000000);
        content.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        date = tv.text("", 18f, 0xE6FFFFFF, 500);
        date.setShadowLayer(tv.px(8), 0, tv.px(2), 0x66000000);
        content.addView(date, new LinearLayout.LayoutParams(-2, -2));
        chips = new LinearLayout(tv.home);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.topMargin = tv.px(18);
        content.addView(chips, cLp);
        layer.addView(content, new FrameLayout.LayoutParams(-1, -1, Gravity.BOTTOM));
        TextView hint = tv.text(Lang.t("وضع الهدوء · أي زر يعيد الرئيسية"), 11f, 0x99FFFFFF, 500);
        FrameLayout.LayoutParams hLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        hLp.setMargins(tv.px(70), tv.px(26), tv.px(70), 0);
        layer.addView(hint, hLp);

        update();
        layer.setAlpha(0f);
        tv.view.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        layer.animate().alpha(1f).setDuration(CarUi.still() ? 0L : 600L).start();
        drift();
    }

    void hide() {
        if (layer == null) return;
        final FrameLayout gone = layer;
        layer = null;
        backdrop = null;
        gone.animate().cancel();
        gone.animate().alpha(0f).setDuration(CarUi.still() ? 0L : 220L).withEndAction(() -> tv.view.removeView(gone)).start();
        tv.restoreFocus();
    }

    /** The minute tick: the clock, the chips, and a small drift. */
    void minute() {
        if (layer == null) return;
        update();
        drift();
    }

    private void drift() {
        if (content == null) return;
        int r = tv.px(10);
        content.animate().translationX(random.nextInt(2 * r + 1) - r).translationY(random.nextInt(2 * r + 1) - r)
                .setDuration(CarUi.still() ? 0L : 4000L).start();
        if (backdrop != null && !CarUi.still()) {
            float to = backdrop.getScaleX() > 1.02f ? 1f : 1.05f;
            backdrop.animate().scaleX(to).scaleY(to).setDuration(55_000L).start();
        }
    }

    private void update() {
        HomeActivity home = tv.home;
        long now = System.currentTimeMillis();
        clock.setText(home.localDigits(ArabicText.timeFormat(home).format(new Date(now))));
        date.setText(new SimpleDateFormat(Lang.t("EEEE d MMMM"), Lang.locale()).format(new Date(now)));
        chips.removeAllViews();

        Weather.Now w = Weather.cached(home.prefs);
        if (w != null) {
            String sub = (w.rainToday >= 0 ? Lang.t("مطر") + " " + home.localDigits(w.rainToday) + "٪" : "")
                    + (w.wind >= 0 ? " · " + Lang.t("رياح") + " " + home.localDigits((int) Math.round(w.wind)) + " " + Lang.t("كم/س") : "")
                    + (w.humidity >= 0 ? " · " + Lang.t("رطوبة") + " " + home.localDigits(w.humidity) + "٪" : "");
            chip(new Weather.Icon(Weather.iconType(w.code, w.day), 0xFFFFE599, tv.px(26)), null,
                    home.localDigits((int) Math.round(w.temp)) + "° " + Places.hereName(home, home.prefs), sub);
        }

        Matches.Match m = match(Matches.cached(home.prefs), now);
        if (m != null) {
            String title = m.live ? "● " + Lang.t("مباشر") + "  " + m.home + " " + home.localDigits(m.homeScore) + " - "
                    + home.localDigits(m.awayScore) + " " + m.away
                    : m.home + " × " + m.away;
            String sub = m.live ? (m.clock == null ? "" : home.localDigits(m.clock)) + (m.league == null ? "" : " · " + m.league)
                    : Lang.t("تبدأ") + " " + home.localDigits(ArabicText.timeFormat(home).format(new Date(m.time)))
                    + (m.league == null ? "" : " · " + m.league);
            chip(null, "⚽", title, sub);
        }

        String go = SmartDock.continueKey(home.prefs, now);
        if (go != null) {
            for (HomeActivity.AppEntry e : home.tvApps()) {
                if (go.equals(e.key) || go.equals(e.pkg)) {
                    chip(null, "▶", Lang.t("تابع:") + " " + e.label, Lang.t("آخر تطبيق فتحته"));
                    break;
                }
            }
        }
    }

    /** The match on now, or the next one in the coming twelve hours. */
    private static Matches.Match match(List<Matches.Match> all, long now) {
        Matches.Match next = null;
        for (Matches.Match m : all) {
            if (m.live) return m;
            if (m.time > now && m.time - now < 12L * 3600_000L && (next == null || m.time < next.time)) next = m;
        }
        return next;
    }

    private void chip(android.graphics.drawable.Drawable icon, String glyph, String title, String sub) {
        LinearLayout c = new LinearLayout(tv.home);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(tv.px(16), tv.px(10), tv.px(16), tv.px(10));
        c.setBackground(tv.glassBox(0x30FFFFFF, 0x66FFFFFF, tv.px(20)));
        if (icon != null) {
            ImageView iv = new ImageView(tv.home);
            iv.setImageDrawable(icon);
            c.addView(iv, new LinearLayout.LayoutParams(tv.px(30), tv.px(30)));
        } else {
            c.addView(tv.text(glyph, 20f, Color.WHITE, 700));
        }
        LinearLayout t = new LinearLayout(tv.home);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(tv.px(10), 0, 0, 0);
        TextView a = tv.text(title, 14f, Color.WHITE, 700);
        a.setSingleLine(true);
        t.addView(a);
        if (sub != null && !sub.isEmpty()) {
            TextView b = tv.text(sub.startsWith(" · ") ? sub.substring(3) : sub, 11.5f, 0xCCFFFFFF, 500);
            b.setSingleLine(true);
            t.addView(b);
        }
        c.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        if (chips.getChildCount() > 0) lp.setMarginStart(tv.px(12));
        chips.addView(c, lp);
    }
}
