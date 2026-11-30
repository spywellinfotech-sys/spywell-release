package com.spywell.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.Xml
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat
import org.xmlpull.v1.XmlPullParser
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppEntry(
    val key: String,
    val label: String,
    val pkg: String,
    val cls: String,
    val icon: ImageBitmap,
    val category: String = "Utilities",
)

object AppRepo {
    private const val ICON_PX = 192

    /** The apps' own colourful icons (used by the bottom dock), keyed by package. */
    suspend fun originalIcons(ctx: Context, pkgs: List<String>): Map<String, ImageBitmap> = withContext(Dispatchers.Default) {
        val pm = ctx.packageManager
        pkgs.mapNotNull { p ->
            try {
                p to pm.getApplicationIcon(p).toIconBitmap(ICON_PX).asImageBitmap()
            } catch (e: Throwable) {
                null
            }
        }.toMap()
    }

    /** All launchable apps (except this launcher), sorted by name, with iOS-style square icons. */
    suspend fun load(ctx: Context, iconPack: String = "", iconStyle: Int = 0): List<AppEntry> = withContext(Dispatchers.Default) {
        val pm = ctx.packageManager
        val pack = if (iconPack.isNotEmpty()) IconPacks.open(ctx, iconPack) else null
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val found = pm.queryIntentActivities(intent, 0)
        found.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            if (ai.packageName == ctx.packageName) return@mapNotNull null
            val label = ri.loadLabel(pm).toString()
            val key = "${ai.packageName}/${ai.name}"
            val bitmap = try {
                val packed = pack?.iconFor(key, ai.packageName)
                if (packed != null) packed.toIconBitmap(ICON_PX, full = true)
                else if (iconStyle in 1..3) ri.loadIcon(pm).toThemedBitmap(ICON_PX, iconStyle)
                else ri.loadIcon(pm).toIconBitmap(ICON_PX)
            } catch (e: Throwable) {
                Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
            }
            AppEntry(
                key = key,
                label = label,
                pkg = ai.packageName,
                cls = ai.name,
                icon = bitmap.asImageBitmap(),
                category = categoryOf(ai.packageName, ai.applicationInfo?.category ?: -1),
            )
        }.distinctBy { it.key }.sortedBy { it.label.lowercase() }
    }
}

private fun categoryOf(pkg: String, cat: Int): String {
    when (cat) {
        ApplicationInfo.CATEGORY_SOCIAL -> return "Social"
        ApplicationInfo.CATEGORY_GAME -> return "Games"
        ApplicationInfo.CATEGORY_AUDIO,
        ApplicationInfo.CATEGORY_VIDEO,
        ApplicationInfo.CATEGORY_IMAGE,
        ApplicationInfo.CATEGORY_NEWS -> return "Entertainment"
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> return "Productivity"
    }
    val p = pkg.lowercase()
    fun has(vararg w: String) = w.any { p.contains(it) }
    return when {
        has("whatsapp", "telegram", "facebook", "instagram", "snapchat", "twitter", "messenger",
            "mms", "messag", "dialer", "contacts", "incallui", "sharechat", "linkedin", "signal") -> "Social"
        has("game", "pubg", "freefire", "ludo", "supercell", "roblox") -> "Games"
        has("youtube", "music", "video", "photo", "gallery", "camera", "spotify", "netflix",
            "hotstar", "movie") -> "Entertainment"
        has("docs", "sheets", "drive", "android.gm", "mail", "office", "calendar", "notes",
            "keep", "pdf", "slides", "excel", "teams", "zoom") -> "Productivity"
        else -> "Utilities"
    }
}

/**
 * Adaptive icons: draw background + foreground layers without the system mask, so the
 * caller can clip them into a rounded square (iOS look). Plain icons get a light plate.
 */
