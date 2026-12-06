package com.example.duohome;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The passengers' screen: when a second screen is connected to the box (HDMI to a rear screen), it shows the ayah
 * being recited now in large Uthmani script, with the surah, the reciter and the ayah's number. The ayah is found
 * from the place in the surah and mp3quran's timings of the very same file the player streams (12 of the 14
 * reciters have them); the text is Quran.com's Uthmani text. Both are fetched once per surah and kept in the app's
 * files. The driver's screen shows nothing of it.
 */
final class RearScreen implements DisplayManager.DisplayListener {
    static final String PREF = "rear_screen_on";

    private final HomeActivity home;
    private final QuranTvPlayer quran;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Stage stage;
    private boolean listening;
    private String loadedKey = "";
    private String[] verses;
    private int[] starts;
    private boolean loading;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            update();
            if (stage != null && quran.state() == QuranTvPlayer.STATE_PLAYING) main.postDelayed(this, 1000L);
        }
    };

    RearScreen(CarHome tv) {
        this.home = tv.home;
        this.quran = tv.quran;
    }

    static Display secondary(Context context) {
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return null;
        Display[] displays = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        return displays.length > 0 ? displays[0] : null;
    }

    /** For «فحص الشاشة الثانية» in the settings. */
    static String describe(Context context) {
        Display d = secondary(context);
        if (d == null) return L10n.t("لا شاشة ثانية موصولة بالعلبة الآن");
        android.graphics.Point size = new android.graphics.Point();
        d.getRealSize(size);
        return L10n.t("موصولة: ") + d.getName() + " · " + size.x + "×" + size.y;
    }

    void start() {
        if (!listening) {
            DisplayManager dm = (DisplayManager) home.getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) {
                dm.registerDisplayListener(this, main);
                listening = true;
            }
        }
        refresh();
    }

    void stop() {
        if (listening) {
            DisplayManager dm = (DisplayManager) home.getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) dm.unregisterDisplayListener(this);
            listening = false;
        }
        main.removeCallbacks(tick);
        dismiss();
    }

    @Override public void onDisplayAdded(int displayId) { refresh(); }
    @Override public void onDisplayRemoved(int displayId) { refresh(); }
    @Override public void onDisplayChanged(int displayId) { }

    /** Shows or hides the passengers' screen after a display or the setting changed; called on each player change. */
    void refresh() {
        Display display = home.prefs.getBoolean(PREF, true) ? secondary(home) : null;
        if (display == null) {
            dismiss();
            return;
        }
        if (stage != null && stage.getDisplay().getDisplayId() != display.getDisplayId()) dismiss();
        if (stage == null) {
            try {
                stage = new Stage(home, display);
                stage.show();
            } catch (Exception e) {
                stage = null;
                return;
            }
        }
        update();
        main.removeCallbacks(tick);
        if (quran.state() == QuranTvPlayer.STATE_PLAYING) main.postDelayed(tick, 1000L);
    }

    private void dismiss() {
        if (stage != null) {
            try { stage.dismiss(); } catch (Exception ignored) {}
            stage = null;
        }
    }

    private void update() {
        if (stage == null) return;
        if (quran.mode() != QuranTvPlayer.MODE_SURAH) {
            stage.set(L10n.t("إذاعة القرآن الكريم"), quran.currentTitle(), "", "");
            return;
        }
        int surah = quran.surahNumber();
        QuranTvPlayer.Reciter reciter = quran.currentReciter();
        String head = L10n.t("سورة ") + QuranTvPlayer.surah(surah - 1);
        String key = reciter.timingRead + ":" + surah;
        if (!key.equals(loadedKey)) {
            loadedKey = key;
            verses = null;
            starts = null;
            load(reciter.timingRead, surah, key);
        }
        if (verses == null) {
            stage.set(head, reciter.name, loading ? "…" : "", "");
            return;
        }
        int ayah = 1;
        if (starts != null) {
            int pos = quran.positionMs();
            for (int i = 0; i < starts.length; i++) {
                if (starts[i] <= pos) ayah = i + 1;
            }
        }
        ayah = Math.max(1, Math.min(verses.length, ayah));
        String where = starts == null ? L10n.t("التتبع آية آية غير متوفر لهذا القارئ")
                : L10n.t("الآية ") + home.localDigits(ayah) + L10n.t(" من ") + home.localDigits(verses.length);
        stage.set(head, reciter.name, starts == null ? verses[0] : verses[ayah - 1], where);
    }

    private void load(final int read, final int surah, final String key) {
        loading = true;
        home.background(() -> {
            String[] text = null;
            int[] times = null;
            try {
                text = verses(home, surah);
            } catch (Exception ignored) {
            }
            if (read > 0) {
                try {
                    times = timings(home, read, surah);
                } catch (Exception ignored) {
                }
            }
            final String[] t = text;
            final int[] s = times;
            main.post(() -> {
                loading = false;
                if (!key.equals(loadedKey)) return;
                verses = t;
                starts = s != null && t != null && s.length == t.length ? s : null;
                update();
            });
        });
    }

    // ---------------------------------------------------------------- text and timings, kept per surah

    private static String fetch(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "SaraHome/" + HomeActivity.VERSION_NAME);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0 && out.size() < 3_000_000) out.write(chunk, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    private static String kept(Context context, String name, String address) throws Exception {
        File dir = new File(context.getFilesDir(), "quran_rear");
        File file = new File(dir, name);
        if (file.exists() && file.length() > 0) {
            return new String(java.nio.file.Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        }
        String body = fetch(address);
        if (dir.exists() || dir.mkdirs()) {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        return body;
    }

    static String[] verses(Context context, int surah) throws Exception {
        String json = kept(context, String.format(Locale.US, "text_%03d.json", surah),
                "https://api.quran.com/api/v4/quran/verses/uthmani?chapter_number=" + surah);
        JSONArray a = new JSONObject(json).getJSONArray("verses");
        String[] out = new String[a.length()];
        for (int i = 0; i < a.length(); i++) out[i] = a.getJSONObject(i).optString("text_uthmani");
        return out;
    }

    static int[] timings(Context context, int read, int surah) throws Exception {
        String json = kept(context, String.format(Locale.US, "time_%d_%03d.json", read, surah),
                "https://www.mp3quran.net/api/v3/ayat_timing?surah=" + surah + "&read=" + read);
        JSONArray a = new JSONArray(json);
        int count = 0;
        for (int i = 0; i < a.length(); i++) count = Math.max(count, a.getJSONObject(i).optInt("ayah"));
        int[] out = new int[count];
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            int ayah = o.optInt("ayah");
            if (ayah >= 1 && ayah <= count) out[ayah - 1] = o.optInt("start_time");
        }
        return out;
    }

    /** The window on the second screen: calm navy, the ayah in the middle. */
    private static final class Stage extends Presentation {
        private TextView head;
        private TextView sub;
        private TextView ayah;
        private TextView where;

        Stage(Context outer, Display display) {
            super(outer, display);
        }

        @Override
        protected void onCreate(Bundle state) {
            super.onCreate(state);
            Context c = getContext();
            LinearLayout root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER_HORIZONTAL);
            root.setLayoutDirection(L10n.dir());
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0E1830, 0xFF070C18});
            root.setBackground(bg);
            int pad = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 32, c.getResources().getDisplayMetrics());
            root.setPadding(pad, pad, pad, pad);
            head = text(c, 30, 0xFFF0C66E);
            sub = text(c, 18, 0xFFB0BDD6);
            ayah = text(c, 44, Color.WHITE);
            ayah.setLineSpacing(pad / 3f, 1f);
            where = text(c, 16, 0xFF8F98AA);
            root.addView(head);
            root.addView(sub);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 0, 1f);
            root.addView(ayah, lp);
            root.addView(where);
            setContentView(root);
        }

        private static TextView text(Context c, float sp, int color) {
            TextView t = new TextView(c);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Fonts.size(sp));
            t.setTextColor(color);
            t.setTypeface(Fonts.of(600));
            t.setGravity(Gravity.CENTER);
            return t;
        }

        void set(String h, String s, String a, String w) {
            if (head == null) return;
            head.setText(h);
            sub.setText(s);
            ayah.setText(a);
            where.setText(w);
        }
    }
}
