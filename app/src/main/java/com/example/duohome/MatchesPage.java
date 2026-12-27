package com.example.duohome;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * The matches by dates: a strip from yesterday to a week ahead, and the chosen day's by competition, results and all.
 *
 * 5.9.0-car (the approved mockup «ناديك أولًا»): beside them the tables of the six competitions, and the choice of the own
 * club, which is made once.
 */
final class MatchesPage {
    private static final int DATES = 0, TABLE = 1, CLUB = 2;
    private static final int GREEN = 0x3D16A34A, GREEN_EDGE = 0xFF4ADE80;

    private final CarHome tv;
    private final PageKit kit;
    private FrameLayout page;
    private ScrollView scroll;
    private int tab;
    /** The day shown, by its start; the competition whose table or clubs are shown. */
    private long chosen;
    private int league;

    MatchesPage(CarHome tv) {
        this.tv = tv;
        this.kit = new PageKit(tv);
    }

    private int px(float v) {
        return kit.px(v);
    }

    boolean showing() {
        return page != null;
    }

    void open() {
        open(DATES);
    }

    /** «اختر ناديك»: the page at the clubs. */
    void chooseClub() {
        open(CLUB);
    }

    private void open(int first) {
        if (page != null) return;
        long now = NetClock.now();
        List<Matches.Match> next = tv.matches.card(now);
        chosen = Matches.dayStart(now);
        // A day without matches opens on the one the card shows, when it is one of the strip's.
        if (tv.matches.on(chosen).isEmpty() && !next.isEmpty() && next.get(0).time < Matches.dayAfter(chosen, Matches.DAYS_AHEAD + 1)) {
            chosen = Matches.dayStart(next.get(0).time);
        }
        tab = first;
        league = ownLeague();
        page = kit.page();
        fill(0);
        kit.show(page);
        tv.deck.setCovered(true);
    }

    private int ownLeague() {
        Matches.Club own = tv.matches.mine();
        return own == null ? 0 : Math.max(0, tv.tables.leagueOf(own.id));
    }

    void close() {
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
        scroll = null;
        tv.deck.setCovered(false);
    }

    /** A new minute, a goal, a crest, a table: the page again, where it was. */
    void refresh() {
        if (page != null) fill(scroll == null ? 0 : scroll.getScrollY());
    }

