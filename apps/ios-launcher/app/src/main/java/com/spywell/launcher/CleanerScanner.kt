package com.spywell.launcher

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.coroutines.CoroutineContext

/** Display order of the result sections. */
enum class Category(val title: String, val note: String, val defaultSelected: Boolean) {
    TRASHED("Trash & recycle bin", "Files already deleted that still take space", true),
    JUNK("Junk files", "Temp, log, cache and thumbnail leftovers", true),
    EMPTY("Empty folders", "Folders with nothing inside", true),
    DUPLICATES("Duplicate files", "Identical copies. The oldest copy of each is kept", true),
    APKS("Old APK installers", "Install files you may no longer need", false),
    LARGE("Large files", "Biggest files over 100 MB. Check before deleting", false),
}

class Found(
    val path: String,
    val size: Long,
    val modified: Long,
    val isDir: Boolean,
    val category: Category,
    val group: Int = 0,
    /** Duplicates only: the copy that is kept by default. */
    val isOriginal: Boolean = false,
) {
    val name: String get() = path.substringAfterLast('/')
    val parent: String get() = path.substringBeforeLast('/')
}

class ScanResult(val items: List<Found>, val filesSeen: Int)

class CleanResult(
    val freed: Long,
    val deleted: Int,
    val failed: Int,
    val deletedFiles: List<String>,
)

object Scanner {
    private val JUNK_EXT = setOf("tmp", "temp", "log", "chk", "dmp", "cache", "crdownload")
    private val JUNK_DIRS = setOf(".thumbnails", ".cache", ".tmp", ".temp")
    private val TRASH_DIRS = setOf(".trash", ".recycle", "recyclebin", "\$recycle.bin", "lost.dir")
    private const val MIN_DUPLICATE_SIZE = 100L * 1024
    private const val LARGE_SIZE = 100L * 1024 * 1024
    private const val MAX_LARGE = 100

    private class Cand(val path: String, val size: Long, val modified: Long)

    private class Walk(
        val ctx: CoroutineContext,
        val onProgress: (Int, String) -> Unit,
    ) {
        val found = ArrayList<Found>()
        val cands = ArrayList<Cand>()
        var seen = 0

        /** Returns true when [dir] holds nothing, or only empty folders. */
        fun walk(dir: File, depth: Int, inTrash: Boolean, inJunk: Boolean): Boolean {
            ctx.ensureActive()
            val kids = dir.listFiles() ?: return false
            var empty = true
            for (k in kids) {
                val isLink = try {
                    Files.isSymbolicLink(k.toPath())
                } catch (e: Exception) {
                    true
                }
                if (isLink) {
                    empty = false
                    continue
                }
                if (k.isDirectory) {
                    // Android/data and Android/obb are off limits anyway.
                    if (depth == 0 && k.name == "Android") {
                        empty = false
                        continue
                    }
                    val lname = k.name.lowercase()
                    val childEmpty = walk(
                        k,
                        depth + 1,
                        inTrash || lname in TRASH_DIRS || lname.startsWith(".trash"),
                        inJunk || lname in JUNK_DIRS,
                    )
                    if (childEmpty) {
                        // Top level folders (DCIM, Download...) are never offered.
                        if (depth + 1 >= 2) {
                            found += Found(k.path, 0L, k.lastModified(), true, Category.EMPTY)
                        }
                    } else {
                        empty = false
                    }
                } else {
                    empty = false
                    handleFile(k, inTrash, inJunk)
                }
            }
            return empty
        }

        private fun handleFile(f: File, inTrash: Boolean, inJunk: Boolean) {
            seen++
            if (seen % 250 == 0) onProgress(seen, f.parent ?: "")
            val lname = f.name.lowercase()
            if (lname == ".nomedia") return
            val size = f.length()
            val mod = f.lastModified()
            val ext = lname.substringAfterLast('.', "")
            when {
                inTrash || lname.startsWith(".trashed-") ->
                    found += Found(f.path, size, mod, false, Category.TRASHED)
                inJunk || ext in JUNK_EXT || lname.startsWith(".thumbdata") ->
                    found += Found(f.path, size, mod, false, Category.JUNK)
                ext == "apk" ->
                    found += Found(f.path, size, mod, false, Category.APKS)
                size >= MIN_DUPLICATE_SIZE ->
                    cands += Cand(f.path, size, mod)
            }
        }
    }

