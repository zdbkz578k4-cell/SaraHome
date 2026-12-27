package com.example.duohome;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * 5.9.0-car: «إلى أين؟» (the approved mockup): the driver writes a place's name and it is looked for near the car. The
 * page is one glass card over the home's own map, which stays in use beside it: what was found stands on it as numbered
 * pins, and the same numbers are the list. The one chosen has two ways to go: the home's own guidance («ابدأ هنا»), or
 * Google Maps with the traffic. The last places driven to are above the list, and what is not found here is one touch away in
 * Google Maps' own search.
 */
final class SearchPage {
    private static final int BLUE = 0xFF2563EB, RED = 0xFFEF4444;
    private static final int WRITE = 0, WAIT = 1, FOUND = 2, NONE = 3, FAILED = 4;

    private final CarHome tv;
    private final PageKit kit;
    private final PlaceSearch search;
    private FrameLayout page;
    private LinearLayout panel, list;
    private ScrollView scroll;
    private EditText field;
    private TextView google;
    /** The colours and the glass the page was built in. */
    private boolean day, glass;
    private int state;
    private String words = "";
    private List<PlaceSearch.Place> found = Collections.emptyList();
    private int chosen;

    SearchPage(CarHome tv) {
        this.tv = tv;
        this.kit = new PageKit(tv);
        this.search = new PlaceSearch(tv.home);
    }

    private int px(float v) {
        return kit.px(v);
    }

    boolean showing() {
        return page != null;
    }

