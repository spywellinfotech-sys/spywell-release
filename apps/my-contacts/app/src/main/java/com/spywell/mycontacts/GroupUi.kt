package com.spywell.mycontacts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

/** Selected contacts -> pick a group (or make a new one) and add them; or take them out of the open group. */
@Composable
internal fun GroupPickDialog(
    store: ContactStore,
    ids: Set<String>,
    activeGroup: String?,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${ids.size} contacts ko group mein daalo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                store.groups.toList().forEach { g ->
                    Text(
                        "$g (${store.countIn(g)})",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val n = store.addToGroup(ids, g)
                                toast(ctx, "$n contacts '$g' mein add hue")
                                onDone()
                            }
                            .padding(vertical = 10.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Naya group") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = newName.isNotBlank(),
                        onClick = {
                            val n = store.addToGroup(ids, newName)
                            toast(ctx, "Naya group bana, $n contacts add hue")
                            onDone()
                        },
                    ) { Text("Banao") }
                }
                if (activeGroup != null) {
                    OutlinedButton(
                        onClick = {
                            val n = store.removeFromGroup(ids, activeGroup)
                            toast(ctx, "$n contacts '$activeGroup' se hat gaye")
                            onDone()
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text("'$activeGroup' se hatao") }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun NewGroupDialog(store: ContactStore, onCreated: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Naya group") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Group ka naam (jaise Buyer, Rishtedaar)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                if (store.addGroup(name)) {
                    onCreated(name.trim())
                } else {
                    toast(ctx, "Ye group pehle se hai")
                }
            }) { Text("Banao") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun RenameGroupDialog(store: ContactStore, old: String, onRenamed: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(old) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Group ka naam badlo") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                if (store.renameGroup(old, name)) onRenamed(name.trim()) else toast(ctx, "Ye naam pehle se hai")
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Tick contacts from the whole list and add them to this group in one go. */
@Composable
internal fun AddMembersDialog(store: ContactStore, group: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    val q = query.trim()
    val qd = Phones.digits(q)
    val list = store.contacts
        .filter { group !in it.groups }
        .filter {
            q.isEmpty() || it.name.contains(q, ignoreCase = true) ||
                (qd.length >= 3 && (Phones.digits(it.phone).contains(qd) || Phones.digits(it.phone2).contains(qd)))
        }
        .sortedBy { it.name.lowercase() }
        .take(150)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("'$group' mein contacts jodo") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Naam ya number search") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp),
                ) {
                    if (list.isEmpty()) Text("Koi contact nahi mila", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    list.forEach { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                chosen = if (c.id in chosen) chosen - c.id else chosen + c.id
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = c.id in chosen,
                                onCheckedChange = { chosen = if (it) chosen + c.id else chosen - c.id },
                            )
                            Column {
                                Text(c.name.ifBlank { c.phone }, fontWeight = FontWeight.SemiBold)
                                if (c.phone.isNotBlank() && c.name.isNotBlank()) {
                                    Text(c.phone, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = {
                val n = store.addToGroup(chosen, group)
                toast(ctx, "$n contacts '$group' mein add hue")
                onDismiss()
            }) { Text("${chosen.size} add karo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Shown under the chips while a group is open. */
@Composable
internal fun GroupActionsRow(
    store: ContactStore,
    group: String,
    onAddMembers: () -> Unit,
    onRename: () -> Unit,
) {
    val ctx = LocalContext.current
    Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        TextButton(onClick = onAddMembers) { Text("+ Contacts jodo") }
        TextButton(onClick = onRename) { Text("Naam badlo") }
        TextButton(onClick = {
            val numbers = store.contacts.filter { group in it.groups }.map { it.phone }.filter { it.isNotBlank() }
            if (numbers.isEmpty()) {
                toast(ctx, "Is group mein number nahi hai")
            } else {
                try {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("numbers", numbers.joinToString(", ")))
                    toast(ctx, "${numbers.size} numbers copy ho gaye")
                } catch (e: Exception) {
                    toast(ctx, "Copy nahi ho paya")
                }
            }
        }) { Text("Numbers copy") }
    }
}
