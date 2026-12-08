package com.example.duohome;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * [agent-tv-features] The full-screen adhan card: prayer name, time and a short line, on Sara's night backdrop.
 * While it is up, audio focus is held (AUDIOFOCUS_GAIN_TRANSIENT) so Sara's Quran/radio — and other well-behaved
 * players — pause, and resume when it closes. Any of OK / BACK / HOME on the remote closes it; it also closes by
 * itself after four minutes. Visual + notification only: the codebase ships no adhan recording (see docs).
 */
public class SaraAdhanOverlay extends Activity {
    private static final long AUTO_CLOSE = 4 * 60_000L;
    private final Handler main = new Handler(Looper.getMainLooper());
    private AudioManager audio;
    private AudioFocusRequest focus;
    private TextView title, sub;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base)); // 4.10.0-tv: the interface language
    }

    @Override
    protected void onCreate(Bundle state) {
        Fonts.init(this);
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setContentView(build());
        bind(getIntent());
        holdAudio();
        main.postDelayed(this::finish, AUTO_CLOSE);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        bind(intent);
    }

    private View build() {
        int dp8 = SaraTvUi.dp(this, 8);
        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(Lang.dir());
        root.setBackground(SaraTvUi.backdrop(false));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setLayoutDirection(Lang.dir());
        card.setBackground(SaraTvUi.glass(this, 36));
        card.setPaddingRelative(dp8 * 8, dp8 * 5, dp8 * 8, dp8 * 5);

        TextView kicker = SaraTvUi.text(this, Lang.t("حان الآن وقت صلاة"), 28, SaraTvUi.WHITE_SOFT, false);
        card.addView(kicker);
        title = SaraTvUi.text(this, "", 84, SaraTvUi.WHITE, true);
        title.setShadowLayer(dp8 * 4, 0, 0, 0x66FF7A6B);
        card.addView(title);
        sub = SaraTvUi.text(this, "", 24, SaraTvUi.GOLD, false);
        card.addView(sub);
        TextView verse = SaraTvUi.text(this, "﴿إِنَّ ٱلصَّلَوٰةَ كَانَتْ عَلَى ٱلْمُؤْمِنِينَ كِتَٰبًا مَّوْقُوتًا﴾  النساء · من الآية 103", 22, SaraTvUi.WHITE_DIM, false);
        ArabicText.breathe(verse); // 4.16.0-tv: room for the marks
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-2, -2);
        vp.topMargin = dp8 * 3;
        card.addView(verse, vp);

        TextView done = SaraTvUi.button(this, Lang.t("تم"), true, v -> finish());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.topMargin = dp8 * 5;
        card.addView(done, bp);
        TextView hint = SaraTvUi.text(this, Lang.t("اضغط «موافق» أو «رجوع» للإغلاق"), 16, SaraTvUi.WHITE_DIM, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2);
        hp.topMargin = dp8 * 2;
        card.addView(hint, hp);

        root.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        done.post(done::requestFocus);
        return root;
    }

    private void bind(Intent intent) {
        int prayer = intent.getIntExtra(SaraAdhan.EXTRA_PRAYER, -1);
        long at = intent.getLongExtra(SaraAdhan.EXTRA_AT, System.currentTimeMillis());
        SharedPreferences prefs = getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        title.setText(SaraAdhan.prayerName(this, prayer));
        String when = "";
        try {
            when = Prayers.timeText(this, prefs, at);
        } catch (Throwable quiet) {
            Quiet.log("SaraAdhanOverlay:104", quiet);
        }
        sub.setText(SaraTvUi.digits(when));
    }

    private void holdAudio() {
        SharedPreferences prefs = getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        if (!prefs.getBoolean(SaraAdhan.PREF_PAUSE_AUDIO, true)) return;
        audio = getSystemService(AudioManager.class);
        if (audio == null) return;
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setOnAudioFocusChangeListener(change -> { })
                .build();
        try {
            audio.requestAudioFocus(focus);
        } catch (Throwable quiet) {
            Quiet.log("SaraAdhanOverlay:123", quiet);
        }
    }

    private void releaseAudio() {
        if (audio != null && focus != null) {
            try {
                audio.abandonAudioFocusRequest(focus);
            } catch (Throwable quiet) {
                Quiet.log("SaraAdhanOverlay:132", quiet);
            }
        }
        focus = null;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                finish();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        finish(); // HOME pressed
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        releaseAudio();
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(SaraAdhan.NOTIFICATION_ID);
        super.onDestroy();
    }
}
