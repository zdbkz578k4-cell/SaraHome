package com.example.duohome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 4.18.0-tv: the home at rest, from the design the owner approved (1 January 2027): the clock alone in the sky, the
 * prayer and the day under it, and three cards that are pictures: what was being watched, the match, the radio. The
 * card that matters now stands first and is the widest ({@link HeroPick#cards}). While the Quran or a station plays,
 * {@link StageB}'s player takes this place.
 * <p>
 * Units are the home's 960×540; the origin is under the top bar (64 from the top of the screen).
 */
final class Scene {
    /** The cards: from the top of the stage, their height, the space between two, and the width of each place. */
    static final float CARDS_TOP = 205f, CARD_H = 110f, GAP = 14f;
    static final float[] PLACES = {345f, 295f, 196f};
    static final float CORNER = 17f;
    /** The ring: a dark gap, then the gold. */
    static final float RING_GAP = 2.5f, RING = 3f;
    /** What Fonts.size adds, so the sizes here are the design's own. */
    private static final float GROWN = 1.12f;

    private final TvHome tv;
    private final HomeActivity home;
    private final StageB stage;

    final FrameLayout root;
    private final TextView clock;
    private final LinearLayout day;
    private final TextView prayer;
    private final TextView date;

    private final Card watchCard, matchCard, radioCard;

    // what was being watched, or the app opened last
    private final TextView watchTag, watchTitle, watchSub;
    private final ImageView watchIcon, play;
    private final ProgressLine progress;
    private HomeActivity.AppEntry app;
    private boolean appContinues;
    private WatchNext.Item watch;
    private HomeActivity.AppEntry watchApp;
    private String iconShown = "";
    private int glow = NO_COLOR;
    private String pictureWanted = "";
    private Bitmap picture;
    private int pictureGlow = NO_COLOR;

    // the match
    private final ImageView homeCrest, awayCrest;
    private final TextView homeName, awayName, matchTag, matchBig, matchFoot;
    private List<Matches.Match> matches = new ArrayList<>();
    private int shown;
    private boolean leads;
    private final java.util.HashSet<String> announced = new java.util.HashSet<>();

    // the radio
    private final TextView radioTag, radioTitle, radioSub;

    private static final int NO_COLOR = 0xFF3A4A6B;

    Scene(StageB stage, TvHome tv) {
        this.stage = stage;
        this.tv = tv;
        this.home = tv.home;

        root = new FrameLayout(home);
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // ---- the clock, and under it the prayer and the day (OK opens the prayers and the weather)
        clock = words(92f, false);
        clock.setLetterSpacing(-0.02f); // digits this large stand too far apart as written
        clock.setFontFeatureSettings("tnum");
        place(root, clock, -2, -2, Gravity.TOP | Gravity.START, 0, -24.5f, 0);
        day = new LinearLayout(home);
        day.setOrientation(LinearLayout.VERTICAL);
        day.setPadding(u(8), u(4), u(12), u(4));
        day.setId(View.generateViewId());
        day.setFocusable(true);
        day.setClickable(true);
        prayer = words(20f, true);
        date = words(14.5f, false);
        day.addView(prayer, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-2, -2);
        dLp.topMargin = u(3);
        day.addView(date, dLp);
        place(root, day, -2, -2, Gravity.TOP | Gravity.START, -8, 93.5f, 0);
        day.setOnClickListener(v -> tv.openPrayerNewsModal());
        day.setOnFocusChangeListener((v, f) -> {
            boolean on = f && !v.isInTouchMode();
            Soft.background(v, on ? plate(stage.topLight() ? 0x66FFFFFF : 0x4D000000, 0, 12f) : plate(0, 0, 12f), on);
            Soft.ring(v, on ? Ds.ring(tv, Ds.accent(stage.topLight()), u(12f)) : null, on);
        });

        // ---- what was being watched
        watchCard = new Card();
        watchTag = in(watchCard, 13f, false, Gravity.TOP, 18, 15);
        watchTitle = in(watchCard, 28f, true, Gravity.TOP, 18, 31);
        watchSub = in(watchCard, 13f, false, Gravity.BOTTOM, 18, 17);
        ((FrameLayout.LayoutParams) watchSub.getLayoutParams()).setMarginEnd(u(64)); // clear of the play button
        watchIcon = new ImageView(home);
        watchIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        watchIcon.setOutlineProvider(new Soft.Round(u(13)));
        watchIcon.setClipToOutline(true);
        place(watchCard.body, watchIcon, 56, 56, Gravity.CENTER_VERTICAL | Gravity.END, 24, 0, 0);
        play = new ImageView(home);
        play.setScaleType(ImageView.ScaleType.CENTER);
        play.setImageDrawable(new StageB.Icon(StageB.Icon.PLAY, Ds.ON_ACCENT, u(21)).heavy());
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(Ds.ACCENT);
        play.setBackground(disc);
        play.setAlpha(0f);
        place(watchCard.body, play, 38, 38, Gravity.BOTTOM | Gravity.END, 17, 0, 16);
        progress = new ProgressLine();
        place(watchCard.body, progress, -1, 4, Gravity.BOTTOM, 0, 0, 0);
        watchCard.setOnClickListener(v -> {
            if (watch != null) openWatch(v);
            else if (app != null) home.launch(app, v);
        });
        // Android's question, only when the owner holds OK for it; gone once answered (then in the settings).
        watchCard.setOnLongClickListener(v -> {
            if (!mayAsk()) return false;
            home.requestPermissions(new String[]{WatchNext.PERMISSION}, WatchNext.REQUEST);
            return true;
        });

        // ---- the match
        matchCard = new Card();
        homeCrest = crest(Gravity.START);
        awayCrest = crest(Gravity.END);
        homeName = team(Gravity.START);
        awayName = team(Gravity.END);
        LinearLayout mid = new LinearLayout(home);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        matchTag = line(mid, 12f, false, 0);
        matchBig = line(mid, 27f, true, -3);
        matchFoot = line(mid, 12f, false, -3);
        FrameLayout.LayoutParams mLp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL);
        mLp.setMarginStart(u(82));
        mLp.setMarginEnd(u(82));
        matchCard.body.addView(mid, mLp);
        mid.setTranslationY(-u(4));
        matchCard.setOnClickListener(v -> {
            Matches.Match m = match();
            if (m != null) home.openMatch(m);
        });
        matchCard.setOnLongClickListener(v -> {
            Matches.Match m = match();
            if (m == null) return false;
            if (canRemind(m)) toggleReminder(m);
            else openAllMatches();
            return true;
        });

        // ---- the radio
        radioCard = new Card();
        radioTag = in(radioCard, 12f, false, Gravity.TOP, 15, 13);
        radioTitle = in(radioCard, 19f, true, Gravity.BOTTOM, 15, 27);
        radioSub = in(radioCard, 12f, false, Gravity.BOTTOM, 15, 11);
        radioCard.setOnClickListener(v -> {
            if (tv.quran.isPaused()) tv.quran.resume();
            else tv.quran.playCurrent();
        });
        radioCard.setOnLongClickListener(v -> {
            tv.library.open(tv.quran.mode() == QuranTvPlayer.MODE_FM ? QuranLibrary.TAB_FM : QuranLibrary.TAB_QURAN);
            return true;
        });

        matchCard.art.veil = 0x660B0E14;
        matchCard.art.focusY = 0.30f;
        radioCard.art.base(0xFF0B3A2A, 0xFF03160F);
        radioCard.art.focusY = 0.20f;
        radioCard.art.start(0xCC03160F, 0.80f);
        radioCard.art.foot(0xD003160F, 0.70f);
        final android.content.Context context = home.getApplicationContext();
        Net.background("SaraCards", () -> {
            final Bitmap stadium = TvBackdrops.decodeAsset(context, "tv_bg/card_stadium.jpg", 1);
            final Bitmap lattice = TvBackdrops.decodeAsset(context, "tv_bg/card_lattice.jpg", 1);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                matchCard.art.picture(stadium, false);
                radioCard.art.picture(lattice, false);
            });
        });
        arrange();
    }

    // ---------------------------------------------------------------- places

    /** The cards that have something to say, the first the widest; each keeps its view, so the remote stays on it. */
    private void arrange() {
        int[] order = HeroPick.cards(!matches.isEmpty(), leads, app != null || watch != null);
        Card[] all = {watchCard, matchCard, radioCard};
        float[] widths = widths(order.length, tv.contentWidth * 1000f / u(1000));
        boolean lost = false;
        for (int k = 0; k < all.length; k++) {
            boolean in = false;
            for (int id : order) in |= id == k;
            if (!in) {
                lost |= all[k].isFocused();
                all[k].setVisibility(View.GONE);
            }
        }
        float at = 0f;
        for (int i = 0; i < order.length; i++) {
            Card c = all[order[i]];
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) c.getLayoutParams();
            lp.width = u(widths[i]);
            lp.setMarginStart(u(at));
            c.setLayoutParams(lp);
            c.setVisibility(View.VISIBLE);
            at += widths[i] + GAP;
        }
        if (lost && first() != null) first().requestFocus();
    }

    /** Pure: the widths of {@code n} cards across {@code whole} units: the first places' shares, the last the narrowest. */
    static float[] widths(int n, float whole) {
        float[] out = new float[n];
        float sum = 0f;
        for (int i = 0; i < n; i++) sum += out[i] = i == n - 1 && n > 1 ? PLACES[2] : PLACES[Math.min(i, 1)];
        float room = whole - GAP * (n - 1);
        for (int i = 0; i < n; i++) out[i] *= room / sum;
        return out;
    }

    /** Pure: how much a card {@code wide} units across grows under the remote; a wider one less, to keep off the next. */
    static float focusScale(float wide) {
        return 1f + Math.min(0.04f, 13.8f / wide);
    }

    /** The first card, where the remote starts. */
    View first() {
        int[] order = HeroPick.cards(!matches.isEmpty(), leads, app != null || watch != null);
        return new Card[]{watchCard, matchCard, radioCard}[order[0]];
    }

    View day() {
        return day;
    }

    List<View> cards() {
        List<View> out = new ArrayList<>();
        out.add(watchCard);
        out.add(matchCard);
        out.add(radioCard);
        return out;
    }

    boolean owns(View v) {
        return v == day || v == watchCard || v == matchCard || v == radioCard;
    }

    /** {what OK does here, what holding it does or null}. */
    String[] hint(View v) {
        if (v == day) return new String[]{Lang.t("يعرض الصلاة والطقس"), null};
        if (v == radioCard) return new String[]{Lang.t("يشغّل"), Lang.t("يفتح المكتبة")};
        if (v == watchCard) {
            String ok = watch != null ? (watch.kind == WatchNext.NEXT ? Lang.t("يشغّل التالي") : Lang.t("يكمل من حيث توقفت"))
                    : app != null ? Lang.t("يفتح ") + "\u2068" + app.label + "\u2069" : null;
            return ok == null ? null : new String[]{ok, mayAsk() ? Lang.t("يطلب إذن قراءة ما كنت تشاهده") : null};
        }
        Matches.Match m = match();
        if (v != matchCard || m == null) return null;
        return new String[]{Lang.t("يعرض تفاصيل المباراة"), !canRemind(m) ? Lang.t("يعرض كل المباريات")
                : Matches.reminded(home.prefs, m.id) ? Lang.t("يلغي التذكير") : Lang.t("يذكّرك قبل المباراة")};
    }

    // ---------------------------------------------------------------- the clock and the day

    /** The minute, and when the weather, the place or the player changes. */
    void info() {
        long now = System.currentTimeMillis();
        String time = home.localDigits(ArabicText.timeFormat(home).format(new Date(now)));
        int end = 0;
        while (end < time.length() && (Character.isDigit(time.charAt(end)) || time.charAt(end) == ':')) end++;
        android.text.SpannableString face = new android.text.SpannableString(time);
        if (end > 0 && end < time.length()) { // «م» and «ص» small beside the time
            face.setSpan(new android.text.style.RelativeSizeSpan(0.27f), end, time.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        clock.setText(face);

        long[] next = Prayers.next(home.prefs, now);
        int idx = (int) Math.max(0, Math.min(Prayers.NAMES.length - 1, next[0]));
        prayer.setText(stage.prayerName(idx, next[1]) + " "
                + home.localDigits(Prayers.timeText(home, home.prefs, next[1]).replaceAll("\\s*[^0-9:٠-٩]+$", ""))
                + " · " + Lang.t("بعد ") + home.localDigits(home.shortCountdown(Math.max(60_000L, next[1] - now))));
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat(Lang.t("EEEE d MMMM"), Locale.getDefault());
        StringBuilder sb = new StringBuilder(home.localDigits(df.format(new Date(now))));
        Weather.Now w = Weather.cached(home.prefs);
        String city = Places.hereName(home, home.prefs);
        if (city != null && !city.isEmpty()) sb.append(" · ").append(city);
        if (w != null) {
            sb.append(' ').append(ArabicText.deg((int) Math.round(w.temp))).append(' ').append(Weather.skyText(w.code));
        }
        date.setText(sb);
        day.setContentDescription(prayer.getText() + "، " + sb);

        choose(now);
        fillMatch(now);
        fillWatch(now);
        fillRadio();
        announceReminders(now);
    }

    /** White in the sky, dark on a light wallpaper of the library. */
    void tone() {
        boolean light = stage.topLight();
        for (TextView t : new TextView[]{clock, prayer, date}) {
            t.setTextColor(light ? StageB.INK : t == date ? 0xFFECECF0 : Color.WHITE);
            if (light) t.setShadowLayer(0, 0, 0, 0);
            else t.setShadowLayer(u(6), 0, u(1), 0x99000000);
        }
    }

    // ---------------------------------------------------------------- the match

    void matches(List<Matches.Match> now) {
        matches = new ArrayList<>(now);
        choose(System.currentTimeMillis());
        arrange(); // (StageB fills the words next)
    }

    /** The match of the card: the one that is live, near or just played; otherwise the next one. */
    private void choose(long now) {
        boolean was = leads;
        leads = false;
        shown = 0;
        for (int i = 0; i < matches.size() && !leads; i++) {
            if (HeroPick.leads(matches.get(i).live, matches.get(i).time, now)) {
                leads = true;
                shown = i;
            }
        }
        if (was != leads) arrange();
    }

    Matches.Match match() {
        return matches.isEmpty() ? null : matches.get(Math.min(shown, matches.size() - 1));
    }

    private static boolean canRemind(Matches.Match m) {
        return !m.live && !m.finished() && m.time > System.currentTimeMillis();
    }

    private void fillMatch(long now) {
        Matches.Match m = match();
        if (m == null) return;
        String hn = Matches.arabic(m.home), an = Matches.arabic(m.away);
        int hc = tv.teamColor(m.homeId, m.home);
        int ac = TvHome.resolveAwayColor(hc, tv.teamColor(m.awayId, m.away));
        homeCrest.setImageDrawable(home.crestFor(m.homeId, hn, u(40), hc));
        awayCrest.setImageDrawable(home.crestFor(m.awayId, an, u(40), ac));
        ((GradientDrawable) homeCrest.getBackground()).setColor(tv.medallionFill(m.homeId));
        ((GradientDrawable) awayCrest.getBackground()).setColor(tv.medallionFill(m.awayId));
        homeName.setText(hn);
        awayName.setText(an);
        int h = behindWhite(hc) & 0x00FFFFFF, a = behindWhite(ac) & 0x00FFFFFF;
        matchCard.art.start(0xD0000000 | h, 0.50f);
        matchCard.art.end(0xE6000000 | a, 0.52f);

        String league = Matches.leagueShort(m.league);
        String at = home.localDigits(ArabicText.timeFormat(home).format(new Date(m.time)));
        if (m.live) {
            String live = Lang.t("● مباشر");
            android.text.SpannableString sp = new android.text.SpannableString(live + " · " + league);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF6B78), 0, live.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            matchTag.setText(sp);
        } else {
            String channel = leads ? Matches.channel(m.league) : "";
            matchTag.setText(channel == null || channel.isEmpty() ? league : league + " · " + channel);
        }
        if (m.live || m.hasScore()) {
            matchBig.setText(home.localDigits(m.homeScore) + " - " + home.localDigits(m.awayScore));
            matchFoot.setText(m.live ? home.matchClock(m.clock) : Lang.t("انتهت"));
        } else if (leads && m.time > now) {
            matchBig.setText(Lang.t("بعد ") + home.localDigits(home.shortCountdown(Math.max(60_000L, m.time - now))));
            matchFoot.setText(at);
        } else {
            matchBig.setText(at);
            matchFoot.setText(home.matchDay(m.time, now));
        }
        boolean bell = canRemind(m) && Matches.reminded(home.prefs, m.id);
        matchFoot.setCompoundDrawablesRelative(bell ? new StageB.Icon(StageB.Icon.CHECK, Color.WHITE, u(14)) : null,
                null, null, null);
        matchCard.setContentDescription(hn + " × " + an + "، " + matchTag.getText() + "، " + matchBig.getText()
                + "، " + matchFoot.getText() + (bell ? "، " + Lang.t("التذكير مفعّل") : ""));
    }

    /** A club's colour deep enough for the white words over it; a white or grey one becomes the night's slate. */
    static int behindWhite(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        if (hsv[1] < 0.15f && hsv[2] > 0.35f) return 0xFF343B4A;
        while (hsv[2] > 0.2f && Ds.contrast(0xFFFFFFFF, Color.HSVToColor(hsv)) < 3.0) hsv[2] -= 0.05f;
        return Color.HSVToColor(hsv);
    }

    private void toggleReminder(Matches.Match m) {
        boolean on = Matches.toggleReminder(home.prefs, m);
        try {
            ReminderReceiver.scheduleMatch(home);
        } catch (Exception quiet) {
            Quiet.log("Scene:remind", quiet);
        }
        fillMatch(System.currentTimeMillis());
        tv.refreshHint();
        Toast.makeText(home, on ? Lang.t("سيذكّرك قبل المباراة بـ ") + home.localDigits(Matches.alertMinutes(home.prefs)) + Lang.t(" دقيقة")
                : Lang.t("أُلغي التذكير"), Toast.LENGTH_SHORT).show();
    }

    boolean anyMatch() {
        return !matches.isEmpty();
    }

    void openAllMatches() {
        if (matches.isEmpty()) return;
        final List<Matches.Match> all = new ArrayList<>(matches);
        String[] items = new String[all.size()];
        long now = System.currentTimeMillis();
        for (int i = 0; i < all.size(); i++) {
            Matches.Match m = all.get(i);
            String when = m.live ? Lang.t("مباشر") : home.matchDay(m.time, now) + " "
                    + home.localDigits(ArabicText.timeFormat(home).format(new Date(m.time)));
            items[i] = Matches.arabic(m.home) + " × " + Matches.arabic(m.away) + "  ·  " + when;
        }
        tv.showTvListDialog(Lang.t("كل المباريات"), items, shown, home.getString(R.string.cancel), null,
                which -> home.openMatch(all.get(which)));
    }

    /** The in-app banner for a match the owner asked about, once, when its reminder time comes. */
    private void announceReminders(long now) {
        long ahead = Matches.alertMinutes(home.prefs) * 60000L;
        for (Matches.Match m : matches) {
            if (m.time > now && m.time - now <= ahead && Matches.reminded(home.prefs, m.id) && announced.add(m.id)) {
                tv.showBanner(StageB.Icon.BELL, Matches.arabic(m.home) + " × " + Matches.arabic(m.away) + "  ·  "
                        + home.localDigits(Prayers.countdown(home, m.time - now)));
            }
        }
    }

    // ---------------------------------------------------------------- «تابع المشاهدة»

    /** TvHome's dock was built: the app opened last or most at this time of day (null: none). */
    void app(HomeActivity.AppEntry entry, boolean continues) {
        app = entry;
        appContinues = continues;
        iconShown = ""; // the dock is built again when an icon changes too
        fillWatch(System.currentTimeMillis());
        arrange();
    }

    /** Reads what the owner was watching: on every return to the home and each minute it stays on the screen. */
    void refreshWatch() {
        if (!WatchNext.on(home.prefs) || !WatchNext.permitted(home)) {
            watch(null, null);
            return;
        }
        WatchNext.load(home, items -> {
            if (home.isFinishing() || home.isDestroyed()) return;
            for (WatchNext.Item item : items) {
                HomeActivity.AppEntry entry = tv.appOf(item.pkg); // an app the owner hid stays out of here too
                if (entry != null) {
                    watch(item, entry);
                    return;
                }
            }
            watch(null, null);
        });
    }

    /** A picture that failed (no network yet) is tried again on each return. */
    void retryPicture() {
        if (picture == null) pictureWanted = "";
    }

    private void watch(WatchNext.Item item, HomeActivity.AppEntry entry) {
        if (item == null && watch == null) return;
        watch = item;
        watchApp = entry;
        String wanted = item == null ? "" : item.poster;
        if (!wanted.equals(pictureWanted)) {
            pictureWanted = wanted;
            picture = null;
            if (!wanted.isEmpty()) {
                // As tall as a 16:9 picture that fills the widest card.
                WatchNext.picture(home, wanted, u(PLACES[0] * 9f / 16f), got -> {
                    if (got == null || !wanted.equals(pictureWanted) || home.isDestroyed()) return;
                    picture = got;
                    pictureGlow = colorOf(new android.graphics.drawable.BitmapDrawable(home.getResources(), got));
                    fillWatch(System.currentTimeMillis());
                });
            }
        }
        fillWatch(System.currentTimeMillis());
        arrange();
        tv.refreshHint();
    }

    private void openWatch(View from) {
        android.content.Intent go = WatchNext.open(watch);
        if (go != null) {
            try {
                home.startActivity(go);
                home.recordRecentApp(watchApp.key);
                SmartDock.record(home.prefs, watchApp.key, System.currentTimeMillis());
                return;
            } catch (android.content.ActivityNotFoundException | SecurityException closed) {
                Quiet.log("Scene:openWatch", closed); // the link is old or the screen is private: the app itself
            }
        }
        home.launch(watchApp, from);
    }

    private boolean mayAsk() {
        return watch == null && WatchNext.on(home.prefs) && !home.prefs.getBoolean(WatchNext.PREF_ASKED, false)
                && !WatchNext.permitted(home) && WatchNext.available(home);
    }

    /** Android's question was answered (HomeActivity). */
    void watchAnswered() {
        home.prefs.edit().putBoolean(WatchNext.PREF_ASKED, true).apply();
        if (!WatchNext.permitted(home)) {
            Toast.makeText(home, Lang.t("يمكنك تفعيلها لاحقًا من الإعدادات"), Toast.LENGTH_SHORT).show();
        }
        refreshWatch();
        tv.refreshHint();
    }

    /** «الموسم 1 · الحلقة 4 · بقي 18 د»: only what the app said. */
    private String watchLine() {
        StringBuilder sb = new StringBuilder();
        if (!watch.season.isEmpty()) sb.append(Lang.t("الموسم ")).append(home.localDigits(watch.season));
        if (!watch.episode.isEmpty()) {
            sb.append(sb.length() > 0 ? " · " : "").append(Lang.t("الحلقة ")).append(home.localDigits(watch.episode));
        } else if (!watch.episodeTitle.isEmpty() && !watch.episodeTitle.equals(watch.title)) {
            sb.append(sb.length() > 0 ? " · " : "").append(watch.episodeTitle);
        }
        if (WatchNext.progress(watch.position, watch.duration) >= 0f) {
            sb.append(sb.length() > 0 ? " · " : "").append(Lang.t("بقي "))
                    .append(home.shortCountdown(watch.duration - watch.position));
        }
        return sb.toString();
    }

    private void fillWatch(long now) {
        if (watch == null && app == null) return;
        showIcon(watch != null ? watchApp : app);
        float at = -1f;
        if (watch != null) {
            boolean next = watch.kind == WatchNext.NEXT;
            watchTag.setText((!next ? Lang.t("تابع المشاهدة") : watch.episode.isEmpty() ? Lang.t("التالي في المشاهدة")
                    : Lang.t("الحلقة التالية")) + " · " + watchApp.label);
            watchTitle.setText(watch.title);
            watchSub.setText(watchLine());
            at = WatchNext.progress(watch.position, watch.duration);
        } else {
            watchTag.setText(appContinues ? Lang.t("آخر تطبيق فتحته") : Lang.t("الأكثر فتحًا في هذا الوقت"));
            watchTitle.setText(app.label);
            long ago = appContinues ? Math.max(0L, now - SmartDock.lastAt(home.prefs)) : 0L;
            watchSub.setText(ago < 60_000L ? "" : Lang.EN ? home.shortCountdown(ago) + " ago" : "قبل " + home.shortCountdown(ago));
        }
        progress.setVisibility(at < 0f ? View.GONE : View.VISIBLE);
        progress.set(Math.max(0f, at));
        boolean pictured = watch != null && picture != null;
        watchIcon.setVisibility(pictured ? View.GONE : View.VISIBLE);
        play.setVisibility(pictured ? View.VISIBLE : View.GONE);
        Art art = watchCard.art;
        int c = deep(pictured ? pictureGlow : glow);
        art.base(c, mix(c, 0xFF080A10, 0.62f));
        if (pictured) {
            boolean tall = picture.getWidth() < picture.getHeight() * 1.2f; // a film poster keeps its shape
            art.focusY = 0.34f;
            art.start(tall ? 0 : 0xB806121A, 0.80f);
            art.foot(0xB00C0A12, 0.62f);
            art.picture(picture, tall);
        } else {
            art.start(0, 0f);
            art.foot(0, 0f);
            art.picture(null, false);
        }
        watchCard.setContentDescription(watchTag.getText() + "، " + watchTitle.getText() + "، " + watchSub.getText());
    }

    private void showIcon(HomeActivity.AppEntry entry) {
        String key = entry.key + "/" + entry.stamp;
        if (key.equals(iconShown)) return;
        iconShown = key;
        Drawable icon = home.shownIcon(entry);
        // A copy of its own: the dock draws the same icon at another size.
        if (icon != null && icon.getConstantState() != null) icon = icon.getConstantState().newDrawable(home.getResources()).mutate();
        glow = colorOf(icon);
        Bitmap mark = TileArt.darkMark(icon);
        if (mark != null) watchIcon.setImageBitmap(mark);
        else watchIcon.setImageDrawable(icon);
    }

    /** The picture's own colour: its coloured pixels' average (a blue-grey when it has none). */
    private static int colorOf(Drawable icon) {
        if (icon == null) return NO_COLOR;
        try {
            Bitmap b = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            Rect was = icon.copyBounds();
            icon.setBounds(0, 0, 24, 24);
            icon.draw(new Canvas(b));
            icon.setBounds(was);
            long r = 0, g = 0, bl = 0, n = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 24; y++) {
                for (int x = 0; x < 24; x++) {
                    int c = b.getPixel(x, y);
                    Color.colorToHSV(c, hsv);
                    if (Color.alpha(c) < 128 || hsv[1] < 0.35f || hsv[2] < 0.35f) continue;
                    r += Color.red(c);
                    g += Color.green(c);
                    bl += Color.blue(c);
                    n++;
                }
            }
            b.recycle();
            return n < 12 ? NO_COLOR : Color.rgb((int) (r / n), (int) (g / n), (int) (bl / n));
        } catch (RuntimeException quiet) {
            Quiet.log("Scene:colorOf", quiet);
            return NO_COLOR;
        }
    }

    /** The colour as a card's ground: calm, and dark enough for white words. */
    private static int deep(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[1] = Math.min(hsv[1], 0.72f);
        hsv[2] = Math.min(hsv[2], 0.46f);
        return Color.HSVToColor(hsv);
    }

    private static int mix(int a, int b, float share) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * share),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * share),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * share));
    }

    // ---------------------------------------------------------------- the radio

    private void fillRadio() {
        QuranTvPlayer q = tv.quran;
        boolean surah = q.mode() == QuranTvPlayer.MODE_SURAH;
        String station = q.currentTitle();
        int dash = station.indexOf(" — ");
        radioTag.setText(surah ? Lang.t("القرآن الكريم") : Lang.t("● بث مباشر"));
        radioTitle.setText(dash > 0 ? station.substring(0, dash) : station);
        radioSub.setText(surah ? q.currentReciter().name : dash > 0 ? station.substring(dash + 3)
                : q.mode() == QuranTvPlayer.MODE_FM ? q.fmPlace() : Lang.t("القرآن الكريم"));
        radioCard.setContentDescription(radioTitle.getText() + "، " + radioSub.getText());
    }

    // ---------------------------------------------------------------- pieces

    private int u(float units) {
        return tv.px(units);
    }

    private boolean rtl() {
        return root.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
                || home.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    private TextView words(float size, boolean bold) {
        TextView t = tv.text("", size / GROWN, Color.WHITE, bold ? Ds.BOLD : Ds.REGULAR);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Puts {@code v} in {@code into}: sizes and margins in units (-1 and -2 as Android's); {@code side}: start or end. */
    private void place(FrameLayout into, View v, float w, float h, int gravity, float side, float top, float bottom) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w < 0 ? (int) w : u(w), h < 0 ? (int) h : u(h), gravity);
        if ((gravity & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) == Gravity.END) lp.setMarginEnd(u(side));
        else lp.setMarginStart(u(side));
        lp.topMargin = u(top);
        lp.bottomMargin = u(bottom);
        into.addView(v, lp);
    }

    /** A line of a card, at the reading side, {@code edge} units from its top or its bottom. */
    private TextView in(Card card, float size, boolean bold, int vertical, float side, float edge) {
        TextView t = words(size, bold);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (!bold) t.setTextColor(0xE6FFFFFF);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, vertical | Gravity.START);
        lp.setMarginStart(u(side));
        lp.setMarginEnd(u(side));
        if (vertical == Gravity.TOP) lp.topMargin = u(edge);
        else lp.bottomMargin = u(edge);
        card.body.addView(t, lp);
        return t;
    }

    private TextView line(LinearLayout into, float size, boolean bold, float top) {
        TextView t = words(size, bold);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setCompoundDrawablePadding(u(4));
        if (!bold) t.setTextColor(0xE6FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = u(top);
        into.addView(t, lp);
        return t;
    }

    private ImageView crest(int side) {
        ImageView v = new ImageView(home);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setPadding(u(9), u(9), u(9), u(9));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.WHITE);
        v.setBackground(circle);
        v.setElevation(u(4));
        place(matchCard.body, v, 58, 58, Gravity.TOP | side, 19, 19, 0);
        return v;
    }

    /** A team's name under its crest; a long one is written smaller before it is cut. */
    private TextView team(int side) {
        TextView t = words(12.5f, true);
        t.setGravity(Gravity.CENTER);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setAutoSizeTextTypeUniformWithConfiguration(u(9.5f), u(12.5f), Math.max(1, u(0.5f)), TypedValue.COMPLEX_UNIT_PX);
        t.setSingleLine(false); // a single line scrolls sideways, and then its size is never fitted
        t.setMaxLines(1);
        t.setShadowLayer(u(5), 0, u(1), 0x99000000);
        place(matchCard.body, t, 84, 21, Gravity.BOTTOM | side, 6, 0, 7);
        return t;
    }

    private GradientDrawable plate(int fill, int rim, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(u(radius));
        if (rim != 0) d.setStroke(Math.max(1, u(1)), rim);
        return d;
    }

    /** A card: its picture clipped to round corners with a soft shadow, the ring outside it under the remote. */
    private final class Card extends Soft.Press {
        final FrameLayout body;
        final Art art = new Art();

        Card() {
            super(home);
            setId(View.generateViewId());
            setFocusable(true);
            setClickable(true);
            setLongClickable(true);
            setClipChildren(false);
            body = new FrameLayout(home);
            body.setOutlineProvider(new Soft.Round(u(CORNER)));
            body.setClipToOutline(true);
            body.setElevation(u(8));
            body.setBackground(art);
            body.setForeground(plate(0, 0x26FFFFFF, CORNER));
            addView(body, new FrameLayout.LayoutParams(-1, -1));
            setOnFocusChangeListener((v, f) -> {
                boolean on = f && !v.isInTouchMode();
                Soft.ring(v, on ? new Ring(Ds.accent(stage.topLight())) : null, on);
                Soft.grow(v, on ? focusScale(Math.max(1f, v.getWidth() * 100f / u(100))) : 1f, u(8));
                if (v == watchCard) play.animate().alpha(on ? 1f : 0f).setDuration(Soft.ms(home, on)).start();
            });
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(u(PLACES[0]), u(CARD_H), Gravity.TOP | Gravity.START);
            lp.topMargin = u(CARDS_TOP);
            root.addView(this, lp);
        }
    }

    /** The remote's ring round a card: a dark line against the picture's edge, and the gold outside it. */
    private final class Ring extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final int color;
        private int alpha = 255;

        Ring(int color) {
            this.color = color;
            paint.setStyle(Paint.Style.STROKE);
        }

        @Override public void draw(Canvas c) {
            stroke(c, 0f, u(RING_GAP), 0xFF16131C);
            stroke(c, u(RING_GAP), u(RING), color);
        }

        private void stroke(Canvas c, float out, float wide, int col) {
            float d = out + wide / 2f;
            r.set(getBounds());
            r.inset(-d, -d);
            paint.setColor(col);
            paint.setAlpha(alpha);
            paint.setStrokeWidth(wide);
            c.drawRoundRect(r, u(CORNER) + d, u(CORNER) + d, paint);
        }

        @Override public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }

        @Override public int getAlpha() { return alpha; }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A card's ground: two colours, a picture over them, and the shades its words stand on. */
    private final class Art extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private Bitmap bitmap;
        /** The picture keeps its shape at the far side (a tall poster) in place of filling the card. */
        private boolean whole;
        float focusY = 0.5f;
        int veil;
        private int top = 0xFF1B2130, bottom = 0xFF0D111B;
        private int startColor, endColor, footColor;
        private float startTo, endTo, footTo;
        private Shader ground, start, end, foot, edge;
        private boolean stale = true;

        void base(int top, int bottom) {
            this.top = top;
            this.bottom = bottom;
            changed();
        }

        void picture(Bitmap b, boolean whole) {
            boolean arrives = bitmap == null && b != null && !Soft.still(home);
            bitmap = b;
            this.whole = whole;
            changed();
            if (!arrives) return;
            // A picture that comes late from the network fades in over the ground instead of jumping in.
            android.animation.ValueAnimator in = android.animation.ValueAnimator.ofInt(0, 255);
            in.setDuration(Soft.WINDOW_IN_MS);
            in.setInterpolator(Soft.ease());
            in.addUpdateListener(a -> {
                image.setAlpha((Integer) a.getAnimatedValue());
                invalidateSelf();
            });
            in.start();
        }

        /** The shade from the reading side, over {@code to} of the width; {@link #end}: from the far side. */
        void start(int color, float to) {
            startColor = color;
            startTo = to;
            changed();
        }

        void end(int color, float to) {
            endColor = color;
            endTo = to;
            changed();
        }

        void foot(int color, float to) {
            footColor = color;
            footTo = to;
            changed();
        }

        private void changed() {
            stale = true;
            invalidateSelf();
        }

        @Override protected void onBoundsChange(Rect b) {
            stale = true;
        }

        private void measure(int w, int h) {
            stale = false;
            boolean rtl = rtl();
            ground = new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP);
            start = side(startColor, startTo, rtl, w);
            end = side(endColor, endTo, !rtl, w);
            foot = footColor == 0 ? null : new LinearGradient(0, h, 0, h * (1f - footTo), Soft.fade(footColor), null,
                    Shader.TileMode.CLAMP);
            edge = null;
            if (bitmap == null) return;
            int bw = bitmap.getWidth(), bh = bitmap.getHeight();
            if (whole) {
                float iw = h * bw / (float) bh;
                src.set(0, 0, bw, bh);
                dst.set(rtl ? 0 : w - iw, 0, rtl ? iw : w, h);
                // Its inner side fades into the ground.
                int c = mix(top, bottom, 0.5f);
                float from = rtl ? iw + 1 : w - iw - 1, to = rtl ? iw * 0.6f : w - iw * 0.6f;
                edge = new LinearGradient(from, 0, to, 0, Soft.fade(c), null, Shader.TileMode.CLAMP);
            } else {
                float scale = Math.max(w / (float) bw, h / (float) bh);
                int cw = Math.min(bw, Math.round(w / scale)), ch = Math.min(bh, Math.round(h / scale));
                int x = (bw - cw) / 2, y = Math.round((bh - ch) * focusY);
                src.set(x, y, x + cw, y + ch);
                dst.set(0, 0, w, h);
            }
        }

        private Shader side(int color, float to, boolean fromRight, int w) {
            return color == 0 ? null : new LinearGradient(fromRight ? w : 0, 0, fromRight ? w * (1f - to) : w * to, 0,
                    Soft.fade(color), null, Shader.TileMode.CLAMP);
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            if (stale) measure(b.width(), b.height());
            shade(c, b, ground);
            if (bitmap != null && !bitmap.isRecycled()) c.drawBitmap(bitmap, src, dst, image);
            if (edge != null) {
                paint.setShader(edge);
                c.drawRect(dst, paint);
                paint.setShader(null);
            }
            if (veil != 0) c.drawColor(veil);
            shade(c, b, end);
            shade(c, b, start);
            shade(c, b, foot);
        }

        private void shade(Canvas c, Rect b, Shader s) {
            if (s == null) return;
            paint.setShader(s);
            c.drawRect(b, paint);
            paint.setShader(null);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter cf) { image.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** How far into the film or the episode, along the card's foot, from the reading side. */
    private final class ProgressLine extends View {
        private final Paint paint = new Paint();
        private float at;

        ProgressLine() {
            super(home);
        }

        void set(float to) {
            at = Math.max(0f, Math.min(1f, to));
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            paint.setColor(0x38FFFFFF);
            c.drawRect(0, 0, w, h, paint);
            paint.setColor(Color.WHITE);
            if (rtl()) c.drawRect(w * (1f - at), 0, w, h, paint);
            else c.drawRect(0, 0, w * at, h, paint);
        }
    }
}
