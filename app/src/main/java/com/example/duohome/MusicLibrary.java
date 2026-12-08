package com.example.duohome;

import android.Manifest;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;

/**
 * 4.9.3-car: «مكتبتي الغنائية», tied to Sara Home's player. The owner chose the artists (they can add or remove any).
 * Two ways to listen, both lawful:
 * <ul>
 *   <li>the owner's own songs on the box or a USB stick (Android's media store), found under each artist by the
 *       artist tag (Arabic or Latin spelling), played inside Sara Home: the home's media card, the steering wheel
 *       and the car's screen control them like the Quran and the radio;</li>
 *   <li>a music app on the box (Anghami, Spotify, YouTube Music, YouTube): one touch asks it to play the artist
 *       ("play from search"); what it plays then shows on the home's media card with its controls.</li>
 * </ul>
 */
final class MusicLibrary {
    static final String PREF_ARTISTS = "music_artists";
    static final int REQ_AUDIO = 1003;
    /** The owner's list (4.9.3-car), with the Latin spellings song files often carry. */
    private static final String[][] DEFAULT = {
            {"محمد عبده", "mohammed abdu", "mohamed abdo", "mohammad abdo"},
            {"وردة الجزائرية", "warda"},
            {"فريد الأطرش", "farid al atrash", "farid el atrache", "farid alatrash"},
            {"عبادي الجوهر", "abadi al johar", "abadi aljohar", "abadi al jawhar"},
            {"عبدالحليم حافظ", "abdel halim hafez", "abdelhalim hafez", "abdel halim", "عبد الحليم حافظ"},
            {"أم كلثوم", "umm kulthum", "oum kalthoum", "om kalthoum", "um kalthum"},
            {"فايزة أحمد", "fayza ahmed", "faiza ahmed"},
            {"فيروز", "fairuz", "fairouz", "feyrouz"},
            {"عبدالكريم عبدالقادر", "abdulkarim abdulqader", "abdul karim abdul qader", "عبد الكريم عبد القادر"},
            {"عبدالله الرويشد", "abdullah al rowaished", "abdallah al rowaished", "abdullah alruwaished", "عبد الله الرويشد"},
            {"طلال مداح", "talal maddah", "talal madah"}};
    /** English Wikipedia pages of the owner's artists; their photo is the page's free-licensed image (Wikimedia Commons). */
    private static final String[][] WIKI = {
            {"محمد عبده", "Mohammed Abdu"}, {"وردة الجزائرية", "Warda Al-Jazairia"}, {"فريد الأطرش", "Farid al-Atrash"},
            {"عبادي الجوهر", "Abadi al-Johar"}, {"عبدالحليم حافظ", "Abdel Halim Hafez"}, {"أم كلثوم", "Umm Kulthum"},
            {"فايزة أحمد", "Fayza Ahmed"}, {"فيروز", "Fairuz"}, {"عبدالكريم عبدالقادر", "Abdulkarim Abdulqader"},
            {"عبدالله الرويشد", "Abdallah Al Rowaished"}, {"طلال مداح", "Talal Maddah"}};
    static final int REQ_PHOTO = 4301;
    private static final java.util.Map<String, android.graphics.Bitmap> PHOTOS = new java.util.HashMap<>();
    private static final java.util.Set<String> TRIED = new java.util.HashSet<>();
    private String photoFor;
    /** In the order a touch on an artist prefers them (the owner can pick another). */
    private static final String[][] APPS = {
            {"com.google.android.apps.youtube.music", "يوتيوب ميوزك"},
            {"com.anghami", "أنغامي"},
            {"com.spotify.music", "سبوتيفاي"},
            {"com.google.android.youtube", "يوتيوب"}};
    static final String PREF_APP = "music_app";
    /** 4.9.5-car: «إذاعات الطرب»: stations of the radio page that carry the old songs, live inside Sara Home. */
    private static final String[][] TARAB = {
            {"khaleejiya", "طرب خليجي"}, {"jeddah", "الأغنية السعودية"}, {"kuwait", "الأغنية الكويتية"},
            {"vdl", "صباحيات فيروز"}, {"khuzama", "الطرب والشعر"}, {"damascus", "الطرب الشامي"}};
    private static final int[][] COLORS = {
            {0xFFF2C46D, 0xFF8A5A2E}, {0xFF9AD1FF, 0xFF3B6FB0}, {0xFFF5A3C7, 0xFF8C3A64}, {0xFFA8E6B8, 0xFF2F7A4A},
            {0xFFD7C2FF, 0xFF5B3FA0}, {0xFFFFC09A, 0xFF9A4A22}, {0xFF9FE3E0, 0xFF2A6F7A}};

