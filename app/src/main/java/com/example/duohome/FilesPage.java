package com.example.duohome;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 5.7.0-car: «ملفات الصوت» (the approved mockup): the file heard now at the start with its time and its buttons, the
 * MP3 files of the drive, the card and the box beside it, each place under its own line. A touch on a file plays it.
 */
final class FilesPage {
    private static final int LIGHT = 0xFFC084FC, VIOLET = 0xFFA855F7, DEEP = 0xFF6D28D9;
    private static final int ALL = -1;
    /** Light and wave: the dial takes the same colours while a file plays. */
    static final int[] WAVE = {0xFFF0ABFC, 0xFFA855F7, 0xFF6D5BF6}, GROUND = {0xFF9333EA, 0xFF7C3AED, 0xFF4C1D95};

    private final CarHome tv;
    private final HomeActivity home;
    private final QuranPlayer quran;
    private final PageKit kit;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout page;
    /** The place shown (SoundFiles.USB, CARD or BOX), or all of them. */
    private int place = ALL;
    private String wanted = "";
    private boolean wide;

    private LightRibbon wave;
    private TextView nowLine, nowName, nowNote, at, length;
    private ImageView play;
    private Slider slider;

    private LinearLayout chips, notice;
    private TextView empty;
    private ListView list;
    private EditText search;
    /** The lines of the list: a place (Integer), or the files side by side in one row. */
    private final List<Object> lines = new ArrayList<>();
    private final Lines adapter = new Lines();

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            time();
            handler.postDelayed(this, 1000L);
        }
    };
    private final Runnable repaint = adapter::notifyDataSetChanged;

    FilesPage(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
        this.quran = tv.quran;
        this.kit = new PageKit(tv);
    }

    private int px(float v) {
        return kit.px(v);
    }

    boolean showing() {
        return page != null;
    }

    // ================================================================ the page

    void open() {
        if (home.tvDialog != null && home.tvDialog.isShowing()) {
            try { home.tvDialog.dismiss(); } catch (Exception ignored) {}
        }
        if (page != null) close();
        wanted = "";
        place = ALL;
        wide = tv.view.getWidth() > tv.view.getHeight() * 2.1f;
        page = kit.page();
        LinearLayout col = new LinearLayout(home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(18), px(24), px(20));
        PageKit.shadows(col);
        LinearLayout head = kit.head(DeckIcon.NOTE, VIOLET, DEEP, L10n.t("ملفات الصوت"), null, 0, this::close);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, px(52));
        al.setMarginEnd(px(14));
        head.addView(addButton(), head.getChildCount() - 1, al);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(340), px(52));
        sl.setMarginEnd(px(14));
        head.addView(searchBox(), head.getChildCount() - 1, sl);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout main = new LinearLayout(home);
        main.setPadding(0, px(14), 0, 0);
        PageKit.shadows(main);
        main.addView(nowCard(), new LinearLayout.LayoutParams(px(wide ? 430 : 340), -1));
        LinearLayout panel = kit.panelBox();
        chips = new LinearLayout(home);
        panel.addView(chips, new LinearLayout.LayoutParams(-1, px(50)));
        notice = new LinearLayout(home);
        notice.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, px(68));
        nl.topMargin = px(12);
        panel.addView(notice, nl);
        empty = kit.label("", 18, kit.sub(), false);
        empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(px(8), 1f);
        list = new ListView(home);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setAdapter(adapter);
        FrameLayout box = new FrameLayout(home);
        box.addView(list, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams el = new FrameLayout.LayoutParams(-1, -1);
        el.setMargins(px(40), 0, px(40), px(40));
        box.addView(empty, el);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, 0, 1f);
        ll.topMargin = px(6);
        panel.addView(box, ll);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, -1, 1f);
        pl.setMarginStart(px(18));
        main.addView(panel, pl);
        col.addView(main, new LinearLayout.LayoutParams(-1, 0, 1f));
        page.addView(col, new FrameLayout.LayoutParams(-1, -1));

        tv.sounds.lengthKnown = () -> {
            handler.removeCallbacks(repaint);
            handler.postDelayed(repaint, 250L);
        };
        fill();
        // The list opens where the file heard is.
        for (int i = 0; i < lines.size(); i++) {
            if (!(lines.get(i) instanceof SoundFiles.Track[])) continue;
            for (SoundFiles.Track t : (SoundFiles.Track[]) lines.get(i)) {
                if (t != null && current(t) && i > 3) list.setSelection(i - 1);
            }
        }
        refresh();
        kit.show(page);
        // The wave on the page takes the place of the home's own while the page covers it.
        tv.deck.setCovered(true);
        setShown(true);
    }

    void close() {
        if (page == null) return;
        hideKeyboard();
        setShown(false);
        handler.removeCallbacks(repaint);
        tv.sounds.lengthKnown = null;
        tv.view.removeView(page);
        page = null;
        lines.clear();
        tv.deck.setCovered(false);
    }

    /** The home leaves the screen or is back: nothing is drawn or counted behind another app. */
    void setShown(boolean shown) {
        if (page == null) return;
        wave.setShown(shown);
        handler.removeCallbacks(tick);
        if (shown) handler.post(tick);
    }

    /** Back: a search first, then the page. */
    void back() {
        if (!wanted.isEmpty()) search.setText("");
        else close();
    }

    /** The files there are changed: a card or a drive came or went, or a folder was added. */
    void filesChanged() {
        if (page == null) return;
        fill();
        refresh();
    }

    private View addButton() {
        LinearLayout b = new LinearLayout(home);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(20), 0, px(22), 0);
        b.setBackground(PageKit.round(kit.panel(), px(999)));
        if (kit.light()) b.setElevation(px(3));
        b.addView(kit.icon(DeckIcon.FOLDER, kit.tone(PageKit.VIOLET), 25), new LinearLayout.LayoutParams(px(28), px(28)));
        TextView t = kit.label(L10n.t("أضف مجلدًا"), 18, kit.ink(), true);
        t.setSingleLine(true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(10));
        b.addView(t, tl);
        b.setClickable(true);
        b.setContentDescription(L10n.t("أضف مجلدًا"));
        b.setOnClickListener(v -> folders());
        CarUi.pressable(b, px(999));
        return b;
    }

    /** Another folder, or one of those added taken out (its files stay where they are). */
    private void folders() {
        hideKeyboard();
        final Map<String, Uri> added = tv.sounds.folders();
        if (added.isEmpty()) {
            tv.sounds.askFolder(false);
            return;
        }
        final List<String> rows = new ArrayList<>();
        final List<Uri> trees = new ArrayList<>();
        rows.add(L10n.t("أضف مجلدًا آخر"));
        for (Map.Entry<String, Uri> f : added.entrySet()) {
            rows.add(L10n.t("أزل من القائمة: ") + f.getKey().trim());
            trees.add(f.getValue());
        }
        tv.showListDialog(L10n.t("المجلدات المضافة"), rows.toArray(new String[0]), -1, home.getString(R.string.cancel), null, which -> {
            if (which == 0) tv.sounds.askFolder(false);
            else tv.sounds.removeFolder(trees.get(which - 1));
        });
    }

    private View searchBox() {
        LinearLayout box = new LinearLayout(home);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(px(20), 0, px(20), 0);
        box.setBackground(PageKit.round(kit.panel(), px(999)));
        if (kit.light()) box.setElevation(px(3));
        box.addView(kit.icon(DeckIcon.SEARCH, kit.sub(), 25), new LinearLayout.LayoutParams(px(30), px(30)));
        search = new EditText(home);
        search.setBackground(null);
        search.setPadding(px(10), 0, 0, 0);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(17));
        search.setTypeface(Fonts.of(400));
        search.setTextColor(kit.ink());
        search.setHintTextColor(kit.sub());
        search.setHint(L10n.t("ابحث باسم الملف أو المجلد"));
        search.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        search.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        search.setOnEditorActionListener((v, action, e) -> {
            hideKeyboard();
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String now = RadioPage.plain(s.toString());
                if (now.equals(wanted) || page == null) return;
                wanted = now;
                fill();
                list.setSelection(0);
            }
        });
        box.addView(search, new LinearLayout.LayoutParams(0, -1, 1f));
        return box;
    }

    private void hideKeyboard() {
        InputMethodManager m = home.getSystemService(InputMethodManager.class);
        if (m != null) m.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    // ================================================================ the file heard now

    private View nowCard() {
        PageKit.GlowCard card = new PageKit.GlowCard(home, px(30));
        card.setColours(GROUND[2]);
        LinearLayout c = new LinearLayout(home);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(0, px(20), 0, px(22));

        nowLine = kit.label("", 16, 0xFFFFFFFF, true);
        nowLine.setGravity(Gravity.CENTER);
        nowLine.setCompoundDrawablePadding(px(9));
        c.addView(nowLine, new LinearLayout.LayoutParams(-2, -2));

        ImageView note = kit.icon(DeckIcon.NOTE, 0xFFFFFFFF, 84);
        note.setBackground(PageKit.gradient(LIGHT, DEEP, px(38)));
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(150), px(150));
        il.topMargin = px(18);
        c.addView(note, il);
        card.glowAround(note);

        nowName = kit.label("", 28, 0xFFFFFFFF, true);
        nowName.setGravity(Gravity.CENTER);
        nowName.setMaxLines(1);
        nowName.setEllipsize(TextUtils.TruncateAt.END);
        nowName.setPadding(px(22), 0, px(22), 0);
        nowName.setAutoSizeTextTypeUniformWithConfiguration(px(18), px(28), 1, android.util.TypedValue.COMPLEX_UNIT_PX);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, px(42));
        nl.topMargin = px(12);
        c.addView(nowName, nl);
        nowNote = kit.label("", 17, 0xB3FFFFFF, false);
        nowNote.setGravity(Gravity.CENTER);
        nowNote.setSingleLine(true);
        nowNote.setEllipsize(TextUtils.TruncateAt.END);
        nowNote.setPadding(px(22), 0, px(22), 0);
        c.addView(nowNote, new LinearLayout.LayoutParams(-1, -2));

        wave = new LightRibbon(home);
        wave.setLevels(tv.deck.levels(), null);
        wave.setColors(WAVE[0], WAVE[1], WAVE[2]);
        c.addView(wave, new LinearLayout.LayoutParams(-1, 0, 1f));

        slider = new Slider();
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, px(44));
        sl.setMargins(px(14), 0, px(14), 0);
        c.addView(slider, sl);
        LinearLayout times = new LinearLayout(home);
        times.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        at = kit.label("", 15, 0xB3FFFFFF, false);
        length = kit.label("", 15, 0xB3FFFFFF, false);
        times.addView(at);
        times.addView(new View(home), new LinearLayout.LayoutParams(0, 1, 1f));
        times.addView(length);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, px(24));
        tl.setMargins(px(24), 0, px(24), px(14));
        c.addView(times, tl);

        // In the order of every player (back on the left), as the home's dial.
        LinearLayout controls = new LinearLayout(home);
        controls.setGravity(Gravity.CENTER);
        controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        int small = wide ? 54 : 46, side = wide ? 58 : 50, gap = wide ? 14 : 9;
        control(controls, DeckIcon.BACK10, L10n.t("رجوع 10 ثوانٍ"), small, 0, () -> quran.stepBy(-10));
        control(controls, DeckIcon.PREV, L10n.t("السابق"), side, gap, () -> quran.skip(false));
        play = new ImageView(home);
        play.setScaleType(ImageView.ScaleType.CENTER);
        play.setBackground(PageKit.round(0xFFFFFFFF, px(999)));
        play.setClickable(true);
        play.setContentDescription(L10n.t("تشغيل أو إيقاف"));
        play.setOnClickListener(v -> act(quran::togglePlayPause));
        CarUi.pressable(play, px(999));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(px(wide ? 86 : 78), px(wide ? 86 : 78));
        pl.leftMargin = px(gap);
        controls.addView(play, pl);
        control(controls, DeckIcon.NEXT, L10n.t("التالي"), side, gap, () -> quran.skip(true));
        control(controls, DeckIcon.FWD10, L10n.t("تقديم 10 ثوانٍ"), small, gap, () -> quran.stepBy(10));
        c.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        card.addView(c, new FrameLayout.LayoutParams(-1, -1));
        return card;
    }

    private void control(LinearLayout row, int icon, String name, int side, int gap, Runnable action) {
        ImageView b = kit.icon(icon, 0xFFFFFFFF, side * 0.46f);
        b.setBackground(PageKit.round(0x1FFFFFFF, px(999)));
        b.setClickable(true);
        b.setContentDescription(name);
        b.setOnClickListener(v -> act(action));
        CarUi.pressable(b, px(999));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(side), px(side));
        lp.leftMargin = px(gap);
        row.addView(b, lp);
    }

    private boolean onFiles() {
        return quran.mode() == QuranPlayer.MODE_FILE;
    }

    /** A button of the card: it is the files' player, so with the Quran or a station on it starts the last file. */
    private void act(Runnable action) {
        if (onFiles()) action.run();
        else quran.playFiles();
        time();
    }

    private boolean current(SoundFiles.Track t) {
        return onFiles() && t.key.equals(quran.fileKey());
    }

    /** Follows the player: called by the home on every change of what plays. */
    void refresh() {
        if (page == null) return;
        List<SoundFiles.Track> all = tv.sounds.tracks();
        SoundFiles.Track now = tv.sounds.byKey(quran.fileKey());
        if (now == null && !onFiles() && !all.isEmpty()) now = all.get(0);
        boolean on = onFiles() && quran.isPlayingOrBuffering();
        String state = on ? L10n.t("يُسمع الآن") : L10n.t("متوقف الآن");
        nowLine.setText(now == null ? state : state + " · " + SoundFiles.placeName(now.place));
        nowLine.setTextColor(on ? 0xFFE9D5FF : 0x99FFFFFF);
        nowLine.setCompoundDrawablesRelative(PageKit.sized(new DeckIcon(home, on ? DeckIcon.EQ : DeckIcon.PAUSE,
                on ? 0xFFE9D5FF : 0x99FFFFFF, px(on ? 19 : 13))), null, null, null);
        play.setImageDrawable(new DeckIcon(home, on ? DeckIcon.PAUSE : DeckIcon.PLAY, 0xFF0B1220, px(34)));
        wave.setMoving(on);
        nowName.setText(now != null ? now.title : onFiles() ? quran.currentTitle() : L10n.t("لا ملفات بعد"));
        nowNote.setText(now == null ? "" : now.folder);
        time();
        adapter.notifyDataSetChanged();
    }

    /** The time gone and the file's length, and the bar between them. */
    private void time() {
        if (page == null || slider.dragging) return;
        int d = onFiles() ? quran.durationMs() : 0, p = onFiles() ? quran.positionMs() : 0;
        slider.setPart(d > 0 ? p / (float) d : 0f);
        CarDeck.put(at, d > 0 ? CarDeck.clockText(p) : "");
        CarDeck.put(length, d > 0 ? CarDeck.clockText(d) : "");
    }

    /** The file's bar: violet over a pale line, left to right; a touch or a drag moves the file there. */
    private final class Slider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final GradientDrawable done = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{VIOLET, WAVE[0]});
        private float part;
        boolean dragging;

        Slider() {
            super(home);
            setContentDescription(L10n.t("موضع الملف"));
        }

        void setPart(float p) {
            part = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = px(10), h = Math.max(2, px(8)), y = getHeight() / 2f, x0 = r, x1 = getWidth() - r, x = x0 + (x1 - x0) * part;
            paint.setColor(0x33FFFFFF);
            canvas.drawRoundRect(x0, y - h / 2, x1, y + h / 2, h, h, paint);
            if (x - x0 >= h) {
                done.setCornerRadius(h / 2);
                done.setBounds(Math.round(x0), Math.round(y - h / 2), Math.round(x), Math.round(y + h / 2));
                done.draw(canvas);
            }
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(x, y, r, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int d = onFiles() ? quran.durationMs() : 0;
            if (d <= 0) return false;
            float r = px(10);
            setPart((e.getX() - r) / Math.max(1f, getWidth() - 2 * r));
            at.setText(CarDeck.clockText(Math.round(part * (double) d)));
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
            } else if (a == MotionEvent.ACTION_UP) {
                dragging = false;
                quran.seekTo((int) Math.round(part * (double) d));
            } else if (a == MotionEvent.ACTION_CANCEL) {
                dragging = false;
            }
            return true;
        }
    }

    // ================================================================ the files

    private static int icon(int place) {
        return place == SoundFiles.USB ? DeckIcon.DISK : place == SoundFiles.CARD ? DeckIcon.CHIP
                : place == SoundFiles.BOX ? DeckIcon.DOWNLOAD : DeckIcon.APPS;
    }

    /** The chips, the notice and the list, from the files there are now. */
    private void fill() {
        List<SoundFiles.Track> all = tv.sounds.tracks();
        int[] counts = new int[3];
        for (SoundFiles.Track t : all) counts[t.place]++;
        if (place != ALL && counts[place] == 0) place = ALL;
        chips.removeAllViews();
        chips.setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
        for (int p = ALL; p < counts.length; p++) {
            if (p != ALL && counts[p] == 0) continue;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -1);
            if (p != ALL) lp.setMarginStart(px(10));
            chips.addView(chip(p, p == ALL ? all.size() : counts[p]), lp);
        }
        fillNotice();

        lines.clear();
        int columns = wide ? 3 : 2, last = ALL;
        SoundFiles.Track[] row = null;
        int filled = 0, found = 0;
        for (SoundFiles.Track t : all) {
            if (wanted.isEmpty() ? place != ALL && t.place != place
                    : !RadioPage.plain(t.title + " " + t.folder).contains(wanted)) continue;
            found++;
            if (t.place != last) {
                last = t.place;
                lines.add(new int[]{t.place, 0});
                filled = columns;
            }
            ((int[]) lines.get(lastPlace()))[1]++;
            if (filled == columns) {
                row = new SoundFiles.Track[columns];
                lines.add(row);
                filled = 0;
            }
            row[filled++] = t;
        }
        empty.setVisibility(found == 0 ? View.VISIBLE : View.GONE);
        empty.setText(!tv.sounds.scanned() ? L10n.t("تُقرأ الملفات…")
                : !wanted.isEmpty() ? L10n.t("لا يوجد ملف بهذا الاسم. جرّب جزءًا من الاسم أو اسم المجلد.")
                : L10n.t("لا توجد ملفات mp3 بعد. ضع بطاقة ذاكرة، أو وصّل فلاشًا، أو أرسل ملفات من الجوال من «استقبال ملفات» في القائمة."));
        adapter.notifyDataSetChanged();
    }

    /** Where the last place's own line stands in the list. */
    private int lastPlace() {
        int i = lines.size() - 1;
        while (!(lines.get(i) instanceof int[])) i--;
        return i;
    }

    /** Above the list: the permission that is missing, or a drive that waits for one. */
    private void fillNotice() {
        notice.removeAllViews();
        boolean read = tv.sounds.permitted(), drive = tv.sounds.hasNewDrive();
        notice.setVisibility(read && !drive ? View.GONE : View.VISIBLE);
        if (read && !drive) return;
        notice.setPadding(px(18), 0, px(10), 0);
        notice.setBackground(PageKit.round(PageKit.toneGround(PageKit.VIOLET), px(20)));
        notice.addView(kit.icon(drive ? DeckIcon.DISK : DeckIcon.LOCK, kit.tone(PageKit.VIOLET), 26));
        TextView t = kit.label(L10n.t(drive ? "فلاش جديد: اسمح بقراءته مرة واحدة" : "لا تظهر ملفات البطاقة والعلبة حتى تسمح بقراءتها"),
                17, kit.ink(), false);
        t.setMaxLines(2);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.setMargins(px(14), 0, px(14), 0);
        notice.addView(t, tl);
        TextView b = kit.label(L10n.t(drive ? "اقرأ الفلاش" : "اسمح بالقراءة"), 17, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(22), 0, px(22), 0);
        b.setBackground(PageKit.gradient(VIOLET, DEEP, px(999)));
        b.setClickable(true);
        b.setOnClickListener(v -> {
            if (drive) tv.sounds.askFolder(true);
            else tv.sounds.askToRead();
        });
        CarUi.pressable(b, px(999));
        notice.addView(b, new LinearLayout.LayoutParams(-2, px(48)));
    }

    private View chip(final int which, int count) {
        boolean on = which == place && wanted.isEmpty();
        String name = which == ALL ? L10n.t("كل الملفات") : SoundFiles.placeName(which);
        LinearLayout chip = new LinearLayout(home);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(px(18), 0, px(18), 0);
        chip.setBackground(on ? PageKit.gradient(VIOLET, DEEP, px(999)) : PageKit.round(kit.tile(), px(999)));
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(22), px(22));
        il.setMarginEnd(px(9));
        chip.addView(kit.icon(icon(which), on ? 0xFFFFFFFF : kit.sub(), 21), il);
        TextView t = kit.label(name, 17, on ? 0xFFFFFFFF : kit.light() ? 0xFF334155 : 0xFFCFE3EC, on);
        t.setSingleLine(true);
        chip.addView(t);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.setMarginStart(px(9));
        chip.addView(kit.label(String.valueOf(count), 14, on ? 0xD9FFFFFF : kit.sub(), false), nl);
        chip.setClickable(true);
        chip.setContentDescription(name);
        chip.setOnClickListener(v -> {
            place = which;
            hideKeyboard();
            if (!wanted.isEmpty()) {
                wanted = "";
                search.setText("");
            }
            fill();
            list.setSelection(0);
        });
        CarUi.pressable(chip, px(999));
        return chip;
    }

    /** The list's lines; the rows are used again as it moves, whatever the number of files. */
    private final class Lines extends BaseAdapter {
        @Override
        public int getCount() {
            return lines.size();
        }

        @Override
        public Object getItem(int i) {
            return lines.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int i) {
            return lines.get(i) instanceof int[] ? 0 : 1;
        }

        @Override
        public boolean isEnabled(int i) {
            return false; // the files are touched, not the line
        }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            if (lines.get(i) instanceof int[]) {
                int[] head = (int[]) lines.get(i);
                LinearLayout s = kit.section(SoundFiles.placeName(head[0]), head[1], PageKit.VIOLET, null);
                LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(px(26), px(26));
                il.setMarginEnd(px(10));
                s.addView(kit.icon(icon(head[0]), kit.tone(PageKit.VIOLET), 24), 0, il);
                s.setPadding(px(2), px(i == 0 ? 8 : 20), 0, 0);
                return s;
            }
            SoundFiles.Track[] tracks = (SoundFiles.Track[]) lines.get(i);
            LinearLayout row = (LinearLayout) old;
            if (row == null) {
                row = new LinearLayout(home);
                row.setPadding(0, px(10), 0, 0);
                for (int k = 0; k < tracks.length; k++) {
                    LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, px(76), 1f);
                    if (k > 0) cl.setMarginStart(px(10));
                    Cell cell = new Cell();
                    cell.box.setTag(cell);
                    row.addView(cell.box, cl);
                }
            }
            for (int k = 0; k < tracks.length; k++) ((Cell) row.getChildAt(k).getTag()).show(tracks[k]);
            return row;
        }
    }

    /** One file: the note, its name over its folder, and its length at the end (with bars while it is heard). */
    private final class Cell {
        final LinearLayout box = new LinearLayout(home);
        private final TextView name, note, time;
        private final ImageView bars;
        private SoundFiles.Track track;

        Cell() {
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setPadding(px(12), 0, px(16), 0);
            ImageView badge = kit.icon(DeckIcon.NOTE, 0xFFFFFFFF, 30);
            badge.setBackground(PageKit.gradient(LIGHT, DEEP, px(15)));
            box.addView(badge, new LinearLayout.LayoutParams(px(52), px(52)));
            LinearLayout words = new LinearLayout(home);
            words.setOrientation(LinearLayout.VERTICAL);
            name = line(18, true);
            note = line(14.5f, false);
            words.addView(name, new LinearLayout.LayoutParams(-1, -2));
            words.addView(note, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
            wl.setMargins(px(13), 0, px(8), 0);
            box.addView(words, wl);
            bars = kit.icon(DeckIcon.EQ, kit.tone(PageKit.VIOLET), 24);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(px(26), px(26));
            bl.setMarginEnd(px(10));
            box.addView(bars, bl);
            time = kit.label("", 15, kit.sub(), false);
            time.setSingleLine(true);
            box.addView(time);
            box.setClickable(true);
            box.setOnClickListener(v -> {
                hideKeyboard();
                if (track != null) quran.selectFile(track);
            });
            CarUi.pressable(box, px(20));
        }

        /** A file's name keeps its own direction, and starts beside the picture whatever its letters. */
        private TextView line(float size, boolean bold) {
            TextView t = kit.label("", size, bold ? kit.ink() : kit.sub(), bold);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            return t;
        }

        void show(SoundFiles.Track t) {
            track = t;
            box.setVisibility(t == null ? View.INVISIBLE : View.VISIBLE);
            if (t == null) return;
            tv.sounds.wantLength(t);
            boolean on = current(t), playing = on && quran.isPlayingOrBuffering();
            GradientDrawable g = PageKit.round(!on ? kit.tile() : kit.light() ? 0xFFF3E8FF : 0xFF3B2163, px(20));
            if (on) g.setStroke(Math.max(2, px(2.5f)), VIOLET);
            box.setBackground(g);
            box.setContentDescription(t.title);
            name.setText(t.title);
            note.setText(playing ? L10n.t("يُسمع الآن") : on ? L10n.t("متوقف الآن")
                    : t.folder.isEmpty() ? SoundFiles.placeName(t.place) : t.folder);
            note.setTextColor(on ? kit.tone(PageKit.VIOLET) : kit.sub());
            note.setTypeface(Fonts.of(on ? 700 : 400));
            bars.setVisibility(playing ? View.VISIBLE : View.GONE);
            time.setText(t.ms > 0 ? CarDeck.clockText(t.ms) : "");
        }
    }
}
