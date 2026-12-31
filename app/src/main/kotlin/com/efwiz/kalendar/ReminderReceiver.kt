package com.efwiz.kalendar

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
import androidx.core.content.ContextCompat
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object ReminderScheduler {
    private const val CHANNEL_ID = "calendar_events"
    private const val SILENT_CHANNEL_ID = "calendar_events_silent"

    fun schedule(context: Context, event: CalendarEvent) {
        if (event.reminderMinutes <= 0) return
        val time = if (event.allDay) LocalTime.of(9, 0) else runCatching {
            LocalTime.parse(event.startTime)
        }.getOrDefault(LocalTime.of(9, 0))
        val triggerAt = LocalDateTime.of(event.startDate, time)
            .minusMinutes(event.reminderMinutes.toLong())
            .atZone(ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        if (triggerAt <= System.currentTimeMillis()) return

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.efwiz.kalendar.REMINDER"
            putExtra("event_id", event.id)
            putExtra("title", event.title)
            putExtra("description", event.description)
            putExtra("melody", event.melody)
        }
        val pending = PendingIntent.getBroadcast(
            context, event.id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }

    fun cancel(context: Context, eventId: Long) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.efwiz.kalendar.REMINDER"
        }
        val pending = PendingIntent.getBroadcast(
            context, eventId.toInt(), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pending)
        pending.cancel()
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannels(listOf(
                NotificationChannel(CHANNEL_ID, "События календаря", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Напоминания о событиях календаря"
                },
                NotificationChannel(SILENT_CHANNEL_ID, "Тихие напоминания", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Напоминания без звука"
                    setSound(null, null)
                    enableVibration(false)
                }
            ))
        }
    }

    fun show(context: Context, title: String, description: String, id: Int, melody: Boolean) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val openPending = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, if (melody) CHANNEL_ID else SILENT_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context).apply { if (melody) setDefaults(Notification.DEFAULT_SOUND) else setDefaults(0) }
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(description.ifBlank { "Событие в календаре" })
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(id, notification)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val store = CalendarStore(context)
            store.allEvents().filter { it.reminderMinutes > 0 }.forEach { ReminderScheduler.schedule(context, it) }
            store.close()
            return
        }
        val title = intent.getStringExtra("title") ?: "Напоминание"
        val description = intent.getStringExtra("description").orEmpty()
        val id = intent.getLongExtra("event_id", 0L).toInt()
        val melody = intent.getBooleanExtra("melody", false)
        ReminderScheduler.show(context, title, description, id, melody)
    }
}
