package com.example.duohome;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * The library of the Quran and the radio (القرآن الكريم، الإذاعات، المفضلة), where surahs are also saved for the road; and
 * the four buttons that open around the play button on a long press. Both belong to the home screen ({@link TvHome}).
 */
final class QuranLibrary {
    // 4.13.1-tv (the owner's photo): two tabs by kind, everything about the Quran in one and the other stations in the
    // other, then the favourites. «القرآن الكريم» holds the Quran stations (the recitation ones and the Quran FM
    // stations), then the reciters; a reciter opens his 114 surahs (TAB_SURAHS opens them for the current one).
    static final int TAB_QURAN = 0;
    static final int TAB_FM = 1;
    static final int TAB_FAVOURITES = 2;
    static final int TAB_SURAHS = 10;
    static final int TAB_RADIOS = TAB_QURAN;
    static final int TAB_RECITERS = TAB_QURAN;
    private static final String[] TABS = {Lang.t("القرآن الكريم"), Lang.t("الإذاعات"), Lang.t("المفضلة")};
    /** The Quran tab shows the surahs of {@link #surahReciter} instead of the stations and reciters. */
    private boolean surahView;
    private int surahReciter;

    private final TvHome tv;
    private final HomeActivity home;
    private final QuranTvPlayer quran;
    /** Downloads in progress, "server#surah" → percent, kept while the dialog is closed and opened again. */
    private final HashMap<String, Integer> downloads = new HashMap<>();
    private final HashMap<String, CarUi.SaveRing> rings = new HashMap<>();
    private AlertDialog dialog;
    private int tab;
    private LinearLayout list;
    private ScrollView listScroll;
    private final List<TextView> tabViews = new ArrayList<>();
    private View indicator;
    private FrameLayout radial;
    /** The radial's four buttons, in visual order from the start side (right in RTL). */
    private final List<View> radialButtons = new ArrayList<>();

    QuranLibrary(TvHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.quran = tv.quran;
    }

    private int px(float dp) {
        return tv.dpx(dp);
    }

    // ================================================================ ٤ the library

