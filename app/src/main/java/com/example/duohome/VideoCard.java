package com.example.duohome;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.duohome.tube.CardTube;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.Player;

/**
 * 5.4.0-car: YouTube in the home's start card (the mockup «SmartTube مثبت داخل البطاقة»). SmartTube's engine and player
 * are built into the launcher (engine/stengine), so the video plays inside the card itself, not in another app's window.
 * The card: the picture, its title and time, back 10 s / play / ahead 10 s, and «ملء الشاشة». A video comes from a
 * YouTube link (typed, or pasted from the clipboard); the last one is remembered with where it stopped.
 * The engine starts only when a video is first asked for.
 */
final class VideoCard implements CardTube.Listener {
    private static final String PREF_ID = "tube_last_id", PREF_TITLE = "tube_last_title", PREF_POS = "tube_last_pos";

    private final CarHome tv;
    private final HomeActivity home;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private CardTube tube;

    // What is known of the video, kept across the card's rebuilds.
    private String title, error;
    private boolean loading, playing, ended;
    /** Paused by a touch or the wheel (not by the home leaving): the wheel's play brings it back. */
    private boolean userPaused;
    private float aspect = 16f / 9f;

    // The card's views (made again by build()).
    private float u = 1f;
    private boolean day = true;
    private int ink, sub;
    private AspectFrame frame;
    private TextureView screen;
    private TextView titleView, timeView, hintView;
    private ImageView playBtn;
    private LinearLayout hintBox;

