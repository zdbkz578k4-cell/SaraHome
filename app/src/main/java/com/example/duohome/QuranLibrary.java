package com.example.duohome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ImageSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * 5.4.0-car: «مكتبة القرآن» as a full page. At the start side, the dark card of what is heard now (its progress, the
 * controls, the favourite); at the other, the panel with four tabs: المفضلة، الإذاعات، السور (where a surah is also
 * saved on the box for the road) and القرّاء. The page stays open when something is chosen.
 */
final class QuranLibrary {
    static final int TAB_FAVOURITES = 0;
    static final int TAB_RADIOS = 1;
    static final int TAB_SURAHS = 2;
    static final int TAB_RECITERS = 3;
    private static final String[] TABS = {"المفضلة", "الإذاعات", "السور", "القرّاء"};
    private static final int[] TAB_ICONS = {DeckIcon.STAR, DeckIcon.RADIO, DeckIcon.SURAHS, DeckIcon.PERSON};
    /** The avatars' colours, by the reciter's (or the radio's) place in the list. */
    private static final int[][] AVATARS = {
            {0xFFFBBF24, 0xFFD97706}, {0xFF2DD4BF, 0xFF0D9488}, {0xFF818CF8, 0xFF4F46E5}, {0xFFFB7185, 0xFFE11D48},
            {0xFF34D399, 0xFF059669}, {0xFF38BDF8, 0xFF0284C7}, {0xFFA78BFA, 0xFF7C3AED}, {0xFFFDBA74, 0xFFEA580C}};
    private static final int GOLD = 0xFFFCD34D, AMBER = 0xFFF59E0B, GREEN = 0xFF22C55E;

    private final CarHome tv;
    private final HomeActivity home;
    private final QuranPlayer quran;
    private final PageKit kit;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Downloads in progress, "server#surah" → percent, kept while the page is closed and opened again. */
    private final HashMap<String, Integer> downloads = new HashMap<>();
    /** The save marks on the page now, by "server#surah". */
    private final HashMap<String, SaveMark> marks = new HashMap<>();
    private final List<View> tabViews = new ArrayList<>();
    private FrameLayout page;
    private int tab;
    private LinearLayout panel, list, sectionHolder;
    private ScrollView listScroll;
    private TextView hint;
    // The card of what is heard now.
    private TextView nowLine, title, subtitle, elapsed, total, live, favourite;
    private ImageView art, play;
    private Progress progress;
    private View timeRow;
    /** What the list shows as current; the list is filled again only when this changes. */
    private String shown = "";

    QuranLibrary(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.quran = tv.quran;
        this.kit = new PageKit(tv);
    }

    private int px(float v) {
        return kit.px(v);
    }

    boolean showing() {
        return page != null;
    }

    /** The tab that fits what is heard now: the radios for a radio, the surahs otherwise. */
    static int tabFor(QuranPlayer quran) {
        return quran.mode() == QuranPlayer.MODE_RADIO ? TAB_RADIOS : TAB_SURAHS;
    }

    // ================================================================ the page

    void open(int startTab) {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        if (page != null) close();
        tab = startTab;
        page = kit.page();
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(22), px(24), px(20));
        PageKit.shadows(col);
        col.addView(kit.head(DeckIcon.BOOK, 0xFFFBBF24, 0xFFD97706, L10n.t("مكتبة القرآن"), null, 0, this::close),
                new LinearLayout.LayoutParams(-1, -2));

        LinearLayout main = new LinearLayout(home);
        main.setPadding(0, px(16), 0, 0);
        main.addView(hero(), new LinearLayout.LayoutParams(px(430), -1));

