@file:OptIn(ExperimentalFoundationApi::class)

package com.spywell.launcher

import androidx.compose.ui.graphics.asImageBitmap
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val GAP = 8.dp

private fun startSafe(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        android.widget.Toast.makeText(ctx, "Not available on this phone", android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** Live values shared by all tiles. */
private class TileEnv(
    val now: Long,
    val torchId: String?,
    val torchOn: Boolean,
    val ringMode: Int,
    val pct: Int,
    val charging: Boolean,
    val freeGb: Double,
    val usedFrac: Float,
    val appsForTile: List<AppEntry>,
    val allApps: List<AppEntry>,
    val toggleTorch: () -> Unit,
    val toggleRing: () -> Unit,
)

private class TileActions(
    val onSearch: () -> Unit,
    val onAll: () -> Unit,
    val onGroups: () -> Unit,
    val onControl: () -> Unit,
    val onEdit: () -> Unit,
    val onSettings: () -> Unit,
)

@Composable
private fun TileBox(
    modifier: Modifier,
    filled: Boolean,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    onLong: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (filled) Th.chipOn else Th.card)
            .border(2.dp, if (filled) Th.chipOn else Th.cardBorder, shape)
            .then(
                if (enabled) Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLong)
                else Modifier
            )
            .padding(10.dp),
        content = content,
    )
}

