package com.spywell.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import org.json.JSONArray
import org.json.JSONObject

/** Tile sizes in grid cells (4 columns wide). */
enum class TileSize(val cols: Int, val rows: Int) {
    S(1, 1), M(2, 1), L(2, 2), T(2, 3), W(4, 1), WL(4, 2), X(4, 3)
}

class TileItem(val id: String, val type: String, size: TileSize, val wid: Int = -1) {
    var size by mutableStateOf(size)
}

class TileDef(val type: String, val title: String, val sizes: List<TileSize>)

object TileCatalog {
    val widgetSizes = listOf(TileSize.S, TileSize.M, TileSize.L, TileSize.T, TileSize.W, TileSize.WL, TileSize.X)

    val defs = listOf(
        TileDef("redline", "RedLine (logo, Edit, Settings)", listOf(TileSize.WL, TileSize.W, TileSize.M)),
        TileDef("clock", "Clock", listOf(TileSize.L, TileSize.M, TileSize.W)),
        TileDef("battery", "Battery", listOf(TileSize.M, TileSize.S, TileSize.W)),
        TileDef("storage", "Storage", listOf(TileSize.M, TileSize.W)),
        TileDef("search", "Search", listOf(TileSize.W, TileSize.M)),
        TileDef("torch", "Torch", listOf(TileSize.S, TileSize.M)),
        TileDef("sound", "Sound", listOf(TileSize.S, TileSize.M)),
        TileDef("wifi", "Wi-Fi", listOf(TileSize.S, TileSize.M)),
        TileDef("bluetooth", "Bluetooth", listOf(TileSize.S, TileSize.M)),
        TileDef("frequent", "Frequent apps", listOf(TileSize.L, TileSize.W)),
        TileDef("camera", "Camera", listOf(TileSize.M, TileSize.S)),
        TileDef("calc", "Calculator", listOf(TileSize.M, TileSize.S)),
        TileDef("phone", "Phone", listOf(TileSize.M, TileSize.S)),
        TileDef("cleaner", "Cleaner", listOf(TileSize.M, TileSize.S)),
        TileDef("livecard", "LiveCard", listOf(TileSize.M, TileSize.S)),
        TileDef("control", "Control Centre", listOf(TileSize.M, TileSize.S)),
        TileDef("groups", "Groups", listOf(TileSize.M, TileSize.W)),
        TileDef("allapps", "All apps", listOf(TileSize.M, TileSize.W)),
    )

    fun def(type: String): TileDef? =
        defs.firstOrNull { it.type == type }
            ?: if (type.startsWith("app:")) TileDef(type, "App", listOf(TileSize.S, TileSize.M)) else null
}

data class Placement(val item: TileItem, val col: Int, val row: Int)

/** First-fit packing of tiles into a 4-column grid, in list order. */
fun packTiles(items: List<TileItem>): List<Placement> {
    val occ = ArrayList<BooleanArray>()
    fun free(r: Int, c: Int, w: Int, h: Int): Boolean {
        for (rr in r until r + h) {
            if (rr >= occ.size) continue
            for (cc in c until c + w) if (occ[rr][cc]) return false
        }
        return true
    }
    val out = ArrayList<Placement>()
    for (item in items) {
        val w = item.size.cols
        val h = item.size.rows
        var r = 0
        var placed = false
        while (!placed) {
            for (c in 0..(4 - w)) {
                if (free(r, c, w, h)) {
                    while (occ.size < r + h) occ.add(BooleanArray(4))
                    for (rr in r until r + h) for (cc in c until c + w) occ[rr][cc] = true
                    out.add(Placement(item, c, r))
                    placed = true
                    break
                }
            }
            if (!placed) r++
        }
    }
    return out
}

/** Widgets page (left of the home pages) + home pages of tiles, persisted in SharedPreferences. */
class TileLayout(ctx: Context) {
    private val appCtx = ctx.applicationContext
    private val prefs = ctx.getSharedPreferences("tiles", Context.MODE_PRIVATE)
    val widgetPage = mutableStateListOf<TileItem>()
    val pages = mutableStateListOf<SnapshotStateList<TileItem>>()

    init {
        if (!restore()) defaults()
    }

