@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.spywell.mycontacts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.content.Context
import android.content.ContextWrapper
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


private sealed interface Screen {
    data object ListScreen : Screen
    data object DuplicatesScreen : Screen
    data class EditScreen(val contact: Contact?, val isNew: Boolean = contact == null) : Screen
    data object Telecall : Screen
}

private fun Context.findActivity(): ComponentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun MyContactsApp(store: ContactStore, updates: UpdateController, work: WorkStore, openTasks: MutableState<Boolean>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }

    var screen by remember { mutableStateOf<Screen>(Screen.ListScreen) }
    var pendingImport by remember { mutableStateOf<List<Contact>?>(null) }
    var pendingSource by remember { mutableStateOf("") }
    var showGroups by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var showUpdateSetup by remember { mutableStateOf(false) }
    var showTheme by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { updates.check() }

    fun say(msg: String) {
        scope.launch { snack.showSnackbar(msg) }
    }

    // ---- tasks, call outcome, telecalling ----
    var autoSyncOn by remember { mutableStateOf(AutoSync.enabled(ctx)) }
    var syncAfterPermission by remember { mutableStateOf(false) }
    val syncPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (!syncAfterPermission) {
                AutoSync.setEnabled(ctx, true)
                autoSyncOn = true
            }
            AutoSync.runAsync(ctx, force = true) { n ->
                if (n >= 0) say("$n naye contacts add hue")
            }
        } else {
            say("Contacts ki permission nahi mili")
        }
    }
    var dueItems by remember { mutableStateOf<List<DueItem>?>(null) }

    fun scanSmsDue() {
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                try {
                    SmsDue.scan(LogReader.sms(ctx), LocalDate.now())
                } catch (e: Exception) {
                    null
                }
            }
            if (found == null) {
                say("SMS padh nahi paya")
            } else {
                val have = work.tasks.map { it.id }.toSet()
                val fresh = found.filter { it.id !in have }
                if (fresh.isEmpty()) {
                    say(if (found.isEmpty()) "Koi payment due SMS nahi mila" else "Sab payment due ke tasks pehle se bane hue hain")
                } else {
                    dueItems = fresh
                }
            }
        }
    }

    val smsDuePerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scanSmsDue() else say("SMS ki permission nahi mili")
    }
    var taskEdit by remember { mutableStateOf<TaskEdit?>(null) }
    var outcomeFor by remember { mutableStateOf<Person?>(null) }
    var pendingCall by remember { mutableStateOf<Person?>(null) }
    var callStart by remember { mutableStateOf(0L) }
    var showTeleStart by remember { mutableStateOf(false) }
    var queue by remember { mutableStateOf<List<Person>>(emptyList()) }
    var qIndex by remember { mutableStateOf(0) }

    LaunchedEffect(openTasks.value) {
        if (openTasks.value) {
            screen = Screen.ListScreen
            tab = 3
            openTasks.value = false
        }
    }

    fun personFor(number: String): Person {
        val key = Phones.key(number)
        val c = if (key.length >= 5) store.contacts.firstOrNull { it.keys().contains(key) } else null
        return Person(c?.name ?: Phones.clean(number), Phones.clean(number), c?.id ?: "")
    }

    fun placeCall(number: String) {
        if (number.isBlank()) return
        pendingCall = personFor(number)
        callStart = System.currentTimeMillis()
        Actions.dial(ctx, number)
    }

    // When the user comes back from the dialer, ask how the call went.
    DisposableEffect(Unit) {
        val lifecycle = ctx.findActivity()?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val p = pendingCall
                if (p != null && System.currentTimeMillis() - callStart > 3000) {
                    outcomeFor = p
                    pendingCall = null
                }
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    // ---- CSV import ----
    val csvOpen = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    } catch (e: Exception) {
                        null
                    }
                }
                if (text == null) {
                    say("File padh nahi paya")
                    return@launch
                }
                val list = Csv.toContacts(Csv.parse(text))
                if (list == null) {
                    say("CSV ke columns samajh nahi aaye")
                } else if (list.isEmpty()) {
                    say("CSV mein koi contact nahi mila")
                } else {
                    pendingSource = "CSV"
                    pendingImport = list
                }
            }
        }
    }

    // ---- VCF import ----
    val vcfOpen = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val list = withContext(Dispatchers.IO) {
                    try {
                        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes == null) {
                            null
                        } else {
                            val utf16 = bytes.size > 2 &&
                                ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                                    (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
                            Vcf.parse(String(bytes, if (utf16) Charsets.UTF_16 else Charsets.UTF_8))
                        }
                    } catch (e: Exception) {
                        null
                    }
                }
                if (list == null) {
                    say("File padh nahi paya")
                } else if (list.isEmpty()) {
                    say("VCF mein koi contact nahi mila")
                } else {
                    pendingSource = "VCF"
                    pendingImport = list
                }
            }
        }
    }

    // ---- CSV export ----
    val csvSave = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val data = Csv.export(store.contacts.toList())
            val count = store.contacts.size
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        ctx.contentResolver.openOutputStream(uri, "wt")?.use {
                            it.write(data.toByteArray(Charsets.UTF_8))
                        }
                        true
                    } catch (e: Exception) {
                        false
                    }
                }
                say(if (ok) "$count contacts export ho gaye" else "Export nahi ho paya")
            }
        }
    }

    // ---- Phone / Google contacts import ----
    fun loadDevice() {
        scope.launch {
            val list = withContext(Dispatchers.IO) {
                try {
                    DeviceContacts.read(ctx)
                } catch (e: Exception) {
                    emptyList()
                }
            }
            if (list.isEmpty()) {
                say("Phone mein koi contact nahi mila")
            } else {
                pendingSource = "Phone / Google"
                pendingImport = list
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadDevice() else say("Contacts ki permission nahi mili")
    }

    fun startDeviceImport() {
        val has = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (has) loadDevice() else permLauncher.launch(Manifest.permission.READ_CONTACTS)
    }

    Box(Modifier.fillMaxSize()) {
        when (val s = screen) {
            is Screen.EditScreen -> {
                BackHandler { screen = Screen.ListScreen }
                EditContact(
                    store = store,
                    existing = s.contact,
                    isNew = s.isNew,
                    onClose = { screen = Screen.ListScreen },
                    onCall = { placeCall(it) },
                    onWa = { Actions.whatsapp(ctx, it) },
                    work = work,
                    onNewTask = {
                        taskEdit = TaskEdit(null, s.contact?.name ?: "", s.contact?.phone ?: "", s.contact?.id ?: "")
                    },
                    onEditTask = { taskEdit = TaskEdit(it) },
                )
            }

            Screen.Telecall -> {
                BackHandler { screen = Screen.ListScreen }
                TelecallScreen(
                    queue = queue,
                    index = qIndex,
                    work = work,
                    onIndex = { qIndex = it },
                    onCall = { placeCall(it.phone) },
                    onWa = { Actions.whatsapp(ctx, it) },
                    onTask = { taskEdit = TaskEdit(null, it.name, it.phone, it.contactId) },
                    onClose = { screen = Screen.ListScreen },
                )
            }

            Screen.DuplicatesScreen -> {
                BackHandler { screen = Screen.ListScreen }
                DuplicatesScreen(
                    store = store,
                    onClose = { screen = Screen.ListScreen },
                    onMessage = { say(it) },
                )
            }

            Screen.ListScreen -> {
                BackHandler(enabled = tab != 0) { tab = 0 }
                val bar: @Composable () -> Unit = { BottomTabs(tab) { tab = it } }
                when (tab) {
                    1 -> CallsTab(
                        store = store,
                        bottomBar = bar,
                        onAdd = { screen = Screen.EditScreen(Contact(name = "", phone = it), isNew = true) },
                        onCall = { placeCall(it) },
                        onWa = { Actions.whatsapp(ctx, it) },
                        onTask = { n ->
                            val p = personFor(n)
                            taskEdit = TaskEdit(null, if (p.name == p.phone) "" else p.name, p.phone, p.contactId)
                        },
                    )

                    2 -> SmsTab(
                        store = store,
                        bottomBar = bar,
                        onAdd = { screen = Screen.EditScreen(Contact(name = "", phone = it), isNew = true) },
                        onCall = { placeCall(it) },
                        onWa = { Actions.whatsapp(ctx, it) },
                    )

                    3 -> TasksTab(
                        work = work,
                        bottomBar = bar,
                        onNew = { taskEdit = TaskEdit(null) },
                        onEdit = { taskEdit = TaskEdit(it) },
                        onCall = { placeCall(it) },
                        onWa = { Actions.whatsapp(ctx, it) },
                        onTelecall = { showTeleStart = true },
                        onSmsDue = {
                            val has = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) ==
                                PackageManager.PERMISSION_GRANTED
                            if (has) scanSmsDue() else smsDuePerm.launch(Manifest.permission.READ_SMS)
                        },
                    )

                    else -> ListContent(
                bottomBar = bar,
                store = store,
                onAdd = { screen = Screen.EditScreen(null) },
                onOpen = { screen = Screen.EditScreen(it) },
                onCall = { placeCall(it) },
                onWa = { Actions.whatsapp(ctx, it) },
                onCsvImport = { csvOpen.launch(arrayOf("*/*")) },
                onVcfImport = { vcfOpen.launch(arrayOf("*/*")) },
                onCsvExport = {
                    val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    csvSave.launch("MyContacts-$stamp.csv")
                },
                onDeviceImport = { startDeviceImport() },
                onGroups = { showGroups = true },
                onDuplicates = { screen = Screen.DuplicatesScreen },
                forceUpdateOn = true,
                autoSyncOn = autoSyncOn,
                onAutoSyncToggle = {
                    if (autoSyncOn) {
                        AutoSync.setEnabled(ctx, false)
                        autoSyncOn = false
                        say("Roz auto-import band")
                    } else if (!AutoSync.hasPermission(ctx)) {
                        syncAfterPermission = false
                        syncPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                    } else {
                        AutoSync.setEnabled(ctx, true)
                        autoSyncOn = true
                        say("Roz auto-import chalu: har din phone ke naye contacts is list mein aayenge")
                        AutoSync.runAsync(ctx, force = true) { n ->
                            if (n >= 0) say("$n naye contacts add hue")
                        }
                    }
                },
                onSyncNow = {
                    if (!AutoSync.hasPermission(ctx)) {
                        syncAfterPermission = true
                        syncPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                    } else {
                        AutoSync.runAsync(ctx, force = true) { n ->
                            say(if (n >= 0) "$n naye contacts add hue" else "Sync nahi ho paya")
                        }
                    }
                },
                onUpdateSetup = {
                    scope.launch {
                        updates.check()
                        say(updates.message.ifEmpty { "Check ho gaya" })
                    }
                },
                onTheme = { showTheme = true },
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snack,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 96.dp),
        )

        UpdateScreen(updates)
    }

    if (showGroups) {
        GroupsDialog(store = store, onDismiss = { showGroups = false })
    }

    if (showTheme) {
        ThemeDialog(onDismiss = { showTheme = false })
    }

    if (showUpdateSetup) {
        UpdateSetupDialog(updates, onDismiss = { showUpdateSetup = false })
    }

    dueItems?.let { items ->
        SmsDueDialog(
            items = items,
            onDismiss = { dueItems = null },
            onCreate = { chosen ->
                val now = System.currentTimeMillis()
                chosen.forEach { d ->
                    val dayBefore = millisOf(d.due.minusDays(1), LocalTime.of(10, 0))
                    val onDay = millisOf(d.due, LocalTime.of(10, 0))
                    val at = when {
                        dayBefore > now -> dayBefore
                        onDay > now -> onDay
                        else -> now + 60_000L
                    }
                    work.saveTask(
                        Task(
                            id = d.id,
                            name = d.sender,
                            title = "Payment due " + SmsDue.dateLabel(d.due),
                            note = "SMS: " + d.snippet,
                            dueAt = at,
                            kind = if (d.amount.isNotEmpty()) KIND_COMMIT else KIND_TASK,
                            amount = d.amount,
                        )
                    )
                }
                dueItems = null
                say("${chosen.size} payment tasks ban gaye")
            },
        )
    }

    taskEdit?.let { te ->
        TaskDialog(
            edit = te,
            contacts = store.contacts.toList(),
            onSave = {
                work.saveTask(it)
                taskEdit = null
                say("Task save ho gaya — reminder lag gaya")
            },
            onDelete = te.task?.let { t ->
                {
                    work.deleteTask(t.id)
                    taskEdit = null
                }
            },
            onDismiss = { taskEdit = null },
        )
    }

    outcomeFor?.let { p ->
        OutcomeDialog(
            person = p,
            onSave = { outcome, note, days ->
                val now = System.currentTimeMillis()
                work.addLog(
                    Interaction(contactId = p.contactId, name = p.name, phone = p.phone, at = now, outcome = outcome, note = note)
                )
                if (days > 0) {
                    work.saveTask(
                        Task(
                            contactId = p.contactId,
                            name = p.name,
                            phone = p.phone,
                            title = "Follow-up: $outcome",
                            note = note,
                            dueAt = millisOf(LocalDate.now().plusDays(days.toLong()), LocalTime.of(10, 0)),
                        )
                    )
                }
                outcomeFor = null
                if (screen is Screen.Telecall) qIndex += 1
                say(if (days > 0) "Save ho gaya, follow-up lag gaya" else "Save ho gaya")
            },
            onSkip = { outcomeFor = null },
        )
    }

    if (showTeleStart) {
        TelecallStartDialog(
            groups = store.groups.toList(),
            onDismiss = { showTeleStart = false },
            onStart = { source, skipDone ->
                showTeleStart = false
                scope.launch {
                    val people: List<Person> = if (source == SOURCE_CALLLOG) {
                        val has = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) ==
                            PackageManager.PERMISSION_GRANTED
                        if (!has) {
                            say("Pehle Calls tab mein call log ki permission do")
                            emptyList()
                        } else {
                            val entries = withContext(Dispatchers.IO) {
                                try {
                                    CallArchive.sync(ctx)
                                } catch (e: Exception) {
                                    emptyList()
                                }
                            }
                            val known = store.contacts.flatMap { it.keys() }.toSet()
                            entries
                                .filter { Phones.digits(it.number).length >= 5 }
                                .filter { (it.type == 3 || it.type == 5) || Phones.key(it.number) !in known }
                                .distinctBy { Phones.key(it.number) }
                                .take(200)
                                .map { personFor(it.number) }
                        }
                    } else {
                        store.contacts
                            .filter { it.phone.isNotBlank() && (source == SOURCE_ALL || source in it.groups) }
                            .sortedBy { it.name.lowercase() }
                            .map { Person(it.name, it.phone, it.id) }
                    }
                    val todayStart = startOfDay(LocalDate.now())
                    val doneKeys = if (skipDone) {
                        work.logs.filter { it.at >= todayStart }.map { Phones.key(it.phone) }.toSet()
                    } else {
                        emptySet()
                    }
                    val list = people.filter { Phones.key(it.phone) !in doneKeys }
                    if (list.isEmpty()) {
                        say("Is list mein koi number nahi mila")
                    } else {
                        queue = list
                        qIndex = 0
                        screen = Screen.Telecall
                    }
                }
            },
        )
    }

    pendingImport?.let { list ->
        ImportDialog(
            source = pendingSource,
            count = list.size,
            askAccount = pendingSource == "CSV" || pendingSource == "VCF",
            store = store,
            onCancel = { pendingImport = null },
            onConfirm = { group, account ->
                val r = store.importContacts(list, group, account)
                pendingImport = null
                say("${r.added} naye contacts add hue, ${r.skipped} pehle se the")
            },
        )
    }
}

@Composable
private fun GroupsDialog(store: ContactStore, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Groups") },
        text = {
            Column {
                Column(
                    Modifier
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    store.groups.forEach { g ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "$g (${store.countIn(g)})",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            IconButton(onClick = { toDelete = g }) {
                                Icon(Icons.Default.Delete, contentDescription = "$g delete")
                            }
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Naya group") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { if (store.addGroup(newName)) newName = "" }) { Text("Add") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )

    toDelete?.let { g ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Group delete karein?") },
            text = { Text("'$g' group hat jayega. Contacts delete nahi honge.") },
            confirmButton = {
                TextButton(onClick = {
                    store.deleteGroup(g)
                    toDelete = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ImportDialog(
    source: String,
    count: Int,
    askAccount: Boolean,
    store: ContactStore,
    onCancel: () -> Unit,
    onConfirm: (String?, String?) -> Unit,
) {
    var chosen by remember { mutableStateOf<String?>(null) }
    var account by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("$source se import") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$count contacts mile. Jinka number pehle se list mein hai wo dobara add nahi honge (sirf account / group jud jayega).")
                Text("Sab ko kisi group mein daalna hai? (optional)", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = chosen == null,
                        onClick = { chosen = null },
                        label = { Text("Koi nahi") },
                    )
                    store.groups.forEach { g ->
                        FilterChip(
                            selected = chosen == g,
                            onClick = { chosen = g },
                            label = { Text(g) },
                        )
                    }
                }
                if (askAccount) {
                    OutlinedTextField(
                        value = account,
                        onValueChange = { account = it },
                        label = { Text("Account / source ka naam (optional)") },
                        placeholder = { Text("jaise abc@gmail.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(chosen, account.trim().ifEmpty { null }) }) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