private fun Drawable.toIconBitmap(px: Int, full: Boolean = false): Bitmap {
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    if (this is AdaptiveIconDrawable) {
        // Layers are 108dp, visible area is the centre 72dp -> pad by 25% on each side.
        val pad = (px * 0.25f).toInt()
        c.drawColor(0xFFFFFFFF.toInt())
        val bg = background
        val fg = foreground
        if (bg != null) {
            bg.setBounds(-pad, -pad, px + pad, px + pad)
            bg.draw(c)
        }
        if (fg != null) {
            fg.setBounds(-pad, -pad, px + pad, px + pad)
            fg.draw(c)
        }
    } else if (full) {
        // Icon pack art already carries its own shape / background.
        setBounds(0, 0, px, px)
        draw(c)
    } else {
        c.drawColor(0xFFF2F2F7.toInt())
        val inset = (px * 0.12f).toInt()
        setBounds(inset, inset, px - inset, px - inset)
        draw(c)
    }
    return bmp
}

fun launchApp(ctx: Context, app: AppEntry) {
    try {
        val i = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.pkg, app.cls))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        ctx.startActivity(i)
        Usage.record(app.key)
    } catch (e: Exception) {
        Toast.makeText(ctx, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
    }
}


/** An ADW/Nova style icon pack: appfilter.xml maps components to drawables. */
class IconPack(
    private val res: Resources,
    private val pkg: String,
    private val byComp: Map<String, String>,
    private val byPkg: Map<String, String>,
) {
    fun iconFor(key: String, appPkg: String): Drawable? {
        val name = byComp[key] ?: byPkg[appPkg] ?: return null
        val id = res.getIdentifier(name, "drawable", pkg)
        if (id == 0) return null
        return try {
            ResourcesCompat.getDrawable(res, id, null)
        } catch (e: Exception) {
            null
        }
    }
}

object IconPacks {
    private val ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.gau.go.launcherex.theme",
        "org.adw.launcher.icons.ACTION_PICK_ICON",
    )

    /** (package, label) of every installed icon pack. */
    fun list(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val out = LinkedHashMap<String, String>()
        for (a in ACTIONS) {
            try {
                pm.queryIntentActivities(Intent(a), 0).forEach { ri ->
                    val p = ri.activityInfo?.packageName
                    if (p != null && p != ctx.packageName && !out.containsKey(p)) {
                        out[p] = ri.loadLabel(pm).toString()
                    }
                }
            } catch (e: Exception) {
            }
        }
        return out.toList().sortedBy { it.second.lowercase() }
    }

    fun open(ctx: Context, pkg: String): IconPack? {
        return try {
            val res = ctx.packageManager.getResourcesForApplication(pkg)
            val xmlId = res.getIdentifier("appfilter", "xml", pkg)
            val parser: XmlPullParser = if (xmlId != 0) {
                res.getXml(xmlId)
            } else {
                val p = Xml.newPullParser()
                p.setInput(res.assets.open("appfilter.xml"), null)
                p
            }
            val byComp = HashMap<String, String>()
            val byPkg = HashMap<String, String>()
            val rx = Regex("ComponentInfo\\{([^/}]+)/([^}]+)\\}")
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                    val comp = parser.getAttributeValue(null, "component")
                    val dr = parser.getAttributeValue(null, "drawable")
                    if (comp != null && dr != null) {
                        val m = rx.find(comp)
                        if (m != null) {
                            val p = m.groupValues[1]
                            var c = m.groupValues[2]
                            if (c.startsWith(".")) c = p + c
                            byComp["$p/$c"] = dr
                            if (!byPkg.containsKey(p)) byPkg[p] = dr
                        }
                    }
                }
                ev = parser.next()
            }
            IconPack(res, pkg, byComp, byPkg)
        } catch (e: Throwable) {
            null
        }
    }
}


// ---------------------------------------------------------------------------------------
// Custom icon styles: every app gets the same look.
//   1 = red glyph on a white tile, 2 = white glyph on a red tile, 3 = black glyph on a white tile
// The glyph is the app's own logo shape (adaptive icon foreground / monochrome layer). Icons that
// have no clean logo shape (opaque legacy icons) are recolored as a red / black / white duotone.
// ---------------------------------------------------------------------------------------

