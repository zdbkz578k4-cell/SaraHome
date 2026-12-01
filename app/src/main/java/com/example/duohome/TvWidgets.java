package com.example.duohome;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Xml;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 4.11.0-tv: the home's row of widgets under the three cards (the owner's choice, 29 Nov 2026):
 * <ul>
 *   <li>«حديث اليوم» — today's hadith and today's line of poetry in turn (every 20 s, OK switches at once), each in
 *   its own colour, both checked for contrast against the card on the current theme;</li>
 *   <li>«البودكاست» — the three newest episodes of Arabic podcasts from their public feeds: podcast RSS (Thmanyah)
 *   and YouTube channels (no key, no account). An audio episode plays here (OK again pauses); a YouTube one opens in
 *   YouTube.</li>
 * </ul>
 * The sources are a pref (one per line: {@code rss:URL}, {@code yt:UC…} or {@code yth:@handle}); Settings edits it.
 */
final class TvWidgets {

    static final String PREF_ON = "home_widgets";
    static final String PREF_PODS = "pod_sources";
    static final String DEFAULT_PODS = "rss:https://files.hosting.thmanyah.com/podcasts/89/1713955813943-768/rss-feed.rss\n"
            + "yt:UCwjLh640nGXSGa9iHRS31ag\n"   // «إذاعة ثمانية» (@thmanyahPodcasts)
            + "yth:@mics";                       // Mics | مايكس
    // 4.11.2-tv: a new key, so the 4.11.0 list (three from one channel) is not shown again after the update.
    private static final String PREF_CACHE = "pod_cache_v3";
    private static final String PREF_CACHE_AT = "pod_cache_at";
    private static final long POD_EVERY_MS = 2L * 3600_000L;
    private static final long TURN_MS = 20_000L;
    /** 4.11.2-tv: the podcast card shows the next three episodes every half minute. */
    private static final long POD_TURN_MS = 30_000L;
    private static final int POD_POOL = 12;
    /** 4.11.4-tv: four episodes at a time. */
    static final int PER_PAGE = 4;
    /** 4.11.1-tv: the row fills what the cards leave; this is the least it may have. */
    static final float MIN_HEIGHT = 112f;
    /** 4.11.4-tv: the height the home's scale leaves for the row (the owner's TV gave it too little at 112). */
    static final float BUDGET = 150f;

    static final class Episode {
        String badge, show, title, thumb, audio, video;
        long at;

        JSONObject json() throws Exception {
            return new JSONObject().put("b", badge).put("s", show).put("t", title).put("i", thumb == null ? "" : thumb)
                    .put("a", audio == null ? "" : audio).put("v", video == null ? "" : video).put("at", at);
        }

        static Episode of(JSONObject o) {
            Episode e = new Episode();
            e.badge = o.optString("b");
            e.show = o.optString("s");
            e.title = o.optString("t");
            e.thumb = o.optString("i");
            e.audio = o.optString("a");
            e.video = o.optString("v");
            e.at = o.optLong("at");
            return e;
        }
    }

    private final TvHome h;
    final LinearLayout row;
    final FrameLayout hadithCard;
    private final TextView hadithHead;
    private final TextView hadithText;
    private final TextView hadithSecond;
    private final TextView hadithSource;
    private final View[] dots = new View[2];
    final LinearLayout podCard;
    private final TextView podHead;
    final List<View> podTiles = new ArrayList<>();
    private final List<Episode> episodes = new ArrayList<>();
    /** 4.11.2-tv: the first of the three episodes shown now (episodes holds up to POD_POOL). */
    private int podStart;
    /** The row's focusables, in reading order (start → end). */
    final List<View> focusables = new ArrayList<>();

    private boolean showingVerse;
    private int hadithColor = Color.WHITE, verseColor = 0xFFFFC98A, sourceColor = 0xB3FFFFFF;
    private boolean podLoading;
    private MediaPlayer player;
    private String playingUrl;
    private AudioFocusRequest focusRequest;

    private final Runnable turn = new Runnable() {
        @Override public void run() {
            showingVerse = !showingVerse;
            showWord(true);
            h.handlerPost(this, TURN_MS);
        }
    };

