package com.thanhfaith.healthify;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;

import java.util.Calendar;
import java.util.Objects;

final class ReminderSchedule {
    static final String CHANNEL = "journal_reminders";
    static final String FIRE = "com.thanhfaith.healthify.REMINDER";
    static final String OPEN_TODAY = "com.thanhfaith.healthify.REMINDER_TODAY";
    static final String UID = "reminder_uid";
    private static final String SLOT = "slot";
    private static final String DUE = "due";
    private static final String OWNER = "scheduled_owner";
    private static final String ASKED = "asked_to_post";
    private static final int ALARM_FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT;

    enum Slot {
        MORNING(1, R.string.reminder_morning, 9 * 60),
        AFTERNOON(2, R.string.reminder_afternoon, 13 * 60),
        EVENING(3, R.string.reminder_evening, 19 * 60);

        final int id;
        final int label;
        final int defaultMinutes;

        Slot(int id, int label, int defaultMinutes) {
            this.id = id;
            this.label = label;
            this.defaultMinutes = defaultMinutes;
        }
    }

    record Preference(boolean enabled, int minutes) {}

    private ReminderSchedule() {}

    static String currentUid(Context context) {
        FirebaseAuth auth = AccountAuth.configuredInstance(context);
        return auth == null ? null : auth.getUid();
    }

    static Preference read(Context context, String uid, Slot slot) {
        SharedPreferences prefs = prefs(context);
        String key = "settings." + slot.id + "." + uid;
        return new Preference(prefs.getBoolean(key + ".enabled", false),
                prefs.getInt(key + ".minutes", slot.defaultMinutes));
    }

    static void update(Context context, String uid, Slot slot, Preference value) {
        if (!uid.equals(currentUid(context))) {
            return;
        }
        String key = "settings." + slot.id + "." + uid;
        prefs(context).edit().putBoolean(key + ".enabled", value.enabled)
                .putInt(key + ".minutes", value.minutes).apply();
        cancelAlarm(context, slot);
        cancelNotification(context, slot);
        sync(context);
    }

    static boolean permissionRequested(Context context) {
        return prefs(context).getBoolean(ASKED, false);
    }

    static void recordPermissionRequest(Context context) {
        prefs(context).edit().putBoolean(ASKED, true).apply();
    }

    static boolean channelBlocked(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            return false;
        }
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = notifications.getNotificationChannel(CHANNEL);
        return channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE;
    }

    static boolean canNotify(Context context) {
        return (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                && NotificationManagerCompat.from(context).areNotificationsEnabled()
                && !channelBlocked(context);
    }

    static void resetAlarms(Context context) {
        for (Slot slot : Slot.values()) {
            cancelAlarm(context, slot);
        }
        sync(context);
    }

    static void sync(Context context) {
        SharedPreferences prefs = prefs(context);
        String uid = currentUid(context);
        boolean ownerChanged = !Objects.equals(uid, prefs.getString(OWNER, null));
        if (ownerChanged) {
            prefs.edit().putString(OWNER, uid).apply();
        }
        boolean allowed = uid != null && canNotify(context);
        for (Slot slot : Slot.values()) {
            if (ownerChanged || !allowed) {
                cancelAlarm(context, slot);
                cancelNotification(context, slot);
            }
            if (allowed) {
                Preference setting = read(context, uid, slot);
                if (!setting.enabled) {
                    cancelAlarm(context, slot);
                } else if (findAlarm(context, slot) == null || prefs.getLong(dueKey(slot), 0) == 0) {
                    schedule(context, uid, slot, setting.minutes);
                }
            }
        }
    }

    static void receiveAlarm(Context context, Intent intent) {
        String uid = intent.getStringExtra(UID);
        if (uid == null || !uid.equals(currentUid(context))) {
            return;
        }
        int id = intent.getIntExtra(SLOT, 0);
        long due = intent.getLongExtra(DUE, 0);
        for (Slot slot : Slot.values()) {
            if (slot.id != id || due <= 0 || due > System.currentTimeMillis()
                    || due != prefs(context).getLong(dueKey(slot), 0)) {
                continue;
            }
            Preference setting = read(context, uid, slot);
            cancelAlarm(context, slot);
            if (setting.enabled && canNotify(context)) {
                schedule(context, uid, slot, setting.minutes);
                post(context, uid, slot);
            }
            return;
        }
    }

    private static void schedule(Context context, String uid, Slot slot, int minutes) {
        long due = nextDue(Calendar.getInstance(), minutes);
        Intent intent = alarmIntent(context).putExtra(UID, uid)
                .putExtra(SLOT, slot.id).putExtra(DUE, due);
        PendingIntent alarm = PendingIntent.getBroadcast(context, slot.id, intent,
                ALARM_FLAGS | PendingIntent.FLAG_CANCEL_CURRENT);
        prefs(context).edit().putLong(dueKey(slot), due).apply();
        context.getSystemService(AlarmManager.class)
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, alarm);
    }

    static long nextDue(Calendar now, int minutes) {
        Calendar due = (Calendar) now.clone();
        setTime(due, minutes);
        if (due.getTimeInMillis() <= now.getTimeInMillis()) {
            due = (Calendar) now.clone();
            due.add(Calendar.DATE, 1);
            setTime(due, minutes);
        }
        return due.getTimeInMillis();
    }

    private static void setTime(Calendar day, int minutes) {
        day.set(Calendar.HOUR_OF_DAY, minutes / 60);
        day.set(Calendar.MINUTE, minutes % 60);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);
    }

    private static Intent alarmIntent(Context context) {
        return new Intent(context, ReminderReceiver.class).setAction(FIRE);
    }

    private static PendingIntent findAlarm(Context context, Slot slot) {
        return PendingIntent.getBroadcast(context, slot.id, alarmIntent(context),
                ALARM_FLAGS | PendingIntent.FLAG_NO_CREATE);
    }

    private static void cancelAlarm(Context context, Slot slot) {
        PendingIntent alarm = findAlarm(context, slot);
        if (alarm != null) {
            context.getSystemService(AlarmManager.class).cancel(alarm);
            alarm.cancel();
        }
        SharedPreferences prefs = prefs(context);
        if (prefs.contains(dueKey(slot))) {
            prefs.edit().remove(dueKey(slot)).apply();
        }
    }

    private static String dueKey(Slot slot) {
        return "due." + slot.id;
    }

    private static void cancelNotification(Context context, Slot slot) {
        NotificationManagerCompat.from(context).cancel(slot.id);
    }

    @SuppressLint("MissingPermission") // canNotify checks the runtime permission and notification settings.
    private static void post(Context context, String uid, Slot slot) {
        if (!canNotify(context)) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager notifications = context.getSystemService(NotificationManager.class);
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                    context.getString(R.string.reminders_channel_name), NotificationManager.IMPORTANCE_DEFAULT));
        }
        Intent open = new Intent(context, MainActivity.class)
                .setAction(OPEN_TODAY).putExtra(UID, uid)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, slot.id, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationManagerCompat.from(context).notify(slot.id,
                new NotificationCompat.Builder(context, CHANNEL)
                        .setSmallIcon(R.drawable.ic_reminder)
                        .setContentTitle(context.getString(R.string.reminders_channel_name))
                        .setContentText(context.getString(R.string.reminder_notification_body,
                                context.getString(slot.label)))
                        .setContentIntent(tap)
                        .setAutoCancel(true)
                        .build());
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("reminders", Context.MODE_PRIVATE);
    }
}
