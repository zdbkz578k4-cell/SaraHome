package com.example.duohome;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 4.9.0-car: «الودجتات». A page of widgets from the apps on the box (a calendar, a music player, the weather of
 * another app ...), two in a row, each as tall as the widget asks. «＋ أضف ودجت» lists every widget the apps offer;
 * Android asks once to let Sara Home show it, and the widget's own settings open when it has some. A long press on a
 * widget offers to remove it. Kept under "widget_ids".
 */
final class Widgets {
    private static final String PREF_IDS = "widget_ids";
    private static final int HOST_ID = 4096;
    static final int REQ_BIND = 4101;
    static final int REQ_CONFIGURE = 4102;

    private final CarHome tv;
    private AppWidgetHost host;
    private AppWidgetManager manager;
    private FrameLayout page;
    private LinearLayout grid;
    private int pendingId = -1;

    Widgets(CarHome tv) {
        this.tv = tv;
    }

    private boolean ready() {
        if (host != null) return true;
        try {
            manager = AppWidgetManager.getInstance(tv.home);
            host = new AppWidgetHost(tv.home, HOST_ID);
            return manager != null;
        } catch (Exception e) {
            Net.warn("widgets", e);
            return false;
        }
    }

    void resume() {
        if (page != null && ready()) {
            try { host.startListening(); } catch (Exception ignored) { }
        }
    }

    void pause() {
        if (host != null) {
            try { host.stopListening(); } catch (Exception ignored) { }
        }
    }

    boolean showing() {
        return page != null;
    }