@Composable
private fun TileTitle(text: String, filled: Boolean = false) {
    Text(
        text.uppercase(),
        color = if (filled) Th.chipOnText else Th.header,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

@Composable
private fun InfoTile(
    modifier: Modifier,
    title: String,
    hint: String,
    on: Boolean,
    enabled: Boolean,
    onLong: () -> Unit,
    onClick: () -> Unit,
) {
    TileBox(modifier, on, enabled, onClick, onLong) {
        TileTitle(title, on)
        Spacer(Modifier.weight(1f))
        Text(
            hint,
            color = if (on) Th.chipOnText else Th.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun TileContent(
    item: TileItem,
    env: TileEnv,
    acts: TileActions,
    enabled: Boolean,
    modifier: Modifier,
    onLong: () -> Unit,
) {
    val ctx = LocalContext.current
    val big = item.size.rows >= 2
    val wide = item.size.cols >= 4
    if (item.type.startsWith("app:")) {
        val k = item.type.removePrefix("app:")
        val app = env.allApps.firstOrNull { it.key == k }
        if (app == null) {
            TileBox(modifier, false, enabled, null, onLong) { TileTitle("App removed") }
        } else if (item.size == TileSize.S) {
            Box(
                modifier
                    .clip(LocalIconShape.current)
                    .then(if (enabled) Modifier.combinedClickable(onClick = { launchApp(ctx, app) }, onLongClick = onLong) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.fillMaxSize().padding(6.dp).clip(LocalIconShape.current))
            }
        } else {
            TileBox(modifier, false, enabled, { launchApp(ctx, app) }, onLong) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(44.dp).clip(LocalIconShape.current))
                    Spacer(Modifier.width(10.dp))
                    Text(app.label, color = Th.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                }
            }
        }
        return
    }
    when (item.type) {
        "clock" -> {
            val timeFmt = remember { SimpleDateFormat("hh:mm", Locale.getDefault()) }
            val ampmFmt = remember { SimpleDateFormat("a", Locale.getDefault()) }
            val dateFmt = remember { SimpleDateFormat("EEEE, d MMM", Locale.getDefault()) }
            val d = Date(env.now)
            TileBox(modifier, false, enabled, { startSafe(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }, onLong) {
                TileTitle("Clock")
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        timeFmt.format(d),
                        color = Th.ink,
                        fontSize = if (big) 40.sp else 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        ampmFmt.format(d),
                        color = Th.header,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 4.dp, bottom = if (big) 8.dp else 4.dp),
                    )
                }
                Text(dateFmt.format(d), color = Th.sub, fontSize = 12.sp, maxLines = 1)
            }
        }
        "battery" -> TileBox(modifier, false, enabled, null, onLong) {
            TileTitle(if (env.charging) "Battery · charging" else "Battery")
            Spacer(Modifier.weight(1f))
            Text("${env.pct}%", color = Th.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (item.size != TileSize.S) {
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(Th.track)) {
                    Box(
                        Modifier
                            .fillMaxWidth((env.pct / 100f).coerceIn(0.02f, 1f))
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Th.barFill)
                    )
                }
            }
        }
        "storage" -> TileBox(modifier, false, enabled, null, onLong) {
            TileTitle("Storage")
            Spacer(Modifier.weight(1f))
            Text(
                String.format(Locale.US, "%.1f GB free", env.freeGb),
                color = Th.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(Th.track)) {
                Box(
                    Modifier
                        .fillMaxWidth(env.usedFrac.coerceIn(0.02f, 1f))
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Th.barFill)
                )
            }
        }
        "search" -> TileBox(modifier, false, enabled, acts.onSearch, onLong) {
            Spacer(Modifier.weight(1f))
            Text("Search apps…", color = Th.sub, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
        }
        "torch" -> InfoTile(
            modifier, "Torch",
            if (env.torchId == null) "No flash" else if (env.torchOn) "On" else "Off",
            env.torchOn, enabled, onLong, env.toggleTorch,
        )
        "sound" -> InfoTile(
            modifier, "Sound",
            when (env.ringMode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                else -> "Ring"
            },
            env.ringMode == AudioManager.RINGER_MODE_NORMAL, enabled, onLong, env.toggleRing,
        )
        "wifi" -> InfoTile(modifier, "Wi-Fi", "Open", false, enabled, onLong) {
            openSettings(ctx, Settings.ACTION_WIFI_SETTINGS, "android.settings.panel.action.INTERNET_CONNECTIVITY")
        }
        "bluetooth" -> InfoTile(modifier, "Bluetooth", "Open", false, enabled, onLong) {
            openSettings(ctx, Settings.ACTION_BLUETOOTH_SETTINGS)
        }
        "camera" -> InfoTile(modifier, "Camera", "Take a photo", false, enabled, onLong) {
            startSafe(ctx, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        }
        "calc" -> InfoTile(modifier, "Calculator", "Calculate", false, enabled, onLong) {
            startSafe(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR))
        }
        "phone" -> InfoTile(modifier, "Phone", "Dialer", false, enabled, onLong) {
            startSafe(ctx, Intent(ctx, DialerActivity::class.java))
        }
        "cleaner" -> InfoTile(modifier, "Cleaner", "Free up space", false, enabled, onLong) {
            startSafe(ctx, Intent(ctx, CleanerActivity::class.java))
        }
        "livecard" -> InfoTile(modifier, "LiveCard", "Visiting card", false, enabled, onLong) {
            startSafe(ctx, Intent(ctx, LiveCardActivity::class.java))
        }
        "control" -> InfoTile(modifier, "Control", "Control Centre", false, enabled, onLong, acts.onControl)
        "groups" -> InfoTile(modifier, "Apps", "GROUPS", false, enabled, onLong, acts.onGroups)
        "allapps" -> InfoTile(modifier, "Apps", "ALL APPS", true, enabled, onLong, acts.onAll)
        "frequent" -> TileBox(modifier, false, enabled, null, onLong) {
            TileTitle("Frequent")
            Spacer(Modifier.height(4.dp))
            val list = env.appsForTile
            val rows = if (wide) listOf(list.take(4)) else list.take(4).chunked(2)
            rows.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    r.forEach { app ->
                        Image(
                            bitmap = app.icon,
                            contentDescription = app.label,
                            modifier = Modifier
                                .size(if (wide) 36.dp else 44.dp)
                                .clip(LocalIconShape.current)
                                .border(1.dp, Th.tileBorder, LocalIconShape.current)
                                .then(if (enabled) Modifier.clickable { launchApp(ctx, app) } else Modifier),
                        )
                    }
                }
            }
        }
        "redline" -> TileBox(modifier, false, enabled, null, onLong) {
            val logo = @Composable { w: androidx.compose.ui.unit.Dp ->
                Image(
                    painter = painterResource(R.drawable.spywell_logo),
                    contentDescription = "SpyWell",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(w / 2.4f).width(w),
                )
            }
            if (big) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    logo(112.dp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("REDLINE", color = Th.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Developed by SpyWell InfoTech", color = Th.sub, fontSize = 11.sp, maxLines = 2)
                        Text("v${BuildConfig.VERSION_NAME}", color = Th.sub, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    RlPill("Edit", false, enabled, acts.onEdit)
                    RlPill("Settings", true, enabled, acts.onSettings)
                }
            } else if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    logo(64.dp)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text("REDLINE", color = Th.title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("by SpyWell InfoTech", color = Th.sub, fontSize = 10.sp, maxLines = 1)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RlPill("Edit", false, enabled, acts.onEdit, compact = true)
                        RlPill("Settings", true, enabled, acts.onSettings, compact = true)
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    RlPill("Edit", false, enabled, acts.onEdit, compact = true)
                    RlPill("Settings", true, enabled, acts.onSettings, compact = true)
                }
            }
        }
        "widget" -> PhoneWidgetTile(item, modifier)
        else -> TileBox(modifier, false, enabled, null, onLong) {
            TileTitle(item.type)
        }
    }
}

