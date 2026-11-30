@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.spywell.launcher

import android.provider.CallLog
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/* ============================ CALENDAR ============================ */

/** Month calendar. Days that have something (calls / follow-ups) get a red dot. */
@Composable
fun CalendarDialog(
    title: String,
    marked: Set<Long>,
    selected: Long?,
    onPick: (Long) -> Unit,
    onClear: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var month by remember { mutableLongStateOf(dayStart(selected ?: System.currentTimeMillis())) }
    val cal = Calendar.getInstance().apply { timeInMillis = month; set(Calendar.DAY_OF_MONTH, 1) }
    val first = cal.get(Calendar.DAY_OF_WEEK) - 1
    val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val monthStart = dayStart(cal.timeInMillis)
    val today = dayStart(System.currentTimeMillis())
    fun shift(d: Int) {
        month = Calendar.getInstance().apply { timeInMillis = monthStart; add(Calendar.MONTH, d) }.timeInMillis
    }
    fun dayMillis(d: Int): Long = Calendar.getInstance().apply { timeInMillis = monthStart; set(Calendar.DAY_OF_MONTH, d) }.timeInMillis

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.clip(RoundedCornerShape(22.dp)).background(DT.bg).border(1.5.dp, DT.red, RoundedCornerShape(22.dp)).padding(14.dp),
        ) {
            Text(title, color = DT.deep, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clickable { shift(-1) }, contentAlignment = Alignment.Center) { Text("‹", color = DT.red, fontSize = 28.sp) }
                Text(
                    SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(monthStart)),
                    color = DT.text, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                Box(Modifier.size(44.dp).clickable { shift(1) }, contentAlignment = Alignment.Center) { Text("›", color = DT.red, fontSize = 28.sp) }
            }
            Row(Modifier.fillMaxWidth()) {
                listOf("S", "M", "T", "W", "T", "F", "S").forEach {
                    Text(it, color = DT.sub, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            for (r in 0 until 6) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until 7) {
                        val d = r * 7 + c - first + 1
                        if (d in 1..days) {
                            val ms = dayMillis(d)
                            val sel = selected != null && dayStart(selected) == ms
                            Column(
                                Modifier.weight(1f).padding(1.dp).height(40.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) DT.red else Color.Transparent)
                                    .border(if (ms == today) 1.5.dp else 0.dp, DT.red, RoundedCornerShape(10.dp))
                                    .clickable { onPick(ms) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(d.toString(), color = if (sel) Color.White else DT.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Box(Modifier.size(5.dp).clip(RoundedCornerShape(3.dp)).background(if (ms in marked) (if (sel) Color.White else DT.red) else Color.Transparent))
                            }
                        } else Spacer(Modifier.weight(1f).height(40.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onClear != null) DlButton("Clear", false, onClear, Modifier.weight(1f))
                DlButton("Today", false, { onPick(today) }, Modifier.weight(1f))
                DlButton("Close", true, onDismiss, Modifier.weight(1f))
            }
        }
    }
}

/* ============================ RECENTS ============================ */

private fun typeGlyph(t: Int) = when (t) {
    CallLog.Calls.INCOMING_TYPE -> "↙"
    CallLog.Calls.OUTGOING_TYPE -> "↗"
    CallLog.Calls.MISSED_TYPE -> "✕"
    CallLog.Calls.REJECTED_TYPE -> "⊘"
    CallLog.Calls.BLOCKED_TYPE -> "⛔"
    CallLog.Calls.VOICEMAIL_TYPE -> "✉"
    else -> "•"
}

private fun typeName(t: Int) = when (t) {
    CallLog.Calls.INCOMING_TYPE -> "Incoming"
    CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
    CallLog.Calls.MISSED_TYPE -> "Missed"
    CallLog.Calls.REJECTED_TYPE -> "Rejected"
    CallLog.Calls.BLOCKED_TYPE -> "Blocked"
    CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail"
    else -> ""
}

@Composable
fun RecentsTab(st: DState, work: WWorkStore, onOpen: (String, DContact?) -> Unit, askPerms: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var day by remember { mutableStateOf<Long?>(null) }
    var showCal by remember { mutableStateOf(false) }
    var expanded by remember { mutableLongStateOf(-1L) }
    var confirmClear by remember { mutableStateOf(false) }
    var followFor by remember { mutableStateOf<WPerson?>(null) }

    val shown = remember(st.calls, filter, query, day, st.byKey) {
        st.calls.filter { c ->
            val okType = when (filter) {
                1 -> c.type == CallLog.Calls.MISSED_TYPE
                2 -> c.type == CallLog.Calls.INCOMING_TYPE
                3 -> c.type == CallLog.Calls.OUTGOING_TYPE
                4 -> c.type == CallLog.Calls.REJECTED_TYPE || c.type == CallLog.Calls.BLOCKED_TYPE
                else -> true
            }
            val okDay = day == null || dayStart(c.date) == day
            val q = query.trim()
            val okQ = q.isEmpty() || st.nameOf(c.number, c.name).contains(q, ignoreCase = true) ||
                (digits(q).isNotEmpty() && c.number.contains(digits(q)))
            okType && okDay && okQ
        }
    }
    val grouped = remember(shown) { shown.groupBy { dayStart(it.date) } }
    val marks = remember(st.calls) { st.calls.map { dayStart(it.date) }.toSet() }

    Column(Modifier.fillMaxSize()) {
        DlHeader("Recents", onSettings) {
            Box(Modifier.size(42.dp).clickable { showCal = true }, contentAlignment = Alignment.Center) { Text("📅", fontSize = 22.sp) }
            Box(Modifier.size(42.dp).clickable { confirmClear = true }, contentAlignment = Alignment.Center) { Text("🗑", fontSize = 20.sp) }
        }
        if (!DPerm.callLog(ctx)) { PermCard("Allow Call log permission to see your recent calls.", askPerms); return@Column }

        DlField(query, { query = it }, "Search name or number", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Missed", "Incoming", "Outgoing", "Rejected").forEachIndexed { i, s -> DlChip(s, filter == i) { filter = i } }
        }
        if (day != null) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("📅 " + dayLabel(day!!) + " · " + shown.size + " call(s)", color = DT.deep, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("  ✕ clear", color = DT.red, fontSize = 13.sp, modifier = Modifier.clickable { day = null }.padding(6.dp))
            }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 12.dp)) {
            grouped.forEach { (d, list) ->
                item(key = "h$d") {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp).background(DT.card).padding(horizontal = 16.dp, vertical = 5.dp)) {
                        Text(dayLabel(d), color = DT.red, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("${list.size} call(s)", color = DT.sub, fontSize = 12.sp)
                    }
                }
                items(list, key = { it.id }) { c ->
                    val name = st.nameOf(c.number, c.name)
                    val contact = st.byKey[nkey(c.number)]
                    val missed = c.type == CallLog.Calls.MISSED_TYPE
                    val open = expanded == c.id
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().clickable { expanded = if (open) -1L else c.id }.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(if (missed) DT.red else DT.card).border(1.dp, DT.red, RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center,
                            ) { Text(typeGlyph(c.type), color = if (missed) Color.White else DT.deep, fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, color = if (missed) DT.red else DT.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val line = buildList {
                                    if (name != c.number && c.number.isNotBlank()) add(c.number)
                                    add(typeName(c.type))
                                    if (DSet.showDuration && c.duration > 0) add(durLabel(c.duration))
                                    if (DSet.showSim && c.sim != null) add(c.sim)
                                }.joinToString(" · ")
                                Text(line, color = DT.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(timeLabel(c.date), color = DT.sub, fontSize = 12.sp)
                        }
                        if (open) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (c.number.isNotBlank()) {
                                    DlButton("Call", true, { placeCall(ctx, c.number) })
                                    DlButton("SMS", false, { Dial.sms(ctx, c.number) })
                                    DlButton("Details", false, { onOpen(c.number, contact) })
                                    DlButton("Follow-up", false, { followFor = WPerson(contact?.name ?: c.name ?: "", c.number, contact?.id?.toString() ?: "") })
                                    if (contact == null) DlButton("Save", false, { try { ctx.startActivity(ContactsRepo.insertIntent(c.number)) } catch (e: Exception) {} })
                                    if (Blocked.isBlocked(c.number)) DlButton("Unblock", false, { Blocked.remove(c.number) })
                                    else DlButton("Block", false, { Blocked.add(c.number); Toast.makeText(ctx, "Blocked", Toast.LENGTH_SHORT).show() })
                                }
                                DlButton("Delete", false, {
                                    if (CallLogRepo.delete(ctx, c.id)) { expanded = -1L; scope.launch { st.reload(ctx) } }
                                    else Toast.makeText(ctx, "Set RedLine as your phone app to delete call records", Toast.LENGTH_LONG).show()
                                })
                            }
                        }
                    }
                }
            }
            if (shown.isEmpty()) item { Text("No calls to show", color = DT.sub, modifier = Modifier.padding(24.dp)) }
        }
    }

    if (showCal) {
        CalendarDialog(
            title = "Show calls of a date", marked = marks, selected = day,
            onPick = { day = it; showCal = false }, onClear = { day = null; showCal = false }, onDismiss = { showCal = false },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false }, containerColor = DT.bg,
            title = { Text("Clear all call history?", color = DT.text) },
            text = { Text("This deletes every record in Recents. It cannot be undone.", color = DT.sub) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    if (CallLogRepo.clear(ctx)) scope.launch { st.reload(ctx) }
                    else Toast.makeText(ctx, "Set RedLine as your phone app to clear history", Toast.LENGTH_LONG).show()
                }) { Text("Clear", color = DT.red) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel", color = DT.sub) } },
        )
    }
    followFor?.let { p -> TaskDialog(work, null, p) { followFor = null } }
}
