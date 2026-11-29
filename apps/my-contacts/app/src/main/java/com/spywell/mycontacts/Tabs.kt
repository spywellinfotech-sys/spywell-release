@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.spywell.mycontacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------

@Composable
internal fun BottomTabs(tab: Int, onTab: (Int) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        NavigationBarItem(
            selected = tab == 0,
            onClick = { onTab(0) },
            icon = { Icon(Icons.Default.Person, contentDescription = null) },
            label = { Text("Contacts") },
        )
        NavigationBarItem(
            selected = tab == 1,
            onClick = { onTab(1) },
            icon = { Icon(Icons.Default.Call, contentDescription = null) },
            label = { Text("Calls") },
        )
        NavigationBarItem(
            selected = tab == 2,
            onClick = { onTab(2) },
            icon = { Icon(Icons.Default.Email, contentDescription = null) },
            label = { Text("SMS") },
        )
        NavigationBarItem(
            selected = tab == 3,
            onClick = { onTab(3) },
            icon = { Icon(Icons.Default.Check, contentDescription = null) },
            label = { Text("Tasks") },
        )
    }
}

private sealed interface DateFilter {
    data object All : DateFilter
    data object Today : DateFilter
    data object Yesterday : DateFilter
    data object Week : DateFilter
    data object Month : DateFilter
    data class On(val date: LocalDate) : DateFilter
}

private fun DateFilter.matches(d: LocalDate, today: LocalDate): Boolean = when (this) {
    DateFilter.All -> true
    DateFilter.Today -> d == today
    DateFilter.Yesterday -> d == today.minusDays(1)
    DateFilter.Week -> !d.isBefore(today.minusDays(6))
    DateFilter.Month -> !d.isBefore(today.minusDays(29))
    is DateFilter.On -> d == date
}

private fun dayOf(ms: Long): LocalDate =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayLabel(d: LocalDate, today: LocalDate): String = when (d) {
    today -> "Aaj"
    today.minusDays(1) -> "Kal"
    else -> d.format(DateTimeFormatter.ofPattern("dd MMM yyyy, EEE", Locale.getDefault()))
}

private fun hasPerm(ctx: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

private fun nameFor(names: Map<String, String>, number: String, cached: String): String =
    names[Phones.key(number)] ?: cached.ifEmpty { number.ifEmpty { "Unknown" } }

@Composable
private fun DateFilterBar(filter: DateFilter, onChange: (DateFilter) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    LazyRow(
        modifier = Modifier.padding(top = 12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            FilterChip(
                selected = filter == DateFilter.All,
                onClick = { onChange(DateFilter.All) },
                label = { Text("Sab") },
            )
        }
        item {
            FilterChip(
                selected = filter == DateFilter.Today,
                onClick = { onChange(DateFilter.Today) },
                label = { Text("Aaj") },
            )
        }
        item {
            FilterChip(
                selected = filter == DateFilter.Yesterday,
                onClick = { onChange(DateFilter.Yesterday) },
                label = { Text("Kal") },
            )
        }
        item {
            FilterChip(
                selected = filter == DateFilter.Week,
                onClick = { onChange(DateFilter.Week) },
                label = { Text("7 din") },
            )
        }
        item {
            FilterChip(
                selected = filter == DateFilter.Month,
                onClick = { onChange(DateFilter.Month) },
                label = { Text("30 din") },
            )
        }
        item {
            FilterChip(
                selected = filter is DateFilter.On,
                onClick = { picking = true },
                label = {
                    Text(
                        if (filter is DateFilter.On) {
                            filter.date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault()))
                        } else {
                            "Date chuno"
                        }
                    )
                },
            )
        }
    }
    if (picking) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        onChange(DateFilter.On(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()))
                    }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
