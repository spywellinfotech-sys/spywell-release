package com.spywell.mycontacts

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

const val KIND_FOLLOWUP = "followup"
const val KIND_COMMIT = "commitment"
const val KIND_TASK = "task"

/** A follow-up, a commitment ("kal tak payment") or a plain task with a date and time. */
data class Task(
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
data class Interaction(
    val id: String = UUID.randomUUID().toString(),
    val contactId: String = "",
    val name: String = "",
    val phone: String = "",
    val at: Long = 0L,
    val outcome: String = "",
    val note: String = "",
)

/** Someone to call: a saved contact or just a number from the call log. */
data class Person(val name: String, val phone: String, val contactId: String = "")

internal fun zone(): ZoneId = ZoneId.systemDefault()

internal fun millisOf(d: LocalDate, t: LocalTime): Long = d.atTime(t).atZone(zone()).toInstant().toEpochMilli()

internal fun startOfDay(d: LocalDate): Long = d.atStartOfDay(zone()).toInstant().toEpochMilli()

internal fun kindLabel(kind: String): String = when (kind) {
    KIND_COMMIT -> "Commitment"
    KIND_TASK -> "Task"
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
    val a = Phones.key(phoneA)
    val b = Phones.key(phoneB)
    return a.length >= 5 && a == b
}

/** work.json is read both by the app and by the reminder receivers (which run without the app open). */
object WorkFile {
    private fun file(ctx: Context) = File(ctx.filesDir, "work.json")
    private fun backup(ctx: Context) = File(ctx.filesDir, "work.bak.json")

    fun read(ctx: Context): Pair<List<Task>, List<Interaction>> {
        for (f in listOf(file(ctx), backup(ctx))) {
            if (!f.exists()) continue
            try {
                val root = JSONObject(f.readText())
                val tasks = mutableListOf<Task>()
                val ta = root.optJSONArray("tasks") ?: JSONArray()
                for (i in 0 until ta.length()) {
                    val o = ta.getJSONObject(i)
                    tasks += Task(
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
                val logs = mutableListOf<Interaction>()
                val la = root.optJSONArray("logs") ?: JSONArray()
                for (i in 0 until la.length()) {
                    val o = la.getJSONObject(i)
                    logs += Interaction(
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
        return emptyList<Task>() to emptyList()
    }

    @Synchronized
    fun write(ctx: Context, tasks: List<Task>, logs: List<Interaction>) {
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

class WorkStore(context: Context) {
    private val app = context.applicationContext

    val tasks = mutableStateListOf<Task>()
    val logs = mutableStateListOf<Interaction>()

    init {
        val (t, l) = WorkFile.read(app)
        tasks.addAll(t)
        logs.addAll(l)
    }

    private fun persist() = WorkFile.write(app, tasks.toList(), logs.toList())

    fun saveTask(t: Task) {
        val i = tasks.indexOfFirst { it.id == t.id }
        if (i >= 0) tasks[i] = t else tasks.add(t)
        persist()
        Reminders.schedule(app, t)
    }

    fun deleteTask(id: String) {
        tasks.removeAll { it.id == id }
        persist()
        Reminders.cancel(app, id)
    }

    fun setDone(id: String, done: Boolean) {
        val i = tasks.indexOfFirst { it.id == id }
        if (i < 0) return
        val t = tasks[i].copy(done = done, doneAt = if (done) System.currentTimeMillis() else 0L)
        tasks[i] = t
        persist()
        Reminders.schedule(app, t)
    }

    fun addLog(l: Interaction) {
        logs.add(l)
        persist()
    }

    fun tasksFor(c: Contact): List<Task> = tasks.filter { t ->
        sameWho(c.id, c.phone, t.contactId, t.phone) || sameWho(c.id, c.phone2, t.contactId, t.phone)
    }

    fun logsFor(contactId: String, phone: String): List<Interaction> =
        logs.filter { sameWho(contactId, phone, it.contactId, it.phone) }.sortedByDescending { it.at }

    fun logsFor(c: Contact): List<Interaction> =
        logs.filter { l ->
            sameWho(c.id, c.phone, l.contactId, l.phone) || sameWho(c.id, c.phone2, l.contactId, l.phone)
        }.sortedByDescending { it.at }
}