@Composable
private fun RlPill(text: String, filled: Boolean, enabled: Boolean, onClick: () -> Unit, compact: Boolean = false) {
    Text(
        text,
        color = if (filled) Th.chipOnText else Th.header,
        fontSize = if (compact) 12.sp else 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) Th.chipOn else Th.row)
            .border(1.5.dp, Th.tileBorder, RoundedCornerShape(50))
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 14.dp, vertical = if (compact) 4.dp else 7.dp),
    )
}

@Composable
private fun PhoneWidgetTile(item: TileItem, modifier: Modifier) {
    val info = remember(item.wid) {
        try {
            PhoneWidgets.mgr.getAppWidgetInfo(item.wid)
        } catch (e: Exception) {
            null
        }
    }
    val shape = RoundedCornerShape(18.dp)
    BoxWithConstraints(modifier.clip(shape).background(Th.card).border(2.dp, Th.cardBorder, shape)) {
        if (info == null) {
            Text("Widget not available", color = Th.sub, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
        } else {
            val w = maxWidth.value.toInt()
            val h = maxHeight.value.toInt()
            AndroidView(
                factory = { c -> PhoneWidgets.host.createView(c, item.wid, info) },
                update = { v ->
                    try {
                        v.updateAppWidgetSize(null, w, h, w, h)
                    } catch (e: Exception) {
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun EditBtn(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Th.chipOn)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Th.chipOnText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private class DragCb(
    val start: (String) -> Unit,
    val move: (Offset) -> Unit,
    val end: () -> Unit,
)

@Composable
private fun TilePage(
    layout: TileLayout,
    pageIdx: Int,
    editing: Boolean,
    env: TileEnv,
    acts: TileActions,
    onEnterEdit: () -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    onSwipeUp: () -> Unit,
) {
    val items = layout.list(pageIdx) ?: return
    val density = LocalDensity.current
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragOff by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onEnterEdit() }) }
            .pointerInput(items.isEmpty()) {
                // On a blank page nothing scrolls, so swipe up anywhere opens the app drawer
                if (items.isEmpty()) {
                    var total = 0f
                    detectVerticalDragGestures(
                        onDragStart = { total = 0f },
                        onVerticalDrag = { _, dy ->
                            total += dy
                            if (total < -60.dp.toPx()) {
                                total = 0f
                                onSwipeUp()
                            }
                        },
                    )
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
    ) {
        val cell = (maxWidth - GAP * 3) / 4
        val placements = packTiles(items.toList())
        val rowsUsed = placements.maxOfOrNull { it.row + it.item.size.rows } ?: 0
        val totalH = if (rowsUsed == 0) 0.dp else cell * rowsUsed + GAP * (rowsUsed - 1)
        val cellPx = with(density) { cell.toPx() }
        val gapPx = with(density) { GAP.toPx() }

        fun endDrag() {
            val id = dragId
            if (id != null) {
                val p = placements.firstOrNull { it.item.id == id }
                if (p != null) {
                    val wPx = cellPx * p.item.size.cols + gapPx * (p.item.size.cols - 1)
                    val hPx = cellPx * p.item.size.rows + gapPx * (p.item.size.rows - 1)
                    val cx = p.col * (cellPx + gapPx) + wPx / 2 + dragOff.x
                    val cy = p.row * (cellPx + gapPx) + hPx / 2 + dragOff.y
                    val target = placements.firstOrNull { q ->
                        if (q.item.id == id) return@firstOrNull false
                        val qx = q.col * (cellPx + gapPx)
                        val qy = q.row * (cellPx + gapPx)
                        val qw = cellPx * q.item.size.cols + gapPx * (q.item.size.cols - 1)
                        val qh = cellPx * q.item.size.rows + gapPx * (q.item.size.rows - 1)
                        cx >= qx && cx <= qx + qw && cy >= qy && cy <= qy + qh
                    }
                    val from = items.indexOfFirst { it.id == id }
                    if (from >= 0) {
                        if (target != null) {
                            val to = items.indexOfFirst { it.id == target.item.id }
                            if (to >= 0) {
                                val moved = items.removeAt(from)
                                items.add(to, moved)
                            }
                        } else if (cy > totalH.value * density.density) {
                            items.add(items.removeAt(from))
                        }
                        layout.save()
                    }
                }
            }
            dragId = null
            dragOff = Offset.Zero
            onDraggingChange(false)
        }

        val cb by rememberUpdatedState(
            DragCb(
                start = { id ->
                    dragId = id
                    dragOff = Offset.Zero
                    onDraggingChange(true)
                },
                move = { d -> dragOff += d },
                end = { endDrag() },
            )
        )

        Box(Modifier.fillMaxWidth().height(totalH + 24.dp)) {
            placements.forEach { p ->
                key(p.item.id) {
                    val item = p.item
                    val dragging = dragId == item.id
                    val w = cell * item.size.cols + GAP * (item.size.cols - 1)
                    val h = cell * item.size.rows + GAP * (item.size.rows - 1)
                    Box(
                        Modifier
                            .offset((cell + GAP) * p.col, (cell + GAP) * p.row)
                            .size(w, h)
                            .zIndex(if (dragging) 1f else 0f)
                            .offset {
                                if (dragging) IntOffset(dragOff.x.roundToInt(), dragOff.y.roundToInt())
                                else IntOffset.Zero
                            }
                    ) {
                        TileContent(item, env, acts, !editing, Modifier.fillMaxSize(), onEnterEdit)
                        if (editing) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .pointerInput(item.id) {
                                        detectDragGestures(
                                            onDragStart = { cb.start(item.id) },
                                            onDrag = { change, d ->
                                                change.consume()
                                                cb.move(d)
                                            },
                                            onDragEnd = { cb.end() },
                                            onDragCancel = { cb.end() },
                                        )
                                    }
                            )
                            EditBtn("✕", Modifier.align(Alignment.TopEnd).padding(3.dp)) {
                                if (item.type == "widget") PhoneWidgets.delete(item.wid)
                                items.remove(item)
                                layout.save()
                            }
                            val sizes = if (item.type == "widget") TileCatalog.widgetSizes else (TileCatalog.def(item.type)?.sizes ?: emptyList())
                            if (sizes.size > 1) {
                                EditBtn("⤢", Modifier.align(Alignment.BottomEnd).padding(3.dp)) {
                                    item.size = sizes[(sizes.indexOf(item.size) + 1) % sizes.size]
                                    layout.save()
                                }
                            }
                            EditBtn("›", Modifier.align(Alignment.TopStart).padding(3.dp)) {
                                items.remove(item)
                                if (pageIdx + 1 >= layout.pages.size) layout.pages.add(androidx.compose.runtime.mutableStateListOf())
                                layout.pages[pageIdx + 1].add(item)
                                layout.save()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Tile pages (swipe left/right), edit mode, dock at the bottom; swipe up on the dock = app drawer. */
@Composable
fun TileHome(
    state: HomeState,
    frequent: List<AppEntry>,
    layout: TileLayout,
    homeSignal: Int,
    onOpenDrawer: (OverlayMode) -> Unit,
    onControl: () -> Unit,
    onSettings: () -> Unit,
    onGroups: () -> Unit,
) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }

    val cam = remember { ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager }
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val torchId = remember {
        try {
            cam.cameraIdList.firstOrNull {
                cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) {
            null
        }
    }
    var torchOn by remember { mutableStateOf(false) }
    var ringMode by remember { mutableStateOf(audio.ringerMode) }
    DisposableEffect(Unit) {
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == torchId) torchOn = enabled
            }
        }
        try {
            cam.registerTorchCallback(cb, null)
        } catch (e: Exception) {
        }
        onDispose {
            try {
                cam.unregisterTorchCallback(cb)
            } catch (e: Exception) {
            }
        }
    }

    val battery = remember(now) { ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
    val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

    val storage = remember(now) {
        try {
            val st = StatFs(Environment.getDataDirectory().path)
            Pair(st.blockCountLong * st.blockSizeLong, st.availableBlocksLong * st.blockSizeLong)
        } catch (e: Exception) {
            Pair(1L, 0L)
        }
    }
    val usedFrac = if (storage.first > 0) 1f - storage.second.toFloat() / storage.first else 0f
    val appsForTile = remember(frequent, state.apps) { (frequent + state.apps).distinctBy { it.key }.take(4) }

    val env = TileEnv(
        now = now,
        torchId = torchId,
        torchOn = torchOn,
        ringMode = ringMode,
        pct = pct,
        charging = charging,
        freeGb = storage.second / 1_073_741_824.0,
        usedFrac = usedFrac,
        appsForTile = appsForTile,
        allApps = state.apps,
        toggleTorch = {
            if (torchId != null) {
                try {
                    cam.setTorchMode(torchId, !torchOn)
                } catch (e: Exception) {
                }
            }
        },
        toggleRing = {
            try {
                audio.ringerMode = if (ringMode == AudioManager.RINGER_MODE_NORMAL)
                    AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
                ringMode = audio.ringerMode
            } catch (e: Exception) {
                openSettings(ctx, Settings.ACTION_SOUND_SETTINGS)
            }
        },
    )
    var editing by remember { mutableStateOf(false) }
    val acts = TileActions(
        onSearch = { onOpenDrawer(OverlayMode.Search) },
        onAll = { onOpenDrawer(OverlayMode.All) },
        onGroups = onGroups,
        onControl = onControl,
        onEdit = { editing = true },
        onSettings = onSettings,
    )

    var dragging by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 1 + layout.pages.size + if (editing) 1 else 0 })

    fun finishEdit() {
        editing = false
        showPicker = false
        layout.cleanup()
        layout.save()
    }

    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            if (editing) finishEdit()
            pagerState.animateScrollToPage(1)
        }
    }
    LaunchedEffect(layout.pages.size, editing) {
        if (pagerState.currentPage >= pagerState.pageCount) pagerState.scrollToPage(pagerState.pageCount - 1)
    }
    BackHandler(enabled = editing || showPicker) {
        if (showPicker) showPicker = false else finishEdit()
    }

    val dockApps = remember(state.apps) { dockApps(ctx, state.apps) }
    val widgetRows = remember(showPicker) {
        if (!showPicker) emptyList() else {
            val pm = ctx.packageManager
            PhoneWidgets.providers().map { info ->
                val label = try { info.loadLabel(pm) } catch (e: Exception) { null } ?: info.provider.className
                val app = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
                } catch (e: Exception) {
                    info.provider.packageName
                }
                Triple(info, label, app)
            }.sortedBy { it.second.lowercase() }
        }
    }

    Box(Modifier.fillMaxSize().background(Th.overlayBg)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            // Header (edit mode only): + Tile / Done
            if (editing) Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                if (editing) {
                    Text(
                        "+ Tile",
                        color = Th.overlayAccent,
                        fontSize = 15.sp,
                        modifier = Modifier.clickable { showPicker = true }.padding(8.dp),
                    )
                    Text(
                        "Done",
                        color = Th.overlayAccent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { finishEdit() }.padding(8.dp),
                    )
                }
            } else Spacer(Modifier.height(8.dp))

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !dragging,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                if (page == 0) {
                    Column(Modifier.fillMaxSize()) {
                        Text(
                            "WIDGETS",
                            color = Th.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 2.dp),
                        )
                        Box(Modifier.weight(1f)) {
                            TilePage(
                                layout, -1, editing, env, acts,
                                onEnterEdit = { editing = true },
                                onDraggingChange = { dragging = it },
                                onSwipeUp = { onOpenDrawer(OverlayMode.All) },
                            )
                        }
                    }
                } else if (page - 1 >= layout.pages.size) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "+ Add blank page",
                            color = Th.chipOnText,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(Th.chipOn)
                                .clickable { layout.addBlankPage() }
                                .padding(horizontal = 24.dp, vertical = 14.dp),
                        )
                    }
                } else {
                    TilePage(
                        layout, page - 1, editing, env, acts,
                        onEnterEdit = { editing = true },
                        onDraggingChange = { dragging = it },
                        onSwipeUp = { onOpenDrawer(OverlayMode.All) },
                    )
                }
            }

            // Page dots + dock; swipe up on this area opens the app drawer
            Column(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onVerticalDrag = { _, dy ->
                                total += dy
                                if (total < -48.dp.toPx()) {
                                    total = 0f
                                    onOpenDrawer(OverlayMode.All)
                                }
                            },
                        )
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    Modifier.padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (i in 0 until pagerState.pageCount) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (i == pagerState.currentPage) Th.dotOn else Th.dotOff)
                        )
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    dockApps.forEach { app ->
                        Image(
                            bitmap = app.icon,
                            contentDescription = app.label,
                            modifier = Modifier
                                .size(58.dp)
                                .clip(LocalIconShape.current)
                                .border(1.5.dp, Th.tileBorder, LocalIconShape.current)
                                .clickable {
                                    if (app.pkg == ctx.packageName) startSafe(ctx, Intent(ctx, DialerActivity::class.java))
                                    else launchApp(ctx, app)
                                },
                        )
                    }
                }
            }
        }

        if (showPicker) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Th.overlayBg)
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Add tile",
                            color = Th.title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Close",
                            color = Th.overlayAccent,
                            fontSize = 16.sp,
                            modifier = Modifier.clickable { showPicker = false }.padding(8.dp),
                        )
                    }
                    LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        item(key = "h_tiles") {
                            Text("RED LINE TILES", color = Th.overlayHeader, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                        }
                        items(TileCatalog.defs, key = { it.type }) { def ->
                            Text(
                                def.title,
                                color = Th.overlayText,
                                fontSize = 16.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Th.row)
                                    .clickable {
                                        val pg = (pagerState.currentPage - 1).coerceIn(-1, layout.pages.size - 1)
                                        layout.add(pg, def.type)
                                        showPicker = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                            )
                        }
                        item(key = "h_apps") {
                            Text("APPS (put an app on this screen)", color = Th.overlayHeader, fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
                        }
                        items(state.apps, key = { "a_" + it.key }) { app ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Th.row)
                                    .clickable {
                                        val pg = (pagerState.currentPage - 1).coerceIn(-1, layout.pages.size - 1)
                                        layout.addApp(pg, app.key)
                                        showPicker = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)))
                                Spacer(Modifier.width(12.dp))
                                Text(app.label, color = Th.overlayText, fontSize = 16.sp)
                            }
                        }
                        item(key = "h_widgets") {
                            Text(
                                "PHONE WIDGETS (keep their own look)",
                                color = Th.overlayHeader,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
                            )
                        }
                        items(widgetRows, key = { it.first.provider.flattenToString() }) { row ->
                            val info = row.first
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Th.row)
                                    .clickable {
                                        val pg = (pagerState.currentPage - 1).coerceIn(-1, layout.pages.size - 1)
                                        showPicker = false
                                        PhoneWidgets.begin(info) { wid, i ->
                                            layout.addWidget(pg, wid, PhoneWidgets.tileSizeFor(ctx, i))
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Text(row.second, color = Th.overlayText, fontSize = 15.sp)
                                Text(row.third, color = Th.overlayMuted, fontSize = 11.sp)
                            }
                        }
                        item(key = "end") { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }
}

