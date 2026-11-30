package com.spywell.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class OverlayMode { Search, All }

private fun sectionLetter(label: String): String {
    val c = label.trim().firstOrNull()?.uppercaseChar() ?: return "#"
    return if (c in 'A'..'Z') c.toString() else "#"
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        color = Th.overlayHeader,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(app: AppEntry, onLaunch: (AppEntry) -> Unit, onLongPress: ((AppEntry) -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { onLaunch(app) },
                onLongClick = onLongPress?.let { f -> { f(app) } },
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            bitmap = app.icon,
            contentDescription = app.label,
            modifier = Modifier
                .size(58.dp)
                .clip(LocalIconShape.current)
                .border(1.dp, Th.tileBorder, LocalIconShape.current),
        )
        Spacer(Modifier.height(5.dp))
        Text(
            app.label,
            color = Th.overlayText,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** Full-screen search / all-apps list (A to Z), with frequently used apps on top. */
@Composable
fun AppOverlay(
    apps: List<AppEntry>,
    autoFocus: Boolean,
    onClose: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    suggestions: List<AppEntry> = emptyList(),
    title: String? = null,
    onLongPress: ((AppEntry) -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val searching = query.isNotBlank()
    val filtered = remember(query, apps) {
        val q = query.trim()
        if (q.isEmpty()) apps else apps.filter { it.label.contains(q, ignoreCase = true) }
    }
    val sections = remember(filtered, searching) {
        if (searching) {
            emptyList()
        } else {
            filtered.groupBy { sectionLetter(it.label) }
                .toSortedMap(compareBy<String> { if (it == "#") "￿" else it })
                .toList()
        }
    }

    LaunchedEffect(Unit) {
        if (autoFocus) {
            try {
                focus.requestFocus()
                keyboard?.show()
            } catch (e: Exception) {
                // focus target not ready; the user can tap the field
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Th.overlayBg)
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .imePadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Th.overlayField)
                        .border(1.5.dp, Th.fieldBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = Th.overlayText, fontSize = 16.sp),
                        cursorBrush = SolidColor(Th.overlayText),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { filtered.firstOrNull()?.let { onLaunch(it) } }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text("Search", color = Th.overlayMuted, fontSize = 16.sp)
                                }
                                inner()
                            }
                        },
                    )
                }
                Text(
                    if (onSettings != null) "Settings" else "Cancel",
                    color = Th.overlayAccent,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .clickable { if (onSettings != null) onSettings() else onClose() }
                        .padding(start = 14.dp, top = 8.dp, bottom = 8.dp),
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(COLS),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                if (title != null) {
                    item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            title,
                            color = Th.title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                        )
                    }
                }
                if (!searching && suggestions.isNotEmpty()) {
                    item(key = "sug_head", span = { GridItemSpan(maxLineSpan) }) {
                        SectionHeader("Frequently used")
                    }
                    items(suggestions, key = { "s_" + it.key }) { app -> AppTile(app, onLaunch, onLongPress) }
                }
                if (searching) {
                    items(filtered, key = { it.key }) { app -> AppTile(app, onLaunch, onLongPress) }
                    if (filtered.isEmpty()) {
                        item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "No apps found",
                                color = Th.overlayMuted,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                            )
                        }
                    }
                } else {
                    sections.forEach { (letter, list) ->
                        item(key = "h_$letter", span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(letter)
                        }
                        items(list, key = { it.key }) { app -> AppTile(app, onLaunch, onLongPress) }
                    }
                }
                item(key = "ver", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "RedLine v${BuildConfig.VERSION_NAME}",
                        color = Th.overlayMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                    )
                }
            }
        }
    }
}

/** Long-press context menu on an app. */
@Composable
fun AppMenu(
    app: AppEntry,
    onHome: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onEdit: (() -> Unit)?,
    onRemoveFromHome: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
    mineLabel: String? = null,
    onMine: () -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(264.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Th.menuBg)
                .border(2.dp, Th.cardBorder, RoundedCornerShape(18.dp))
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    bitmap = app.icon,
                    contentDescription = app.label,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(LocalIconShape.current)
                        .border(1.dp, Th.tileBorder, LocalIconShape.current),
                )
                Text(
                    app.label,
                    color = Th.menuText,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            MenuRow("Open", Th.menuText, onOpen)
            if (onEdit != null) MenuRow("Edit Home Screen", Th.menuText, onEdit)
            if (onHome) MenuRow("Remove from Home Screen", Th.menuText, onRemoveFromHome)
            if (mineLabel != null) MenuRow(mineLabel, Th.menuText, onMine)
            MenuRow("App Info", Th.menuText, onInfo)
            MenuRow("Delete App", Color(0xFFC62828), onDelete)
        }
    }
}

@Composable
private fun MenuRow(text: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(Th.divider)
    )
    Text(
        text,
        color = color,
        fontSize = 16.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
    )
}
