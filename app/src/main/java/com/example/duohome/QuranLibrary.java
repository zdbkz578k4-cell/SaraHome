package com.example.duohome;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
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
 * The Quran library with four tabs (المفضلة، الإذاعات، السور، القراء), where surahs are also saved for the road; and
 * the four buttons that open around the play button on a long press. Both belong to the home screen ({@link CarHome}).
 */
final class QuranLibrary {
    static final int TAB_FAVOURITES = 0;
    static final int TAB_RADIOS = 1;
    static final int TAB_SURAHS = 2;
    static final int TAB_RECITERS = 3;
    private static final String[] TABS = {"المفضلة", "الإذاعات", "السور", "القراء"};

    private final CarHome tv;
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

    QuranLibrary(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.quran = tv.quran;
    }

    private int px(float dp) {
        return tv.dpx(dp);
    }

    // ================================================================ ٤ the library

    void open(int startTab) {
        MenuStyle.refresh(home);
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        tab = startTab;
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(px(20), px(18), px(20), px(14));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(MenuStyle.c(0xF5101829));
        panelBg.setCornerRadius(px(22));
        panelBg.setStroke(Math.max(2, px(1.5f)), MenuStyle.c(0x55FFD27A));
        root.setBackground(panelBg);

        TextView hdr = tv.dtext(L10n.t("القرآن الكريم · المكتبة"), 17, MenuStyle.c(0xFFFFD27A), 700);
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
            TextView t = tv.dtext(TABS[i], 14f, MenuStyle.c(0xFFB0BDD6), 700);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, px(8), 0, px(10));
            t.setFocusable(true);
            t.setClickable(true);
            t.setOnClickListener(v -> selectTab(which, true));
            tabViews.add(t);
            tabRow.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        tabStage.addView(tabRow, new FrameLayout.LayoutParams(-1, -2));
        indicator = new View(home);
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(MenuStyle.c(0xFFFFD27A));
        bar.setCornerRadius(px(2));
        indicator.setBackground(bar);
        tabStage.addView(indicator, new FrameLayout.LayoutParams(px(40), px(3), Gravity.BOTTOM | Gravity.START));
        root.addView(tabStage, new LinearLayout.LayoutParams(-1, -2));

        View sep = new View(home);
        sep.setBackgroundColor(MenuStyle.c(0x28FFD27A));
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        sepLp.bottomMargin = px(8);
        root.addView(sep, sepLp);

        listScroll = new ScrollView(home);
        list = new LinearLayout(home);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(L10n.dir());
        list.setPadding(px(2), px(2), px(2), px(2));
        listScroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        root.addView(listScroll, new LinearLayout.LayoutParams(-1, px(300)));

        TextView close = tv.dtext(L10n.t("إغلاق"), 13.5f, MenuStyle.c(0xFFB0BDD6), 600);
        close.setGravity(Gravity.CENTER);
        close.setPadding(px(22), px(9), px(22), px(9));
        close.setFocusable(true);
        close.setClickable(true);
        close.setBackground(tv.glassBox(MenuStyle.c(0x14FFFFFF), Color.TRANSPARENT, px(12)));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.topMargin = px(10);
        cLp.gravity = Gravity.END;
        root.addView(close, cLp);