    private fun mk(type: String, size: TileSize? = null): TileItem =
        TileItem("t" + System.nanoTime() + type, type, size ?: (TileCatalog.def(type)?.sizes?.first() ?: TileSize.M))

    /** page -1 = the Widgets page, 0.. = home pages. */
    fun list(page: Int): SnapshotStateList<TileItem>? =
        if (page < 0) widgetPage else pages.getOrNull(page)

    fun add(page: Int, type: String) {
        val l = list(page) ?: return
        l.add(mk(type))
        save()
    }

    fun addApp(page: Int, appKey: String) {
        val l = list(page) ?: return
        l.add(mk("app:$appKey", TileSize.S))
        save()
    }

    fun addWidget(page: Int, wid: Int, size: TileSize) {
        val l = list(page) ?: return
        l.add(TileItem("w" + wid + "_" + System.nanoTime(), "widget", size, wid))
        save()
    }

    /** A new, completely blank page after the last one. */
    fun addBlankPage() {
        pages.add(mutableStateListOf())
        save()
    }

    private fun defaults() {
        pages.clear()
        widgetPage.clear()
        listOf("clock", "battery", "storage", "frequent").forEach { widgetPage.add(mk(it)) }
        val p = mutableStateListOf<TileItem>()
        listOf(
            "redline", "search", "torch", "sound", "wifi", "bluetooth",
            "camera", "calc", "control", "groups", "allapps",
        ).forEach { p.add(mk(it)) }
        pages.add(p)
        prefs.edit().putBoolean("redline_tile", true).apply()
    }

    /** Blank pages are kept on purpose; only guarantee there is at least one page. */
    fun cleanup() {
        if (pages.isEmpty()) pages.add(mutableStateListOf())
    }

    fun reset() {
        defaults()
        save()
    }

    private fun toJson(l: List<TileItem>): JSONArray {
        val a = JSONArray()
        for (t in l) {
            a.put(JSONObject().put("id", t.id).put("type", t.type).put("size", t.size.name).put("wid", t.wid))
        }
        return a
    }

    private fun fromJson(a: JSONArray): SnapshotStateList<TileItem> {
        val l = mutableStateListOf<TileItem>()
        for (j in 0 until a.length()) {
            val o = a.getJSONObject(j)
            val type = o.getString("type")
            if (TileCatalog.def(type) == null && type != "widget") continue
            if (type == "widget") {
                val ok = try {
                    android.appwidget.AppWidgetManager.getInstance(appCtx).getAppWidgetInfo(o.optInt("wid", -1)) != null
                } catch (e: Exception) {
                    false
                }
                if (!ok) continue
            }
            val size = try { TileSize.valueOf(o.getString("size")) } catch (e: Exception) { TileSize.M }
            l.add(TileItem(o.getString("id"), type, size, o.optInt("wid", -1)))
        }
        return l
    }

    fun save() {
        val pa = JSONArray()
        for (p in pages) pa.put(toJson(p))
        val o = JSONObject().put("pages", pa).put("wpage", toJson(widgetPage))
        prefs.edit().putString("layout", o.toString()).apply()
    }

    private fun restore(): Boolean {
        val s = prefs.getString("layout", null) ?: return false
        return try {
            val o = JSONObject(s)
            val pa = o.getJSONArray("pages")
            val tmp = ArrayList<SnapshotStateList<TileItem>>()
            for (i in 0 until pa.length()) tmp.add(fromJson(pa.getJSONArray(i)))
            pages.clear()
            pages.addAll(tmp)
            widgetPage.clear()
            val wp = o.optJSONArray("wpage")
            if (wp != null) {
                widgetPage.addAll(fromJson(wp))
            } else {
                // Layout saved before the Widgets page existed: start it with the info tiles
                listOf("clock", "battery", "storage", "frequent").forEach { widgetPage.add(mk(it)) }
            }
            cleanup()
            // One-time: add the RedLine (logo, Edit, Settings) tile for layouts saved before it existed
            if (!prefs.getBoolean("redline_tile", false)) {
                pages[0].add(0, mk("redline"))
                prefs.edit().putBoolean("redline_tile", true).apply()
            }
            save()
            true
        } catch (e: Exception) {
            false
        }
    }
}
