package com.example.duohome;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.util.Locale;
import java.util.MissingResourceException;

/**
 * 5.9.0-car: the turns of the home's own guidance, said aloud (the approved mockup «نطق المنعطفات»): far ahead, before
 * the turn and at it ({@link Marks}). The box's own voice says them, with the street's name, when it has one in the
 * home's language that needs no internet; else recorded words do (assets/voice, made by tools/voice). What else is
 * heard goes down meanwhile and comes back after: the other apps' sound and the video by the audio focus, the dial's by
 * {@link QuranPlayer#hush}. A bubble over the car writes what is said.
 */
final class TurnVoice {
    /** On unless it is turned off in the settings. */
    static final String PREF = "nav_voice";
    private static final int BLUE = 0xFF2563EB;
    /** A voice that has not begun by then is not waited for; and nothing said here takes this long. */
    private static final long LATE_MS = 2000L, LONGEST_MS = 14_000L, READ_MS = 2600L;
    private static final AudioAttributes GUIDANCE = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();

    private final CarHome tv;
    private final HomeActivity home;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Marks marks = new Marks();
    private boolean guided;
    private TextToSpeech box;
    /** The box's own voice can say it; false until it answers, and for good when it has none. */
    private volatile boolean boxSpeaks;
    private MediaPlayer recorded;
    private AudioFocusRequest focus;
    /** What is said now, counted: an older one's end changes nothing. */
    private int saying;
    private boolean speaking, begun;
    private String recording;
    private long shownAt;

    private LinearLayout bubble;
    private TextView words;
    private Bars bars;
    private final Runnable hide = () -> {
        if (bubble != null) bubble.setVisibility(View.GONE);
    };

    TurnVoice(CarHome tv) {
        this.tv = tv;
        this.home = tv.home;
    }

    static boolean on(android.content.SharedPreferences prefs) {
        return prefs.getBoolean(PREF, true);
    }

    // ---------------------------------------------------------------- when

    /** The way, the car on it or the clock moved on. */
    void follow() {
        NavGuide g = tv.map == null ? null : tv.map.guide;
        if (g == null || !on(home.prefs)) return;
        boolean guides = g.state() == NavGuide.GUIDING;
        if (guides && !guided) wake();
        if (!guides && guided) {
            if (g.state() == NavGuide.ARRIVED) say(L10n.t("وصلت إلى وجهتك"), L10n.t("وصلت إلى وجهتك"), "there");
            else silence();
        }
        guided = guides;
        Route.Step turn = guides && !g.offRoute() ? g.next() : null;
        if (turn == null) return;
        int far = marks.passed(turn, turn.at - g.gone(), tv.map.kmh() / 3.6);
        if (far == Marks.NOTHING) return;
        boolean english = L10n.isEnglish();
        String name = name(turn), what = words(name);
        if (far == Marks.NOW) {
            if (!name.startsWith("round")) what += " " + L10n.t("الآن");
            say(what, what, "now_" + name);
            return;
        }
        if (english) what = what.substring(0, 1).toLowerCase(Locale.US) + what.substring(1);
        if (turn.street != null) what += (english ? " to " : " إلى ") + turn.street;
        String shown = String.format(Locale.US, L10n.t("بعد %1$d متر، %2$s"), far, what);
        // An Arabic voice reads «200» in the wrong case: it is given the number's own word.
        say(shown, english ? shown : "بعد " + inWords(far) + " متر، " + what, far + "_" + name);
    }

    /** The guidance was ended by hand, or the home leaves the screen and the guidance with it. */
    void silence() {
        guided = false;
        over(saying);
        hide.run();
        rest();
    }

    private void rest() {
        boxSpeaks = false;
        if (box != null) box.shutdown();
        box = null;
    }

    /**
     * Which of the marks before a turn the car has just passed. Each turn is said at most three times: at the first of
     * 800, 600 and 400 metres it comes to, then at 200 (at 300 on a fast road; at 100 when the turn before it was nearer),
     * and at the turn itself. Nothing of Android is in it.
     */
    static final class Marks {
        static final int NOTHING = -1, NOW = 0;
        private Object turn;
        private double was;
        private boolean early, near, now;

