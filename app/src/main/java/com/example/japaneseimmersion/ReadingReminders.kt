package com.example.japaneseimmersion

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

internal data class ReminderPreferences(val enabled: Boolean = false, val time: LocalTime = LocalTime.of(9, 0))

internal object ReadingReminders {
    const val OPEN_READING = "com.example.japaneseimmersion.OPEN_READING"
    private const val REMIND = "com.example.japaneseimmersion.REMIND"
    private const val CHANNEL = "daily-reading"
    private const val NOTIFICATION = 1
    private const val READING_REQUEST = 2
    private const val ALARM_REQUEST = 3

    private fun preferences(context: Context) = context.getSharedPreferences("reading-reminders", Context.MODE_PRIVATE)

    fun read(context: Context): ReminderPreferences {
        val settings = preferences(context)
        return ReminderPreferences(
            enabled = settings.getBoolean("enabled", false),
            time = LocalTime.of(settings.getInt("hour", 9), settings.getInt("minute", 0)),
        )
    }

    fun save(context: Context, settings: ReminderPreferences) {
        preferences(context).edit {
            putBoolean("enabled", settings.enabled)
            putInt("hour", settings.time.hour)
            putInt("minute", settings.time.minute)
        }
        scheduleNext(context)
    }

    fun canNotify(context: Context): Boolean {
        val notifications = context.getSystemService(NotificationManager::class.java) ?: return false
        return notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun scheduleNext(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val alarm = PendingIntent.getBroadcast(
            context, ALARM_REQUEST, Intent(context, ReadingReminderReceiver::class.java).setAction(REMIND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val settings = read(context)
        if (!settings.enabled || !canNotify(context)) {
            alarms.cancel(alarm)
            return
        }
        val now = ZonedDateTime.now()
        val today = now.toLocalDate().atTime(settings.time).atZone(now.zone)
        val next = if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(settings.time).atZone(now.zone)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), alarm)
    }

    fun handleBroadcast(context: Context, action: String?) {
        if (action == REMIND && read(context).enabled) {
            val day = LocalDate.now().toString()
            val settings = preferences(context)
            if (settings.getString("last_sent_day", null) != day && notify(context)) {
                settings.edit { putString("last_sent_day", day) }
            }
        }
        scheduleNext(context)
    }

    fun notify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (!canNotify(context)) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.daily_reminder), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val reading = Intent(context, ReaderActivity::class.java).setAction(OPEN_READING)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(
            context, READING_REQUEST, reading, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(context.getString(R.string.daily_reading))
            .setContentText(context.getString(R.string.reminder_body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION, notification)
        return true
    }
}

class ReadingReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReadingReminders.handleBroadcast(context, intent.action)
    }
}