        panel = kit.panelBox();
        panel.addView(tabStrip(), new LinearLayout.LayoutParams(-1, px(56)));
        sectionHolder = new LinearLayout(home);
        LinearLayout.LayoutParams sh = new LinearLayout.LayoutParams(-1, -2);
        sh.topMargin = px(14);
        panel.addView(sectionHolder, sh);
        listScroll = new ScrollView(home);
        listScroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(home);
        list.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, 0, 1f);
        ll.topMargin = px(4);
        panel.addView(listScroll, ll);
        hint = kit.hint(panel, DeckIcon.TOUCH, "");
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -1, 1f);
        pl.setMarginStart(px(16));
        main.addView(panel, pl);
        col.addView(main, new LinearLayout.LayoutParams(-1, 0, 1f));
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
        kit.show(page);
        selectTab(tab);
        refreshHero();
        handler.postDelayed(ticker, 1000L);
    }

    void close() {
        handler.removeCallbacks(ticker);
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
        marks.clear();
    }

    /** The player changed: the card follows, and the list when what is current changed. */
    void refresh() {
        if (page == null) return;
        refreshHero();
        if (!current().equals(shown)) fillList(false);
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (page == null) return;
            refreshTime();
            handler.postDelayed(this, 1000L);
        }
    };

    private String current() {
        return quran.mode() + ":" + quran.radioIndex() + ":" + quran.reciterIndex() + ":" + quran.surahNumber();
    }

    // ================================================================ the card of what is heard now

    private View hero() {
        HeroCard card = new HeroCard(home);
        LinearLayout c = new LinearLayout(home);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(px(28), px(22), px(28), px(24));

        nowLine = kit.label("", 15, GOLD, true);
        nowLine.setGravity(Gravity.CENTER);
        nowLine.setCompoundDrawablePadding(px(6));
        c.addView(nowLine, new LinearLayout.LayoutParams(-2, -2));

        art = new ImageView(home);
        art.setScaleType(ImageView.ScaleType.CENTER);
        art.setBackground(PageKit.gradient(0xFFFCD34D, 0xFFD97706, px(34)));
        art.setElevation(px(10));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(px(128), px(128));
        al.topMargin = px(20);
        c.addView(art, al);
        card.glowAround(art);

        title = kit.label("", 30, 0xFFFFFFFF, true);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = px(22);
        c.addView(title, tl);
        subtitle = kit.label("", 18, 0xB8FFFFFF, false);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = px(4);
        c.addView(subtitle, sl);

        // The progress of a surah (left to right, as the times); a radio is live.
        FrameLayout timeBlock = new FrameLayout(home);
        LinearLayout timed = new LinearLayout(home);
        timed.setOrientation(LinearLayout.VERTICAL);
        progress = new Progress(home);
        timed.addView(progress, new LinearLayout.LayoutParams(-1, px(6)));
        FrameLayout times = new FrameLayout(home);
        times.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        elapsed = kit.label("", 14, 0x99FFFFFF, false);
        total = kit.label("", 14, 0x99FFFFFF, false);
        times.addView(elapsed, new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT));
        times.addView(total, new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT));
        LinearLayout.LayoutParams trl = new LinearLayout.LayoutParams(-1, -2);
        trl.topMargin = px(8);
        timed.addView(times, trl);
        timeRow = timed;
        timeBlock.addView(timed, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        live = kit.label(L10n.t("بث مباشر"), 15, GOLD, true);
        live.setGravity(Gravity.CENTER);
        live.setPadding(px(16), 0, px(16), 0);
        live.setBackground(PageKit.round(0x24FBBF24, px(999)));
        timeBlock.addView(live, new FrameLayout.LayoutParams(-2, px(32), Gravity.CENTER));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, px(40));
        bl.topMargin = px(20);
        c.addView(timeBlock, bl);

        // The controls: «التالي» at the start side, as the home's dial.
        LinearLayout controls = new LinearLayout(home);
        controls.setGravity(Gravity.CENTER);
        controls.addView(roundButton(DeckIcon.NEXT, L10n.t("التالي"), () -> quran.skip(true)),
                new LinearLayout.LayoutParams(px(58), px(58)));
        play = new ImageView(home);
        play.setScaleType(ImageView.ScaleType.CENTER);
        GradientDrawable pb = new GradientDrawable();
        pb.setShape(GradientDrawable.OVAL);
        pb.setColor(0xFFFFFFFF);
        play.setBackground(pb);
        play.setElevation(px(10));
        play.setClickable(true);
        play.setContentDescription(L10n.t("تشغيل أو إيقاف"));
        play.setOnClickListener(v -> {
            quran.togglePlayPause();
            handler.postDelayed(this::refreshHero, 300L);
        });
        CarUi.pressable(play, px(999));
        LinearLayout.LayoutParams ppl = new LinearLayout.LayoutParams(px(84), px(84));
        ppl.setMarginStart(px(22));
        ppl.setMarginEnd(px(22));
        controls.addView(play, ppl);
        controls.addView(roundButton(DeckIcon.PREV, L10n.t("السابق"), () -> quran.skip(false)),
                new LinearLayout.LayoutParams(px(58), px(58)));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = px(20);
        c.addView(controls, cl);

        c.addView(new View(home), new LinearLayout.LayoutParams(1, 0, 1f));
        favourite = kit.label("", 19, GOLD, true);
        favourite.setGravity(Gravity.CENTER);
        favourite.setCompoundDrawablePadding(px(10));
        FrameLayout fav = new FrameLayout(home);
        fav.setBackground(PageKit.round(0x24FBBF24, px(999)));
        fav.setClickable(true);
        fav.setOnClickListener(v -> {
            boolean added = quran.toggleCurrentFavorite();
            tv.favouriteChanged();
            CarUi.pulse(favourite);
            L10n.toast(home, added ? L10n.t("تمت الإضافة إلى المفضلة") : L10n.t("تمت الإزالة من المفضلة"), Toast.LENGTH_SHORT).show();
            refreshHero();
            if (tab == TAB_FAVOURITES || tab == TAB_RADIOS || tab == TAB_RECITERS) fillList(false);
        });
        CarUi.pressable(fav, px(999));
        fav.addView(favourite, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        c.addView(fav, new LinearLayout.LayoutParams(-1, px(58)));
        card.addView(c, new FrameLayout.LayoutParams(-1, -1));
        return card;
    }

    private View roundButton(int icon, String name, Runnable action) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        // The play controls are drawn 1.4 times their size (DeckIcon); 24 shows as the design's 34.
        b.setImageDrawable(new DeckIcon(home, icon, 0xFFFFFFFF, px(24)));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x1AFFFFFF);
        b.setBackground(g);
        b.setClickable(true);
        b.setContentDescription(name);
        b.setOnClickListener(v -> {
            action.run();
            handler.postDelayed(this::refreshHero, 300L);
        });
        CarUi.pressable(b, px(999));
        return b;
    }

    private void refreshHero() {
        if (page == null) return;
        boolean on = quran.isPlayingOrBuffering();
        nowLine.setText(on ? L10n.t("يُسمع الآن") : L10n.t("متوقف الآن"));
        nowLine.setTextColor(on ? GOLD : 0x99FFFFFF);
        nowLine.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, on ? DeckIcon.EQ : DeckIcon.PAUSE,
                on ? GOLD : 0x99FFFFFF, px(on ? 18 : 13))), null, null, null);
        boolean surah = quran.mode() == QuranPlayer.MODE_SURAH;
        art.setImageDrawable(new DeckIcon(home, surah ? DeckIcon.BOOK : DeckIcon.RADIO, 0xFFFFFFFF, px(66)));
        String name = quran.currentTitle();
        title.setText(name);
        // A long name (a radio's) on two lines, a little smaller; a surah's stays large on one.
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(name.length() > 16 ? 24 : 30));
        subtitle.setText(surah ? L10n.t("بصوت ") + quran.currentReciter().name : quran.currentSubtitle());
        play.setImageDrawable(new DeckIcon(home, on ? DeckIcon.PAUSE : DeckIcon.PLAY, 0xFF0F172A, px(33)));
        boolean fav = quran.isCurrentFavorite();
        favourite.setText(fav ? L10n.t("في المفضلة") : L10n.t("أضف إلى المفضلة"));
        favourite.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, fav ? DeckIcon.STAR : DeckIcon.STAR_OFF,
                GOLD, px(24))), null, null, null);
        refreshTime();
    }

    private void refreshTime() {
        int d = quran.durationMs();
        boolean timed = d > 0;
        timeRow.setVisibility(timed ? View.VISIBLE : View.INVISIBLE);
        live.setVisibility(timed ? View.GONE : View.VISIBLE);
        if (!timed) return;
        int at = Math.min(d, quran.positionMs());
        progress.set(at / (float) d);
        elapsed.setText(clock(at));
        total.setText(clock(d));
    }

    /** 5:12, or 1:05:12 past the hour (Western digits, as the whole home). */
    private static String clock(long ms) {
        long s = Math.max(0L, ms / 1000L);
        if (s >= 3600) return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    // ================================================================ the tabs

    private View tabStrip() {
        LinearLayout strip = new LinearLayout(home);
        strip.setPadding(px(5), px(5), px(5), px(5));
        strip.setBackground(PageKit.round(kit.tile(), px(999)));
        tabViews.clear();
        for (int i = 0; i < TABS.length; i++) {
            final int which = i;
            TextView t = kit.label(L10n.t(TABS[i]), 17, kit.sub(), true);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setCompoundDrawablePadding(px(8));
            FrameLayout cell = new FrameLayout(home);
            cell.setClickable(true);
            cell.setContentDescription(L10n.t(TABS[i]));
            cell.setOnClickListener(v -> selectTab(which));
            cell.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            CarUi.pressable(cell, px(999));
            tabViews.add(cell);
            strip.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        return strip;
    }

    private void selectTab(int which) {
        tab = which;
        for (int i = 0; i < tabViews.size(); i++) {
            FrameLayout cell = (FrameLayout) tabViews.get(i);
            TextView t = (TextView) cell.getChildAt(0);
            boolean on = i == which;
            int color = on ? 0xFFFFFFFF : kit.sub();
            t.setTextColor(color);
            t.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, TAB_ICONS[i], color, px(20))), null, null, null);
            cell.setBackground(on ? PageKit.gradient(0xFFFBBF24, 0xFFD97706, px(999)) : null);
            cell.setElevation(on ? px(3) : 0);
        }
        fillList(true);
    }

    // ================================================================ the lists

    private void fillList(boolean toCurrent) {
        list.removeAllViews();
        sectionHolder.removeAllViews();
        marks.clear();
        shown = current();
        if (tab == TAB_FAVOURITES) {
            fillFavourites();
        } else if (tab == TAB_RADIOS) {
            fillRadios();
        } else if (tab == TAB_SURAHS) {
            fillSurahs();
        } else {
            fillReciters();
        }
        if (toCurrent) {
            listScroll.scrollTo(0, 0);
            final View cur = list.findViewWithTag("current");
            if (cur != null) {
                listScroll.post(() -> {
                    View row = (View) cur.getParent().getParent();
                    int y = row.getTop() - listScroll.getHeight() / 3;
                    if (y > 0) listScroll.scrollTo(0, y);
                });
            }
        }
    }

    private void section(String name, int n, CharSequence note, int hintIcon, String hintText) {
        sectionHolder.addView(kit.section(name, n, PageKit.AMBER, note), new LinearLayout.LayoutParams(-1, -2));
        hint.setText(hintText);
        hint.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, hintIcon, kit.sub(), px(22))), null, null, null);
    }

    private void fillSurahs() {
        final QuranPlayer.Reciter reciter = quran.currentReciter();
        SpannableStringBuilder note = new SpannableStringBuilder(L10n.t("بصوت ") + reciter.name + " · ");
        int at = note.length();
        note.append("●");
        DeckIcon g = PageKit.sized(new DeckIcon(home, DeckIcon.SAVED, GREEN, px(20)));
        note.setSpan(new ImageSpan(g, ImageSpan.ALIGN_BOTTOM), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        note.append(" ").append(L10n.t("محفوظة في العلبة"));
        section(L10n.t("السور"), 114, note, DeckIcon.SAVE,
                L10n.t("السهم يحفظ السورة في العلبة لتُسمع بلا إنترنت · ضغطة طويلة على المحفوظة تحذفها"));
        LinearLayout row = null;
        for (int i = 1; i <= 114; i++) {
            if ((i - 1) % 3 == 0) {
                row = new LinearLayout(home);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(58));
                lp.topMargin = px(8);
                list.addView(row, lp);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
            if ((i - 1) % 3 > 0) cl.setMarginStart(px(8));
            row.addView(surahRow(reciter.server, i), cl);
        }
    }

    private View surahRow(final String server, final int surah) {
        boolean current = quran.mode() == QuranPlayer.MODE_SURAH && quran.surahNumber() == surah;
        LinearLayout r = new LinearLayout(home);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(10), 0, px(10), 0);
        r.setBackground(rowGround(current, 18));
        TextView num = kit.label(String.valueOf(surah), 17, current ? 0xFFFFFFFF : kit.sub(), true);
        num.setGravity(Gravity.CENTER);
        num.setBackground(current ? PageKit.gradient(0xFFFBBF24, 0xFFD97706, px(12))
                : PageKit.round(kit.light() ? 0xFFFFFFFF : 0x14FFFFFF, px(12)));
        r.addView(num, new LinearLayout.LayoutParams(px(38), px(38)));
        TextView name = kit.label(QuranPlayer.surah(surah - 1), 17, kit.ink(), true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(12));
        r.addView(name, nl);
        final SaveMark mark = new SaveMark(home, current);
        final String k = server + "#" + surah;
        Integer running = downloads.get(k);
        mark.setState(running != null ? running : SurahDownloads.saved(home, server, surah) ? 100 : -2);
        marks.put(k, mark);
        mark.setClickable(true);
        mark.setContentDescription(L10n.t("حفظ السورة للطريق"));
        mark.setOnClickListener(v -> save(server, surah));
        View.OnLongClickListener forget = v -> {
            if (SurahDownloads.saved(home, server, surah) && SurahDownloads.delete(home, server, surah)) {
                mark.setState(-2);
                L10n.toast(home, L10n.t("حُذفت سورة ") + QuranPlayer.surah(surah - 1) + L10n.t(" من العلبة"), Toast.LENGTH_SHORT).show();
                return true;
            }
            return false;
        };
        mark.setOnLongClickListener(forget);
        r.addView(mark, new LinearLayout.LayoutParams(px(36), px(36)));
        if (current) num.setTag("current");
        r.setClickable(true);
        r.setContentDescription(QuranPlayer.surah(surah - 1));
        r.setOnClickListener(v -> quran.selectSurah(surah, true));
        r.setOnLongClickListener(forget);
        CarUi.pressable(r, px(18));
        return r;
    }

    /** Saves a surah on the box; its mark shows the download, wherever the page is by then. */
    private void save(final String server, final int surah) {
        final String k = server + "#" + surah;
        if (downloads.containsKey(k) || SurahDownloads.saved(home, server, surah)) return;
        downloads.put(k, 0);
        SaveMark m = marks.get(k);
        if (m != null) m.setState(0);
        home.background(() -> SurahDownloads.download(home, server, surah, percent -> home.runOnUiThread(() -> {
            if (percent < 0 || percent >= 100) {
                downloads.remove(k);
            } else {
                downloads.put(k, percent);
            }
            SaveMark shownMark = marks.get(k);
            if (shownMark != null) shownMark.setState(percent);
            if (percent < 0) {
                L10n.toast(home, L10n.t("تعذّر حفظ سورة ") + QuranPlayer.surah(surah - 1), Toast.LENGTH_SHORT).show();
            }
        })));
    }

    private void fillReciters() {
        List<QuranPlayer.Reciter> reciters = quran.reciters();
        section(L10n.t("القرّاء"), reciters.size(), L10n.t("النجمة تضيف القارئ إلى المفضلة"), DeckIcon.TOUCH,
                L10n.t("لمسة تشغّل السورة نفسها بصوت القارئ"));
        List<View> rows = new ArrayList<>();
        for (int i = 0; i < reciters.size(); i++) {
            final int idx = i;
            final QuranPlayer.Reciter r = reciters.get(i);
            boolean current = quran.mode() == QuranPlayer.MODE_SURAH && quran.reciterIndex() == i;
            rows.add(card(letterAvatar(r.name, i), r.name,
                    current ? L10n.t("سورة ") + QuranPlayer.surah(quran.surahNumber() - 1) + " · " + L10n.t("يُسمع الآن") : null,
                    current, () -> quran.selectReciter(idx, true),
                    star(() -> quran.isReciterFavorite(r), () -> quran.toggleReciterFavorite(r))));
        }
        twoColumns(rows);
    }

    private void fillRadios() {
        List<QuranPlayer.RadioStation> radios = quran.radios();
        section(L10n.t("الإذاعات"), radios.size(), L10n.t("النجمة تضيف الإذاعة إلى المفضلة"), DeckIcon.TOUCH,
                L10n.t("لمسة تشغّل الإذاعة · بث مباشر على مدار الساعة"));
        List<View> rows = new ArrayList<>();
        for (int i = 0; i < radios.size(); i++) {
            final int idx = i;
            final QuranPlayer.RadioStation r = radios.get(i);
            boolean current = quran.mode() == QuranPlayer.MODE_RADIO && quran.radioIndex() == i;
            rows.add(card(iconAvatar(DeckIcon.RADIO, i), r.name, current ? L10n.t("بث مباشر · يُسمع الآن") : null,
                    current, () -> quran.selectRadio(idx, true),
                    star(() -> quran.isRadioFavorite(r), () -> quran.toggleRadioFavorite(r))));
        }
        twoColumns(rows);
    }

    private void fillFavourites() {
        List<View> rows = new ArrayList<>();
        List<QuranPlayer.RadioStation> radios = quran.radios();
        for (int i = 0; i < radios.size(); i++) {
            final QuranPlayer.RadioStation r = radios.get(i);
            if (!quran.isRadioFavorite(r)) continue;
            final int idx = i;
            boolean current = quran.mode() == QuranPlayer.MODE_RADIO && quran.radioIndex() == i;
            rows.add(card(iconAvatar(DeckIcon.RADIO, i), r.name, current ? L10n.t("بث مباشر · يُسمع الآن") : L10n.t("إذاعة"),
                    current, () -> quran.selectRadio(idx, true),
                    star(() -> quran.isRadioFavorite(r), () -> quran.toggleRadioFavorite(r))));
        }
        List<QuranPlayer.Reciter> reciters = quran.reciters();
        for (int i = 0; i < reciters.size(); i++) {
            final QuranPlayer.Reciter r = reciters.get(i);
            if (!quran.isReciterFavorite(r)) continue;
            final int idx = i;
            boolean current = quran.mode() == QuranPlayer.MODE_SURAH && quran.reciterIndex() == i;
            rows.add(card(letterAvatar(r.name, i), r.name,
                    current ? L10n.t("سورة ") + QuranPlayer.surah(quran.surahNumber() - 1) + " · " + L10n.t("يُسمع الآن") : L10n.t("قارئ"),
                    current, () -> quran.selectReciter(idx, true),
                    star(() -> quran.isReciterFavorite(r), () -> quran.toggleReciterFavorite(r))));
        }
        // The surahs saved on the box, of the reciter chosen now.
        final QuranPlayer.Reciter reciter = quran.currentReciter();
        for (int i = 1; i <= 114; i++) {
            if (!SurahDownloads.saved(home, reciter.server, i)) continue;
            final int surah = i;
            boolean current = quran.mode() == QuranPlayer.MODE_SURAH && quran.surahNumber() == i;
            TextView num = kit.label(String.valueOf(i), 19, 0xFFFFFFFF, true);
            num.setGravity(Gravity.CENTER);
            GradientDrawable g = PageKit.gradient(0xFF34D399, 0xFF059669, 0);
            g.setShape(GradientDrawable.OVAL);
            num.setBackground(g);
            SaveMark mark = new SaveMark(home, current);
            mark.setState(100);
            rows.add(card(num, L10n.t("سورة ") + QuranPlayer.surah(i - 1), L10n.t("محفوظة في العلبة · بصوت ") + reciter.name,
                    current, () -> quran.selectSurah(surah, true), mark));
        }
        section(L10n.t("المفضلة"), rows.size(), L10n.t("ما اخترته بالنجمة، والسور المحفوظة في العلبة"), DeckIcon.STAR,
                L10n.t("النجمة في الإذاعات والقرّاء تضيف إلى هنا · والسور التي تحفظها تظهر هنا أيضًا"));
        if (rows.isEmpty()) {
            TextView empty = kit.label(L10n.t("لا مفضلة بعد. النجمة بجانب كل إذاعة وقارئ تضيفه، والسهم بجانب كل سورة يحفظها في العلبة للطريق."),
                    17, kit.sub(), false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(px(40), px(60), px(40), px(20));
            list.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        twoColumns(rows);
    }

    private void twoColumns(List<View> rows) {
        LinearLayout line = null;
        for (int i = 0; i < rows.size(); i++) {
            if (i % 2 == 0) {
                line = new LinearLayout(home);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(72));
                lp.topMargin = px(10);
                list.addView(line, lp);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % 2 > 0) cl.setMarginStart(px(10));
            line.addView(rows.get(i), cl);
        }
        if (rows.size() % 2 == 1) {
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
            cl.setMarginStart(px(10));
            line.addView(new View(home), cl);
        }
    }

    /** A row of two columns: the avatar, the name (and a line under it), and its mark at the end. */
    private View card(View avatar, String name, String under, boolean current, Runnable click, View end) {
        LinearLayout r = new LinearLayout(home);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(12), 0, px(10), 0);
        r.setBackground(rowGround(current, 20));
        r.addView(avatar, new LinearLayout.LayoutParams(px(48), px(48)));
        if (current) avatar.setTag("current");
        LinearLayout texts = new LinearLayout(home);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView n = kit.label(name, 18, kit.ink(), true);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(n, new LinearLayout.LayoutParams(-1, -2));
        if (under != null) {
            TextView u = kit.label(under, 14, current ? kit.tone(PageKit.AMBER) : kit.sub(), false);
            u.setSingleLine(true);
            u.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(u, new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.setMarginStart(px(14));
        tl.setMarginEnd(px(8));
        r.addView(texts, tl);
        r.addView(end, new LinearLayout.LayoutParams(px(44), px(44)));
        r.setClickable(true);
        r.setContentDescription(name);
        r.setOnClickListener(v -> click.run());
        CarUi.pressable(r, px(20));
        return r;
    }

    private GradientDrawable rowGround(boolean current, int radius) {
        GradientDrawable g = PageKit.round(current ? (kit.light() ? 0xFFFEF3E2 : 0x24F59E0B) : kit.tile(), px(radius));
        if (current) g.setStroke(Math.max(2, px(2)), 0x8CF59E0B);
        return g;
    }

    private TextView letterAvatar(String name, int index) {
        String s = name == null ? "" : name.trim();
        TextView a = kit.label(s.isEmpty() ? "" : s.substring(0, s.offsetByCodePoints(0, 1)), 21, 0xFFFFFFFF, true);
        a.setGravity(Gravity.CENTER);
        a.setIncludeFontPadding(false);
        a.setBackground(avatarGround(index));
        return a;
    }

    private ImageView iconAvatar(int icon, int index) {
        ImageView a = kit.icon(icon, 0xFFFFFFFF, 24);
        a.setBackground(avatarGround(index));
        return a;
    }

    private static GradientDrawable avatarGround(int index) {
        int[] c = AVATARS[index % AVATARS.length];
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, c);
        g.setShape(GradientDrawable.OVAL);
        return g;
    }

    interface Check {
        boolean on();
    }

    /** A star at the end of a row: one tap adds or removes the favourite, with one beat. */
    private View star(final Check isOn, final Runnable toggle) {
        final ImageView s = new ImageView(home);
        s.setScaleType(ImageView.ScaleType.CENTER);
        final Runnable paint = () -> s.setImageDrawable(new DeckIcon(home, isOn.on() ? DeckIcon.STAR : DeckIcon.STAR_OFF,
                isOn.on() ? AMBER : kit.sub(), px(26)));
        paint.run();
        s.setClickable(true);
        s.setContentDescription(L10n.t("المفضلة"));
        s.setOnClickListener(v -> {
            toggle.run();
            paint.run();
            CarUi.pulse(s);
            tv.favouriteChanged();
            refreshHero();
            if (tab == TAB_FAVOURITES) fillList(false);
        });
        CarUi.pressable(s, px(999));
        return s;
    }

    // ================================================================ pieces

    /**
     * The dark card behind what is heard now: deep brown to black, with the gold light around the art. Drawn in
     * software into a bitmap: the emulator's GPU fails on gradient shaders.
     */
    private final class HeroCard extends FrameLayout {
        private Bitmap art;
        private View glowAt;
        private int glowY = -1;

        HeroCard(Context c) {
            super(c);
            setWillNotDraw(false);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(30));
                }
            });
            setElevation(px(8));
        }

        void glowAround(View v) {
            glowAt = v;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            art = null;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            int gy = h / 4;
            if (glowAt != null && glowAt.getHeight() > 0) {
                View p = (View) glowAt.getParent();
                gy = p.getTop() + glowAt.getTop() + glowAt.getHeight() / 2;
            }
            if (art == null || gy != glowY) {
                glowY = gy;
                Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas k = new Canvas(b);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                RectF box = new RectF(0, 0, w, h);
                p.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF2A1C0A, 0xFF120C06, 0xFF07060A},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                k.drawRoundRect(box, px(30), px(30), p);
                float r = Math.max(1, px(250));
                p.setShader(new RadialGradient(w / 2f, gy, r, new int[]{0x4DFBBF24, 0x00FBBF24}, null, Shader.TileMode.CLAMP));
                k.save();
                android.graphics.Path clip = new android.graphics.Path();
                clip.addRoundRect(box, px(30), px(30), android.graphics.Path.Direction.CW);
                k.clipPath(clip);
                k.drawCircle(w / 2f, gy, r, p);
                k.restore();
                art = b;
            }
            c.drawBitmap(art, 0, 0, null);
        }
    }

    /** The bar of a surah's progress, from left to right: the track and the gold fill. */
    private final class Progress extends View {
        private final GradientDrawable track = PageKit.round(0x1FFFFFFF, 999);
        private final GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFD97706, 0xFFFCD34D});
        private float at;

        Progress(Context c) {
            super(c);
            fill.setCornerRadius(999);
        }

        void set(float f) {
            float v = Math.max(0f, Math.min(1f, f));
            if (Math.abs(v - at) < 0.0005f) return;
            at = v;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            track.setBounds(0, 0, w, h);
            track.draw(c);
            int fw = Math.round(w * at);
            if (fw > 0) {
                fill.setBounds(0, 0, Math.max(fw, h), h);
                fill.draw(c);
            }
        }
    }

    /**
     * A surah's mark: the arrow to save it on the box, the ring of its download, or the green (gold, when it is the one
     * heard now) mark of a saved surah.
     */
    private final class SaveMark extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private final boolean current;
        private int percent = -2; // -2 not saved, -1 failed, 0..99 downloading, 100 saved
        private DeckIcon glyph;

        SaveMark(Context c, boolean current) {
            super(c);
            this.current = current;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setState(int p) {
            boolean becameSaved = p == 100 && percent >= 0 && percent < 100;
            percent = p;
            glyph = p == 100 ? new DeckIcon(home, DeckIcon.SAVED, current ? AMBER : GREEN, px(26))
                    : p < 0 ? new DeckIcon(home, DeckIcon.SAVE, kit.sub(), px(26)) : null;
            if (becameSaved) CarUi.pulse(this);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, s = px(26);
            if (glyph != null) {
                glyph.setBounds(Math.round(cx - s / 2), Math.round(cy - s / 2), Math.round(cx + s / 2), Math.round(cy + s / 2));
                glyph.draw(c);
                return;
            }
            float stroke = Math.max(2f, px(3));
            float r = s / 2f - stroke / 2f;
            arc.set(cx - r, cy - r, cx + r, cy + r);
            paint.setStrokeWidth(stroke);
            paint.setColor(0x4D94A3B8);
            c.drawCircle(cx, cy, r, paint);
            paint.setColor(AMBER);
            c.drawArc(arc, -90, Math.max(18f, 3.6f * percent), false, paint);
        }
    }
}