        /** {@code far}: metres to the turn; {@code speed}: metres a second. The metres to say, {@link #NOW} or {@link #NOTHING}. */
        int passed(Object turn, double far, double speed) {
            if (turn != this.turn) {
                this.turn = turn;
                was = far;
                early = near = now = false;
            }
            double before = was, at = Math.max(30, 10 + 3 * speed);
            was = far;
            if (now) return NOTHING;
            if (far <= at) {
                now = true;
                return NOW;
            }
            int mark = speed > 22 ? 300 : 200;
            if (!near && (crossed(before, far, mark) || crossed(before, far, 100) && far - at > 3.5 * speed)) {
                near = early = true;
                return far > 100 ? mark : 100;
            }
            for (int m : new int[]{800, 600, 400}) {
                if (!early && crossed(before, far, m) && m - mark > 7 * speed) {
                    early = true;
                    return m;
                }
            }
            return NOTHING;
        }

        private static boolean crossed(double before, double far, int mark) {
            return before > mark && far <= mark && mark - far < 80;
        }
    }

    // ---------------------------------------------------------------- the words

    /** The recordings' name of a turn (tools/voice/make_voice.py). */
    private static String name(Route.Step t) {
        switch (t.type) {
            case OsmAndLink.TL: return "tl";
            case OsmAndLink.TR: return "tr";
            case OsmAndLink.TSLL: return "tsll";
            case OsmAndLink.TSLR: return "tslr";
            case OsmAndLink.TSHL: return "tshl";
            case OsmAndLink.TSHR: return "tshr";
            case OsmAndLink.KL: return t.leaves ? "xl" : "kl";
            case OsmAndLink.KR: return t.leaves ? "xr" : "kr";
            case OsmAndLink.RNDB: return t.exit >= 1 && t.exit <= 7 ? "round" + t.exit : "round";
            default: return "tu";
        }
    }

    /** What it says, in the home's language. */
    private static String words(String name) {
        switch (name) {
            case "tl": return L10n.t("انعطف يسارًا");
            case "tr": return L10n.t("انعطف يمينًا");
            case "tsll": return L10n.t("انعطف قليلًا لليسار");
            case "tslr": return L10n.t("انعطف قليلًا لليمين");
            case "tshl": return L10n.t("انعطف بحدة لليسار");
            case "tshr": return L10n.t("انعطف بحدة لليمين");
            case "kl": return L10n.t("ابقَ على اليسار");
            case "kr": return L10n.t("ابقَ على اليمين");
            case "xl": return L10n.t("اخرج يسارًا");
            case "xr": return L10n.t("اخرج يمينًا");
            case "tu": return L10n.t("استدر للخلف");
            case "round": return L10n.t("ادخل الدوار");
            case "round1": return L10n.t("عند الدوار، خذ المخرج الأول");
            case "round2": return L10n.t("عند الدوار، خذ المخرج الثاني");
            case "round3": return L10n.t("عند الدوار، خذ المخرج الثالث");
            case "round4": return L10n.t("عند الدوار، خذ المخرج الرابع");
            case "round5": return L10n.t("عند الدوار، خذ المخرج الخامس");
            case "round6": return L10n.t("عند الدوار، خذ المخرج السادس");
            default: return L10n.t("عند الدوار، خذ المخرج السابع");
        }
    }

    /** A number of metres as it is said after «بعد». */
    private static String inWords(int metres) {
        switch (metres) {
            case 100: return "مئة";
            case 200: return "مئتي";
            case 300: return "ثلاثمئة";
            case 400: return "أربعمئة";
            case 600: return "ستمئة";
            default: return "ثمانمئة";
        }
    }

    // ---------------------------------------------------------------- the voice

    /** Asks the box for a voice of its own while the way to the first turn is driven. */
    private void wake() {
        if (box != null) return;
        final TextToSpeech[] made = new TextToSpeech[1];
        made[0] = box = new TextToSpeech(home, status -> {
            if (status == TextToSpeech.SUCCESS) Net.run("the box's voice", () -> boxSpeaks = made[0] == box && ready(made[0]));
            else android.util.Log.i("SaraHome", "voice: the box has no engine");
        });
    }

