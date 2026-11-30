package com.spywell.launcher

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private const val G_CANCEL = 0
private const val G_TAP = 1
private const val G_VERTICAL = 2
private const val G_HORIZONTAL = 3

private data class Hit(val inDock: Boolean, val index: Int, val key: String?, val cell: Rect)

@Composable
fun HomeScreen(
    state: HomeState,
    homeSignal: Int,
    isDefault: Boolean,
    settings: LauncherSettings,
    onSetDefault: () -> Unit,
    onReloadIcons: () -> Unit,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val edgePx = with(density) { 28.dp.toPx() }
    val iconShape = LocalIconShape.current
    val haptic = LocalHapticFeedback.current
    val frequent = Usage.top(8, state.byKey.keys).mapNotNull { state.byKey[it] }
    // Pager: page 0 = Today widgets, 1..n = home pages, last = App Library.
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { state.pages.size + 2 })

    var editing by remember { mutableStateOf(false) }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var dragMoved by remember { mutableStateOf(false) }
    var menuKey by remember { mutableStateOf<String?>(null) }
    var overlay by remember { mutableStateOf<OverlayMode?>(null) }
    var openFolder by remember { mutableStateOf<String?>(null) }
    var libraryCat by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showControl by remember { mutableStateOf(false) }
    var showTips by remember { mutableStateOf(!settings.tipsSeen) }
    var hoverKey by remember { mutableStateOf<String?>(null) }
    var mergeTarget by remember { mutableStateOf<String?>(null) }
    var edgeSide by remember { mutableIntStateOf(0) }
    var pagerBounds by remember { mutableStateOf(Rect.Zero) }
    var dockBounds by remember { mutableStateOf(Rect.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }

    val wiggle = rememberInfiniteTransition(label = "wiggle").animateFloat(
        initialValue = -2f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(120, easing = LinearEasing), RepeatMode.Reverse),
        label = "wiggleAngle",
    )

    fun homePage(): Int = pagerState.currentPage - 1

    fun finishEdit() {
        editing = false
        state.cleanupPages()
        state.save()
    }

    // Home button pressed while we are already visible: reset to a clean home page.
    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            dragKey = null
            menuKey = null
            overlay = null
            openFolder = null
            libraryCat = null
            showSettings = false
            showControl = false
            if (editing) finishEdit()
            pagerState.animateScrollToPage(1)
        }
    }

    BackHandler {
        when {
            showTips -> {
                showTips = false
                settings.tipsSeen = true
                settings.save()
            }
            showControl -> showControl = false
            showSettings -> showSettings = false
            menuKey != null -> menuKey = null
            openFolder != null -> {
                openFolder = null
                state.save()
            }
            libraryCat != null -> libraryCat = null
            overlay != null -> overlay = null
            editing -> finishEdit()
            else -> Unit // a launcher never closes on Back
        }
    }

    // ---- hit testing -----------------------------------------------------

    fun hitTest(pos: Offset): Hit? {
        if (dockBounds.contains(pos)) {
            val slotW = dockBounds.width / DOCK_MAX
            val idx = ((pos.x - dockBounds.left) / slotW).toInt().coerceIn(0, DOCK_MAX - 1)
            val cell = Rect(
                dockBounds.left + idx * slotW, dockBounds.top,
                dockBounds.left + (idx + 1) * slotW, dockBounds.bottom,
            )
            return Hit(true, idx, state.dock.getOrNull(idx), cell)
        }
        if (pagerBounds.contains(pos)) {
            val cw = pagerBounds.width / COLS
            val ch = pagerBounds.height / ROWS
            val col = ((pos.x - pagerBounds.left) / cw).toInt().coerceIn(0, COLS - 1)
            val row = ((pos.y - pagerBounds.top) / ch).toInt().coerceIn(0, ROWS - 1)
            val idx = row * COLS + col
            val key = state.pages.getOrNull(homePage())?.getOrNull(idx)
            val cell = Rect(
                pagerBounds.left + col * cw, pagerBounds.top + row * ch,
                pagerBounds.left + (col + 1) * cw, pagerBounds.top + (row + 1) * ch,
            )
            return Hit(false, idx, key, cell)
        }
        return null
    }

    // ---- live reorder / folder merge while dragging -------------------------

    fun onDragMove(pos: Offset) {
        val key = dragKey ?: return
        if (dockBounds.contains(pos)) {
            val slotW = dockBounds.width / DOCK_MAX
            val idx = ((pos.x - dockBounds.left) / slotW).toInt().coerceIn(0, DOCK_MAX - 1)
            // Folders cannot live in the dock.
            if (!isFolderKey(key)) {
                val inDock = key in state.dock
                if (inDock || state.dock.size < DOCK_MAX) {
                    val target = idx.coerceAtMost(if (inDock) state.dock.size - 1 else state.dock.size)
                    if (state.dock.indexOf(key) != target) state.moveToDock(key, target)
                }
            }
            hoverKey = null
            edgeSide = 0
            return
        }
        edgeSide = when {
            pos.x < edgePx -> -1
            pos.x > rootSize.width - edgePx -> 1
            else -> 0
        }
        if (!pagerBounds.contains(pos)) {
            hoverKey = null
            return
        }
        val cw = pagerBounds.width / COLS
        val ch = pagerBounds.height / ROWS
        val col = ((pos.x - pagerBounds.left) / cw).toInt().coerceIn(0, COLS - 1)
        val row = ((pos.y - pagerBounds.top) / ch).toInt().coerceIn(0, ROWS - 1)
        val page = homePage()
        val list = state.pages.getOrNull(page)
        if (list == null) {
            hoverKey = null
            return
        }
        val rawIdx = row * COLS + col
        val other = list.getOrNull(rawIdx)
        if (other != null && other != key && !isFolderKey(key)) {
            // Dwelling on the middle of another icon = make a folder; the edges = reorder.
            val cx = pagerBounds.left + (col + 0.5f) * cw
            val cy = pagerBounds.top + (row + 0.5f) * ch
            val inCenter = abs(pos.x - cx) < cw * 0.28f && abs(pos.y - cy) < ch * 0.28f
            if (inCenter) {
                if (hoverKey != other) hoverKey = other
                return
            }
        }
        hoverKey = null
        val inThis = key in list
        val maxIdx = if (inThis) list.size - 1 else minOf(list.size, PER_PAGE - 1)
        val idx = rawIdx.coerceAtMost(maxIdx)
        if (list.indexOf(key) != idx) state.moveToPage(key, page, idx)
    }

    // Folder dwell timer
    LaunchedEffect(hoverKey) {
        mergeTarget = null
        val h = hoverKey
        if (h != null) {
            delay(450)
            if (hoverKey == h) {
                mergeTarget = h
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    // Hovering at a screen edge while dragging flips the page.
    LaunchedEffect(edgeSide, dragKey) {
        if (dragKey != null && edgeSide != 0) {
            while (true) {
                delay(650)
                val target = pagerState.currentPage + edgeSide
                if (target < 1) break
                if (target - 1 >= state.pages.size) {
                    if (state.pages.last().size <= 1) break
                    state.pages.add(mutableStateListOf())
                    delay(120)
                }
                pagerState.animateScrollToPage(target)
                onDragMove(dragPos)
            }
        }
    }

    // ---- root layout -------------------------------------------------------

    Box(
        Modifier
            .fillMaxSize()
            .then(if (Th.isRed) Modifier.background(Th.bgBrush) else Modifier)
            .onSizeChanged { rootSize = it }
    ) {
        // Home layer (grid, dots, dock) + all gestures
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val swipePx = 60.dp.toPx()
                    val dragStartPx = 6.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val slop = viewConfiguration.touchSlop

                        val outcome = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            var result = G_CANCEL
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                if (ch == null || ch.isConsumed) { result = G_CANCEL; break }
                                if (!ch.pressed) { result = G_TAP; break }
                                val d = ch.position - down.position
                                if (d.getDistance() > slop) {
                                    result = if (abs(d.y) > abs(d.x)) G_VERTICAL else G_HORIZONTAL
                                    break
                                }
                            }
                            result
                        }

                        when (outcome) {
                            G_TAP -> {
                                val hit = hitTest(down.position)
                                val key = hit?.key
                                if (editing) {
                                    if (key != null && hit != null) {
                                        val local = down.position - hit.cell.topLeft
                                        if (local.x < hit.cell.width * 0.5f && local.y < hit.cell.height * 0.45f) {
                                            if (isFolderKey(key)) {
                                                state.dissolveFolder(key)
                                                state.save()
                                            } else {
                                                state.removeFromHome(key)
                                            }
                                        }
                                    } else {
                                        finishEdit()
                                    }
                                } else if (key != null) {
                                    if (isFolderKey(key)) {
                                        openFolder = key
                                    } else {
                                        state.byKey[key]?.let { launchApp(ctx, it) }
                                    }
                                }
                            }

                            G_VERTICAL -> {
                                var last = down.position
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    last = ch.position
                                    if (!ch.pressed) break
                                }
                                val dy = last.y - down.position.y
                                if (!editing && overlay == null && menuKey == null && openFolder == null) {
                                    if (dy < -swipePx) {
                                        overlay = OverlayMode.All
                                    } else if (dy > swipePx) {
                                        overlay = OverlayMode.Search
                                    }
                                }
                            }

                            G_HORIZONTAL, G_CANCEL -> Unit // the pager handles swipes

                            else -> {
                                // Long press
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val hit = hitTest(down.position)
                                val key = hit?.key
                                val onSpecial = homePage() < 0 || homePage() >= state.pages.size
                                if (onSpecial && hit?.inDock != true) {
                                    return@awaitEachGesture
                                }
                                if (key == null) {
                                    editing = true
                                    return@awaitEachGesture
                                }
                                val wasEditing = editing
                                dragKey = key
                                dragPos = down.position
                                dragMoved = false
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    ch.consume()
                                    if (!ch.pressed) break
                                    dragPos = ch.position
                                    if (!dragMoved && (ch.position - down.position).getDistance() > dragStartPx) {
                                        dragMoved = true
                                        editing = true
                                    }
                                    if (dragMoved) onDragMove(ch.position)
                                }
                                val moved = dragMoved
                                val merge = mergeTarget
                                dragKey = null
                                dragMoved = false
                                edgeSide = 0
                                hoverKey = null
                                mergeTarget = null
                                if (moved) {
                                    if (merge != null) {
                                        if (isFolderKey(merge)) {
                                            state.addToFolder(merge, key)
                                        } else {
                                            state.createFolder(merge, key)
                                        }
                                    }
                                    state.cleanupPages()
                                    state.save()
                                } else if (!wasEditing) {
                                    if (isFolderKey(key)) editing = true else menuKey = key
                                }
                            }
                        }
                    }
                }
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
            ) {
                // Default-launcher banner
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!isDefault) {
                        Text(
                            "Make RedLine default  ›",
                            color = Th.pillText,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Th.pill)
                                .clickable { onSetDefault() }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }

                // Pages
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { pagerBounds = it.boundsInRoot() }
                ) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val cw = maxWidth / COLS
                        val ch = maxHeight / ROWS
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            userScrollEnabled = dragKey == null,
                        ) { page ->
                            if (page == 0) {
                                TodayPage(
                                    frequent = frequent,
                                    onLaunch = { launchApp(ctx, it) },
                                    onSearch = { overlay = OverlayMode.Search },
                                    clockStyle = settings.clockStyle,
                                    onMakeFolder = {
                                        state.createFolderWith("Frequent", frequent.map { it.key })
                                        Toast.makeText(ctx, "Frequent folder added to home screen", Toast.LENGTH_SHORT).show()
                                    },
                                )
                            } else if (page - 1 < state.pages.size) {
                                val keys = state.pages[page - 1]
                                Box(Modifier.fillMaxSize()) {
                                    keys.forEachIndexed { i, key ->
                                        val app = state.byKey[key]
                                        val folder = state.folders[key]
                                        if (app != null) {
                                            androidx.compose.runtime.key(key) {
                                                AppCell(
                                                    label = app.label,
                                                    x = cw * (i % COLS),
                                                    y = ch * (i / COLS),
                                                    w = cw,
                                                    h = ch,
                                                    editing = editing,
                                                    invisible = dragMoved && dragKey == key,
                                                    highlight = mergeTarget == key,
                                                    wiggle = wiggle,
                                                    flip = i % 2 == 0,
                                                    showLabel = true,
                                                ) { size ->
                                                    Image(
                                                        bitmap = app.icon,
                                                        contentDescription = app.label,
                                                        modifier = Modifier
                                                            .size(size)
                                                            .clip(LocalIconShape.current)
                                                            .border(1.5.dp, Th.tileBorder, LocalIconShape.current),
                                                    )
                                                }
                                            }
                                        } else if (folder != null) {
                                            androidx.compose.runtime.key(key) {
                                                AppCell(
                                                    label = folder.name,
                                                    x = cw * (i % COLS),
                                                    y = ch * (i / COLS),
                                                    w = cw,
                                                    h = ch,
                                                    editing = editing,
                                                    invisible = dragMoved && dragKey == key,
                                                    highlight = mergeTarget == key,
                                                    wiggle = wiggle,
                                                    flip = i % 2 == 0,
                                                    showLabel = true,
                                                ) { size ->
                                                    FolderIcon(
                                                        apps = folder.items.mapNotNull { state.byKey[it] },
                                                        size = size,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                LibraryPage(
                                    apps = state.apps,
                                    frequent = frequent,
                                    onLaunch = { launchApp(ctx, it) },
                                    onOpenCategory = { libraryCat = it },
                                    onSearch = { overlay = OverlayMode.Search },
                                )
                            }
                        }
                    }
                }

                // Page dots (one extra for the App Library)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(26.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(state.pages.size + 2) { i ->
                        Box(
                            Modifier
                                .padding(horizontal = 4.dp)
                                .size(7.dp)
                                .clip(if (i == 0 || i == state.pages.size + 1) RoundedCornerShape(2.dp) else CircleShape)
                                .background(
                                    if (i == pagerState.currentPage) Th.dotOn else Th.dotOff
                                )
                        )
                    }
                }

                // Dock
                Box(
                    Modifier
                        .padding(start = 14.dp, end = 14.dp, bottom = 8.dp)
                        .fillMaxWidth()
                        .height(84.dp)
                        .onGloballyPositioned { dockBounds = it.boundsInRoot() }
                        .clip(RoundedCornerShape(18.dp))
                        .background(Th.dock)
                        .border(1.5.dp, Th.dockBorder, RoundedCornerShape(18.dp))
                ) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val slotW = maxWidth / DOCK_MAX
                        val slotH = maxHeight
                        state.dock.forEachIndexed { i, key ->
                            val app = state.byKey[key]
                            if (app != null) {
                                androidx.compose.runtime.key(key) {
                                    AppCell(
                                        label = app.label,
                                        x = slotW * i,
                                        y = 0.dp,
                                        w = slotW,
                                        h = slotH,
                                        editing = editing,
                                        invisible = dragMoved && dragKey == key,
                                        highlight = false,
                                        wiggle = wiggle,
                                        flip = i % 2 == 0,
                                        showLabel = false,
                                    ) { size ->
                                        Image(
                                            bitmap = app.icon,
                                            contentDescription = app.label,
                                            modifier = Modifier
                                                .size(size)
                                                .clip(LocalIconShape.current)
                                                .border(1.5.dp, Th.tileBorder, LocalIconShape.current),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating icon under the finger while dragging
        val dk = dragKey
        if (dk != null && dragMoved) {
            val app = state.byKey[dk]
            val folder = state.folders[dk]
            val floatMod = Modifier
                .offset {
                    val half = 33.dp.toPx()
                    IntOffset((dragPos.x - half).roundToInt(), (dragPos.y - half).roundToInt())
                }
                .size(66.dp)
                .graphicsLayer {
                    shadowElevation = 12f
                    shape = iconShape
                    clip = true
                }
            if (app != null) {
                Image(bitmap = app.icon, contentDescription = null, modifier = floatMod)
            } else if (folder != null) {
                Box(floatMod) {
                    FolderIcon(apps = folder.items.mapNotNull { state.byKey[it] }, size = 66.dp)
                }
            }
        }

        // "Done" while jiggling
        if (editing) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(12.dp)
            ) {
                Text(
                    "Done",
                    color = Th.pillText,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Th.pill)
                        .clickable { finishEdit() }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                )
            }
        }

        if (editing) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(12.dp)
            ) {
                Text(
                    "Settings",
                    color = Th.pillText,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Th.pill)
                        .clickable { showSettings = true }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                )
            }
        }

        // Long-press menu
        val mk = menuKey
        if (mk != null) {
            val app = state.byKey[mk]
            if (app != null) {
                AppMenu(
                    app = app,
                    onHome = state.isOnHome(mk),
                    onDismiss = { menuKey = null },
                    onOpen = { menuKey = null; launchApp(ctx, app) },
                    onEdit = { menuKey = null; editing = true },
                    onRemoveFromHome = { menuKey = null; state.removeFromHome(mk) },
                    onInfo = {
                        menuKey = null
                        try {
                            ctx.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.pkg, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (e: Exception) { }
                    },
                    onDelete = {
                        menuKey = null
                        try {
                            ctx.startActivity(
                                Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (e: Exception) { }
                    },
                )
            }
        }

        // Opened folder
        val of = openFolder
        if (of != null) {
            val folder = state.folders[of]
            if (folder != null) {
                FolderPanel(
                    folder = folder,
                    byKey = state.byKey,
                    onClose = {
                        openFolder = null
                        state.save()
                    },
                    onLaunch = { app ->
                        openFolder = null
                        state.save()
                        launchApp(ctx, app)
                    },
                    onRemove = { appKey ->
                        state.removeFromFolder(of, appKey)
                        if (of !in state.folders) openFolder = null
                    },
                )
            }
        }

        // Search / all apps
        val ov = overlay
        if (ov != null) {
            AppOverlay(
                apps = state.apps,
                suggestions = frequent.take(4),
                title = if (ov == OverlayMode.All) "ALL APPS" else null,
                autoFocus = ov == OverlayMode.Search,
                onClose = { overlay = null },
                onLaunch = { app ->
                    overlay = null
                    launchApp(ctx, app)
                },
            )
        }

        if (showSettings) {
            SettingsPanel(
                settings = settings,
                onClose = { showSettings = false },
                onSetDefault = onSetDefault,
                onResetLayout = {
                    showSettings = false
                    editing = false
                    state.resetLayout()
                },
                onPackChanged = onReloadIcons,
                onShowTips = {
                    showSettings = false
                    showTips = true
                },
            )
        }

        // App Library category list
        val lc = libraryCat
        if (lc != null) {
            AppOverlay(
                apps = if (lc == "Frequent") frequent else state.apps.filter { it.category == lc },
                title = lc,
                autoFocus = false,
                onClose = { libraryCat = null },
                onLaunch = { app ->
                    libraryCat = null
                    launchApp(ctx, app)
                },
            )
        }

        if (!showControl && !editing && overlay == null && openFolder == null && menuKey == null) {
            ControlEdgeHandle(Modifier.align(Alignment.CenterEnd)) { showControl = true }
        }
        ControlCenter(visible = showControl, onClose = { showControl = false })

        if (showTips) {
            TipsCard(
                onDismiss = {
                    showTips = false
                    settings.tipsSeen = true
                    settings.save()
                },
            )
        }
    }
}

/** One icon (+ label) positioned at (x, y) inside a page or the dock. */
@Composable
private fun AppCell(
    label: String,
    x: Dp,
    y: Dp,
    w: Dp,
    h: Dp,
    editing: Boolean,
    invisible: Boolean,
    highlight: Boolean,
    wiggle: State<Float>,
    flip: Boolean,
    showLabel: Boolean,
    icon: @Composable (Dp) -> Unit,
) {
    val ax by animateDpAsState(x, label = "cellX")
    val ay by animateDpAsState(y, label = "cellY")
    val pulse by animateFloatAsState(if (highlight) 1.2f else 1f, label = "mergePulse")
    val iconSize = minOf(minOf(w * 0.66f, 62.dp) * LocalIconScale.current, w * 0.92f)
    val labelsOn = showLabel && LocalShowLabels.current

    Column(
        Modifier
            .offset(ax, ay)
            .size(w, h)
            .graphicsLayer {
                alpha = if (invisible) 0f else 1f
                scaleX = pulse
                scaleY = pulse
                rotationZ = if (editing) wiggle.value * (if (flip) 1f else -1f) else 0f
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            icon(iconSize)
            if (editing) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset((-6).dp, (-6).dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Th.badge),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(width = 10.dp, height = 2.dp)
                            .background(Color.White)
                    )
                }
            }
        }
        if (labelsOn) {
            Spacer(Modifier.height(5.dp))
            Text(
                label,
                color = Th.onBg,
                fontWeight = if (Th.isRed) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    shadow = Shadow(Th.glow, Offset(0f, Th.glowDy), Th.glowBlur)
                ),
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}
