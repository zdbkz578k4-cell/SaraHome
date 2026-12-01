package com.example.duohome;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/**
 * The radio stations' page (4.6.2-car), in the manner of the home's windows: on the right what is heard now (the dial,
 * the logo, big buttons, the favourite), on the left the stations of the chosen group, three to a row, each with its
 * logo. A touch plays; the star adds or removes a favourite; a long touch on a favourite moves it one place earlier.
 */
// 4.8.3-tv: this page is the 4.7.0 one again, as the owner asked (only the close button comes from TvButtons).
final class RadioPage {
    private final TvHome tv;
    private final HomeActivity home;
    private final QuranTvPlayer quran;
    private AlertDialog dialog;
    /** 4.11.4-tv: the grid's tiles in order, so the remote keeps its place when the grid is rebuilt. */
    private final List<View> gridTiles = new ArrayList<>();
    private int tab;
    private final List<TextView> tabViews = new ArrayList<>();
    private LinearLayout grid;
    private ScrollView gridScroll;
    private TvBackdrops.RosetteDiscView dial;
    private ImageView nowLogo;
    private TextView nowName;
    private TextView nowNote;
    private TextView nowPlay;
    private TextView nowFav;

    private RadioPage(TvHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.quran = tv.quran;
    }

    /** Opens on the favourites, or on the group of the station heard now when it is not among them. */
    static void open(TvHome tv) {
        RadioPage page = new RadioPage(tv);
        QuranTvPlayer q = tv.quran;
        if (q.mode() == QuranTvPlayer.MODE_FM && !q.isFmFavorite(q.fmId())) {
            page.tab = q.fmStation().tab;
        } else if (q.mode() == QuranTvPlayer.MODE_RADIO) {
            page.tab = RadioStations.TAB_QURAN;
        } else {
            page.tab = q.fmFavorites().isEmpty() ? RadioStations.TAB_KSA : RadioStations.TAB_FAV;
        }
        page.build();
    }

    private int px(float dp) {
        return tv.dpx(dp);
    }

