package app.randomphotoshare;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public final class PhotoReminder extends BroadcastReceiver {
    private static final String CHANNEL_ID = "photo_reminders";
    private static final int NOTIFICATION_ID = 1;
    private static final String ALARM = "app.randomphotoshare.PHOTO_REMINDER";
    private static final String NEXT = "next";
    private static final String INTERVAL = "interval";
    private static final String RECIPIENT = "recipient";

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("photo_reminder", Context.MODE_PRIVATE);
    }

    static long nextTime(Context context) {
        return settings(context).getLong(NEXT, 0);
    }

    static long interval(Context context) {
        return settings(context).getLong(INTERVAL, 0);
    }

    static String recipient(Context context) {
        return settings(context).getString(RECIPIENT, "");
    }

    static boolean notificationsEnabled(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_ID, "Photo reminders", NotificationManager.IMPORTANCE_DEFAULT));
        return manager.areNotificationsEnabled()
                && manager.getNotificationChannel(CHANNEL_ID).getImportance()
                != NotificationManager.IMPORTANCE_NONE;
    }

    static void save(Context context, long time, long interval, String recipient) {
        settings(context).edit().putLong(NEXT, time).putLong(INTERVAL, interval)
                .putString(RECIPIENT, recipient).apply();
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        arm(context, time);
    }

    static void cancel(Context context) {
        settings(context).edit().remove(NEXT).apply();
        context.getSystemService(AlarmManager.class).cancel(alarmIntent(context));
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
    }

    private static PendingIntent alarmIntent(Context context) {
        return PendingIntent.getBroadcast(context, 0,
                new Intent(context, PhotoReminder.class).setAction(ALARM),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private static void arm(Context context, long time) {
        context.getSystemService(AlarmManager.class)
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarmIntent(context));
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        long time = nextTime(context);
        if (time == 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!ALARM.equals(intent.getAction()) || now < time) {
            arm(context, time);
            return;
        }

        long interval = interval(context);
        long following = interval == 0 ? 0 : nextOccurrenceAfter(time, interval, now);
        settings(context).edit().putLong(NEXT, following).apply();
        if (following != 0) {
            arm(context, following);
        }
        if (notificationsEnabled(context)) {
            showNotification(context);
        }
    }

    static long nextOccurrenceAfter(long due, long interval, long now) {
        return now - (now - due) % interval + interval;
    }

    private static void showNotification(Context context) {
        Intent open = new Intent(context, ReminderActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(
                context, 0, open, PendingIntent.FLAG_IMMUTABLE);
        String recipient = recipient(context);
        String message = recipient.isEmpty()
                ? "Tap to pick a random photo and open Discord."
                : "For " + recipient + " · Tap to open Discord with a random photo.";
        Notification notification = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_gallery)
                .setContentTitle("Time to share a photo")
                .setContentText(message)
                .setStyle(new Notification.BigTextStyle().bigText(message))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build();
        context.getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification);
    }
}
