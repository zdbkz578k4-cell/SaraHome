package com.example.duohome;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 4.14.0-tv «التصميم أ — وضوح هادئ» (docs/mockups-4.12.1/17-redesign-A.png), chosen in Settings beside design B.
 * <p>
 * Everything design B brought is kept and reused from {@link StageB}, which still runs underneath and owns the data:
 * the Material icons, the wallpaper's light/dark measure ({@link WallTone}), the play button and its four-colour ring,
 * the progress wave and the «يعمل الآن» bars, the surah's ayah clock, the match reminders and their banner, the
 * prayer/weather sheet ({@link PrayerWeatherB}), the match page, and the library's tabs. Only the arrangement differs:
 * <ul>
 *   <li>top bar: the brand, the words, the clock with the date under it;</li>
 *   <li>start side (right in Arabic): «المباريات», a card of up to three matches, each a row with both crests, the
 *   time or score, the league and the channel, and the clubs' colours on its two edges;</li>
 *   <li>end side: «الصلاة والطقس» (the next prayer large, the five as a strip, the weather as chips) and under it the
 *   radio bar (previous, play, next, the title and the ayah, the wave, «السور والقرّاء»);</li>
 *   <li>the same glass dock.</li>
 * </ul>
 * The cards are dark glass on every wallpaper (their white words stay readable); the top bar's words follow the
 * wallpaper (dark on a light one), as in B.
 */
final class StageA {
    static final String PREF = "tv_face";

    private static final int GOLD = 0xFFE8C47A;
    private static final int GOLD_DARK = 0xFF8A5B14;
    private static final int TEXT = 0xFFF3F5FA;
    private static final int SOFT = 0xB3E3E8F2;
    /** 4.17.0-tv: the cards' corner, and the parts inside them (concentric: 24 less the 16 between). */
    private static final float CARD_R = 24f;
    private static final float INNER = 8f;
    private static final int MAX_ROWS = 3;

    static boolean chosen(android.content.SharedPreferences prefs) {
        return "a".equals(prefs.getString(PREF, "b"));
    }

    private final StageB b;
    private final TvHome tv;
    private final HomeActivity home;

    private final LinearLayout root;
    private TextView date;

    // matches card
    private final TextView allPill;
    private final LinearLayout rowsBox;
    private final TextView empty;
    private final List<FrameLayout> rows = new ArrayList<>();
    private final List<Matches.Match> rowMatches = new ArrayList<>();

    // prayer and weather card
    private final FrameLayout prayerCard;
    private final TextView prayerCity;
    private final TextView nextName;
    private final TextView nextLeft;
    private final LinearLayout strip;
    private final LinearLayout weatherRow;

    // radio bar
    private final LinearLayout bar;
    private final LinearLayout matchCard;

    StageA(StageB b, TvHome tv) {
        this.b = b;
        this.tv = tv;
        this.home = tv.home;

        root = new LinearLayout(home);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // ---- the matches card (first child: the start side, right in Arabic)
        LinearLayout mCard = card();
        matchCard = mCard;
        LinearLayout mHead = new LinearLayout(home);
        mHead.setGravity(Gravity.CENTER_VERTICAL);
        mHead.addView(Ds.text(tv, Lang.t("المباريات"), Ds.Type.HEADLINE, TEXT), new LinearLayout.LayoutParams(0, -2, 1f));
        allPill = pill(Lang.t("كل المباريات"));
        allPill.setOnClickListener(v -> b.openAllMatches());
        mHead.addView(allPill, new LinearLayout.LayoutParams(-2, u(Ds.TARGET)));
        mCard.addView(mHead, new LinearLayout.LayoutParams(-1, u(Ds.TARGET)));
        rowsBox = new LinearLayout(home);
        rowsBox.setOrientation(LinearLayout.VERTICAL);
        rowsBox.setClipChildren(false);
        rowsBox.setClipToPadding(false);
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        rbLp.topMargin = u(8);
        mCard.addView(rowsBox, rbLp);
        empty = Ds.text(tv, Lang.t("لا مباريات قريبة لأنديتك ودورياتك — اخترها من الإعدادات"), Ds.Type.BODY, SOFT);
        empty.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        mCard.addView(empty, eLp);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(0, -1, 0.53f);
        root.addView(mCard, mLp);

        // ---- the end column: the prayer/weather card and the radio bar
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, -1, 0.47f);
        colLp.setMarginStart(u(Ds.S2));
        root.addView(col, colLp);

