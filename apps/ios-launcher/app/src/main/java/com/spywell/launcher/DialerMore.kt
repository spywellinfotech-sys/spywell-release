@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.spywell.launcher

import android.content.Intent
import android.provider.CallLog
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

internal val OUTCOMES_D = listOf("Interested", "Order/Deal", "Call back", "Busy", "Not reachable", "Not interested")
private val GOOD_D = setOf("Interested", "Order/Deal")

/* ============================ FOLLOW-UP TAB ============================ */

@Composable
fun FollowTab(st: DState, work: WWorkStore, resumeTick: Int, onOpen: (String, DContact?) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<WTask?>(null) }
    var creating by remember { mutableStateOf(false) }
    var day by remember { mutableStateOf<Long?>(null) }
    var showCal by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<WPerson?>(null) }
    var pendingAt by remember { mutableLongStateOf(0L) }
    var outcomeFor by remember { mutableStateOf<WPerson?>(null) }

    LaunchedEffect(resumeTick) {
        val p = pending
        if (p != null && System.currentTimeMillis() - pendingAt > 2500) { outcomeFor = p; pending = null }
    }

    fun callPerson(t: WTask) {
        if (t.phone.isBlank()) return
        pending = WPerson(t.name, t.phone, t.contactId); pendingAt = System.currentTimeMillis()
        placeCall(ctx, t.phone)
    }

    val todayStart = startOfDay(LocalDate.now())
    val todayEnd = startOfDay(LocalDate.now().plusDays(1))
    val all = work.tasks.toList()
    fun inDay(t: WTask) = day == null || dayStart(t.dueAt) == day
    val overdue = all.filter { !it.done && it.dueAt < todayStart && inDay(it) }.sortedBy { it.dueAt }
    val today = all.filter { !it.done && it.dueAt in todayStart until todayEnd && inDay(it) }.sortedBy { it.dueAt }
    val upcoming = all.filter { !it.done && it.dueAt >= todayEnd && inDay(it) }.sortedBy { it.dueAt }
    val done = all.filter { it.done && inDay(it) }.sortedByDescending { it.doneAt }.take(15)
    val marks = remember(all) { all.map { dayStart(it.dueAt) }.toSet() }

    val callsToday = st.calls.count { it.date >= todayStart }
    val interested = work.logs.count { it.at >= todayStart && it.outcome in GOOD_D }
    val doneToday = all.count { it.done && it.doneAt >= todayStart }

    Column(Modifier.fillMaxSize()) {
        DlHeader("Follow-up", onSettings) {
            Box(Modifier.size(42.dp).clickable { showCal = true }, contentAlignment = Alignment.Center) { Text("📅", fontSize = 22.sp) }
            Box(Modifier.size(42.dp).clickable { creating = true }, contentAlignment = Alignment.Center) {
                Text("+", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(DT.card).border(1.5.dp, DT.red, RoundedCornerShape(18.dp)).padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Stat("$callsToday", "Calls today")
                    Stat("$interested", "Interested")
                    Stat("$doneToday", "Tasks done")
                }
            }
            if (day != null) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📅 " + dayLabel(day!!), color = DT.deep, fontWeight = FontWeight.Bold)
                    Text("  ✕ clear", color = DT.red, modifier = Modifier.clickable { day = null }.padding(6.dp))
                }
            }
            fun section(title: String, list: List<WTask>, late: Boolean) {
                if (list.isEmpty()) return
                item { Text("$title (${list.size})", color = if (late) DT.red else DT.deep, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp)) }
                items(list, key = { it.id }) { t -> TaskCardD(t, late, work, { editing = t }, { callPerson(t) }) }
            }
            section("Overdue", overdue, true)
            section("Today", today, false)
            section("Upcoming", upcoming, false)
            section("Done", done, false)
            if (all.isEmpty()) item {
                Text("No follow-ups yet. Tap + to add one, or use \"Follow-up\" from Recents.", color = DT.sub, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
            }
        }
    }

    if (showCal) CalendarDialog("Follow-ups of a date", marks, day, { day = it; showCal = false }, { day = null; showCal = false }, { showCal = false })
    if (creating) TaskDialog(work, null, null) { creating = false }
    editing?.let { t -> TaskDialog(work, t, null) { editing = null } }
    outcomeFor?.let { p ->
        OutcomeDialogD(p, onSave = { outcome, note, days ->
            work.addLog(WLog(contactId = p.contactId, name = p.name, phone = p.phone, at = System.currentTimeMillis(), outcome = outcome, note = note))
            if (days > 0) {
                work.saveTask(WTask(contactId = p.contactId, name = p.name, phone = p.phone, title = "Follow-up call",
                    dueAt = millisOf(LocalDate.now().plusDays(days.toLong()), LocalTime.of(10, 0)), kind = KIND_FOLLOWUP))
            }
            outcomeFor = null
        }, onSkip = { outcomeFor = null })
    }
}

