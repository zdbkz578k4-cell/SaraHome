package com.example.duohome;

import android.animation.ValueAnimator;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;

/**
 * «المباريات» in the sources' card (the approved mockup): the match being played, or the next one, with its two clubs. A
 * touch opens the rest of the day's under it and another closes them; a long touch opens the page by dates. The own
 * club's match comes first, as «ناديك» with a star; until a club is chosen, the first row under the head offers to.
 */
final class MatchesCard {
    static final int RED = 0xFFDC2626;
    private static final int CHOOSE_HIGH = 58;

    final LinearLayout view;
    private final CarHome tv;
    private final PageKit kit;
    private final boolean day;
    private final int ink, sub;
    /** The row under the matches gives them its place while they are open. */
    private final Runnable toggled;
    /** How low on the screen the card may reach: the top of the bottom bar. */
    private final IntSupplier floor;
    private final LinearLayout head;
    private final ScrollView scroll;
    private final LinearLayout list;
    private int rows;
    private boolean open;
    private String shown = "";

    MatchesCard(CarHome tv, float scale, boolean day, int ink, int sub, Runnable toggled, IntSupplier floor) {
        this.tv = tv;
        this.kit = new PageKit(tv, scale);
        this.floor = floor;
        this.day = day;
        this.ink = ink;
        this.sub = sub;
        this.toggled = toggled;
        view = new LinearLayout(tv.home);
        view.setOrientation(LinearLayout.VERTICAL);
        head = new LinearLayout(tv.home);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(px(16), px(11), px(16), px(12));
        touch(head);
        head.setContentDescription(L10n.t("المباريات"));
        CarUi.pressable(head, px(20));
        view.addView(head, new LinearLayout.LayoutParams(-1, -2));
        list = new LinearLayout(tv.home);
        list.setOrientation(LinearLayout.VERTICAL);
        touch(list);
        scroll = new ScrollView(tv.home);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(px(34));
        scroll.addView(list);
        view.addView(scroll, new LinearLayout.LayoutParams(-1, 0));
        update();
    }

    private int px(float v) {
        return kit.px(v);
    }

    private void touch(View v) {
        v.setClickable(true);
        v.setOnClickListener(x -> {
            if (rows > 0) toggle();
            else tv.matchesPage.open();
        });
        v.setOnLongClickListener(x -> {
            tv.matchesPage.open();
            return true;
        });
    }

    boolean open() {
        return open;
    }

    private void toggle() {
        open = !open;
        shown = "";
        update();
        scroll.scrollTo(0, 0);
        toggled.run();
        ValueAnimator a = ValueAnimator.ofInt(scroll.getHeight(), open ? room() : 0);
        a.setDuration(220L);
        a.addUpdateListener(x -> setHeight((Integer) x.getAnimatedValue()));
        a.start();
    }

    private void setHeight(int h) {
        ViewGroup.LayoutParams l = scroll.getLayoutParams();
        l.height = h;
        scroll.setLayoutParams(l);
    }

    /** As high as its matches, and no lower than the card may reach (with its own foot under them). */
    private int room() {
        int top = head.getHeight() + view.getTop() + ((View) view.getParent()).getTop();
        int all = px(rows * 67f + (tv.matches.mine() == null ? CHOOSE_HIGH : 0));
        return Math.max(px(67), Math.min(all, floor.getAsInt() - px(12) - top));
    }

