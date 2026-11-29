@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.spywell.mycontacts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ListContent(
    store: ContactStore,
    bottomBar: @Composable () -> Unit,
    onAdd: () -> Unit,
    onOpen: (Contact) -> Unit,
    onCall: (String) -> Unit,
    onWa: (String) -> Unit,
    onCsvImport: () -> Unit,
    onVcfImport: () -> Unit,
    onCsvExport: () -> Unit,
    onDeviceImport: () -> Unit,
    onGroups: () -> Unit,
    onDuplicates: () -> Unit,
    forceUpdateOn: Boolean,
    autoSyncOn: Boolean,
    onAutoSyncToggle: () -> Unit,
    onSyncNow: () -> Unit,
    onUpdateSetup: () -> Unit,
    onTheme: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var accountMenu by remember { mutableStateOf(false) }
    var accountFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showPick by remember { mutableStateOf(false) }
    var showNewGroup by remember { mutableStateOf(false) }
    var showAddMembers by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    val selecting = picked.isNotEmpty()
    BackHandler(enabled = selecting) { picked = emptySet() }

    val activeGroup = group?.takeIf { it in store.groups }
    val accountNames = store.accountNames()
    val activeAccount = accountFilter?.takeIf { it == NO_ACCOUNT || it in accountNames }
    val q = query.trim()
    val qDigits = Phones.digits(q)
    val shown = store.contacts
        .filter { c ->
            (activeGroup == null || activeGroup in c.groups) &&
                (activeAccount == null ||
                    (if (activeAccount == NO_ACCOUNT) c.accounts.isEmpty() else activeAccount in c.accounts)) &&
                (q.isEmpty() ||
                    c.name.contains(q, ignoreCase = true) ||
                    c.email.contains(q, ignoreCase = true) ||
                    c.note.contains(q, ignoreCase = true) ||
                    (qDigits.isNotEmpty() &&
                        (Phones.digits(c.phone).contains(qDigits) || Phones.digits(c.phone2).contains(qDigits))))
        }
        .sortedBy { it.name.lowercase() }
    val sections = shown
        .groupBy { c ->
            val ch = c.name.trim().firstOrNull()
            if (ch != null && ch.isLetter()) ch.uppercaseChar().toString() else "#"
        }
        .toList()
        .sortedBy { if (it.first == "#") "￿" else it.first }

    val accountLabel = when (activeAccount) {
        null -> "Account: Sab"
        NO_ACCOUNT -> "Account: Sirf app"
        else -> activeAccount
    }

    Scaffold(
        topBar = {
            if (selecting) {
                GradientHeader {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { picked = emptySet() }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel", tint = Color.White)
                        }
                        Text(
                            "${picked.size} chune",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { picked = shown.map { it.id }.toSet() }) {
                            Text("Sab", color = Color.White)
                        }
                        TextButton(onClick = { showPick = true }) {
                            Text("Group", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color.White)
                        }
                    }
                }
            } else {
                GradientHeader {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "FollowUp Manager",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "${store.contacts.size} contacts · v${BuildConfig.VERSION_NAME}",
                                color = Color.White.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 3.dp),
                            ) {
                                androidx.compose.foundation.Image(
                                    painter = androidx.compose.ui.res.painterResource(R.drawable.spywell_logo),
                                    contentDescription = "SpyWell",
                                    modifier = Modifier.size(20.dp).clip(CircleShape),
                                )
                                Text(
                                    "  Developed by SpyWell",
                                    color = Color.White.copy(alpha = 0.9f),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = Color.White)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Groups manage karo") },
                                    onClick = { menu = false; onGroups() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Duplicates dhundo / merge karo") },
                                    onClick = { menu = false; onDuplicates() },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (autoSyncOn) "Roz auto-import: ON ✓" else "Roz auto-import: OFF") },
                                    onClick = { menu = false; onAutoSyncToggle() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Abhi phone contacts sync karo") },
                                    onClick = { menu = false; onSyncNow() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Phone / Google contacts import") },
                                    onClick = { menu = false; onDeviceImport() },
                                )
                                DropdownMenuItem(
                                    text = { Text("VCF file import") },
                                    onClick = { menu = false; onVcfImport() },
                                )
                                DropdownMenuItem(
                                    text = { Text("CSV import") },
                                    onClick = { menu = false; onCsvImport() },
                                )
                                DropdownMenuItem(
                                    text = { Text("CSV export (backup)") },
                                    onClick = { menu = false; onCsvExport() },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Dikhaye gaye ${shown.size} contacts delete karo") },
                                    onClick = {
                                        menu = false
                                        picked = shown.map { it.id }.toSet()
                                        confirmDelete = shown.isNotEmpty()
                                    },
                                    enabled = shown.isNotEmpty(),
                                )
                                HorizontalDivider()
                                val adCtx = androidx.compose.ui.platform.LocalContext.current
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (com.spywell.ads.Ads.isAdFree(adCtx)) "Ad-free chal raha hai ✓ (aur 1 ghanta jodo)"
                                            else "Video dekho, 1 ghante ads band"
                                        )
                                    },
                                    onClick = {
                                        menu = false
                                        (adCtx as? android.app.Activity)?.let { act ->
                                            com.spywell.ads.Ads.showRewarded(act, BuildConfig.REWARDED_ID) {
                                                com.spywell.ads.Ads.grantAdFree(act, 60 * 60 * 1000L)
                                                android.widget.Toast.makeText(act, "Shukriya! 1 ghante ke liye ads band", android.widget.Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Theme / Rang") },
                                    onClick = { menu = false; onTheme() },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (forceUpdateOn) "Update check karo (Force update ON ✓)" else "Update check karo") },
                                    onClick = { menu = false; onUpdateSetup() },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    onClick = { menu = false },
                                    enabled = false,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SearchPill(query, { query = it }, "Naam ya number search karo")
                }
            }
        },
        floatingActionButton = {
            if (!selecting) {
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Naya contact") },
                )
            }
        },
        bottomBar = bottomBar,
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            LazyRow(
                modifier = Modifier.padding(top = 12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (accountNames.isNotEmpty()) {
                    item {
                        Box {
                            AssistChip(onClick = { accountMenu = true }, label = { Text("$accountLabel ▾") })
                            DropdownMenu(expanded = accountMenu, onDismissRequest = { accountMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Sab accounts (${store.contacts.size})") },
                                    onClick = { accountMenu = false; accountFilter = null },
                                )
                                accountNames.forEach { a ->
                                    DropdownMenuItem(
                                        text = { Text("$a (${store.countInAccount(a)})") },
                                        onClick = { accountMenu = false; accountFilter = a },
                                    )
                                }
                                if (store.contacts.any { it.accounts.isEmpty() }) {
                                    DropdownMenuItem(
                                        text = { Text("Sirf app wale") },
                                        onClick = { accountMenu = false; accountFilter = NO_ACCOUNT },
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    FilterChip(
                        selected = activeGroup == null,
                        onClick = { group = null },
                        label = { Text("Sab") },
                    )
                }
                items(store.groups.toList()) { g ->
                    FilterChip(
                        selected = activeGroup == g,
                        onClick = { group = if (activeGroup == g) null else g },
                        label = { Text("$g (${store.countIn(g)})") },
                    )
                }
                item {
                    AssistChip(onClick = { showNewGroup = true }, label = { Text("+ Naya group") })
                }
            }

            if (activeGroup != null && !selecting) {
                GroupActionsRow(
                    store = store,
                    group = activeGroup,
                    onAddMembers = { showAddMembers = true },
                    onRename = { showRename = true },
                )
            }

            if (shown.isEmpty()) {
                if (store.contacts.isEmpty()) {
                    EmptyState(onAdd = onAdd, onImport = onDeviceImport)
                } else {
                    NoResults()
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)) {
                    sections.forEach { (letter, list) ->
                        stickyHeader(key = "h-$letter") { LetterHeader(letter) }
                        items(list, key = { it.id }) { c ->
                            ContactCard(
                                c = c,
                                selecting = selecting,
                                checked = c.id in picked,
                                onOpen = {
                                    if (selecting) {
                                        picked = if (c.id in picked) picked - c.id else picked + c.id
                                    } else {
                                        onOpen(c)
                                    }
                                },
                                onLongPress = { picked = picked + c.id },
                                onCall = { onCall(c.phone) },
                                onWa = { onWa(c.phone) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPick && picked.isNotEmpty()) {
        GroupPickDialog(
            store = store,
            ids = picked,
            activeGroup = activeGroup,
            onDone = { showPick = false; picked = emptySet() },
            onDismiss = { showPick = false },
        )
    }
    if (showNewGroup) {
        NewGroupDialog(
            store = store,
            onCreated = { showNewGroup = false; group = it },
            onDismiss = { showNewGroup = false },
        )
    }
    if (showAddMembers && activeGroup != null) {
        AddMembersDialog(store, activeGroup, onDismiss = { showAddMembers = false })
    }
    if (showRename && activeGroup != null) {
        RenameGroupDialog(
            store = store,
            old = activeGroup,
            onRenamed = { showRename = false; group = it },
            onDismiss = { showRename = false },
        )
    }

    if (confirmDelete && picked.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("${picked.size} contacts delete karein?") },
            text = {
                Text(
                    "Ye sirf is app ki list se hatenge. Aapke phone ya Google account ke contacts delete nahi honge. " +
                        "Pehle CSV export (backup) kar lena behtar hai."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.deleteMany(picked)
                    picked = emptySet()
                    confirmDelete = false
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LetterHeader(letter: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 4.dp)
    ) {
        Text(
            letter,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ContactCard(
    c: Contact,
    selecting: Boolean,
    checked: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onCall: () -> Unit,
    onWa: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                Checkbox(checked = checked, onCheckedChange = { onOpen() })
            } else {
                Avatar(c.name)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    c.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (c.phone.isNotEmpty()) {
                    Text(
                        c.phone,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (c.groups.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        c.groups.take(3).forEach { Pill(it, avatarColor(it)) }
                    }
                }
            }
            if (!selecting && c.phone.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                CallCircle(onCall)
                Spacer(Modifier.width(8.dp))
                WaButton(onWa)
            }
        }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit, onImport: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "Abhi koi contact nahi hai",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Naya contact banao, ya phone / Google ke contacts yahan le aao.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Naya contact") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
            Text("Phone / Google se import")
        }
    }
}

@Composable
private fun NoResults() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Default.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text("Koi contact nahi mila", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
