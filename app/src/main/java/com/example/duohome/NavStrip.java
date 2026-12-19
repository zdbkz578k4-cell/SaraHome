package com.example.duohome;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 5.4.0-car: the top of the start card while OsmAnd guides (the approved mockup «SmartTube مثبت داخل البطاقة ·
 * مع الملاحة»): the next turn's arrow, how far it is and the street after it; the arrival time and what is left
 * on the other side. A touch brings OsmAnd to the front. While OsmAnd has not yet allowed the bridge, a slim
 * line asks for it instead.
 */
final class NavStrip {

    private final HomeActivity home;
    private final OsmAndLink link;
    private float u;
    private boolean day;
    private int ink, sub;

    private LinearLayout box;
    private LinearLayout strip;
    private ImageView arrow;
    private TextView far, street, arrival, left;
    private LinearLayout endCol;
    private TextView allow;
    private int shownIcon = -1;

    NavStrip(HomeActivity home, OsmAndLink link) {
        this.home = home;
        this.link = link;
    }

    private int px(float units) {
        return Math.round(units * u);
    }

    View build(float u, boolean day, int ink, int sub) {
        this.u = u;
        this.day = day;
        this.ink = ink;
        this.sub = sub;
        shownIcon = -1;
        box = new LinearLayout(home);
        box.setOrientation(LinearLayout.VERTICAL);

        strip = new LinearLayout(home);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(px(14), px(12), px(16), px(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(day ? 0xFFE3F1F6 : 0x2638BDF8);
        bg.setCornerRadius(px(22));
        strip.setBackground(bg);
        arrow = new ImageView(home);
        arrow.setScaleType(ImageView.ScaleType.FIT_CENTER);
        strip.addView(arrow, new LinearLayout.LayoutParams(px(46), px(46)));

        LinearLayout mid = new LinearLayout(home);
        mid.setOrientation(LinearLayout.VERTICAL);
        far = text(30, ink, true);
        mid.addView(far, new LinearLayout.LayoutParams(-2, -2));
        street = text(14, sub, false);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-1, -2);
        stl.topMargin = px(4);
        mid.addView(street, stl);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -2, 1f);
        ml.setMarginStart(px(12));
        strip.addView(mid, ml);

        endCol = new LinearLayout(home);
        endCol.setOrientation(LinearLayout.VERTICAL);
        endCol.setGravity(Gravity.END);
        arrival = text(15, ink, true);
        endCol.addView(arrival, new LinearLayout.LayoutParams(-2, -2));
        left = text(13, sub, false);
        LinearLayout.LayoutParams lfl = new LinearLayout.LayoutParams(-2, -2);
        lfl.topMargin = px(6);
        endCol.addView(left, lfl);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-2, -2);
        el.setMarginStart(px(10));
        strip.addView(endCol, el);
        strip.setContentDescription(L10n.t("الملاحة"));
        strip.setClickable(true);
        strip.setOnClickListener(v -> {
            CarUi.squash(v);
            link.openOsmAnd();
        });
        box.addView(strip, new LinearLayout.LayoutParams(-1, -2));

