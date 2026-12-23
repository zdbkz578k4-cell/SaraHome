package com.example.duohome;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/**
 * 5.4.0-car: «كل التطبيقات» as a full page: the apps in the bottom bar, in its order, then the rest. A tap opens the
 * app; a long press opens a small menu on it: make it the first, its information, uninstall (not for the box's own
 * apps) or hide it.
 */
final class AppsPage {
    private static final int COLUMNS = 8;

    private final CarHome tv;
    private final PageKit kit;
    private FrameLayout page;
    private FrameLayout menu;
    private View held;

    AppsPage(CarHome tv) {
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
        if (tv.home.tvDialog != null && tv.home.tvDialog.isShowing()) {
            try { tv.home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        if (page != null) close();
        page = kit.page();
        build();
        kit.show(page);
    }

    void close() {
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
        menu = null;
        held = null;
    }

    /** Back: the menu first, then the page. */
    void back() {
        if (menu != null) closeMenu();
        else close();
    }

    /** The box's apps changed (one hidden, uninstalled, moved): the page is laid again. */
    void refresh() {
        if (page == null) return;
        page.removeAllViews();
        menu = null;
        held = null;
        build();
    }

    private void build() {
        List<HomeActivity.AppEntry> all = tv.orderedApps();
        List<String> docked = tv.deck != null ? tv.deck.docked : new ArrayList<>();
        List<HomeActivity.AppEntry> bar = new ArrayList<>(), rest = new ArrayList<>();
        for (HomeActivity.AppEntry e : all) {
            if (docked.contains(e.key)) bar.add(e);
            else rest.add(e);
        }
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(22), px(24), px(20));
        PageKit.shadows(col);
        col.addView(kit.head(DeckIcon.APPS, 0xFF60A5FA, 0xFF2563EB, L10n.t("كل التطبيقات"),
                String.valueOf(all.size()), PageKit.BLUE, this::close), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout panel = kit.panelBox();
        ScrollView scroll = new ScrollView(tv.home);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(tv.home);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, px(4), 0, px(8));
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        if (!bar.isEmpty()) {
            list.addView(kit.section(L10n.t("في الشريط السفلي"), bar.size(), PageKit.BLUE, L10n.t("بترتيبها في الشريط")),
                    new LinearLayout.LayoutParams(-1, -2));
            grid(list, bar);
        }
        if (!rest.isEmpty()) {
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
            sl.topMargin = bar.isEmpty() ? 0 : px(24);
            list.addView(kit.section(L10n.t("بقية التطبيقات"), rest.size(), PageKit.BLUE, null), sl);
            grid(list, rest);
        }
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        kit.hint(panel, DeckIcon.TOUCH, L10n.t("ضغطة طويلة على تطبيق: اجعله الأول، أو معلوماته، أو إخفاؤه"));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, 0, 1f);
        pl.topMargin = px(16);
        col.addView(panel, pl);
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
    }

