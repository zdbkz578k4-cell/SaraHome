package com.example.duohome;

import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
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

/**
 * 5.7.0-car: «الإذاعات» as a full page (the approved mockup «صفحة الإذاعات، التصميم الأول»). At the start side, what is
 * heard now: the station's logo, its light wave in its own colour, the controls and the favourite. At the other, the
 * groups on top with their counts, and under them the stations from the chosen group on. The favourites come first, with
 * what was heard last. A search in the head finds a station by its name, its country or its group.
 */
final class RadioPage {
    private static final int FAVOURITES = -1, ALL = -2, FOUND = -3;
    private static final int GOLD = 0xFFF59E0B;

    private final CarHome tv;
    private final HomeActivity home;
    private final QuranPlayer quran;
    private final PageKit kit;
    private FrameLayout page;
    /** The group the list starts from: a tab of RadioStations, the favourites, or all of them. */
    private int group = FAVOURITES;
    private String wanted = "";
    private boolean wide;

    private PageKit.GlowCard card;
    private LightRibbon wave;
    private FrameLayout nowLogo;
    private TextView nowLine, nowName, nowNote, favourite;
    private ImageView play;
    private View favouriteBox;
    private String nowShown = "";

    private LinearLayout chips, list;
    private ScrollView scroll;
    private EditText search;
    /** The stations on the page now, painted again when what plays or a favourite changes. */
    private final List<Tile> tiles = new ArrayList<>();