    private final Runnable podTurn = new Runnable() {
        @Override public void run() {
            h.handlerPost(this, POD_TURN_MS);
            // Not while the viewer is on an episode (it would change under the OK button) or one is playing.
            View f = h.view == null ? null : h.view.findFocus();
            if (episodes.size() <= PER_PAGE || podTiles.contains(f) || player != null) return;
            podStart = podStart + PER_PAGE >= episodes.size() ? 0 : podStart + PER_PAGE;
            showEpisodes();
        }
    };

    TvWidgets(TvHome home) {
        this.h = home;
        Context c = home.home;
        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);

        // ---- «حديث اليوم»
        hadithCard = new FrameLayout(c);
        hadithCard.setClipChildren(false);
        LinearLayout inner = new LinearLayout(c);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(h.px(16), h.px(10), h.px(16), h.px(10));
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        hadithHead = h.text(Lang.t("حديث اليوم"), 12.5f, Color.WHITE, 700);
        head.addView(hadithHead, new LinearLayout.LayoutParams(0, -2, 1f));
        for (int i = 0; i < 2; i++) {
            View d = new View(c);
            dots[i] = d;
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(h.px(7), h.px(7));
            dl.setMarginStart(h.px(4));
            head.addView(d, dl);
        }
        inner.addView(head, new LinearLayout.LayoutParams(-1, -2));
        // 4.11.1-tv: the text takes the card's free height and shrinks to fit it (a long hadith was cut on the TV).
        hadithText = h.text("", 15f, Color.WHITE, 700);
        hadithText.setLineSpacing(0f, 1.08f);
        hadithText.setTextDirection(View.TEXT_DIRECTION_RTL);
        hadithText.setGravity(Gravity.CENTER); // 4.11.4-tv: centred; a verse's two halves one above the other
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            int max = Math.round(hadithText.getTextSize());
            hadithText.setAutoSizeTextTypeUniformWithConfiguration(Math.max(1, Math.round(max * 0.55f)), max, 1,
                    android.util.TypedValue.COMPLEX_UNIT_PX);
        }
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, 0, 1f);
        tl.topMargin = h.px(4);
        inner.addView(hadithText, tl);
        hadithSecond = h.text("", 15f, Color.WHITE, 700);
        hadithSecond.setSingleLine(true);
        hadithSecond.setGravity(Gravity.CENTER);
        hadithSecond.setTextDirection(View.TEXT_DIRECTION_RTL);
        TvHome.fit(hadithSecond);
        inner.addView(hadithSecond, new LinearLayout.LayoutParams(-1, 0, 1f));
        hadithSource = h.text("", 10.5f, Color.WHITE, 400);
        hadithSource.setSingleLine(true);
        hadithSource.setGravity(Gravity.CENTER);
        hadithSource.setEllipsize(TextUtils.TruncateAt.END);
        hadithSource.setTextDirection(View.TEXT_DIRECTION_RTL);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = h.px(4);
        inner.addView(hadithSource, sl);
        hadithCard.addView(inner, new FrameLayout.LayoutParams(-1, -1));
        hadithCard.setFocusable(true);
        hadithCard.setClickable(true);
        hadithCard.setOnClickListener(v -> {
            showingVerse = !showingVerse;
            showWord(true);
            h.handlerRemove(turn);
            h.handlerPost(turn, TURN_MS);
        });
        TvFocus.decorate(hadithCard, h.px(22), 1.03f);
        row.addView(hadithCard, new LinearLayout.LayoutParams(0, -1, 0.58f)); // 4.11.4-tv: narrower; the podcasts get four
        focusables.add(hadithCard);

        // ---- «البودكاست»
        podCard = new LinearLayout(c);
        podCard.setOrientation(LinearLayout.VERTICAL);
        podCard.setPadding(h.px(12), h.px(8), h.px(12), h.px(10));
        podCard.setClipChildren(false);
        podCard.setClipToPadding(false);
        podHead = h.text(Lang.t("البودكاست · أحدث الحلقات"), 12.5f, Color.WHITE, 700);
        podCard.addView(podHead, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout tiles = new LinearLayout(c);
        tiles.setClipChildren(false);
        tiles.setClipToPadding(false);
        LinearLayout.LayoutParams tsl = new LinearLayout.LayoutParams(-1, 0, 1f);
        tsl.topMargin = h.px(6);
        podCard.addView(tiles, tsl);
        for (int i = 0; i < PER_PAGE; i++) {
            View tile = makeTile(c, i);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i > 0) l.setMarginStart(h.px(10));
            tiles.addView(tile, l);
            podTiles.add(tile);
            focusables.add(tile);
        }
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -1, 1.3f);
        pl.setMarginStart(h.px(14));
        row.addView(podCard, pl);

        loadCachedEpisodes();
        showEpisodes();
        showWord(false);
    }

    static boolean on(SharedPreferences prefs) {
        return prefs.getBoolean(PREF_ON, true);
    }

    // ---------------------------------------------------------------- style

    /** Card surfaces from TvHome; text colours chosen here and checked for contrast against the card. */
    void style(TvBackdrops.Theme theme, int cardFill) {
        int behind = composite(cardFill, theme.skyColors[Math.min(1, theme.skyColors.length - 1)]);
        boolean light = luminance(behind) > 0.45;
        int head = light ? 0xFF7A3FA8 : theme.gold;
        hadithColor = readable(light ? 0xFF1B1430 : 0xFFFFFFFF, behind);
        verseColor = readable(light ? 0xFF9A4A00 : 0xFFFFC98A, behind);
        sourceColor = readable(light ? 0xFF5B5470 : 0xB3E7E2F6, behind);
        hadithHead.setTextColor(readable(head, behind));
        podHead.setTextColor(readable(head, behind));
        for (View t : podTiles) {
            TextView title = t.findViewWithTag("title");
            TextView show = t.findViewWithTag("show");
            if (title != null) title.setTextColor(hadithColor);
            if (show != null) show.setTextColor(sourceColor);
        }
        showWord(false);
    }

    private static int composite(int over, int under) {
        float a = ((over >>> 24) & 0xFF) / 255f;
        int r = Math.round(Color.red(over) * a + Color.red(under) * (1 - a));
        int g = Math.round(Color.green(over) * a + Color.green(under) * (1 - a));
        int b = Math.round(Color.blue(over) * a + Color.blue(under) * (1 - a));
        return Color.rgb(r, g, b);
    }

    private static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    static double luminance(int c) {
        return 0.2126 * channel(Color.red(c)) + 0.7152 * channel(Color.green(c)) + 0.0722 * channel(Color.blue(c));
    }

    static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** The colour itself if it reads at 4.5:1 on {@code bg}; else moved toward black or white until it does. */
    static int readable(int color, int bg) {
        int opaque = composite(color, bg);
        if (contrast(opaque, bg) >= 4.5) return color;
        boolean darken = luminance(bg) > 0.45;
        int c = opaque;
        for (int i = 1; i <= 10 && contrast(c, bg) < 4.5; i++) {
            float f = i / 10f;
            int target = darken ? Color.BLACK : Color.WHITE;
            c = Color.rgb(Math.round(Color.red(opaque) + (Color.red(target) - Color.red(opaque)) * f),
                    Math.round(Color.green(opaque) + (Color.green(target) - Color.green(opaque)) * f),
                    Math.round(Color.blue(opaque) + (Color.blue(target) - Color.blue(opaque)) * f));
        }
        return c;
    }

    // ---------------------------------------------------------------- «حديث اليوم»

    private void showWord(boolean animate) {
        int day = DailyWord.today();
        final DailyWord.Item item = showingVerse ? DailyWord.verse(day) : DailyWord.hadith(h.home.prefs, day);
        Runnable fill = () -> {
            int color = item.verse() ? verseColor : hadithColor;
            boolean quoted = item.text.contains("«");
            hadithText.setText(item.verse() || quoted ? item.text : "«" + item.text + "»");
            hadithText.setTextColor(color);
            hadithText.setMaxLines(item.verse() ? 1 : 3);
            // A verse: the first half sits just above the middle and the second just below it.
            hadithText.setGravity(item.verse() ? Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM : Gravity.CENTER);
            hadithSecond.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
            hadithSecond.setPadding(0, item.verse() ? h.px(3) : 0, 0, 0);
            hadithSecond.setVisibility(item.verse() ? View.VISIBLE : View.GONE);
            hadithSecond.setText(item.verse() ? item.second : "");
            hadithSecond.setTextColor(color);
            hadithSource.setText(item.source);
            hadithSource.setTextColor(item.verse() ? (color & 0x00FFFFFF) | 0xCC000000 : sourceColor);
            for (int i = 0; i < 2; i++) {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(h.px(4));
                boolean on = (i == 1) == item.verse();
                g.setColor(on ? hadithHead.getCurrentTextColor() : (hadithHead.getCurrentTextColor() & 0x00FFFFFF) | 0x59000000);
                dots[i].setBackground(g);
                ViewGroupParams.width(dots[i], h.px(on ? 16 : 7));
            }
            hadithCard.setContentDescription(Lang.t("حديث اليوم") + ": " + item.text
                    + (item.verse() ? " — " + item.second : "") + " — " + item.source);
        };
        if (!animate || SaraTvMotion.reduceMotion(h.home)) {
            fill.run();
            return;
        }
        hadithCard.animate().alpha(0.15f).setDuration(220L).withEndAction(() -> {
            fill.run();
            hadithCard.animate().alpha(1f).setDuration(260L).start();
        }).start();
    }

    /** Small helper: change a view's layout width in place. */
    private static final class ViewGroupParams {
        static void width(View v, int w) {
            android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && lp.width != w) {
                lp.width = w;
                v.setLayoutParams(lp);
            }
        }
    }

    // ---------------------------------------------------------------- lifecycle

    void resume() {
        h.handlerRemove(turn);
        h.handlerPost(turn, TURN_MS);
        h.handlerRemove(podTurn);
        h.handlerPost(podTurn, POD_TURN_MS);
        final int day = DailyWord.today();
        if (DailyWord.needsFetch(h.home.prefs, day)) {
            Net.background("SaraDailyWord", () -> {
                if (DailyWord.fetch(h.home.prefs, day)) h.home.runOnUiThread(() -> showWord(false));
            });
        }
        long at = h.home.prefs.getLong(PREF_CACHE_AT, 0L);
        long now = System.currentTimeMillis();
        if (!podLoading && (episodes.isEmpty() || now < at || now - at > POD_EVERY_MS)) refreshEpisodes();
    }

    void pause() {
        h.handlerRemove(turn);
        h.handlerRemove(podTurn);
    }

    /** The podcast list changed in Settings: fetch again now. */
    void sourcesChanged() {
        h.home.prefs.edit().remove(PREF_CACHE_AT).apply();
        refreshEpisodes();
    }

    void destroy() {
        h.handlerRemove(turn);
        h.handlerRemove(podTurn);
        stopAudio();
    }

    // ---------------------------------------------------------------- «البودكاست»

    private View makeTile(Context c, int index) {
        LinearLayout tile = new LinearLayout(c);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setClipChildren(false);
        FrameLayout art = new FrameLayout(c);
        art.setTag("artbox");
        GradientDrawable ph = new GradientDrawable();
        ph.setCornerRadius(h.px(12));
        ph.setColor(0x33FFFFFF);
        art.setBackground(ph);
        art.setClipToOutline(true);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), h.px(12));
            }
        });
        ImageView img = new ImageView(c);
        img.setTag("art");
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(img, new FrameLayout.LayoutParams(-1, -1));
        TextView badge = h.text("", 9f, Color.WHITE, 700);
        badge.setTag("badge");
        badge.setPadding(h.px(6), h.px(1), h.px(6), h.px(1));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        bl.setMargins(h.px(5), h.px(5), h.px(5), h.px(5));
        art.addView(badge, bl);
        TextView play = h.text("▶", 10f, Color.WHITE, 700);
        play.setTag("play");
        play.setGravity(Gravity.CENTER);
        GradientDrawable pb = new GradientDrawable();
        pb.setShape(GradientDrawable.OVAL);
        pb.setColor(0x73000000);
        play.setBackground(pb);
        FrameLayout.LayoutParams ppl = new FrameLayout.LayoutParams(h.px(22), h.px(22), Gravity.BOTTOM | Gravity.END);
        ppl.setMargins(h.px(5), h.px(5), h.px(5), h.px(5));
        art.addView(play, ppl);
        tile.addView(art, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView title = h.text("", 10.5f, Color.WHITE, 700);
        title.setTag("title");
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ttl = new LinearLayout.LayoutParams(-1, -2);
        ttl.topMargin = h.px(4);
        tile.addView(title, ttl);
        TextView show = h.text("", 9f, Color.WHITE, 400);
        show.setTag("show");
        show.setSingleLine(true);
        show.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(show, new LinearLayout.LayoutParams(-1, -2));
        tile.setOnClickListener(v -> openEpisode(index));
        TvFocus.decorate(tile, h.px(12), 1.05f);
        return tile;
    }

    private void showEpisodes() {
        for (int i = 0; i < podTiles.size(); i++) {
            View tile = podTiles.get(i);
            int at = podStart + i;
            Episode e = at < episodes.size() ? episodes.get(at) : null;
            TextView title = tile.findViewWithTag("title");
            TextView show = tile.findViewWithTag("show");
            TextView badge = tile.findViewWithTag("badge");
            TextView play = tile.findViewWithTag("play");
            ImageView img = tile.findViewWithTag("art");
            if (e == null) {
                title.setText(i == 0 ? Lang.t(podLoading ? "جارٍ جلب الحلقات…" : "لا حلقات بعد") : "");
                show.setText("");
                badge.setVisibility(View.GONE);
                play.setVisibility(View.GONE);
                img.setImageDrawable(null);
                tile.setFocusable(i == 0);
                continue;
            }
            tile.setFocusable(true);
            title.setText(e.title);
            show.setText(e.show);
            badge.setVisibility(View.VISIBLE);
            badge.setText(e.video != null && !e.video.isEmpty() ? "YouTube" : e.badge);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(h.px(6));
            boolean yt = e.video != null && !e.video.isEmpty();
            bg.setColor(yt ? 0xFFFF0033 : 0xFFE8E3D4);
            badge.setBackground(bg);
            badge.setTextColor(yt ? Color.WHITE : 0xFF16130E);
            play.setVisibility(View.VISIBLE);
            play.setText(e.audio != null && e.audio.equals(playingUrl) ? "❚❚" : "▶");
            tile.setContentDescription(e.show + " — " + e.title);
            loadThumb(img, e.thumb);
        }
    }

    private void openEpisode(int index) {
        index += podStart;
        if (index >= episodes.size()) {
            if (!podLoading) refreshEpisodes();
            return;
        }
        Episode e = episodes.get(index);
        if (e.video != null && !e.video.isEmpty()) {
            stopAudio();
            if (h.quran != null && h.quran.isPlayingOrBuffering()) h.quran.pause();
            // 4.11.2-tv: «لا يعمل» on the owner's TV. YouTube for TV answers the watch link (not always vnd.youtube:),
            // so that is tried first, each intent only if an app on this TV takes it; then any app that opens YouTube
            // links (SmartTube and the like), then the phone app. Every failure is logged under «SaraPodcasts».
            String web = "https://www.youtube.com/watch?v=" + e.video;
            String[][] tries = {{web, "com.google.android.youtube.tv"},
                    {"vnd.youtube:" + e.video, "com.google.android.youtube.tv"},
                    {web, "com.google.android.youtube.googletv"},
                    {web, null},
                    {"vnd.youtube:" + e.video, null},
                    {web, "com.google.android.youtube"}};
            android.content.pm.PackageManager pm = h.home.getPackageManager();
            for (String[] t : tries) {
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(t[0])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (t[1] != null) i.setPackage(t[1]);
                    if (i.resolveActivity(pm) == null) continue;
                    h.home.startActivity(i);
                    return;
                } catch (Exception err) {
                    Net.warn("SaraPodcasts", "open " + t[0] + " in " + t[1], err);
                }
            }
            Toast.makeText(h.home, Lang.t("تعذّر فتح يوتيوب على هذا الجهاز"), Toast.LENGTH_LONG).show();
            return;
        }
        if (e.audio == null || e.audio.isEmpty()) return;
        if (e.audio.equals(playingUrl)) {
            stopAudio();
            showEpisodes();
            return;
        }
        playAudio(e);
    }

    private void playAudio(Episode e) {
        stopAudio();
        if (h.quran != null && h.quran.isPlayingOrBuffering()) h.quran.pause();
        AudioManager am = (AudioManager) h.home.getSystemService(Context.AUDIO_SERVICE);
        AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        if (am != null && android.os.Build.VERSION.SDK_INT >= 26) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(change -> {
                        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            h.home.runOnUiThread(() -> {
                                stopAudio();
                                showEpisodes();
                            });
                        }
                    }).build();
            am.requestAudioFocus(focusRequest);
        }
        try {
            MediaPlayer mp = new MediaPlayer();
            player = mp;
            playingUrl = e.audio;
            mp.setAudioAttributes(attrs);
            mp.setDataSource(e.audio);
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.setOnCompletionListener(p -> {
                stopAudio();
                showEpisodes();
            });
            mp.setOnErrorListener((p, what, extra) -> {
                stopAudio();
                showEpisodes();
                Toast.makeText(h.home, Lang.t("تعذّر تشغيل الحلقة"), Toast.LENGTH_SHORT).show();
                return true;
            });
            mp.prepareAsync();
            Toast.makeText(h.home, Lang.t("يُسمع الآن:") + " " + e.show, Toast.LENGTH_SHORT).show();
        } catch (Exception ex) {
            stopAudio();
            Toast.makeText(h.home, Lang.t("تعذّر تشغيل الحلقة"), Toast.LENGTH_SHORT).show();
        }
        showEpisodes();
    }

    void stopAudio() {
        if (player != null) {
            try {
                player.release();
            } catch (Exception ignored) {
                // gone
            }
            player = null;
        }
        playingUrl = null;
        if (focusRequest != null) {
            AudioManager am = (AudioManager) h.home.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocusRequest(focusRequest);
            focusRequest = null;
        }
    }

    private void loadCachedEpisodes() {
        episodes.clear();
        try {
            JSONArray a = new JSONArray(h.home.prefs.getString(PREF_CACHE, "[]"));
            for (int i = 0; i < a.length(); i++) episodes.add(Episode.of(a.getJSONObject(i)));
        } catch (Exception ignored) {
            // nothing kept
        }
    }

    private void refreshEpisodes() {
        podLoading = true;
        if (episodes.isEmpty()) showEpisodes();
        final SharedPreferences prefs = h.home.prefs;
        final String sources = prefs.getString(PREF_PODS, DEFAULT_PODS);
        Net.background("SaraPodcasts", () -> {
            List<Episode> all = new ArrayList<>();
            for (String line : sources.split("\n")) {
                String s = line.trim();
                if (s.isEmpty()) continue;
                try {
                    if (s.startsWith("rss:")) all.addAll(fetchRss(s.substring(4)));
                    else if (s.startsWith("yt:")) all.addAll(fetchYoutube(s.substring(3)));
                    else if (s.startsWith("yth:")) {
                        String id = resolveHandle(prefs, s.substring(4));
                        if (id != null) all.addAll(fetchYoutube(id));
                    }
                } catch (Exception e) {
                    Net.warn("SaraPodcasts", s, e);
                }
            }
            // 4.11.2-tv: in turns — the newest of each show, then the second of each, … (up to POD_POOL), so every
            // page of three mixes the shows instead of three from one channel.
            Collections.sort(all, (a, b) -> Long.compare(b.at, a.at));
            java.util.LinkedHashMap<String, List<Episode>> byShow = new java.util.LinkedHashMap<>();
            HashSet<String> seen = new HashSet<>();
            for (Episode e : all) {
                if (!arabic(e.title)) continue; // 4.11.3-tv: Arabic episodes only (Mics posts some in English)
                if (!seen.add(e.title)) continue;
                String key = e.show == null ? "" : e.show;
                List<Episode> l = byShow.get(key);
                if (l == null) byShow.put(key, l = new ArrayList<>());
                l.add(e);
            }
            List<Episode> top = new ArrayList<>();
            for (int round = 0; top.size() < POD_POOL; round++) {
                boolean any = false;
                for (List<Episode> l : byShow.values()) {
                    if (round < l.size() && top.size() < POD_POOL) {
                        top.add(l.get(round));
                        any = true;
                    }
                }
                if (!any) break;
            }
            final List<Episode> result = top;
            h.home.runOnUiThread(() -> {
                podLoading = false;
                if (!result.isEmpty()) {
                    episodes.clear();
                    episodes.addAll(result);
                    podStart = 0;
                    try {
                        JSONArray a = new JSONArray();
                        for (Episode e : result) a.put(e.json());
                        prefs.edit().putString(PREF_CACHE, a.toString()).putLong(PREF_CACHE_AT, System.currentTimeMillis()).apply();
                    } catch (Exception ignored) {
                        // shown anyway
                    }
                }
                showEpisodes();
            });
        });
    }

    /** 4.11.3-tv: a title is Arabic when most of its letters are Arabic («MICS - SAME DIFFERENT» is not). */
    static boolean arabic(String title) {
        if (title == null) return false;
        int ar = 0, letters = 0;
        for (int i = 0; i < title.length(); i++) {
            char c = title.charAt(i);
            if (!Character.isLetter(c)) continue;
            letters++;
            Character.UnicodeBlock b = Character.UnicodeBlock.of(c);
            if (b == Character.UnicodeBlock.ARABIC || b == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A
                    || b == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B) ar++;
        }
        return letters > 0 && ar * 2 > letters;
    }

    /** Podcast RSS: the three newest items with an audio enclosure. */
    static List<Episode> fetchRss(String url) throws Exception {
        byte[] body = Net.get(url, 6_000_000, "application/rss+xml, application/xml, text/xml");
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        p.setInput(new ByteArrayInputStream(body), null);
        List<Episode> out = new ArrayList<>();
        String show = "", showImage = "";
        Episode cur = null;
        String tag = null;
        boolean inImage = false;
        String badge = url.contains("thmanyah") ? Lang.t("ثمانية") : Lang.t("بودكاست");
        SimpleDateFormat rfc = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US);
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT && out.size() < 6; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG) {
                tag = p.getName();
                if ("item".equals(tag)) {
                    cur = new Episode();
                    cur.badge = badge;
                    cur.show = show;
                    cur.thumb = showImage;
                } else if ("image".equals(tag) && cur == null) {
                    inImage = true;
                } else if ("enclosure".equals(tag) && cur != null) {
                    String type = p.getAttributeValue(null, "type");
                    if (type == null || type.startsWith("audio")) cur.audio = p.getAttributeValue(null, "url");
                } else if ("itunes:image".equals(tag)) {
                    String href = p.getAttributeValue(null, "href");
                    if (href != null) {
                        if (cur != null) cur.thumb = href; else showImage = href;
                    }
                }
            } else if (ev == XmlPullParser.TEXT && tag != null) {
                String t = p.getText().trim();
                if (t.isEmpty()) continue;
                if (cur == null) {
                    if ("title".equals(tag) && !inImage && show.isEmpty()) show = t;
                    else if ("url".equals(tag) && inImage && showImage.isEmpty()) showImage = t;
                } else if ("title".equals(tag) && cur.title == null) {
                    cur.title = t;
                } else if ("pubDate".equals(tag)) {
                    try {
                        cur.at = rfc.parse(t).getTime();
                    } catch (Exception ignored) {
                        // undated
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                if ("image".equals(p.getName())) inImage = false;
                if ("item".equals(p.getName()) && cur != null) {
                    if (cur.title != null && cur.audio != null) out.add(cur);
                    cur = null;
                }
                tag = null;
            }
        }
        return out;
    }

    /** A YouTube channel's newest full videos (its uploads without Shorts), from the public feed. */
    static List<Episode> fetchYoutube(String channelId) throws Exception {
        byte[] body;
        try {
            body = Net.get("https://www.youtube.com/feeds/videos.xml?playlist_id=UULF" + channelId.substring(2), 2_000_000, null);
        } catch (Exception noShortsFeed) {
            body = Net.get("https://www.youtube.com/feeds/videos.xml?channel_id=" + channelId, 2_000_000, null);
        }
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        p.setInput(new ByteArrayInputStream(body), null);
        List<Episode> out = new ArrayList<>();
        Episode cur = null;
        String tag = null;
        String author = "";
        boolean inAuthor = false;
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
        for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT && out.size() < 6; ev = p.next()) {
            if (ev == XmlPullParser.START_TAG) {
                tag = p.getName();
                if ("entry".equals(tag)) {
                    cur = new Episode();
                    cur.badge = "YouTube";
                    cur.show = author;
                } else if ("author".equals(tag)) {
                    inAuthor = true;
                } else if ("media:thumbnail".equals(tag) && cur != null) {
                    cur.thumb = p.getAttributeValue(null, "url");
                }
            } else if (ev == XmlPullParser.TEXT && tag != null) {
                String t = p.getText().trim();
                if (t.isEmpty()) continue;
                if ("name".equals(tag) && inAuthor) {
                    if (cur == null) author = t; else cur.show = t;
                } else if (cur != null && "yt:videoId".equals(tag)) {
                    cur.video = t;
                } else if (cur != null && "title".equals(tag) && cur.title == null) {
                    cur.title = t;
                } else if (cur != null && "published".equals(tag)) {
                    try {
                        cur.at = iso.parse(t).getTime();
                    } catch (Exception ignored) {
                        // undated
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                if ("author".equals(p.getName())) inAuthor = false;
                if ("entry".equals(p.getName()) && cur != null) {
                    if (cur.video != null && cur.title != null) out.add(cur);
                    cur = null;
                }
                tag = null;
            }
        }
        return out;
    }

    private static final Pattern CHANNEL_ID = Pattern.compile("\"(?:channelId|externalId)\"\\s*:\\s*\"(UC[0-9A-Za-z_-]{22})\"");
    private static final Pattern CANONICAL = Pattern.compile("youtube\\.com/channel/(UC[0-9A-Za-z_-]{22})");

    /** «@mics» → its UC… id, from the channel page (kept, so the page is read once). */
    static String resolveHandle(SharedPreferences prefs, String handle) {
        String h = handle.startsWith("@") ? handle : "@" + handle;
        String key = "pod_yt_" + h.toLowerCase(Locale.ROOT);
        String kept = prefs.getString(key, null);
        if (kept != null) return kept;
        try {
            String page = Net.getText("https://www.youtube.com/" + Uri.encode(h, "@"), 4_000_000, "text/html");
            Matcher m = CANONICAL.matcher(page);
            String id = m.find() ? m.group(1) : null;
            if (id == null) {
                Matcher m2 = CHANNEL_ID.matcher(page);
                id = m2.find() ? m2.group(1) : null;
            }
            if (id != null) prefs.edit().putString(key, id).apply();
            return id;
        } catch (Exception e) {
            Net.warn("SaraPodcasts", "handle " + h, e);
            return null;
        }
    }

    /**
     * Turns what the owner types in Settings into a source line: a YouTube link or @handle, a channel id, or an RSS
     * link. Null if it is none of these.
     */
    static String sourceFrom(String typed) {
        String s = typed == null ? "" : typed.trim();
        if (s.isEmpty()) return null;
        Matcher id = Pattern.compile("(UC[0-9A-Za-z_-]{22})").matcher(s);
        if (s.contains("youtube.com/channel/") && id.find()) return "yt:" + id.group(1);
        Matcher handle = Pattern.compile("(?:youtube\\.com/)?(@[0-9A-Za-z._-]+)").matcher(s);
        if (handle.find() && (s.startsWith("@") || s.contains("youtube.com/@"))) return "yth:" + handle.group(1);
        if (s.matches("UC[0-9A-Za-z_-]{22}")) return "yt:" + s;
        if (s.startsWith("http://") || s.startsWith("https://")) return "rss:" + s;
        return null;
    }

    // ---------------------------------------------------------------- thumbnails

    private final java.util.WeakHashMap<ImageView, String> thumbFor = new java.util.WeakHashMap<>();

    private void loadThumb(final ImageView img, final String url) {
        if (url == null || url.isEmpty()) {
            thumbFor.remove(img);
            img.setImageDrawable(null);
            return;
        }
        if (url.equals(thumbFor.get(img)) && img.getDrawable() != null) return;
        final File file = new File(new File(h.home.getCacheDir(), "pods"), Integer.toHexString(url.hashCode()) + ".img");
        thumbFor.put(img, url);
        Net.background("SaraPodThumb", () -> {
            try {
                if (!file.exists()) {
                    byte[] data = Net.get(url, 3_000_000, "image/*");
                    File dir = file.getParentFile();
                    if (dir != null) dir.mkdirs();
                    try (FileOutputStream out = new FileOutputStream(file)) {
                        out.write(data);
                    }
                }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getPath(), o);
                int sample = 1;
                while (o.outWidth / (sample * 2) >= 360) sample *= 2;
                BitmapFactory.Options d = new BitmapFactory.Options();
                d.inSampleSize = sample;
                final Bitmap bmp = BitmapFactory.decodeFile(file.getPath(), d);
                h.home.runOnUiThread(() -> {
                    if (url.equals(thumbFor.get(img))) img.setImageBitmap(bmp);
                });
            } catch (Exception e) {
                Net.warn("SaraPodThumb", "thumb", e);
            }
        });
    }
}
