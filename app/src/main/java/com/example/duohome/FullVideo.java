package com.example.duohome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.duohome.tube.TubeFeed;

import java.util.ArrayList;
import java.util.List;

/**
 * 5.5.0-car: the card's video on the whole screen (VideoCard plays it): «المقاطع», its title and channel, and «تصغير إلى
 * البطاقة» at the top; the progress (a touch moves it), back 10 s / play / ahead 10 s and the list's next video at the foot.
 * They go a moment after the video moves, and a touch brings them back.
 *
 * 5.9.0-car (the approved mockup «يوتيوب كامل ومعه الخريطة»): where the screen is wider than the picture, the picture keeps
 * its size and stands at one side, and the black on both sides becomes one piece of the home's live map: the car, the
 * next turn, the time and the weather. «أخفِ الخريطة» puts the picture back in the middle, and is remembered.
 */
final class FullVideo {
    private static final String PREF_MAP = "tube_map";
    private static final long BAR_MS = 3500L;

    private final CarHome tv;
    private final VideoCard card;
    private final PageKit kit;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** See-through where the map is, and without a touch of its own there: the map is in use. */
    private final FrameLayout page;
    private final FrameLayout stage, chrome;
    private final VideoCard.AspectFrame frame;
    private final TextureView picture;
    /** The room beside a picture as high as the screen, in pixels; 0 where it is too little for the map. */
    private final int beside;
    private ImageView play, nextThumb;
    private TextView title, meta, hint, pos, dur, nextTitle, mapWord;
    private Progress progress;
    private LinearLayout nextChip;
    // On the map: the next turn, and the time with the weather.
    private LinearLayout turn, foot;
    private ImageView arrow, sky;
    private TextView far, to, arrival, left, clock, ampm, temp;

    private final Runnable hideBar = new Runnable() {
        @Override
        public void run() {
            if (!card.playing() || progress.dragging) return;
            chrome.animate().alpha(0f).setDuration(250L).withEndAction(() -> {
                if (chrome.getAlpha() == 0f) chrome.setVisibility(View.GONE);
            }).start();
        }
    };