        prayerCard = new FrameLayout(home);
        prayerCard.setId(View.generateViewId());
        prayerCard.setFocusable(true);
        prayerCard.setClickable(true);
        prayerCard.setClipChildren(false);
        prayerCard.setBackground(cardGlass(false));
        prayerCard.setOnFocusChangeListener((v, f) -> {
            boolean show = f && !v.isInTouchMode();
            Soft.background(v, cardGlass(show), show); // 4.15.0-tv: the white rim fades in
            b.grow(v, show ? 1.02f : 1f);
        });
        prayerCard.setOnClickListener(v -> tv.openPrayerNewsModal());
        LinearLayout p = new LinearLayout(home);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(u(Ds.S2), u(Ds.S2), u(Ds.S2), u(Ds.S2));
        LinearLayout pHead = new LinearLayout(home);
        pHead.setGravity(Gravity.CENTER_VERTICAL);
        pHead.addView(Ds.text(tv, Lang.t("الصلاة والطقس"), Ds.Type.HEADLINE, TEXT), new LinearLayout.LayoutParams(0, -2, 1f));
        prayerCity = Ds.text(tv, "", Ds.Type.CAPTION, SOFT);
        prayerCity.setSingleLine(true);
        pHead.addView(prayerCity, new LinearLayout.LayoutParams(-2, -2));
        p.addView(pHead, new LinearLayout.LayoutParams(-1, -2));
        // 4.17.0-tv: no «الصلاة القادمة» line: the countdown beside the name says it, and with the text 12% larger
        // (Fonts.grow) the card's contents were about 13 units taller than the card (rule 1 and the old 4.14.1 cut).
        LinearLayout nextRow = new LinearLayout(home);
        nextRow.setGravity(Gravity.BOTTOM);
        nextName = Ds.text(tv, "", Ds.Type.HEADLINE, TEXT);
        nextName.setSingleLine(true);
        nextName.setIncludeFontPadding(false);
        nextRow.addView(nextName, new LinearLayout.LayoutParams(0, -2, 1f));
        // the key figure: the one accent (rule 3)
        nextLeft = Ds.text(tv, "", Ds.Type.BODY, GOLD);
        nextLeft.setSingleLine(true);
        nextRow.addView(nextLeft, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams nrLp = new LinearLayout.LayoutParams(-1, -2);
        nrLp.topMargin = 0;
        p.addView(nextRow, nrLp);
        strip = new LinearLayout(home);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        // 4.14.2-tv: the strip, the weather row and their gaps a little shorter: the card's contents were about 18
        // units taller than the card, and the weather row was cut in half (the emulator's shot of 4.14.1).
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, u(Ds.TARGET));
        sLp.topMargin = u(Ds.S1);
        p.addView(strip, sLp);
        weatherRow = new LinearLayout(home);
        weatherRow.setOrientation(LinearLayout.HORIZONTAL);
        weatherRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(-1, u(Ds.S4));
        wLp.topMargin = u(Ds.S1);
        p.addView(weatherRow, wLp);
        prayerCard.addView(p, new FrameLayout.LayoutParams(-1, -1));
        col.addView(prayerCard, new LinearLayout.LayoutParams(-1, 0, 1f));