    /** True when the box can say it: a voice in the home's language, on the box itself. */
    private boolean ready(TextToSpeech t) {
        try {
            Locale l = Locale.forLanguageTag(L10n.isEnglish() ? "en" : "ar");
            if (t.setLanguage(l) < TextToSpeech.LANG_AVAILABLE) {
                android.util.Log.i("SaraHome", "voice: the box has none in " + l);
                return false;
            }
            Voice v = t.getVoice();
            if (!fits(v, l)) {
                v = null;
                if (t.getVoices() != null) {
                    for (Voice x : t.getVoices()) if (fits(x, l) && (v == null || x.getQuality() > v.getQuality())) v = x;
                }
                if (v != null) t.setVoice(v);
            }
            android.util.Log.i("SaraHome", "voice: the box's own is " + v);
            if (v == null) return false;
            t.setAudioAttributes(GUIDANCE);
            t.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                    handler.post(() -> begun = begun || id.equals(String.valueOf(saying)));
                }

                @Override
                public void onDone(String id) {
                    handler.post(() -> over(Integer.parseInt(id)));
                }

                @Override
                public void onError(String id) {
                    handler.post(() -> boxFailed(Integer.parseInt(id)));
                }
            });
            return true;
        } catch (RuntimeException e) { // a box's own engine may answer with anything
            Net.warn("the box's voice", e);
            return false;
        }
    }

    private static boolean fits(Voice v, Locale l) {
        try {
            return v != null && v.getLocale().getISO3Language().equals(l.getISO3Language()) && !v.isNetworkConnectionRequired()
                    && (v.getFeatures() == null || !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED));
        } catch (MissingResourceException e) {
            return false;
        }
    }

    private void say(String shown, String said, String recording) {
        AudioManager audio = home.getSystemService(AudioManager.class);
        if (audio == null) return;
        if (focus == null) {
            AudioFocusRequest f = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(GUIDANCE).build();
            if (audio.requestAudioFocus(f) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return; // a call
            focus = f;
        }
        quiet();
        final int mine = ++saying;
        speaking = true;
        begun = false;
        this.recording = recording;
        tv.quran.hush(true);
        tv.deck.hushed(true);
        show(shown);
        handler.postDelayed(() -> over(mine), LONGEST_MS);
        if (boxSpeaks && box != null && box.speak(said, TextToSpeech.QUEUE_FLUSH, null, String.valueOf(mine)) == TextToSpeech.SUCCESS) {
            android.util.Log.i("SaraHome", "voice: the box says " + said);
            handler.postDelayed(() -> {
                if (!begun) boxFailed(mine);
            }, LATE_MS);
        } else {
            playRecorded(mine);
        }
    }

    /** The box's voice did not speak: the recorded words, now and from here on. */
    private void boxFailed(int which) {
        if (which != saying || !speaking) return;
        android.util.Log.i("SaraHome", "voice: the box's own did not speak");
        boxSpeaks = false;
        if (box != null) box.stop();
        playRecorded(which);
    }

    private void playRecorded(int which) {
        MediaPlayer p = new MediaPlayer();
        recorded = p;
        try (AssetFileDescriptor f = home.getAssets().openFd("voice/" + (L10n.isEnglish() ? "en/" : "ar/") + recording + ".ogg")) {
            p.setAudioAttributes(GUIDANCE);
            p.setDataSource(f);
            p.setOnPreparedListener(MediaPlayer::start);
            p.setOnCompletionListener(x -> over(which));
            p.setOnErrorListener((x, what, extra) -> {
                over(which);
                return true;
            });
            p.prepareAsync();
            android.util.Log.i("SaraHome", "voice: recorded " + recording);
        } catch (IOException | IllegalStateException e) {
            Net.warn("recorded voice " + recording, e);
            over(which);
        }
    }

    private void quiet() {
        if (recorded != null) recorded.release();
        recorded = null;
        if (box != null && speaking) box.stop();
    }

    /** It is said: what else was heard comes back at once, and the bubble goes when there was time to read it. */
    private void over(int which) {
        if (which != saying || !speaking) return;
        quiet();
        speaking = false;
        AudioManager audio = home.getSystemService(AudioManager.class);
        if (audio != null && focus != null) audio.abandonAudioFocusRequest(focus);
        focus = null;
        tv.quran.hush(false);
        tv.deck.hushed(false);
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, Math.max(300L, shownAt + READ_MS - SystemClock.elapsedRealtime()));
        android.util.Log.i("SaraHome", "voice: said, " + (SystemClock.elapsedRealtime() - shownAt) + " ms");
        if (!guided) rest(); // the car has arrived
    }

    // ---------------------------------------------------------------- the bubble over the car

    private void show(String said) {
        FrameLayout on = tv.deck.view;
        float u = Math.min(on.getWidth() / 1280f, on.getHeight() / 720f);
        if (u <= 0) return;
        if (bubble == null || bubble.getParent() != on) {
            if (bubble != null && bubble.getParent() != null) ((ViewGroup) bubble.getParent()).removeView(bubble);
            bubble = build(u);
            on.addView(bubble, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT));
        }
        words.setText("«" + said + "»");
        int edge = Math.round(24 * u), around = bubble.getPaddingLeft(), spec = View.MeasureSpec.UNSPECIFIED;
        // No wider than the room beside the dial's buttons: a street with a long name takes a second line.
        words.setMaxWidth(Math.round(Math.min(500 * u, on.getWidth() / 2f - (24 + 150 + 191) * u)));
        // Its point over the car; the bubble itself stays on the screen.
        PointF car = tv.map.carPlace();
        bubble.measure(spec, spec);
        int w = bubble.getMeasuredWidth() - 2 * around;
        float left = Math.max(edge, Math.min(on.getWidth() - w - edge, car.x - w * 0.45f));
        bubble.setTranslationX(left - around);
        bubble.setTranslationY(car.y - 50 * u - bubble.getMeasuredHeight());
        View point = bubble.getChildAt(1);
        point.setTranslationX(Math.max(28 * u, Math.min(w - 68 * u, car.x - left - 20 * u)));
        point.setVisibility(tv.map.onCar() ? View.VISIBLE : View.INVISIBLE);
        bubble.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hide);
        shownAt = SystemClock.elapsedRealtime();
    }

    private LinearLayout build(float u) {
        LinearLayout all = new LinearLayout(home);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        all.setElevation(24 * u); // over the dial, which has buttons of its own
        int around = Math.round(26 * u); // the room of its shadow
        all.setPadding(around, around, around, 0);
        all.setClipToPadding(false);
        LinearLayout box = new LinearLayout(home);
        box.setLayoutDirection(L10n.dir());
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Math.round(22 * u), Math.round(14 * u), Math.round(22 * u), Math.round(14 * u));
        box.setMinimumHeight(Math.round(84 * u));
        box.setBackground(PageKit.round(0xFFFFFFFF, Math.round(28 * u)));
        box.setElevation(12 * u);
        ImageView mark = new ImageView(home);
        mark.setScaleType(ImageView.ScaleType.CENTER);
        mark.setImageDrawable(new DeckIcon(home, DeckIcon.SPEAKER, 0xFFFFFFFF, Math.round(30 * u)));
        mark.setBackground(PageKit.round(BLUE, Math.round(26 * u)));
        box.addView(mark, new LinearLayout.LayoutParams(Math.round(52 * u), Math.round(52 * u)));
        words = new TextView(home);
        words.setTextColor(0xFF0F172A);
        words.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24 * u);
        words.setTypeface(Fonts.of(700));
        words.setMaxLines(2);
        words.setEllipsize(TextUtils.TruncateAt.END);
        words.setTextDirection(L10n.textDir());
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
        wl.setMarginStart(Math.round(16 * u));
        wl.setMarginEnd(Math.round(16 * u));
        box.addView(words, wl);
        bars = new Bars(home);
        box.addView(bars, new LinearLayout.LayoutParams(Math.round(63 * u), Math.round(40 * u)));
        all.addView(box, new LinearLayout.LayoutParams(-2, -2));
        all.addView(new Point(home), new LinearLayout.LayoutParams(Math.round(40 * u), Math.round(22 * u)));
        return all;
    }

    /** The bubble's point, down to the car. */
    private static final class Point extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Point(Context context) {
            super(context);
            paint.setColor(Color.WHITE);
        }

        @Override
        protected void onDraw(Canvas c) {
            path.rewind();
            path.moveTo(getWidth() * 0.1f, 0);
            path.lineTo(getWidth() * 0.9f, 0);
            path.lineTo(getWidth() * 0.45f, getHeight() * 0.9f);
            path.close();
            c.drawPath(path, paint);
        }
    }

    /** Seven bars that move while it speaks. */
    private final class Bars extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Bars(Context context) {
            super(context);
            paint.setColor(BLUE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float step = getWidth() / 7f, h = getHeight();
            double t = speaking ? SystemClock.uptimeMillis() / 110.0 : 0;
            paint.setStrokeWidth(step / 2f);
            for (int i = 0; i < 7; i++) {
                float v = h * (speaking ? 0.2f + 0.62f * (float) Math.abs(Math.sin(i * 1.7 + t) * Math.cos(i * 0.63 + t * 0.4)) : 0.12f);
                c.drawLine(step * (i + 0.5f), (h - v) / 2f, step * (i + 0.5f), (h + v) / 2f, paint);
            }
            if (speaking) postInvalidateDelayed(66);
        }
    }
}
