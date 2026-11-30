package com.spywell.launcher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates RedLine from the public SpyWell release page (tag "redline-v<version>").
 * Android never lets an app install itself with zero prompts the first time: the first update asks for
 * "Allow from this source" and one Install tap; later updates install quietly on Android 12+ when RedLine
 * installed the previous one.
 */
object AutoUpdate {
    private const val REPO = "spywellinfotech-sys/spywell-release"
    private const val PREFIX = "redline-v"
    private const val PREFS = "autoupdate"
    private val ui = Handler(Looper.getMainLooper())

    @Volatile private var running = false

    fun enabled(ctx: Context): Boolean = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
    fun setEnabled(ctx: Context, on: Boolean) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply() }

    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val l = local.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Called when the launcher opens: at most one check every 6 hours. */
    fun maybeCheck(ctx: Context) {
        if (!enabled(ctx)) return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - p.getLong("last", 0L) < 6 * 3600_000L) return
        check(ctx, manual = false)
    }

    fun check(ctx: Context, manual: Boolean) {
        if (running) return
        val app = ctx.applicationContext
        running = true
        Thread {
            try {
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("last", System.currentTimeMillis()).apply()
                val found = latest()
                if (found == null || !isNewer(found.first, BuildConfig.VERSION_NAME)) {
                    if (manual) toast(app, "RedLine is up to date (v${BuildConfig.VERSION_NAME})")
                } else {
                    toast(app, "Downloading RedLine v${found.first}…")
                    val f = download(app, found.first, found.second)
                    install(app, f)
                }
            } catch (e: Exception) {
                if (manual) toast(app, "Update check failed: ${e.message ?: "no internet"}")
            } finally {
                running = false
            }
        }.start()
    }

    private fun toast(ctx: Context, m: String) = ui.post { Toast.makeText(ctx, m, Toast.LENGTH_LONG).show() }

    /** Newest "redline-v*" release that has an APK: (version, apk url). */
    private fun latest(): Pair<String, String>? {
        val c = URL("https://api.github.com/repos/$REPO/releases?per_page=30").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        if (c.responseCode != 200) throw IllegalStateException("GitHub ${c.responseCode}")
        val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
        var best: Pair<String, String>? = null
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
            val tag = r.optString("tag_name")
            if (!tag.startsWith(PREFIX)) continue
            val v = tag.removePrefix(PREFIX)
            val assets = r.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                if (a.optString("name").endsWith(".apk")) {
                    val cur = best
                    if (cur == null || isNewer(v, cur.first)) best = v to a.getString("browser_download_url")
                    break
                }
            }
        }
        return best
    }

    private fun download(ctx: Context, version: String, url: String): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "RedLine-v$version.apk")
        var u = url
        var hops = 0
        while (true) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000; c.readTimeout = 60_000; c.instanceFollowRedirects = false
            val code = c.responseCode
            if (code in 300..399 && hops < 6) { u = c.getHeaderField("Location") ?: throw IllegalStateException("redirect"); hops++; c.disconnect(); continue }
            if (code != 200) throw IllegalStateException("download $code")
            c.inputStream.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
            break
        }
        if (out.length() < 1_000_000) { out.delete(); throw IllegalStateException("download incomplete") }
        return out
    }

    private fun install(ctx: Context, apk: File) {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ui.post {
                Toast.makeText(ctx, "Allow RedLine to install updates, then open RedLine again", Toast.LENGTH_LONG).show()
                try {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                }
            }
            return
        }
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("redline", 0, apk.length()).use { o ->
                apk.inputStream().use { it.copyTo(o) }
                s.fsync(o)
            }
            val i = Intent(ctx, InstallResultReceiver::class.java).setAction("com.spywell.iui.INSTALL_RESULT")
            val pending = PendingIntent.getBroadcast(ctx, id, i, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            s.commit(pending.intentSender)
        }
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                try { confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { ctx.startActivity(it) } } catch (e: Exception) {}
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> Toast.makeText(ctx, "Update not installed: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""), Toast.LENGTH_LONG).show()
        }
    }
}
