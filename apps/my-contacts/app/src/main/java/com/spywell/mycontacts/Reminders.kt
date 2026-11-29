package com.spywell.mycontacts

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Alarms for task reminders plus one summary every morning.
 * Alarms use setAndAllowWhileIdle (no exact-alarm permission): a reminder can be a few minutes late in battery saver.
 */
object Reminders {
    private const val CHANNEL = "tasks"
    const val ACTION_TASK = "com.spywell.mycontacts.TASK_DUE"
    const val ACTION_DAILY = "com.spywell.mycontacts.DAILY"
    const val EXTRA_ID = "task_id"
    const val EXTRA_OPEN_TASKS = "open_tasks"
    private const val DAILY_HOUR = 9
    private const val DAILY_NOTIFICATION_ID = 1

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Tasks aur follow-ups", NotificationManager.IMPORTANCE_HIGH)
            ch.description = "Follow-up, commitment aur roz subah ki task list"
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun alarms(ctx: Context): AlarmManager = ctx.getSystemService(AlarmManager::class.java)

    private fun taskPending(ctx: Context, id: String, flags: Int): PendingIntent? {
        val i = Intent(ctx, ReminderReceiver::class.java)
            .setAction(ACTION_TASK)
            .setData(Uri.parse("task://$id"))
            .putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(ctx, 0, i, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    fun cancel(ctx: Context, id: String) {
        val pi = taskPending(ctx, id, PendingIntent.FLAG_NO_CREATE) ?: return
        alarms(ctx).cancel(pi)
        pi.cancel()
    }

    fun schedule(ctx: Context, t: Task) {
        cancel(ctx, t.id)
        if (t.done || t.dueAt <= System.currentTimeMillis()) return
        val pi = taskPending(ctx, t.id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        try {
            alarms(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.dueAt, pi)
        } catch (e: Exception) {
            // alarm limit reached or not allowed; the morning summary still lists the task
        }
    }

    fun scheduleAll(ctx: Context, tasks: List<Task>) {
        tasks.forEach { schedule(ctx, it) }
    }

    private fun dailyPending(ctx: Context): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_DAILY)
        return PendingIntent.getBroadcast(ctx, 1, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Arms the next 9:00 AM summary; the receiver arms the following one when it fires. */
    fun scheduleDaily(ctx: Context) {
        var day = LocalDate.now()
        var at = millisOf(day, LocalTime.of(DAILY_HOUR, 0))
        if (at <= System.currentTimeMillis()) {
            day = day.plusDays(1)
            at = millisOf(day, LocalTime.of(DAILY_HOUR, 0))
        }
        try {
            alarms(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, dailyPending(ctx))
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_TASKS, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(ctx, 2, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun post(ctx: Context, id: Int, b: NotificationCompat.Builder) {
        try {
            NotificationManagerCompat.from(ctx).notify(id, b.build())
        } catch (e: SecurityException) {
            // notifications not allowed
        }
    }

    internal fun showTask(ctx: Context, id: String?) {
        if (id == null || !canNotify(ctx)) return
        ensureChannel(ctx)
        val t = WorkFile.read(ctx).first.firstOrNull { it.id == id } ?: return
        if (t.done) return
        val who = listOf(t.name, t.phone).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        val amount = if (t.kind == KIND_COMMIT && t.amount.isNotBlank()) " (₹${t.amount})" else ""
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("${kindLabel(t.kind)}: ${t.title}$amount")
            .setContentText(who.ifEmpty { "Abhi ka time ho gaya" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(who, t.note).filter { it.isNotBlank() }.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
        post(ctx, id.hashCode(), b)
    }

    internal fun notifyInfo(ctx: Context, title: String, text: String) {
        if (!canNotify(ctx)) return
        ensureChannel(ctx)
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
        post(ctx, 2, b)
    }

    internal fun showDaily(ctx: Context) {
        if (!canNotify(ctx)) return
        ensureChannel(ctx)
        val today = LocalDate.now()
        val start = startOfDay(today)
        val end = startOfDay(today.plusDays(1))
        val due = WorkFile.read(ctx).first.filter { !it.done && it.dueAt < end }.sortedBy { it.dueAt }
        if (due.isEmpty()) return
        val late = due.count { it.dueAt < start }
        val title = "Aaj ke ${due.size} tasks" + if (late > 0) " · $late late" else ""
        val fmt = DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault())
        val style = NotificationCompat.InboxStyle()
        due.take(6).forEach { t ->
            val time = if (t.dueAt < start) "Late" else Instant.ofEpochMilli(t.dueAt).atZone(zone()).format(fmt)
            style.addLine("$time  ${t.name.ifBlank { t.phone }} — ${t.title}")
        }
        if (due.size > 6) style.setSummaryText("+${due.size - 6} aur")
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText("Khol kar dekho")
            .setStyle(style)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
        post(ctx, DAILY_NOTIFICATION_ID, b)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Reminders.ACTION_TASK -> Reminders.showTask(context, intent.getStringExtra(Reminders.EXTRA_ID))
            Reminders.ACTION_DAILY -> {
                Reminders.scheduleDaily(context)
                val pending = goAsync()
                Thread {
                    try {
                        CallArchive.syncIfPermitted(context)
                    } catch (e: Exception) {
                        // keep going
                    }
                    Reminders.showDaily(context)
                    AutoSync.runAsync(context) { added ->
                        if (added > 0) Reminders.notifyInfo(context, "Contacts sync", "$added naye contacts phone se add hue")
                        pending.finish()
                    }
                }.start()
            }
        }
    }
}

/** Alarms are cleared on reboot and app update, so everything is armed again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Reminders.ensureChannel(context)
            Reminders.scheduleAll(context, WorkFile.read(context).first)
            Reminders.scheduleDaily(context)
        }
    }
}