    void open(int startTab) {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception quiet) { Quiet.log("QuranLibrary:70", quiet); }
        }
        surahView = startTab == TAB_SURAHS;
        surahReciter = quran.reciterIndex();
        tab = startTab == TAB_SURAHS ? TAB_QURAN : Math.max(0, Math.min(TABS.length - 1, startTab));
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        root.setPadding(px(20), px(18), px(20), px(14));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF5101829);
        panelBg.setCornerRadius(px(22));
        panelBg.setStroke(Math.max(2, px(1.5f)), 0x55FFD27A);
        root.setBackground(panelBg);

        TextView hdr = tv.dtext(Lang.t("القرآن والإذاعات"), 17, 0xFFFFD27A, 700);
        hdr.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        hdr.setPadding(px(6), 0, px(6), px(10));
        root.addView(hdr, new LinearLayout.LayoutParams(-1, -2));

        // The tabs, with a gold bar that slides under the chosen one.
        FrameLayout tabStage = new FrameLayout(home);
        LinearLayout tabRow = new LinearLayout(home);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabViews.clear();
        for (int i = 0; i < TABS.length; i++) {
            final int which = i;
            TextView t = tv.dtext(TABS[i], 14f, 0xFFB0BDD6, 700);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, px(8), 0, px(10));
            t.setFocusable(true);
            t.setClickable(true);
            t.setOnClickListener(v -> {
                surahView = false;
                selectTab(which, true);
            });
            TvFocus.decorate(t, px(10));
            tabViews.add(t);
            tabRow.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        tabStage.addView(tabRow, new FrameLayout.LayoutParams(-1, -2));
        indicator = new View(home);
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(0xFFFFD27A);
        bar.setCornerRadius(px(2));
        indicator.setBackground(bar);
        tabStage.addView(indicator, new FrameLayout.LayoutParams(px(40), px(3), Gravity.BOTTOM | Gravity.START));
        root.addView(tabStage, new LinearLayout.LayoutParams(-1, -2));

        View sep = new View(home);
        sep.setBackgroundColor(0x28FFD27A);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        sepLp.bottomMargin = px(8);
        root.addView(sep, sepLp);

        listScroll = new ScrollView(home);
        list = new LinearLayout(home);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(Lang.dir());
        list.setPadding(px(2), px(2), px(2), px(2));
        listScroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        root.addView(listScroll, new LinearLayout.LayoutParams(-1, px(300)));

        TextView close = tv.dtext(Lang.t("إغلاق"), 13.5f, 0xFFB0BDD6, 600);
        close.setGravity(Gravity.CENTER);
        close.setPadding(px(22), px(9), px(22), px(9));
        close.setFocusable(true);
        close.setClickable(true);
        close.setBackground(tv.glassBox(0x14FFFFFF, Color.TRANSPARENT, px(12)));
        TvFocus.decorate(close, px(12));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.topMargin = px(10);
        cLp.gravity = Gravity.END;
        root.addView(close, cLp);

        dialog = new AlertDialog.Builder(home).setView(root).create();
        close.setOnClickListener(v -> dialog.dismiss());
        // In a reciter's surahs, BACK returns to the Quran stations and reciters before it closes the window.
        dialog.setOnKeyListener((d, code, ev) -> {
            if (code == KeyEvent.KEYCODE_BACK && surahView && tab == TAB_QURAN) {
                if (ev.getAction() == KeyEvent.ACTION_UP) showQuranMain();
                return true;
            }
            return false;
        });
        dialog.setOnDismissListener(d -> rings.clear());
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(px(760), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        tabRow.post(() -> {
            selectTab(tab, false);
            // The remote starts on the list's first row (the current item is marked ✓ in it).
            if (list.getChildCount() > 0) {
                for (int i = 0; i < list.getChildCount(); i++) {
                    if (list.getChildAt(i).isFocusable()) {
                        list.getChildAt(i).requestFocus();
                        break;
                    }
                }
            }
        });
    }

    private void selectTab(int which, boolean animate) {
        tab = which;
        for (int i = 0; i < tabViews.size(); i++) {
            tabViews.get(i).setTextColor(i == which ? 0xFFFFD27A : 0xFFB0BDD6);
        }
        TextView t = tabViews.get(which);
        if (t.getWidth() > 0) {
            int w = Math.round(t.getWidth() * 0.6f);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) indicator.getLayoutParams();
            if (lp.width != w) {
                lp.width = w;
                indicator.setLayoutParams(lp);
            }
            View parent = (View) t.getParent();
            // The bar is laid from the start side; its offset is the tab's distance from that side.
            float fromStart = CarUi.rtl(parent) ? parent.getWidth() - t.getRight() : t.getLeft();
            float shift = fromStart + (t.getWidth() - w) / 2f;
            float target = CarUi.rtl(parent) ? -shift : shift;
            if (animate && !CarUi.still()) {
                indicator.animate().translationX(target).setDuration(240)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
            } else {
                indicator.setTranslationX(target);
            }
        }
        fillList();
        listScroll.scrollTo(0, 0);
    }

    private void fillList() {
        list.removeAllViews();
        rings.clear();
        if (tab == TAB_FAVOURITES) {
            fillFavourites();
        } else if (tab == TAB_FM) {
            fillStations();
        } else if (surahView) {
            fillSurahs();
        } else {
            fillQuran();
        }
    }

    private void showQuranMain() {
        surahView = false;
        fillList();
        listScroll.scrollTo(0, 0);
        focusFirstRow();
    }

    private void focusFirstRow() {
        list.post(() -> {
            for (int i = 0; i < list.getChildCount(); i++) {
                if (list.getChildAt(i).isFocusable()) {
                    list.getChildAt(i).requestFocus();
                    break;
                }
            }
        });
    }

    /** A small heading between groups of rows (not focusable). */
    private void addHeading(String text) {
        TextView h = tv.dtext(text, 12.5f, 0xFF8AB4F8, 700);
        h.setPadding(px(10), list.getChildCount() == 0 ? px(2) : px(12), px(10), px(6));
        list.addView(h, new LinearLayout.LayoutParams(-1, -2));
    }

    /** The Quran: its stations (recitations, then the Quran FM stations), then the reciters, each opening his surahs. */
    private void fillQuran() {
        addHeading(Lang.t("إذاعات القرآن الكريم"));
        List<QuranTvPlayer.RadioStation> radios = quran.radios();
        for (int i = 0; i < radios.size(); i++) {
            final int idx = i;
            final QuranTvPlayer.RadioStation r = radios.get(i);
            boolean current = quran.mode() == QuranTvPlayer.MODE_RADIO && quran.radioIndex() == i;
            addRow(r.name, null, current, v -> {
                dialog.dismiss();
                quran.selectRadio(idx, true);
            }, starFor(() -> quran.isRadioFavorite(r), () -> quran.toggleRadioFavorite(r)));
        }
        for (RadioStations.Station st : RadioStations.inTab(RadioStations.TAB_QURAN)) addStation(st);

        addHeading(Lang.t("استمع إلى سورة · اختر القارئ"));
        List<QuranTvPlayer.Reciter> reciters = quran.reciters();
        for (int i = 0; i < reciters.size(); i++) {
            final int idx = i;
            final QuranTvPlayer.Reciter r = reciters.get(i);
            boolean current = quran.mode() == QuranTvPlayer.MODE_SURAH && quran.reciterIndex() == i;
            addRow(r.name, current ? Lang.t("يعمل الآن · سورة ") + QuranTvPlayer.SURAHS[quran.surahNumber() - 1]
                    : Lang.t("١١٤ سورة ←"), current, v -> {
                surahReciter = idx;
                surahView = true;
                fillList();
                listScroll.scrollTo(0, 0);
                focusFirstRow();
            }, starFor(() -> quran.isReciterFavorite(r), () -> quran.toggleReciterFavorite(r)));
        }
    }

    /** The 114 surahs of the reciter chosen, each with its save ring; a row back to the stations and reciters first. */
    private void fillSurahs() {
        List<QuranTvPlayer.Reciter> reciters = quran.reciters();
        final int ri = Math.max(0, Math.min(reciters.size() - 1, surahReciter));
        final QuranTvPlayer.Reciter reciter = reciters.get(ri);
        addRow(Lang.t("→ رجوع إلى الإذاعات والقرّاء"), null, false, v -> showQuranMain(), null);
        addHeading(Lang.t("سور القرآن بصوت ") + reciter.name + Lang.t(" · ↓ لحفظ السورة على الجهاز"));
        for (int i = 1; i <= 114; i++) {
            final int surah = i;
            boolean current = quran.mode() == QuranTvPlayer.MODE_SURAH && quran.reciterIndex() == ri && quran.surahNumber() == i;
            addRow(home.localDigits(i) + Lang.t(". سورة ") + QuranTvPlayer.SURAHS[i - 1], null, current, v -> {
                dialog.dismiss();
                if (quran.reciterIndex() != ri || quran.mode() != QuranTvPlayer.MODE_SURAH) quran.selectReciter(ri, false);
                quran.selectSurah(surah, true);
            }, saveRingFor(reciter.server, surah));
        }
    }

    /** The other stations: Saudi, the Gulf, news, Egypt and the Levant and Iraq, the Maghreb. */
    private void fillStations() {
        int[] groups = {RadioStations.TAB_KSA, RadioStations.TAB_GULF, RadioStations.TAB_NEWS, RadioStations.TAB_SHAM,
                RadioStations.TAB_MAGHREB};
        for (int g : groups) {
            List<RadioStations.Station> stations = RadioStations.inTab(g);
            if (stations.isEmpty()) continue;
            addHeading(Lang.t(RadioStations.TABS[g]));
            for (RadioStations.Station st : stations) addStation(st);
        }
    }

    private void addStation(final RadioStations.Station st) {
        boolean current = quran.mode() == QuranTvPlayer.MODE_FM && st.id.equals(quran.fmId());
        addRow(st.name, st.note, current, v -> {
            dialog.dismiss();
            quran.selectFm(st.id, true);
        }, starFor(() -> quran.isFmFavorite(st.id), () -> quran.toggleFmFavorite(st.id)));
    }

    private void fillFavourites() {
        final boolean fav = quran.isCurrentFavorite();
        addRow(fav ? Lang.t("★ إزالة الحالي من المفضلة") : Lang.t("☆ إضافة الحالي إلى المفضلة"), quran.currentTitle(), false, v -> {
            boolean added = quran.toggleCurrentFavorite();
            tv.favouriteChanged();
            Toast.makeText(home, added ? Lang.t("تمت الإضافة إلى المفضلة ★") : Lang.t("تمت الإزالة من المفضلة"), Toast.LENGTH_SHORT).show();
            fillList();
        }, null);
        int shown = 0;
        List<QuranTvPlayer.RadioStation> radios = quran.radios();
        for (int i = 0; i < radios.size(); i++) {
            if (!quran.isRadioFavorite(radios.get(i))) continue;
            final int idx = i;
            addRow("★ " + radios.get(i).name, null, false, v -> {
                dialog.dismiss();
                quran.selectRadio(idx, true);
            }, null);
            shown++;
        }
        for (String id : new ArrayList<>(quran.fmFavorites())) {
            final RadioStations.Station st = RadioStations.byId(id);
            if (st == null) continue;
            addRow("★ " + st.name, st.note, quran.mode() == QuranTvPlayer.MODE_FM && st.id.equals(quran.fmId()), v -> {
                dialog.dismiss();
                quran.selectFm(st.id, true);
            }, null);
            shown++;
        }
        List<QuranTvPlayer.Reciter> reciters = quran.reciters();
        for (int i = 0; i < reciters.size(); i++) {
            if (!quran.isReciterFavorite(reciters.get(i))) continue;
            final int idx = i;
            addRow("★ " + reciters.get(i).name, Lang.t("سورة ") + QuranTvPlayer.SURAHS[quran.surahNumber() - 1], false, v -> {
                dialog.dismiss();
                quran.selectReciter(idx, true);
            }, null);
            shown++;
        }
        // The surahs saved on the box, of the reciter chosen now.
        QuranTvPlayer.Reciter reciter = quran.currentReciter();
        for (int i = 1; i <= 114; i++) {
            if (!SurahDownloads.saved(home, reciter.server, i)) continue;
            final int surah = i;
            addRow(Lang.t("↓ سورة ") + QuranTvPlayer.SURAHS[i - 1], Lang.t("محفوظة على الجهاز · ") + reciter.name, false, v -> {
                dialog.dismiss();
                quran.selectSurah(surah, true);
            }, null);
            shown++;
        }
        if (shown == 0) {
            TextView hint = tv.dtext(Lang.t("لا مفضلة بعد. النجمة بجانب كل إذاعة وقارئ تضيفه، والسهم بجانب كل سورة يحفظها على الجهاز."),
                    12.5f, 0xFF8F98AA, 600);
            hint.setPadding(px(12), px(14), px(12), px(8));
            list.addView(hint);
        }
    }

    interface Check {
        boolean on();
    }

    /** A star at the end of a row: one tap adds or removes the favourite, with one beat. */
    private View starFor(final Check isOn, final Runnable toggle) {
        final TextView star = tv.dtext(isOn.on() ? "★" : "☆", 18f, 0xFFFFD27A, 700);
        star.setGravity(Gravity.CENTER);
        star.setPadding(px(12), 0, px(12), 0);
        star.setClickable(true);
        star.setContentDescription(Lang.t("المفضلة"));
        star.setOnClickListener(v -> {
            toggle.run();
            star.setText(isOn.on() ? "★" : "☆");
            CarUi.pulse(star);
            tv.favouriteChanged();
        });
        TvFocus.decorate(star, px(14), TvFocus.SCALE_MAX);
        return star;
    }

    private String key(String server, int surah) {
        return server + "#" + surah;
    }

    /** ٧ The save ring of a surah: tap to save it for the road; a long press removes a saved one. */
    private View saveRingFor(final String server, final int surah) {
        final CarUi.SaveRing ring = new CarUi.SaveRing(home);
        final String k = key(server, surah);
        Integer running = downloads.get(k);
        ring.setState(running != null ? running : SurahDownloads.saved(home, server, surah) ? 100 : -2);
        rings.put(k, ring);
        ring.setClickable(true);
        ring.setContentDescription(Lang.t("حفظ السورة على الجهاز"));
        ring.setOnClickListener(v -> {
            if (downloads.containsKey(k) || SurahDownloads.saved(home, server, surah)) return;
            downloads.put(k, 0);
            ring.setState(0);
            home.background(() -> SurahDownloads.download(home, server, surah, percent -> home.runOnUiThread(() -> {
                if (percent < 0 || percent >= 100) {
                    downloads.remove(k);
                } else {
                    downloads.put(k, percent);
                }
                CarUi.SaveRing shown = rings.get(k);
                if (shown != null) shown.setState(percent);
                if (percent < 0) {
                    Toast.makeText(home, Lang.t("تعذّر حفظ سورة ") + QuranTvPlayer.SURAHS[surah - 1], Toast.LENGTH_SHORT).show();
                }
            })));
        });
        ring.setOnLongClickListener(v -> {
            if (SurahDownloads.saved(home, server, surah) && SurahDownloads.delete(home, server, surah)) {
                ring.setState(-2);
                Toast.makeText(home, Lang.t("حُذفت سورة ") + QuranTvPlayer.SURAHS[surah - 1] + Lang.t(" من الجهاز"), Toast.LENGTH_SHORT).show();
            }
            return true;
        });
        // TV: OK saves, holding OK or MENU removes a saved surah.
        TvFocus.decorate(ring, px(13), TvFocus.SCALE_MAX);
        TvFocus.menuIsLongPress(ring);
        FrameLayout box = new FrameLayout(home);
        box.setPadding(px(10), 0, px(10), 0);
        box.addView(ring, new FrameLayout.LayoutParams(px(26), px(26), Gravity.CENTER));
        return box;
    }

    private void addRow(String title, String sub, boolean current, View.OnClickListener click, View end) {
        LinearLayout row = new LinearLayout(home);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(14), px(8), px(6), px(8));
        row.setFocusable(true);
        row.setClickable(true);
        row.setOnClickListener(click);
        row.setBackground(tv.glassBox(current ? 0x1EFFD27A : 0x10FFFFFF, current ? 0x44FFD27A : 0x14FFFFFF, px(14)));
        LinearLayout texts = new LinearLayout(home);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = tv.dtext((current ? "✓  " : "") + title, 14.5f, current ? 0xFFFFD27A : 0xFFF5F7FF, current ? 700 : 500);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView st = tv.dtext(sub, 11.5f, 0xFF8F98AA, 500);
            st.setSingleLine(true);
            texts.addView(st);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        if (end != null) {
            row.addView(end, new LinearLayout.LayoutParams(-2, px(36)));
        }
        TvFocus.decorate(row, px(14), 1.03f);
        View endControl = end == null ? null : end.isClickable() ? end
                : (end instanceof ViewGroup && ((ViewGroup) end).getChildCount() > 0 ? ((ViewGroup) end).getChildAt(0) : null);
        if (endControl != null && endControl.isFocusable()) {
            // The star / save ring sits inside the row, where the D-pad's geometric search never looks: in this
            // right-to-left list it is reached with LEFT from the row, and RIGHT goes back.
            row.setId(View.generateViewId());
            endControl.setId(View.generateViewId());
            row.setNextFocusLeftId(endControl.getId());
            endControl.setNextFocusRightId(row.getId());
            endControl.setNextFocusLeftId(endControl.getId());
            endControl.setNextFocusUpId(row.getId());
            endControl.setNextFocusDownId(row.getId());
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = px(6);
        list.addView(row, lp);
    }

    // ================================================================ ٢ the long press on play

    /** Four buttons open on an arc above the play button: المفضلة، القارئ، السورة، الإذاعات. A tap elsewhere closes them. */
    void openRadial(View anchor) {
        closeRadial();
        radialButtons.clear();
        final FrameLayout root = tv.view;
        radial = new FrameLayout(home);
        radial.setBackgroundColor(0x99060A14);
        radial.setClickable(true);
        radial.setOnClickListener(v -> closeRadial());
        int[] a = new int[2];
        int[] r = new int[2];
        anchor.getLocationInWindow(a);
        root.getLocationInWindow(r);
        float cx = a[0] - r[0] + anchor.getWidth() / 2f;
        float cy = a[1] - r[1] + anchor.getHeight() / 2f;
        boolean fav = quran.isCurrentFavorite();
        final String[] labels = {fav ? Lang.t("إزالة من المفضلة") : Lang.t("المفضلة"), Lang.t("القارئ"), Lang.t("السورة"), Lang.t("الإذاعات")};
        final int[] glyphs = {-1, Glyphs.MIC, Glyphs.NOTE, Glyphs.SPEAKER_LOUD};
        final int[] tabs = {-1, TAB_RECITERS, TAB_SURAHS, TAB_FM};
        float[] angles = {-66f, -22f, 22f, 66f};
        float radius = px(92);
        int size = px(52);
        for (int i = 0; i < labels.length; i++) {
            final int which = i;
            double rad = Math.toRadians(angles[i]);
            // In the right-to-left layout the first button sits on the right.
            float bx = cx + (float) Math.sin(rad) * radius * (CarUi.rtl(root) ? -1f : 1f);
            float by = cy - (float) Math.cos(rad) * radius;
            FrameLayout button = new FrameLayout(home);
            button.setBackground(tv.glassBox(0xF20E1424, 0xCCF0C66E, size / 2));
            button.setClickable(true);
            button.setContentDescription(labels[i]);
            TvFocus.decorate(button, size / 2f, TvFocus.SCALE_MAX);
            radialButtons.add(button);
            if (glyphs[i] < 0) {
                TextView star = tv.dtext(fav ? "★" : "☆", 20f, 0xFFF0C66E, 700);
                star.setGravity(Gravity.CENTER);
                button.addView(star, new FrameLayout.LayoutParams(-1, -1));
            } else {
                ImageView icon = new ImageView(home);
                icon.setImageDrawable(new Glyphs(glyphs[i], 0xFFF0C66E, px(24)));
                button.addView(icon, new FrameLayout.LayoutParams(px(26), px(26), Gravity.CENTER));
            }
            button.setOnClickListener(v -> {
                closeRadial();
                if (tabs[which] < 0) {
                    boolean added = quran.toggleCurrentFavorite();
                    tv.favouriteChanged();
                    Toast.makeText(home, added ? Lang.t("تمت الإضافة إلى المفضلة ★") : Lang.t("تمت الإزالة من المفضلة"), Toast.LENGTH_SHORT).show();
                } else {
                    open(tabs[which]);
                }
            });
            // Placed by absolute left/top: a right-to-left frame would otherwise measure from the right.
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT);
            lp.leftMargin = Math.round(bx - size / 2f);
            lp.topMargin = Math.round(by - size / 2f);
            radial.addView(button, lp);
            TextView label = tv.dtext(labels[i], 11f, 0xFFF5F7FF, 700);
            label.setGravity(Gravity.CENTER);
            label.setPadding(px(8), px(2), px(8), px(2));
            label.setBackground(tv.glassBox(0xE60E1424, Color.TRANSPARENT, px(999)));
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(px(110), -2, Gravity.TOP | Gravity.LEFT);
            llp.leftMargin = Math.round(bx - px(55));
            llp.topMargin = Math.round(by + size / 2f + px(3));
            radial.addView(label, llp);
            CarUi.bloom(button, cx - bx, cy - by, i * 30L);
            CarUi.bloom(label, cx - bx, cy - by, i * 30L);
        }
        root.addView(radial, new FrameLayout.LayoutParams(-1, -1));
        if (!radialButtons.isEmpty()) {
            final View first = radialButtons.get(0);
            radial.post(first::requestFocus);
        }
    }

    /**
     * The remote inside the radial (called by the home before its own routing): LEFT / RIGHT walk the arc in its
     * visual order, OK presses, BACK closes it; nothing below the veil can take the focus meanwhile.
     */
    boolean radialKey(KeyEvent e) {
        if (radial == null) return false;
        int code = e.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) closeRadial();
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            return false; // the focused button handles OK itself
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && !radialButtons.isEmpty()) {
                int at = radialButtons.indexOf(radial.findFocus());
                boolean rtl = CarUi.rtl(tv.view);
                int step = 0;
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) step = rtl ? 1 : -1;
                else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) step = rtl ? -1 : 1;
                int to = at < 0 ? 0 : Math.max(0, Math.min(radialButtons.size() - 1, at + step));
                radialButtons.get(to).requestFocus();
            }
            return true;
        }
        return false;
    }

    boolean radialOpen() {
        return radial != null;
    }

    void closeRadial() {
        if (radial != null) {
            tv.view.removeView(radial);
            radial = null;
            radialButtons.clear();
            tv.restoreFocus();
        }
    }
}