@Composable
private fun Stat(v: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, color = DT.red, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(label, color = DT.sub, fontSize = 12.sp)
    }
}

@Composable
private fun TaskCardD(t: WTask, late: Boolean, work: WWorkStore, onEdit: () -> Unit, onCall: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(DT.card)
            .border(1.dp, if (late) DT.red else DT.line, RoundedCornerShape(16.dp)).clickable(onClick = onEdit).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(kindLabel(t.kind).uppercase(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(DT.red).padding(horizontal = 6.dp, vertical = 2.dp))
            Spacer(Modifier.width(8.dp))
            Text(t.title.ifBlank { kindLabel(t.kind) }, color = DT.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (t.kind == KIND_COMMIT && t.amount.isNotBlank()) Text("₹${t.amount}", color = DT.deep, fontWeight = FontWeight.Bold)
        }
        val who = listOf(t.name, t.phone).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        if (who.isNotEmpty()) Text(who, color = DT.sub, fontSize = 13.sp)
        Text(dueText(t.dueAt), color = if (late && !t.done) DT.red else DT.deep, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (t.note.isNotBlank()) Text(t.note, color = DT.sub, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!t.done && t.phone.isNotBlank()) DlButton("Call", true, onCall)
            DlButton(if (t.done) "Undo" else "Done ✓", false, { work.setDone(t.id, !t.done) })
            DlButton("Delete", false, { work.deleteTask(t.id) })
        }
    }
}