    // Full screen
    private FrameLayout full;
    private AspectFrame fullFrame;
    private LinearLayout fullBar;
    private ImageView fullPlay;
    private TextView fullTime;
    private TextView fullHint;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTime();
            if (tube != null && (playing || loading)) handler.postDelayed(this, 1000L);
        }
    };

    private final Runnable hideBar = () -> {
        if (fullBar != null && playing) fullBar.animate().alpha(0f).setDuration(250L).start();
    };

    VideoCard(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        title = home.prefs.getString(PREF_TITLE, null);
    }

    // ================================================================ the card

    private int px(float units) {
        return Math.round(units * u);
    }

    /** The video part of the start card: the picture, the title and time, the buttons. */
    View build(float u, boolean day, int ink, int sub) {
        this.u = u;
        this.day = day;
        this.ink = ink;
        this.sub = sub;
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);

        FrameLayout box = new FrameLayout(home);
        box.setBackgroundColor(0xFF05080F);
        rounded(box, 18);
        frame = new AspectFrame(home);
        frame.setRatio(aspect);
        screen = new TextureView(home);
        frame.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        box.addView(frame, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        // Before a video, and while it loads or fails: a word over the dark picture.
        hintBox = new LinearLayout(home);
        hintBox.setOrientation(LinearLayout.VERTICAL);
        hintBox.setGravity(Gravity.CENTER);
        ImageView hi = new ImageView(home);
        hi.setImageDrawable(new DeckIcon(home, DeckIcon.VIDEO, 0xFFFF4E45, px(44)));
        hintBox.addView(hi, new LinearLayout.LayoutParams(px(44), px(44)));
        hintView = label("", 15, 0xE6FFFFFF, false);
        hintView.setGravity(Gravity.CENTER);
        hintView.setSingleLine(false);
        hintView.setMaxLines(3);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = px(8);
        hintView.setPadding(px(14), 0, px(14), 0);
        hintBox.addView(hintView, hl);
        box.addView(hintBox, new FrameLayout.LayoutParams(-1, -1));
        box.setClickable(true);
        box.setContentDescription(L10n.t("يوتيوب"));
        box.setOnClickListener(v -> {
            if (tube == null || error != null || ended) askLink(); else toggle();
        });
        box.setOnLongClickListener(v -> {
            askLink();
            return true;
        });
        col.addView(box, new LinearLayout.LayoutParams(-1, px(170)));

        LinearLayout info = new LinearLayout(home);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        titleView = label("", 17, ink, true);
        info.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));
        timeView = label("", 14, sub, false);
        timeView.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(8));
        info.addView(timeView, tl);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-1, -2);
        il.topMargin = px(10);
        col.addView(info, il);

        LinearLayout ctl = new LinearLayout(home);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.addView(roundBtn(DeckIcon.BACK10, L10n.t("رجوع 10 ثوانٍ"), v -> seek(-10_000), 46));
        playBtn = roundBtn(DeckIcon.PLAY, L10n.t("تشغيل المقطع أو إيقافه"), v -> {
            if (tube == null || error != null || ended) askLink(); else toggle();
        }, 52);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(52), px(52));
        pl.setMarginStart(px(10));
        pl.setMarginEnd(px(10));
        ctl.addView(playBtn, pl);
        ctl.addView(roundBtn(DeckIcon.FWD10, L10n.t("تقديم 10 ثوانٍ"), v -> seek(10_000), 46));
        ctl.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout fs = new LinearLayout(home);
        fs.setOrientation(LinearLayout.HORIZONTAL);
        fs.setGravity(Gravity.CENTER);
        fs.setPadding(px(14), 0, px(14), 0);
        fs.setBackground(fill(day ? 0xFFF1F5F9 : 0x1AFFFFFF, 999));
        ImageView fi = new ImageView(home);
        fi.setImageDrawable(new DeckIcon(home, DeckIcon.FULLSCREEN, ink, px(22)));
        fs.addView(fi, new LinearLayout.LayoutParams(px(22), px(22)));
        TextView ft = label(L10n.t("ملء الشاشة"), 15, ink, true);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-2, -2);
        fl.setMarginStart(px(6));
        fs.addView(ft, fl);
        clickable(fs, L10n.t("ملء الشاشة"), v -> openFull());
        ctl.addView(fs, new LinearLayout.LayoutParams(-2, px(46)));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = px(10);
        col.addView(ctl, cl);

        if (tube != null && full == null) tube.attach(screen);
        paint();
        return col;
    }

    private void rounded(View v, float radius) {
        final float r = px(radius);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        v.setClipToOutline(true);
    }

    private GradientDrawable fill(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        return g;
    }

    private TextView label(String s, float size, int color, boolean bold) {
        TextView t = new TextView(home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTextDirection(L10n.textDir());
        t.setGravity(L10n.startGravity() | Gravity.CENTER_VERTICAL);
        return t;
    }

    private void clickable(View v, String desc, View.OnClickListener click) {
        v.setContentDescription(desc);
        v.setClickable(true);
        v.setOnClickListener(x -> {
            CarUi.squash(x);
            click.onClick(x);
        });
    }

    private ImageView roundBtn(int icon, String desc, View.OnClickListener click, int size) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new DeckIcon(home, icon, ink, px(24)));
        b.setBackground(fill(day ? 0xFFF1F5F9 : 0x1AFFFFFF, 999));
        clickable(b, desc, click);
        b.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        return b;
    }

    /** Puts what is known of the video on the card (and on the full screen). */
    private void paint() {
        if (titleView == null) return;
        String hint = null;
        if (error != null) hint = error + "\n" + L10n.t("المس لمقطع آخر");
        else if (loading) hint = L10n.t("يُحمَّل المقطع…");
        else if (tube == null) hint = title != null ? L10n.t("المس لتكمل المشاهدة") : L10n.t("المس لتشغيل مقطع من يوتيوب");
        else if (ended) hint = L10n.t("انتهى المقطع · المس لمقطع آخر");
        hintBox.setVisibility(hint == null ? View.GONE : View.VISIBLE);
        if (hint != null) hintView.setText(hint);
        titleView.setText(title != null ? title : L10n.t("يوتيوب"));
        int playIcon = playing || loading ? DeckIcon.PAUSE : DeckIcon.PLAY;
        playBtn.setImageDrawable(new DeckIcon(home, playIcon, 0xFFFFFFFF, px(26)));
        playBtn.setBackground(fill(0xFFEF4444, 999));
        if (fullPlay != null) fullPlay.setImageDrawable(new DeckIcon(home, playIcon, 0xFFFFFFFF, px(30)));
        if (fullHint != null) {
            String fh = error != null ? error : loading ? L10n.t("يُحمَّل المقطع…") : ended ? L10n.t("انتهى المقطع") : null;
            fullHint.setVisibility(fh == null ? View.GONE : View.VISIBLE);
            if (fh != null) fullHint.setText(fh);
            // The bar stays while nothing moves on the screen, and goes a moment after the video moves.
            if (!playing) {
                showBar();
            } else {
                handler.removeCallbacks(hideBar);
                handler.postDelayed(hideBar, 3500L);
            }
        }
        updateTime();
    }

    private void updateTime() {
        String t = "";
        if (tube != null && error == null) {
            long d = tube.durationMs();
            long p = tube.positionMs();
            if (d != C.TIME_UNSET && d > 0) t = clock(p) + " / " + clock(d);
            else if (p > 0) t = clock(p);
        }
        if (timeView != null) timeView.setText(t);
        if (fullTime != null) fullTime.setText(t);
    }

    private static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = s / 60 % 60;
        s %= 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
                : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    // ================================================================ playing

    private CardTube tube() {
        if (tube == null) {
            tube = new CardTube(home);
            tube.setListener(this);
            tube.attach(full != null ? (TextureView) fullFrame.getChildAt(0) : screen);
        }
        return tube;
    }

    private void play(String link, long startMs) {
        takeSound();
        error = null;
        userPaused = false;
        ended = false;
        loading = true;
        aspect = 16f / 9f;
        if (frame != null) frame.setRatio(aspect);
        tube().play(link, startMs);
        handler.removeCallbacks(tick);
        handler.post(tick);
        paint();
    }

    private void toggle() {
        if (tube == null) return;
        boolean play = !(playing || loading);
        if (play) takeSound(); else silenced = 0;
        tube.setPlaying(play);
        userPaused = !play;
        if (!play) remember();
    }

    private void seek(long ms) {
        if (tube == null || error != null) return;
        tube.seekBy(ms);
        updateTime();
    }

    /**
     * The wheel's play / pause belong to the video while it plays, and after it was paused by hand while nothing
     * else has started (the Quran, the radio or another app).
     */
    boolean ownsKeys(boolean otherPlays) {
        if (tube == null || error != null || ended) return false;
        return playing || loading || (userPaused && !otherPlays);
    }

    void key(int code) {
        boolean play = code == KeyEvent.KEYCODE_MEDIA_PLAY
                || (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && !(playing || loading));
        if (play) takeSound(); else silenced = 0;
        tube.setPlaying(play);
        userPaused = !play;
        if (!play) remember();
    }

    /** The home is leaving the screen: the picture cannot follow, so the video stops where it is. */
    void pause() {
        if (tube != null && (playing || loading)) tube.setPlaying(false);
        silenced = 0; // the screen may be going dark: nothing starts by itself
        remember();
    }

    // ================================================================ the sound, shared

    private static final int SILENCED_DIAL = 1, SILENCED_APP = 2;
    /** Who the video silenced when it was started: the dial's Quran or radio, or another app's player. */
    private int silenced;

    private NowPlaying apps() {
        return tv.deck != null ? tv.deck.np : null;
    }

    /** The video is about to take the sound: note who had it. */
    private void takeSound() {
        if (playing || loading) return;
        NowPlaying np = apps();
        if (tv.quran.isPlayingOrBuffering()) silenced = SILENCED_DIAL;
        else if (np != null && np.has() && np.playing()) silenced = SILENCED_APP;
        else silenced = 0;
        android.util.Log.i("SaraHome", "sound: the video takes the sound from " + who(silenced));
    }

    private static String who(int s) {
        return s == SILENCED_DIAL ? "the dial" : s == SILENCED_APP ? "another app" : "no one";
    }

    /** The video ended or could not play: what it silenced plays again, unless something else plays meanwhile. */
    private void giveSoundBack() {
        int s = silenced;
        silenced = 0;
        NowPlaying np = apps();
        if (s == 0 || tv.quran.isPlayingOrBuffering() || (np != null && np.playing())) return;
        android.util.Log.i("SaraHome", "sound: the video gives the sound back to " + who(s));
        if (s == SILENCED_DIAL) tv.quran.resume();
        else if (np != null && np.has()) np.playPause();
    }

    void destroy() {
        remember();
        handler.removeCallbacksAndMessages(null);
        if (tube != null) tube.release();
        tube = null;
    }

    private void remember() {
        if (tube == null || tube.videoId() == null || error != null) return;
        long pos = ended ? 0 : tube.positionMs();
        home.prefs.edit().putString(PREF_ID, tube.videoId()).putString(PREF_TITLE, title).putLong(PREF_POS, pos).apply();
    }

    @Override
    public void onInfo(String title, String author) {
        this.title = title;
        paint();
    }

    @Override
    public void onState(int state, boolean playing) {
        boolean was = this.playing, wasOn = this.playing || this.loading;
        this.playing = playing;
        loading = state == Player.STATE_BUFFERING;
        ended = state == Player.STATE_ENDED;
        if (playing || loading) {
            error = null;
            userPaused = false;
            if (!was) {
                // The video and the dial's sound are not heard together.
                if (tv.quran.isPlayingOrBuffering()) tv.quran.pause();
                handler.removeCallbacks(tick);
                handler.post(tick);
            }
        } else if (wasOn && !ended && !userPaused && tube != null) {
            // A call, the radio or another app has the sound now: the place is kept. Taken for good (the user
            // started something else), there is nothing to give back when the video is done.
            remember();
            if (!tube.wantsToPlay()) silenced = 0;
        }
        if (ended) {
            remember();
            giveSoundBack();
        }
        paint();
    }

    @Override
    public void onError(String reason) {
        android.util.Log.w("SaraHome", "tube: " + reason);
        error = say(reason);
        loading = false;
        playing = false;
        giveSoundBack();
        paint();
    }

    /** YouTube's and the player's reasons, said in the home's words. */
    private static String say(String reason) {
        String r = reason == null ? "" : reason;
        String low = r.toLowerCase(java.util.Locale.US);
        if (low.contains("not a bot") || low.contains("sign in to confirm")) {
            return L10n.t("يوتيوب يطلب التحقق من هذه الشبكة · جرّب شبكة أخرى");
        }
        if (low.contains("unknownhost") || low.contains("timeout") || low.contains("connect")
                || low.contains("unable to resolve")) {
            return L10n.t("لا يوجد اتصال بالإنترنت");
        }
        if (low.contains("private")) return L10n.t("المقطع خاص");
        if (low.contains("age") && (low.contains("confirm") || low.contains("restrict") || low.contains("inappropriate"))) {
            return L10n.t("المقطع مقيّد بالعمر");
        }
        if (low.contains("unavailable") || low.contains("not available") || low.contains("removed")) {
            return L10n.t("المقطع غير متاح");
        }
        for (int i = 0; i < r.length(); i++) {
            char c = r.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF) return L10n.t(r); // the engine's own words, already in Arabic
        }
        return L10n.t("تعذّر تشغيل هذا المقطع");
    }

    @Override
    public void onAspect(float ratio) {
        aspect = ratio;
        if (frame != null) frame.setRatio(ratio);
        if (fullFrame != null) fullFrame.setRatio(ratio);
    }

    // ================================================================ choosing a video

    /** A YouTube link: typed, or the one on the clipboard; the last video when there is one. */
    private void askLink() {
        String last = home.prefs.getString(PREF_ID, null);
        String clip = clipboardLink();
        if (tube == null && clip == null && last != null && error == null) {
            play(last, home.prefs.getLong(PREF_POS, 0L));
            return;
        }
        MenuStyle.refresh(home);
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) { }
        }
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(tv.dpx(26), tv.dpx(20), tv.dpx(26), tv.dpx(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(MenuStyle.c(0xF5101829));
        bg.setCornerRadius(tv.dpx(MenuStyle.PANEL_RADIUS));
        root.setBackground(bg);
        root.addView(tv.dtext(L10n.t("مقطع من يوتيوب"), MenuStyle.TITLE + 2, MenuStyle.c(0xFFF5F7FF), 700),
                new LinearLayout.LayoutParams(-1, -2));
        TextView help = tv.dtext(L10n.t("الصق رابط المقطع، أو اكتب رمزه"), MenuStyle.SMALL, MenuStyle.c(0xFFB0BDD6), 600);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = tv.dpx(6);
        root.addView(help, hl);

        final EditText field = new EditText(home);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        field.setImeOptions(EditorInfo.IME_ACTION_GO);
        field.setTextDirection(View.TEXT_DIRECTION_LTR);
        field.setTextColor(MenuStyle.c(0xFFF5F7FF));
        field.setHintTextColor(MenuStyle.c(0xFFB0BDD6));
        field.setHint("youtube.com/watch?v=…");
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        field.setPadding(tv.dpx(16), tv.dpx(12), tv.dpx(16), tv.dpx(12));
        GradientDrawable fb = new GradientDrawable();
        fb.setColor(MenuStyle.c(0x14FFFFFF));
        fb.setCornerRadius(tv.dpx(14));
        fb.setStroke(Math.max(1, tv.dpx(1)), MenuStyle.c(0x33FFFFFF));
        field.setBackground(fb);
        if (clip != null) field.setText(clip);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
        fl.topMargin = tv.dpx(14);
        root.addView(field, fl);

        LinearLayout row = new LinearLayout(home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView wrong = tv.dtext("", MenuStyle.SMALL, MenuStyle.c(0xFFFF8A80), 600);
        row.addView(wrong, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView cancel = pill(L10n.t("إلغاء"), MenuStyle.c(0x14FFFFFF), MenuStyle.c(0xFFF5F7FF));
        row.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
        TextView go = pill(L10n.t("تشغيل"), 0xFFEF4444, 0xFFFFFFFF);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
        gl.setMarginStart(tv.dpx(10));
        row.addView(go, gl);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = tv.dpx(16);
        root.addView(row, rl);

        final AlertDialog dialog = new AlertDialog.Builder(home).setView(root).create();
        Runnable submit = () -> {
            String text = field.getText().toString();
            if (CardTube.videoIdOf(text) == null) {
                wrong.setText(L10n.t("ليس رابط يوتيوب"));
                return;
            }
            dialog.dismiss();
            play(text, 0);
        };
        go.setOnClickListener(v -> submit.run());
        cancel.setOnClickListener(v -> dialog.dismiss());
        field.setOnEditorActionListener((v, action, e) -> {
            submit.run();
            return true;
        });
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(tv.dpx(720), Math.round(home.getResources().getDisplayMetrics().widthPixels * 0.9f));
            dialog.getWindow().setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        field.requestFocus();
    }

    private TextView pill(String text, int bgColor, int fg) {
        TextView t = tv.dtext(text, MenuStyle.ROW, fg, 700);
        t.setGravity(Gravity.CENTER);
        t.setPadding(tv.dpx(26), tv.dpx(10), tv.dpx(26), tv.dpx(10));
        t.setMinHeight(tv.dpx(50));
        GradientDrawable g = new GradientDrawable();
        g.setColor(bgColor);
        g.setCornerRadius(tv.dpx(999));
        t.setBackground(g);
        t.setClickable(true);
        return t;
    }

    private String clipboardLink() {
        try {
            ClipboardManager cm = (ClipboardManager) home.getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip = cm == null ? null : cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence text = clip.getItemAt(0).getText();
            if (text == null) return null;
            String s = text.toString().trim();
            return s.contains("youtu") && CardTube.videoIdOf(s) != null ? s : null;
        } catch (Exception e) {
            return null; // Android 10+ lets only the app in front read it, and the home may not be
        }
    }

    // ================================================================ full screen

    private void openFull() {
        if (full != null) return;
        if (tube == null || error != null) {
            askLink();
            return;
        }
        full = new FrameLayout(home);
        full.setBackgroundColor(Color.BLACK);
        full.setClickable(true);
        fullFrame = new AspectFrame(home);
        fullFrame.setRatio(aspect);
        TextureView big = new TextureView(home);
        fullFrame.addView(big, new FrameLayout.LayoutParams(-1, -1));
        full.addView(fullFrame, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        fullHint = label("", 18, 0xE6FFFFFF, false);
        fullHint.setSingleLine(false);
        fullHint.setGravity(Gravity.CENTER);
        full.addView(fullHint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        fullBar = new LinearLayout(home);
        fullBar.setOrientation(LinearLayout.HORIZONTAL);
        fullBar.setGravity(Gravity.CENTER_VERTICAL);
        fullBar.setLayoutDirection(L10n.dir());
        fullBar.setPadding(px(18), px(10), px(18), px(10));
        GradientDrawable bb = new GradientDrawable();
        bb.setColor(0xB3000000);
        bb.setCornerRadius(px(999));
        fullBar.setBackground(bb);
        fullBar.addView(fullBtn(DeckIcon.BACK10, L10n.t("رجوع 10 ثوانٍ"), v -> seek(-10_000)));
        fullPlay = fullBtn(DeckIcon.PAUSE, L10n.t("تشغيل المقطع أو إيقافه"), v -> toggle());
        fullBar.addView(fullPlay);
        fullBar.addView(fullBtn(DeckIcon.FWD10, L10n.t("تقديم 10 ثوانٍ"), v -> seek(10_000)));
        fullTime = label("", 16, 0xFFFFFFFF, false);
        fullTime.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout.LayoutParams ftl = new LinearLayout.LayoutParams(-2, -2);
        ftl.setMarginStart(px(12));
        ftl.setMarginEnd(px(12));
        fullBar.addView(fullTime, ftl);
        fullBar.addView(fullBtn(DeckIcon.FULL_EXIT, L10n.t("تصغير"), v -> closeFull()));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bl.bottomMargin = px(24);
        full.addView(fullBar, bl);
        full.setOnClickListener(v -> showBar());

        tv.view.addView(full, new FrameLayout.LayoutParams(-1, -1));
        tube.attach(big);
        paint();
        showBar();
    }

    private ImageView fullBtn(int icon, String desc, View.OnClickListener click) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new DeckIcon(home, icon, 0xFFFFFFFF, px(28)));
        clickable(b, desc, v -> {
            click.onClick(v);
            showBar();
        });
        b.setLayoutParams(new LinearLayout.LayoutParams(px(60), px(60)));
        return b;
    }

    private void showBar() {
        if (fullBar == null) return;
        fullBar.animate().cancel();
        fullBar.setAlpha(1f);
        handler.removeCallbacks(hideBar);
        handler.postDelayed(hideBar, 3500L);
    }

    boolean isFull() {
        return full != null;
    }

    void closeFull() {
        if (full == null) return;
        handler.removeCallbacks(hideBar);
        ViewGroup parent = (ViewGroup) full.getParent();
        if (parent != null) parent.removeView(full);
        full = null;
        fullFrame = null;
        fullBar = null;
        fullPlay = null;
        fullTime = null;
        fullHint = null;
        if (tube != null && screen != null) tube.attach(screen);
    }

    /** A frame that keeps the video's shape inside the room it is given, centred (black around it). */
    static final class AspectFrame extends FrameLayout {
        private float ratio = 16f / 9f;

        AspectFrame(Context c) {
            super(c);
        }

        void setRatio(float r) {
            if (r <= 0 || Math.abs(r - ratio) < 0.01f) return;
            ratio = r;
            requestLayout();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
            if (w > 0 && h > 0) {
                if (w / (float) h > ratio) w = Math.round(h * ratio);
                else h = Math.round(w / ratio);
            }
            super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }
}
