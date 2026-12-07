package com.example.duohome;

import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * «مؤقت الإيقاف» (4.12.0-tv, from the car's player 4.8.4-car), out of TvHome since 4.14.1-tv: the Quran or a station
 * stops after 15, 30 or 60 minutes, or at the end of the surah playing. The stage shows it in words ({@link #word}).
 */
final class TvSleepTimer {
    private final TvHome tv;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Playback stops at this time (0: off), or at the end of the surah playing when armed. */
    private long at;
    private boolean endOfSurah;
    private int surah;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (at > 0 && System.currentTimeMillis() >= at) {
                fire();
                return;
            }
            changed();
            if (at > 0) {
                long left = at - System.currentTimeMillis();
                handler.postDelayed(this, Math.max(1000L, Math.min(30000L, left)));
            }
        }
    };

    TvSleepTimer(TvHome tv) {
        this.tv = tv;
    }

    /** The choices: 15, 30, 60 minutes, the end of the surah (while one plays), and cancel (while one is set). */
    void open() {
        final HomeActivity home = tv.home;
        boolean on = at > 0 || endOfSurah;
        boolean playingSurah = tv.quran.mode() == QuranTvPlayer.MODE_SURAH;
        final List<String> items = new ArrayList<>();
        final List<Integer> choices = new ArrayList<>(); // minutes; -1 end of surah; 0 cancel
        for (int m : new int[]{15, 30, 60}) {
            items.add(m == 60 ? Lang.t("بعد ساعة") : Lang.t("بعد ") + home.localDigits(m) + Lang.t(" دقيقة"));
            choices.add(m);
        }
        if (playingSurah) {
            items.add(Lang.t("عند نهاية السورة"));
            choices.add(-1);
        }
        if (on) {
            items.add(Lang.t("إلغاء المؤقت"));
            choices.add(0);
        }
        tv.showTvListDialog(Lang.t("مؤقت الإيقاف: يتوقف التشغيل"), items.toArray(new String[0]), -1,
                home.getString(R.string.cancel), null, which -> {
                    int c = choices.get(which);
                    handler.removeCallbacks(tick);
                    at = 0;
                    endOfSurah = false;
                    if (c > 0) {
                        at = System.currentTimeMillis() + c * 60000L;
                        handler.postDelayed(tick, 30000L);
                        Toast.makeText(home, Lang.t("يتوقف التشغيل ") + items.get(which), Toast.LENGTH_SHORT).show();
                    } else if (c < 0) {
                        endOfSurah = true;
                        surah = tv.quran.surahNumber();
                        Toast.makeText(home, Lang.t("يتوقف التشغيل عند نهاية السورة"), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(home, Lang.t("أُلغي مؤقت الإيقاف"), Toast.LENGTH_SHORT).show();
                    }
                    changed();
                });
    }

    /** The timer in words for the stage's pill («إيقاف بعد ٣٠ د»), or null when it is off. */
    String word() {
        if (at > 0) {
            long mins = Math.max(1L, (at - System.currentTimeMillis() + 59999L) / 60000L);
            return Lang.t("إيقاف بعد ") + tv.home.localDigits(String.valueOf(mins)) + Lang.t(" د");
        }
        return endOfSurah ? Lang.t("إيقاف عند نهاية السورة") : null;
    }

    /** The player changed: the end-of-surah timer fires when the surah ended (another began, the mode changed). */
    void playerChanged() {
        if (!endOfSurah) return;
        QuranTvPlayer q = tv.quran;
        if (q.mode() != QuranTvPlayer.MODE_SURAH || q.surahNumber() != surah) {
            fire();
            return;
        }
        int d = q.durationMs();
        if (d > 0 && q.state() == QuranTvPlayer.STATE_PLAYING && q.positionMs() >= d - 700) fire();
    }

    private void fire() {
        handler.removeCallbacks(tick);
        at = 0;
        endOfSurah = false;
        tv.quran.stop();
        changed();
        tv.playerChanged();
        Toast.makeText(tv.home, Lang.t("أوقف المؤقت التشغيل"), Toast.LENGTH_SHORT).show();
    }

    private void changed() {
        if (tv.stage != null) tv.stage.minute();
    }
}
