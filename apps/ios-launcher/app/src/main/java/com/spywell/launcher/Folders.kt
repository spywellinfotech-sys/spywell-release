package com.spywell.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Folder icon on the home screen: translucent square with a 3x3 preview of its apps. */
@Composable
fun FolderIcon(apps: List<AppEntry>, size: Dp) {
    Box(
        Modifier
            .size(size)
            .clip(LocalIconShape.current)
            .background(Th.folderTile)
            .border(1.5.dp, Th.tileBorder, LocalIconShape.current)
    ) {
        val inner = size * 0.84f
        val cell = inner / 3
        val pad = size * 0.08f
        apps.take(9).forEachIndexed { i, app ->
            Image(
                bitmap = app.icon,
                contentDescription = null,
                modifier = Modifier
                    .offset(pad + cell * (i % 3) + cell * 0.07f, pad + cell * (i / 3) + cell * 0.07f)
                    .size(cell * 0.86f)
                    .clip(LocalIconShape.current),
            )
        }
    }
}

/** Opened folder: rename, launch, long-press to remove apps from it. */
@Composable
fun FolderPanel(
    folder: Folder,
    byKey: Map<String, AppEntry>,
    onClose: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onRemove: (String) -> Unit,
) {
    var edit by remember { mutableStateOf(false) }
    val scale = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { scale.animateTo(1f) }
    val apps = folder.items.mapNotNull { byKey[it] }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Th.folderPanel)
                .border(2.dp, Th.cardBorder, RoundedCornerShape(28.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicTextField(
                value = folder.name,
                onValueChange = { folder.name = it },
                singleLine = true,
                textStyle = TextStyle(color = Th.title, fontSize = 22.sp, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(Th.title),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.heightIn(max = 340.dp),
            ) {
                items(apps, key = { it.key }) { app ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .pointerInput(app.key, edit) {
                                detectTapGestures(
                                    onLongPress = { edit = true },
                                    onTap = { if (!edit) onLaunch(app) },
                                )
                            }
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(
                                bitmap = app.icon,
                                contentDescription = app.label,
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(LocalIconShape.current)
                                    .border(1.dp, Th.tileBorder, LocalIconShape.current),
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                app.label,
                                color = Th.ink,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (edit) {
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .offset(2.dp, 2.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Th.badge)
                                    .clickable { onRemove(app.key) },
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
                }
            }
            if (edit) {
                Text(
                    "Done",
                    color = Color.White,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Th.chipOn)
                        .clickable { edit = false }
                        .padding(horizontal = 18.dp, vertical = 7.dp),
                )
            }
        }
    }
}
