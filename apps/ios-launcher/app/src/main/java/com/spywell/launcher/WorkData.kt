package com.spywell.launcher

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
import androidx.compose.runtime.mutableStateListOf
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject


const val KIND_FOLLOWUP = "followup"
const val KIND_COMMIT = "commitment"
const val KIND_TASK = "task"

/** A follow-up, a commitment ("kal tak payment") or a plain task with a date and time. */
data class WTask(
    val id: String = UUID.randomUUID().toString(),
    /** Empty when the number is not a saved contact (for example picked from the call log). */
    val contactId: String = "",
    val name: String = "",
    val phone: String = "",
    val title: String = "",
    val note: String = "",
    val dueAt: Long = 0L,
    val kind: String = KIND_FOLLOWUP,
    val amount: String = "",
    val done: Boolean = false,
    val doneAt: Long = 0L,
)

/** One finished call: what happened and a note. */
data class WLog(
    val id: String = UUID.randomUUID().toString(),
    val contactId: String = "",
    val name: String = "",
    val phone: String = "",
    val at: Long = 0L,
    val outcome: String = "",
    val note: String = "",
)

/** Someone to call: a saved contact or just a number from the call log. */
data class WPerson(val name: String, val phone: String, val contactId: String = "")

internal fun zone(): ZoneId = ZoneId.systemDefault()

internal fun millisOf(d: LocalDate, t: LocalTime): Long = d.atTime(t).atZone(zone()).toInstant().toEpochMilli()

internal fun startOfDay(d: LocalDate): Long = d.atStartOfDay(zone()).toInstant().toEpochMilli()

internal fun kindLabel(kind: String): String = when (kind) {
    KIND_COMMIT -> "Commitment"
    KIND_TASK -> "WTask"
    else -> "Follow-up"
}

internal fun dueText(ms: Long): String {
    val z = Instant.ofEpochMilli(ms).atZone(zone())
    val d = z.toLocalDate()
    val today = LocalDate.now()
    val time = z.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault()))
    val day = when (d) {
        today -> "Aaj"
        today.plusDays(1) -> "Kal"
        today.minusDays(1) -> "Beeta kal"
        else -> z.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()))
    }
    return "$day, $time"
}

/** The same person: matching contact id, or the same phone number. */
internal fun sameWho(idA: String, phoneA: String, idB: String, phoneB: String): Boolean {
    if (idA.isNotEmpty() && idA == idB) return true
    val a = wkey(phoneA)
    val b = wkey(phoneB)
    return a.length >= 5 && a == b
}

/** work.json is read both by the app and by the reminder receivers (which run without the app open). */
object WWorkFile {
    private fun file(ctx: Context) = File(ctx.filesDir, "work.json")
    private fun backup(ctx: Context) = File(ctx.filesDir, "work.bak.json")

    fun read(ctx: Context): Pair<List<WTask>, List<WLog>> {
        for (f in listOf(file(ctx), backup(ctx))) {
            if (!f.exists()) continue
            try {
                val root = JSONObject(f.readText())
                val tasks = mutableListOf<WTask>()
                val ta = root.optJSONArray("tasks") ?: JSONArray()
                for (i in 0 until ta.length()) {
                    val o = ta.getJSONObject(i)
                    tasks += WTask(
                        id = o.optString("id"),
                        contactId = o.optString("contactId"),
                        name = o.optString("name"),
                        phone = o.optString("phone"),
                        title = o.optString("title"),
                        note = o.optString("note"),
                        dueAt = o.optLong("dueAt"),
                        kind = o.optString("kind", KIND_FOLLOWUP),
                        amount = o.optString("amount"),
                        done = o.optBoolean("done"),
                        doneAt = o.optLong("doneAt"),
                    )
                }
                val logs = mutableListOf<WLog>()
                val la = root.optJSONArray("logs") ?: JSONArray()
                for (i in 0 until la.length()) {
                    val o = la.getJSONObject(i)
                    logs += WLog(
                        id = o.optString("id"),
                        contactId = o.optString("contactId"),
                        name = o.optString("name"),
                        phone = o.optString("phone"),
                        at = o.optLong("at"),
                        outcome = o.optString("outcome"),
                        note = o.optString("note"),
                    )
                }
                return tasks to logs
            } catch (e: Exception) {
                // try the backup copy
            }
        }
        return emptyList<WTask>() to emptyList()
    }

