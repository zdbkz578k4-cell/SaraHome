package com.example.duohome;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.example.duohome.tube.CardTube;
import com.example.duohome.tube.TubeFeed;

import java.util.ArrayList;
import java.util.List;

/**
 * 5.5.0-car: YouTube's page, full size, opened from the video card: what is trending, the channels followed on the box,
 * what was watched, the news, sport, live and music, and a search (a pasted link plays at once). A touch plays the
 * video on the whole screen; «تصغير إلى البطاقة» there puts it back in the card. A long press: follow its channel,
 * play it in the card, or take it out of «متابعة المشاهدة». No account: SmartTube's engine asks YouTube as a visitor.
 */
final class TubePage {
    private static final int COLUMNS = 4;
    private static final int TAB_SEARCH = -1, TAB_TRENDING = 0, TAB_CHANNELS = 1, TAB_HISTORY = 2, TAB_NEWS = 3,
            TAB_SPORTS = 4, TAB_LIVE = 5, TAB_MUSIC = 6;
    private static final String[] TAB_NAMES = {"الرائج", "قنواتي", "متابعة المشاهدة", "الأخبار", "الرياضة", "مباشر", "الموسيقى"};
    private static final int[] TAB_ICONS = {DeckIcon.FIRE, DeckIcon.SUBS, DeckIcon.HISTORY, DeckIcon.NEWS, DeckIcon.SPORT,
            DeckIcon.LIVE, DeckIcon.NOTE};
    /** A list is fetched again when the page opens after this long. */
    private static final long FRESH_MS = 10 * 60_000L;

    private final CarHome tv;
    private final PageKit kit;
    private TubeFeed feed;
    private TubeMemory memory;

    private FrameLayout page, menu;
    private View held;
    private EditText search;
    private LinearLayout chips, grid, state;
    private ScrollView scroll;
    private TextView stateText;

    // What is shown, kept while the page is closed so «المقاطع» on the full screen comes back to it.
    private int tab = TAB_TRENDING;
    private String query;
    private List<TubeFeed.Video> videos = new ArrayList<>();
    private boolean loading;
    private String error;
    private long loadedAt;
    private int drawn, scrollY;

    TubePage(CarHome tv) {
        this.tv = tv;
        this.kit = new PageKit(tv);
    }

    /** Made when first used: the page is made with the home, before the home has its preferences. */
    TubeMemory memory() {
        if (memory == null) memory = new TubeMemory(tv.home.prefs);
        return memory;
    }

    private int px(float v) {
        return kit.px(v);
    }

    /** SmartTube's engine, started on the page's first opening (not with the home). */
    private TubeFeed feed() {
        if (feed == null) feed = new TubeFeed(tv.home);
        return feed;
    }

    boolean showing() {
        return page != null;
    }