@Composable
fun TaskDialog(work: WWorkStore, initial: WTask?, person: WPerson?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf(initial?.kind ?: KIND_FOLLOWUP) }
    var name by remember { mutableStateOf(initial?.name ?: person?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: person?.phone ?: "") }
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var amount by remember { mutableStateOf(initial?.amount ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    val base = initial?.dueAt?.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(zone()) }
    var date by remember { mutableStateOf(base?.toLocalDate() ?: LocalDate.now().plusDays(1)) }
    var time by remember { mutableStateOf(base?.toLocalTime()?.withSecond(0)?.withNano(0) ?: LocalTime.of(10, 0)) }
    var showCal by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onClose, containerColor = DT.bg,
        title = { Text(if (initial == null) "New ${kindLabel(kind)}" else "Edit", color = DT.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(KIND_FOLLOWUP, KIND_COMMIT, KIND_TASK).forEach { k -> DlChip(kindLabel(k), kind == k) { kind = k } }
                }
                DlField(name, { name = it }, "Name")
                DlField(phone, { phone = it }, "Phone number")
                DlField(title, { title = it }, if (kind == KIND_COMMIT) "What was promised" else "Title (e.g. call about order)")
                if (kind == KIND_COMMIT) DlField(amount, { amount = it }, "Amount ₹ (optional)")
                DlField(note, { note = it }, "Note (optional)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DlButton("📅 " + dayLabel(millisOf(date, LocalTime.MIDNIGHT)), false, { showCal = true }, Modifier.weight(1f))
                    DlButton("⏰ " + timeLabel(millisOf(date, time)), false, {
                        android.app.TimePickerDialog(ctx, { _, h, m -> time = LocalTime.of(h, m) }, time.hour, time.minute, false).show()
                    }, Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank() && phone.isBlank()) { Toast.makeText(ctx, "Add a name or number", Toast.LENGTH_SHORT).show(); return@TextButton }
                val t = WTask(
                    id = initial?.id ?: java.util.UUID.randomUUID().toString(),
                    contactId = initial?.contactId ?: person?.contactId ?: "",
                    name = name.trim(), phone = phone.trim(),
                    title = title.trim().ifBlank { kindLabel(kind) }, note = note.trim(),
                    dueAt = millisOf(date, time), kind = kind, amount = amount.trim(),
                    done = initial?.done ?: false, doneAt = initial?.doneAt ?: 0L,
                )
                work.saveTask(t)
                onClose()
            }) { Text("Save", color = DT.red, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel", color = DT.sub) } },
    )
    if (showCal) {
        CalendarDialog("Pick a date", work.tasks.map { dayStart(it.dueAt) }.toSet(), millisOf(date, LocalTime.MIDNIGHT),
            { ms -> date = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate(); showCal = false }, null, { showCal = false })
    }
}

@Composable
private fun OutcomeDialogD(person: WPerson, onSave: (String, String, Int) -> Unit, onSkip: () -> Unit) {
    var outcome by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var follow by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onSkip, containerColor = DT.bg,
        title = { Text("How did the call go?", color = DT.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(listOf(person.name, person.phone).filter { it.isNotBlank() }.distinct().joinToString(" · "), color = DT.deep, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OUTCOMES_D.forEach { o -> DlChip(o, outcome == o) { outcome = o; if (o == "Call back" && follow == 0) follow = 1 } }
                }
                DlField(note, { note = it }, "Note (optional)")
                Text("Set a follow-up?", color = DT.deep, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("No" to 0, "Tomorrow" to 1, "3 days" to 3, "1 week" to 7).forEach { (l, d) -> DlChip(l, follow == d) { follow = d } }
                }
                if (follow > 0) Text("Reminder comes at 10:00 AM.", color = DT.sub, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(enabled = outcome != null, onClick = { onSave(outcome ?: "", note.trim(), follow) }) { Text("Save", color = DT.red, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onSkip) { Text("Skip", color = DT.sub) } },
    )
}

/* ============================ CONTACT DETAILS ============================ */

@Composable
fun DetailScreen(
    number: String, contact: DContact?, st: DState, work: WWorkStore,
    onBack: () -> Unit, onOpen: (String, DContact?) -> Unit, askPerms: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // always show the freshest copy of the contact (favorite flag etc.)
    val c = contact?.let { old -> st.contacts.firstOrNull { it.id == old.id } ?: old }
    val numbers = c?.numbers?.ifEmpty { null } ?: listOf(number).filter { it.isNotBlank() }
    val keys = numbers.map { nkey(it) }.toSet()
    val name = c?.name ?: number.ifBlank { "Unknown" }
    var confirmDelete by remember { mutableStateOf(false) }
    var followFor by remember { mutableStateOf<WPerson?>(null) }
    val wa = remember { Dial.whatsappPackage(ctx) != null }
    val history = remember(st.calls, keys) { st.calls.filter { nkey(it.number) in keys }.take(40) }
    val tasks = work.tasks.filter { t -> nkey(t.phone) in keys && keys.isNotEmpty() }.sortedBy { it.dueAt }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        DlHeader("Details", null) {
            Box(Modifier.size(42.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 22.sp) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            DlAvatar(name, c?.photo, 96.dp)
            Text(name, color = DT.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            numbers.forEach { n ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(DT.card).padding(12.dp)) {
                    Text(n, color = DT.text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DlButton("Call", true, { placeCall(ctx, n) })
                        DlButton("SMS", false, { Dial.sms(ctx, n) })
                        if (wa) DlButton("WhatsApp", false, { Dial.whatsapp(ctx, n) })
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (c != null) {
                    DlButton(if (c.starred) "★ Favorite" else "☆ Favorite", c.starred, {
                        if (ContactsRepo.setStar(ctx, c.id, !c.starred)) scope.launch { st.reload(ctx) }
                        else Toast.makeText(ctx, "Allow Contacts permission", Toast.LENGTH_SHORT).show()
                    })
                    DlButton("Edit", false, { try { ctx.startActivity(ContactsRepo.editIntent(c)) } catch (e: Exception) {} })
                    DlButton("Share", false, {
                        try {
                            val uri = ContactsContract.Contacts.CONTENT_VCARD_URI.buildUpon().appendPath(c.lookup).build()
                            val i = Intent(Intent.ACTION_SEND).setType("text/x-vcard").putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(i, "Share contact").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) {
                            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, c.name + "\n" + c.numbers.joinToString("\n"))
                            ctx.startActivity(Intent.createChooser(i, "Share contact").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    })
                    DlButton("Delete", false, { confirmDelete = true })
                } else if (number.isNotBlank()) {
                    DlButton("Add contact", false, { try { ctx.startActivity(ContactsRepo.insertIntent(number)) } catch (e: Exception) {} })
                }
                if (number.isNotBlank() || numbers.isNotEmpty()) {
                    val n0 = numbers.firstOrNull() ?: number
                    if (Blocked.isBlocked(n0)) DlButton("Unblock", false, { numbers.forEach { Blocked.remove(it) } })
                    else DlButton("Block", false, { numbers.forEach { Blocked.add(it) }; Toast.makeText(ctx, "Blocked", Toast.LENGTH_SHORT).show() })
                    DlButton("Follow-up", false, { followFor = WPerson(c?.name ?: "", n0, c?.id?.toString() ?: "") })
                }
            }

            if (tasks.isNotEmpty()) {
                Text("Follow-ups", color = DT.red, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
                tasks.forEach { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DT.card).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.title.ifBlank { kindLabel(t.kind) }, color = DT.text, fontWeight = FontWeight.Bold)
                            Text(dueText(t.dueAt) + if (t.done) " · done" else "", color = DT.sub, fontSize = 12.sp)
                        }
                        DlButton(if (t.done) "Undo" else "Done ✓", false, { work.setDone(t.id, !t.done) })
                    }
                }
            }

            Text("Call history", color = DT.red, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
            if (history.isEmpty()) Text("No calls yet", color = DT.sub, modifier = Modifier.fillMaxWidth())
            var lastDay = -1L
            history.forEach { h ->
                val d = dayStart(h.date)
                if (d != lastDay) { lastDay = d; Text(dayLabel(d), color = DT.deep, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }
                Row(Modifier.fillMaxWidth()) {
                    Text(timeLabel(h.date), color = DT.sub, fontSize = 13.sp, modifier = Modifier.width(76.dp))
                    Text(when (h.type) {
                        CallLog.Calls.INCOMING_TYPE -> "Incoming"; CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                        CallLog.Calls.MISSED_TYPE -> "Missed"; CallLog.Calls.REJECTED_TYPE -> "Rejected"; else -> "Call"
                    } + (if (h.duration > 0) " · " + durLabel(h.duration) else ""), color = if (h.type == CallLog.Calls.MISSED_TYPE) DT.red else DT.text, fontSize = 13.sp)
                }
            }
        }
    }

    if (confirmDelete && c != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false }, containerColor = DT.bg,
            title = { Text("Delete ${c.name}?", color = DT.text) },
            text = { Text("This contact is removed from your phone.", color = DT.sub) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    if (ContactsRepo.delete(ctx, c)) { scope.launch { st.reload(ctx) }; onBack() }
                    else Toast.makeText(ctx, "Could not delete (allow Contacts permission)", Toast.LENGTH_LONG).show()
                }) { Text("Delete", color = DT.red) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = DT.sub) } },
        )
    }
    followFor?.let { p -> TaskDialog(work, null, p) { followFor = null } }
}