private fun DayHeader(label: String, count: Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Text(
            "$label · $count",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun PermissionPrompt(text: String, onGrant: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Call,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onGrant) { Text("Permission do") }
        Spacer(Modifier.height(12.dp))
        Text(
            "Dialog na aaye to phone Settings > Apps > FollowUp > Permissions mein allow karo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CenterText(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TabHeader(title: String, subtitle: String, search: @Composable () -> Unit) {
    GradientHeader {
        Text(
            title,
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            subtitle,
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.labelMedium,
        )
        Spacer(Modifier.height(12.dp))
        search()
    }
}

// ---------------------------------------------------------------------------------------------
// Calls
// ---------------------------------------------------------------------------------------------

private fun callTypeLabel(type: Int): String = when (type) {
    1 -> "Aaya"
    2 -> "Gaya"
    3 -> "Missed"
    4 -> "Voicemail"
    5 -> "Reject"
    6 -> "Blocked"
    else -> "Call"
}

private fun callTypeSymbol(type: Int): String = when (type) {
    1 -> "↙"
    2 -> "↗"
    3, 5, 6 -> "✕"
    else -> "•"
}

private fun callTypeColor(type: Int): Color = when (type) {
    1 -> Color(0xFF16A34A)
    2 -> Color(0xFF2563EB)
    3, 5, 6 -> Color(0xFFDC2626)
    else -> Color(0xFF6B7280)
}

private fun durationLabel(sec: Long): String = when {
    sec <= 0 -> ""
    sec < 60 -> "${sec}s"
    sec < 3600 -> "${sec / 60}m ${sec % 60}s"
    else -> "${sec / 3600}h ${(sec % 3600) / 60}m"
}

@Composable
private fun CallTypeChips(selected: Int, onChange: (Int) -> Unit) {
    val labels = listOf("Sab calls", "Missed", "Aaye", "Gaye")
    LazyRow(
        modifier = Modifier.padding(top = 4.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(labels.indices.toList()) { i ->
            FilterChip(
                selected = selected == i,
                onClick = { onChange(i) },
                label = { Text(labels[i]) },
            )
        }
    }
}

@Composable
internal fun CallsTab(
    store: ContactStore,
    bottomBar: @Composable () -> Unit,
    onAdd: (String) -> Unit,
    onCall: (String) -> Unit,
    onWa: (String) -> Unit,
    onTask: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasPerm(ctx, Manifest.permission.READ_CALL_LOG)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var calls by remember { mutableStateOf<List<CallEntry>?>(null) }
    LaunchedEffect(granted) {
        if (granted) {
            calls = withContext(Dispatchers.IO) {
                try {
                    CallArchive.sync(ctx)
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
    }

    var query by remember { mutableStateOf("") }
    var dateFilter by remember { mutableStateOf<DateFilter>(DateFilter.All) }
    var typeFilter by remember { mutableStateOf(0) }
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    val names = store.contacts.flatMap { c -> c.keys().map { it to c.name } }.toMap()
    val today = LocalDate.now()
    val q = query.trim()
    val qDigits = Phones.digits(q)
    val wantedType = when (typeFilter) {
        1 -> 3
        2 -> 1
        3 -> 2
        else -> 0
    }
    val shown = (calls ?: emptyList()).filter { e ->
        dateFilter.matches(dayOf(e.date), today) &&
            (wantedType == 0 || e.type == wantedType) &&
            (q.isEmpty() ||
                nameFor(names, e.number, e.name).contains(q, ignoreCase = true) ||
                (qDigits.isNotEmpty() && Phones.digits(e.number).contains(qDigits)))
    }
    val grouped = shown.groupBy { dayOf(it.date) }.toList()

    Scaffold(
        topBar = {
            TabHeader(
                title = "Call Log",
                subtitle = "${shown.size} calls · v${BuildConfig.VERSION_NAME}",
            ) {
                if (granted) SearchPill(query, { query = it }, "Naam ya number search karo")
            }
        },
        bottomBar = bottomBar,
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (!granted) {
                PermissionPrompt(
                    text = "Call log dikhane ke liye Call log ki permission chahiye.",
                    onGrant = { launcher.launch(Manifest.permission.READ_CALL_LOG) },
                )
            } else {
                DateFilterBar(dateFilter) { dateFilter = it }
                CallTypeChips(typeFilter) { typeFilter = it }
                if (calls == null) {
                    CenterText("Load ho raha hai...")
                } else if (grouped.isEmpty()) {
                    CenterText("Is filter mein koi call nahi mili.")
                } else {
                    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)) {
                        grouped.forEach { (day, list) ->
                            stickyHeader(key = "call-$day") { DayHeader(dayLabel(day, today), list.size) }
                            items(list) { e ->
                                CallRow(
                                    e = e,
                                    name = nameFor(names, e.number, e.name),
                                    inContacts = names.containsKey(Phones.key(e.number)),
                                    time = timeFmt.format(Date(e.date)),
                                    onAdd = { onAdd(Phones.clean(e.number)) },
                                    onCall = { onCall(e.number) },
                                    onWa = { onWa(e.number) },
                                    onCopy = { Actions.copy(ctx, e.number) },
                                    onTask = { onTask(e.number) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallRow(
    e: CallEntry,
    name: String,
    inContacts: Boolean,
    time: String,
    onAdd: () -> Unit,
    onCall: () -> Unit,
    onWa: () -> Unit,
    onCopy: () -> Unit,
    onTask: () -> Unit,
) {
    val hasNumber = Phones.digits(e.number).length >= 3
    val color = callTypeColor(e.type)
    val missed = e.type == 3 || e.type == 5
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = hasNumber && !inContacts, onClick = onAdd),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(callTypeSymbol(e.type), color = color, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (missed) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
                Text(
                    listOfNotNull(callTypeLabel(e.type), time, durationLabel(e.duration).ifEmpty { null })
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (missed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (e.number.isNotEmpty() && name != e.number) {
                    Text(
                        e.number,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (hasNumber && !inContacts) {
                    Text(
                        "Tap: contacts mein add karo",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (hasNumber) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A84FF))
                        .clickable(onClick = onCopy),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("📋", fontSize = 15.sp)
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF59E0B))
                        .clickable(onClick = onTask),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("⏰", fontSize = 15.sp)
                }
                Spacer(Modifier.width(6.dp))
                CallCircle(onCall, size = 38.dp)
                Spacer(Modifier.width(8.dp))
                WaButton(onWa, size = 38.dp)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// SMS
// ---------------------------------------------------------------------------------------------

@Composable
internal fun SmsTab(
    store: ContactStore,
    bottomBar: @Composable () -> Unit,
    onAdd: (String) -> Unit,
    onCall: (String) -> Unit,
    onWa: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasPerm(ctx, Manifest.permission.READ_SMS)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var messages by remember { mutableStateOf<List<SmsEntry>?>(null) }
    LaunchedEffect(granted) {
        if (granted) {
            messages = withContext(Dispatchers.IO) {
                try {
                    LogReader.sms(ctx)
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
    }

    var query by remember { mutableStateOf("") }
    var dateFilter by remember { mutableStateOf<DateFilter>(DateFilter.All) }
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    val names = store.contacts.flatMap { c -> c.keys().map { it to c.name } }.toMap()
    val today = LocalDate.now()
    val q = query.trim()
    val shown = (messages ?: emptyList()).filter { e ->
        dateFilter.matches(dayOf(e.date), today) &&
            (q.isEmpty() ||
                nameFor(names, e.address, "").contains(q, ignoreCase = true) ||
                e.address.contains(q, ignoreCase = true) ||
                e.body.contains(q, ignoreCase = true))
    }
    val grouped = shown.groupBy { dayOf(it.date) }.toList()

    Scaffold(
        topBar = {
            TabHeader(
                title = "SMS",
                subtitle = "${shown.size} messages · v${BuildConfig.VERSION_NAME}",
            ) {
                if (granted) SearchPill(query, { query = it }, "Naam, number ya message search karo")
            }
        },
        bottomBar = bottomBar,
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (!granted) {
                PermissionPrompt(
                    text = "SMS dikhane ke liye SMS ki permission chahiye.",
                    onGrant = { launcher.launch(Manifest.permission.READ_SMS) },
                )
            } else {
                DateFilterBar(dateFilter) { dateFilter = it }
                if (messages == null) {
                    CenterText("Load ho raha hai...")
                } else if (grouped.isEmpty()) {
                    CenterText("Is filter mein koi SMS nahi mila.")
                } else {
                    LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)) {
                        grouped.forEach { (day, list) ->
                            stickyHeader(key = "sms-$day") { DayHeader(dayLabel(day, today), list.size) }
                            items(list) { e ->
                                SmsRow(
                                    e = e,
                                    name = nameFor(names, e.address, ""),
                                    time = timeFmt.format(Date(e.date)),
                                    onCall = { onCall(e.address) },
                                    onWa = { onWa(e.address) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmsRow(e: SmsEntry, name: String, time: String, onCall: () -> Unit, onWa: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val hasNumber = Phones.digits(e.address).length >= 7
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(shape)
            .clickable { open = !open },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Avatar(name, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    (if (e.type == 2) "Aap: " else "") + e.body,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (open) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (e.type == 2) MaterialTheme.colorScheme.primary else Color.Unspecified,
                )
            }
            if (hasNumber) {
                Spacer(Modifier.width(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CallCircle(onCall, size = 34.dp)
                    WaButton(onWa, size = 34.dp)
                }
            }
        }
    }
}
