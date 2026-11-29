package com.spywell.mycontacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper

/**
 * Daily copy of the phone / Google contacts into the app's own list.
 * Only new contacts are added (same number = merged into the existing one). Contacts you deleted inside
 * the app are remembered and are not brought back. Nothing is ever removed from the phone.
 */
object AutoSync {
    private const val PREFS = "followup_sync"

    fun enabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("auto", true)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("auto", on).apply()
    }

    fun lastRun(ctx: Context): Long =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("last", 0L)

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /**
     * Reads the phone contacts off the main thread, then merges them into the app list on the main thread.
     * [onDone] gets the number of new contacts, or -1 when nothing was done (switched off, no permission, error).
     */
    fun runAsync(ctx: Context, force: Boolean = false, onDone: (Int) -> Unit) {
        val app = ctx.applicationContext
        val main = Handler(Looper.getMainLooper())
        if ((!force && !enabled(app)) || !hasPermission(app)) {
            main.post { onDone(-1) }
            return
        }
        Thread {
            val incoming = try {
                DeviceContacts.read(app)
            } catch (e: Exception) {
                null
            }
            main.post {
                var added = -1
                if (incoming != null) {
                    val store = ContactStore.get(app)
                    val blocked = store.deletedKeys()
                    val fresh = incoming.filter { c ->
                        val k = c.keys()
                        k.isEmpty() || !k.all { it in blocked }
                    }
                    added = store.importContacts(fresh, null, null).added
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putLong("last", System.currentTimeMillis()).apply()
                }
                onDone(added)
            }
        }.start()
    }
}