/* ============================ SETTINGS ============================ */

@Composable
private fun DlToggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DT.card).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = DT.text, modifier = Modifier.weight(1f))
        Switch(
            checked = value, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = DT.red, checkedThumbColor = Color.White, uncheckedTrackColor = DT.line, uncheckedThumbColor = DT.bg, uncheckedBorderColor = DT.red),
        )
    }
}

@Composable
private fun DlSection(t: String) { Text(t, color = DT.red, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }

@Composable
fun SettingsScreen(isDefault: Boolean, askRole: () -> Unit, onBlocked: () -> Unit, onRecordings: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val sims = remember { Sims.accounts(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    tick.let { }
    var theme by remember { mutableIntStateOf(AppTheme.savedMode(ctx)) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        DlHeader("Settings", null) {
            Box(Modifier.size(42.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 22.sp) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DlSection("Default phone app")
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DT.card).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (isDefault) "RedLine Phone is your default phone app ✓" else "RedLine Phone is not the default phone app yet. Incoming-call screen, call blocking and deleting call records need it.", color = DT.text, fontSize = 14.sp)
                if (!isDefault) {
                    DlButton("Make default", true, askRole, Modifier.fillMaxWidth())
                    Text("If Android says \"App was denied access\" (restricted settings): tap the button below, then the ⋮ menu at the top right, then \"Allow restricted settings\". Come back and tap Make default again.", color = DT.deep, fontSize = 13.sp)
                    DlButton("Open RedLine App info", false, {
                        try {
                            ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) {}
                    }, Modifier.fillMaxWidth())
                    DlButton("Open Default apps settings", false, { Dial.openDefaultAppsSettings(ctx) }, Modifier.fillMaxWidth())
                }
            }

            DlSection("Theme (launcher + dialer)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Light" to 0, "Dark" to 1, "Auto" to 2).forEach { (l, m) -> DlChip(l, theme == m) { theme = m; AppTheme.save(ctx, m) } }
            }
            Text("Light: white + red. Dark: black + red.", color = DT.sub, fontSize = 12.sp)

            DlSection("Keypad")
            DlToggle("Dial pad sound", DSet.dialSound) { DSet.dialSound = it; DSet.save() }
            DlToggle("Vibration on key press", DSet.vibrate) { DSet.vibrate = it; DSet.save() }

            DlSection("Contacts")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sort by", color = DT.text)
                DlChip("First name", !DSet.sortLast) { DSet.sortLast = false; DSet.save() }
                DlChip("Last name", DSet.sortLast) { DSet.sortLast = true; DSet.save() }
            }
            DlToggle("Show numbers under names", DSet.showNumbers) { DSet.showNumbers = it; DSet.save() }

            DlSection("Recents")
            DlToggle("Show call duration", DSet.showDuration) { DSet.showDuration = it; DSet.save() }
            DlToggle("Show SIM label", DSet.showSim) { DSet.showSim = it; DSet.save() }

            DlSection("Dual SIM")
            if (sims.size >= 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DlChip("Ask each time", DSet.defaultSim !in sims.indices) { DSet.defaultSim = -1; DSet.save(); tick++ }
                    sims.forEachIndexed { i, h -> DlChip("SIM ${i + 1} ${Sims.label(ctx, h).take(8)}", DSet.defaultSim == i) { DSet.defaultSim = i; DSet.save(); tick++ } }
                }
            } else Text("Only one SIM found (or Phone permission is off).", color = DT.sub, fontSize = 13.sp)

            DlSection("Call recording")
            val micAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) { DSet.autoRecord = true; DSet.save() } else Toast.makeText(ctx, "Microphone permission needed", Toast.LENGTH_SHORT).show()
            }
            DlToggle("Record all calls automatically", DSet.autoRecord) {
                if (!it) { DSet.autoRecord = false; DSet.save() }
                else if (CallRecorder.hasPermission(ctx)) { DSet.autoRecord = true; DSet.save() }
                else micAsk.launch(android.Manifest.permission.RECORD_AUDIO)
            }
            DlButton("Call recordings (${CallRecorder.files(ctx).size})", false, onRecordings, Modifier.fillMaxWidth())
            Text("Android may record only your own voice unless the call is on speaker. Recordings stay on this phone.", color = DT.sub, fontSize = 12.sp)

            DlSection("Blocking & privacy")
            DlButton("Blocked numbers (${Blocked.list.size})", false, onBlocked, Modifier.fillMaxWidth())
            DlToggle("Block private / unknown numbers", DSet.blockPrivate) { DSet.blockPrivate = it; DSet.save() }
            DlButton("Clear recent searches", false, { DSet.clearSearches(); Toast.makeText(ctx, "Cleared", Toast.LENGTH_SHORT).show() }, Modifier.fillMaxWidth())
            Text("Contacts, call log and follow-ups stay on this phone. RedLine Phone does not upload anything.", color = DT.sub, fontSize = 12.sp)

            DlSection("Updates")
            var auto by remember { mutableStateOf(AutoUpdate.enabled(ctx)) }
            DlToggle("Update RedLine automatically", auto) { auto = it; AutoUpdate.setEnabled(ctx, it) }
            DlButton("Check for update now", false, { AutoUpdate.check(ctx, manual = true) }, Modifier.fillMaxWidth())

            DlSection("About")
            Text("RedLine Phone v${BuildConfig.VERSION_NAME}\nDeveloped by SpyWell InfoTech", color = DT.text, fontSize = 14.sp)
        }
    }
}

@Composable
fun BlockedScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var n by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        DlHeader("Blocked numbers", null) {
            Box(Modifier.size(42.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 22.sp) }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            DlField(n, { n = it }, "Number to block", Modifier.weight(1f))
            DlButton("Block", true, {
                if (digits(n).isEmpty()) Toast.makeText(ctx, "Type a number", Toast.LENGTH_SHORT).show()
                else { Blocked.add(n); n = "" }
            })
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(horizontal = 16.dp)) {
            items(Blocked.list.toList()) { b ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(b, color = DT.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    DlButton("Unblock", false, { Blocked.remove(b) })
                }
            }
            if (Blocked.list.isEmpty()) item { Text("No blocked numbers", color = DT.sub, modifier = Modifier.padding(8.dp)) }
        }
        Text("Blocking works for incoming calls once RedLine is the default phone app.", color = DT.sub, fontSize = 12.sp, modifier = Modifier.padding(16.dp).navigationBarsPadding())
    }
}