/** Dialer, Messages, Camera, Chrome (or the default browser) and WhatsApp Business. */
private fun dockApps(ctx: Context, apps: List<AppEntry>): List<AppEntry> {
    val pm = ctx.packageManager
    val out = mutableListOf<AppEntry>()
    fun addPkg(pkg: String?) {
        if (pkg == null) return
        val app = apps.firstOrNull { it.pkg == pkg } ?: return
        if (out.none { it.pkg == app.pkg }) out.add(app)
    }
    fun resolve(i: Intent): String? =
        pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    out.add(dialerEntry(ctx))
    addPkg(resolve(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))))
    addPkg(resolve(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)))
    if (apps.any { it.pkg == "com.android.chrome" }) addPkg("com.android.chrome")
    else addPkg(resolve(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))))
    if (apps.any { it.pkg == "com.whatsapp.w4b" }) addPkg("com.whatsapp.w4b") else addPkg("com.whatsapp")
    return out
}

/** RedLine's own dialer as the first dock icon (always ours, whichever phone app is the system default). */
private fun dialerEntry(ctx: Context): AppEntry {
    val px = 192
    val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val bg = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    c.drawRoundRect(0f, 0f, px.toFloat(), px.toFloat(), px * 0.2f, px * 0.2f, bg)
    val t = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE53935.toInt(); textSize = px * 0.62f; textAlign = android.graphics.Paint.Align.CENTER
    }
    c.drawText("\u260E", px / 2f, px * 0.68f, t)
    return AppEntry("redline.dialer", "Phone", ctx.packageName, DialerActivity::class.java.name, bmp.asImageBitmap())
}