    RadioPage(CarHome tv) {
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

    // ================================================================ the page

    /** Opens on the favourites, or on the group of the station heard now when it is not among them. */
    void open() {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        if (page != null) close();
        wanted = "";
        nowShown = "";
        if (quran.mode() == QuranPlayer.MODE_FM && !quran.isFmFavorite(quran.fmId())) {
            group = quran.fmStation().tab;
        } else if (quran.mode() == QuranPlayer.MODE_RADIO) {
            group = RadioStations.TAB_QURAN;
        } else {
            group = quran.fmFavorites().isEmpty() ? ALL : FAVOURITES;
        }
        wide = tv.view.getWidth() > tv.view.getHeight() * 2.1f;
        page = kit.page();
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(18), px(24), px(20));
        PageKit.shadows(col);
        LinearLayout head = kit.head(DeckIcon.RADIO, 0xFFFB7185, 0xFFE11D48, L10n.t("الإذاعات"), null, 0, this::close);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(380), px(52));
        sl.setMarginEnd(px(14));
        head.addView(searchBox(), head.getChildCount() - 1, sl);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout main = new LinearLayout(home);
        main.setPadding(0, px(14), 0, 0);
        PageKit.shadows(main);
        main.addView(nowCard(), new LinearLayout.LayoutParams(px(wide ? 430 : 340), -1));
        LinearLayout panel = kit.panelBox();
        chips = new LinearLayout(home);
        chips.setOrientation(LinearLayout.VERTICAL);
        panel.addView(chips, new LinearLayout.LayoutParams(-1, -2));
        scroll = new ScrollView(home);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(home);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, 0, 1f);
        ll.topMargin = px(16);
        panel.addView(scroll, ll);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -1, 1f);
        pl.setMarginStart(px(18));
        main.addView(panel, pl);
        col.addView(main, new LinearLayout.LayoutParams(-1, 0, 1f));
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));

        paintChips();
        fill();
        refresh();
        kit.show(page);
        // The wave on the page takes the place of the home's own while the page covers it.
        tv.deck.setCovered(true);
        wave.setShown(true);
    }

    void close() {
        if (page == null) return;
        hideKeyboard();
        wave.setShown(false);
        tv.view.removeView(page);
        page = null;
        tiles.clear();
        tv.deck.setCovered(false);
    }

    /** The home leaves the screen or is back: nothing is drawn behind another app. */
    void setShown(boolean shown) {
        if (page != null) wave.setShown(shown);
    }

    /** Back: a search first, then the page. */
    void back() {
        if (!wanted.isEmpty()) search.setText("");
        else close();
    }

    private View searchBox() {
        LinearLayout box = new LinearLayout(home);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(px(20), 0, px(20), 0);
        box.setBackground(PageKit.round(kit.panel(), px(999)));
        if (kit.light()) box.setElevation(px(3));
        box.addView(kit.icon(DeckIcon.SEARCH, kit.sub(), 25), new LinearLayout.LayoutParams(px(30), px(30)));
        search = new EditText(home);
        search.setBackground(null);
        search.setPadding(px(10), 0, 0, 0);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(17));
        search.setTypeface(Fonts.of(400));
        search.setTextColor(kit.ink());
        search.setHintTextColor(kit.sub());
        search.setHint(L10n.t("ابحث باسم الإذاعة أو البلد"));
        search.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        search.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        search.setOnEditorActionListener((v, action, e) -> {
            hideKeyboard();
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String now = plain(s.toString());
                if (now.equals(wanted) || page == null) return;
                wanted = now;
                paintChips();
                fill();
                scroll.scrollTo(0, 0);
            }
        });
        box.addView(search, new LinearLayout.LayoutParams(0, -1, 1f));
        return box;
    }

    private void hideKeyboard() {
        InputMethodManager m = home.getSystemService(InputMethodManager.class);
        if (m != null) m.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    // ================================================================ what is heard now

    private View nowCard() {
        card = new PageKit.GlowCard(home, px(30));
        LinearLayout c = new LinearLayout(home);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(0, px(20), 0, px(22));

        nowLine = kit.label("", 16, 0xFFFFFFFF, true);
        nowLine.setGravity(Gravity.CENTER);
        nowLine.setCompoundDrawablePadding(px(9));
        c.addView(nowLine, new LinearLayout.LayoutParams(-2, -2));

        nowLogo = new FrameLayout(home);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(px(150), px(150));
        ll.topMargin = px(18);
        c.addView(nowLogo, ll);
        card.glowAround(nowLogo);

        nowName = kit.label("", 30, 0xFFFFFFFF, true);
        nowName.setGravity(Gravity.CENTER);
        nowName.setMaxLines(1);
        nowName.setPadding(px(22), 0, px(22), 0);
        nowName.setAutoSizeTextTypeUniformWithConfiguration(px(18), px(30), 1, android.util.TypedValue.COMPLEX_UNIT_PX);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, px(44));
        nl.topMargin = px(12);
        c.addView(nowName, nl);
        nowNote = kit.label("", 17, 0xB3FFFFFF, false);
        nowNote.setGravity(Gravity.CENTER);
        nowNote.setSingleLine(true);
        nowNote.setEllipsize(TextUtils.TruncateAt.END);
        nowNote.setPadding(px(22), 0, px(22), 0);
        c.addView(nowNote, new LinearLayout.LayoutParams(-1, -2));

        wave = new LightRibbon(home);
        wave.setLevels(tv.deck.levels(), null);
        c.addView(wave, new LinearLayout.LayoutParams(-1, 0, 1f));

        // In the order of every player (back on the left), as the home's dial.
        LinearLayout controls = new LinearLayout(home);
        controls.setGravity(Gravity.CENTER);
        controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        controls.addView(roundButton(DeckIcon.PREV, L10n.t("السابق"), () -> quran.skip(false)),
                new LinearLayout.LayoutParams(px(62), px(62)));
        play = new ImageView(home);
        play.setScaleType(ImageView.ScaleType.CENTER);
        play.setBackground(PageKit.round(0xFFFFFFFF, px(999)));
        play.setClickable(true);
        play.setContentDescription(L10n.t("تشغيل أو إيقاف"));
        play.setOnClickListener(v -> quran.togglePlayPause());
        CarUi.pressable(play, px(999));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(88), px(88));
        pl.setMarginStart(px(22));
        pl.setMarginEnd(px(22));
        controls.addView(play, pl);
        controls.addView(roundButton(DeckIcon.NEXT, L10n.t("التالي"), () -> quran.skip(true)),
                new LinearLayout.LayoutParams(px(62), px(62)));
        c.addView(controls, new LinearLayout.LayoutParams(-1, -2));

        favourite = kit.label("", 18, 0xFFFFFFFF, true);
        favourite.setGravity(Gravity.CENTER);
        favourite.setCompoundDrawablePadding(px(11));
        FrameLayout fav = new FrameLayout(home);
        fav.setClickable(true);
        fav.setOnClickListener(v -> {
            quran.toggleCurrentFavorite();
            CarUi.pulse(favourite);
            favouriteChanged();
        });
        CarUi.pressable(fav, px(999));
        fav.addView(favourite, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        favouriteBox = fav;
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, px(56));
        fl.topMargin = px(20);
        fl.setMarginStart(px(24));
        fl.setMarginEnd(px(24));
        c.addView(fav, fl);
        card.addView(c, new FrameLayout.LayoutParams(-1, -1));
        return card;
    }

    private View roundButton(int icon, String name, Runnable action) {
        ImageView b = new ImageView(home);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new DeckIcon(home, icon, 0xFFFFFFFF, px(26)));
        b.setBackground(PageKit.round(0x1FFFFFFF, px(999)));
        b.setClickable(true);
        b.setContentDescription(name);
        b.setOnClickListener(v -> action.run());
        CarUi.pressable(b, px(999));
        return b;
    }

    /** Follows the player: called by the home on every change of what plays. */
    void refresh() {
        if (page == null) return;
        boolean on = quran.isPlayingOrBuffering();
        boolean fm = quran.mode() == QuranPlayer.MODE_FM;
        Entry now = fm ? new Entry(quran.fmStation()) : quran.mode() == QuranPlayer.MODE_RADIO ? new Entry(quran.radioIndex()) : null;
        int[][] colours = CarDeck.HomeColors.brand(now == null ? GOLD : now.colour());
        int tint = CarDeck.HomeColors.mix(colours[0][1], 0xFFFFFFFF, 0.55f);
        nowLine.setText(on ? L10n.t("يُسمع الآن · بث مباشر") : L10n.t("متوقف الآن"));
        nowLine.setTextColor(on ? tint : 0x99FFFFFF);
        nowLine.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, on ? DeckIcon.EQ : DeckIcon.PAUSE,
                on ? tint : 0x99FFFFFF, px(on ? 19 : 13))), null, null, null);
        play.setImageDrawable(new DeckIcon(home, on ? DeckIcon.PAUSE : DeckIcon.PLAY, 0xFF0B1220, px(34)));
        wave.setMoving(on);
        String key = now == null ? "surah" : now.key();
        if (!key.equals(nowShown)) {
            nowShown = key;
            nowLogo.removeAllViews();
            nowLogo.addView(logo(now, 150, 38), new FrameLayout.LayoutParams(-1, -1));
            nowName.setText(L10n.local(quran.currentTitle()));
            nowNote.setText(L10n.local(now == null ? quran.currentSubtitle() : now.note()));
            wave.setColors(colours[0][0], colours[0][1], colours[0][2]);
            card.setColours(colours[1][2]);
        }
        boolean fav = quran.isCurrentFavorite();
        int fc = fav ? 0xFFFCD34D : 0xFFFFFFFF;
        favourite.setText(fav ? L10n.t("في المفضلة") : L10n.t("أضف إلى المفضلة"));
        favourite.setTextColor(fc);
        favourite.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, fav ? DeckIcon.STAR : DeckIcon.STAR_OFF,
                fc, px(26))), null, null, null);
        favouriteBox.setBackground(PageKit.round(fav ? 0x33F59E0B : 0x1AFFFFFF, px(999)));
        for (Tile t : tiles) t.paint();
    }

    // ================================================================ the stations

    /** One station of the page: one of the list, or one of the Quran radios the app has always had. */
    private final class Entry {
        final RadioStations.Station station;
        final int quranRadio;

        Entry(RadioStations.Station s) {
            station = s;
            quranRadio = -1;
        }

        Entry(int radio) {
            station = null;
            quranRadio = radio;
        }

        String key() {
            return station != null ? station.id : "q" + quranRadio;
        }

        String name() {
            return station != null ? station.name : quran.radios().get(quranRadio).name;
        }

        String note() {
            return station != null ? station.note : L10n.t("إذاعة مباشرة 24 ساعة");
        }

        int tab() {
            return station != null ? station.tab : RadioStations.TAB_QURAN;
        }

        int colour() {
            int c = station != null ? RadioStations.brand(station.id) : GOLD;
            return c != 0 ? c : RadioStations.COLORS[tab()][0];
        }

        boolean current() {
            return station != null ? quran.mode() == QuranPlayer.MODE_FM && station.id.equals(quran.fmId())
                    : quran.mode() == QuranPlayer.MODE_RADIO && quran.radioIndex() == quranRadio;
        }

        boolean favourite() {
            return station != null ? quran.isFmFavorite(station.id) : quran.isRadioFavorite(quran.radios().get(quranRadio));
        }

        void play() {
            if (station != null) quran.selectFm(station.id, true);
            else quran.selectRadio(quranRadio, true);
        }
    }

    private List<Entry> of(int tab) {
        List<Entry> out = new ArrayList<>();
        for (RadioStations.Station s : RadioStations.inTab(tab)) out.add(new Entry(s));
        if (tab == RadioStations.TAB_QURAN) {
            for (int i = 0; i < quran.radios().size(); i++) out.add(new Entry(i));
        }
        return out;
    }

    private List<Entry> favourites() {
        List<Entry> out = new ArrayList<>();
        for (String id : quran.fmFavorites()) {
            RadioStations.Station s = RadioStations.byId(id);
            if (s != null) out.add(new Entry(s));
        }
        for (int i = 0; i < quran.radios().size(); i++) {
            if (quran.isRadioFavorite(quran.radios().get(i))) out.add(new Entry(i));
        }
        return out;
    }

    /** What was heard last, the newest first. */
    private List<Entry> recent(int most) {
        List<Entry> out = new ArrayList<>();
        for (String key : quran.recentStations()) {
            if (out.size() >= most) break;
            RadioStations.Station s = RadioStations.byId(key);
            if (s != null) {
                out.add(new Entry(s));
                continue;
            }
            for (int i = 0; i < quran.radios().size(); i++) {
                if (quran.radios().get(i).url.equals(key)) out.add(new Entry(i));
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- the groups

    private void paintChips() {
        chips.removeAllViews();
        int[] tabs = RadioStations.ORDER;
        int[] groups = new int[tabs.length + 2];
        groups[0] = FAVOURITES;
        groups[1] = ALL;
        System.arraycopy(tabs, 0, groups, 2, tabs.length);
        // One line on the wide screen, two on the narrow: every group's name shows whole.
        int lines = wide ? 1 : 2, each = (groups.length + lines - 1) / lines;
        LinearLayout row = null;
        for (int i = 0; i < groups.length; i++) {
            if (i % each == 0) {
                row = new LinearLayout(home);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(50));
                if (i > 0) rl.topMargin = px(8);
                chips.addView(row, rl);
            } else {
                row.addView(new View(home), new LinearLayout.LayoutParams(px(8), 1, 0.4f));
            }
            // The chips share the line's spare room, so both ends of the line are full.
            row.addView(chip(groups[i]), new LinearLayout.LayoutParams(-2, -1, wide ? 0 : 1f));
        }
    }

    private View chip(final int which) {
        boolean on = which == group && wanted.isEmpty();
        int fg = on ? 0xFFFFFFFF : kit.light() ? 0xFF334155 : 0xFFCFE3EC;
        int count = which == FAVOURITES ? favourites().size() : 0;
        if (which == ALL) {
            for (int t : RadioStations.ORDER) count += of(t).size();
        } else if (which >= 0) {
            count = of(which).size();
        }
        String name = L10n.t(which == FAVOURITES ? "المفضلة" : which == ALL ? "كل الإذاعات" : RadioStations.TABS[which]);
        LinearLayout chip = new LinearLayout(home);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(px(16), 0, px(16), 0);
        chip.setBackground(on ? PageKit.gradient(0xFFFB7185, 0xFFE11D48, px(999)) : PageKit.round(kit.tile(), px(999)));
        int icon = which == FAVOURITES ? DeckIcon.STAR : which == ALL ? DeckIcon.APPS
                : which == RadioStations.TAB_NEWS ? DeckIcon.NEWS : which == RadioStations.TAB_QURAN ? DeckIcon.BOOK : 0;
        if (icon != 0) {
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(22), px(22));
            il.setMarginEnd(px(9));
            chip.addView(kit.icon(icon, on ? 0xFFFFFFFF : kit.sub(), 21), il);
        }
        TextView t = kit.label(name, 17, fg, on);
        t.setSingleLine(true);
        chip.addView(t, new LinearLayout.LayoutParams(-2, -2));
        TextView n = kit.label(String.valueOf(count), 14, on ? 0xD9FFFFFF : kit.sub(), false);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.setMarginStart(px(9));
        chip.addView(n, nl);
        chip.setClickable(true);
        chip.setContentDescription(name);
        chip.setOnClickListener(v -> {
            group = which;
            hideKeyboard();
            if (!wanted.isEmpty()) {
                wanted = "";
                search.setText("");
            }
            paintChips();
            fill();
            scroll.scrollTo(0, 0);
        });
        CarUi.pressable(chip, px(999));
        return chip;
    }

    // ---------------------------------------------------------------- the list

    private void fill() {
        list.removeAllViews();
        tiles.clear();
        int columns = wide ? 4 : 3;
        if (!wanted.isEmpty()) {
            List<Entry> found = new ArrayList<>();
            for (int t : RadioStations.ORDER) {
                for (Entry e : of(t)) {
                    if (plain(e.name() + " " + e.note() + " " + RadioStations.TABS[t]).contains(wanted)) found.add(e);
                }
            }
            section(L10n.t("نتائج البحث"), found.size(), null);
            if (found.isEmpty()) empty(L10n.t("لا توجد إذاعة بهذا الاسم. جرّب جزءًا من الاسم أو اسم البلد."));
            else rows(found, columns, FOUND);
            return;
        }
        int from = 0;
        if (group == FAVOURITES) {
            List<Entry> favs = favourites();
            section(L10n.t("المفضلة"), favs.size(), favs.isEmpty() ? null : L10n.t("ضغطة طويلة لتقديمها في الترتيب"));
            if (favs.isEmpty()) empty(L10n.t("لا إذاعات في المفضلة بعد: المس النجمة في أي إذاعة لتضيفها."));
            else cards(favs, wide ? 6 : 4);
            List<Entry> last = recent(columns);
            if (!last.isEmpty()) {
                section(L10n.t("آخر ما سمعت"), last.size(), null);
                rows(last, columns, FAVOURITES);
            }
        } else if (group >= 0) {
            while (RadioStations.ORDER[from] != group) from++;
        }
        for (int i = from; i < RadioStations.ORDER.length; i++) {
            int t = RadioStations.ORDER[i];
            List<Entry> part = of(t);
            section(L10n.t(RadioStations.TABS[t]), part.size(),
                    i == from && group != FAVOURITES ? L10n.t("النجمة تضيف الإذاعة إلى المفضلة") : null);
            rows(part, columns, t);
        }
    }

    private void section(String name, int n, String note) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (list.getChildCount() > 0) lp.topMargin = px(18);
        lp.bottomMargin = px(1);
        list.addView(kit.section(name, n, PageKit.ROSE, note), lp);
    }

    private void empty(String words) {
        TextView t = kit.label(words, 17, kit.sub(), false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(20), px(44), px(20), px(44));
        list.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    private void rows(List<Entry> entries, int columns, int tab) {
        LinearLayout row = null;
        for (int i = 0; i < Math.ceil(entries.size() / (double) columns) * columns; i++) {
            if (i % columns == 0) {
                row = new LinearLayout(home);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(84));
                rl.topMargin = px(10);
                list.addView(row, rl);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % columns > 0) cl.setMarginStart(px(10));
            row.addView(i < entries.size() ? row(entries.get(i)) : new View(home), cl);
        }
    }

    private void cards(List<Entry> entries, int columns) {
        LinearLayout row = null;
        for (int i = 0; i < Math.ceil(entries.size() / (double) columns) * columns; i++) {
            if (i % columns == 0) {
                row = new LinearLayout(home);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(wide ? 178 : 158));
                rl.topMargin = px(12);
                list.addView(row, rl);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % columns > 0) cl.setMarginStart(px(12));
            row.addView(i < entries.size() ? card(entries.get(i)) : new View(home), cl);
        }
    }

    /** What of a station's tile changes with what plays: its ground, its line, its bars and its star. */
    private final class Tile {
        final Entry entry;
        final View box;
        final float radius;
        TextView note;
        ImageView bars, star;
        private String painted = "";

        Tile(Entry entry, View box, float radius) {
            this.entry = entry;
            this.box = box;
            this.radius = radius;
        }

        void paint() {
            boolean on = entry.current(), playing = on && quran.isPlayingOrBuffering(), fav = entry.favourite();
            String now = on + "/" + playing + "/" + fav;
            if (now.equals(painted)) return;
            painted = now;
            int c = entry.colour();
            boolean day = kit.light();
            android.graphics.drawable.GradientDrawable g = PageKit.round(!on ? kit.tile()
                    : day ? CarDeck.HomeColors.mix(c, 0xFFFFFFFF, 0.86f) : CarDeck.HomeColors.mix(c, 0xFF0B2A40, 0.55f), px(radius));
            int strong = day ? CarDeck.HomeColors.mix(c, 0xFF0F172A, 0.25f) : CarDeck.HomeColors.mix(c, 0xFFFFFFFF, 0.6f);
            if (on) g.setStroke(Math.max(2, px(2.5f)), day ? c | 0xFF000000 : CarDeck.HomeColors.mix(c, 0xFFFFFFFF, 0.25f));
            box.setBackground(g);
            if (note != null) {
                note.setText(!on ? L10n.local(entry.note()) : playing ? L10n.t("يُسمع الآن") : L10n.t("متوقف الآن"));
                note.setTextColor(on ? strong : kit.sub());
                note.setTypeface(Fonts.of(on ? 700 : 400));
            }
            bars.setVisibility(playing ? View.VISIBLE : View.GONE);
            if (playing) bars.setImageDrawable(new DeckIcon(home, DeckIcon.EQ, strong, px(24)));
            if (star != null) {
                star.setImageDrawable(new DeckIcon(home, fav ? DeckIcon.STAR : DeckIcon.STAR_OFF, fav ? GOLD : kit.sub(), px(28)));
            }
        }
    }

    /** A station as a row: its logo, its name and its line, and the star at its end. */
    private View row(final Entry e) {
        LinearLayout r = new LinearLayout(home);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(12), 0, px(6), 0);
        r.addView(logo(e, 60, 17), new LinearLayout.LayoutParams(px(60), px(60)));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView n = kit.label(L10n.local(e.name()), wide ? 19 : 18, kit.ink(), true);
        n.setTextDirection(L10n.textDir()); // a Latin name begins beside its picture too
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(n, new LinearLayout.LayoutParams(-1, -2));
        Tile t = new Tile(e, r, 22);
        t.note = kit.label("", 14.5f, kit.sub(), false);
        t.note.setSingleLine(true);
        t.note.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(t.note, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.setMarginStart(px(14));
        r.addView(words, wl);
        t.bars = new ImageView(home);
        t.bars.setScaleType(ImageView.ScaleType.CENTER);
        r.addView(t.bars, new LinearLayout.LayoutParams(px(30), px(30)));
        t.star = new ImageView(home);
        t.star.setScaleType(ImageView.ScaleType.CENTER);
        t.star.setClickable(true);
        t.star.setContentDescription(L10n.t("المفضلة"));
        t.star.setOnClickListener(v -> {
            if (e.station != null) quran.toggleFmFavorite(e.station.id);
            else quran.toggleRadioFavorite(quran.radios().get(e.quranRadio));
            CarUi.pulse(v);
            favouriteChanged();
        });
        CarUi.pressable(t.star, px(999));
        r.addView(t.star, new LinearLayout.LayoutParams(px(50), px(64)));
        return ready(t, r, e);
    }

    /** A favourite as a card: its logo large, its name under it. A long touch moves it one place earlier. */
    private View card(final Entry e) {
        FrameLayout box = new FrameLayout(home);
        LinearLayout c = new LinearLayout(home);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        float side = wide ? 96 : 84;
        c.addView(logo(e, side, side * 0.27f), new LinearLayout.LayoutParams(px(side), px(side)));
        TextView n = kit.label(L10n.local(e.name()), wide ? 18 : 17, kit.ink(), true);
        n.setTextDirection(L10n.textDir()); // a Latin name begins beside its picture too
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setPadding(px(10), 0, px(10), 0);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.topMargin = px(10);
        c.addView(n, nl);
        box.addView(c, new FrameLayout.LayoutParams(-1, -1));
        Tile t = new Tile(e, box, 26);
        t.bars = new ImageView(home);
        t.bars.setScaleType(ImageView.ScaleType.CENTER);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(px(28), px(28), Gravity.TOP | Gravity.END);
        bl.setMargins(px(12), px(12), px(12), 0);
        box.addView(t.bars, bl);
        if (e.station != null) {
            box.setOnLongClickListener(v -> {
                quran.moveFmFavoriteEarlier(e.station.id);
                L10n.toast(home, L10n.t("قُدِّمت ") + e.station.name + L10n.t(" في ترتيب المفضلة"), Toast.LENGTH_SHORT).show();
                fill();
                return true;
            });
        }
        return ready(t, box, e);
    }

    private View ready(Tile t, View box, Entry e) {
        t.paint();
        tiles.add(t);
        box.setClickable(true);
        box.setContentDescription(e.name());
        box.setOnClickListener(v -> {
            hideKeyboard();
            e.play();
        });
        CarUi.pressable(box, px(t.radius));
        return box;
    }

    /** A star changed: the counts and, where they show, the favourites; the other tiles only change their star. */
    private void favouriteChanged() {
        paintChips();
        if (group == FAVOURITES && wanted.isEmpty()) fill();
        refresh();
    }

    /** The station's logo on white; without one, a tile in its colour with its short name; the Quran's book for null. */
    private View logo(Entry e, float side, float radius) {
        int res = e != null && e.station != null ? RadioStations.logo(home, e.station.id) : 0;
        if (res != 0) {
            ImageView iv = new ImageView(home);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = px(side * 0.05f);
            iv.setPadding(pad, pad, pad, pad);
            iv.setImageResource(res);
            iv.setBackground(PageKit.round(0xFFFFFFFF, px(radius)));
            PageKit.clip(iv, px(radius));
            return iv;
        }
        int c = e == null ? GOLD : e.colour();
        android.graphics.drawable.Drawable ground = PageKit.gradient(CarDeck.HomeColors.mix(c, 0xFFFFFFFF, 0.12f),
                CarDeck.HomeColors.mix(c, 0xFF000000, 0.35f), px(radius));
        if (e == null || e.station == null) {
            ImageView iv = kit.icon(DeckIcon.BOOK, 0xFFFFFFFF, side * 0.5f);
            iv.setBackground(ground);
            return iv;
        }
        String s = L10n.t(e.station.shortName);
        TextView t = kit.label(s, Math.min(side * 0.34f, side * 1.7f / Math.max(4, s.length())), 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setBackground(ground);
        return t;
    }

    /** A name as it is compared: without the marks and the letters' variants people do not type. */
    private static String plain(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if (c >= '\u064B' && c <= '\u0652' || c == '\u0640') continue;
            b.append(c == 'أ' || c == 'إ' || c == 'آ' ? 'ا' : c == 'ة' ? 'ه' : c == 'ى' ? 'ي' : c);
        }
        return b.toString().trim();
    }
}