        dialog = new AlertDialog.Builder(home).setView(root).create();
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> rings.clear());
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(px(760), WindowManager.LayoutParams.WRAP_CONTENT);
        }
        tabRow.post(() -> selectTab(tab, false));
    }

    private void selectTab(int which, boolean animate) {
        tab = which;
        for (int i = 0; i < tabViews.size(); i++) {
            tabViews.get(i).setTextColor(i == which ? MenuStyle.c(0xFFFFD27A) : MenuStyle.c(0xFFB0BDD6));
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
        } else if (tab == TAB_RADIOS) {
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
        } else if (tab == TAB_SURAHS) {
            QuranTvPlayer.Reciter reciter = quran.currentReciter();
            TextView note = tv.dtext(L10n.t("بصوت ") + reciter.name + L10n.t(" · ↓ لحفظ السورة في العلبة للطريق"), 11.5f, MenuStyle.c(0xFF8F98AA), 600);
            note.setPadding(px(10), 0, px(10), px(6));
            list.addView(note);
            for (int i = 1; i <= 114; i++) {
                final int surah = i;
                boolean current = quran.mode() == QuranTvPlayer.MODE_SURAH && quran.surahNumber() == i;
                addRow(home.localDigits(i) + L10n.t(". سورة ") + QuranTvPlayer.surah(i - 1), null, current, v -> {
                    dialog.dismiss();
                    quran.selectSurah(surah, true);
                }, saveRingFor(reciter.server, surah));
            }
        } else {
            List<QuranTvPlayer.Reciter> reciters = quran.reciters();
            for (int i = 0; i < reciters.size(); i++) {
                final int idx = i;
                final QuranTvPlayer.Reciter r = reciters.get(i);
                boolean current = quran.mode() == QuranTvPlayer.MODE_SURAH && quran.reciterIndex() == i;
                addRow(r.name, null, current, v -> {
                    dialog.dismiss();
                    quran.selectReciter(idx, true);
                }, starFor(() -> quran.isReciterFavorite(r), () -> quran.toggleReciterFavorite(r)));
            }
        }
    }

    private void fillFavourites() {
        final boolean fav = quran.isCurrentFavorite();
        addRow(fav ? L10n.t("★ إزالة الحالي من المفضلة") : L10n.t("☆ إضافة الحالي إلى المفضلة"), quran.currentTitle(), false, v -> {
            boolean added = quran.toggleCurrentFavorite();
            tv.favouriteChanged();
            L10n.toast(home, added ? L10n.t("تمت الإضافة إلى المفضلة ★") : L10n.t("تمت الإزالة من المفضلة"), Toast.LENGTH_SHORT).show();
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
        List<QuranTvPlayer.Reciter> reciters = quran.reciters();
        for (int i = 0; i < reciters.size(); i++) {
            if (!quran.isReciterFavorite(reciters.get(i))) continue;
            final int idx = i;
            addRow("★ " + reciters.get(i).name, L10n.t("سورة ") + QuranTvPlayer.surah(quran.surahNumber() - 1), false, v -> {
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
            addRow(L10n.t("↓ سورة ") + QuranTvPlayer.surah(i - 1), L10n.t("محفوظة للطريق · ") + reciter.name, false, v -> {
                dialog.dismiss();
                quran.selectSurah(surah, true);
            }, null);
            shown++;
        }
        if (shown == 0) {
            TextView hint = tv.dtext(L10n.t("لا مفضلة بعد. النجمة بجانب كل إذاعة وقارئ تضيفه، والسهم بجانب كل سورة يحفظها في العلبة للطريق."),
                    12.5f, MenuStyle.c(0xFF8F98AA), 600);
            hint.setPadding(px(12), px(14), px(12), px(8));
            list.addView(hint);
        }
    }

    interface Check {
        boolean on();
    }

    /** A star at the end of a row: one tap adds or removes the favourite, with one beat. */
    private View starFor(final Check isOn, final Runnable toggle) {
        final TextView star = tv.dtext(isOn.on() ? "★" : "☆", 18f, MenuStyle.c(0xFFFFD27A), 700);
        star.setGravity(Gravity.CENTER);
        star.setPadding(px(12), 0, px(12), 0);
        star.setClickable(true);
        star.setOnClickListener(v -> {
            toggle.run();
            star.setText(isOn.on() ? "★" : "☆");
            CarUi.pulse(star);
            tv.favouriteChanged();
        });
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
        ring.setContentDescription(L10n.t("حفظ السورة للطريق"));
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
                    L10n.toast(home, L10n.t("تعذّر حفظ سورة ") + QuranTvPlayer.surah(surah - 1), Toast.LENGTH_SHORT).show();
                }
            })));
        });
        ring.setOnLongClickListener(v -> {
            if (SurahDownloads.saved(home, server, surah) && SurahDownloads.delete(home, server, surah)) {
                ring.setState(-2);
                L10n.toast(home, L10n.t("حُذفت سورة ") + QuranTvPlayer.surah(surah - 1) + L10n.t(" من العلبة"), Toast.LENGTH_SHORT).show();
            }
            return true;
        });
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
        row.setBackground(tv.glassBox(current ? MenuStyle.c(0x1EFFD27A) : MenuStyle.c(0x10FFFFFF), current ? MenuStyle.c(0x44FFD27A) : MenuStyle.c(0x14FFFFFF), px(14)));
        LinearLayout texts = new LinearLayout(home);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = tv.dtext((current ? "✓  " : "") + title, 14.5f, current ? MenuStyle.c(0xFFFFD27A) : MenuStyle.c(0xFFF5F7FF), current ? 700 : 500);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView st = tv.dtext(sub, 11.5f, MenuStyle.c(0xFF8F98AA), 500);
            st.setSingleLine(true);
            texts.addView(st);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        if (end != null) {
            row.addView(end, new LinearLayout.LayoutParams(-2, px(36)));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = px(6);
        list.addView(row, lp);
    }

    // ================================================================ ٢ the long press on play

    /** Four buttons open on an arc above the play button: المفضلة، القارئ، السورة، الإذاعات. A tap elsewhere closes them. */
    void openRadial(View anchor) {
        closeRadial();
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
        final String[] labels = {fav ? L10n.t("إزالة من المفضلة") : L10n.t("المفضلة"), L10n.t("القارئ"), L10n.t("السورة"), L10n.t("الإذاعات")};
        final int[] glyphs = {-1, Glyphs.MIC, Glyphs.NOTE, Glyphs.SPEAKER_LOUD};
        final int[] tabs = {-1, TAB_RECITERS, TAB_SURAHS, TAB_RADIOS};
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
                    L10n.toast(home, added ? L10n.t("تمت الإضافة إلى المفضلة ★") : L10n.t("تمت الإزالة من المفضلة"), Toast.LENGTH_SHORT).show();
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
    }

    boolean radialOpen() {
        return radial != null;
    }

    void closeRadial() {
        if (radial != null) {
            tv.view.removeView(radial);
            radial = null;
        }
    }
}