    private void build() {
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(px(20), px(14), px(20), px(14));
        root.setBackground(tv.glassBox(0xF5101829, 0x55FFD27A, px(22)));

        TextView head = tv.dtext(Lang.t("الإذاعات"), 20f, 0xFFFFD27A, 700);
        head.setPadding(px(4), 0, px(4), px(8));
        root.addView(head);

        LinearLayout body = new LinearLayout(home);
        body.setOrientation(LinearLayout.HORIZONTAL);
        // Right to left: what is heard now first, on the right.
        body.addView(nowPanel(), new LinearLayout.LayoutParams(0, -1, 0.36f));

        LinearLayout list = new LinearLayout(home);
        list.setOrientation(LinearLayout.VERTICAL);
        HorizontalScrollView tabScroll = new HorizontalScrollView(home);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(home);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < RadioStations.TABS.length; i++) {
            final int t = i;
            TextView tabView = tv.dtext(RadioStations.TABS[i], 13.5f, 0xFFC3CAD6, 700);
            tabView.setPadding(px(10), px(6), px(10), px(8));
            tabView.setClickable(true);
            tabView.setFocusable(true);
            // 4.11.4-tv: 4.7's page was made for touch and showed no ring; with the remote nothing showed where you were.
            TvFocus.decorate(tabView, px(12), 1.04f, true);
            tabView.setOnClickListener(v -> {
                tab = t;
                fill();
            });
            tabs.addView(tabView, new LinearLayout.LayoutParams(-2, -2));
            tabViews.add(tabView);
        }
        tabScroll.addView(tabs);
        list.addView(tabScroll, new LinearLayout.LayoutParams(-1, -2));
        gridScroll = new ScrollView(home);
        gridScroll.setVerticalScrollBarEnabled(true);
        grid = new LinearLayout(home);
        grid.setOrientation(LinearLayout.VERTICAL);
        gridScroll.addView(grid, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, px(318));
        gl.topMargin = px(8);
        list.addView(gridScroll, gl);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0, -2, 0.64f);
        ll.setMarginStart(px(16));
        body.addView(list, ll);
        root.addView(body, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout foot = new LinearLayout(home);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView hint = tv.dtext(Lang.t("لمسة تُشغّل الإذاعة · النجمة تضيفها إلى المفضلة · ضغطة طويلة على المفضلة تقدّمها"), 11f, 0xFF8F98AA, 500);
        hint.setSingleLine(true);
        hint.setEllipsize(TextUtils.TruncateAt.END);
        foot.addView(hint, new LinearLayout.LayoutParams(0, -2, 1f));
        View close = tv.buttons.plainDialogButton(Lang.t("إغلاق"), v -> dialog.dismiss()); // 4.8.3-tv: the 4.7 button
        TvFocus.decorate(close, px(23), 1.04f, true); // 4.11.4-tv: with a ring, or the remote is lost on it
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(px(150), px(46));
        cl.setMarginStart(px(12));
        foot.addView(close, cl);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
        fl.topMargin = px(12);
        root.addView(foot, fl);

        fill();
        refresh();
        dialog = new AlertDialog.Builder(home).setView(root).create();
        dialog.setOnDismissListener(d -> {
            if (tv.radioPage == this) tv.radioPage = null;
            if (dial != null) dial.setSpinning(false);
        });
        tv.radioPage = this;
        home.tvDialog = dialog;
        dialog.show();
        // 4.11.4-tv: open on the station playing (or the first one), so the remote starts somewhere visible.
        root.post(() -> {
            View start = null;
            for (View t : gridTiles) {
                if (Boolean.TRUE.equals(t.getTag())) start = t;
            }
            if (start == null && !gridTiles.isEmpty()) start = gridTiles.get(0);
            if (start != null) start.requestFocus();
        });
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(px(900), WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    // ---------------------------------------------------------------- what is heard now

    private View nowPanel() {
        LinearLayout p = new LinearLayout(home);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        p.setPadding(px(14), px(10), px(14), px(12));
        p.setBackground(tv.glassBox(0xFF222B42, 0x99E0C077, px(20)));
        TextView label = tv.dtext(Lang.t("يُسمع الآن"), 12f, 0xFFF0C66E, 700);
        p.addView(label, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout stage = new FrameLayout(home);
        stage.setClipChildren(false);
        dial = new TvBackdrops.RosetteDiscView(home);
        dial.setThemeColors(false, 0xFFF0C66E);
        stage.addView(dial, new FrameLayout.LayoutParams(px(118), px(118), Gravity.CENTER));
        nowLogo = new ImageView(home);
        nowLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        nowLogo.setPadding(px(4), px(4), px(4), px(4));
        nowLogo.setClipToOutline(true);
        stage.addView(nowLogo, new FrameLayout.LayoutParams(px(44), px(44), Gravity.TOP | Gravity.END));
        p.addView(stage, new LinearLayout.LayoutParams(-1, px(124)));

        nowName = tv.dtext("", 18f, 0xFFFFFFFF, 700);
        nowName.setGravity(Gravity.CENTER);
        nowName.setSingleLine(true);
        nowName.setEllipsize(TextUtils.TruncateAt.END);
        p.addView(nowName, new LinearLayout.LayoutParams(-1, -2));
        nowNote = tv.dtext("", 12f, 0xFFC3CAD6, 600);
        nowNote.setGravity(Gravity.CENTER);
        nowNote.setSingleLine(true);
        nowNote.setEllipsize(TextUtils.TruncateAt.END);
        p.addView(nowNote, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(home);
        controls.setGravity(Gravity.CENTER);
        controls.addView(ring("⏮", px(46), false, v -> quran.skip(false)), new LinearLayout.LayoutParams(px(46), px(46)));
        nowPlay = ring("▶", px(58), true, v -> quran.togglePlayPause());
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(58), px(58));
        pl.setMarginStart(px(14));
        pl.setMarginEnd(px(14));
        controls.addView(nowPlay, pl);
        controls.addView(ring("⏭", px(46), false, v -> quran.skip(true)), new LinearLayout.LayoutParams(px(46), px(46)));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = px(10);
        p.addView(controls, cl);

        View spacer = new View(home);
        p.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));
        nowFav = tv.dtext("", 14f, 0xFFF0C66E, 700);
        nowFav.setGravity(Gravity.CENTER);
        nowFav.setBackground(tv.glassBox(0x00000000, 0x99F0C66E, px(16)));
        nowFav.setClickable(true);
        nowFav.setFocusable(true);
        TvFocus.decorate(nowFav, px(16), 1.03f, true);
        nowFav.setOnClickListener(v -> {
            CarUi.squash(v);
            quran.toggleCurrentFavorite();
            tv.favouriteChanged();
            fill();
        });
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, px(42));
        fl.topMargin = px(10);
        p.addView(nowFav, fl);
        return p;
    }

    private TextView ring(String mark, int size, boolean gold, View.OnClickListener click) {
        TextView b = tv.dtext(mark, gold ? 20f : 15f, gold ? 0xFF1B2233 : 0xFFF0C66E, 700);
        b.setGravity(Gravity.CENTER);
        b.setBackground(tv.glassBox(gold ? 0xFFF0C66E : 0x1AFFFFFF, gold ? 0xFFF0C66E : 0x99F0C66E, size / 2));
        b.setClickable(true);
        b.setFocusable(true);
        TvFocus.decorate(b, size / 2f, 1.08f, true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.onClick(v);
        });
        return b;
    }

    /** Follows the player: called by the home on every change of what plays. */
    void refresh() {
        boolean fm = quran.mode() == QuranTvPlayer.MODE_FM;
        boolean playing = quran.isPlayingOrBuffering();
        dial.setMorph(fm ? 1f : 0f);
        dial.setSpinning(quran.state() == QuranTvPlayer.STATE_PLAYING);
        nowName.setText(quran.currentTitle());
        nowNote.setText(fm ? quran.fmStation().note + Lang.t(" · بث مباشر") : quran.currentSubtitle());
        nowPlay.setText(playing ? "❚❚" : "▶");
        if (fm) {
            setLogo(nowLogo, quran.fmStation());
            nowLogo.setVisibility(View.VISIBLE);
        } else {
            nowLogo.setVisibility(View.GONE);
        }
        boolean fav = quran.isCurrentFavorite();
        nowFav.setText(fav ? Lang.t("★  في المفضلة") : Lang.t("☆  أضف إلى المفضلة"));
        if (grid != null) fill();
    }

    // ---------------------------------------------------------------- the stations

    /** One entry of the grid: a station of the list, or one of the Quran radios the app has always had. */
    private static final class Entry {
        RadioStations.Station station;
        int quranRadio = -1;
    }

    private List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        if (tab == RadioStations.TAB_FAV) {
            for (String id : quran.fmFavorites()) {
                Entry e = new Entry();
                e.station = RadioStations.byId(id);
                if (e.station != null) out.add(e);
            }
            return out;
        }
        for (RadioStations.Station s : RadioStations.inTab(tab)) {
            Entry e = new Entry();
            e.station = s;
            out.add(e);
        }
        if (tab == RadioStations.TAB_QURAN) {
            for (int i = 0; i < quran.radios().size(); i++) {
                Entry e = new Entry();
                e.quranRadio = i;
                out.add(e);
            }
        }
        return out;
    }

    private void fill() {
        for (int i = 0; i < tabViews.size(); i++) {
            TextView t = tabViews.get(i);
            boolean on = i == tab;
            t.setTextColor(on ? 0xFFF0C66E : 0xFFC3CAD6);
            t.setBackground(on ? underline() : null);
        }
        // 4.11.4-tv: choosing a station rebuilds the grid (the playing one is marked); the focus stays on the same tile
        // instead of falling to nowhere.
        int keep = -1;
        View had = grid.findFocus();
        for (int i = 0; had != null && i < gridTiles.size(); i++) {
            if (gridTiles.get(i) == had) keep = i;
        }
        grid.removeAllViews();
        gridTiles.clear();
        List<Entry> list = entries();
        if (list.isEmpty()) {
            TextView empty = tv.dtext(Lang.t("لا إذاعات في المفضلة بعد: المس النجمة في أي إذاعة لتضيفها."), 13f, 0xFFC3CAD6, 600);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(px(10), px(40), px(10), px(40));
            grid.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(home);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(116));
                if (i > 0) rl.topMargin = px(8);
                grid.addView(row, rl);
            }
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % 3 != 0) tl.setMarginStart(px(8));
            View tileView = tile(list.get(i));
            gridTiles.add(tileView);
            row.addView(tileView, tl);
        }
        if (keep >= 0 && !gridTiles.isEmpty()) gridTiles.get(Math.min(keep, gridTiles.size() - 1)).requestFocus();
        for (int i = list.size() % 3; i != 0 && i < 3; i++) {
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -1, 1f);
            tl.setMarginStart(px(8));
            row.addView(new View(home), tl);
        }
    }

    private GradientDrawable underline() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x1FF0C66E);
        g.setCornerRadius(px(10));
        g.setStroke(px(1), 0x66F0C66E);
        return g;
    }

    private View tile(Entry e) {
        boolean fmEntry = e.station != null;
        final boolean current = fmEntry
                ? quran.mode() == QuranTvPlayer.MODE_FM && e.station.id.equals(quran.fmId())
                : quran.mode() == QuranTvPlayer.MODE_RADIO && quran.radioIndex() == e.quranRadio;
        final boolean fav = fmEntry ? quran.isFmFavorite(e.station.id) : quran.isRadioFavorite(quran.radios().get(e.quranRadio));
        FrameLayout box = new FrameLayout(home);
        box.setBackground(tv.glassBox(current ? 0x1FF0C66E : 0x0FFFFFFF, current ? 0xFFF0C66E : 0x22FFFFFF, px(16)));
        box.setClickable(true);
        box.setFocusable(true);
        box.setTag(current);
        TvFocus.decorate(box, px(16), 1.05f, true);

        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        ImageView logo = new ImageView(home);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setPadding(px(4), px(4), px(4), px(4));
        logo.setClipToOutline(true);
        FrameLayout logoBox = new FrameLayout(home);
        logoBox.addView(logo, new FrameLayout.LayoutParams(-1, -1));
        if (fmEntry) {
            setLogo(logo, e.station);
            if (RadioStations.logo(home, e.station.id) == 0) {
                TextView mono = tv.dtext(e.station.shortName, e.station.shortName.length() > 5 ? 9.5f : 11f, 0xFFFFFFFF, 700);
                mono.setGravity(Gravity.CENTER);
                logoBox.addView(mono, new FrameLayout.LayoutParams(-1, -1));
            }
        } else {
            int[] c = RadioStations.COLORS[RadioStations.TAB_QURAN];
            logo.setBackground(circle(c[0], c[1]));
            TextView mono = tv.dtext(Lang.t("القرآن"), 10f, 0xFFFFFFFF, 700);
            mono.setGravity(Gravity.CENTER);
            logoBox.addView(mono, new FrameLayout.LayoutParams(-1, -1));
        }
        col.addView(logoBox, new LinearLayout.LayoutParams(px(50), px(50)));
        String name = fmEntry ? e.station.name : quran.radios().get(e.quranRadio).name;
        TextView n = tv.dtext(name, 13f, current ? 0xFFF0C66E : 0xFFFFFFFF, 700);
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.topMargin = px(4);
        col.addView(n, nl);
        TextView note = tv.dtext(fmEntry ? e.station.note : Lang.t("إذاعة مباشرة 24 ساعة"), 10.5f, 0xFFAAB2C2, 500);
        note.setGravity(Gravity.CENTER);
        note.setSingleLine(true);
        col.addView(note, new LinearLayout.LayoutParams(-1, -2));
        col.setPadding(px(6), px(6), px(6), px(6));
        box.addView(col, new FrameLayout.LayoutParams(-1, -1));

        TextView star = tv.dtext(fav ? "★" : "☆", 15f, fav ? 0xFFF0C66E : 0xFF8F98AA, 700);
        star.setGravity(Gravity.CENTER);
        star.setClickable(true);
        star.setOnClickListener(v -> {
            CarUi.pulse(v);
            if (fmEntry) {
                quran.toggleFmFavorite(e.station.id);
            } else {
                quran.toggleRadioFavorite(quran.radios().get(e.quranRadio));
            }
            tv.favouriteChanged();
            fill();
            refresh();
        });
        box.addView(star, new FrameLayout.LayoutParams(px(32), px(32), Gravity.TOP | Gravity.END));
        if (current) {
            TextView tag = tv.dtext(Lang.t("يُسمع الآن"), 9.5f, 0xFF1B2233, 700);
            tag.setPadding(px(7), px(1), px(7), px(1));
            tag.setBackground(tv.glassBox(0xFFF0C66E, 0xFFF0C66E, px(999)));
            FrameLayout.LayoutParams tg = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            tg.setMargins(px(6), px(6), px(6), 0);
            box.addView(tag, tg);
        }

        box.setOnClickListener(v -> {
            CarUi.squash(v);
            if (fmEntry) {
                quran.selectFm(e.station.id, true);
            } else {
                quran.selectRadio(e.quranRadio, true);
            }
        });
        if (fmEntry && tab == RadioStations.TAB_FAV) {
            box.setOnLongClickListener(v -> {
                quran.moveFmFavoriteEarlier(e.station.id);
                Toast.makeText(home, Lang.t("قُدِّمت ") + e.station.name + Lang.t(" في ترتيب المفضلة"), Toast.LENGTH_SHORT).show();
                fill();
                return true;
            });
        }
        return box;
    }

    private void setLogo(ImageView view, RadioStations.Station st) {
        int res = RadioStations.logo(home, st.id);
        if (res != 0) {
            view.setImageResource(res);
            view.setBackground(circle(0xFFFFFFFF, 0xFFFFFFFF));
        } else {
            int[] c = RadioStations.COLORS[st.tab];
            view.setImageDrawable(null);
            view.setBackground(circle(c[0], c[1]));
        }
    }

    private GradientDrawable circle(int light, int dark) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{light, dark});
        g.setShape(GradientDrawable.OVAL);
        g.setStroke(px(1.5f), 0x8CF0C66E);
        return g;
    }
}