private val RED_ARGB = 0xFFD32F2F.toInt()
private val INK_ARGB = 0xFF111111.toInt()
private val WHITE_ARGB = 0xFFFFFFFF.toInt()

private fun ch(c: Int, shift: Int): Int = (c shr shift) and 0xFF

private fun lerpColor(a: Int, b: Int, t: Float): Int {
    val f = t.coerceIn(0f, 1f)
    fun mix(shift: Int): Int = (ch(a, shift) + (ch(b, shift) - ch(a, shift)) * f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

private fun duoColor(l: Float, style: Int): Int {
    val pair = when (style) {
        2 -> Pair(0xFF7F0000.toInt(), 0xFFE53935.toInt())
        3 -> Pair(INK_ARGB, 0xFF8A8A8A.toInt())
        else -> Pair(INK_ARGB, RED_ARGB)
    }
    return if (l < 0.5f) lerpColor(pair.first, pair.second, l / 0.5f)
    else lerpColor(pair.second, WHITE_ARGB, (l - 0.5f) / 0.5f)
}

private fun Drawable.glyphMask(px: Int): IntArray? {
    val ad = this as? AdaptiveIconDrawable
    val src: Drawable? = if (ad != null) {
        (if (Build.VERSION.SDK_INT >= 33) ad.monochrome else null) ?: ad.foreground
    } else {
        this
    }
    if (src == null) return null
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    if (ad != null) {
        val pad = (px * 0.25f).toInt()
        src.setBounds(-pad, -pad, px + pad, px + pad)
    } else {
        val inset = (px * 0.12f).toInt()
        src.setBounds(inset, inset, px - inset, px - inset)
    }
    src.draw(c)
    val pixels = IntArray(px * px)
    bmp.getPixels(pixels, 0, px, 0, 0, px, px)
    return pixels
}

private fun glyphOnTile(mask: IntArray, px: Int, style: Int): Bitmap {
    val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    if (style == 2) {
        val p = Paint()
        p.shader = LinearGradient(
            0f, 0f, 0f, px.toFloat(),
            0xFFEF4A43.toInt(), 0xFFB71C1C.toInt(), Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, px.toFloat(), px.toFloat(), p)
    } else {
        c.drawColor(WHITE_ARGB)
    }
    val rgb = when (style) {
        2 -> 0xFFFFFF
        3 -> 0x111111
        else -> 0xD32F2F
    }
    val g = IntArray(px * px)
    for (i in g.indices) {
        g[i] = ((mask[i] ushr 24) shl 24) or rgb
    }
    c.drawBitmap(Bitmap.createBitmap(g, px, px, Bitmap.Config.ARGB_8888), 0f, 0f, null)
    return out
}

private fun Drawable.duotoneBitmap(px: Int, style: Int): Bitmap {
    val bmp = toIconBitmap(px)
    val pixels = IntArray(px * px)
    bmp.getPixels(pixels, 0, px, 0, 0, px, px)
    for (i in pixels.indices) {
        val p = pixels[i]
        val l = (0.299f * ch(p, 16) + 0.587f * ch(p, 8) + 0.114f * ch(p, 0)) / 255f
        pixels[i] = duoColor(l, style)
    }
    bmp.setPixels(pixels, 0, px, 0, 0, px, px)
    return bmp
}

fun Drawable.toThemedBitmap(px: Int, style: Int): Bitmap {
    val adaptive = this is AdaptiveIconDrawable
    val mask = glyphMask(px)
    val coverage = if (mask == null) 1f else mask.count { (it ushr 24) > 128 }.toFloat() / mask.size
    val limit = if (adaptive) 0.6f else 0.3f
    if (mask == null || coverage > limit || coverage < 0.02f) return duotoneBitmap(px, style)
    return glyphOnTile(mask, px, style)
}