    private final CarHome tv;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout page;
    private LinearLayout body;
    private TextView barTitle, barArtist;
    private ImageView barPlay;
    private TextView[] tabs;
    private int tab;
    private List<QuranPlayer.Song> songs;

    MusicLibrary(CarHome tv) {
        this.tv = tv;
    }

    private int px(float v) {
        int w = tv.view.getWidth(), h = tv.view.getHeight();
        float u = w > 0 && h > 0 ? Math.min(w / 1280f, h / 720f) : 1f;
        return Math.round(v * u);
    }

    private boolean light() {
        return tv.theme.light;
    }

    private int ink() {
        return light() ? 0xFF1B1915 : 0xFFF4F1EA;
    }

    private int sub() {
        return light() ? 0xFF6C665B : 0xFF9AA6BD;
    }

    // ---------------------------------------------------------------- the artists

    List<String> artists() {
        List<String> out = new ArrayList<>();
        String saved = tv.home.prefs.getString(PREF_ARTISTS, null);
        if (saved == null) {
            for (String[] a : DEFAULT) out.add(a[0]);
            return out;
        }
        try {
            JSONArray a = new JSONArray(saved);
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {
        }
        return out;
    }

    private void saveArtists(List<String> list) {
        tv.home.prefs.edit().putString(PREF_ARTISTS, new JSONArray(list).toString()).apply();
    }

    /** The names a song's artist tag may carry for this artist. */
    private static List<String> spellings(String name) {
        List<String> out = new ArrayList<>();
        out.add(ArabicText.normalize(name).replace(" ", ""));
        for (String[] a : DEFAULT) {
            if (a[0].equals(name)) {
                for (int i = 1; i < a.length; i++) out.add(ArabicText.normalize(a[i]).replace(" ", ""));
            }
        }
        return out;
    }

    private static boolean byArtist(QuranPlayer.Song s, List<String> names) {
        String tag = ArabicText.normalize(s.artist + " " + s.title).replace(" ", "");
        for (String n : names) if (!n.isEmpty() && tag.contains(n)) return true;
        return false;
    }

    // ---------------------------------------------------------------- the songs on the box

    private boolean canRead() {
        String perm = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        return tv.home.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void askRead() {
        String perm = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
        try {
            tv.home.requestPermissions(new String[]{perm}, REQ_AUDIO);
        } catch (Exception ignored) {
        }
    }

    /** Every song in the box's media store (its memory, a USB stick, a card), read once per opening. */
    private List<QuranPlayer.Song> songs() {
        if (songs != null) return songs;
        List<QuranPlayer.Song> out = new ArrayList<>();
        if (!canRead()) return out;
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] cols = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST};
        try (Cursor c = tv.home.getContentResolver().query(base, cols, MediaStore.Audio.Media.IS_MUSIC + "!=0", null,
                MediaStore.Audio.Media.ARTIST + ", " + MediaStore.Audio.Media.TITLE)) {
            while (c != null && c.moveToNext()) {
                long id = c.getLong(0);
                String title = c.getString(1);
                String artist = c.getString(2);
                if (artist == null || "<unknown>".equals(artist)) artist = "";
                out.add(new QuranPlayer.Song(ContentUris.withAppendedId(base, id).toString(), title == null ? "" : title, artist));
            }
        } catch (Exception e) {
            Net.warn("music store", e);
        }
        songs = out;
        return out;
    }

    void permissionAnswered() {
        songs = null;
        if (page != null) fill();
    }

    // ---------------------------------------------------------------- the page

    boolean showing() {
        return page != null;
    }

