package com.example.duohome;

import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * 4.8.6-car: «يُشغَّل الآن» in the right card, in the place of the news (the prayer times above it stay). It shows
 * what another app or source plays (cover, title, artist, the time bar) with previous, play/pause and next; the
 * source chip opens «المصادر» (every active source: an app, the phone over Bluetooth, USB, FM ...).
 *
 * Its own file, apart from the home's screen ({@link CarHome}): the home only gives it a slot and a theme.
 */
final class NowPlayingCard implements NowPlaying.Listener {
    private final CarHome home;
    final NowPlaying player;
    final LinearLayout view;

    private final TextView head;
    private final TextView sourceChip;
    private final TextView newsPill;
    private final FrameLayout artFrame;
    private final ImageView art;
    private final TextView artLetter;
    private final TextView title;
    private final TextView artist;
    private final View barTrack;
    private final View barFill;
    private final TextView elapsed;
    private final TextView total;
    private final LinearLayout controls;
    private final TextView prev;
    private final TextView play;
    private final TextView next;
    private final TextView note;
    private final TextView action;
    private final LinearLayout trackBox;

    /** Shown in place of the news (the home switches the two). */
    private boolean shown;
    private boolean wasPlaying;
    private Bitmap lastArt;
    private Runnable onShowNews;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTime();
            if (shown && player.playing()) view.postDelayed(this, 1000);
        }
    };

    NowPlayingCard(CarHome home) {
        this.home = home;
        this.player = new NowPlaying(home.home, home.home.prefs, this);

        view = new LinearLayout(home.home);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setLayoutDirection(L10n.dir());
        view.setVisibility(View.GONE);
        view.setClickable(true);

        // The head: «يُشغَّل الآن», the source chip, and «الأخبار» to go back.
        LinearLayout row = new LinearLayout(home.home);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        head = home.text(L10n.t("يُشغَّل الآن"), 13f, home.theme.gold, 700);
        home.fitText(head, 13f, 0.75f);
        row.addView(head, new LinearLayout.LayoutParams(0, -2, 1f));
        sourceChip = home.text("", 11f, home.theme.textPrimary, 700);
        sourceChip.setSingleLine(true);
        sourceChip.setEllipsize(TextUtils.TruncateAt.END);
        sourceChip.setMaxWidth(home.px(120));
        sourceChip.setGravity(Gravity.CENTER);
        sourceChip.setPadding(home.px(10), home.px(4), home.px(10), home.px(4));
        sourceChip.setContentDescription(L10n.t("المصادر"));
        sourceChip.setOnClickListener(v -> {
            CarUi.pulse(v);
            openSources();
        });
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(-2, -2);
        scLp.setMarginStart(home.px(6));
        row.addView(sourceChip, scLp);
        newsPill = home.text(L10n.t("الأخبار"), 11f, home.theme.textPrimary, 700);
        newsPill.setGravity(Gravity.CENTER);
        newsPill.setPadding(home.px(10), home.px(4), home.px(10), home.px(4));
        newsPill.setOnClickListener(v -> {
            CarUi.squash(v);
            if (onShowNews != null) onShowNews.run();
        });
        LinearLayout.LayoutParams npLp = new LinearLayout.LayoutParams(-2, -2);
        npLp.setMarginStart(home.px(6));
        row.addView(newsPill, npLp);
        view.addView(row, new LinearLayout.LayoutParams(-1, -2));

        // The track: the cover at the start, the words beside it.
        trackBox = new LinearLayout(home.home);
        trackBox.setOrientation(LinearLayout.HORIZONTAL);
        trackBox.setGravity(Gravity.CENTER_VERTICAL);
        artFrame = new FrameLayout(home.home);
        artFrame.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), home.px(14));
            }
        });
        artFrame.setClipToOutline(true);
        art = new ImageView(home.home);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artFrame.addView(art, new FrameLayout.LayoutParams(-1, -1));
        artLetter = home.text("♪", 30f, 0xFFFFFFFF, 700);
        artLetter.setGravity(Gravity.CENTER);
        artFrame.addView(artLetter, new FrameLayout.LayoutParams(-1, -1));
        artFrame.setOnClickListener(v -> player.openSource(player.source()));
        trackBox.addView(artFrame, new LinearLayout.LayoutParams(home.px(92), home.px(92)));
        LinearLayout words = new LinearLayout(home.home);
        words.setOrientation(LinearLayout.VERTICAL);
        title = home.text("", 16f, home.theme.textPrimary, 700);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        words.addView(title, new LinearLayout.LayoutParams(-1, -2));
        artist = home.text("", 12.5f, home.theme.textSecondary, 600);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        artist.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
        aLp.topMargin = home.px(3);
        words.addView(artist, aLp);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(0, -2, 1f);
        wLp.setMarginStart(home.px(12));
        trackBox.addView(words, wLp);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        tbLp.topMargin = home.px(10);
        view.addView(trackBox, tbLp);

        // The time bar: a tap on it seeks, where the source allows.
        FrameLayout bar = new FrameLayout(home.home);
        barTrack = new View(home.home);
        bar.addView(barTrack, new FrameLayout.LayoutParams(-1, home.px(5), Gravity.CENTER_VERTICAL));
        barFill = new View(home.home);
        bar.addView(barFill, new FrameLayout.LayoutParams(0, home.px(5), Gravity.CENTER_VERTICAL | Gravity.START));
        bar.setOnTouchListener((v, e) -> {
            if (e.getAction() != android.view.MotionEvent.ACTION_UP || !player.canSeek()) return true;
            float f = e.getX() / Math.max(1, v.getWidth());
            if (v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) f = 1f - f;
            player.seek((long) (Math.max(0f, Math.min(1f, f)) * player.duration()));
            return true;
        });
        view.addView(bar, new LinearLayout.LayoutParams(-1, home.px(22)));
        LinearLayout times = new LinearLayout(home.home);
        times.setOrientation(LinearLayout.HORIZONTAL);
        elapsed = home.text("", 10.5f, home.theme.textSecondary, 600);
        times.addView(elapsed, new LinearLayout.LayoutParams(0, -2, 1f));
        total = home.text("", 10.5f, home.theme.textSecondary, 600);
        times.addView(total, new LinearLayout.LayoutParams(-2, -2));
        view.addView(times, new LinearLayout.LayoutParams(-1, -2));

        // The controls: rings like the Quran card's, play in the middle.
        controls = new LinearLayout(home.home);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        prev = control("⏮", L10n.t("السابق"), 44, v -> player.previous());
        play = control("▶", L10n.t("تشغيل أو إيقاف"), 52, v -> player.playPause());
        next = control("⏭", L10n.t("التالي"), 44, v -> player.next());
        // In a right-to-left row the first child is on the right: «السابق» on the right, as the Quran card.
        controls.addView(prev, ringLp(44));
        controls.addView(play, ringLp(52));
        controls.addView(next, ringLp(44));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
        cLp.topMargin = home.px(4);
        view.addView(controls, cLp);

        // When there is nothing to show: a line saying why, and the one action that helps.
        note = home.text("", 13f, home.theme.textSecondary, 600);
        note.setGravity(Gravity.CENTER);
        note.setVisibility(View.GONE);
        view.addView(note, new LinearLayout.LayoutParams(-1, -2));
        action = home.text("", 13f, 0xFF141008, 700);
        action.setGravity(Gravity.CENTER);
        action.setPadding(home.px(14), home.px(8), home.px(14), home.px(8));
        action.setVisibility(View.GONE);
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(-2, -2);
        acLp.gravity = Gravity.CENTER_HORIZONTAL;
        acLp.topMargin = home.px(10);
        view.addView(action, acLp);

        restyle();
    }

    private TextView control(String mark, String desc, int size, View.OnClickListener click) {
        TextView b = home.text(mark, size >= 50 ? 18f : 14f, home.theme.textPrimary, 700);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(desc);
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        return b;
    }

    private LinearLayout.LayoutParams ringLp(int size) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(home.px(size), home.px(size));
        lp.setMargins(home.px(9), 0, home.px(9), 0);
        return lp;
    }

    void setOnShowNews(Runnable r) {
        onShowNews = r;
    }

    /** The home shows the card (true) or the news (false). */
    void setShown(boolean on) {
        shown = on;
        view.setVisibility(on ? View.VISIBLE : View.GONE);
        view.removeCallbacks(tick);
        if (on) {
            render();
            if (player.playing()) view.post(tick);
        }
    }

    boolean shown() {
        return shown;
    }

    void resume() {
        player.start();
    }

    void pause() {
        view.removeCallbacks(tick);
        player.stop();
    }

    /** A source started playing while the news was in front: the home may bring the card forward. */
    private Runnable onStarted;

    void setOnStarted(Runnable r) {
        onStarted = r;
    }

    @Override
    public void nowPlayingChanged() {
        boolean playing = player.playing();
        if (playing && !wasPlaying && !shown && onStarted != null) onStarted.run();
        wasPlaying = playing;
        if (shown) {
            render();
            view.removeCallbacks(tick);
            if (playing) view.post(tick);
        }
    }

    /** Colours after the backdrop changed (the card follows the home's theme like the news it replaces). */
    void restyle() {
        TvBackdrops.Theme t = home.theme;
        head.setTextColor(t.gold);
        title.setTextColor(t.textPrimary);
        artist.setTextColor(t.textSecondary);
        elapsed.setTextColor(t.textSecondary);
        total.setTextColor(t.textSecondary);
        note.setTextColor(t.textSecondary);
        int chipFill = t.light ? 0x1F8A5A2E : 0x24FFFFFF;
        sourceChip.setTextColor(t.light ? 0xFF8A5A2E : 0xFFF5D07A);
        sourceChip.setBackground(home.glassBox(chipFill, t.activePrayerBorder, home.px(999)));
        newsPill.setTextColor(t.textPrimary);
        newsPill.setBackground(home.glassBox(t.light ? 0x12000000 : 0x1AFFFFFF, android.graphics.Color.TRANSPARENT, home.px(999)));
        barTrack.setBackground(home.glassBox(t.light ? 0x1F000000 : 0x2EFFFFFF, android.graphics.Color.TRANSPARENT, home.px(3)));
        barFill.setBackground(home.glassBox(t.light ? 0xFF1C1B18 : t.gold, android.graphics.Color.TRANSPARENT, home.px(3)));
        int ring = t.light ? 0x249A6A1E : 0x29FFFFFF;
        prev.setBackground(home.glassBox(ring, t.activePrayerBorder, home.px(22)));
        next.setBackground(home.glassBox(ring, t.activePrayerBorder, home.px(22)));
        prev.setTextColor(t.textPrimary);
        next.setTextColor(t.textPrimary);
        // Play is the anchor: black on the day cards, gold at night.
        play.setBackground(home.glassBox(t.light ? 0xFF070705 : t.gold, android.graphics.Color.TRANSPARENT, home.px(26)));
        play.setTextColor(t.light ? 0xFFFFFFFF : 0xFF141008);
        action.setBackground(home.glassBox(t.light ? 0xFF070705 : t.gold, android.graphics.Color.TRANSPARENT, home.px(14)));
        action.setTextColor(t.light ? 0xFFFFFFFF : 0xFF141008);
        artFrame.setBackground(artFill());
        if (shown) render();
    }

    private GradientDrawable artFill() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF2E3A59, 0xFF8A5A2E, 0xFFF5D07A});
        g.setCornerRadius(home.px(14));
        return g;
    }

    private void render() {
        boolean permitted = NowPlaying.permitted(home.home);
        boolean has = permitted && player.has();
        trackBox.setVisibility(has ? View.VISIBLE : View.GONE);
        controls.setVisibility(has ? View.VISIBLE : View.GONE);
        ((View) barTrack.getParent()).setVisibility(has && player.duration() > 0 ? View.VISIBLE : View.INVISIBLE);
        elapsed.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
        total.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
        note.setVisibility(has ? View.GONE : View.VISIBLE);
        action.setVisibility(has ? View.GONE : View.VISIBLE);
        sourceChip.setVisibility(permitted ? View.VISIBLE : View.GONE);
        if (!permitted) {
            note.setText(L10n.t("لعرض ما يشغّله Spotify أو أنغامي أو الجوال عبر البلوتوث هنا، اسمح لسارة هوم بالوصول إلى الإشعارات (مرة واحدة)."));
            action.setText(L10n.t("اسمح الآن"));
            action.setOnClickListener(v -> openGrant());
            return;
        }
        if (!has) {
            sourceChip.setText(L10n.t("المصادر"));
            note.setText(L10n.t("لا شيء يُشغَّل الآن. شغّل مقطعًا من تطبيق أو من جوالك عبر البلوتوث."));
            action.setText(L10n.t("اختر مصدرًا"));
            action.setOnClickListener(v -> openSources());
            return;
        }
        String src = player.source();
        sourceChip.setText(player.label(src) + (player.activeSources().size() > 1 ? "  ▾" : ""));
        String t = player.title();
        title.setText(t.isEmpty() ? player.label(src) : t);
        artist.setText(player.artist());
        Bitmap b = player.art();
        if (b != lastArt) {
            lastArt = b;
            art.setImageBitmap(b);
        }
        artLetter.setVisibility(b == null ? View.VISIBLE : View.GONE);
        play.setText(player.playing() ? "⏸" : "▶");
        boolean skip = player.canSkip();
        prev.setAlpha(skip ? 1f : 0.4f);
        next.setAlpha(skip ? 1f : 0.4f);
        updateTime();
    }

    private void updateTime() {
        long d = player.duration();
        long p = player.position();
        if (d <= 0 || p < 0) {
            elapsed.setText("");
            total.setText("");
            setFill(0f);
            return;
        }
        elapsed.setText(clock(p));
        total.setText(clock(d));
        setFill(p / (float) d);
    }

    private void setFill(float f) {
        View track = barTrack;
        int w = track.getWidth();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) barFill.getLayoutParams();
        int want = Math.round(Math.max(0f, Math.min(1f, f)) * w);
        if (lp.width != want) {
            lp.width = want;
            barFill.setLayoutParams(lp);
        }
        if (w == 0) track.post(this::updateTime); // first layout not done yet
    }

    private static String clock(long ms) {
        long s = ms / 1000;
        long h = s / 3600;
        String out = h > 0 ? h + ":" + two((s / 60) % 60) + ":" + two(s % 60) : (s / 60) + ":" + two(s % 60);
        return L10n.digits(out);
    }

    private static String two(long v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    private void openGrant() {
        try {
            home.home.startActivity(NowPlaying.grantIntent(home.home));
            L10n.toast(home.home, L10n.t("فعّل «سارة هوم» في القائمة ثم ارجع"), android.widget.Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Net.warn("now playing grant", e);
        }
    }

    /**
     * «المصادر»: every active source first (an app, the phone over Bluetooth, USB, FM ...), the chosen one ticked;
     * then the players installed here that are not playing (a tap opens them), then the Bluetooth settings.
     */
    void openSources() {
        if (!NowPlaying.permitted(home.home)) {
            openGrant();
            return;
        }
        final List<String> active = player.activeSources();
        final List<String> idle = player.installedPlayers();
        idle.removeAll(active);
        final java.util.ArrayList<String> rows = new java.util.ArrayList<>();
        final java.util.ArrayList<Runnable> acts = new java.util.ArrayList<>();
        int checked = -1;
        for (String pkg : active) {
            if (pkg.equals(player.source())) checked = rows.size();
            rows.add(player.label(pkg) + L10n.t(" · يعمل"));
            acts.add(() -> {
                player.choose(pkg);
                if (onStarted != null) onStarted.run();
            });
        }
        // 4.8.6-car: every audio app on the box; «شغّل» starts it from here (its screen opens if it needs to).
        for (String pkg : idle) {
            rows.add(L10n.t("شغّل ") + player.label(pkg));
            acts.add(() -> {
                L10n.toast(home.home, L10n.t("يبدأ ") + player.label(pkg) + "…", android.widget.Toast.LENGTH_SHORT).show();
                player.resume(pkg);
            });
        }
        rows.add(L10n.t("بلوتوث: صِل جوالك"));
        acts.add(() -> player.openSource("com.android.bluetooth"));
        home.showTvListDialog(L10n.t("المصادر"), rows.toArray(new String[0]), checked,
                home.home.getString(R.string.cancel), null, pick -> {
                    if (pick >= 0 && pick < acts.size()) acts.get(pick).run();
                });
    }
}