    void open() {
        if (tv.home.tvDialog != null && tv.home.tvDialog.isShowing()) {
            try { tv.home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        if (page != null) close();
        feed();
        TubeFeed.setRegion(L10n.isEnglish() ? "en" : "ar", "SA");
        page = kit.page();
        page.setFocusableInTouchMode(true);
        page.setDefaultFocusHighlightEnabled(false); // a key would shade the whole page
        build();
        kit.show(page);
        page.requestFocus();
        boolean stale = System.currentTimeMillis() - loadedAt > FRESH_MS;
        if (tab == TAB_HISTORY || (!loading && (videos.isEmpty() || stale))) {
            scrollY = 0;
            load();
        } else {
            draw();
            final int y = scrollY;
            scroll.post(() -> scroll.scrollTo(0, y));
        }
    }

    void close() {
        if (page == null) return;
        scrollY = scroll != null ? scroll.getScrollY() : 0;
        hideKeyboard();
        tv.view.removeView(page);
        page = null;
        menu = null;
        held = null;
        grid = null;
        drawn = 0;
    }

    /** Back: the menu first, then the page. */
    void back() {
        if (menu != null) closeMenu();
        else close();
    }

    // ---------------------------------------------------------------- the page

    private void build() {
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(22), px(24), px(20));
        PageKit.shadows(col);
        col.addView(head(), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout panel = kit.panelBox();
        HorizontalScrollView chipScroll = new HorizontalScrollView(tv.home);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(tv.home);
        chipScroll.addView(chips, new FrameLayout.LayoutParams(-2, px(44)));
        panel.addView(chipScroll, new LinearLayout.LayoutParams(-1, px(44)));
        paintChips();

        FrameLayout body = new FrameLayout(tv.home);
        scroll = new ScrollView(tv.home);
        scroll.setVerticalScrollBarEnabled(false);
        grid = new LinearLayout(tv.home);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(0, 0, 0, px(8));
        scroll.addView(grid, new FrameLayout.LayoutParams(-1, -2));
        body.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        state = new LinearLayout(tv.home);
        state.setOrientation(LinearLayout.VERTICAL);
        state.setGravity(Gravity.CENTER);
        state.addView(kit.icon(DeckIcon.VIDEO, 0xFFEF4444, 48), new LinearLayout.LayoutParams(px(56), px(56)));
        stateText = kit.label("", 18, kit.sub(), false);
        stateText.setGravity(Gravity.CENTER);
        stateText.setLineSpacing(0, 1.2f);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-2, -2);
        stl.topMargin = px(10);
        state.addView(stateText, stl);
        body.addView(state, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, 0, 1f);
        bl.topMargin = px(14);
        panel.addView(body, bl);
        kit.hint(panel, DeckIcon.TOUCH, L10n.t("لمسة تشغّل المقطع بحجم الشاشة · وزر «تصغير» يضعه في بطاقة الرئيسية"));

        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, 0, 1f);
        pl.topMargin = px(16);
        col.addView(panel, pl);
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    /** The badge, «يوتيوب», the search field and the close button. */
    private View head() {
        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        PageKit.shadows(head);
        ImageView badge = kit.icon(DeckIcon.VIDEO, 0xFFFFFFFF, 28);
        badge.setBackground(PageKit.gradient(0xFFF87171, 0xFFDC2626, px(16)));
        head.addView(badge, new LinearLayout.LayoutParams(px(48), px(48)));
        TextView t = kit.label(L10n.t("يوتيوب"), 28, kit.ink(), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(14));
        head.addView(t, tl);

        LinearLayout box = new LinearLayout(tv.home);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(px(20), 0, px(20), 0);
        box.setBackground(PageKit.round(kit.panel(), px(999)));
        if (kit.light()) box.setElevation(px(3));
        box.addView(kit.icon(DeckIcon.SEARCH, kit.sub(), 26), new LinearLayout.LayoutParams(px(30), px(30)));
        search = new EditText(tv.home);
        search.setBackground(null);
        search.setPadding(px(10), 0, 0, 0);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(18));
        search.setTypeface(Fonts.of(400));
        search.setTextColor(kit.ink());
        search.setHintTextColor(kit.sub());
        search.setHint(L10n.t("ابحث عن مقطع أو قناة"));
        search.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        search.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        if (tab == TAB_SEARCH && query != null) search.setText(query);
        search.setOnEditorActionListener((v, action, e) -> {
            runSearch(search.getText().toString());
            return true;
        });
        box.addView(search, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, px(52), 1f);
        sl.setMarginStart(px(18));
        sl.setMarginEnd(px(18));
        head.addView(box, sl);

        ImageView x = kit.icon(DeckIcon.CLOSE, kit.sub(), 24);
        x.setBackground(PageKit.round(kit.panel(), px(999)));
        if (kit.light()) x.setElevation(px(3));
        x.setContentDescription(L10n.t("إغلاق"));
        x.setClickable(true);
        x.setOnClickListener(v -> close());
        CarUi.pressable(x, px(999));
        head.addView(x, new LinearLayout.LayoutParams(px(52), px(52)));
        return head;
    }