    /** Lays the matches again when something of what is shown changed. */
    void update() {
        long now = NetClock.now();
        List<Matches.Match> all = tv.matches.card(now);
        view.setVisibility(tv.matches.none() ? View.GONE : View.VISIBLE);
        rows = Math.max(0, all.size() - 1);
        if (rows == 0 && open) {
            open = false;
            setHeight(0);
            toggled.run();
        }
        Matches.Club own = tv.matches.mine();
        StringBuilder look = new StringBuilder().append(open).append(Matches.dayStart(now)).append(own == null ? "" : own.id);
        for (Matches.Match m : all) {
            look.append('|').append(m.id).append(m.state).append(m.time).append(m.minute(now)).append(m.homeGoals).append('-').append(m.awayGoals)
                    .append(tv.matches.crest(m.home) != null).append(tv.matches.crest(m.away) != null);
        }
        if (look.toString().equals(shown)) return;
        shown = look.toString();
        head.removeAllViews();
        head.setBackground(open ? PageKit.round(day ? 0x80FFFFFF : 0x551E6A94, px(20)) : null);
        fillHead(all.isEmpty() ? null : all.get(0), now);
        list.removeAllViews();
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, px(CHOOSE_HIGH - 12));
        cl.setMargins(px(10), px(9), px(10), px(3));
        // «اختر ناديك» stands first where most of a match has room under it; else after them all, so that it hides none.
        boolean first = !open || room() >= px(CHOOSE_HIGH + 52);
        if (own == null && first) list.addView(choose(), cl);
        for (int i = 1; i < all.size(); i++) {
            if (i > 1) {
                View line = new View(tv.home);
                line.setBackgroundColor(day ? 0x140F172A : 0x14FFFFFF);
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
                ll.setMargins(px(12), 0, px(12), 0);
                list.addView(line, ll);
            }
            list.addView(row(all.get(i), now), new LinearLayout.LayoutParams(-1, px(66)));
        }
        if (own == null && !first) list.addView(choose(), cl);
        if (open && scroll.getHeight() > 0) view.post(() -> { if (open) setHeight(room()); });
    }

    private void fillHead(Matches.Match m, long now) {
        LinearLayout top = line();
        top.addView(kit.icon(DeckIcon.SPORT, ink, 26), new LinearLayout.LayoutParams(px(27), px(27)));
        boolean own = m != null && tv.matches.mine(m), live = m != null && m.live(now);
        View name, when;
        float share = px(CarDeck.SOURCES_WIDE - 24 - 32 - 27 - 14 - 8 - (rows > 0 ? 32 : 0)), size = 1.04f;
        do { // «ناديك ★» and «الخميس 11:45 م» do not meet: both in smaller letters where they need more room
            size -= 0.04f;
            TextView words = text(L10n.t(own ? "ناديك" : "المباريات"), 20 * size, ink, open);
            name = own ? kit.starred(words, 21 * size) : words;
            when = m == null ? text(L10n.t("لا مباريات قريبة"), 15 * size, sub, false) : live ? pill(m.minute(now)) : text(day(m, now) + Matches.hour(m), 16 * size, ink, true);
        } while (size > 0.7f && wide(name) + wide(when) > share);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(14));
        top.addView(name, nl);
        top.addView(when, new LinearLayout.LayoutParams(-2, live ? px(26) : -2));
        if (rows > 0) {
            ImageView arrow = kit.icon(DeckIcon.CHEVRON, sub, 22);
            arrow.setRotation(open ? 180f : 0f);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(px(22), px(22));
            al.setMarginStart(px(10));
            top.addView(arrow, al);
        }
        head.addView(top, new LinearLayout.LayoutParams(-1, px(32)));
        if (m == null) return;

        LinearLayout clubs = line();
        View middle = live ? goals(kit, m, 21) : text(L10n.t("ضد"), 14, sub, false);
        // In English the letters of a scoreboard beside the crest («HIL»), by the owner's choice: the names were cut there.
        boolean letters = L10n.isEnglish() && !m.home.code.isEmpty() && !m.away.code.isEmpty();
        String one = letters ? m.home.code : tv.matches.small(m.home), two = letters ? m.away.code : tv.matches.small(m.away);
        // They share what the crests and the score leave them, in smaller letters where they need more.
        int room = px(CarDeck.SOURCES_WIDE - 24 - 32) - 2 * px(30) - 4 * px(6) - wide(middle);
        TextView first, second;
        size = 17f;
        do {
            size -= 0.5f;
            first = text(one, size, ink, true);
            second = text(two, size, ink, true);
        } while (size > 11.5f && wide(first) + wide(second) > room);
        // The score in the middle where both leave it there; else what is left over goes to both alike.
        int half = room / 2, left = Math.max(wide(first), wide(second)) <= half ? half : wide(first) + (room - wide(first) - wide(second)) / 2;
        clubs.addView(new Crest(tv.home, tv.matches, m.home, day), new LinearLayout.LayoutParams(px(30), px(30)));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(left, -2);
        hl.setMarginStart(px(6));
        clubs.addView(first, hl);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2);
        ml.setMargins(px(6), 0, px(6), 0);
        clubs.addView(middle, ml);
        second.setGravity(Gravity.END);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(0, -2, 1f);
        al.setMarginEnd(px(6));
        clubs.addView(second, al);
        clubs.addView(new Crest(tv.home, tv.matches, m.away, day), new LinearLayout.LayoutParams(px(30), px(30)));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, px(32));
        l.topMargin = px(8);
        head.addView(clubs, l);
    }

    private static int wide(View v) {
        v.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        return v.getMeasuredWidth();
    }

    /** The day of a match that is not today's: its name, or its date when it is a week away or more. */
    private static String day(Matches.Match m, long now) {
        long d = Matches.dayStart(m.time), today = Matches.dayStart(now);
        if (d == today) return "";
        if (d >= Matches.dayAfter(today, 7)) return L10n.local(new SimpleDateFormat("d MMM", L10n.locale()).format(new Date(d))) + " · ";
        // English says the day in three letters: «Matches» stands whole beside it.
        return (L10n.isEnglish() ? new SimpleDateFormat("EEE", Locale.US).format(new Date(d)) : Matches.dayName(d, now)) + " ";
    }

    private View choose() {
        LinearLayout b = kit.starred(text(L10n.t("اختر ناديك"), 17, ink, true), 22);
        b.setGravity(Gravity.CENTER);
        b.setBackground(PageKit.round(day ? 0x80FFFFFF : 0x1CFFFFFF, px(99)));
        b.setContentDescription(L10n.t("اختر ناديك"));
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            tv.matchesPage.chooseClub();
        });
        return b;
    }

    private View row(Matches.Match m, long now) {
        LinearLayout row = line();
        row.setPadding(px(14), 0, px(14), 0);
        LinearLayout names = new LinearLayout(tv.home);
        names.setOrientation(LinearLayout.VERTICAL);
        club(names, m.home, 0);
        club(names, m.away, 5);
        row.addView(names, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout end = new LinearLayout(tv.home);
        end.setOrientation(LinearLayout.VERTICAL);
        if (m.live(now)) {
            LinearLayout goals = new LinearLayout(tv.home);
            goals.setOrientation(LinearLayout.VERTICAL);
            for (String g : new String[]{m.homeGoals, m.awayGoals}) {
                TextView t = text(g, 18, ink, true);
                t.setGravity(Gravity.CENTER);
                goals.addView(t, new LinearLayout.LayoutParams(px(26), px(29)));
            }
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
            gl.setMarginEnd(px(8));
            row.addView(goals, gl);
            LinearLayout live = line();
            View dot = new View(tv.home);
            dot.setBackground(PageKit.round(0xFFEF4444, px(9)));
            live.addView(dot, new LinearLayout.LayoutParams(px(7), px(7)));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.setMarginStart(px(6));
            live.addView(text(m.minute(now), 15, day ? RED : 0xFFFCA5A5, true), tl);
            row.addView(live, new LinearLayout.LayoutParams(px(66), -2));
            return row;
        }
        TextView hour = text(day(m, now) + Matches.hour(m), 17, ink, true), league = text(L10n.t(Matches.SHORT[m.league]), 14, sub, false);
        hour.setGravity(Gravity.END);
        league.setGravity(Gravity.END);
        end.addView(hour, new LinearLayout.LayoutParams(-1, -2));
        end.addView(league, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-2, -2);
        el.setMarginStart(px(8));
        row.addView(end, el);
        return row;
    }

    private void club(LinearLayout names, Matches.Club c, int top) {
        LinearLayout one = line();
        one.addView(new Crest(tv.home, tv.matches, c, day), new LinearLayout.LayoutParams(px(26), px(26)));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
        l.setMarginStart(px(9));
        TextView name = text(tv.matches.name(c), 16.5f, ink, true);
        one.addView(tv.matches.mine(c) ? kit.starred(name, 18) : name, l);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, px(27));
        ol.topMargin = px(top);
        names.addView(one, ol);
    }

    /** The score, the home side's goals first. */
    static View goals(PageKit kit, Matches.Match m, float size) {
        LinearLayout l = new LinearLayout(kit.tv.home);
        l.setGravity(Gravity.CENTER);
        for (String s : new String[]{m.homeGoals, "–", m.awayGoals}) {
            TextView t = kit.label(s, size, kit.ink(), true);
            t.setIncludeFontPadding(false);
            if (s.equals("–")) {
                t.setAlpha(0.55f);
                t.setPadding(kit.px(7), 0, kit.px(7), 0);
            }
            l.addView(t);
        }
        return l;
    }

    private View pill(String words) {
        LinearLayout p = line();
        p.setPadding(px(10), 0, px(11), 0);
        p.setBackground(PageKit.round(RED, px(99)));
        View dot = new View(tv.home);
        dot.setBackground(PageKit.round(0xFFFFFFFF, px(9)));
        p.addView(dot, new LinearLayout.LayoutParams(px(6), px(6)));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.setMarginStart(px(6));
        p.addView(text(words, 14, 0xFFFFFFFF, true), l);
        return p;
    }

    private LinearLayout line() {
        LinearLayout l = new LinearLayout(tv.home);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private TextView text(String words, float size, int color, boolean bold) {
        TextView t = kit.label(words, size, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        return t;
    }
}
