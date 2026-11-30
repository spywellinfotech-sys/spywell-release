package com.spywell.launcher

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

private val Bg: Color get() = DT.bg
private val CardBg: Color get() = DT.card
private val Green: Color get() = DT.red
private val Muted: Color get() = DT.sub
private val ErrorRed: Color get() = DT.deep
private val ROOT: String = Environment.getExternalStorageDirectory().path

sealed interface Phase {
    data object Idle : Phase
    data object Scanning : Phase
    data object Cleaning : Phase
    class Results(val items: List<Found>) : Phase
    class Done(val freed: Long, val deleted: Int, val failed: Int) : Phase
}

class CleanerState {
    var phase by mutableStateOf<Phase>(Phase.Idle)
    var progressCount by mutableIntStateOf(0)
    var progressText by mutableStateOf("")
    var message by mutableStateOf<String?>(null)
    val selected = mutableStateMapOf<String, Boolean>()
    val expanded = mutableStateMapOf<Category, Boolean>()
    private var job: Job? = null
    private val root: File = Environment.getExternalStorageDirectory()

    fun startScan(scope: CoroutineScope) {
        message = null
        progressCount = 0
        progressText = ""
        phase = Phase.Scanning
        job = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    Scanner.scan(root) { n, text ->
                        progressCount = n
                        progressText = text
                    }
                }
                selected.clear()
                for (f in result.items) {
                    if (f.category.defaultSelected && !f.isOriginal) selected[f.path] = true
                }
                phase = Phase.Results(result.items)
            } catch (e: CancellationException) {
                phase = Phase.Idle
                throw e
            } catch (e: Exception) {
                message = "Scan failed: ${e.message ?: "unknown error"}"
                phase = Phase.Idle
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun clean(scope: CoroutineScope, ctx: Context, items: List<Found>) {
        val chosen = items.filter { selected.containsKey(it.path) }
        val app = ctx.applicationContext
        phase = Phase.Cleaning
        job = scope.launch {
            val r = withContext(Dispatchers.IO) { Scanner.delete(root, chosen) }
            if (r.deletedFiles.isNotEmpty()) {
                // Tell the gallery and other media apps these files are gone.
                MediaScannerConnection.scanFile(app, r.deletedFiles.toTypedArray(), null, null)
            }
            phase = Phase.Done(r.freed, r.deleted, r.failed)
        }
    }

    fun toggle(path: String) {
        if (selected.containsKey(path)) selected.remove(path) else selected[path] = true
    }

    fun toggleAll(list: List<Found>) {
        val targets = list.filter { !it.isOriginal }
        val allOn = targets.isNotEmpty() && targets.all { selected.containsKey(it.path) } &&
            list.none { it.isOriginal && selected.containsKey(it.path) }
        if (allOn) {
            list.forEach { selected.remove(it.path) }
        } else {
            list.forEach { selected.remove(it.path) }
            targets.forEach { selected[it.path] = true }
        }
    }
}

private fun fmt(ctx: Context, bytes: Long): String = Formatter.formatShortFileSize(ctx, bytes)

