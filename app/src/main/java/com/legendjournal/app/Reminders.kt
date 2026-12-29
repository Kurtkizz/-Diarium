package com.legendjournal.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.concurrent.thread

data class Reminder(val id: String, val title: String, val message: String, val default: Int, val code: Int)

object Reminders {
    val all = listOf(
        Reminder("morning", "Wake-up prayer", "Good morning. Pray, then tell me about yesterday.", 7 * 60, 1),
        Reminder("night", "Night prayer", "Before you sleep, take a quiet moment.", 21 * 60 + 30, 2)
    )

    private fun alarm(context: Context, id: String, code: Int) = PendingIntent.getBroadcast(
        context, code, Intent(context, ReminderReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun set(context: Context, at: Long, intent: PendingIntent) {
        val manager = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms())
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    /** Reads the database, so call it off the main thread. */
    fun schedule(context: Context) {
        val dao = Db.get(context).dao()
        all.forEach {
            val minute = dao.setting(it.id + "_time")?.toIntOrNull() ?: it.default
            var next = LocalDate.now().atTime(LocalTime.of(minute / 60, minute % 60)).atZone(ZoneId.systemDefault())
            if (next.toInstant().toEpochMilli() <= System.currentTimeMillis()) next = next.plusDays(1)
            set(context, next.toInstant().toEpochMilli(), alarm(context, it.id, it.code))
        }
    }

    fun test(context: Context) = set(context, System.currentTimeMillis() + 60_000, alarm(context, "morning", 99))

    fun show(context: Context, reminder: Reminder) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("prayers", "Prayer reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, reminder.code,
            Intent(context, MainActivity::class.java).putExtra("prayer", true).putExtra("flow", if (reminder.id == "morning") 1 else 2)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(reminder.code, Notification.Builder(context, "prayers")
            .setSmallIcon(R.drawable.notify).setContentTitle(reminder.title).setContentText(reminder.message)
            .setContentIntent(open).setAutoCancel(true).build())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.all.find { it.id == intent.getStringExtra("id") }?.let { Reminders.show(context, it) }
        val pending = goAsync()
        val app = context.applicationContext
        thread { try { Reminders.schedule(app); AutoBackup.run(app) } finally { pending.finish() } }
    }
}
