package com.example.duohome;

import android.graphics.drawable.Drawable;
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
 * 5.4.0-car: the way's strip on the start card (the approved mockups «SmartTube مثبت داخل البطاقة · مع الملاحة» and
 * «التنقل من الخلفية»). While something guides: the next turn's arrow, how far it is and the street after it; the
 * arrival time and what is left on the other side.
 *
 * Three things guide: the home's own way to a place touched on the map or found by its name (NavGuide), Google Maps
 * (5.9.0-car, the approved mockup «منعطف خرائط قوقل في بطاقتك»; GoogleMaps.Way) and OsmAnd through its bridge. The home's
 * own comes first: the place with «ابدأ» and «إلغاء», then the turns; a touch on them offers to end the guidance or to
 * see the whole way. Both can hand the place to Google Maps, which knows the traffic (the approved mockup «افتح في خرائط
 * قوقل»); the home's own guidance ends there. A touch on the turns of another app brings that app to the front. While
 * its turns are not yet allowed here, a slim line asks for them instead.
 */
final class NavStrip {

    private final HomeActivity home;
    private final OsmAndLink link;
    /** The map behind the home, or null where there is none. */
    private final MapBackdrop map;
    private float u;
    private boolean day;
    private int ink, sub;
    /** The colour under the way's words. */
    private int ground;

    private LinearLayout box;
    private LinearLayout strip;
    private ImageView arrow;
    private TextView far, street, arrival, left;
    private LinearLayout endCol;
    /** Google's own words for the turn, on a line of their own, and under them whose they are. */
    private TextView road;
    private View from;
    private boolean googleGuides;
    private TextView allow;
    private int shownIcon = -1;
    /** The next turn now, or null while nothing guides. */
    private Turn turn;
    // The place touched on the map, before the guidance starts and when it ends.
    private LinearLayout place, placeButtons;
    private TextView placeName, placeNote, go;
    // Under the turns, for a while after a touch on them.
    private LinearLayout more;
    /** «افتح في خرائط قوقل» on the place's card and under the turns; only where Google Maps is on the box. */
    private View googlePlace, googleTurns;
    private boolean google;
    private int lastState = -1;
    private final Runnable resized;
    private static final long MORE_MS = 7000L;
    private final Runnable less = () -> {
        if (more != null) showMore(false);
    };

    /** {@code resized}: told when the strip became taller or shorter by a touch ({@link #rows()}). */
    NavStrip(HomeActivity home, OsmAndLink link, MapBackdrop map, Runnable resized) {
        this.resized = resized;
        this.home = home;
        this.link = link;
        this.map = map;
    }

    private int px(float units) {
        return Math.round(units * u);
    }

    /** {@code glass}: the card is clear glass, and what stands on it is seen through too. */
    View build(float u, boolean day, int ink, int sub, boolean glass, int buttons) {
        this.u = u;
        this.day = day;
        this.ink = ink;
        this.ground = glass ? (day ? 0x80FFFFFF : 0x551E6A94) : day ? 0xFFE3F1F6 : 0x2638BDF8;
        this.sub = sub;
        shownIcon = -1;
        lastState = -1;
        box = new LinearLayout(home);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(placeCard(), new LinearLayout.LayoutParams(-1, -2));

        strip = new LinearLayout(home);
        strip.setOrientation(LinearLayout.VERTICAL);
        strip.setPadding(px(14), px(11), px(14), px(11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ground);
        bg.setCornerRadius(px(22));
        strip.setBackground(bg);
        LinearLayout turn = new LinearLayout(home);
        turn.setGravity(Gravity.CENTER_VERTICAL);
        arrow = new ImageView(home);
        arrow.setScaleType(ImageView.ScaleType.FIT_CENTER);
        arrow.setColorFilter(day ? 0xFF0E7490 : 0xFF7DD3FC);
        turn.addView(arrow, new LinearLayout.LayoutParams(px(50), px(50)));

        LinearLayout mid = new LinearLayout(home);
        mid.setOrientation(LinearLayout.VERTICAL);
        far = text(32, ink, true);
        mid.addView(far, new LinearLayout.LayoutParams(-2, -2));
        // A long street's name is written in smaller letters before it is cut.
        street = text(14, sub, false);
        street.setSingleLine(false);
        street.setMaxLines(1);
        street.setAutoSizeTextTypeUniformWithConfiguration(px(11.5f), px(14), 1, TypedValue.COMPLEX_UNIT_PX);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-1, px(20));
        stl.topMargin = px(4);
        mid.addView(street, stl);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, -2, 1f);
        ml.setMarginStart(px(12));
        turn.addView(mid, ml);

