package com.spywell.mycontacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import org.json.JSONArray
import java.io.File

/**
 * Many phones delete call-log entries older than ~30 days (or beyond a few hundred calls).
 * This keeps the app's own permanent copy: every sync adds the phone's current entries and never removes old ones.
 * Entries the phone already deleted before the first sync cannot be recovered.
 */
object CallArchive {
    private fun file(ctx: Context) = File(ctx.filesDir, "calls.json")

    private fun key(e: CallEntry) = "${e.date}|${Phones.key(e.number)}|${e.type}"

    fun load(ctx: Context): List<CallEntry> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val a = JSONArray(f.readText())
            val out = ArrayList<CallEntry>(a.length())
            for (i in 0 until a.length()) {
                val o = a.getJSONArray(i)
                out.add(CallEntry(o.getString(0), o.getString(1), o.getInt(2), o.getLong(3), o.getLong(4)))
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(ctx: Context, list: List<CallEntry>) {
        try {
            val a = JSONArray()
            list.forEach { a.put(JSONArray().put(it.number).put(it.name).put(it.type).put(it.date).put(it.duration)) }
            val tmp = File(ctx.filesDir, "calls.tmp.json")
            tmp.writeText(a.toString())
            tmp.copyTo(file(ctx), overwrite = true)
            tmp.delete()
        } catch (e: Exception) {
            // storage unavailable: the phone's own log is still read next time
        }
    }

    /** Adds the phone's call log to the archive and returns everything, newest first. */
    @Synchronized
    fun sync(ctx: Context): List<CallEntry> {
        val stored = load(ctx)
        val phone = try {
            LogReader.calls(ctx)
        } catch (e: Exception) {
            return stored.sortedByDescending { it.date }
        }
        val seen = HashSet<String>(stored.size * 2)
        stored.forEach { seen.add(key(it)) }
        val fresh = phone.filter { seen.add(key(it)) }
        if (fresh.isEmpty()) return stored.sortedByDescending { it.date }
        val all = (stored + fresh).sortedByDescending { it.date }
        save(ctx, all)
        return all
    }

    fun syncIfPermitted(ctx: Context) {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            sync(ctx)
        }
    }
}