    suspend fun scan(root: File, onProgress: (Int, String) -> Unit): ScanResult {
        val ctx = currentCoroutineContext()
        val w = Walk(ctx, onProgress)
        onProgress(0, "Looking through your storage")
        w.walk(root, 0, inTrash = false, inJunk = false)

        // Duplicates: same size, then same first 64 KB, then identical full content.
        val used = HashSet<String>()
        var group = 0
        val sameSize = w.cands.groupBy { it.size }
            .filter { it.value.size > 1 }
            .toList()
            .sortedByDescending { it.first }
        var done = 0
        for ((size, list) in sameSize) {
            ctx.ensureActive()
            done++
            onProgress(w.seen, "Comparing files ($done of ${sameSize.size})")
            val byHead = list.groupBy { headHash(it.path) }
            for ((headKey, sub) in byHead) {
                if (headKey == null || sub.size < 2) continue
                val byFull = sub.groupBy { fullHash(ctx, it.path) }
                for ((fullKey, same) in byFull) {
                    if (fullKey == null || same.size < 2) continue
                    group++
                    val ordered = same.sortedBy { it.modified }
                    ordered.forEachIndexed { i, c ->
                        used += c.path
                        w.found += Found(
                            c.path, size, c.modified, false, Category.DUPLICATES,
                            group = group, isOriginal = i == 0,
                        )
                    }
                }
            }
        }

        w.cands
            .filter { it.size >= LARGE_SIZE && it.path !in used }
            .sortedByDescending { it.size }
            .take(MAX_LARGE)
            .forEach { w.found += Found(it.path, it.size, it.modified, false, Category.LARGE) }

        val out = ArrayList<Found>()
        for (cat in Category.values()) {
            val l = w.found.filter { it.category == cat }
            out += when (cat) {
                Category.DUPLICATES -> l
                Category.EMPTY -> l.sortedBy { it.path }
                else -> l.sortedByDescending { it.size }
            }
        }
        return ScanResult(out, w.seen)
    }

    private fun headHash(path: String): String? = try {
        FileInputStream(path).use { input ->
            val buf = ByteArray(64 * 1024)
            val n = input.read(buf)
            val md = MessageDigest.getInstance("SHA-1")
            if (n > 0) md.update(buf, 0, n)
            md.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: Exception) {
        null
    }

    private fun fullHash(ctx: CoroutineContext, path: String): String? = try {
        FileInputStream(path).use { input ->
            val md = MessageDigest.getInstance("SHA-1")
            val buf = ByteArray(256 * 1024)
            while (true) {
                ctx.ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: java.io.IOException) {
        null
    }

    /** Deletes the chosen items. Files first, then folders deepest-first. Never leaves [root]. */
    fun delete(root: File, items: List<Found>): CleanResult {
        val rootPath = root.canonicalPath
        var freed = 0L
        var deleted = 0
        var failed = 0
        val gone = ArrayList<String>()
        val ordered = items.filter { !it.isDir } + items.filter { it.isDir }.sortedByDescending { it.path.length }
        for (item in ordered) {
            val f = File(item.path)
            val ok = try {
                f.canonicalPath.startsWith("$rootPath/") && f.delete()
            } catch (e: Exception) {
                false
            }
            if (ok) {
                deleted++
                freed += item.size
                if (!item.isDir) gone += item.path
            } else {
                failed++
            }
        }
        return CleanResult(freed, deleted, failed, gone)
    }
}
