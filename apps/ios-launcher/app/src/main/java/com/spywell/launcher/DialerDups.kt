@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.spywell.launcher

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Duplicate contacts: merge a group into one contact, or delete the extra copies. */
@Composable
fun DuplicatesScreen(st: DState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val groups = remember(st.contacts) {
        ContactsRepo.duplicates(st.contacts).map { g -> g.sortedWith(compareByDescending<DContact> { it.numbers.size }.thenBy { it.name.lowercase() }) }
    }
    val keep = remember { mutableStateMapOf<Long, Long>() }   // first contact id of group -> contact to keep
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }   // "all-delete" | "all-merge"
    var confirmGroup by remember { mutableStateOf<List<DContact>?>(null) }

    fun keptOf(g: List<DContact>): DContact = g.firstOrNull { it.id == keep[g[0].id] } ?: g[0]

    fun run(what: String, work: suspend () -> Int) {
        if (busy) return
        busy = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { work() }
            st.reload(ctx)
            busy = false
            Toast.makeText(ctx, if (n > 0) "$what: $n" else "Nothing changed. Allow Contacts permission and try again.", Toast.LENGTH_LONG).show()
        }
    }
    fun mergeGroup(g: List<DContact>): Int = if (ContactsRepo.merge(ctx, g)) g.size - 1 else 0
    fun deleteOthers(g: List<DContact>): Int { val k = keptOf(g); return g.count { it.id != k.id && ContactsRepo.delete(ctx, it) } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        DlHeader("Duplicate contacts", null) {
            Box(Modifier.size(42.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 22.sp) }
        }
        if (groups.isEmpty()) {
            Text("No duplicates found 🎉", color = DT.deep, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(24.dp))
            return@Column
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${groups.size} group(s). Merge joins copies into one contact and keeps every number. Delete removes the extra copies and keeps the one you choose.", color = DT.sub, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DlButton("Merge all", true, { confirm = "all-merge" }, Modifier.weight(1f))
                DlButton("Delete extras (all)", false, { confirm = "all-delete" }, Modifier.weight(1f))
            }
            if (busy) Text("Working…", color = DT.red, fontWeight = FontWeight.Bold)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(groups, key = { g -> g.joinToString(",") { it.id.toString() } }) { g ->
                val kept = keptOf(g)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(DT.card).border(1.dp, DT.line, RoundedCornerShape(16.dp)).padding(12.dp)) {
                    g.forEach { c ->
                        Row(Modifier.fillMaxWidth().clickable { keep[g[0].id] = c.id }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            DlAvatar(c.name, c.photo, 38.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.name, color = DT.text, fontWeight = FontWeight.Bold)
                                Text(c.numbers.joinToString(", "), color = DT.sub, fontSize = 12.sp)
                            }
                            Text(if (c.id == kept.id) "● keep" else "○", color = DT.red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DlButton("Merge", true, { run("Merged") { mergeGroup(g) } }, Modifier.weight(1f))
                        DlButton("Delete others", false, { confirmGroup = g }, Modifier.weight(1f))
                    }
                }
            }
        }
    }

    confirm?.let { which ->
        val extras = groups.sumOf { it.size - 1 }
        AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = DT.bg,
            title = { Text(if (which == "all-merge") "Merge all duplicates?" else "Delete $extras extra contacts?", color = DT.text) },
            text = { Text(if (which == "all-merge") "Each group becomes one contact with all its numbers." else "In every group one contact is kept (the one marked keep) and the rest are deleted. This cannot be undone.", color = DT.sub) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    if (which == "all-merge") run("Merged") { groups.sumOf { mergeGroup(it) } }
                    else run("Deleted") { groups.sumOf { deleteOthers(it) } }
                }) { Text(if (which == "all-merge") "Merge" else "Delete", color = DT.red, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel", color = DT.sub) } },
        )
    }
    confirmGroup?.let { g ->
        AlertDialog(
            onDismissRequest = { confirmGroup = null }, containerColor = DT.bg,
            title = { Text("Delete ${g.size - 1} contact(s)?", color = DT.text) },
            text = { Text("Keeps ${keptOf(g).name}; the others are deleted. This cannot be undone.", color = DT.sub) },
            confirmButton = { TextButton(onClick = { confirmGroup = null; run("Deleted") { deleteOthers(g) } }) { Text("Delete", color = DT.red, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { confirmGroup = null }) { Text("Cancel", color = DT.sub) } },
        )
    }
}
