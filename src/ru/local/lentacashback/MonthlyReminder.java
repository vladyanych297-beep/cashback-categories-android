package ru.local.lentacashback;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.time.YearMonth;
import java.time.ZonedDateTime;

public final class MonthlyReminder extends BroadcastReceiver {
    private static final String FIRE = "ru.local.lentacashback.MONTHLY_REMINDER";
    private static final String CHANNEL = "monthly_categories";
    private static final int ID = 510;
    private static final String PREVIEW = FIRE + ".PREVIEW";

    static void preview(Context context) {
        if (!enabled(context)) return;
        context.getSystemService(AlarmManager.class).setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, System.currentTimeMillis()+10000,
                PendingIntent.getBroadcast(context, ID+1,
                    new Intent(context, MonthlyReminder.class).setAction(PREVIEW), PendingIntent.FLAG_IMMUTABLE));
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return settings(context).getBoolean("enabled", false);
    }

    static void setEnabled(Context context, boolean enabled) {
        settings(context).edit().putBoolean("enabled", enabled).apply();
        schedule(context);
        if (!enabled) { context.getSystemService(NotificationManager.class).cancel(ID); context.getSystemService(NotificationManager.class).cancel(ID+1); }
    }

    private static void schedule(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent trigger = PendingIntent.getBroadcast(context, ID,
                new Intent(context, MonthlyReminder.class).setAction(FIRE),
                PendingIntent.FLAG_IMMUTABLE);
        if (!enabled(context)) {
            alarms.cancel(trigger);
            return;
        }
        ZonedDateTime now = ZonedDateTime.now();
        ZonedDateTime next = now.withDayOfMonth(1).toLocalDate()
                .atTime(10, 0).atZone(now.getZone());
        if (!next.isAfter(now)) next = next.plusMonths(1);
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), trigger);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!enabled(context)) return;
        schedule(context);
        boolean preview = PREVIEW.equals(intent.getAction());
        if (!preview && !FIRE.equals(intent.getAction())) return;

        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        String month = YearMonth.now().toString();
        if (!notifications.areNotificationsEnabled() || (!preview && month.equals(settings(context).getString("sent", "")))) return;
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                "Напоминания о категориях", NotificationManager.IMPORTANCE_DEFAULT));
        Intent openStores = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(context, ID, openStores, PendingIntent.FLAG_IMMUTABLE);
        notifications.notify(preview ? ID+1 : ID, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Проверьте категории кэшбэка")
                .setContentText("Откройте магазины и обновите рекомендации на новый месяц.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .build());
        if (!preview) settings(context).edit().putString("sent", month).apply();
    }
}