    FullVideo(CarHome tv, VideoCard card, float aspect) {
        this.tv = tv;
        this.card = card;
        this.kit = new PageKit(tv);
        int room = tv.view.getWidth() - Math.round(tv.view.getHeight() * 16f / 9f);
        beside = tv.map != null && room >= px(480) ? room : 0;
        page = new FrameLayout(tv.home);
        page.setLayoutDirection(L10n.dir());
        page.setElevation(px(30));
        stage = new FrameLayout(tv.home);
        stage.setBackgroundColor(Color.BLACK);
        frame = new VideoCard.AspectFrame(tv.home);
        frame.setRatio(aspect);
        picture = new TextureView(tv.home);
        frame.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        stage.addView(frame, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        hint = kit.label("", 18, 0xE6FFFFFF, false);
        hint.setGravity(Gravity.CENTER);
        stage.addView(hint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        chrome = new FrameLayout(tv.home);
        chrome.addView(shade(0xB8000000, 0x00000000), new FrameLayout.LayoutParams(-1, px(150), Gravity.TOP));
        chrome.addView(shade(0x00000000, 0xCC000000), new FrameLayout.LayoutParams(-1, px(230), Gravity.BOTTOM));
        chrome.addView(head(), new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        chrome.addView(foot(), new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        stage.addView(chrome, new FrameLayout.LayoutParams(-1, -1));
        stage.setOnClickListener(v -> showBar());
        page.addView(stage, new FrameLayout.LayoutParams(-1, -1, Gravity.START));
        tv.view.addView(page, new FrameLayout.LayoutParams(-1, -1));
        tv.deck.view.setVisibility(View.INVISIBLE);
        tv.deck.setCovered(true);
        layOut();
        paint();
        showBar();
    }

    void close() {
        handler.removeCallbacksAndMessages(null);
        tv.view.removeView(page);
        tv.deck.view.setVisibility(View.VISIBLE);
        tv.deck.setCovered(false);
        if (beside > 0) tv.map.giveBack();
    }

    TextureView picture() {
        return picture;
    }

    void setRatio(float ratio) {
        frame.setRatio(ratio);
    }

    private int px(float v) {
        return kit.px(v);
    }

    // ---------------------------------------------------------------- over the picture

    private View shade(int from, int to) {
        View v = new View(tv.home);
        v.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{from, to}));
        return v;
    }

    private View head() {
        LinearLayout top = new LinearLayout(tv.home);
        top.setGravity(Gravity.TOP);
        top.setPadding(px(26), px(22), px(26), 0);
        top.addView(pill(DeckIcon.LIBRARY, 0xFFFFFFFF, L10n.t("المقاطع"), false, () -> {
            card.closeFull();
            tv.tubePage.open();
        }), new LinearLayout.LayoutParams(-2, px(50)));
        LinearLayout words = new LinearLayout(tv.home);
        words.setOrientation(LinearLayout.VERTICAL);
        title = one(27, 0xFFFFFFFF, true);
        words.addView(title, new LinearLayout.LayoutParams(-1, -2));
        meta = one(16, 0xBFFFFFFF, false);
        words.addView(meta, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.setMarginStart(px(16));
        wl.setMarginEnd(px(16));
        top.addView(words, wl);
        if (beside > 0) {
            View b = pill(DeckIcon.PIN, 0xFF7DD3FC, "", false, () -> {
                tv.home.prefs.edit().putBoolean(PREF_MAP, !map()).apply();
                layOut();
                showBar();
            });
            mapWord = (TextView) ((LinearLayout) b).getChildAt(1);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, px(50));
            bl.setMarginEnd(px(16));
            top.addView(b, bl);
        }
        top.addView(pill(DeckIcon.FULL_EXIT, 0xFFFFFFFF, L10n.t("تصغير إلى البطاقة"), true, card::closeFull),
                new LinearLayout.LayoutParams(-2, px(50)));
        return top;
    }

    private View foot() {
        LinearLayout foot = new LinearLayout(tv.home);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setPadding(px(26), 0, px(26), px(20));
        LinearLayout line = new LinearLayout(tv.home);
        line.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        line.setGravity(Gravity.CENTER_VERTICAL);
        pos = time();
        line.addView(pos, new LinearLayout.LayoutParams(-2, -2));
        progress = new Progress(tv.home);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(0, px(40), 1f);
        gl.leftMargin = gl.rightMargin = px(6);
        line.addView(progress, gl);
        dur = time();
        line.addView(dur, new LinearLayout.LayoutParams(-2, -2));
        foot.addView(line, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout row = new FrameLayout(tv.home);
        nextChip = nextChip();
        row.addView(nextChip, new FrameLayout.LayoutParams(-2, px(62), Gravity.START | Gravity.CENTER_VERTICAL));
        LinearLayout ctl = new LinearLayout(tv.home);
        ctl.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); // back on the left, ahead on the right, as the progress runs
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.addView(button(DeckIcon.BACK10, L10n.t("رجوع 10 ثوانٍ"), () -> card.seek(-10_000)), new LinearLayout.LayoutParams(px(62), px(62)));
        play = button(DeckIcon.PAUSE, L10n.t("تشغيل المقطع أو إيقافه"), card::playPause);
        play.setBackground(PageKit.round(0xFFFFFFFF, px(999)));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(74), px(74));
        pl.leftMargin = pl.rightMargin = px(20);
        ctl.addView(play, pl);
        ctl.addView(button(DeckIcon.FWD10, L10n.t("تقديم 10 ثوانٍ"), () -> card.seek(10_000)), new LinearLayout.LayoutParams(px(62), px(62)));
        row.addView(ctl, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        foot.addView(row, new LinearLayout.LayoutParams(-1, px(74)));
        return foot;
    }

    private TextView one(float size, int color, boolean bold) {
        TextView t = kit.label("", size, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextDirection(L10n.textDir());
        t.setGravity(L10n.startGravity());
        return t;
    }

    private TextView time() {
        TextView t = kit.label("", 16, 0xE6FFFFFF, false);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        return t;
    }

    private void clickable(View v, String desc, Runnable click) {
        v.setContentDescription(desc);
        v.setClickable(true);
        v.setOnClickListener(x -> {
            CarUi.squash(x);
            click.run();
        });
    }

    /** A pill at the top: dark, or red for «تصغير إلى البطاقة». */
    private View pill(int icon, int color, String text, boolean red, Runnable click) {
        LinearLayout p = new LinearLayout(tv.home);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding(px(20), 0, px(20), 0);
        p.setBackground(red ? PageKit.gradient(0xFFF87171, 0xFFDC2626, px(18)) : PageKit.round(0x99000000, px(18)));
        p.addView(kit.icon(icon, color, 25), new LinearLayout.LayoutParams(px(27), px(27)));
        TextView t = kit.label(text, 18, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(9));
        p.addView(t, tl);
        clickable(p, text, click);
        return p;
    }

    private ImageView button(int icon, String desc, Runnable click) {
        ImageView b = kit.icon(icon, 0xFFFFFFFF, 32);
        b.setBackground(PageKit.round(0x99000000, px(999)));
        clickable(b, desc, () -> {
            click.run();
            showBar();
        });
        return b;
    }

    /** «التالي تلقائيًا»: the list's next video, its picture and title; a touch plays it now. */
    private LinearLayout nextChip() {
        LinearLayout chip = new LinearLayout(tv.home);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPaddingRelative(px(6), px(6), px(16), px(6));
        chip.setBackground(PageKit.round(0x99000000, px(18)));
        FrameLayout th = new FrameLayout(tv.home);
        th.setBackgroundColor(0xFF1E293B);
        PageKit.clip(th, px(10));
        nextThumb = new ImageView(tv.home);
        nextThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        th.addView(nextThumb, new FrameLayout.LayoutParams(-1, -1));
        chip.addView(th, new LinearLayout.LayoutParams(px(84), px(48)));
        LinearLayout words = new LinearLayout(tv.home);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(kit.label(L10n.t("التالي تلقائيًا"), 13, 0xB3FFFFFF, false));
        nextTitle = one(15, 0xFFFFFFFF, true);
        nextTitle.setMaxWidth(px(190));
        words.addView(nextTitle, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
        wl.setMarginStart(px(10));
        chip.addView(words, wl);
        clickable(chip, L10n.t("التالي تلقائيًا"), () -> {
            if (card.playNext()) showBar();
        });
        return chip;
    }

    private void showBar() {
        chrome.animate().cancel();
        chrome.setVisibility(View.VISIBLE);
        chrome.setAlpha(1f);
        handler.removeCallbacks(hideBar);
        handler.postDelayed(hideBar, BAR_MS);
    }

    /** What is known of the video now. */
    void paint() {
        title.setText(card.title());
        String m = card.meta();
        meta.setText(m);
        meta.setVisibility(m.isEmpty() ? View.GONE : View.VISIBLE);
        play.setImageDrawable(new DeckIcon(tv.home, card.moving() ? DeckIcon.PAUSE : DeckIcon.PLAY, 0xFF0F172A, px(33)));
        String h = card.fullHint();
        hint.setVisibility(h == null ? View.GONE : View.VISIBLE);
        if (h != null) hint.setText(h);
        TubeFeed.Video n = card.next();
        nextChip.setVisibility(n == null ? View.GONE : View.VISIBLE);
        if (n != null) {
            TubeThumbs.load(nextThumb, n.thumb);
            nextTitle.setText(n.title != null ? n.title : "");
        }
        // The bar stays while nothing moves on the screen, and goes a moment after the video moves.
        if (!card.playing()) {
            showBar();
        } else {
            handler.removeCallbacks(hideBar);
            handler.postDelayed(hideBar, BAR_MS);
        }
    }

    /** Where the video is; {@code length} is 0 while it is not known, and for a live one. */
    void time(long at, long length, boolean live) {
        progress.setVisibility(length > 0 ? View.VISIBLE : View.INVISIBLE);
        if (progress.dragging) return;
        if (length > 0) progress.setPart(at / (float) length);
        CarDeck.put(pos, live ? "● " + L10n.t("مباشر") : length > 0 ? VideoCard.clock(at) : "");
        CarDeck.put(dur, length > 0 ? VideoCard.clock(length) : "");
    }

    // ---------------------------------------------------------------- beside the picture

    private boolean map() {
        return beside > 0 && tv.home.prefs.getBoolean(PREF_MAP, true);
    }

    /** The picture at one side with the map beside it, or in the middle of the screen. */
    private void layOut() {
        boolean map = map();
        page.setBackgroundColor(map ? Color.TRANSPARENT : Color.BLACK);
        stage.getLayoutParams().width = map ? tv.view.getWidth() - beside : -1;
        stage.requestLayout();
        if (mapWord != null) {
            mapWord.setText(L10n.t(map ? "أخفِ الخريطة" : "أظهر الخريطة"));
            ((View) mapWord.getParent()).setContentDescription(mapWord.getText());
        }
        if (turn != null) {
            page.removeView(turn);
            page.removeView(foot);
            turn = foot = null;
        }
        if (map) onMap();
        else if (beside > 0) tv.map.giveBack();
    }

    /** The two cards on the map, in the colours of the moment. */
    private void onMap() {
        boolean day = kit.light(), glass = tv.map.glass() != null;
        int ink = kit.ink(), sub = day ? 0xFF334155 : 0xFFCBD5E1;
        turn = onMapCard(glass, day, 30);
        turn.setPadding(px(22), px(18), px(22), px(20));
        arrow = new ImageView(tv.home);
        arrow.setScaleType(ImageView.ScaleType.FIT_CENTER);
        arrow.setColorFilter(day ? 0xFF0E7490 : 0xFF7DD3FC);
        turn.addView(arrow, new LinearLayout.LayoutParams(px(92), px(92)));
        LinearLayout words = new LinearLayout(tv.home);
        words.setOrientation(LinearLayout.VERTICAL);
        far = one(58, ink, true);
        far.setIncludeFontPadding(false);
        words.addView(far, new LinearLayout.LayoutParams(-1, -2));
        to = one(25, ink, true);
        to.setSingleLine(false);
        to.setMaxLines(2);
        words.addView(to, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.setMarginStart(px(18));
        wl.setMarginEnd(px(12));
        turn.addView(words, wl);
        LinearLayout end = new LinearLayout(tv.home);
        end.setOrientation(LinearLayout.VERTICAL);
        end.setGravity(Gravity.END);
        arrival = one(23, ink, true);
        end.addView(arrival, new LinearLayout.LayoutParams(-2, -2));
        left = one(18, sub, false);
        end.addView(left, new LinearLayout.LayoutParams(-2, -2));
        turn.addView(end, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(beside - px(40), -2, Gravity.TOP | Gravity.END);
        tl.setMarginEnd(px(20));
        tl.topMargin = px(20);
        page.addView(turn, tl);

        foot = onMapCard(glass, day, 26);
        foot.setPadding(px(22), 0, px(22), 0);
        clock = one(36, ink, true);
        clock.setTextDirection(View.TEXT_DIRECTION_LTR);
        foot.addView(clock, new LinearLayout.LayoutParams(-2, -2));
        ampm = one(18, sub, false);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(0, -2, 1f);
        al.setMarginStart(px(10));
        foot.addView(ampm, al);
        sky = new ImageView(tv.home);
        sky.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (day) sky.setColorFilter(WeatherPage.ON_LIGHT);
        foot.addView(sky, new LinearLayout.LayoutParams(px(38), px(38)));
        temp = one(28, ink, true);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.setMarginStart(px(12));
        foot.addView(temp, dl);
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(beside - px(40), px(76), Gravity.BOTTOM | Gravity.END);
        fl.setMarginEnd(px(20));
        fl.bottomMargin = px(20);
        page.addView(foot, fl);

        List<MapGlass.Pane> panes = new ArrayList<>();
        panes.add(new MapGlass.Pane(turn, px(30), false));
        panes.add(new MapGlass.Pane(foot, px(26), false));
        tv.map.lend(panes, beside, px(100));
        tv.deck.tell(clock, ampm, sky, temp);
        showTurn(tv.deck.turn());
    }

    private LinearLayout onMapCard(boolean glass, boolean day, float radius) {
        LinearLayout c = new LinearLayout(tv.home);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setClickable(true); // a touch on it is not the map's
        if (!glass) c.setBackground(PageKit.round(day ? 0xF5FFFFFF : 0xEB0E1D33, px(radius)));
        return c;
    }

    /** The day or the night came. */
    void restyle() {
        if (turn != null) layOut();
    }

    /** The minute or the weather changed. */
    void clock() {
        if (foot != null) tv.deck.tell(clock, ampm, sky, temp);
    }

    /** The next turn, or null while nothing guides: the card is gone then. */
    void showTurn(NavStrip.Turn t) {
        if (turn == null) return;
        turn.setVisibility(t == null ? View.GONE : View.VISIBLE);
        if (t == null) return;
        arrow.setImageDrawable(t.arrow(tv.home, px(92)));
        CarDeck.put(far, t.far);
        CarDeck.put(to, t.to);
        to.setVisibility(t.to.isEmpty() ? View.GONE : View.VISIBLE);
        ((View) arrival.getParent()).setVisibility(t.arrival == null ? View.GONE : View.VISIBLE);
        if (t.arrival == null) return;
        CarDeck.put(arrival, t.arrival);
        CarDeck.put(left, t.left);
    }

    /** The progress: red over a pale line, left to right; a touch or a drag moves the video there. */
    private final class Progress extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();
        private float part;
        boolean dragging;

        Progress(Context c) {
            super(c);
            setContentDescription(L10n.t("موضع المقطع"));
        }

        void setPart(float p) {
            part = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = px(9), h = Math.max(2, px(6)), cy = getHeight() / 2f;
            float x0 = r, x1 = getWidth() - r, x = x0 + (x1 - x0) * part;
            paint.setColor(0x40FFFFFF);
            bar.set(x0, cy - h / 2, x1, cy + h / 2);
            canvas.drawRoundRect(bar, h, h, paint);
            paint.setColor(0xFFEF4444);
            bar.set(x0, cy - h / 2, x, cy + h / 2);
            canvas.drawRoundRect(bar, h, h, paint);
            canvas.drawCircle(x, cy, r, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            long length = card.length();
            if (length <= 0) return false;
            float r = px(9);
            setPart((e.getX() - r) / Math.max(1f, getWidth() - 2 * r));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    break;
                case MotionEvent.ACTION_UP:
                    card.seekTo(Math.round((double) part * length));
                    dragging = false;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    break;
                default:
                    break;
            }
            pos.setText(VideoCard.clock(Math.round((double) part * length)));
            showBar();
            return true;
        }
    }
}