        allow = text(13, day ? 0xFF0E7490 : 0xFF67E8F9, true);
        allow.setText(L10n.t("اسمح في OsmAnd ليظهر المنعطف التالي هنا"));
        allow.setGravity(Gravity.CENTER);
        allow.setPadding(px(12), px(8), px(12), px(8));
        GradientDrawable ab = new GradientDrawable();
        ab.setColor(day ? 0xFFE3F1F6 : 0x2638BDF8);
        ab.setCornerRadius(px(999));
        allow.setBackground(ab);
        allow.setContentDescription(L10n.t("السماح في OsmAnd"));
        allow.setClickable(true);
        allow.setOnClickListener(v -> {
            CarUi.squash(v);
            link.allow();
        });
        box.addView(allow, new LinearLayout.LayoutParams(-1, -2));
        update();
        return box;
    }

    private TextView text(float size, int color, boolean bold) {
        TextView t = new TextView(home);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextDirection(L10n.textDir());
        return t;
    }

    /** Shows OsmAnd's last word; true while it guides (the card then hides its clock row). */
    boolean update() {
        if (box == null) return false;
        OsmAndLink.Turn t = link.turn();
        boolean guiding = t != null;
        strip.setVisibility(guiding ? View.VISIBLE : View.GONE);
        allow.setVisibility(!guiding && link.state() == OsmAndLink.NOT_ALLOWED ? View.VISIBLE : View.GONE);
        box.setVisibility(strip.getVisibility() == View.VISIBLE || allow.getVisibility() == View.VISIBLE
                ? View.VISIBLE : View.GONE);
        if (!guiding) return false;

        int icon = icon(t.type);
        if (icon != shownIcon) {
            arrow.setImageDrawable(new DeckIcon(home, icon, day ? 0xFF0E7490 : 0xFF67E8F9, px(46)));
            shownIcon = icon;
        }
        if (t.type == OsmAndLink.OFFR) {
            far.setText(L10n.t("خارج المسار"));
            street.setText(L10n.t("يُعاد حساب الطريق"));
        } else if (t.type <= 0 || t.distance <= 0) {
            far.setText(meters(t.leftDistance));
            street.setText(L10n.t("إلى الوجهة"));
        } else {
            far.setText(meters(t.distance));
            street.setText(after(t));
        }
        boolean rest = t.leftTime > 0 || t.leftDistance > 0;
        endCol.setVisibility(rest ? View.VISIBLE : View.GONE);
        if (rest) {
            long at = System.currentTimeMillis() + t.leftTime * 1000L;
            String clock = L10n.local(new SimpleDateFormat("h:mm", Locale.US).format(new Date(at)));
            arrival.setText(L10n.t("الوصول") + " " + clock);
            left.setText(minutes(t.leftTime) + " · " + meters(t.leftDistance));
        }
        return true;
    }

    /** What comes after the turn: the street when OsmAnd knows it, else the turn in words. */
    private static String after(OsmAndLink.Turn t) {
        boolean round = t.type == OsmAndLink.RNDB || t.type == OsmAndLink.RNLB;
        if (round && t.exit > 0) {
            String exit = L10n.t("المخرج") + " " + t.exit;
            return t.street != null ? exit + " · " + L10n.t("إلى") + " " + t.street : L10n.t("الدوّار") + " · " + exit;
        }
        if (t.street != null) return L10n.t("إلى") + " " + t.street;
        switch (t.type) {
            case OsmAndLink.TL: return L10n.t("انعطف يسارًا");
            case OsmAndLink.TSLL: return L10n.t("انعطف قليلًا لليسار");
            case OsmAndLink.TSHL: return L10n.t("انعطف بحدة لليسار");
            case OsmAndLink.TR: return L10n.t("انعطف يمينًا");
            case OsmAndLink.TSLR: return L10n.t("انعطف قليلًا لليمين");
            case OsmAndLink.TSHR: return L10n.t("انعطف بحدة لليمين");
            case OsmAndLink.KL: return L10n.t("ابقَ يسارًا");
            case OsmAndLink.KR: return L10n.t("ابقَ يمينًا");
            case OsmAndLink.TU:
            case OsmAndLink.TRU: return L10n.t("استدر");
            case OsmAndLink.RNDB:
            case OsmAndLink.RNLB: return L10n.t("الدوّار");
            default: return L10n.t("استمر");
        }
    }

    private static int icon(int type) {
        switch (type) {
            case OsmAndLink.TL: return DeckIcon.T_LEFT;
            case OsmAndLink.TSLL: return DeckIcon.T_SLIGHT_LEFT;
            case OsmAndLink.TSHL: return DeckIcon.T_SHARP_LEFT;
            case OsmAndLink.TR: return DeckIcon.T_RIGHT;
            case OsmAndLink.TSLR: return DeckIcon.T_SLIGHT_RIGHT;
            case OsmAndLink.TSHR: return DeckIcon.T_SHARP_RIGHT;
            case OsmAndLink.KL: return DeckIcon.T_KEEP_LEFT;
            case OsmAndLink.KR: return DeckIcon.T_KEEP_RIGHT;
            case OsmAndLink.TU: return DeckIcon.T_U_LEFT;
            case OsmAndLink.TRU: return DeckIcon.T_U_RIGHT;
            case OsmAndLink.OFFR: return DeckIcon.T_OFF_ROUTE;
            case OsmAndLink.RNDB: return DeckIcon.T_ROUND_RIGHT;
            case OsmAndLink.RNLB: return DeckIcon.T_ROUND_LEFT;
            default: return DeckIcon.T_STRAIGHT;
        }
    }

    /** The units in the home's language (not through L10n: «م» is also the clock's «PM»). */
    private static String unit(String ar, String en) {
        return L10n.isEnglish() ? en : ar;
    }

    /** 350 م, 1.2 كم, 14 كم. */
    private static String meters(int m) {
        if (m < 1000) {
            int r = m < 100 ? Math.round(m / 10f) * 10 : Math.round(m / 50f) * 50;
            return r + " " + unit("م", "m");
        }
        if (m < 10_000) {
            String km = String.format(Locale.US, "%.1f", m / 1000f);
            if (km.endsWith(".0")) km = km.substring(0, km.length() - 2);
            return km + " " + unit("كم", "km");
        }
        return Math.round(m / 1000f) + " " + unit("كم", "km");
    }

    /** 22 د, 1 س 05 د. */
    private static String minutes(int seconds) {
        int m = Math.max(1, Math.round(seconds / 60f));
        if (m < 60) return m + " " + unit("د", "min");
        return m / 60 + " " + unit("س", "h") + " " + String.format(Locale.US, "%02d", m % 60) + " " + unit("د", "min");
    }
}