    void open() {
        if (page != null || tv.map == null) return;
        state = WRITE;
        words = "";
        found = Collections.emptyList();
        page = new FrameLayout(tv.home); // see-through and without a touch of its own: the map beside the card is in use
        page.setLayoutDirection(L10n.dir());
        page.setElevation(px(20));
        tv.view.addView(page, new FrameLayout.LayoutParams(-1, -1));
        tv.deck.view.setVisibility(View.INVISIBLE);
        tv.deck.setCovered(true);
        build();
        SaraMotion.openFrom(panel);
        pins();
        search.look();
        field.requestFocus();
        field.post(() -> {
            InputMethodManager m = tv.home.getSystemService(InputMethodManager.class);
            if (m != null && page != null) m.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    void close() {
        if (page == null) return;
        search.forget();
        hideKeyboard();
        tv.view.removeView(page);
        page = null;
        tv.deck.view.setVisibility(View.VISIBLE);
        tv.deck.setCovered(false);
        tv.map.hideFound();
        tv.map.giveBack();
    }

    /** The day or the night came while it was open. */
    void refresh() {
        if (page == null || day == kit.light() && glass == (tv.map.glass() != null)) return;
        String written = field.getText().toString();
        build();
        field.setText(written);
    }

    private void hideKeyboard() {
        InputMethodManager m = tv.home.getSystemService(InputMethodManager.class);
        if (m != null) m.hideSoftInputFromWindow(field.getWindowToken(), 0);
        field.clearFocus();
    }

    // ---------------------------------------------------------------- the card

    private int ink() {
        return day ? 0xFF0F172A : 0xFFFFFFFF;
    }

    private int sub() {
        return day ? 0xFF334155 : 0xFFCBD5E1;
    }

    /** The ground of what stands on the card. */
    private int tile() {
        return day ? 0x80FFFFFF : 0x14FFFFFF;
    }

    private int wide() {
        return Math.min(px(826), Math.round(tv.view.getWidth() * 0.62f));
    }

    private void build() {
        day = kit.light();
        glass = tv.map.glass() != null;
        page.removeAllViews();
        panel = new LinearLayout(tv.home);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(20), px(20), px(20), px(20));
        panel.setClickable(true);
        panel.setFocusable(false); // as the map: a key would shade all of it
        if (!glass) {
            panel.setBackground(PageKit.round(day ? 0xFFF1F5F9 : 0xFF0B1A30, px(34)));
            panel.setElevation(px(8));
        }
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(wide(), -1, Gravity.TOP | Gravity.START);
        l.setMarginStart(px(30));
        l.topMargin = l.bottomMargin = px(22);
        page.addView(panel, l);
        tv.map.lend(Collections.singletonList(new MapGlass.Pane(panel, px(34), false)));

        panel.addView(head(), new LinearLayout.LayoutParams(-1, px(64)));
        View last = recents();
        if (last != null) panel.addView(last, below(px(60)));
        scroll = new ScrollView(tv.home);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        PageKit.clip(scroll, px(22));
        list = new LinearLayout(tv.home);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1f);
        sl.topMargin = px(12);
        panel.addView(scroll, sl);
        if (GoogleMaps.here(tv.home)) panel.addView(notFound(), below(px(54)));
        paint();
    }

    private LinearLayout.LayoutParams below(int height) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, height);
        l.topMargin = px(12);
        return l;
    }

    /** Where the name is written, and the round button that closes the page. */
    private View head() {
        LinearLayout head = new LinearLayout(tv.home);
        LinearLayout box = new LinearLayout(tv.home);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(px(22), 0, px(22), 0);
        box.setBackground(PageKit.round(0xFFFFFFFF, px(999)));
        box.addView(kit.icon(DeckIcon.SEARCH, BLUE, 30), new LinearLayout.LayoutParams(px(32), px(32)));
        field = new EditText(tv.home);
        field.setBackground(null);
        field.setPadding(px(12), 0, px(12), 0);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(25));
        field.setTypeface(Fonts.of(700));
        field.setTextColor(0xFF0F172A);
        field.setHintTextColor(0xFF64748B);
        field.setHint(L10n.t("اكتب اسم المكان"));
        field.setContentDescription(L10n.t("اكتب اسم المكان"));
        field.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        field.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        field.setSelectAllOnFocus(true);
        field.setOnEditorActionListener((v, action, e) -> {
            run(field.getText().toString());
            return true;
        });
        box.addView(field, new LinearLayout.LayoutParams(0, -1, 1f));
        head.addView(box, new LinearLayout.LayoutParams(0, -1, 1f));
        ImageView x = kit.icon(DeckIcon.CLOSE, ink(), 28);
        x.setBackground(PageKit.round(day ? 0x99FFFFFF : 0x1FFFFFFF, px(999)));
        x.setContentDescription(L10n.t("إغلاق"));
        x.setClickable(true);
        x.setOnClickListener(v -> close());
        CarUi.pressable(x, px(999));
        LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(px(64), -1);
        xl.setMarginStart(px(12));
        head.addView(x, xl);
        return head;
    }

    /** The last three places driven to; null when there is none yet. */
    private View recents() {
        List<PlaceSearch.Place> last = search.recent();
        if (last.isEmpty()) return null;
        LinearLayout row = new LinearLayout(tv.home);
        long now = NetClock.now();
        for (int i = 0; i < 3; i++) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i > 0) l.setMarginStart(px(12));
            if (i >= last.size()) {
                row.addView(new View(tv.home), l);
                continue;
            }
            final PlaceSearch.Place p = last.get(i);
            LinearLayout c = new LinearLayout(tv.home);
            c.setGravity(Gravity.CENTER_VERTICAL);
            c.setPadding(px(11), 0, px(11), 0);
            c.setBackground(PageKit.round(tile(), px(19)));
            ImageView mark = kit.icon(DeckIcon.HISTORY, 0xFFFFFFFF, 23);
            mark.setBackground(PageKit.round(0xFF0E7490, px(12)));
            c.addView(mark, new LinearLayout.LayoutParams(px(38), px(38)));
            LinearLayout two = new LinearLayout(tv.home);
            two.setOrientation(LinearLayout.VERTICAL);
            two.addView(line(p.name, 17, ink(), true));
            long at = Matches.dayStart(p.used);
            two.addView(line(now - at < 7 * 86400_000L ? Matches.dayName(at, now)
                    : L10n.local(new SimpleDateFormat("d MMMM", L10n.locale()).format(new Date(at))), 14, sub(), false));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
            tl.setMarginStart(px(10));
            c.addView(two, tl);
            c.setContentDescription(p.name);
            c.setClickable(true);
            c.setOnClickListener(v -> again(p));
            CarUi.pressable(c, px(19));
            row.addView(c, l);
        }
        return row;
    }

    /** «لم تجده؟ ابحث عن «مول» في خرائط قوقل». */
    private View notFound() {
        LinearLayout row = new LinearLayout(tv.home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(14), 0, px(16), 0);
        row.setBackground(PageKit.round(tile(), px(19)));
        row.addView(googleMark(true), new LinearLayout.LayoutParams(px(32), px(32)));
        google = line("", 17, ink(), true);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
        l.setMarginStart(px(12));
        row.addView(google, l);
        row.setContentDescription(L10n.t("ابحث في خرائط قوقل"));
        row.setClickable(true);
        row.setOnClickListener(v -> {
            String w = field.getText().toString().trim();
            leave(GoogleMaps.find(w, tv.map.lat(), tv.map.lng()));
        });
        CarUi.pressable(row, px(19));
        return row;
    }

    private ImageView googleMark(boolean disc) {
        ImageView mark = new ImageView(tv.home);
        mark.setImageResource(R.drawable.si_googlemaps);
        mark.setColorFilter(0xFF1E8E3E);
        int in = px(disc ? 6 : 1);
        mark.setPadding(in, in, in, in);
        if (disc) mark.setBackground(PageKit.round(0xFFFFFFFF, px(999)));
        return mark;
    }

    private TextView line(CharSequence s, float size, int color, boolean bold) {
        TextView t = kit.label(s, size, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextDirection(L10n.textDir());
        return t;
    }

    // ---------------------------------------------------------------- the search

    private void run(String written) {
        String w = written.trim();
        if (w.isEmpty()) return;
        hideKeyboard();
        words = w;
        state = WAIT;
        found = Collections.emptyList();
        paint();
        pins();
        search.find(w, tv.map.lat(), tv.map.lng(), tv.map.live(), this::found);
    }

    /** One of the last places: shown at once, and the way to it a moment later. */
    private void again(PlaceSearch.Place p) {
        hideKeyboard();
        words = p.name;
        field.setText(p.name);
        found(Collections.singletonList(p));
        search.way(p, tv.map.lat(), tv.map.lng(), tv.map.live(), got -> {
            if (page != null) paint();
        });
    }

    private void found(List<PlaceSearch.Place> places) {
        if (page == null) return;
        if (places != null && places == found) { // the same places, now with the ways to them
            paint();
            return;
        }
        state = places == null ? FAILED : places.isEmpty() ? NONE : FOUND;
        found = places == null ? Collections.emptyList() : places;
        chosen = 0;
        scroll.scrollTo(0, 0);
        paint();
        pins();
    }

    private void choose(int which) {
        chosen = which;
        paint();
        pins();
        final View row = list.getChildAt(which);
        // The row grew by its two buttons: all of it on the screen.
        scroll.post(() -> row.requestRectangleOnScreen(new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight()), false));
    }

    /** The numbers on the map, in the part of the screen beside the card. */
    private void pins() {
        float free = tv.view.getWidth() - px(30) - wide();
        tv.map.showFound(found, chosen, free * 0.14f, free * 0.88f, px(96), tv.view.getHeight() - px(44), this::choose);
    }

    /** What is under the field now: the places, or a few words. */
    private void paint() {
        list.removeAllViews();
        if (google != null) {
            android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
            if (!words.isEmpty()) {
                s.append(L10n.t("لم تجده؟"));
                s.setSpan(new android.text.style.ForegroundColorSpan(sub()), 0, s.length(), 0);
                s.append("  ");
            }
            s.append(words.isEmpty() ? L10n.t("ابحث في خرائط قوقل") : L10n.f("ابحث عن «%s» في خرائط قوقل", words));
            google.setText(s);
        }
        switch (state) {
            case FOUND:
                for (int i = 0; i < found.size(); i++) {
                    LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
                    if (i > 0) l.topMargin = px(12);
                    list.addView(row(i), l);
                }
                break;
            case WAIT:
                say(L10n.f("يُبحث عن «%s»", words), L10n.t("قرب سيارتك أولًا"));
                break;
            case NONE:
                say(L10n.f("لم يُعثر على «%s»", words), L10n.t("جرّب اسمًا أقصر، أو ابحث في خرائط قوقل"));
                break;
            case FAILED:
                say(L10n.t("تعذر البحث. تأكد من الإنترنت"), null);
                TextView retry = pill(L10n.t("أعد المحاولة"), 0xFFFFFFFF, BLUE);
                retry.setOnClickListener(v -> run(words));
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(px(240), px(56));
                rl.topMargin = px(18);
                list.addView(retry, rl);
                break;
            default:
                say(L10n.t("اكتب اسم مكان أو شارع، ثم المس زر البحث"), L10n.t("تظهر الأماكن هنا وعلى الخريطة"));
        }
        list.setGravity(state == FOUND ? Gravity.TOP : Gravity.CENTER);
    }

    private void say(String what, String more) {
        TextView a = line(what, 23, ink(), true);
        list.addView(a, new LinearLayout.LayoutParams(-2, -2));
        if (more == null) return;
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.topMargin = px(8);
        list.addView(line(more, 17, sub(), false), l);
    }

    private TextView pill(String name, int color, int ground) {
        TextView b = kit.label(name, 19, color, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setBackground(PageKit.round(ground, px(999)));
        b.setClickable(true);
        b.setContentDescription(name);
        CarUi.pressable(b, px(999));
        return b;
    }

    /** One place: its number, its name and where it is, and how far; the chosen one has the two ways to go under it. */
    private View row(int which) {
        final PlaceSearch.Place p = found.get(which);
        boolean on = which == chosen;
        LinearLayout r = new LinearLayout(tv.home);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(px(16), px(13), px(16), px(13));
        GradientDrawable g = PageKit.round(on ? (day ? 0x332563EB : 0x4D2563EB) : tile(), px(22));
        if (on) g.setStroke(px(2), day ? BLUE : 0xFF60A5FA);
        r.setBackground(g);

        LinearLayout top = new LinearLayout(tv.home);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView n = kit.label(String.valueOf(which + 1), 21, on || !day ? 0xFFFFFFFF : ink(), true);
        n.setGravity(Gravity.CENTER);
        n.setIncludeFontPadding(false);
        n.setBackground(PageKit.round(on ? RED : day ? 0x1F0F172A : 0x1FFFFFFF, px(14)));
        top.addView(n, new LinearLayout.LayoutParams(px(42), px(42)));
        LinearLayout two = new LinearLayout(tv.home);
        two.setOrientation(LinearLayout.VERTICAL);
        two.addView(line(p.name, 22, ink(), true));
        if (!p.where.isEmpty()) two.addView(line(p.where, 15.5f, sub(), false));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.setMarginStart(px(14));
        tl.setMarginEnd(px(14));
        top.addView(two, tl);
        top.addView(way(p), new LinearLayout.LayoutParams(-2, -2));
        r.addView(top, new LinearLayout.LayoutParams(-1, -2));
        r.setContentDescription(p.name);
        r.setClickable(true);
        if (!on) {
            r.setOnClickListener(v -> choose(which));
            CarUi.pressable(r, px(22));
            return r;
        }

        LinearLayout go = new LinearLayout(tv.home);
        go.addView(way(DeckIcon.T_STRAIGHT, L10n.t("ابدأ هنا"), 0xFFFFFFFF, BLUE, () -> {
            if (!tv.map.goTo(p.lat, p.lng, p.name, true)) return;
            search.driven(p);
            close();
        }), new LinearLayout.LayoutParams(0, -1, 1f));
        if (GoogleMaps.here(tv.home)) {
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(0, -1, 1f);
            gl.setMarginStart(px(10));
            go.addView(way(0, L10n.t("قوقل مع الزحام"), 0xFF0F172A, 0xFFFFFFFF, () -> {
                if (leave(GoogleMaps.to(p.lat, p.lng))) search.driven(p);
            }), gl);
        }
        r.addView(go, below(px(52)));
        return r;
    }

    /** The minutes and the way's length; as the crow flies, and said to be about that, while the way is not known. */
    private View way(PlaceSearch.Place p) {
        LinearLayout end = new LinearLayout(tv.home);
        end.setOrientation(LinearLayout.VERTICAL);
        end.setGravity(Gravity.END);
        if (p.seconds >= 0) {
            end.addView(line(NavStrip.minutes(p.seconds), 21, ink(), true));
            end.addView(line(NavStrip.meters(p.metres), 15.5f, sub(), false));
        } else if (tv.map.live()) {
            int m = (int) Math.round(Places.distanceKm(tv.map.lat(), tv.map.lng(), p.lat, p.lng) * 1000);
            end.addView(line(L10n.t("نحو") + " " + NavStrip.meters(m), 15.5f, sub(), false));
        }
        return end;
    }

    /** One of the two ways to go. */
    private View way(int icon, String name, int color, int ground, Runnable go) {
        LinearLayout b = new LinearLayout(tv.home);
        b.setGravity(Gravity.CENTER);
        b.setBackground(PageKit.round(ground, px(999)));
        ImageView mark = icon == 0 ? googleMark(false) : kit.icon(icon, color, 24);
        b.addView(mark, new LinearLayout.LayoutParams(px(26), px(26)));
        TextView t = kit.label(name, 19, color, true);
        t.setSingleLine(true);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.setMarginStart(px(9));
        b.addView(t, l);
        b.setContentDescription(name);
        b.setClickable(true);
        b.setOnClickListener(v -> go.run());
        CarUi.pressable(b, px(999));
        return b;
    }

    /** Google Maps takes over, and the home's page is closed behind it. */
    private boolean leave(Intent there) {
        if (!GoogleMaps.go(tv.home, there)) return false;
        close();
        return true;
    }
}