    void open() {
        if (page != null) close();
        songs = null;
        page = new FrameLayout(tv.home);
        page.setBackgroundColor(light() ? 0xFFF4EFE6 : 0xFF0A0F1A);
        page.setClickable(true);
        page.setLayoutDirection(L10n.dir());
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(28), px(20), px(28), px(20));

        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label(L10n.t("مكتبتي الغنائية"), 30, ink(), true, Gravity.START), new LinearLayout.LayoutParams(0, -2, 1f));
        String[] chosen = app();
        if (chosen != null) {
            LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(-2, px(52));
            xl.setMarginStart(px(10));
            head.addView(pill(L10n.t("التشغيل عبر:") + " " + L10n.t(chosen[1]) + " ▾", false, v -> chooseApp()), xl);
        }
        String[] names = {L10n.t("الفنانون"), L10n.t("أغانيّ المحفوظة")};
        tabs = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            tabs[i] = pill(names[i], false, v -> {
                tab = k;
                fill();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, px(52));
            lp.setMarginStart(px(10));
            head.addView(tabs[i], lp);
        }
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, px(52));
        al.setMarginStart(px(10));
        head.addView(pill(L10n.t("＋ فنان"), false, v -> addArtist()), al);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, px(52));
        cl.setMarginStart(px(10));
        head.addView(pill(L10n.t("إغلاق"), false, v -> close()), cl);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(tv.home);
        body = new LinearLayout(tv.home);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1f);
        sl.topMargin = px(14);
        col.addView(scroll, sl);

        // The player bar: what Sara Home plays now, with its buttons.
        LinearLayout bar = new LinearLayout(tv.home);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(24), 0, px(24), 0);
        bar.setBackground(new LiquidGlass.Pane(bar, null, light(), light() ? 0x61FFFFFF : 0x1AFFFFFF, px(999), 0, false));
        LiquidGlass.Pane.shadow(bar, px(999), px(8));
        LinearLayout words = new LinearLayout(tv.home);
        words.setOrientation(LinearLayout.VERTICAL);
        barTitle = label("", 20, ink(), true, Gravity.START);
        barTitle.setSingleLine(true);
        barArtist = label("", 15, sub(), false, Gravity.START);
        barArtist.setSingleLine(true);
        words.addView(barTitle);
        words.addView(barArtist);
        bar.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(round(HomeDeck.DeckIcon.PREV, false, v -> { tv.quran.skip(false); later(); }), new LinearLayout.LayoutParams(px(56), px(56)));
        barPlay = round(HomeDeck.DeckIcon.PLAY, true, v -> { tv.quran.togglePlayPause(); later(); });
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(62), px(62));
        pl.setMargins(px(10), 0, px(10), 0);
        bar.addView(barPlay, pl);
        bar.addView(round(HomeDeck.DeckIcon.NEXT, false, v -> { tv.quran.skip(true); later(); }), new LinearLayout.LayoutParams(px(56), px(56)));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, px(80));
        bl.topMargin = px(14);
        col.addView(bar, bl);

        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
        tv.view.addView(page, new FrameLayout.LayoutParams(-1, -1));
        SaraMotion.openFrom(page);
        page.setElevation(px(20));
        fill();
        handler.post(barTick);
    }

    void close() {
        handler.removeCallbacks(barTick);
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
    }

    private final Runnable barTick = new Runnable() {
        @Override
        public void run() {
            if (page == null) return;
            updateBar();
            handler.postDelayed(this, 1000L);
        }
    };

    private void later() {
        handler.postDelayed(this::updateBar, 300L);
    }

    private void updateBar() {
        QuranPlayer q = tv.quran;
        boolean ours = (q.mode() == QuranPlayer.MODE_MUSIC && q.currentSong() != null) || q.mode() == QuranPlayer.MODE_FM;
        boolean playing = ours && q.isPlayingOrBuffering();
        barTitle.setText(ours ? q.currentTitle() : L10n.t("اختر فنانًا أو أغنية"));
        barArtist.setText(ours ? q.currentSubtitle() + "  ·  " + (playing ? L10n.t("يُشغَّل الآن") : L10n.t("متوقف"))
                : L10n.t("أغانيك تُشغَّل هنا، وتطبيقات الموسيقى تظهر في بطاقة التشغيل في الرئيسية"));
        barPlay.setImageDrawable(new HomeDeck.DeckIcon(playing ? HomeDeck.DeckIcon.PAUSE : HomeDeck.DeckIcon.PLAY,
                light() ? 0xFFFFFFFF : 0xFF1A1408, px(26)));
    }

    private void fill() {
        if (body == null) return;
        for (int i = 0; i < tabs.length; i++) styleTab(tabs[i], i == tab);
        body.removeAllViews();
        if (tab == 0) fillArtists();
        else fillSongs(null, null);
    }

    private TextView section(String s) {
        TextView t = label(s, 20, light() ? 0xFF8A5A2E : 0xFFF2C46D, true, Gravity.START);
        t.setPadding(px(4), px(10), px(4), px(6));
        body.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private void fillTarab() {
        section(L10n.t("إذاعات الطرب — بث مباشر داخل سارة هوم"));
        LinearLayout row = null;
        for (int i = 0; i < TARAB.length; i++) {
            final RadioStations.Station st = RadioStations.byId(TARAB[i][0]);
            if (st == null) continue;
            if (row == null || row.getChildCount() >= 3) {
                row = new LinearLayout(tv.home);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.topMargin = px(8);
                body.addView(row, rl);
            }
            LinearLayout cell = new LinearLayout(tv.home);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setPadding(px(14), px(10), px(14), px(10));
            GradientDrawable g = new GradientDrawable();
            g.setColor(light() ? 0xB3FFFFFF : 0x14FFFFFF);
            g.setCornerRadius(px(18));
            cell.setBackground(g);
            int logo = RadioStations.logo(tv.home, st.id);
            View icon;
            if (logo != 0) {
                ImageView iv = new ImageView(tv.home);
                iv.setImageResource(logo);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View v, android.graphics.Outline o) {
                        o.setOval(0, 0, v.getWidth(), v.getHeight());
                    }
                });
                iv.setClipToOutline(true);
                icon = iv;
            } else {
                TextView d = label(st.shortName, 12, 0xFFFFFFFF, true, Gravity.CENTER);
                GradientDrawable dg = new GradientDrawable();
                dg.setShape(GradientDrawable.OVAL);
                dg.setColor(RadioStations.COLORS[st.tab][light() ? 0 : 1]);
                d.setBackground(dg);
                icon = d;
            }
            cell.addView(icon, new LinearLayout.LayoutParams(px(48), px(48)));
            LinearLayout w = new LinearLayout(tv.home);
            w.setOrientation(LinearLayout.VERTICAL);
            w.setPadding(px(12), 0, px(4), 0);
            TextView n = label(L10n.t(st.name), 18, ink(), true, Gravity.START);
            n.setSingleLine(true);
            w.addView(n);
            w.addView(label(L10n.t(TARAB[i][1]), 14, sub(), false, Gravity.START));
            cell.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
            cell.setClickable(true);
            cell.setContentDescription(st.name);
            cell.setOnClickListener(v -> {
                tv.quran.selectFm(st.id, true);
                later();
            });
            CarUi.pressable(cell, px(18));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
            if (row.getChildCount() > 0) cl.setMarginStart(px(10));
            row.addView(cell, cl);
        }
    }

    private void fillArtists() {
        section(app() != null ? L10n.t("لمسة واحدة: تبدأ أغاني الفنان فورًا في") + " " + L10n.t(app()[1])
                : L10n.t("فنانوك"));
        List<String> names = artists();
        List<QuranPlayer.Song> all = songs();
        LinearLayout row = null;
        int cols = 6;
        for (int i = 0; i < names.size(); i++) {
            final String name = names.get(i);
            if (row == null || row.getChildCount() >= cols) {
                row = new LinearLayout(tv.home);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (body.getChildCount() > 0) rl.topMargin = px(8);
                body.addView(row, rl);
            }
            int count = 0;
            List<String> sp = spellings(name);
            for (QuranPlayer.Song s : all) if (byArtist(s, sp)) count++;
            LinearLayout cell = new LinearLayout(tv.home);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, px(12), 0, px(12));
            FrameLayout av = new FrameLayout(tv.home);
            TextView letter = label(initial(name), 46, 0xFFFFFFFF, true, Gravity.CENTER);
            int[] c = COLORS[i % COLORS.length];
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, c);
            g.setShape(GradientDrawable.OVAL);
            letter.setBackground(g);
            av.addView(letter, new FrameLayout.LayoutParams(-1, -1));
            ImageView photo = new ImageView(tv.home);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setOval(0, 0, v.getWidth(), v.getHeight());
                }
            });
            photo.setClipToOutline(true);
            av.addView(photo, new FrameLayout.LayoutParams(-1, -1));
            View ring = new View(tv.home);
            GradientDrawable rg = new GradientDrawable();
            rg.setShape(GradientDrawable.OVAL);
            rg.setStroke(Math.max(1, px(3)), light() ? 0x40FFFFFF : 0x33F2C46D);
            ring.setBackground(rg);
            av.addView(ring, new FrameLayout.LayoutParams(-1, -1));
            showPhoto(name, photo);
            cell.addView(av, new LinearLayout.LayoutParams(px(118), px(118)));
            TextView n = label(name, 19, ink(), true, Gravity.CENTER);
            n.setSingleLine(true);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
            nl.topMargin = px(10);
            cell.addView(n, nl);
            String line = app() != null ? L10n.t("▶ تشغيل فوري") : count == 0 ? L10n.t("لا تطبيق موسيقى") : count + " " + L10n.t("أغنية محفوظة");
            if (app() != null && count > 0) line += " · " + count + " " + L10n.t("محفوظة");
            cell.addView(label(line, 14, sub(), false, Gravity.CENTER));
            cell.setClickable(true);
            cell.setContentDescription(name);
            cell.setOnClickListener(v -> touch(name));
            cell.setOnLongClickListener(v -> {
                artistMenu(name);
                return true;
            });
            CarUi.pressable(cell, px(24));
            row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        if (row != null) while (row.getChildCount() < cols) row.addView(new View(tv.home), new LinearLayout.LayoutParams(0, 1, 1f));
        fillTarab();
        TextView hint = label(L10n.t("ضغطة طويلة على الفنان: أغانيك المحفوظة له، وتطبيقات أخرى، وصورته، وإزالته")
                + "\n" + L10n.t("الصور من ويكيميديا كومنز بتراخيص حرة، أو صورة تختارها من العلبة"), 15, sub(), false, Gravity.CENTER);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = px(16);
        body.addView(hint, hl);
    }

    private static String initial(String name) {
        String n = name.trim();
        if (n.startsWith("عبد") && n.length() > 3) return "ع";
        return n.isEmpty() ? "♪" : n.substring(0, 1);
    }

    /** A song list: all songs, or one artist's ({@code names} the spellings). */
    private void fillSongs(String artist, List<String> names) {
        if (!canRead()) {
            body.addView(label(L10n.t("اسمح لسارة هوم بقراءة الأغاني المحفوظة في العلبة أو على فلاشة USB"), 19, sub(), false, Gravity.CENTER),
                    new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, px(56));
            gl.gravity = Gravity.CENTER_HORIZONTAL;
            gl.topMargin = px(16);
            body.addView(pill(L10n.t("السماح"), true, v -> askRead()), gl);
            return;
        }
        final List<QuranPlayer.Song> list = new ArrayList<>();
        for (QuranPlayer.Song s : songs()) if (names == null || byArtist(s, names)) list.add(s);
        if (artist != null) {
            LinearLayout top = new LinearLayout(tv.home);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(label(artist, 24, ink(), true, Gravity.START), new LinearLayout.LayoutParams(0, -2, 1f));
            if (!list.isEmpty()) top.addView(pill(L10n.t("▶ تشغيل الكل"), true, v -> play(list, 0)), new LinearLayout.LayoutParams(-2, px(52)));
            body.addView(top, new LinearLayout.LayoutParams(-1, -2));
        }
        if (list.isEmpty()) {
            body.addView(label(artist == null ? L10n.t("لا أغاني في العلبة بعد. انسخ أغانيك إليها أو صِل فلاشة USB")
                    : L10n.t("لا أغاني محفوظة لهذا الفنان"), 19, sub(), false, Gravity.CENTER), new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (int i = 0; i < list.size() && i < 400; i++) {
            final int k = i;
            QuranPlayer.Song s = list.get(i);
            LinearLayout r = new LinearLayout(tv.home);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(px(18), px(10), px(18), px(10));
            GradientDrawable g = new GradientDrawable();
            g.setColor(light() ? 0xB3FFFFFF : 0x14FFFFFF);
            g.setCornerRadius(px(18));
            r.setBackground(g);
            ImageView ic = new ImageView(tv.home);
            ic.setImageDrawable(new HomeDeck.DeckIcon(HomeDeck.DeckIcon.NOTE, light() ? 0xFF8A5A2E : 0xFFF2C46D, px(22)));
            r.addView(ic, new LinearLayout.LayoutParams(px(30), px(30)));
            LinearLayout w = new LinearLayout(tv.home);
            w.setOrientation(LinearLayout.VERTICAL);
            w.setPadding(px(14), 0, px(14), 0);
            TextView t = label(s.title, 19, ink(), true, Gravity.START);
            t.setSingleLine(true);
            w.addView(t);
            TextView a = label(s.artist, 14, sub(), false, Gravity.START);
            a.setSingleLine(true);
            w.addView(a);
            r.addView(w, new LinearLayout.LayoutParams(0, -2, 1f));
            r.setClickable(true);
            r.setOnClickListener(v -> play(list, k));
            CarUi.pressable(r, px(18));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(8);
            body.addView(r, lp);
        }
    }

    private void play(List<QuranPlayer.Song> list, int index) {
        tv.quran.playMusic(list, index);
        later();
    }

    /** One artist: their saved songs, or the music apps on the box. */
    private void artist(final String name) {
        final List<String> sp = spellings(name);
        int saved = 0;
        for (QuranPlayer.Song s : songs()) if (byArtist(s, sp)) saved++;
        final List<String> rows = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        if (saved > 0) {
            rows.add(L10n.t("أغانيّ المحفوظة") + " (" + saved + ")");
            acts.add(() -> {
                tab = 1;
                for (int i = 0; i < tabs.length; i++) styleTab(tabs[i], false);
                body.removeAllViews();
                fillSongs(name, sp);
            });
        }
        PackageManager pm = tv.home.getPackageManager();
        for (String[] app : APPS) {
            if (pm.getLaunchIntentForPackage(app[0]) == null) continue;
            rows.add(L10n.t("شغّل في") + " " + L10n.t(app[1]));
            acts.add(() -> playIn(app[0], name));
        }
        if (!canRead()) {
            rows.add(L10n.t("اسمح بقراءة أغانيك المحفوظة"));
            acts.add(this::askRead);
        }
        if (rows.isEmpty()) {
            L10n.toast(tv.home, L10n.t("لا أغاني محفوظة لهذا الفنان، ولا تطبيق موسيقى في العلبة"), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        tv.showListDialog(name, rows.toArray(new String[0]), -1, L10n.t("إغلاق"), null, w -> {
            if (w >= 0 && w < acts.size()) acts.get(w).run();
        });
    }

    /** Asks a music app to play the artist (Android's "play from search"); its own search page when it cannot. */
    private void playIn(String pkg, String artist) {
        if (tv.quran.isPlayingOrBuffering()) tv.quran.stop();
        Intent i = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        i.setPackage(pkg);
        i.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE);
        i.putExtra(MediaStore.EXTRA_MEDIA_ARTIST, artist);
        i.putExtra(android.app.SearchManager.QUERY, artist);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            tv.home.startActivity(i);
            return;
        } catch (Exception ignored) {
        }
        Intent s = new Intent(Intent.ACTION_SEARCH);
        s.setPackage(pkg);
        s.putExtra(android.app.SearchManager.QUERY, artist);
        s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            tv.home.startActivity(s);
            return;
        } catch (Exception ignored) {
        }
        Intent open = tv.home.getPackageManager().getLaunchIntentForPackage(pkg);
        if (open != null) {
            tv.home.startActivity(open);
            L10n.toast(tv.home, L10n.t("ابحث عن") + " «" + artist + "»", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void addArtist() {
        final EditText input = new EditText(tv.home);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(L10n.t("اسم الفنان"));
        new android.app.AlertDialog.Builder(tv.home, MenuStyle.dialogTheme(tv.home)).setTitle(L10n.t("إضافة فنان")).setView(input)
                .setPositiveButton(L10n.t("حفظ"), (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (n.isEmpty()) return;
                    List<String> list = artists();
                    if (!list.contains(n)) list.add(n);
                    saveArtists(list);
                    tab = 0;
                    fill();
                }).setNegativeButton(L10n.t("إلغاء"), null).show();
    }

    // ---------------------------------------------------------------- the music app

    private List<String[]> installedApps() {
        List<String[]> out = new ArrayList<>();
        PackageManager pm = tv.home.getPackageManager();
        for (String[] a : APPS) if (pm.getLaunchIntentForPackage(a[0]) != null) out.add(a);
        return out;
    }

    /** The app a touch on an artist plays in: the owner's pick, else the first installed. */
    private String[] app() {
        List<String[]> apps = installedApps();
        String want = tv.home.prefs.getString(PREF_APP, "");
        for (String[] a : apps) if (a[0].equals(want)) return a;
        return apps.isEmpty() ? null : apps.get(0);
    }

    private void chooseApp() {
        final List<String[]> apps = installedApps();
        if (apps.isEmpty()) {
            L10n.toast(tv.home, L10n.t("لا يوجد تطبيق موسيقى في العلبة: ثبّت يوتيوب ميوزك أو أنغامي"), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[apps.size()];
        String[] cur = app();
        int sel = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = L10n.t(apps.get(i)[1]);
            if (cur != null && cur[0].equals(apps.get(i)[0])) sel = i;
        }
        tv.showListDialog(L10n.t("التشغيل عبر"), names, sel, L10n.t("إغلاق"), null, w -> {
            if (w < 0 || w >= apps.size()) return;
            tv.home.prefs.edit().putString(PREF_APP, apps.get(w)[0]).apply();
            open();
        });
    }

    /** A touch on an artist: their songs start at once in the music app; without one, their saved songs. */
    private void touch(String name) {
        String[] a = app();
        if (a != null) playIn(a[0], name);
        else artist(name);
    }

    // ---------------------------------------------------------------- the photos

    private java.io.File photoFile(String name, boolean own) {
        java.io.File dir = new java.io.File(tv.home.getFilesDir(), "artists");
        dir.mkdirs();
        return new java.io.File(dir, (own ? "own_" : "wiki_") + Integer.toHexString(name.hashCode()) + ".jpg");
    }

    private static String wikiTitle(String name) {
        for (String[] w : WIKI) if (w[0].equals(name)) return w[1];
        return null;
    }

    /** The owner's own photo first, then the cached free photo, then (once per run) the page's free image online. */
    private void showPhoto(final String name, final ImageView into) {
        android.graphics.Bitmap b = PHOTOS.get(name);
        if (b != null) {
            into.setImageBitmap(b);
            return;
        }
        final java.io.File own = photoFile(name, true), wiki = photoFile(name, false);
        final String title = wikiTitle(name);
        if (!own.exists() && !wiki.exists() && (title == null || TRIED.contains(name))) return;
        Net.run("artist photo", () -> {
            android.graphics.Bitmap got = null;
            if (own.exists()) got = android.graphics.BitmapFactory.decodeFile(own.getPath());
            if (got == null && wiki.exists()) got = android.graphics.BitmapFactory.decodeFile(wiki.getPath());
            if (got == null && title != null && !TRIED.contains(name)) {
                TRIED.add(name);
                got = fetchWiki(title, wiki);
            }
            if (got == null) return;
            final android.graphics.Bitmap done = got;
            handler.post(() -> {
                PHOTOS.put(name, done);
                into.setImageBitmap(done);
            });
        });
    }

    /** Only free-licensed images (pilicense=free): no press or album photos. */
    private static android.graphics.Bitmap fetchWiki(String title, java.io.File cache) {
        try {
            String api = "https://en.wikipedia.org/w/api.php?action=query&format=json&redirects=1&prop=pageimages"
                    + "&piprop=thumbnail&pithumbsize=320&pilicense=free&titles=" + java.net.URLEncoder.encode(title, "UTF-8");
            org.json.JSONObject pages = new org.json.JSONObject(Net.text(api, 64 * 1024)).getJSONObject("query").getJSONObject("pages");
            java.util.Iterator<String> it = pages.keys();
            while (it.hasNext()) {
                org.json.JSONObject t = pages.getJSONObject(it.next()).optJSONObject("thumbnail");
                if (t == null) continue;
                byte[] img = Net.bytesOrNull(t.getString("source"), 8000, 15000, 2 * 1024 * 1024);
                if (img == null) continue;
                android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeByteArray(img, 0, img.length);
                if (b == null) continue;
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(cache)) {
                    out.write(img);
                }
                return b;
            }
        } catch (Exception e) {
            Net.warn("artist photo " + title, e);
        }
        return null;
    }

    private void choosePhoto(String name) {
        photoFor = name;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            tv.home.startActivityForResult(i, REQ_PHOTO);
        } catch (Exception e) {
            L10n.toast(tv.home, L10n.t("لا يوجد منتقي صور في العلبة"), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** The picked photo, scaled down to 320 px and kept in the app's own files. */
    boolean result(int request, int code, Intent data) {
        if (request != REQ_PHOTO) return false;
        final String name = photoFor;
        if (code != android.app.Activity.RESULT_OK || data == null || data.getData() == null || name == null) return true;
        final Uri uri = data.getData();
        Net.run("own artist photo", () -> {
            android.graphics.Bitmap b;
            try (java.io.InputStream in = tv.home.getContentResolver().openInputStream(uri)) {
                b = android.graphics.BitmapFactory.decodeStream(in);
            } catch (Exception e) {
                return;
            }
            if (b == null) return;
            float k = 320f / Math.min(b.getWidth(), b.getHeight());
            if (k < 1f) b = android.graphics.Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(photoFile(name, true))) {
                b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out);
            } catch (Exception e) {
                return;
            }
            final android.graphics.Bitmap done = b;
            handler.post(() -> {
                PHOTOS.put(name, done);
                fill();
            });
        });
        return true;
    }

    private void artistMenu(final String name) {
        final boolean own = photoFile(name, true).exists();
        String[] rows = own ? new String[]{L10n.t("خيارات التشغيل"), L10n.t("اختر صورة من العلبة"), L10n.t("أرجع الصورة الأصلية"), L10n.t("إزالة من المكتبة")}
                : new String[]{L10n.t("خيارات التشغيل"), L10n.t("اختر صورة من العلبة"), L10n.t("إزالة من المكتبة")};
        tv.showListDialog(name, rows, -1, L10n.t("إغلاق"), null, w -> {
            if (w == 0) artist(name);
            else if (w == 1) choosePhoto(name);
            else if (own && w == 2) {
                photoFile(name, true).delete();
                PHOTOS.remove(name);
                TRIED.remove(name);
                fill();
            } else if (w == rows.length - 1) removeArtist(name);
        });
    }

    private void removeArtist(final String name) {
        List<String> list = artists();
        list.remove(name);
        saveArtists(list);
        fill();
    }

    // ---------------------------------------------------------------- pieces

    private TextView label(String s, float size, int color, boolean bold, int gravity) {
        TextView t = new TextView(tv.home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setGravity(gravity);
        return t;
    }

    private TextView pill(String s, boolean gold, View.OnClickListener click) {
        TextView t = label(s, 18, ink(), true, Gravity.CENTER);
        t.setPadding(px(22), 0, px(22), 0);
        style(t, gold);
        t.setClickable(true);
        t.setOnClickListener(click);
        CarUi.pressable(t, px(999));
        return t;
    }

    private void style(TextView t, boolean gold) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(gold ? (light() ? 0xFF8A5A2E : 0xFFF2C46D) : (light() ? 0x14000000 : 0x1AFFFFFF));
        g.setCornerRadius(px(999));
        t.setBackground(g);
        t.setTextColor(gold ? (light() ? 0xFFFFFFFF : 0xFF1A1408) : ink());
    }

    private void styleTab(TextView t, boolean on) {
        style(t, on);
    }

    private ImageView round(int icon, boolean gold, View.OnClickListener click) {
        ImageView iv = new ImageView(tv.home);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setImageDrawable(new HomeDeck.DeckIcon(icon, gold ? (light() ? 0xFFFFFFFF : 0xFF1A1408) : ink(), px(24)));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(gold ? (light() ? 0xFF8A5A2E : 0xFFF2C46D) : (light() ? 0x14000000 : 0x1AFFFFFF));
        iv.setBackground(g);
        iv.setClickable(true);
        iv.setOnClickListener(click);
        CarUi.pressable(iv, px(999));
        return iv;
    }
}
