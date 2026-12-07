package com.example.duohome;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;

/**
 * [agent-tv-features] «الأذان على التلفاز»: one exact alarm at the moment the next prayer begins (sunrise excluded).
 * When it fires and the TV screen is on, the full-screen {@link SaraAdhanOverlay} is shown (Sara's audio is paused
 * through audio focus) and a notification is posted; when the TV is in standby, it is never woken up.
 * Each alarm arms the next one; boot, update, time and time-zone changes re-arm it.
 * Independent of ReminderReceiver's "minutes before" alert (different receiver, request code and channel).
 */
public class SaraAdhan extends BroadcastReceiver {
    static final String PREF_ON = "sara_adhan_on";
    static final String PREF_PAUSE_AUDIO = "sara_adhan_pause_audio";
    static final String ACTION_ADHAN = "com.example.duohome.tv.ADHAN";
    static final String EXTRA_PRAYER = "prayer";
    static final String EXTRA_AT = "at";
    private static final String CHANNEL = "sara_adhan";
    private static final int REQUEST = 61;
    static final int NOTIFICATION_ID = 610;

    static boolean enabled(SharedPreferences prefs) {
        return prefs.getBoolean(PREF_ON, false) && prefs.getBoolean("prayer_on", true); // opt-in: it pauses whatever is playing
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        Lang.init(context); // 4.10.0-tv: notifications in the interface language
        if (ACTION_ADHAN.equals(intent.getAction())) {
            int prayer = intent.getIntExtra(EXTRA_PRAYER, -1);
            long at = intent.getLongExtra(EXTRA_AT, 0L);
            long late = System.currentTimeMillis() - at;
            SharedPreferences prefs = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
            // A late alarm (device asleep, doze) is still shown up to 10 minutes after the time, never later.
            if (prayer >= 0 && at > 0 && late > -120_000L && late < 10 * 60_000L && enabled(prefs)) {
                announce(context, prayer, at);
            }
            schedule(context, Math.max(System.currentTimeMillis(), at) + 60_000L);
        } else {
            // BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED
            schedule(context);
        }
    }

    static void schedule(Context context) {
        schedule(context, System.currentTimeMillis());
    }

    /** Arms the alarm for the first prayer after {@code from}, or cancels it when the feature is off. */
    static void schedule(Context context, long from) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
            AlarmManager alarms = context.getSystemService(AlarmManager.class);
            if (alarms == null) return;
            Intent base = new Intent(context, SaraAdhan.class).setAction(ACTION_ADHAN);
            PendingIntent old = PendingIntent.getBroadcast(context, REQUEST, base,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
            if (old != null) alarms.cancel(old);
            if (!enabled(prefs)) return;
            long[] next = Prayers.next(prefs, from + 30_000L);
            Intent intent = new Intent(base).putExtra(EXTRA_PRAYER, (int) next[0]).putExtra(EXTRA_AT, next[1]);
            PendingIntent pending = PendingIntent.getBroadcast(context, REQUEST, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            boolean exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms();
            if (exact) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next[1], pending);
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next[1], pending);
            }
        } catch (Throwable quiet) {
            // no place yet / no alarm service: the next Home start arms it again
            Quiet.log("SaraAdhan:80", quiet);
        }
    }

    static String prayerName(Context context, int prayer) {
        try {
            return context.getString(Prayers.NAMES[prayer]);
        } catch (Throwable e) {
            return Lang.t("الصلاة");
        }
    }

    private static void announce(Context context, int prayer, long at) {
        Intent show = new Intent(context, SaraAdhanOverlay.class)
                .putExtra(EXTRA_PRAYER, prayer).putExtra(EXTRA_AT, at)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PowerManager power = context.getSystemService(PowerManager.class);
        boolean screenOn = power == null || power.isInteractive();

        // The notification carries the overlay as its full-screen intent, which is the sanctioned way to start an
        // activity from the background on API 29+ (needs USE_FULL_SCREEN_INTENT; on 34+ the user may have to allow it).
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null && ReminderReceiver.canNotify(context)) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, Lang.t("الأذان على التلفاز"), NotificationManager.IMPORTANCE_HIGH);
            channel.setSound(null, null);
            manager.createNotificationChannel(channel);
            PendingIntent full = PendingIntent.getActivity(context, REQUEST, show,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = new Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(Lang.t("حان الآن وقت صلاة ") + prayerName(context, prayer))
                    .setContentText(Lang.t("سارة هوم · ") + SaraTvUi.digits(Prayers.timeText(context,
                            context.getSharedPreferences(HomeActivity.PREFS_NAME, 0), at)))
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .setContentIntent(full)
                    .setAutoCancel(true)
                    .setTimeoutAfter(20 * 60_000L);
            if (screenOn) b.setFullScreenIntent(full, true);
            manager.notify(NOTIFICATION_ID, b.build());
        }
        if (screenOn) {
            // Sara Home is the TV's launcher and usually on screen; then a direct start is allowed. If Android blocks
            // it (another app in front), the full-screen intent above shows the same overlay.
            try {
                context.startActivity(show);
            } catch (Throwable quiet) {
                Quiet.log("SaraAdhan:127", quiet);
            }
        }
    }
}