    private void fill(int at) {
        long now = NetClock.now();
        page.removeAllViews();
        page.setBackground(kit.ground());
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(18), px(24), 0);
        PageKit.shadows(col);
        LinearLayout head = kit.head(DeckIcon.SPORT, 0xFF84CC16, 0xFF3F6212, L10n.t("المباريات"), null, 0, this::close);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, px(54));
        tl.setMarginEnd(px(16));
        head.addView(tabs(), head.getChildCount() - 1, tl);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = px(14);
        col.addView(tab == DATES ? days(now) : leagues(), sl);

        View body = tab == DATES ? dates(now) : tab == TABLE ? table() : clubs();
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, 0, 1f);
        bl.topMargin = px(14);
        scroll = null;
        if (body instanceof TextView) {
            col.addView(body, bl);
        } else {
            scroll = new ScrollView(tv.home);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setVerticalFadingEdgeEnabled(true);
            scroll.setFadingEdgeLength(px(40));
            // Wider than its boxes by the room their shadows need: a scroll cuts what falls outside it.
            scroll.setPadding(px(12), 0, px(12), 0);
            scroll.setClipToPadding(false);
            bl.leftMargin = bl.rightMargin = -px(12);
            scroll.addView(body);
            col.addView(scroll, bl);
            if (at > 0) {
                final ScrollView s = scroll;
                s.post(() -> s.scrollTo(0, at));
            }
        }
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    /** What stands in the page's place while there is nothing to lay out. */
    private TextView nothing(String words) {
        TextView none = kit.label(L10n.t(words), 22, kit.sub(), true);
        none.setGravity(Gravity.CENTER);
        return none;
    }

    // ================================================================ the strips

    private View tabs() {
        LinearLayout strip = new LinearLayout(tv.home);
        strip.setPadding(px(5), px(5), px(5), px(5));
        strip.setBackground(PageKit.round(kit.panel(), px(99)));
        if (kit.light()) strip.setElevation(px(3));
        boolean own = tv.matches.mine() != null;
        int[] icons = {DeckIcon.SPORT, DeckIcon.SURAHS, own ? DeckIcon.STAR : DeckIcon.STAR_OFF};
        String[] names = {"المباريات", "الترتيب", own ? "ناديك" : "اختر ناديك"};
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            boolean on = tab == i;
            LinearLayout b = new LinearLayout(tv.home);
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setPadding(px(18), 0, px(20), 0);
            if (on) b.setBackground(PageKit.gradient(0xFF84CC16, 0xFF3F6212, px(99)));
            int color = on ? 0xFFFFFFFF : kit.ink();
            b.addView(kit.icon(icons[i], own && i == CLUB ? on ? 0xFFFDE047 : kit.light() ? 0xFFEAB308 : 0xFFFACC15 : color, 24), new LinearLayout.LayoutParams(px(24), px(24)));
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
            nl.setMarginStart(px(9));
            b.addView(one(L10n.t(names[i]), 18, color, true), nl);
            b.setContentDescription(L10n.t(names[i]));
            b.setClickable(true);
            CarUi.pressable(b, px(99));
            b.setOnClickListener(v -> {
                if (tab == which) return;
                tab = which;
                fill(0);
            });
            strip.addView(b, new LinearLayout.LayoutParams(-2, -1));
        }
        return strip;
    }

    private View days(long now) {
        LinearLayout days = new LinearLayout(tv.home);
        PageKit.shadows(days);
        long today = Matches.dayStart(now);
        for (int i = -1; i <= Matches.DAYS_AHEAD; i++) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(84), 1f);
            if (i >= 0) l.setMarginStart(px(12));
            days.addView(day(Matches.dayAfter(today, i), now), l);
        }
        return days;
    }

    private View day(long start, long now) {
        boolean on = start == chosen;
        int n = tv.matches.on(start).size();
        LinearLayout c = new LinearLayout(tv.home);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setBackground(on ? PageKit.gradient(0xFF84CC16, 0xFF3F6212, px(22)) : PageKit.round(kit.panel(), px(22)));
        if (kit.light()) c.setElevation(px(3));
        String name = Matches.dayName(start, now);
        c.addView(middle(name, 20, on ? 0xFFFFFFFF : kit.ink(), true));
        c.addView(middle(L10n.local(new SimpleDateFormat("d MMMM", L10n.locale()).format(new Date(start))), 15, on ? 0xD9FFFFFF : kit.sub(), false));
        c.addView(middle(Matches.count(n), 14, on ? 0xFFFFFFFF : n == 0 ? kit.sub() : kit.light() ? 0xFF4D7C0F : 0xFFBEF264, true));
        c.setClickable(true);
        c.setContentDescription(name);
        CarUi.pressable(c, px(22));
        c.setOnClickListener(v -> {
            chosen = start;
            fill(0);
        });
        return c;
    }

    /** The six competitions, each in its colour when it is the one shown. */
    private View leagues() {
        LinearLayout strip = new LinearLayout(tv.home);
        PageKit.shadows(strip);
        for (int i = 0; i < Matches.LEAGUES.length; i++) {
            final int which = i;
            boolean on = league == i;
            TextView c = middle(L10n.t(Matches.LEAGUES[i]), 19, on ? 0xFFFFFFFF : kit.ink(), true);
            c.setBackground(PageKit.round(on ? Matches.COLOURS[i] : kit.panel(), px(20)));
            if (kit.light()) c.setElevation(px(3));
            c.setPadding(px(6), 0, px(6), 0);
            c.setClickable(true);
            CarUi.pressable(c, px(20));
            c.setOnClickListener(v -> {
                league = which;
                fill(0);
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(58), 1f);
            if (i > 0) l.setMarginStart(px(12));
            strip.addView(c, l);
        }
        return strip;
    }

    // ================================================================ the chosen day

    private View dates(long now) {
        List<Matches.Match> list = tv.matches.on(chosen);
        if (list.isEmpty()) return nothing(tv.matches.none() ? "تظهر المباريات بعد اتصال العلبة بالإنترنت" : "لا توجد مباريات في هذا اليوم");
        return competitions(list, now);
    }

    /** Each competition's box goes under the shortest column so far. */
    private View competitions(List<Matches.Match> list, long now) {
        LinearLayout row = new LinearLayout(tv.home);
        row.setPadding(0, 0, 0, px(24));
        PageKit.shadows(row);
        int most = wide() ? 3 : 2, played = 0;
        for (int league = 0; league < Matches.SLUGS.length; league++) {
            for (Matches.Match m : list) {
                if (m.league != league) continue;
                played++;
                break;
            }
        }
        // Fewer competitions than columns share the width; one alone lays its matches side by side.
        int columns = Math.min(most, played), across = played == 1 ? most : 1;
        int[] high = new int[columns];
        LinearLayout[] cols = columns(row, columns);
        for (int league = 0; league < Matches.SLUGS.length; league++) {
            List<Matches.Match> own = new ArrayList<>();
            for (Matches.Match m : list) if (m.league == league) own.add(m);
            if (own.isEmpty()) continue;
            int at = 0;
            for (int i = 1; i < columns; i++) if (high[i] < high[at]) at = i;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
            if (high[at] > 0) l.topMargin = px(14);
            cols[at].addView(competition(league, own, now, across), l);
            high[at] += 74 + own.size() * 81;
        }
        return row;
    }

    private boolean wide() {
        return tv.view.getWidth() > tv.view.getHeight() * 2.1f;
    }

    private LinearLayout[] columns(LinearLayout row, int n) {
        LinearLayout[] cols = new LinearLayout[n];
        for (int i = 0; i < n; i++) {
            cols[i] = new LinearLayout(tv.home);
            cols[i].setOrientation(LinearLayout.VERTICAL);
            PageKit.shadows(cols[i]);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) l.setMarginStart(px(16));
            row.addView(cols[i], l);
        }
        return cols;
    }

    private LinearLayout box() {
        LinearLayout box = new LinearLayout(tv.home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(14), px(14), px(14), px(14));
        box.setBackground(PageKit.round(kit.panel(), px(26)));
        if (kit.light()) box.setElevation(px(4));
        return box;
    }

    private View competition(int league, List<Matches.Match> own, long now, int across) {
        LinearLayout box = box();
        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(px(4), 0, px(4), 0);
        View badge = kit.icon(DeckIcon.SPORT, 0xFFFFFFFF, 21);
        badge.setBackground(PageKit.round(Matches.COLOURS[league], px(11)));
        head.addView(badge, new LinearLayout.LayoutParams(px(34), px(34)));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(11));
        head.addView(one(L10n.t(Matches.LEAGUES[league]), 21, kit.ink(), true), nl);
        head.addView(one(Matches.count(own.size()), 15, kit.sub(), false));
        box.addView(head, new LinearLayout.LayoutParams(-1, px(36)));
        for (int i = 0; i < own.size(); i += across) {
            LinearLayout row = new LinearLayout(tv.home);
            for (int k = i; k < i + across; k++) {
                LinearLayout.LayoutParams one = new LinearLayout.LayoutParams(0, -1, 1f);
                if (k > i) one.setMarginStart(px(9));
                row.addView(k < own.size() ? match(own.get(k), now) : new View(tv.home), one);
            }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, px(72));
            l.topMargin = px(9);
            box.addView(row, l);
        }
        return box;
    }

    private View match(Matches.Match m, long now) {
        boolean live = m.live(now), mine = tv.matches.mine(m);
        LinearLayout row = new LinearLayout(tv.home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(14), 0, px(14), 0);
        GradientDrawable bg = PageKit.round(mine ? GREEN : live ? kit.light() ? 0xFFFEF2F2 : 0xFF3B1220 : kit.tile(), px(18));
        if (live || mine) bg.setStroke(Math.max(1, px(2)), live ? MatchesCard.RED : GREEN_EDGE);
        row.setBackground(bg);
        row.addView(new Crest(tv.home, tv.matches, m.home, kit.light()), new LinearLayout.LayoutParams(px(44), px(44)));
        row.addView(club(m.home, Gravity.START), side(px(11), 0));

        LinearLayout middle = new LinearLayout(tv.home);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.setGravity(Gravity.CENTER);
        if (live || m.state == Matches.DONE) {
            middle.addView(MatchesCard.goals(kit, m, 24), new LinearLayout.LayoutParams(-1, -2));
            middle.addView(live ? middle(m.minute(now), 14.5f, kit.light() ? MatchesCard.RED : 0xFFFCA5A5, true) : middle(L10n.t("انتهت"), 14, kit.sub(), false));
        } else if (m.state == Matches.POSTPONED || m.state == Matches.CANCELLED) {
            middle.addView(middle(L10n.t(m.state == Matches.POSTPONED ? "تأجلت" : "ألغيت"), 16, kit.sub(), true));
        } else if (m.state == Matches.LIVE) {
            middle.addView(MatchesCard.goals(kit, m, 24), new LinearLayout.LayoutParams(-1, -2)); // its end was not heard
        } else {
            middle.addView(middle(Matches.hour(m), 19, kit.ink(), true));
        }
        row.addView(middle, new LinearLayout.LayoutParams(px(92), -2));

        row.addView(club(m.away, Gravity.END), side(0, px(11)));
        row.addView(new Crest(tv.home, tv.matches, m.away, kit.light()), new LinearLayout.LayoutParams(px(44), px(44)));
        return row;
    }

    private LinearLayout.LayoutParams side(int start, int end) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
        l.setMarginStart(start);
        l.setMarginEnd(end);
        return l;
    }

    private TextView club(Matches.Club c, int gravity) {
        TextView t = kit.label(tv.matches.name(c), 18.5f, kit.ink(), true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setGravity(gravity);
        return t;
    }

    // ================================================================ the table

    /** The rows' three numbers, and how wide each stands. */
    private static final String[] NUMBERS = {"لعب", "الفارق", "نقاط"};
    private static final int[] NUMBER_WIDE = {62, 82, 68};

    private TextView notYet() {
        return nothing(tv.tables.failed(league) ? "لم يصل الجدول. تأكد من الإنترنت" : "يصل الجدول الآن");
    }

    /** The whole table without scrolling where it fits: side by side in two columns, a region in each when it has two. */
    private View table() {
        List<LeagueTables.Group> groups = tv.tables.of(league);
        if (groups == null) return notYet();
        List<LeagueTables.Group> parts = new ArrayList<>();
        boolean regions = groups.size() > 1;
        if (regions) {
            parts.addAll(groups);
        } else {
            List<LeagueTables.Row> all = groups.get(0).rows;
            int n = wide() && all.size() > 24 ? 3 : 2, each = (all.size() + n - 1) / n;
            for (int i = 0; i < all.size(); i += each) parts.add(new LeagueTables.Group("", all.subList(i, Math.min(all.size(), i + each))));
        }
        LinearLayout row = new LinearLayout(tv.home);
        row.setPadding(0, 0, 0, px(20));
        PageKit.shadows(row);
        LinearLayout[] cols = columns(row, parts.size());
        // The room under the page's head and strip, in the pages' units.
        float room = tv.view.getHeight() * 100f / px(100) - 240;
        float high = Math.max(46, Math.min(62, room / parts.get(0).rows.size()));
        for (int i = 0; i < cols.length; i++) cols[i].addView(part(parts.get(i), regions, high), new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private View part(LeagueTables.Group g, boolean region, float high) {
        LinearLayout box = box();
        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(px(10), 0, px(10), 0);
        head.addView(one(region ? L10n.t(g.name.startsWith("West") ? "منطقة الغرب" : "منطقة الشرق") : "", 18, kit.ink(), true), new LinearLayout.LayoutParams(0, -2, 1f));
        for (int i = 0; i < NUMBERS.length; i++) head.addView(middle(L10n.t(NUMBERS[i]), 16, kit.sub(), false), new LinearLayout.LayoutParams(px(NUMBER_WIDE[i]), -2));
        box.addView(head, new LinearLayout.LayoutParams(-1, px(28)));
        for (LeagueTables.Row r : g.rows) box.addView(row(r), new LinearLayout.LayoutParams(-1, px(high)));
        return box;
    }

    private View row(LeagueTables.Row r) {
        boolean mine = tv.matches.mine(r.club);
        LinearLayout row = new LinearLayout(tv.home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(10), 0, px(10), 0);
        if (mine) {
            GradientDrawable bg = PageKit.round(GREEN, px(16));
            bg.setStroke(Math.max(1, px(2)), GREEN_EDGE);
            row.setBackground(bg);
        }
        row.addView(middle(String.valueOf(r.rank), 20, kit.sub(), true), new LinearLayout.LayoutParams(px(34), -2));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(px(40), px(40));
        cl.setMarginStart(px(8));
        row.addView(new Crest(tv.home, tv.matches, r.club, kit.light()), cl);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(12));
        TextView name = one(tv.matches.name(r.club), 21, kit.ink(), true);
        row.addView(mine ? kit.starred(name, 20) : name, nl);
        String[] numbers = {String.valueOf(r.played), r.ahead, String.valueOf(r.points)};
        for (int i = 0; i < numbers.length; i++) {
            TextView t = middle(numbers[i], i == 2 ? 22 : 19, i == 2 ? kit.ink() : kit.sub(), i == 2);
            t.setTextDirection(View.TEXT_DIRECTION_LTR);
            row.addView(t, new LinearLayout.LayoutParams(px(NUMBER_WIDE[i]), -2));
        }
        return row;
    }

    // ================================================================ the own club

    private View clubs() {
        List<LeagueTables.Group> groups = tv.tables.of(league);
        if (groups == null) return notYet();
        List<Matches.Club> all = new ArrayList<>();
        for (LeagueTables.Group g : groups) for (LeagueTables.Row r : g.rows) all.add(r.club);
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        PageKit.shadows(col);
        TextView hint = middle(L10n.t(tv.matches.mine() == null ? "المس ناديك مرة واحدة: مباراته في أول البطاقة، وتنبيه بكل هدف فيها" : "المس ناديك مرة أخرى لإلغاء الاختيار"), 17, kit.sub(), false);
        col.addView(hint, new LinearLayout.LayoutParams(-1, px(30)));
        // Two rows on a wide screen, three on a narrow one, as long as the tiles stay wide enough.
        int across = Math.min(wide() ? 10 : 7, (all.size() + (wide() ? 1 : 2)) / (wide() ? 2 : 3));
        for (int i = 0; i < all.size(); i += across) {
            LinearLayout row = new LinearLayout(tv.home);
            PageKit.shadows(row);
            for (int k = i; k < i + across; k++) {
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
                if (k > i) l.setMarginStart(px(12));
                row.addView(k < all.size() ? tile(all.get(k)) : new View(tv.home), l);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(wide() ? 200 : 146));
            rl.topMargin = px(12);
            col.addView(row, rl);
        }
        col.setPadding(0, 0, 0, px(20));
        return col;
    }

    private View tile(Matches.Club c) {
        boolean mine = tv.matches.mine(c);
        LinearLayout t = new LinearLayout(tv.home);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(8), 0, px(8), 0);
        GradientDrawable bg = PageKit.round(mine ? GREEN : kit.panel(), px(24));
        if (mine) bg.setStroke(px(3), GREEN_EDGE);
        t.setBackground(bg);
        if (kit.light() && !mine) t.setElevation(px(3));
        float crest = wide() ? 96 : 72;
        t.addView(new Crest(tv.home, tv.matches, c, kit.light()), new LinearLayout.LayoutParams(px(crest), px(crest)));
        TextView name = one(tv.matches.small(c), wide() ? 22 : 18, kit.ink(), true);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.topMargin = px(wide() ? 14 : 9);
        t.addView(mine ? kit.starred(name, 20) : name, nl);
        t.setContentDescription(tv.matches.name(c));
        t.setClickable(true);
        CarUi.pressable(t, px(24));
        t.setOnClickListener(v -> tv.matches.choose(mine ? null : c));
        return t;
    }

    // ================================================================ pieces

    private TextView one(String words, float size, int color, boolean bold) {
        TextView t = kit.label(words, size, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView middle(String words, float size, int color, boolean bold) {
        TextView t = one(words, size, color, bold);
        t.setGravity(Gravity.CENTER);
        return t;
    }
}
