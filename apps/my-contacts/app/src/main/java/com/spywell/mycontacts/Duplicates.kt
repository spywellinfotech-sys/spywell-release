@file:OptIn(ExperimentalMaterial3Api::class)

package com.spywell.mycontacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Contacts that share a phone number or an email are listed together; merge them or delete the extra copies. */
@Composable
internal fun DuplicatesScreen(store: ContactStore, onClose: () -> Unit, onMessage: (String) -> Unit) {
    val groups = store.findDuplicates()
    val extra = groups.sumOf { it.size - 1 }
    var confirm by remember { mutableStateOf(0) } // 0 = none, 1 = merge all, 2 = delete all extras
    var groupDelete by remember { mutableStateOf<List<Contact>?>(null) }

    Scaffold(
        topBar = {
            GradientHeader {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column {
                        Text(
                            "Duplicate contacts",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "${groups.size} groups · $extra extra copies",
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        },
    ) { pad ->
        if (groups.isEmpty()) {
            Box(
                Modifier.padding(pad).fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Koi duplicate nahi mila.\nSab contacts ke number / email alag hain.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(pad).fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { confirm = 1 }, modifier = Modifier.fillMaxWidth()) {
                            Text("Sab merge karo (${groups.size} groups)")
                        }
                        OutlinedButton(onClick = { confirm = 2 }, modifier = Modifier.fillMaxWidth()) {
                            Text("Extra copies delete karo ($extra contacts)")
                        }
                        Text(
                            "Merge: numbers, email, notes, groups aur accounts ek contact mein jud jate hain. " +
                                "Delete: sirf sabse poora contact (✓) rehta hai, baaki hat jate hain.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(groups) { members ->
                    val keep = store.pickBest(members)
                    DupCard(
                        members = members,
                        keep = keep,
                        onMerge = {
                            val n = store.mergeGroup(members.map { it.id })
                            onMessage("$n contacts merge ho gaye")
                        },
                        onDeleteExtras = { groupDelete = members },
                    )
                }
            }
        }
    }

    if (confirm == 1) {
        AlertDialog(
            onDismissRequest = { confirm = 0 },
            title = { Text("Sab merge karein?") },
            text = {
                Text(
                    "${groups.size} groups merge hongi aur $extra contacts kam honge. " +
                        "Pehle CSV export (backup) kar lena behtar hai."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = store.mergeAllDuplicates()
                    confirm = 0
                    onMessage("$n contacts merge ho gaye")
                }) { Text("Merge") }
            },
            dismissButton = { TextButton(onClick = { confirm = 0 }) { Text("Cancel") } },
        )
    }
    if (confirm == 2) {
        AlertDialog(
            onDismissRequest = { confirm = 0 },
            title = { Text("Extra copies delete karein?") },
            text = {
                Text(
                    "Har group mein sabse poora contact rahega, baaki $extra contacts delete honge " +
                        "(unke numbers merge nahi honge). Sirf is app ki list se hatenge. " +
                        "Pehle CSV export (backup) kar lena behtar hai."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = store.deleteAllExtras()
                    confirm = 0
                    onMessage("$n contacts delete hue")
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirm = 0 }) { Text("Cancel") } },
        )
    }
    groupDelete?.let { members ->
        AlertDialog(
            onDismissRequest = { groupDelete = null },
            title = { Text("Baaki copies delete karein?") },
            text = { Text("Sirf sabse poora contact (✓) rahega, baaki ${members.size - 1} hat jayenge.") },
            confirmButton = {
                TextButton(onClick = {
                    val n = store.deleteExtras(members.map { it.id })
                    groupDelete = null
                    onMessage("$n contacts delete hue")
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { groupDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DupCard(
    members: List<Contact>,
    keep: Contact,
    onMerge: () -> Unit,
    onDeleteExtras: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            members.forEach { c ->
                Column {
                    Text(
                        (if (c.id == keep.id) "✓ " else "") + c.name.ifEmpty { "(naam nahi)" },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val line = listOf(c.phone, c.phone2, c.email).filter { it.isNotEmpty() }.joinToString("  ·  ")
                    if (line.isNotEmpty()) {
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val tags = (c.groups + c.accounts).joinToString(" • ")
                    if (tags.isNotEmpty()) {
                        Text(
                            tags,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onMerge) { Text("Merge karo") }
                TextButton(onClick = onDeleteExtras) { Text("Baaki delete karo") }
            }
        }
    }
}