    private List<Integer> ids() {
        List<Integer> out = new ArrayList<>();
        for (String s : tv.home.prefs.getString(PREF_IDS, "").split(",")) {
            try {
                if (!s.isEmpty()) out.add(Integer.parseInt(s));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private void saveIds(List<Integer> ids) {
        StringBuilder s = new StringBuilder();
        for (int id : ids) {
            if (s.length() > 0) s.append(',');
            s.append(id);
        }
        tv.home.prefs.edit().putString(PREF_IDS, s.toString()).apply();
    }

    private int px(float v) {
        int w = tv.view.getWidth(), h = tv.view.getHeight();
        float u = w > 0 && h > 0 ? Math.min(w / 1280f, h / 720f) : 1f;
        return Math.round(v * u);
    }

    // ---------------------------------------------------------------- the page

    void open() {
        if (!ready()) {
            L10n.toast(tv.home, L10n.t("الودجتات غير متاحة في هذه العلبة"), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (page != null) close();
        boolean light = tv.theme.light;
        page = new FrameLayout(tv.home);
        page.setBackgroundColor(light ? 0xF2F3F6FA : 0xF20B3B5C);
        page.setClickable(true);
        page.setLayoutDirection(L10n.dir());
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(28), px(22), px(28), px(20));
        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(L10n.t("الودجتات"), 28, light ? 0xFF0F172A : 0xFFFFFFFF, true);
        title.setGravity(Gravity.START);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(pill(L10n.t("＋ أضف ودجت"), true, v -> pick()), new LinearLayout.LayoutParams(-2, px(56)));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, px(56));
        cl.setMarginStart(px(12));
        head.addView(pill(L10n.t("إغلاق"), false, v -> close()), cl);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(tv.home);
        grid = new LinearLayout(tv.home);
        grid.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(grid, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1f);
        sl.topMargin = px(16);
        col.addView(scroll, sl);
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
        tv.view.addView(page, new FrameLayout.LayoutParams(-1, -1));
        SaraMotion.openFrom(page);
        page.setElevation(px(20));
        try { host.startListening(); } catch (Exception ignored) { }
        fill();
    }

    void close() {
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
        grid = null;
        pause();
    }

    private void fill() {
        if (grid == null) return;
        grid.removeAllViews();
        List<Integer> ids = ids();
        boolean light = tv.theme.light;
        if (ids.isEmpty()) {
            TextView empty = label(L10n.t("لا ودجتات بعد. المس «＋ أضف ودجت» واختر من تطبيقاتك: تقويم، موسيقى، طقس…"), 20,
                    light ? 0xFF64748B : 0xFF9CC3D5, false);
            empty.setPadding(0, px(80), 0, 0);
            grid.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < ids.size(); i++) {
            final int id = ids.get(i);
            AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
            if (info == null) continue;
            if (row == null || row.getChildCount() >= 2) {
                row = new LinearLayout(tv.home);
                row.setBaselineAligned(false);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (grid.getChildCount() > 0) rl.topMargin = px(14);
                grid.addView(row, rl);
            }
            FrameLayout card = new FrameLayout(tv.home);
            GradientDrawable g = new GradientDrawable();
            g.setColor(light ? 0xEBFFFFFF : 0xE0061E2F);
            g.setCornerRadius(px(24));
            g.setStroke(Math.max(1, px(1)), light ? 0x1A0F172A : 0x17FFFFFF);
            card.setBackground(g);
            card.setPadding(px(10), px(10), px(10), px(10));
            card.setClipToOutline(true);
            try {
                AppWidgetHostView hv = host.createView(tv.home, id, info);
                hv.setAppWidget(id, info);
                card.addView(hv, new FrameLayout.LayoutParams(-1, -1));
                hv.setOnLongClickListener(v -> {
                    askRemove(id, info);
                    return true;
                });
            } catch (Exception e) {
                Net.warn("widget view", e);
                card.addView(label(L10n.t("تعذّر عرض الودجت"), 16, 0xFF9AA6BD, false));
            }
            card.setOnLongClickListener(v -> {
                askRemove(id, info);
                return true;
            });
            int h = Math.max(px(180), Math.min(px(460), Math.round(info.minHeight * 1.4f)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, h, 1f);
            if (row.getChildCount() > 0) lp.setMarginStart(px(14));
            row.addView(card, lp);
        }
        if (row != null && row.getChildCount() == 1) row.addView(new View(tv.home), new LinearLayout.LayoutParams(0, 1, 1f));
    }

    private void askRemove(int id, AppWidgetProviderInfo info) {
        String name = info.loadLabel(tv.home.getPackageManager());
        tv.showListDialog(name, new String[]{L10n.t("إزالة الودجت"), L10n.t("رجوع")}, -1, L10n.t("إغلاق"), null, w -> {
            if (w != 0) return;
            List<Integer> ids = ids();
            ids.remove(Integer.valueOf(id));
            saveIds(ids);
            try { host.deleteAppWidgetId(id); } catch (Exception ignored) { }
            fill();
        });
    }

    // ---------------------------------------------------------------- adding one

    private void pick() {
        final List<AppWidgetProviderInfo> all = new ArrayList<>(manager.getInstalledProviders());
        if (all.isEmpty()) {
            L10n.toast(tv.home, L10n.t("لا تطبيق في العلبة يقدّم ودجت"), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        final android.content.pm.PackageManager pm = tv.home.getPackageManager();
        Collections.sort(all, (a, b) -> label(a, pm).compareToIgnoreCase(label(b, pm)));
        String[] rows = new String[all.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = label(all.get(i), pm);
        tv.showListDialog(L10n.t("اختر ودجت"), rows, -1, L10n.t("إلغاء"), null, w -> {
            if (w < 0 || w >= all.size()) return;
            AppWidgetProviderInfo info = all.get(w);
            int id = host.allocateAppWidgetId();
            pendingId = id;
            boolean bound = false;
            try {
                bound = manager.bindAppWidgetIdIfAllowed(id, info.provider);
            } catch (Exception ignored) {
            }
            if (bound) {
                configure(id);
            } else {
                Intent i = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
                i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
                try {
                    tv.home.startActivityForResult(i, REQ_BIND);
                } catch (Exception e) {
                    host.deleteAppWidgetId(id);
                    pendingId = -1;
                    L10n.toast(tv.home, L10n.t("لم تسمح العلبة بإضافة الودجت"), android.widget.Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private static String label(AppWidgetProviderInfo info, android.content.pm.PackageManager pm) {
        String w = info.loadLabel(pm);
        String app;
        try {
            app = pm.getApplicationLabel(pm.getApplicationInfo(info.provider.getPackageName(), 0)).toString();
        } catch (Exception e) {
            app = info.provider.getPackageName();
        }
        return w == null || w.equals(app) ? app : app + " · " + w;
    }

    private void configure(int id) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info != null && info.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(tv.home, id, 0, REQ_CONFIGURE, null);
                return;
            } catch (Exception e) {
                Net.warn("widget configure", e);
            }
        }
        added(id);
    }

    private void added(int id) {
        pendingId = -1;
        List<Integer> ids = ids();
        if (!ids.contains(id)) ids.add(id);
        saveIds(ids);
        if (page == null) open();
        else fill();
    }

    /** From HomeActivity.onActivityResult. */
    boolean result(int request, int code) {
        if (request != REQ_BIND && request != REQ_CONFIGURE) return false;
        int id = pendingId;
        if (id < 0) return true;
        if (code != Activity.RESULT_OK) {
            try { host.deleteAppWidgetId(id); } catch (Exception ignored) { }
            pendingId = -1;
            return true;
        }
        if (request == REQ_BIND) configure(id);
        else added(id);
        return true;
    }

    private TextView label(String s, float size, int color, boolean bold) {
        TextView t = new TextView(tv.home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private TextView pill(String s, boolean strong, View.OnClickListener click) {
        boolean light = tv.theme.light;
        TextView t = label(s, 19, strong ? (light ? 0xFFFFFFFF : 0xFF06283A) : (light ? 0xFF0F172A : 0xFFFFFFFF), true);
        t.setPadding(px(24), 0, px(24), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(strong ? (light ? 0xFF2563EB : 0xFF22D3EE) : (light ? 0x14000000 : 0x1AFFFFFF));
        g.setCornerRadius(px(999));
        t.setBackground(g);
        t.setClickable(true);
        t.setOnClickListener(click);
        CarUi.pressable(t, px(999));
        return t;
    }
}
