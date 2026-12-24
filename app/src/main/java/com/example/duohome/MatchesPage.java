package com.example.duohome;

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

/** The matches by dates: a strip from yesterday to a week ahead, and the chosen day's by competition, results and all. */
final class MatchesPage {
    private final CarHome tv;
    private final PageKit kit;
    private FrameLayout page;
    private ScrollView scroll;
    /** The day shown, by its start. */
    private long chosen;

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
        if (page != null) return;
        long now = NetClock.now();
        List<Matches.Match> next = tv.matches.card(now);
        chosen = Matches.dayStart(now);
        // A day without matches opens on the one the card shows.
        if (tv.matches.on(chosen).isEmpty() && !next.isEmpty()) chosen = Matches.dayStart(next.get(0).time);
        page = kit.page();
        fill(0);
        kit.show(page);
        tv.deck.setCovered(true);
    }

    void close() {
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
        scroll = null;
        tv.deck.setCovered(false);
    }

    /** A new minute, a goal, a crest: the page again, where it was. */
    void refresh() {
        if (page != null) fill(scroll == null ? 0 : scroll.getScrollY());
    }

    private void fill(int at) {
        long now = NetClock.now(), today = Matches.dayStart(now);
        page.removeAllViews();
        page.setBackground(kit.ground());
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(18), px(24), 0);
        PageKit.shadows(col);
        col.addView(kit.head(DeckIcon.SPORT, 0xFF84CC16, 0xFF3F6212, L10n.t("المباريات"), null, 0, this::close), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout days = new LinearLayout(tv.home);
        PageKit.shadows(days);
        for (int i = -1; i <= Matches.DAYS_AHEAD; i++) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, px(84), 1f);
            if (i >= 0) l.setMarginStart(px(12));
            days.addView(day(Matches.dayAfter(today, i), now), l);
        }
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
        dl.topMargin = px(14);
        col.addView(days, dl);

        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, 0, 1f);
        bl.topMargin = px(14);
        List<Matches.Match> list = tv.matches.on(chosen);
        if (list.isEmpty()) {
            scroll = null;
            TextView none = kit.label(L10n.t(tv.matches.none() ? "تظهر المباريات بعد اتصال العلبة بالإنترنت" : "لا توجد مباريات في هذا اليوم"), 22, kit.sub(), true);
            none.setGravity(Gravity.CENTER);
            col.addView(none, bl);
        } else {
            scroll = new ScrollView(tv.home);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setVerticalFadingEdgeEnabled(true);
            scroll.setFadingEdgeLength(px(40));
            scroll.addView(leagues(list, now));
            col.addView(scroll, bl);
            if (at > 0) {
                final ScrollView s = scroll;
                s.post(() -> s.scrollTo(0, at));
            }
        }
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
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

    /** Each competition's box goes under the shortest column so far. */
    private View leagues(List<Matches.Match> list, long now) {
        LinearLayout row = new LinearLayout(tv.home);
        row.setPadding(0, 0, 0, px(24));
        PageKit.shadows(row);
        int most = tv.view.getWidth() > tv.view.getHeight() * 2.1f ? 3 : 2, played = 0;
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
        LinearLayout[] cols = new LinearLayout[columns];
        for (int i = 0; i < columns; i++) {
            cols[i] = new LinearLayout(tv.home);
            cols[i].setOrientation(LinearLayout.VERTICAL);
            PageKit.shadows(cols[i]);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) l.setMarginStart(px(16));
            row.addView(cols[i], l);
        }
        for (int league = 0; league < Matches.SLUGS.length; league++) {
            List<Matches.Match> own = new ArrayList<>();
            for (Matches.Match m : list) if (m.league == league) own.add(m);
            if (own.isEmpty()) continue;
            int at = 0;
            for (int i = 1; i < columns; i++) if (high[i] < high[at]) at = i;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
            if (high[at] > 0) l.topMargin = px(14);
            cols[at].addView(league(league, own, now, across), l);
            high[at] += 74 + own.size() * 81;
        }
        return row;
    }

    private View league(int league, List<Matches.Match> own, long now, int across) {
        LinearLayout box = new LinearLayout(tv.home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(14), px(14), px(14), px(14));
        box.setBackground(PageKit.round(kit.panel(), px(26)));
        if (kit.light()) box.setElevation(px(4));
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
        boolean live = m.live(now);
        LinearLayout row = new LinearLayout(tv.home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(14), 0, px(14), 0);
        android.graphics.drawable.GradientDrawable bg = PageKit.round(live ? kit.light() ? 0xFFFEF2F2 : 0xFF3B1220 : kit.tile(), px(18));
        if (live) bg.setStroke(Math.max(1, px(2)), MatchesCard.RED);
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