@Composable
fun TrashApp(hasAccess: Boolean, onRequestAccess: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = remember { CleanerState() }

    MaterialTheme(
        colorScheme = if (DT.dark) darkColorScheme(
            primary = Green, onPrimary = Color.White, background = Bg, surface = CardBg,
            onBackground = DT.text, onSurface = DT.text,
        ) else lightColorScheme(
            primary = Green, onPrimary = Color.White, background = Bg, surface = CardBg,
            onBackground = DT.text, onSurface = DT.text,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Header()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (!hasAccess) {
                        AccessScreen(onRequestAccess)
                    } else {
                        when (val p = st.phase) {
                            Phase.Idle -> IdleScreen(st) { st.startScan(scope) }
                            Phase.Scanning -> ScanningScreen(st)
                            Phase.Cleaning -> BusyScreen("Cleaning...")
                            is Phase.Results -> ResultsScreen(
                                st = st,
                                items = p.items,
                                onClean = { st.clean(scope, ctx, p.items) },
                                onRescan = { st.startScan(scope) },
                            )
                            is Phase.Done -> DoneScreen(p) { st.startScan(scope) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "RedLine Cleaner",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = DT.text,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(CardBg)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text("v${BuildConfig.VERSION_NAME}", fontSize = 13.sp, color = Green)
        }
    }
}

@Composable
private fun AccessScreen(onRequestAccess: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Allow access to files", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = DT.text)
        Spacer(Modifier.height(12.dp))
        Text(
            "RedLine Cleaner needs access to all files to find junk, empty folders and duplicates. " +
                "It only deletes what you select and confirm.",
            color = Muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button(onClick = onRequestAccess, modifier = Modifier.height(52.dp)) {
            Text("Allow access", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun IdleScreen(st: CleanerState, onScan: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Free up space", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = DT.text)
        Spacer(Modifier.height(12.dp))
        Text(
            "Finds trash, junk files, empty folders and duplicates. Nothing is deleted until you confirm.",
            color = Muted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Button(onClick = onScan, modifier = Modifier.fillMaxWidth(0.8f).height(56.dp)) {
            Text("Scan phone", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        st.message?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, color = ErrorRed, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ScanningScreen(st: CleanerState) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = Green)
        Spacer(Modifier.height(20.dp))
        Text("Scanning...", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DT.text)
        Spacer(Modifier.height(6.dp))
        Text("${st.progressCount} files checked", color = Muted)
        Spacer(Modifier.height(6.dp))
        Text(
            st.progressText,
            color = Muted,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        OutlinedButton(onClick = { st.cancel() }) { Text("Cancel") }
    }
}

@Composable
private fun BusyScreen(text: String) {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = Green)
        Spacer(Modifier.height(20.dp))
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DT.text)
    }
}

@Composable
private fun DoneScreen(p: Phase.Done, onScan: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Freed", color = Muted, fontSize = 16.sp)
        Text(fmt(ctx, p.freed), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Green)
        Spacer(Modifier.height(8.dp))
        Text("${p.deleted} items removed", color = DT.text)
        if (p.failed > 0) {
            Spacer(Modifier.height(4.dp))
            Text("${p.failed} could not be deleted", color = ErrorRed)
        }
        Spacer(Modifier.height(28.dp))
        Button(onClick = onScan, modifier = Modifier.height(52.dp)) {
            Text("Scan again", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ResultsScreen(
    st: CleanerState,
    items: List<Found>,
    onClean: () -> Unit,
    onRescan: () -> Unit,
) {
    val ctx = LocalContext.current

    if (items.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Your phone is already clean", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = DT.text)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onRescan, modifier = Modifier.height(52.dp)) { Text("Scan again") }
        }
        return
    }

    val byCat = remember(items) { items.groupBy { it.category } }
    val total = remember(items) { items.sumOf { it.size } }
    val selCount by remember { derivedStateOf { st.selected.size } }
    val selSize by remember(items) {
        derivedStateOf { items.sumOf { if (st.selected.containsKey(it.path)) it.size else 0L } }
    }
    var confirm by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Text(
            "Found ${fmt(ctx, total)} in ${items.size} items. Tap a section to review it.",
            color = Muted,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            for (cat in Category.values()) {
                val list = byCat[cat] ?: continue
                item(key = "h-${cat.name}") { CategoryHeader(st, cat, list) }
                if (st.expanded[cat] == true) {
                    itemsIndexed(list, key = { _, f -> f.path }) { i, f ->
                        EntryRow(
                            st = st,
                            f = f,
                            showGroup = cat == Category.DUPLICATES && (i == 0 || list[i - 1].group != f.group),
                        )
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(CardBg).padding(16.dp)) {
            Text("$selCount selected - ${fmt(ctx, selSize)}", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onRescan, modifier = Modifier.height(50.dp)) { Text("Rescan") }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = { confirm = true },
                    enabled = selCount > 0,
                    modifier = Modifier.weight(1f).height(50.dp),
                ) {
                    Text("Clean ${fmt(ctx, selSize)}", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete $selCount items?") },
            text = { Text("${fmt(ctx, selSize)} will be deleted permanently. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    onClean()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CategoryHeader(st: CleanerState, cat: Category, list: List<Found>) {
    val ctx = LocalContext.current
    val targets = list.count { !it.isOriginal }
    val selCount = list.count { st.selected.containsKey(it.path) }
    val onTargets = list.count { !it.isOriginal && st.selected.containsKey(it.path) }
    val state = when {
        selCount == 0 -> ToggleableState.Off
        onTargets == targets && selCount == onTargets -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    val open = st.expanded[cat] == true
    val size = list.filter { !it.isOriginal }.sumOf { it.size }
    val count = if (cat == Category.DUPLICATES) {
        "${list.size} files in ${list.last().group - list.first().group + 1} groups"
    } else {
        "${list.size} items"
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CardBg)
            .clickable { st.expanded[cat] = !open }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TriStateCheckbox(state = state, onClick = { st.toggleAll(list) })
        Column(Modifier.weight(1f)) {
            Text(cat.title, fontWeight = FontWeight.Bold, color = DT.text)
            Text("$count - ${cat.note}", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.width(8.dp))
        Text(fmt(ctx, size), color = Green, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text(if (open) "^" else "v", color = Muted, modifier = Modifier.padding(end = 8.dp))
    }
}

@Composable
private fun EntryRow(st: CleanerState, f: Found, showGroup: Boolean) {
    val ctx = LocalContext.current
    val checked = st.selected.containsKey(f.path)
    Column {
        if (showGroup) {
            Text(
                "Group ${f.group} - ${fmt(ctx, f.size)} each",
                color = Muted,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { st.toggle(f.path) }
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = { st.toggle(f.path) })
            Column(Modifier.weight(1f)) {
                Text(
                    f.name,
                    fontSize = 14.sp,
                    color = DT.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    f.parent.removePrefix(ROOT).ifEmpty { "/" } + if (f.isOriginal) " - original, kept" else "",
                    fontSize = 11.sp,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!f.isDir) {
                Spacer(Modifier.width(8.dp))
                Text(fmt(ctx, f.size), fontSize = 12.sp, color = Muted)
            }
        }
    }
}