        bar = new LinearLayout(home);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        bar.setPadding(u(Ds.S2), 0, u(Ds.S2), 0);
        bar.setBackground(cardGlass(false));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(-1, u(72));
        barLp.topMargin = u(8);
        col.addView(bar, barLp);
    }

    // ---------------------------------------------------------------- placing

    /** The top bar (brand, words, clock and date), the two cards in TvHome's hero row; B's parts moved into them. */
    void layout(LinearLayout topBar, LinearLayout heroRow) {
        topBar.removeAllViews();
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        TvHome.detach(tv.luxuryUpdateStar);
        if (tv.luxuryUpdateStar != null) {
            LinearLayout.LayoutParams starLp = new LinearLayout.LayoutParams(-2, -2);
            starLp.setMarginEnd(u(8));
            topBar.addView(tv.luxuryUpdateStar, starLp);
        }
        TvHome.detach(b.brand);
        Ds.style(tv, b.brand, Ds.Type.HEADLINE);
        topBar.addView(b.brand, new LinearLayout.LayoutParams(-2, -2));
        topBar.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.setClipChildren(false);
        topBar.addView(b.navBar(Ds.S2, 4, 4), new LinearLayout.LayoutParams(-2, -2));
        topBar.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout when = new LinearLayout(home);
        when.setOrientation(LinearLayout.VERTICAL);
        when.setGravity(Gravity.END);
        TvHome.detach(b.clock);
        b.clock.setIncludeFontPadding(false);
        Ds.style(tv, b.clock, Ds.Type.HEADLINE);
        when.addView(b.clock, new LinearLayout.LayoutParams(-2, -2));
        if (date == null) {
            date = Ds.text(tv, "", Ds.Type.CAPTION, SOFT);
            date.setSingleLine(true);
            date.setIncludeFontPadding(false);
        }
        TvHome.detach(date);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-2, -2);
        when.addView(date, dLp);
        // 4.15.0-tv: the free memory beside the clock (OK cleans)
        TvHome.detach(b.memBadge);
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(-2, -2);
        mbLp.setMarginEnd(u(Ds.S2));
        topBar.addView(b.memBadge, mbLp);
        topBar.addView(when, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams tbLp = (LinearLayout.LayoutParams) topBar.getLayoutParams();
        if (tbLp != null) {
            // 4.14.1-tv: tall enough for the clock and the date under it (the owner's photo: the date was cut in half).
            // 4.17.0-tv: 64: the clock (24) and the date (14), 12% larger on screen, need about 64.
            tbLp.height = u(64);
            topBar.setLayoutParams(tbLp);
        }

        // the radio bar: B's own controls, moved here
        bar.removeAllViews();
        for (View v : new View[]{b.nextBtn, b.playBtn, b.prevBtn, b.playerTitle, b.playerSub, b.wave, b.libraryBtn, b.eq}) {
            TvHome.detach(v);
        }
        bar.addView(b.nextBtn, new LinearLayout.LayoutParams(u(Ds.TARGET), u(Ds.TARGET)));
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(u(64), u(Ds.TARGET));
        ppLp.setMargins(u(Ds.S1), 0, u(Ds.S1), 0);
        bar.addView(b.playBtn, ppLp);
        bar.addView(b.prevBtn, new LinearLayout.LayoutParams(u(Ds.TARGET), u(Ds.TARGET)));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        LinearLayout titleRow = new LinearLayout(home);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        Ds.style(tv, b.playerTitle, Ds.Type.BODY);
        b.playerTitle.setTypeface(home.font(Ds.BOLD));
        titleRow.addView(b.playerTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams eqLp = new LinearLayout.LayoutParams(u(16), u(12));
        eqLp.setMarginStart(u(Ds.S1));
        titleRow.addView(b.eq, eqLp);
        words.addView(titleRow, new LinearLayout.LayoutParams(-1, -2));
        Ds.style(tv, b.playerSub, Ds.Type.CAPTION);
        words.addView(b.playerSub, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams wvLp = new LinearLayout.LayoutParams(-1, u(16));
        wvLp.topMargin = u(4);
        words.addView(b.wave, wvLp);
        LinearLayout.LayoutParams wdLp = new LinearLayout.LayoutParams(0, -2, 1f);
        wdLp.setMarginStart(u(Ds.S1));
        wdLp.setMarginEnd(u(Ds.S1));
        bar.addView(words, wdLp);
        // 4.17.0-tv: the shelf as an icon alone (48, the remote's target): with the larger buttons a word here left
        // the station's name about 44 units; this way it has about 126.
        b.libraryBtn.setPadding(u(12), 0, u(12), 0);
        bar.addView(b.libraryBtn, new LinearLayout.LayoutParams(u(Ds.TARGET), u(Ds.TARGET)));

        heroRow.removeAllViews();
        heroRow.setGravity(Gravity.TOP);
        TvHome.detach(root);
        heroRow.addView(root, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams hLp = (LinearLayout.LayoutParams) heroRow.getLayoutParams();
        if (hLp != null) {
            hLp.height = u(296); // 64 + 8 + 296: the same place as before for the dock
            hLp.topMargin = u(Ds.S1);
            heroRow.setLayoutParams(hLp);
        }
        fillMatches();
        info();
        player();
    }

    // ---------------------------------------------------------------- the remote

    boolean owns(View v) {
        if (v == null) return false;
        if (b.navPills.contains(v) || rows.contains(v) || v == b.memBadge) return true;
        return v == allPill || v == prayerCard || v == b.nextBtn || v == b.playBtn || v == b.prevBtn || v == b.libraryBtn;
    }

    View firstHeroControl() {
        if (!rows.isEmpty() && rows.get(0).isShown()) return rows.get(0);
        return prayerCard;
    }

    /**
     * Where an arrow goes: to the nearest usable place on that side, its distance along the arrow counted once and
     * across it twice (so a straight line wins over a diagonal). The top bar, the two cards, the radio bar and the
     * dock are all in reach; null when nothing is there (TvHome bounces).
     */
    View dpad(View cur, int code, List<View> tiles) {
        List<View> all = new ArrayList<>(b.navPills);
        if (tv.luxuryUpdateStar != null) all.add(tv.luxuryUpdateStar);
        if (b.memBadge != null) all.add(b.memBadge);
        all.add(allPill);
        all.addAll(rows);
        all.add(prayerCard);
        all.add(b.nextBtn);
        all.add(b.playBtn);
        all.add(b.prevBtn);
        all.add(b.libraryBtn);
        all.addAll(tiles);
        if (!all.contains(cur)) return null;
        // From the dock up: the radio bar's play button or the first match, whichever is nearer across.
        Rect from = screen(cur);
        boolean fromDock = tiles.contains(cur);
        View best = null;
        float bestScore = Float.MAX_VALUE;
        for (View v : all) {
            if (v == cur || !usable(v)) continue;
            if (fromDock && code == KeyEvent.KEYCODE_DPAD_UP && tiles.contains(v)) continue;
            Rect to = screen(v);
            float dx = to.centerX() - from.centerX();
            float dy = to.centerY() - from.centerY();
            float along;
            float across;
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (to.right > from.left + 1 && to.centerX() >= from.centerX() - 1) continue;
                    along = -dx; across = Math.abs(dy); break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (to.left < from.right - 1 && to.centerX() <= from.centerX() + 1) continue;
                    along = dx; across = Math.abs(dy); break;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (to.bottom > from.top + 1 && to.centerY() >= from.centerY() - 1) continue;
                    along = -dy; across = Math.abs(dx); break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (to.top < from.bottom - 1 && to.centerY() <= from.centerY() + 1) continue;
                    along = dy; across = Math.abs(dx); break;
                default:
                    return null;
            }
            if (along <= 0) continue;
            float score = along + 2f * across;
            if (score < bestScore) {
                bestScore = score;
                best = v;
            }
        }
        return best;
    }

    private static Rect screen(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    private static boolean usable(View v) {
        return v != null && v.isShown() && v.isFocusable() && v.isEnabled() && v.getAlpha() > 0.5f;
    }

    // ---------------------------------------------------------------- matches

    void matches() {
        fillMatches();
    }

    private void fillMatches() {
        View focused = tv.view.findFocus();
        int focusedRow = rows.indexOf(focused);
        rowsBox.removeAllViews();
        rows.clear();
        rowMatches.clear();
        List<Matches.Match> list = b.matchList();
        for (int i = 0; i < list.size() && i < MAX_ROWS; i++) {
            final Matches.Match m = list.get(i);
            FrameLayout row = matchRow(m);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1f);
            if (i > 0) lp.topMargin = u(Ds.S1);
            rowsBox.addView(row, lp);
            rows.add(row);
            rowMatches.add(m);
        }
        // Keep the three rows' height even when fewer matches are coming.
        for (int i = rows.size(); i < MAX_ROWS && !rows.isEmpty(); i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1f);
            lp.topMargin = u(8);
            rowsBox.addView(new View(home), lp);
        }
        boolean none = rows.isEmpty();
        rowsBox.setVisibility(none ? View.GONE : View.VISIBLE);
        empty.setVisibility(none ? View.VISIBLE : View.GONE);
        allPill.setVisibility(list.size() > 1 ? View.VISIBLE : View.GONE);
        allPill.setText(list.size() > MAX_ROWS
                ? Lang.t("كل المباريات") + " (" + home.localDigits(list.size()) + ")" : Lang.t("كل المباريات"));
        if (focusedRow >= 0) {
            View to = focusedRow < rows.size() ? rows.get(focusedRow) : firstHeroControl();
            if (to != null) tv.view.post(to::requestFocus);
        }
    }

    /** A match row: both crests on white medallions, the names, and the time (or score) with the league and channel. */
    private FrameLayout matchRow(final Matches.Match m) {
        final FrameLayout row = new FrameLayout(home);
        row.setId(View.generateViewId());
        row.setFocusable(true);
        row.setClickable(true);
        row.setLongClickable(true);
        int homeCol = tv.teamColor(m.homeId, m.home);
        int awayCol = TvHome.resolveAwayColor(homeCol, tv.teamColor(m.awayId, m.away));
        String homeName = Matches.arabic(m.home);
        String awayName = Matches.arabic(m.away);

        LinearLayout in = new LinearLayout(home);
        in.setOrientation(LinearLayout.HORIZONTAL);
        in.setGravity(Gravity.CENTER_VERTICAL);
        in.setPadding(u(Ds.S2), 0, u(Ds.S2), 0);
        in.addView(medallion(m.homeId, homeName, homeCol), new LinearLayout.LayoutParams(u(40), u(40)));
        final TextView hName = name(homeName, Gravity.START);
        LinearLayout.LayoutParams hnLp = new LinearLayout.LayoutParams(0, -2, 1f);
        hnLp.setMarginStart(u(Ds.S1));
        in.addView(hName, hnLp);

        LinearLayout mid = new LinearLayout(home);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        long now = System.currentTimeMillis();
        final TextView when = Ds.text(tv, "", Ds.Type.BODY, TEXT);
        when.setTypeface(home.font(Ds.BOLD));
        when.setSingleLine(true);
        when.setGravity(Gravity.CENTER);
        final TextView sub = Ds.text(tv, "", Ds.Type.CAPTION, SOFT);
        sub.setSingleLine(true);
        sub.setGravity(Gravity.CENTER);
        if (m.live || m.hasScore()) {
            when.setText(home.localDigits(m.homeScore) + " - " + home.localDigits(m.awayScore));
            sub.setText(m.live ? Lang.t("● مباشر ") + home.matchClock(m.clock) : Lang.t("انتهت") + " · " + Matches.leagueShort(m.league));
            if (m.live) sub.setTextColor(0xFFFF6B78);
        } else {
            String day = home.matchDay(m.time, now);
            String time = home.localDigits(ArabicText.timeFormat(home).format(new Date(m.time)));
            when.setText(time);
            String channel = Matches.channel(m.league);
            sub.setText(Matches.leagueShort(m.league) + (channel.isEmpty() ? "" : " · " + channel)
                    + (day.isEmpty() ? "" : " · " + day));
        }
        mid.addView(when, new LinearLayout.LayoutParams(-2, -2));
        mid.addView(sub, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(u(152), -2);
        midLp.setMargins(u(Ds.S1), 0, u(Ds.S1), 0);
        in.addView(mid, midLp);

        final TextView aName = name(awayName, Gravity.END);
        LinearLayout.LayoutParams anLp = new LinearLayout.LayoutParams(0, -2, 1f);
        anLp.setMarginEnd(u(Ds.S1));
        in.addView(aName, anLp);
        in.addView(medallion(m.awayId, awayName, awayCol), new LinearLayout.LayoutParams(u(40), u(40)));
        row.addView(in, new FrameLayout.LayoutParams(-1, -1));

        final int startCol = homeCol;
        final int endCol = awayCol;
        final Runnable style = () -> {
            boolean f = row.isFocused() && !row.isInTouchMode();
            Soft.background(row, new RowGlass(f, startCol, endCol, isRtl()), f);
            int words = f ? StageB.INK : TEXT;
            Soft.textColor(hName, words, f);
            Soft.textColor(aName, words, f);
            Soft.textColor(when, words, f);
            if (!m.live) Soft.textColor(sub, f ? 0xB30C0F17 : SOFT, f);
            boolean asked = Matches.reminded(home.prefs, m.id);
            when.setCompoundDrawablesRelative(asked ? new StageB.Icon(StageB.Icon.CHECK, words, u(Ds.ICON)) : null,
                    null, null, null);
            when.setCompoundDrawablePadding(u(4));
            b.grow(row, f ? 1.025f : 1f);
        };
        style.run();
        row.setOnFocusChangeListener((v, f) -> style.run());
        row.setOnClickListener(v -> home.openMatch(m));
        // A long press (or the remote's MENU) asks for a reminder before a coming match.
        row.setOnLongClickListener(v -> {
            if (m.live || m.finished() || m.time <= System.currentTimeMillis()) return false;
            boolean on = Matches.toggleReminder(home.prefs, m);
            try {
                ReminderReceiver.scheduleMatch(home);
            } catch (Exception quiet) {
                Quiet.log("StageA:496", quiet);
            }
            style.run();
            Toast.makeText(home, on ? Lang.t("سيذكّرك قبل المباراة بـ ") + home.localDigits(Matches.alertMinutes(home.prefs))
                    + Lang.t(" دقيقة") : Lang.t("أُلغي التذكير"), Toast.LENGTH_SHORT).show();
            return true;
        });
        row.setContentDescription(homeName + " × " + awayName + "، " + when.getText() + "، " + sub.getText());
        return row;
    }

    private TextView name(String s, int gravity) {
        TextView t = Ds.text(tv, s, Ds.Type.BODY, TEXT);
        t.setTypeface(home.font(Ds.BOLD));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(gravity | Gravity.CENTER_VERTICAL);
        return t;
    }

    private FrameLayout medallion(String teamId, String name, int color) {
        FrameLayout box = new FrameLayout(home);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(tv.medallionFill(teamId));
        box.setBackground(circle);
        box.setPadding(u(Ds.S1), u(Ds.S1), u(Ds.S1), u(Ds.S1));
        ImageView crest = new ImageView(home);
        crest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        crest.setImageDrawable(home.crestFor(teamId, name, u(24), color));
        box.addView(crest, new FrameLayout.LayoutParams(-1, -1));
        return box;
    }

    // ---------------------------------------------------------------- prayer, weather, clock

    void info() {
        if (date == null) return;
        long now = System.currentTimeMillis();
        SimpleDateFormat df = new SimpleDateFormat(Lang.t("EEEE d MMMM"), Locale.getDefault());
        df.setTimeZone(Prayers.zone(home.prefs));
        Weather.Now w = Weather.cached(home.prefs);
        String city = Places.hereName(home, home.prefs);
        date.setText(home.localDigits(df.format(new Date(now))) + " · " + city
                + (w == null ? "" : " " + ArabicText.deg((int) Math.round(w.temp))));
        prayerCity.setText(city);

        long[] times = Prayers.timesFor(home.prefs, now);
        long[] next = Prayers.next(home.prefs, now);
        int idx = (int) Math.max(0, Math.min(Prayers.NAMES.length - 1, next[0]));
        nextName.setText(home.getString(Prayers.NAMES[idx]) + "  " + home.localDigits(Prayers.timeText(home, home.prefs, next[1])));
        nextLeft.setText(Lang.t("بعد ") + home.localDigits(home.shortCountdown(Math.max(60_000L, next[1] - now))));

        strip.removeAllViews();
        int[] five = {PrayerTimes.FAJR, 2, 3, 4, 5};
        for (int k = 0; k < five.length; k++) {
            int i = five[k];
            if (i >= times.length) continue;
            boolean coming = i == idx && next[1] == times[i];
            boolean past = times[i] < now && !coming;
            LinearLayout cell = new LinearLayout(home);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            // 4.17.0-tv: solid cells inside the solid card; the coming prayer is the active state, in the accent.
            cell.setBackground(coming ? round(GOLD, 0, u(INNER)) : round(0x14FFFFFF, 0, u(INNER)));
            TextView n = Ds.text(tv, home.getString(Prayers.NAMES[i]), Ds.Type.CAPTION, coming ? Ds.ON_ACCENT : (past ? 0x80E3E8F2 : SOFT));
            n.setSingleLine(true);
            n.setIncludeFontPadding(false);
            TextView t = Ds.text(tv, home.localDigits(Prayers.timeText(home, home.prefs, times[i]).replaceAll("\\s*[^0-9:٠-٩]+$", "")),
                    Ds.Type.BODY, coming ? Ds.ON_ACCENT : (past ? 0x80F3F5FA : TEXT));
            t.setTypeface(home.font(Ds.BOLD));
            t.setSingleLine(true);
            t.setIncludeFontPadding(false);
            cell.addView(n, new LinearLayout.LayoutParams(-2, -2));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
            tLp.topMargin = 0;
            cell.addView(t, tLp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (k > 0) lp.setMarginStart(u(Ds.S1));
            strip.addView(cell, lp);
        }

        weatherRow.removeAllViews();
        if (w != null) {
            TextView temp = chip(ArabicText.deg((int) Math.round(w.temp)), Ds.Type.BODY, true);
            Drawable sky = new Weather.Icon(Weather.iconType(w.code, w.day), TEXT, u(Ds.ICON));
            sky.setBounds(0, 0, u(Ds.ICON), u(Ds.ICON)); // a compound drawable draws nothing without bounds (the photo: a dot)
            temp.setCompoundDrawablesRelative(sky, null, null, null);
            temp.setCompoundDrawablePadding(u(Ds.S1));
            weatherRow.addView(temp, chipLp(false));
            // 4.17.0-tv: no high/low chip: in the larger caption five chips no longer fit the card (the full day is
            // one OK away, on the prayer and weather page)
            if (w.rainToday >= 0) weatherRow.addView(chip(Lang.t("مطر ") + ArabicText.pct(w.rainToday), Ds.Type.CAPTION, false), chipLp(true));
            if (w.wind >= 0) weatherRow.addView(chip(Lang.t("رياح ") + home.localDigits((int) Math.round(w.wind)), Ds.Type.CAPTION, false), chipLp(true));
            if (w.humidity >= 0) weatherRow.addView(chip(Lang.t("رطوبة ") + ArabicText.pct(w.humidity), Ds.Type.CAPTION, false), chipLp(true));
        } else {
            weatherRow.addView(chip(Lang.t("جارٍ تحديث الطقس…"), Ds.Type.CAPTION, false), chipLp(false));
        }
        prayerCard.setContentDescription(Lang.t("الصلاة والطقس") + "، " + nextName.getText() + "، " + nextLeft.getText());
        applyTone();
    }

    private TextView chip(String s, Ds.Type type, boolean strong) {
        TextView c = Ds.text(tv, s, type, strong ? TEXT : SOFT);
        if (strong) c.setTypeface(home.font(Ds.BOLD));
        c.setSingleLine(true);
        c.setGravity(Gravity.CENTER);
        c.setPadding(u(Ds.S1), 0, u(Ds.S1), 0);
        // 4.17.0-tv: solid, inside the solid card (no glass on content)
        c.setBackground(round(strong ? 0x24FFFFFF : 0x14FFFFFF, 0, u(INNER)));
        return c;
    }

    private LinearLayout.LayoutParams chipLp(boolean gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
        if (gap) lp.setMarginStart(u(Ds.S1));
        return lp;
    }

    // ---------------------------------------------------------------- the radio bar

    /** After B's player(): when nothing plays, the bar still names what OK will play. */
    void player() {
        QuranTvPlayer q = tv.quran;
        boolean active = q.isPlayingOrBuffering() || q.isPaused();
        if (!active) {
            b.playerTitle.setText(q.currentTitle());
            b.playerSub.setText((q.mode() == QuranTvPlayer.MODE_SURAH ? q.currentReciter().name : Lang.t("مباشر"))
                    + Lang.t(" · اضغط للسور والإذاعات"));
            b.stylePlayIconPublic();
        }
        boolean surah = q.mode() == QuranTvPlayer.MODE_SURAH;
        // The light wave while something plays: a surah's progress, or a live station's flowing line (4.14.2-tv:
        // drawn to the bar's height, so it is no longer the smeared block of the owner's photo).
        b.wave.setVisibility(active ? View.VISIBLE : View.GONE);
        // The bar is narrow: the station's short name («ماهر المعيقلي»), the shelf's short word.
        if (!surah) b.playerTitle.setText(StageB.stationShortName(q.currentTitle()));
        b.libraryBtn.setText("");
        b.libraryBtn.setContentDescription(Lang.t("المكتبة"));
        b.eq.setVisibility(active ? View.VISIBLE : View.GONE);
        applyTone();
    }

    void theme() {
        applyTone();
    }

    /**
     * The cards stay dark glass on every wallpaper; the top bar's words follow it (dark on a light one). B's controls
     * moved into the radio bar take the dark place's colours (B asks {@link StageB#topLight}, which is false in A).
     */
    private void applyTone() {
        WallTone tone = b.tone();
        boolean light = tone != null && tone.heroLight();
        b.clock.setTextColor(light ? StageB.INK : Color.WHITE);
        b.styleMemBadge(light);
        if (date != null) date.setTextColor(light ? 0xB30C0F17 : SOFT);
        b.brand.getPaint().setShader(null);
        b.brand.setTextColor(light ? GOLD_DARK : GOLD);
        b.brand.invalidate();
        if (b.navBar != null) b.navBar.setTone(light, light ? 0x8CFFFFFF : 0x660E1530);
        for (TextView p : b.navPills) b.styleTab(p);
        b.playerTitle.setTextColor(TEXT);
        b.playerSub.setTextColor(SOFT);
        styleNav(allPill, allPill.isFocused() && !allPill.isInTouchMode());
        matchCard.setBackground(cardGlass(false));
        bar.setBackground(cardGlass(false));
        prayerCard.setBackground(cardGlass(prayerCard.isFocused() && !prayerCard.isInTouchMode()));
    }

    /** A word in the top bar (or «كل المباريات»): dark glass with a hairline at rest, white with ink under the remote. */
    void styleNav(TextView pill, boolean focused) {
        b.styleFlat(pill, focused, 0x990E1530, 0x33FFFFFF, u(Ds.R_PILL), false);
    }

    // ---------------------------------------------------------------- pieces

    private int u(float units) {
        return tv.px(units);
    }

    private boolean isRtl() {
        return tv.view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    private static GradientDrawable round(int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (stroke != 0) d.setStroke(Math.max(1, radius / 10), stroke);
        return d;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(home);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(u(Ds.S2), u(Ds.S2), u(Ds.S2), u(Ds.S2));
        c.setClipChildren(false);
        c.setClipToPadding(false);
        c.setBackground(cardGlass(false));
        return c;
    }

    /** A card's face: solid dark (4.17.0-tv; it was glass). */
    private android.graphics.drawable.Drawable cardGlass(boolean focused) {
        // 4.17.0-tv: the cards are content: solid (rule 6 keeps glass to the floating layer; the owner chose this over
        // 4.14.2's glass cards). Dark on every wallpaper, so the white words keep their contrast; the accent rings
        // the one under the remote, no glow.
        return focused ? Ds.cardFocused(tv, false, CARD_R) : Ds.card(tv, false, CARD_R);
    }

    private TextView pill(String word) {
        final TextView p = Ds.text(tv, word, Ds.Type.BODY, Color.WHITE);
        p.setId(View.generateViewId());
        p.setGravity(Gravity.CENTER);
        p.setSingleLine(true);
        p.setPadding(u(Ds.S2), 0, u(Ds.S2), 0);
        p.setFocusable(true);
        p.setClickable(true);
        p.setOnFocusChangeListener((v, f) -> styleNav(p, f && !v.isInTouchMode()));
        return p;
    }

    /** A match row: a solid fill and hairline, the two clubs' colours on its edges; white under the remote. */
    private final class RowGlass extends Drawable {
        private final boolean focused;
        private final int startCol;
        private final int endCol;
        private final boolean rtl;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        /** 4.14.3-tv (performance): the rounded clip is made once per size. */
        private final android.graphics.Path clip = new android.graphics.Path();
        private boolean sized;

        @Override protected void onBoundsChange(Rect bd) {
            float rad = u(INNER);
            clip.reset();
            clip.addRoundRect(new RectF(bd), rad, rad, android.graphics.Path.Direction.CW);
            sized = true;
        }

        RowGlass(boolean focused, int startCol, int endCol, boolean rtl) {
            this.focused = focused;
            this.startCol = startCol | 0xFF000000;
            this.endCol = endCol | 0xFF000000;
            this.rtl = rtl;
        }

        @Override public void draw(Canvas c) {
            Rect bd = getBounds();
            if (bd.width() <= 0) return;
            float rad = u(INNER);
            r.set(bd);
            if (!sized) onBoundsChange(bd);
            int save = c.save();
            c.clipPath(clip);
            paint.setStyle(Paint.Style.FILL);
            // 4.17.0-tv: a solid row inside the solid card (no glass, no gradient); white under the remote
            paint.setColor(focused ? Color.WHITE : 0x14FFFFFF);
            c.drawRect(r, paint);
            float edge = u(5);
            paint.setColor(rtl ? endCol : startCol);
            c.drawRect(bd.left, bd.top, bd.left + edge, bd.bottom, paint);
            paint.setColor(rtl ? startCol : endCol);
            c.drawRect(bd.right - edge, bd.top, bd.right, bd.bottom, paint);
            c.restoreToCount(save);
            if (!focused) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1, u(1)));
                paint.setColor(0x1FFFFFFF);
                r.inset(0.5f, 0.5f);
                c.drawRoundRect(r, rad, rad, paint);
            }
        }

        @Override public void setAlpha(int a) { paint.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