        endCol = new LinearLayout(home);
        endCol.setOrientation(LinearLayout.VERTICAL);
        endCol.setGravity(Gravity.END);
        arrival = text(16, ink, true);
        endCol.addView(arrival, new LinearLayout.LayoutParams(-2, -2));
        left = text(14, sub, false);
        LinearLayout.LayoutParams lfl = new LinearLayout.LayoutParams(-2, -2);
        lfl.topMargin = px(6);
        endCol.addView(left, lfl);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-2, -2);
        el.setMarginStart(px(10));
        turn.addView(endCol, el);
        strip.addView(turn, new LinearLayout.LayoutParams(-1, -2));
        road = text(19, ink, true);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = px(6);
        strip.addView(road, rl);
        from = from();
        strip.addView(from, new LinearLayout.LayoutParams(-1, -2));
        strip.setContentDescription(L10n.t("الملاحة"));
        strip.setClickable(true);
        strip.setOnClickListener(v -> {
            CarUi.squash(v);
            if (map == null || !map.guide.active()) {
                if (from.getVisibility() == View.VISIBLE) GoogleMaps.front(home);
                else link.openOsmAnd();
                return;
            }
            box.removeCallbacks(less);
            boolean open = more.getVisibility() == View.VISIBLE;
            showMore(!open);
            if (!open) box.postDelayed(less, MORE_MS);
        });
        box.addView(strip, new LinearLayout.LayoutParams(-1, -2));

        more = new LinearLayout(home);
        more.setOrientation(LinearLayout.VERTICAL);
        LinearLayout two = new LinearLayout(home);
        TextView end = button(L10n.t("إنهاء التنقل"), 0xFFFFFFFF, 0xFFEF4444, () -> map.guide.stop());
        two.addView(end, new LinearLayout.LayoutParams(0, px(48), 1f));
        TextView whole = button(L10n.t("المسار كاملًا"), ink, buttons, () -> {
            less.run();
            map.wholeWay();
        });
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, px(48), 1f);
        wl.setMarginStart(px(9));
        two.addView(whole, wl);
        more.addView(two, new LinearLayout.LayoutParams(-1, -2));
        googleTurns = googleButton(buttons);
        more.addView(googleTurns, googleRow());
        LinearLayout.LayoutParams mol = new LinearLayout.LayoutParams(-1, -2);
        mol.topMargin = px(9);
        box.addView(more, mol);
        more.setVisibility(View.GONE);

        allow = text(13, day ? 0xFF0E7490 : 0xFF67E8F9, true);
        allow.setGravity(Gravity.CENTER);
        allow.setPadding(px(12), px(8), px(12), px(8));
        GradientDrawable ab = new GradientDrawable();
        ab.setColor(ground);
        ab.setCornerRadius(px(999));
        allow.setBackground(ab);
        allow.setClickable(true);
        allow.setOnClickListener(v -> {
            CarUi.squash(v);
            if (link.state() == OsmAndLink.NOT_ALLOWED) link.allow();
            else GoogleMaps.allow(home);
        });
        box.addView(allow, new LinearLayout.LayoutParams(-1, -2));
        update();
        return box;
    }

    /** The place touched on the map: its street, the time and the distance, and «ابدأ» / «إلغاء». */
    private View placeCard() {
        place = new LinearLayout(home);
        place.setOrientation(LinearLayout.VERTICAL);
        place.setPadding(px(14), px(13), px(14), px(13));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ground);
        bg.setCornerRadius(px(22));
        place.setBackground(bg);
        LinearLayout top = new LinearLayout(home);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView pin = new ImageView(home);
        pin.setScaleType(ImageView.ScaleType.CENTER);
        pin.setImageDrawable(new DeckIcon(home, DeckIcon.PIN, 0xFFFFFFFF, px(26)));
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(0xFFEF4444);
        pg.setCornerRadius(px(14));
        pin.setBackground(pg);
        top.addView(pin, new LinearLayout.LayoutParams(px(42), px(42)));
        LinearLayout words = new LinearLayout(home);
        words.setOrientation(LinearLayout.VERTICAL);
        placeName = text(20, ink, true);
        words.addView(placeName, new LinearLayout.LayoutParams(-1, -2));
        placeNote = text(15, sub, false);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.topMargin = px(5);
        words.addView(placeNote, nl);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.setMarginStart(px(11));
        top.addView(words, wl);
        place.addView(top, new LinearLayout.LayoutParams(-1, -2));

        placeButtons = new LinearLayout(home);
        go = button("", 0xFFFFFFFF, 0xFF2563EB, () -> {
            if (map.guide.state() == NavGuide.FAILED) map.retry();
            else map.guide.start();
        });
        placeButtons.addView(go, new LinearLayout.LayoutParams(0, px(48), 1f));
        TextView cancel = button(L10n.t("إلغاء"), ink, day ? 0xFFFFFFFF : 0x1CFFFFFF, () -> map.guide.stop());
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(px(84), px(48));
        cl.setMarginStart(px(9));
        placeButtons.addView(cancel, cl);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = px(12);
        place.addView(placeButtons, bl);
        googlePlace = googleButton(day ? 0xFFFFFFFF : 0x1CFFFFFF);
        place.addView(googlePlace, googleRow());
        return place;
    }

    /** Under Google's turn: whose it is, and that the traffic is in its times. */
    private View from() {
        LinearLayout box = new LinearLayout(home);
        box.setOrientation(LinearLayout.VERTICAL);
        View line = new View(home);
        line.setBackgroundColor(day ? 0x1F0F172A : 0x1FFFFFFF);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        ll.topMargin = px(9);
        ll.bottomMargin = px(8);
        box.addView(line, ll);
        LinearLayout row = new LinearLayout(home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(googleMark(5), new LinearLayout.LayoutParams(px(23), px(23)));
        TextView whose = text(13.5f, sub, false);
        whose.setText(L10n.t("من خرائط قوقل"));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.setMarginStart(px(7));
        row.addView(whose, wl);
        TextView traffic = text(13.5f, day ? 0xFFB45309 : 0xFFFCD34D, true);
        traffic.setText(L10n.t("محسوب فيه الزحام"));
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(day ? 0xFFB45309 : 0xFFFCD34D);
        dot.setBounds(0, 0, px(7), px(7));
        traffic.setCompoundDrawablesRelative(dot, null, null, null);
        traffic.setCompoundDrawablePadding(px(6));
        row.addView(traffic, new LinearLayout.LayoutParams(-2, -2));
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    /** Google Maps's own mark on its disc. */
    private ImageView googleMark(float edge) {
        ImageView mark = new ImageView(home);
        mark.setImageResource(R.drawable.si_googlemaps);
        mark.setColorFilter(0xFF1E8E3E);
        mark.setPadding(px(edge), px(edge), px(edge), px(edge));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(day ? 0xFFE7F6EC : 0xFFFFFFFF);
        mark.setBackground(g);
        return mark;
    }

    private LinearLayout.LayoutParams googleRow() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, px(48));
        l.topMargin = px(9);
        return l;
    }

    /** «افتح في خرائط قوقل · مع الزحام». */
    private View googleButton(int ground) {
        LinearLayout b = new LinearLayout(home);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPaddingRelative(px(7), 0, px(14), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(ground);
        g.setCornerRadius(px(999));
        b.setBackground(g);
        b.addView(googleMark(7), new LinearLayout.LayoutParams(px(34), px(34)));
        TextView name = text(16, ink, true);
        name.setText(L10n.t("افتح في خرائط قوقل"));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(px(9));
        b.addView(name, nl);
        TextView note = text(13, day ? 0xFFB45309 : 0xFFFCD34D, false);
        note.setText(L10n.t("مع الزحام"));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(6));
        b.addView(note, tl);
        b.setContentDescription(L10n.t("افتح في خرائط قوقل"));
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            // The place goes to Google Maps and the home's own guidance ends: two must not guide at once.
            if (GoogleMaps.go(home, GoogleMaps.to(map.guide.toLat(), map.guide.toLng()))) map.guide.stop();
        });
        return b;
    }

    private void showMore(boolean on) {
        more.setVisibility(on ? View.VISIBLE : View.GONE);
        resized.run();
    }

    View view() {
        return box;
    }

    /** The next turn as it is written, whoever guides: here, and beside the full video (FullVideo). */
    static final class Turn {
        /** Google's own picture of the arrow, or null: one of the home's icons. */
        private final Drawable picture;
        private final int icon;
        /** The metres left to it, and what it is: a street, or the turn in words. */
        final String far, to;
        /** The time of arrival, and what is left of the way; both null while they are not known. */
        String arrival, left;

        private Turn(Drawable picture, int icon, String far, String to) {
            this.picture = picture;
            this.icon = icon;
            this.far = far;
            this.to = to;
        }

        Drawable arrow(HomeActivity home, int size) {
            return picture != null ? picture : new DeckIcon(home, icon, 0xFFFFFFFF, size);
        }
    }

    /** What one of the three says now; null while none guides. */
    Turn turn() {
        return turn;
    }

    /** Which of its rows show, a bit for each; 0 when none does. The card's picture is fitted to them (CarDeck). */
    int rows() {
        if (box == null || box.getVisibility() != View.VISIBLE) return 0;
        int n = 1;
        for (View v : new View[]{place, placeButtons, googlePlace, strip, from, more, googleTurns, allow}) {
            n = n << 1 | (v.getVisibility() == View.VISIBLE ? 1 : 0);
        }
        return n;
    }

    private TextView button(String name, int color, int ground, Runnable click) {
        TextView b = text(17, color, true);
        b.setText(name);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(ground);
        g.setCornerRadius(px(999));
        b.setBackground(g);
        b.setClickable(true);
        b.setOnClickListener(v -> {
            CarUi.squash(v);
            click.run();
        });
        return b;
    }

    /** The home's own way, before and after its guidance; true when it is what the strip shows. */
    private boolean updatePlace() {
        NavGuide g = map == null ? null : map.guide;
        int state = g == null ? NavGuide.NONE : g.state();
        boolean shown = state != NavGuide.NONE && state != NavGuide.GUIDING;
        place.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (state != lastState) {
            // Asked again with each new state only, not with every place of the car.
            lastState = state;
            google = state != NavGuide.NONE && GoogleMaps.here(home);
            googleTurns.setVisibility(google ? View.VISIBLE : View.GONE);
            googlePlace.setVisibility(google && state != NavGuide.ARRIVED ? View.VISIBLE : View.GONE);
        }
        if (state != NavGuide.GUIDING) less.run();
        if (!shown) return false;
        placeName.setText(g.name() != null ? g.name() : L10n.t("المكان المحدد"));
        boolean ready = state == NavGuide.READY, failed = state == NavGuide.FAILED;
        if (ready && g.route() != null) {
            placeNote.setText(minutes(g.route().secondsLeft(0)) + " · " + meters((int) Math.round(g.route().metres())));
        } else {
            placeNote.setText(failed ? L10n.t("لم يُرسم المسار. تأكد من الإنترنت")
                    : state == NavGuide.ARRIVED ? L10n.t("وصلت إلى الوجهة") : L10n.t("يُرسم المسار الآن"));
        }
        placeButtons.setVisibility(state == NavGuide.ARRIVED ? View.GONE : View.VISIBLE);
        go.setText(failed ? L10n.t("أعد المحاولة") : L10n.t("ابدأ"));
        go.setEnabled(ready || failed);
        go.setAlpha(ready || failed ? 1f : 0.45f);
        return true;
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

    /** Shows the way's last word: the home's own, else Google's, else OsmAnd's. */
    void update() {
        if (box == null) return;
        GoogleMaps.Way google = GoogleMaps.way(home);
        boolean began = google != null && !googleGuides;
        googleGuides = google != null;
        // Google Maps was started while the home itself guides: two must not guide at once.
        if (began && map != null && map.guide.state() == NavGuide.GUIDING) map.guide.stop();
        boolean own = updatePlace(), ours = map != null && map.guide.active();
        if (own || ours) google = null;
        OsmAndLink.Turn t = own || google != null ? null : ours ? map.guide.turn() : link.turn();
        boolean guiding = t != null || google != null, osmand = link.state() == OsmAndLink.NOT_ALLOWED;
        strip.setVisibility(guiding ? View.VISIBLE : View.GONE);
        boolean ask = !own && !guiding && (osmand || GoogleMaps.asks(home));
        allow.setVisibility(ask ? View.VISIBLE : View.GONE);
        if (ask) allow.setText(L10n.t(osmand ? "اسمح في OsmAnd ليظهر المنعطف التالي هنا" : "اسمح ليظهر منعطف خرائط قوقل هنا"));
        box.setVisibility(own || guiding || ask ? View.VISIBLE : View.GONE);
        street.setVisibility(google != null ? View.GONE : View.VISIBLE);
        road.setVisibility(google != null ? View.VISIBLE : View.GONE);
        from.setVisibility(google != null ? View.VISIBLE : View.GONE);
        turn = google != null ? googles(google) : t != null ? turn(t) : null;
        if (turn == null) return;
        if (turn.picture != null || turn.icon != shownIcon) arrow.setImageDrawable(turn.arrow(home, px(50)));
        shownIcon = turn.picture != null ? -1 : turn.icon;
        far.setText(turn.far);
        // «طريق الملك فهد» says it without its «إلى», which the narrow column has no room for.
        if (google != null) road.setText(turn.to);
        else street.setText(turn.to.replaceFirst("^إلى (?=(طريق|شارع) )", ""));
        endCol.setVisibility(turn.arrival != null ? View.VISIBLE : View.GONE);
        arrival.setText(turn.arrival);
        left.setText(turn.left);
    }

    private static Turn turn(OsmAndLink.Turn t) {
        Turn n;
        if (t.type == OsmAndLink.OFFR) n = new Turn(null, icon(t.type), L10n.t("خارج المسار"), L10n.t("يُعاد حساب الطريق"));
        else if (t.type <= 0 || t.distance <= 0) n = new Turn(null, icon(t.type), meters(t.leftDistance), L10n.t("إلى الوجهة"));
        else n = new Turn(null, icon(t.type), meters(t.distance), after(t));
        if (t.leftTime > 0 || t.leftDistance > 0) {
            long at = System.currentTimeMillis() + t.leftTime * 1000L;
            n.arrival = L10n.t("الوصول") + " " + L10n.local(new SimpleDateFormat("h:mm", Locale.US).format(new Date(at)));
            n.left = minutes(t.leftTime) + " · " + meters(t.leftDistance);
        }
        return n;
    }

    /** Google's turn: its own arrow and words, as it gives them. */
    private static Turn googles(GoogleMaps.Way g) {
        String far = g.arrow == null ? L10n.t("لحظة") : g.far.isEmpty() ? L10n.t("الآن") : g.far;
        Turn n = new Turn(g.arrow, DeckIcon.T_OFF_ROUTE, far, g.street.matches("(شارع|طريق) .*") ? L10n.t("إلى") + " " + g.street : g.street);
        if (!g.arrival.isEmpty()) {
            n.arrival = L10n.t("الوصول") + " " + g.arrival;
            n.left = g.left;
        }
        return n;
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
            case OsmAndLink.KL: return L10n.t("ابقَ على اليسار");
            case OsmAndLink.KR: return L10n.t("ابقَ على اليمين");
            case OsmAndLink.TU:
            case OsmAndLink.TRU: return L10n.t("استدر للخلف");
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
    static String unit(String ar, String en) {
        return L10n.isEnglish() ? en : ar;
    }

    /** 350 م, 1.2 كم, 14 كم. */
    static String meters(int m) {
        if (m < 1000) {
            int r = m < 300 ? Math.round(m / 10f) * 10 : Math.round(m / 50f) * 50;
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
    static String minutes(int seconds) {
        int m = Math.max(1, Math.round(seconds / 60f));
        if (m < 60) return m + " " + unit("د", "min");
        return m / 60 + " " + unit("س", "h") + " " + String.format(Locale.US, "%02d", m % 60) + " " + unit("د", "min");
    }
}
