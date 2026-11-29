@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.spywell.mycontacts

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the add / edit dialog opens with. */
data class TaskEdit(
    val task: Task?,
    val name: String = "",
    val phone: String = "",
    val contactId: String = "",
)

internal val OUTCOMES = listOf("Interested", "Order/Deal", "Call back", "Busy", "Not reachable", "Not interested")
private val GOOD_OUTCOMES = setOf("Interested", "Order/Deal")

private fun dateLabel(d: LocalDate): String =
    d.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()))

private fun timeLabel(t: LocalTime): String =
    t.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault()))

private fun logTime(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(zone())
        .format(DateTimeFormatter.ofPattern("dd MMM, hh:mm a", Locale.getDefault()))

// ---------------------------------------------------------------------------------------------
// Tasks tab
// ---------------------------------------------------------------------------------------------

@Composable
internal fun TasksTab(
    work: WorkStore,
    bottomBar: @Composable () -> Unit,
    onNew: () -> Unit,
    onEdit: (Task) -> Unit,
    onCall: (String) -> Unit,
    onWa: (String) -> Unit,
    onTelecall: () -> Unit,
    onSmsDue: () -> Unit,
) {
    val ctx = LocalContext.current
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var filter by rememberSaveable { mutableStateOf(0) } // 0 aaj + late, 1 aane wale, 2 done
    val today = LocalDate.now()
    val start = startOfDay(today)
    val end = startOfDay(today.plusDays(1))

    val todayList = work.tasks.filter { !it.done && it.dueAt < end }.sortedBy { it.dueAt }
    val upcoming = work.tasks.filter { !it.done && it.dueAt >= end }.sortedBy { it.dueAt }
    val doneList = work.tasks.filter { it.done }.sortedByDescending { it.doneAt }.take(100)
    val shown = when (filter) {
        1 -> upcoming
        2 -> doneList
        else -> todayList
    }
    val late = todayList.count { it.dueAt < start }

    Scaffold(
        topBar = {
            GradientHeader {
                Text(
                    "Tasks & Follow-up",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                Text(
                    "Aaj ${todayList.size - late} · Late $late · v${BuildConfig.VERSION_NAME}",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        },
        bottomBar = bottomBar,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNew,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Naya task") },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(filter == 0, { filter = 0 }, label = { Text("Aaj (${todayList.size})") })
                FilterChip(filter == 1, { filter = 1 }, label = { Text("Aane wale (${upcoming.size})") })
                FilterChip(filter == 2, { filter = 2 }, label = { Text("Done (${doneList.size})") })
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { ReportCard(work, start, onTelecall, onSmsDue) }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            when (filter) {
                                1 -> "Aane wala koi task nahi."
                                2 -> "Abhi koi task done nahi hua."
                                else -> "Aaj koi task nahi. + se naya banao, ya call ke baad follow-up lagao."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                        )
                    }
                }
                items(shown, key = { it.id }) { t ->
                    TaskCard(
                        t = t,
                        onToggle = { work.setDone(t.id, it) },
                        onOpen = { onEdit(t) },
                        onCall = { onCall(t.phone) },
                        onWa = { onWa(t.phone) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportCard(work: WorkStore, startOfToday: Long, onTelecall: () -> Unit, onSmsDue: () -> Unit) {
    val todayLogs = work.logs.filter { it.at >= startOfToday }
    val good = todayLogs.count { it.outcome in GOOD_OUTCOMES }
    val doneToday = work.tasks.count { it.done && it.doneAt >= startOfToday }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Aaj ki report", fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat("${todayLogs.size}", "Calls")
                Stat("$good", "Interested")
                Stat("$doneToday", "Task done")
            }
            Button(onClick = onTelecall, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Call, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Telecalling mode")
            }
            OutlinedButton(onClick = onSmsDue, modifier = Modifier.fillMaxWidth()) {
                Text("SMS se payment due tasks banao")
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun TaskCard(
    t: Task,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onCall: () -> Unit,
    onWa: () -> Unit,
) {
    val isLate = !t.done && t.dueAt < System.currentTimeMillis()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = t.done, onCheckedChange = onToggle)
            Column(Modifier.weight(1f)) {
                Text(
                    t.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val who = listOf(t.name, t.phone).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                if (who.isNotEmpty()) {
                    Text(
                        who,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    dueText(t.dueAt) + if (isLate) " · LATE" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isLate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill(kindLabel(t.kind), if (t.kind == KIND_COMMIT) Color(0xFFEA580C) else Color(0xFF2563EB))
                    if (t.kind == KIND_COMMIT && t.amount.isNotBlank()) {
                        Text("₹${t.amount}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (Phones.digits(t.phone).length >= 3) {
                CallCircle(onCall, size = 36.dp)
                Spacer(Modifier.width(6.dp))
                WaButton(onWa, size = 36.dp)
                Spacer(Modifier.width(4.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Payment due dates found in SMS
// ---------------------------------------------------------------------------------------------

@Composable
internal fun SmsDueDialog(
    items: List<DueItem>,
    onCreate: (List<DueItem>) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf(items.map { it.id }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Payment due (${items.size})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "SMS se mile payment due. Jo task banana hai wo tick rakho. Reminder due date se 1 din pehle subah 10 baje aayega.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                items.forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            chosen = if (d.id in chosen) chosen - d.id else chosen + d.id
                        },
                        verticalAlignment = Alignment.Top,
                    ) {
                        Checkbox(
                            checked = d.id in chosen,
                            onCheckedChange = { chosen = if (it) chosen + d.id else chosen - d.id },
                        )
                        Column(Modifier.padding(top = 10.dp)) {
                            Text(
                                SmsDue.dateLabel(d.due) + if (d.amount.isNotEmpty()) " · ₹${d.amount}" else "",
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(d.sender, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(
                                d.snippet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = { onCreate(items.filter { it.id in chosen }) }) {
                Text("${chosen.size} task banao")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------------------------------------
// Add / edit task
// ---------------------------------------------------------------------------------------------

@Composable
internal fun TaskDialog(
    edit: TaskEdit,
    contacts: List<Contact>,
    onSave: (Task) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val existing = edit.task
    var kind by remember { mutableStateOf(existing?.kind ?: KIND_FOLLOWUP) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var amount by remember { mutableStateOf(existing?.amount ?: "") }
    var personName by remember { mutableStateOf(existing?.name ?: edit.name) }
    var personPhone by remember { mutableStateOf(existing?.phone ?: edit.phone) }
    var personId by remember { mutableStateOf(existing?.contactId ?: edit.contactId) }
    var query by remember { mutableStateOf("") }

    val initial = existing?.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone()) }
    var date by remember { mutableStateOf(initial?.toLocalDate() ?: LocalDate.now().plusDays(1)) }
    var time by remember { mutableStateOf(initial?.toLocalTime()?.withSecond(0)?.withNano(0) ?: LocalTime.of(10, 0)) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    val hasPerson = personName.isNotBlank() || personPhone.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Naya task" else "Task edit") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(KIND_FOLLOWUP, KIND_COMMIT, KIND_TASK).forEach { k ->
                        FilterChip(kind == k, { kind = k }, label = { Text(kindLabel(k)) })
                    }
                }

                if (hasPerson) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOf(personName, personPhone).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            personName = ""
                            personPhone = ""
                            personId = ""
                        }) { Text("Hatao") }
                    }
                } else {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Kis ke liye? (naam / number, optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val qDigits = Phones.digits(query)
                    val matches = if (query.isBlank()) emptyList() else contacts.filter {
                        it.name.contains(query, ignoreCase = true) ||
                            (qDigits.length >= 3 && Phones.digits(it.phone).contains(qDigits))
                    }.take(4)
                    matches.forEach { c ->
                        Text(
                            "${c.name}  ${c.phone}",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    personName = c.name
                                    personPhone = c.phone
                                    personId = c.id
                                }
                                .padding(vertical = 8.dp),
                        )
                    }
                    if (qDigits.length >= 5) {
                        Text(
                            "Is number ko use karo: ${Phones.clean(query)}",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    personName = ""
                                    personPhone = Phones.clean(query)
                                    personId = ""
                                }
                                .padding(vertical = 8.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            when (kind) {
                                KIND_COMMIT -> "Commitment (jaise: kal tak payment dega)"
                                KIND_TASK -> "Task"
                                else -> "Follow-up kis baare mein?"
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (kind == KIND_COMMIT) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount ₹ (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Kab?", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Aaj" to 0L, "Kal" to 1L, "3 din" to 3L, "1 hafta" to 7L).forEach { (label, days) ->
                        FilterChip(
                            date == LocalDate.now().plusDays(days),
                            { date = LocalDate.now().plusDays(days) },
                            label = { Text(label) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showDate = true }, modifier = Modifier.weight(1f)) {
                        Text(dateLabel(date))
                    }
                    OutlinedButton(onClick = { showTime = true }, modifier = Modifier.weight(1f)) {
                        Text(timeLabel(time))
                    }
                }
                if (existing != null && onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Ye task delete karo", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val t = (existing ?: Task()).copy(
                    contactId = personId,
                    name = personName,
                    phone = personPhone,
                    title = title.trim().ifEmpty { if (kind == KIND_COMMIT) "Commitment" else "Call karna" },
                    note = note.trim(),
                    amount = if (kind == KIND_COMMIT) amount.trim() else "",
                    kind = kind,
                    dueAt = millisOf(date, time),
                )
                onSave(t)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (showDate) {
        val st = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let {
                        date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = st) }
    }

    if (showTime) {
        val ts = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(onClick = {
                    time = LocalTime.of(ts.hour, ts.minute)
                    showTime = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancel") } },
            text = { TimePicker(state = ts) },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// After a call: outcome + optional follow-up
// ---------------------------------------------------------------------------------------------

@Composable
internal fun OutcomeDialog(
    person: Person,
    onSave: (outcome: String, note: String, followDays: Int) -> Unit,
    onSkip: () -> Unit,
) {
    var outcome by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var follow by remember { mutableStateOf(0) }

    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text("Call kaisi rahi?") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    listOf(person.name, person.phone).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OUTCOMES.forEach { o ->
                        FilterChip(
                            outcome == o,
                            {
                                outcome = o
                                if (o == "Call back" && follow == 0) follow = 1
                            },
                            label = { Text(o) },
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Follow-up lagao?", fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Nahi" to 0, "Kal" to 1, "3 din" to 3, "1 hafta" to 7).forEach { (label, days) ->
                        FilterChip(follow == days, { follow = days }, label = { Text(label) })
                    }
                }
                if (follow > 0) {
                    Text(
                        "Subah 10:00 baje reminder aayega (baad mein Tasks mein badal sakte ho).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = outcome != null, onClick = { onSave(outcome ?: "", note.trim(), follow) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onSkip) { Text("Skip") } },
    )
}

// ---------------------------------------------------------------------------------------------
// Telecalling mode
// ---------------------------------------------------------------------------------------------

internal const val SOURCE_ALL = "__all__"
internal const val SOURCE_CALLLOG = "__calllog__"

@Composable
internal fun TelecallStartDialog(
    groups: List<String>,
    onStart: (source: String, skipDone: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var source by remember { mutableStateOf(SOURCE_ALL) }
    var skipDone by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Telecalling mode") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Kinko call karni hai?")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(source == SOURCE_ALL, { source = SOURCE_ALL }, label = { Text("Sab contacts") })
                    groups.forEach { g ->
                        FilterChip(source == g, { source = g }, label = { Text(g) })
                    }
                    FilterChip(
                        source == SOURCE_CALLLOG,
                        { source = SOURCE_CALLLOG },
                        label = { Text("Call log (missed + anjaan)") },
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clickable { skipDone = !skipDone },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = skipDone, onCheckedChange = { skipDone = it })
                    Text("Jinse aaj baat ho chuki unhe chhodo")
                }
            }
        },
        confirmButton = { TextButton(onClick = { onStart(source, skipDone) }) { Text("Shuru karo") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun TelecallScreen(
    queue: List<Person>,
    index: Int,
    work: WorkStore,
    onIndex: (Int) -> Unit,
    onCall: (Person) -> Unit,
    onWa: (String) -> Unit,
    onTask: (Person) -> Unit,
    onClose: () -> Unit,
) {
    val finished = index >= queue.size
    Scaffold(
        topBar = {
            GradientHeader {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column {
                        Text(
                            "Telecalling",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (finished) "Queue khatam" else "${index + 1} / ${queue.size}",
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LinearProgressIndicator(
                progress = { if (queue.isEmpty()) 1f else (index.coerceAtMost(queue.size)).toFloat() / queue.size },
                modifier = Modifier.fillMaxWidth(),
            )
            if (finished) {
                val start = startOfDay(LocalDate.now())
                val todayLogs = work.logs.filter { it.at >= start }
                Spacer(Modifier.height(24.dp))
                Text("Shabaash! Queue poori ho gayi.", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Aaj: ${todayLogs.size} calls · ${todayLogs.count { it.outcome in GOOD_OUTCOMES }} interested",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onClose) { Text("Wapas jao") }
                OutlinedButton(onClick = { onIndex(0) }) { Text("Shuru se dekho") }
            } else {
                val p = queue[index]
                val last = work.logsFor(p.contactId, p.phone).firstOrNull()
                val pending = work.tasks.filter {
                    !it.done && sameWho(p.contactId, p.phone, it.contactId, it.phone)
                }.sortedBy { it.dueAt }
                Avatar(p.name.ifBlank { p.phone }, size = 88.dp)
                Text(
                    p.name.ifBlank { p.phone },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                if (p.name.isNotBlank()) {
                    Text(p.phone, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (last != null) {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("Pichli baar", style = MaterialTheme.typography.labelMedium)
                            Text(
                                "${logTime(last.at)} · ${last.outcome}" +
                                    if (last.note.isNotBlank()) "\n${last.note}" else "",
                            )
                        }
                    }
                }
                pending.take(2).forEach { t ->
                    Text(
                        "⏰ ${kindLabel(t.kind)}: ${t.title} (${dueText(t.dueAt)})",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(
                    onClick = { onCall(p) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    enabled = Phones.digits(p.phone).length >= 3,
                ) {
                    Icon(Icons.Default.Call, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Call karo", style = MaterialTheme.typography.titleMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { onWa(p.phone) }, modifier = Modifier.weight(1f)) { Text("WhatsApp") }
                    OutlinedButton(onClick = { onTask(p) }, modifier = Modifier.weight(1f)) { Text("Follow-up / Task") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onIndex((index - 1).coerceAtLeast(0)) },
                        enabled = index > 0,
                        modifier = Modifier.weight(1f),
                    ) { Text("← Peeche") }
                    OutlinedButton(onClick = { onIndex(index + 1) }, modifier = Modifier.weight(1f)) { Text("Skip →") }
                }
                Text(
                    "Call ke baad app me wapas aate hi result poochega, phir agla number aa jayega.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Contact detail: tasks and call history
// ---------------------------------------------------------------------------------------------

@Composable
internal fun ContactWork(
    contact: Contact,
    work: WorkStore,
    onNewTask: () -> Unit,
    onEditTask: (Task) -> Unit,
) {
    val pending = work.tasksFor(contact).filter { !it.done }.sortedBy { it.dueAt }
    val logs = work.logsFor(contact).take(6)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Follow-up & History", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onNewTask) { Text("+ Task") }
            }
            if (pending.isEmpty() && logs.isEmpty()) {
                Text(
                    "Abhi koi follow-up ya call history nahi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            pending.forEach { t ->
                val isLate = t.dueAt < System.currentTimeMillis()
                Text(
                    "⏰ ${kindLabel(t.kind)}: ${t.title} — ${dueText(t.dueAt)}" +
                        if (t.kind == KIND_COMMIT && t.amount.isNotBlank()) " · ₹${t.amount}" else "",
                    color = if (isLate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().clickable { onEditTask(t) }.padding(vertical = 4.dp),
                )
            }
            logs.forEach { l ->
                Text(
                    "${logTime(l.at)} · ${l.outcome}" + if (l.note.isNotBlank()) " — ${l.note}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
