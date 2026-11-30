package com.spywell.launcher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONObject
import kotlin.math.pow

/** Counts how often each app is opened from RedLine, so the most used ones can be grouped. */
object Usage {
    private var prefs: SharedPreferences? = null
    val counts = mutableStateMapOf<String, Int>()
    private val last = HashMap<String, Long>()

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("usage", Context.MODE_PRIVATE)
        prefs = p
        try {
            val o = JSONObject(p.getString("data", "{}") ?: "{}")
            val ids = o.keys()
            while (ids.hasNext()) {
                val k = ids.next()
                val j = o.getJSONObject(k)
                counts[k] = j.optInt("c", 0)
                last[k] = j.optLong("t", 0L)
            }
        } catch (e: Exception) {
            counts.clear()
            last.clear()
        }
    }

    fun record(key: String) {
        counts[key] = (counts[key] ?: 0) + 1
        last[key] = System.currentTimeMillis()
        if (counts.values.sum() > 400) {
            // Keep numbers small so new habits can overtake old ones.
            for (k in counts.keys.toList()) {
                val v = (counts[k] ?: 0) / 2
                if (v <= 0) {
                    counts.remove(k)
                    last.remove(k)
                } else {
                    counts[k] = v
                }
            }
        }
        save()
    }

    fun clear() {
        counts.clear()
        last.clear()
        save()
    }

    /** Most used first; recent use counts more than old use. Needs at least 2 opens. */
    fun top(n: Int, valid: Set<String>): List<String> {
        val now = System.currentTimeMillis()
        val scored = ArrayList<Pair<String, Double>>()
        for ((k, c) in counts) {
            if (k !in valid || c < 2) continue
            val days = ((now - (last[k] ?: now)) / 86_400_000.0).coerceAtLeast(0.0)
            scored.add(k to c * 0.95.pow(days))
        }
        return scored.sortedByDescending { it.second }.take(n).map { it.first }
    }

    private fun save() {
        val o = JSONObject()
        for ((k, c) in counts) {
            o.put(k, JSONObject().put("c", c).put("t", last[k] ?: 0L))
        }
        prefs?.edit()?.putString("data", o.toString())?.apply()
    }
}
