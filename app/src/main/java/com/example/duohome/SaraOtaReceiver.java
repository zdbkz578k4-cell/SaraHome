package com.example.duohome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * [agent-tv-features] Result of the PackageInstaller session committed by TvUpdater.install.
 * STATUS_PENDING_USER_ACTION: Android wants the user to confirm (first self-update, installer of record differs,
 * API < 31…): the system prompt is opened, and a notification with the same prompt is left in case the start is blocked.
 */
public class SaraOtaReceiver extends BroadcastReceiver {
    static final String ACTION_STATUS = "com.example.duohome.tv.OTA_STATUS";
    /** 4.16.1-tv: an app received by «استقبال الملفات» being installed. */
    static final String ACTION_DROP = "com.example.duohome.tv.DROP_STATUS";
    private static final String CHANNEL = "sara_ota";
    private static final int NOTIFY_ID = 612;

    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context context, Intent intent) {
        Lang.init(context); // 4.10.0-tv: notifications in the interface language
        if (ACTION_DROP.equals(intent.getAction())) {
            dropStatus(context, intent);
            return;
        }
        if (!ACTION_STATUS.equals(intent.getAction())) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm == null) return;
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(confirm);
            } catch (Throwable quiet) {
                Quiet.log("SaraOtaReceiver:35", quiet);
            }
            notify(context, Lang.t("اضغط لتأكيد تثبيت تحديث سارة هوم"),
                    PendingIntent.getActivity(context, NOTIFY_ID, confirm, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            TvUpdater.clearReady(context); // usually not reached: the process is replaced first
        } else if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            String why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Toast.makeText(context, Lang.t("تعذر تثبيت التحديث") + (why == null ? "" : ": " + why), Toast.LENGTH_LONG).show();
            if (status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INVALID
                    || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) {
                TvUpdater.clearReady(context);
            }
        }
    }

    /** A received app: Android's confirmation shown, then «تم التثبيت» or why it failed. */
    @SuppressWarnings("deprecation")
    private static void dropStatus(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm == null) return;
            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(confirm);
            } catch (Throwable quiet) {
                Quiet.log("SaraOtaReceiver:drop", quiet);
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, Lang.t("✓ تم تثبيت التطبيق"), Toast.LENGTH_LONG).show();
        } else if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            String why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Toast.makeText(context, Lang.t("تعذر تثبيت التطبيق") + (why == null ? "" : ": " + why), Toast.LENGTH_LONG).show();
        }
    }

    private static void notify(Context context, String text, PendingIntent content) {
        if (!ReminderReceiver.canNotify(context)) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("تحديثات سارة هوم"), NotificationManager.IMPORTANCE_DEFAULT));
        nm.notify(NOTIFY_ID, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(Lang.t("تحديث سارة هوم"))
                .setContentText(text)
                .setContentIntent(content)
                .setAutoCancel(true)
                .build());
    }
}