    @Synchronized
    fun write(ctx: Context, tasks: List<WTask>, logs: List<WLog>) {
        val root = JSONObject()
        val ta = JSONArray()
        tasks.forEach { t ->
            ta.put(
                JSONObject()
                    .put("id", t.id).put("contactId", t.contactId).put("name", t.name).put("phone", t.phone)
                    .put("title", t.title).put("note", t.note).put("dueAt", t.dueAt).put("kind", t.kind)
                    .put("amount", t.amount).put("done", t.done).put("doneAt", t.doneAt)
            )
        }
        val la = JSONArray()
        logs.forEach { l ->
            la.put(
                JSONObject()
                    .put("id", l.id).put("contactId", l.contactId).put("name", l.name).put("phone", l.phone)
                    .put("at", l.at).put("outcome", l.outcome).put("note", l.note)
            )
        }
        root.put("tasks", ta).put("logs", la)
        try {
            val f = file(ctx)
            val tmp = File(ctx.filesDir, "work.tmp.json")
            tmp.writeText(root.toString())
            if (f.exists()) f.copyTo(backup(ctx), overwrite = true)
            tmp.copyTo(f, overwrite = true)
            tmp.delete()
        } catch (e: Exception) {
            // storage full or unavailable: keep running with the in-memory copy
        }
    }
}

class WWorkStore(context: Context) {
    private val app = context.applicationContext

    val tasks = mutableStateListOf<WTask>()
    val logs = mutableStateListOf<WLog>()

    init {
        val (t, l) = WWorkFile.read(app)
        tasks.addAll(t)
        logs.addAll(l)
    }

    private fun persist() = WWorkFile.write(app, tasks.toList(), logs.toList())

    fun saveTask(t: WTask) {
        val i = tasks.indexOfFirst { it.id == t.id }
        if (i >= 0) tasks[i] = t else tasks.add(t)
        persist()
        WReminders.schedule(app, t)
    }

    fun deleteTask(id: String) {
        tasks.removeAll { it.id == id }
        persist()
        WReminders.cancel(app, id)
    }

    fun setDone(id: String, done: Boolean) {
        val i = tasks.indexOfFirst { it.id == id }
        if (i < 0) return
        val t = tasks[i].copy(done = done, doneAt = if (done) System.currentTimeMillis() else 0L)
        tasks[i] = t
        persist()
        WReminders.schedule(app, t)
    }

    fun addLog(l: WLog) {
        logs.add(l)
        persist()
    }

    fun tasksFor(c: Contact): List<WTask> = tasks.filter { t ->
        sameWho(c.id, c.phone, t.contactId, t.phone) || sameWho(c.id, c.phone2, t.contactId, t.phone)
    }

    fun logsFor(contactId: String, phone: String): List<WLog> =
        logs.filter { sameWho(contactId, phone, it.contactId, it.phone) }.sortedByDescending { it.at }

    fun logsFor(c: Contact): List<WLog> =
        logs.filter { l ->
            sameWho(c.id, c.phone, l.contactId, l.phone) || sameWho(c.id, c.phone2, l.contactId, l.phone)
        }.sortedByDescending { it.at }
}


/**
 * Alarms for task reminders plus one summary every morning.
 * Alarms use setAndAllowWhileIdle (no exact-alarm permission): a reminder can be a few minutes late in battery saver.
 */
object WReminders {
    private const val CHANNEL = "tasks"
    const val ACTION_TASK = "com.spywell.iui.TASK_DUE"
    const val ACTION_DAILY = "com.spywell.iui.DAILY"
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
        val i = Intent(ctx, WReminderReceiver::class.java)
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

    fun schedule(ctx: Context, t: WTask) {
        cancel(ctx, t.id)
        if (t.done || t.dueAt <= System.currentTimeMillis()) return
        val pi = taskPending(ctx, t.id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        try {
            alarms(ctx).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.dueAt, pi)
        } catch (e: Exception) {
            // alarm limit reached or not allowed; the morning summary still lists the task
        }
    }

    fun scheduleAll(ctx: Context, tasks: List<WTask>) {
        tasks.forEach { schedule(ctx, it) }
    }

    private fun dailyPending(ctx: Context): PendingIntent {
        val i = Intent(ctx, WReminderReceiver::class.java).setAction(ACTION_DAILY)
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
        val i = Intent(ctx, DialerActivity::class.java)
            .putExtra("tab", 4)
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
        val t = WWorkFile.read(ctx).first.firstOrNull { it.id == id } ?: return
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
        val due = WWorkFile.read(ctx).first.filter { !it.done && it.dueAt < end }.sortedBy { it.dueAt }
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

class WReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WReminders.ACTION_TASK -> WReminders.showTask(context, intent.getStringExtra(WReminders.EXTRA_ID))
            WReminders.ACTION_DAILY -> {
                WReminders.scheduleDaily(context)
                WReminders.showDaily(context)
            }
        }
    }
}

/** Alarms are cleared on reboot and app update, so everything is armed again. */
class WBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            WReminders.ensureChannel(context)
            WReminders.scheduleAll(context, WWorkFile.read(context).first)
            WReminders.scheduleDaily(context)
        }
    }
}

internal fun wkey(s: String): String {
    val d = s.filter { it.isDigit() }
    return if (d.length > 10) d.takeLast(10) else d
}
