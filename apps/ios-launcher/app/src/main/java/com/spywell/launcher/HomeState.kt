package com.spywell.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import org.json.JSONArray
import org.json.JSONObject

const val COLS = 4
const val ROWS = 6
const val PER_PAGE = COLS * ROWS
const val DOCK_MAX = 5
const val FOLDER_PREFIX = "folder:"

fun isFolderKey(k: String): Boolean = k.startsWith(FOLDER_PREFIX)

class Folder(initialName: String) {
    var name by mutableStateOf(initialName)
    val items = mutableStateListOf<String>()
}

/** Home screen layout: pages of app keys + dock. Persisted in SharedPreferences. */
class HomeState(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("home", Context.MODE_PRIVATE)

    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var byKey by mutableStateOf<Map<String, AppEntry>>(emptyMap())
        private set

    val pages = mutableStateListOf<SnapshotStateList<String>>()
    val dock = mutableStateListOf<String>()
    val folders = mutableStateMapOf<String, Folder>()

    /** Apps the user removed from the home screen (still in the app list). */
    private val hidden = mutableSetOf<String>()
    private var loaded = false

    fun sync(newApps: List<AppEntry>) {
        if (newApps.isEmpty()) return
        apps = newApps
        byKey = newApps.associateBy { it.key }
        val valid = byKey.keys

        if (!loaded) {
            loaded = true
            if (!restore()) initDefault(newApps)
        }

        folders.values.forEach { f -> f.items.removeAll { it !in valid } }
        folders.keys.toList().forEach { fk ->
            val f = folders[fk]
            if (f == null || f.items.size < 2) dissolveFolder(fk)
        }
        pages.forEach { p -> p.removeAll { if (isFolderKey(it)) it !in folders else it !in valid } }
        dock.removeAll { it !in valid }
        hidden.retainAll(valid)

        val placed = HashSet<String>()
        pages.forEach { placed.addAll(it) }
        placed.addAll(dock)
        folders.values.forEach { placed.addAll(it.items) }
        newApps.filter { it.key !in placed && it.key !in hidden }.forEach { append(it.key) }

        cleanupPages()
        save()
    }

    // ---- mutations -------------------------------------------------------

    fun moveToPage(key: String, page: Int, idx: Int) {
        if (page !in pages.indices) return
        removeKey(key)
        insertWithOverflow(page, idx, key)
    }

    fun moveToDock(key: String, idx: Int): Boolean {
        if (key !in dock && dock.size >= DOCK_MAX) return false
        removeKey(key)
        dock.add(idx.coerceIn(0, dock.size), key)
        return true
    }

    fun removeFromHome(key: String) {
        removeKey(key)
        hidden.add(key)
        cleanupPages()
        save()
    }

    /** Drop [dragged] on app [target] -> new folder at target's slot. */
    fun createFolder(target: String, dragged: String) {
        if (isFolderKey(dragged) || isFolderKey(target) || target == dragged) return
        removeKey(dragged)
        for (i in pages.indices) {
            val idx = pages[i].indexOf(target)
            if (idx >= 0) {
                val id = FOLDER_PREFIX + System.currentTimeMillis()
                val f = Folder("Folder")
                f.items.add(target)
                f.items.add(dragged)
                folders[id] = f
                pages[i][idx] = id
                return
            }
        }
        append(dragged) // target vanished: do not lose the app
    }

    fun addToFolder(folderKey: String, dragged: String) {
        if (isFolderKey(dragged)) return
        val f = folders[folderKey] ?: return
        if (dragged in f.items) return
        removeKey(dragged)
        f.items.add(dragged)
    }

    fun removeFromFolder(folderKey: String, key: String) {
        val f = folders[folderKey] ?: return
        if (f.items.remove(key)) append(key)
        if (f.items.size < 2) dissolveFolder(folderKey)
        save()
    }

    /** Folder disappears; its apps go back to the home screen at the folder's position. */
    fun dissolveFolder(folderKey: String) {
        val f = folders[folderKey]
        val items = f?.items?.toList() ?: emptyList()
        var placedAt = false
        for (i in pages.indices) {
            val idx = pages[i].indexOf(folderKey)
            if (idx >= 0) {
                pages[i].removeAt(idx)
                items.forEachIndexed { n, k -> insertWithOverflow(i, idx + n, k) }
                placedAt = true
                break
            }
        }
        if (!placedAt) items.forEach { append(it) }
        folders.remove(folderKey)
    }

    /** One tap: put these apps (not the dock ones) into a new folder at the top of the first page. */
    fun createFolderWith(name: String, keys: List<String>) {
        val list = keys.filter { it in byKey && !isFolderKey(it) && it !in dock }.distinct()
        if (list.size < 2) return
        list.forEach { removeKey(it) }
        hidden.removeAll(list.toSet())
        val id = FOLDER_PREFIX + System.currentTimeMillis()
        val f = Folder(name)
        f.items.addAll(list)
        folders[id] = f
        if (pages.isEmpty()) pages.add(mutableStateListOf())
        insertWithOverflow(0, 0, id)
        for (fk in folders.keys.toList()) {
            if ((folders[fk]?.items?.size ?: 0) < 2) dissolveFolder(fk)
        }
        cleanupPages()
        save()
    }

    fun resetLayout() {
        pages.clear()
        dock.clear()
        hidden.clear()
        folders.clear()
        initDefault(apps)
        save()
    }

    fun cleanupPages() {
        pages.removeAll { it.isEmpty() }
        if (pages.isEmpty()) pages.add(mutableStateListOf())
    }

    fun isOnHome(key: String): Boolean = key in dock || pages.any { key in it } || folders.values.any { key in it.items }

    fun save() {
        val o = JSONObject()
        val pa = JSONArray()
        pages.forEach { p -> pa.put(JSONArray(p.toList())) }
        o.put("pages", pa)
        o.put("dock", JSONArray(dock.toList()))
        o.put("hidden", JSONArray(hidden.toList()))
        val fo = JSONObject()
        for ((id, f) in folders) {
            fo.put(id, JSONObject().put("name", f.name).put("items", JSONArray(f.items.toList())))
        }
        o.put("folders", fo)
        prefs.edit().putString("layout", o.toString()).apply()
    }

    // ---- internals -------------------------------------------------------

    private fun removeKey(key: String) {
        dock.remove(key)
        pages.forEach { it.remove(key) }
        folders.values.forEach { it.items.remove(key) }
    }

    private fun append(key: String) {
        if (pages.isEmpty()) pages.add(mutableStateListOf())
        insertWithOverflow(pages.size - 1, pages.last().size, key)
    }

    private fun insertWithOverflow(page: Int, idx: Int, key: String) {
        var p = page
        var i = idx
        var k = key
        while (true) {
            while (p >= pages.size) pages.add(mutableStateListOf())
            val list = pages[p]
            list.add(i.coerceIn(0, list.size), k)
            if (list.size <= PER_PAGE) break
            k = list.removeAt(list.size - 1)
            p += 1
            i = 0
        }
    }

    private fun restore(): Boolean {
        val s = prefs.getString("layout", null) ?: return false
        return try {
            val o = JSONObject(s)
            val pa = o.getJSONArray("pages")
            for (i in 0 until pa.length()) {
                val a = pa.getJSONArray(i)
                val l = mutableStateListOf<String>()
                for (j in 0 until a.length()) l.add(a.getString(j))
                pages.add(l)
            }
            val da = o.getJSONArray("dock")
            for (i in 0 until da.length()) dock.add(da.getString(i))
            val ha = o.optJSONArray("hidden")
            if (ha != null) for (i in 0 until ha.length()) hidden.add(ha.getString(i))
            val fo = o.optJSONObject("folders")
            if (fo != null) {
                val ids = fo.keys()
                while (ids.hasNext()) {
                    val id = ids.next()
                    val j = fo.getJSONObject(id)
                    val f = Folder(j.optString("name", "Folder"))
                    val ia = j.getJSONArray("items")
                    for (n in 0 until ia.length()) f.items.add(ia.getString(n))
                    folders[id] = f
                }
            }
            true
        } catch (e: Exception) {
            pages.clear()
            dock.clear()
            hidden.clear()
            folders.clear()
            false
        }
    }

    private fun initDefault(list: List<AppEntry>) {
        val dockKeys = defaultDock(list)
        dock.addAll(dockKeys)
        list.filter { it.key !in dockKeys }.chunked(PER_PAGE).forEach { chunk ->
            val l = mutableStateListOf<String>()
            chunk.forEach { l.add(it.key) }
            pages.add(l)
        }
        if (pages.isEmpty()) pages.add(mutableStateListOf())
    }

    /** Phone, Messages, Browser, Camera: whatever the system resolves for each. */
    private fun defaultDock(list: List<AppEntry>): List<String> {
        val pm = ctx.packageManager
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE),
        )
        val out = mutableListOf<String>()
        for (intent in intents) {
            val ri = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) ?: continue
            val pkg = ri.activityInfo?.packageName ?: continue
            val app = list.firstOrNull { it.pkg == pkg } ?: continue
            if (app.key !in out) out.add(app.key)
        }
        return out
    }
}