    private void grid(LinearLayout list, List<HomeActivity.AppEntry> apps) {
        LinearLayout row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(tv.home);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = px(i == 0 ? 12 : 8);
                list.addView(row, lp);
            }
            row.addView(cell(apps.get(i)), new LinearLayout.LayoutParams(0, -2, 1f));
        }
        if (row != null) {
            for (int i = apps.size() % COLUMNS; i > 0 && i < COLUMNS; i++) {
                row.addView(new View(tv.home), new LinearLayout.LayoutParams(0, 1, 1f));
            }
        }
    }

    private View cell(final HomeActivity.AppEntry e) {
        FrameLayout cell = new FrameLayout(tv.home);
        LinearLayout box = new LinearLayout(tv.home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(px(8), px(10), px(8), px(10));
        ImageView ic = new ImageView(tv.home);
        ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ic.setImageDrawable(icon(e));
        box.addView(ic, new LinearLayout.LayoutParams(px(76), px(76)));
        TextView name = kit.label(e.label, 16, kit.ink(), true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setMaxWidth(px(120));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.topMargin = px(10);
        box.addView(name, nl);
        box.setClickable(true);
        box.setLongClickable(true);
        box.setContentDescription(e.label);
        box.setOnClickListener(v -> {
            close();
            tv.home.launch(e, v);
        });
        box.setOnLongClickListener(v -> {
            openMenu(e, v);
            return true;
        });
        CarUi.pressable(box, px(22));
        cell.addView(box, new FrameLayout.LayoutParams(px(140), -2, Gravity.CENTER_HORIZONTAL));
        return cell;
    }

    private Drawable icon(HomeActivity.AppEntry e) {
        Drawable d = tv.home.shownIcon(e);
        return d != null ? d : e.icon;
    }

    // ---------------------------------------------------------------- the long press

    private void openMenu(final HomeActivity.AppEntry e, View box) {
        closeMenu();
        boolean day = kit.light();
        held = box;
        GradientDrawable mark = PageKit.round(day ? 0xFFF1F5F9 : 0x1AFFFFFF, px(22));
        mark.setStroke(Math.max(2, px(2)), day ? 0x800891B2 : 0x8067E8F9);
        box.setBackground(mark);

        menu = new FrameLayout(tv.home);
        menu.setClickable(true);
        menu.setOnClickListener(v -> closeMenu());
        LinearLayout card = new LinearLayout(tv.home);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(L10n.dir());
        card.setPadding(0, px(6), 0, px(8));
        card.setBackground(PageKit.round(day ? 0xFFFFFFFF : 0xFF0A2A40, px(22)));
        card.setElevation(px(14));
        card.setClickable(true);

        LinearLayout top = new LinearLayout(tv.home);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(px(18), px(10), px(18), px(12));
        ImageView ic = new ImageView(tv.home);
        ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ic.setImageDrawable(icon(e));
        top.addView(ic, new LinearLayout.LayoutParams(px(34), px(34)));
        TextView name = kit.label(e.label, 18, kit.ink(), true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(12));
        top.addView(name, nl);
        card.addView(top, new LinearLayout.LayoutParams(-1, -2));
        View rule = new View(tv.home);
        rule.setBackgroundColor(kit.line());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        rl.setMarginStart(px(8));
        rl.setMarginEnd(px(8));
        rl.bottomMargin = px(4);
        card.addView(rule, rl);

        int cyan = day ? 0xFF0891B2 : 0xFF67E8F9, red = day ? 0xFFE11D48 : 0xFFFDA4AF;
        item(card, DeckIcon.TOP, cyan, kit.ink(), L10n.t("اجعله الأول"), () -> {
            closeMenu();
            tv.moveAppFirst(e);
            L10n.toast(tv.home, L10n.t("صار «") + e.label + L10n.t("» أول التطبيقات"), Toast.LENGTH_SHORT).show();
        });
        item(card, DeckIcon.INFO, cyan, kit.ink(), L10n.t("معلومات التطبيق"), () -> {
            closeMenu();
            tv.home.tvAppInfo(e);
        });
        if (!e.system) {
            item(card, DeckIcon.TRASH, red, red, L10n.t("إلغاء التثبيت"), () -> {
                closeMenu();
                CarUi.swipeDialog(tv.home, L10n.t("إلغاء تثبيت ") + e.label,
                        L10n.t("يُحذف التطبيق من العلبة. اسحب حتى النهاية للمتابعة، ثم يطلب أندرويد تأكيده."),
                        L10n.t("اسحب لإلغاء التثبيت"), () -> tv.home.tvUninstall(e));
            });
        }
        item(card, DeckIcon.HIDE, red, red, L10n.t("إخفاء من القائمة"), () -> {
            closeMenu();
            tv.home.tvHide(e);
        });

        // Under the app, its start side lined up with the app's, kept inside the page.
        int w = px(290);
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = card.getMeasuredHeight();
        int[] at = new int[2], origin = new int[2];
        box.getLocationInWindow(at);
        page.getLocationInWindow(origin);
        int bx = at[0] - origin[0], by = at[1] - origin[1];
        boolean rtl = CarUi.rtl(page);
        int x = rtl ? bx + box.getWidth() - w : bx;
        int y = by + px(62);
        int pad = px(12);
        x = Math.max(pad, Math.min(x, page.getWidth() - w - pad));
        if (y + h > page.getHeight() - pad) y = Math.max(pad, by + px(14) - h);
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
        t.setOnClickListener(v -> action.run());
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
}
