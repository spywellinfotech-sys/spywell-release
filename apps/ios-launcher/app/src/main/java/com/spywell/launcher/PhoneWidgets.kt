package com.spywell.launcher

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent

/**
 * Hosts the phone's own Android widgets (clock, weather, calendar ...).
 * Binding needs the user's one-tap consent (system dialog); configuration screens of
 * widgets are shown by the widget itself. Widgets keep their own look.
 */
object PhoneWidgets {
    const val REQ_BIND = 2001
    const val REQ_CONFIG = 2002
    private const val HOST_ID = 4242

    lateinit var host: AppWidgetHost
        private set
    lateinit var mgr: AppWidgetManager
        private set

    private var activity: Activity? = null
    private var pendingId = -1
    private var pendingInfo: AppWidgetProviderInfo? = null
    private var pendingDone: ((Int, AppWidgetProviderInfo) -> Unit)? = null

    fun init(a: Activity) {
        activity = a
        if (!::host.isInitialized) {
            host = AppWidgetHost(a.applicationContext, HOST_ID)
            mgr = AppWidgetManager.getInstance(a.applicationContext)
        }
    }

    fun release(a: Activity) {
        if (activity === a) activity = null
    }

    fun start() {
        try {
            host.startListening()
        } catch (e: Exception) {
        }
    }

    fun stop() {
        try {
            host.stopListening()
        } catch (e: Exception) {
        }
    }

    fun providers(): List<AppWidgetProviderInfo> = try {
        mgr.installedProviders
    } catch (e: Exception) {
        emptyList()
    }

    fun delete(wid: Int) {
        try {
            host.deleteAppWidgetId(wid)
        } catch (e: Exception) {
        }
    }

    /** Grid size (in tile cells) that fits the widget's minimum size. */
    fun tileSizeFor(ctx: Context, info: AppWidgetProviderInfo): TileSize {
        val d = ctx.resources.displayMetrics.density
        val wdp = info.minWidth / d
        val hdp = info.minHeight / d
        val cols = ((wdp + 30) / 70).toInt().coerceIn(1, 4)
        val rows = ((hdp + 30) / 70).toInt().coerceIn(1, 3)
        return when {
            cols <= 1 && rows <= 1 -> TileSize.S
            cols <= 1 -> if (rows >= 3) TileSize.T else TileSize.L
            cols == 2 -> when (rows) { 1 -> TileSize.M; 2 -> TileSize.L; else -> TileSize.T }
            else -> when (rows) { 1 -> TileSize.W; 2 -> TileSize.WL; else -> TileSize.X }
        }
    }

    fun begin(info: AppWidgetProviderInfo, done: (Int, AppWidgetProviderInfo) -> Unit) {
        val a = activity ?: return
        val id = try {
            host.allocateAppWidgetId()
        } catch (e: Exception) {
            return
        }
        pendingId = id
        pendingInfo = info
        pendingDone = done
        val allowed = try {
            mgr.bindAppWidgetIdIfAllowed(id, info.provider)
        } catch (e: Exception) {
            false
        }
        if (allowed) {
            afterBind(a)
        } else {
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            try {
                a.startActivityForResult(i, REQ_BIND)
            } catch (e: Exception) {
                cancel()
            }
        }
    }

    private fun afterBind(a: Activity) {
        val info = pendingInfo ?: return cancel()
        if (info.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(a, pendingId, 0, REQ_CONFIG, null)
            } catch (e: Exception) {
                finish()
            }
        } else {
            finish()
        }
    }

    private fun finish() {
        val id = pendingId
        val info = pendingInfo
        val cb = pendingDone
        pendingId = -1
        pendingInfo = null
        pendingDone = null
        if (info != null && cb != null && id >= 0) cb(id, info)
    }

    private fun cancel() {
        if (pendingId >= 0) delete(pendingId)
        pendingId = -1
        pendingInfo = null
        pendingDone = null
    }

    /** Returns true when the result belonged to a widget flow. */
    fun onResult(a: Activity, requestCode: Int, resultCode: Int): Boolean {
        when (requestCode) {
            REQ_BIND -> {
                if (resultCode == Activity.RESULT_OK) afterBind(a) else cancel()
                return true
            }
            REQ_CONFIG -> {
                if (resultCode == Activity.RESULT_OK) finish() else cancel()
                return true
            }
        }
        return false
    }
}