    private void paintChips() {
        chips.removeAllViews();
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int which = i;
            boolean on = i == tab;
            int fg = on ? 0xFFFFFFFF : kit.sub();
            LinearLayout chip = new LinearLayout(tv.home);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(px(18), 0, px(18), 0);
            chip.setBackground(on ? PageKit.gradient(0xFFF87171, 0xFFDC2626, px(999)) : PageKit.round(kit.tile(), px(999)));
            chip.addView(kit.icon(TAB_ICONS[i], fg, 20), new LinearLayout.LayoutParams(px(22), px(22)));
            TextView t = kit.label(L10n.t(TAB_NAMES[i]), 17, fg, true);
            t.setSingleLine(true);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.setMarginStart(px(7));
            chip.addView(t, tl);
            chip.setContentDescription(L10n.t(TAB_NAMES[i]));
            chip.setClickable(true);
            chip.setOnClickListener(v -> {
                tab = which;
                query = null;
                if (search != null) search.setText("");
                hideKeyboard();
                paintChips();
                scrollY = 0;
                load();
            });
            CarUi.pressable(chip, px(999));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -1);
            if (i > 0) cl.setMarginStart(px(8));
            chips.addView(chip, cl);
        }
    }

    private void runSearch(String text) {
        String q = text == null ? "" : text.trim();
        if (q.isEmpty()) return;
        hideKeyboard();
        // A pasted YouTube link plays at once.
        if (q.contains("youtu") && CardTube.videoIdOf(q) != null) {
            String id = CardTube.videoIdOf(q);
            TubeFeed.Video v = new TubeFeed.Video(id, null, null, null, null, TubeFeed.thumbOf(id), 0, false);
            pick(v, null);
            return;
        }
        tab = TAB_SEARCH;
        query = q;
        paintChips();
        scrollY = 0;
        load();
    }

    private void hideKeyboard() {
        if (search == null) return;
        InputMethodManager im = (InputMethodManager) tv.home.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    // ---------------------------------------------------------------- the lists

    private int kind() {
        switch (tab) {
            case TAB_SEARCH: return TubeFeed.SEARCH;
            case TAB_CHANNELS: return TubeFeed.CHANNELS;
            case TAB_NEWS: return TubeFeed.NEWS;
            case TAB_SPORTS: return TubeFeed.SPORTS;
            case TAB_LIVE: return TubeFeed.LIVE;
            case TAB_MUSIC: return TubeFeed.MUSIC;
            default: return TubeFeed.TRENDING;
        }
    }

    private void load() {
        feed().cancel();
        error = null;
        loading = false;
        videos = new ArrayList<>();
        drawn = 0;
        if (tab == TAB_HISTORY) {
            videos = memory().history();
            loadedAt = System.currentTimeMillis();
        } else if (tab != TAB_CHANNELS || !memory().channels().isEmpty()) {
            loading = true;
            final int asked = tab;
            feed().load(kind(), query, memory().channelIds(), (list, done, reason) -> {
                if (asked != tab) return;
                videos = list;
                loading = !done;
                if (done) {
                    error = list.isEmpty() ? reason : null;
                    loadedAt = System.currentTimeMillis();
                    if (reason != null) android.util.Log.w("SaraHome", "tube list " + asked + ": " + reason);
                }
                draw();
            });
        }
        draw();
    }

    /** Lays the videos not yet in the grid (a list grows as YouTube answers), or says why there are none. */
    private void draw() {
        if (page == null || grid == null) return;
        if (drawn == 0 || videos.size() < drawn) {
            grid.removeAllViews();
            drawn = 0;
        } else if (drawn % COLUMNS != 0) {
            grid.removeViewAt(grid.getChildCount() - 1); // the last row was not full: laid again with the newcomers
            drawn -= drawn % COLUMNS;
        }
        final List<TubeFeed.Video> list = videos;
        for (int i = drawn; i < list.size(); i += COLUMNS) {
            LinearLayout row = new LinearLayout(tv.home);
            for (int c = 0; c < COLUMNS; c++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                if (c > 0) lp.setMarginStart(px(16));
                row.addView(i + c < list.size() ? cell(list.get(i + c), list) : new View(tv.home), lp);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
            rl.topMargin = i == 0 ? 0 : px(16);
            grid.addView(row, rl);
        }
        drawn = list.size();

        String say = null;
        if (list.isEmpty()) {
            if (loading) say = L10n.t("يُحمَّل…");
            else if (error != null) say = L10n.t("تعذّر جلب المقاطع") + "\n" + VideoCard.say(error) + "\n" + L10n.t("المس للمحاولة مرة أخرى");
            else if (tab == TAB_CHANNELS) say = L10n.t("لم تتابع قناة بعد") + "\n" + L10n.t("اضغط مطولًا على أي مقطع واختر «تابع القناة»");
            else if (tab == TAB_HISTORY) say = L10n.t("لم تشاهد شيئًا بعد");
            else if (tab == TAB_SEARCH) say = L10n.t("لا نتائج لهذا البحث");
            else say = L10n.t("لا مقاطع هنا الآن");
        }
        state.setVisibility(say == null ? View.GONE : View.VISIBLE);
        if (say != null) stateText.setText(say);
        state.setClickable(error != null && list.isEmpty());
        state.setOnClickListener(error != null && list.isEmpty() ? v -> load() : null);
    }

    private View cell(final TubeFeed.Video v, final List<TubeFeed.Video> list) {
        LinearLayout box = new LinearLayout(tv.home);
        box.setOrientation(LinearLayout.VERTICAL);

        FrameLayout th = new Wide(tv.home);
        th.setBackground(PageKit.round(kit.light() ? 0xFFE2E8F0 : 0x1FFFFFFF, px(16)));
        PageKit.clip(th, px(16));
        ImageView img = new ImageView(tv.home);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        TubeThumbs.load(img, v.thumb);
        th.addView(img, new FrameLayout.LayoutParams(-1, -1));
        View badge = badge(v);
        if (badge != null) {
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, px(24), Gravity.BOTTOM | Gravity.LEFT);
            bl.leftMargin = px(8);
            bl.bottomMargin = px(8);
            th.addView(badge, bl);
        }
        float part = memory().watchedPart(v.id);
        if (part > 0.01f) {
            FrameLayout seen = new FrameLayout(tv.home);
            seen.setBackgroundColor(0x59FFFFFF);
            View fill = new View(tv.home);
            fill.setBackgroundColor(0xFFEF4444);
            seen.addView(fill, new FrameLayout.LayoutParams(0, -1, Gravity.START));
            seen.addOnLayoutChangeListener((s, l, t, r, b, ol, ot, or, ob) -> {
                int w = Math.round((r - l) * part);
                if (fill.getLayoutParams().width != w) {
                    fill.getLayoutParams().width = w;
                    s.post(fill::requestLayout);
                }
            });
            th.addView(seen, new FrameLayout.LayoutParams(-1, px(4), Gravity.BOTTOM));
        }
        box.addView(th, new LinearLayout.LayoutParams(-1, -2));

        TextView title = kit.label(v.title != null ? v.title : "", 17, kit.ink(), true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 1.1f);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); // a Latin title begins over its channel's line too
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = px(8);
        box.addView(title, tl);
        // YouTube's own words, or for a followed channel's video its name and how long ago it came.
        String words = v.meta != null ? v.meta : "";
        if (v.published > 0) words += " • " + DateUtils.getRelativeTimeSpanString(v.published, NetClock.now(), DateUtils.MINUTE_IN_MILLIS);
        TextView meta = kit.label(words, 14, kit.sub(), false);
        meta.setTextDirection(L10n.textDir());
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.topMargin = px(2);
        box.addView(meta, ml);

        box.setContentDescription(v.title);
        box.setClickable(true);
        box.setLongClickable(true);
        box.setOnClickListener(x -> pick(v, list));
        box.setOnLongClickListener(x -> {
            openMenu(v, box);
            return true;
        });
        return box;
    }

    /** The duration on the picture, or the red «مباشر». */
    private View badge(TubeFeed.Video v) {
        if (v.live) {
            TextView t = kit.label(L10n.t("مباشر"), 13, 0xFFFFFFFF, true);
            t.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(0xFFFFFFFF);
            dot.setSize(px(7), px(7));
            t.setCompoundDrawablesRelative(dot, null, null, null);
            t.setCompoundDrawablePadding(px(5));
            t.setPadding(px(9), 0, px(9), 0);
            t.setBackground(PageKit.round(0xFFDC2626, px(7)));
            return t;
        }
        if (v.durationMs <= 0) return null;
        TextView t = kit.label(VideoCard.clock(v.durationMs), 13, 0xFFFFFFFF, true);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(px(7), 0, px(7), 0);
        t.setBackground(PageKit.round(0xC7000000, px(7)));
        return t;
    }

    private void follow(String channelId, String name) {
        memory().follow(channelId, name);
        String who = name != null && !name.isEmpty() ? name : L10n.t("القناة");
        L10n.toast(tv.home, L10n.t("صارت «") + who + L10n.t("» في قنواتي"), Toast.LENGTH_SHORT).show();
    }

    /** Plays the video on the whole screen; the rest of the list follows it. */
    private void pick(TubeFeed.Video v, List<TubeFeed.Video> list) {
        close();
        if (tv.deck != null) tv.deck.video.play(v, list, true);
    }

    // ---------------------------------------------------------------- the long press

    private void openMenu(final TubeFeed.Video v, View box) {
        closeMenu();
        boolean day = kit.light();
        held = box;
        GradientDrawable mark = PageKit.round(day ? 0xFFF1F5F9 : 0x1AFFFFFF, px(18));
        mark.setStroke(Math.max(2, px(2)), day ? 0x80DC2626 : 0x80F87171);
        box.setBackground(mark);

        menu = new FrameLayout(tv.home);
        menu.setClickable(true);
        menu.setOnClickListener(x -> closeMenu());
        LinearLayout card = new LinearLayout(tv.home);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(L10n.dir());
        card.setPadding(0, px(6), 0, px(8));
        card.setBackground(PageKit.round(day ? 0xFFFFFFFF : 0xFF0A2A40, px(22)));
        card.setElevation(px(14));
        card.setClickable(true);

        TextView name = kit.label(v.channel != null && !v.channel.isEmpty() ? v.channel : (v.title != null ? v.title : ""),
                18, kit.ink(), true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(px(20), px(10), px(20), px(12));
        card.addView(name, new LinearLayout.LayoutParams(-1, -2));
        View rule = new View(tv.home);
        rule.setBackgroundColor(kit.line());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        rl.setMarginStart(px(8));
        rl.setMarginEnd(px(8));
        rl.bottomMargin = px(4);
        card.addView(rule, rl);

        int cyan = day ? 0xFF0891B2 : 0xFF67E8F9, red = day ? 0xFFE11D48 : 0xFFFDA4AF;
        item(card, DeckIcon.VIDEO, cyan, kit.ink(), L10n.t("تشغيل في البطاقة"), () -> {
            closeMenu();
            close();
            if (tv.deck != null) tv.deck.video.play(v, videos, false);
        });
        // A search's videos may come without their channel's id: a followed channel is found by its name, and
        // «تابع القناة» asks YouTube for the id.
        String followed = v.channelId != null ? (memory().follows(v.channelId) ? v.channelId : null)
                : memory().followedNamed(v.channel);
        if (followed != null) {
            item(card, DeckIcon.UNFOLLOW, red, red, L10n.t("إلغاء متابعة القناة"), () -> {
                closeMenu();
                memory().unfollow(followed);
                if (tab == TAB_CHANNELS) load();
            });
        } else {
            item(card, DeckIcon.FOLLOW, cyan, kit.ink(), L10n.t("تابع القناة"), () -> {
                closeMenu();
                if (v.channelId != null) {
                    follow(v.channelId, v.channel);
                    return;
                }
                TubeFeed.channelOf(v.id, (id, said) -> {
                    if (id == null) {
                        L10n.toast(tv.home, L10n.t("تعذّر معرفة قناة المقطع"), Toast.LENGTH_SHORT).show();
                    } else {
                        follow(id, v.channel != null && !v.channel.isEmpty() ? v.channel : said);
                    }
                });
            });
        }
        if (tab == TAB_HISTORY) {
            item(card, DeckIcon.TRASH, red, red, L10n.t("إزالة من متابعة المشاهدة"), () -> {
                closeMenu();
                memory().forget(v.id);
                load();
            });
        }

        // Under the video's picture, its start side lined up with the video's, kept inside the page.
        int w = px(300);
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = card.getMeasuredHeight();
        int[] at = new int[2], origin = new int[2];
        box.getLocationInWindow(at);
        page.getLocationInWindow(origin);
        int bx = at[0] - origin[0], by = at[1] - origin[1];
        boolean rtl = CarUi.rtl(page);
        int x = rtl ? bx + box.getWidth() - w : bx;
        int y = by + px(120);
        int pad = px(12);
        x = Math.max(pad, Math.min(x, page.getWidth() - w - pad));
        if (y + h > page.getHeight() - pad) y = Math.max(pad, page.getHeight() - pad - h);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(w, -2, Gravity.TOP | Gravity.LEFT);
        cl.leftMargin = x;
        cl.topMargin = y;
        menu.addView(card, cl);
        page.addView(menu, new FrameLayout.LayoutParams(-1, -1));
        SaraMotion.openFrom(card);
    }

    private void item(LinearLayout card, int icon, int iconColor, int textColor, String text, Runnable action) {
        TextView t = kit.label(text, 18, textColor, true);
        t.setSingleLine(true);
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        t.setPadding(px(20), 0, px(20), 0);
        t.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(tv.home, icon, iconColor, px(24))), null, null, null);
        t.setCompoundDrawablePadding(px(14));
        t.setClickable(true);
        t.setOnClickListener(x -> action.run());
        CarUi.pressable(t, px(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(56));
        lp.setMarginStart(px(6));
        lp.setMarginEnd(px(6));
        card.addView(t, lp);
    }

    private void closeMenu() {
        if (held != null) {
            held.setBackground(null);
            held = null;
        }
        if (menu != null) {
            ViewGroup parent = (ViewGroup) menu.getParent();
            if (parent != null) parent.removeView(menu);
            menu = null;
        }
    }

    /** A picture's frame: as tall as 16:9 of its width. */
    private static final class Wide extends FrameLayout {
        Wide(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(Math.round(w * 9f / 16f), MeasureSpec.EXACTLY));
        }
    }
}
