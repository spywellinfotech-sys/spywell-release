@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.spywell.launcher

import android.content.ClipboardManager
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

fun placeCall(ctx: Context, number: String, simIndex: Int = DSet.defaultSim) {
    Dial.call(ctx, number, Sims.accounts(ctx).getOrNull(simIndex))
}

/* ================================ KEYPAD ================================ */

private val KEYS = listOf(
    listOf("1" to "", "2" to "ABC", "3" to "DEF"),
    listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
    listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
    listOf("*" to "", "0" to "+", "#" to ""),
)

private fun toneFor(c: Char): Int = when (c) {
    '*' -> ToneGenerator.TONE_DTMF_S
    '#' -> ToneGenerator.TONE_DTMF_P
    else -> ToneGenerator.TONE_DTMF_0 + (c - '0')
}

@Composable
fun KeypadTab(st: DState, startNumber: String?, onOpen: (String, DContact?) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var number by remember { mutableStateOf("") }
    LaunchedEffect(startNumber) { if (!startNumber.isNullOrEmpty()) number = startNumber }
    val sims = remember { Sims.accounts(ctx) }
    val tone = remember { try { ToneGenerator(AudioManager.STREAM_DTMF, 80) } catch (e: Exception) { null } }
    DisposableEffect(Unit) { onDispose { tone?.release() } }

    fun press(c: Char) {
        number += c
        if (DSet.dialSound) try { tone?.startTone(toneFor(c), 120) } catch (e: Exception) {}
        if (DSet.vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    val q = digits(number)
    val matches = remember(number, st.contacts) {
        if (q.isEmpty() || number.any { it == '+' || it == '*' || it == '#' }) emptyList()
        else st.contacts.filter { ContactsRepo.matchesDigits(it, q) }.take(25)
    }

    Column(Modifier.fillMaxSize()) {
        DlHeader("Keypad", onSettings)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (matches.isNotEmpty()) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(matches) { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable { number = c.numbers.first() }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DlAvatar(c.name, c.photo, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.name, color = DT.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(c.numbers.first(), color = DT.sub, fontSize = 13.sp)
                            }
                            DlButton("Call", false, { placeCall(ctx, c.numbers.first()) })
                        }
                    }
                }
            } else if (st.contacts.isEmpty() && !DPerm.contacts(ctx)) {
                Text(
                    "Allow Contacts to see name suggestions while you type.",
                    color = DT.sub, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
        }

        // number line
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).clickable {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val t = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                    val clean = t.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
                    if (clean.isNotEmpty()) number = clean
                },
                contentAlignment = Alignment.Center,
            ) { Text("Paste", color = DT.deep, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            Text(
                number, color = DT.text, fontSize = 30.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).clickable {
                    if (number.isNotEmpty()) onOpen(number, st.byKey[nkey(number)])
                },
            )
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).combinedClickable(
                    onClick = { if (number.isNotEmpty()) number = number.dropLast(1) },
                    onLongClick = { number = "" },
                ),
                contentAlignment = Alignment.Center,
            ) { Text("⌫", color = DT.deep, fontSize = 24.sp) }
        }
        if (number.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.Center) {
                Text(
                    "+ Add to contacts", color = DT.red, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                        try { ctx.startActivity(ContactsRepo.insertIntent(number)) } catch (e: Exception) {}
                    }.padding(8.dp),
                )
            }
        }

        // keys
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KEYS.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (d, letters) ->
                        Column(
                            Modifier.weight(1f).height(58.dp).clip(RoundedCornerShape(18.dp)).background(DT.card)
                                .border(1.5.dp, DT.red, RoundedCornerShape(18.dp))
                                .combinedClickable(
                                    onClick = { press(d[0]) },
                                    onLongClick = { if (d == "0") press('+') },
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(d, color = DT.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            if (letters.isNotEmpty()) Text(letters, color = DT.sub, fontSize = 9.sp)
                        }
                    }
                }
            }
        }

        // call
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (sims.size >= 2 && DSet.defaultSim !in sims.indices) {
                sims.forEachIndexed { i, h ->
                    val label = Sims.label(ctx, h).take(10)
                    DlButton("SIM ${i + 1}" + if (label.isNotBlank()) " · $label" else "", true, {
                        if (number.isNotEmpty()) placeCall(ctx, number, i)
                    }, Modifier.weight(1f))
                }
            } else {
                DlButton(
                    if (sims.size >= 2) "Call · SIM ${DSet.defaultSim + 1}" else "Call", true,
                    { if (number.isNotEmpty()) placeCall(ctx, number) else {
                        // empty: redial the last number
                        st.calls.firstOrNull { it.type == android.provider.CallLog.Calls.OUTGOING_TYPE }?.let { number = it.number }
                    } },
                    Modifier.weight(1f),
                )
            }
        }
    }
}

/* =============================== CONTACTS =============================== */

private fun lastName(n: String) = n.trim().substringAfterLast(' ')
private fun sortKey(n: String) = if (DSet.sortLast) (lastName(n) + " " + n).lowercase() else n.lowercase()
private fun letterOf(n: String): Char {
    val c = (if (DSet.sortLast) lastName(n) else n).firstOrNull()?.uppercaseChar()
    return if (c != null && c.isLetter()) c else '#'
}

@Composable
fun ContactsTab(st: DState, onOpen: (String, DContact?) -> Unit, askPerms: () -> Unit, onDups: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var showDup by remember { mutableStateOf(false) }
    val dups = remember(st.contacts) { ContactsRepo.duplicates(st.contacts) }

    val rows: List<Any> = remember(st.contacts, q, DSet.sortLast) {
        val l = st.contacts.filter { ContactsRepo.matchesText(it, q) }.sortedBy { sortKey(it.name) }
        val out = ArrayList<Any>()
        var cur: Char? = null
        l.forEach { c ->
            val ch = letterOf(c.name)
            if (ch != cur) { out.add(ch); cur = ch }
            out.add(c)
        }
        out
    }
    val letters = remember(rows) { rows.filterIsInstance<Char>() }
    val state = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        DlHeader("Contacts", onSettings) {
            Box(Modifier.size(42.dp).clickable { try { ctx.startActivity(ContactsRepo.insertIntent(null)) } catch (e: Exception) {} }, contentAlignment = Alignment.Center) {
                Text("+", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (!DPerm.contacts(ctx)) { PermCard("Allow Contacts permission to see and manage your contacts.", askPerms); return@Column }

        DlField(q, { q = it }, "Search name or number", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
        if (q.isBlank() && DSet.recentSearches.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent:", color = DT.sub, fontSize = 12.sp)
                DSet.recentSearches.take(4).forEach { s -> DlChip(s, false) { q = s } }
                Text("clear", color = DT.red, fontSize = 12.sp, modifier = Modifier.clickable { DSet.clearSearches() }.padding(6.dp))
            }
        }
        if (dups.isNotEmpty()) {
            Text(
                "${dups.size} duplicate group(s) found · tap to merge or delete", color = DT.deep, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clickable { onDups() },
            )
        }

        Row(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.weight(1f), state = state) {
                items(rows) { r ->
                    if (r is Char) {
                        Text(r.toString(), color = DT.red, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().background(DT.card).padding(horizontal = 16.dp, vertical = 4.dp))
                    } else if (r is DContact) {
                        Row(
                            Modifier.fillMaxWidth().clickable { DSet.rememberSearch(q); onOpen(r.numbers.firstOrNull() ?: "", r) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DlAvatar(r.name, r.photo, 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.name, color = DT.text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (DSet.showNumbers && r.numbers.isNotEmpty()) Text(r.numbers.first(), color = DT.sub, fontSize = 13.sp)
                            }
                            if (r.starred) Text("★", color = DT.red, fontSize = 16.sp)
                        }
                    }
                }
                if (rows.isEmpty()) item { Text("No contacts found", color = DT.sub, modifier = Modifier.padding(24.dp)) }
            }
            // A–Z index: tap or slide
            if (q.isBlank() && letters.size > 3) {
                var h by remember { mutableIntStateOf(1) }
                fun jump(y: Float) {
                    val i = ((y / h) * letters.size).toInt().coerceIn(0, letters.size - 1)
                    val pos = rows.indexOf(letters[i])
                    if (pos >= 0) scope.launch { state.scrollToItem(pos) }
                }
                Column(
                    Modifier.fillMaxHeight().width(26.dp).padding(vertical = 4.dp)
                        .onSizeChangedCompat { h = it }
                        .pointerInput(letters) { detectVerticalDragGestures(onDragStart = { jump(it.y) }) { c, _ -> jump(c.position.y) } }
                        .pointerInput(letters) { detectTapGestures { jump(it.y) } },
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { letters.forEach { Text(it.toString(), color = DT.red, fontSize = 10.sp, fontWeight = FontWeight.Bold) } }
            }
        }
    }

    if (showDup) {
        AlertDialog(
            onDismissRequest = { showDup = false },
            containerColor = DT.bg,
            title = { Text("Duplicate contacts", color = DT.text) },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(dups) { g ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(DT.card).padding(10.dp)) {
                            g.forEach { c ->
                                Text(c.name + " · " + c.numbers.joinToString(", "), color = DT.text, fontSize = 14.sp,
                                    modifier = Modifier.fillMaxWidth().clickable { showDup = false; onOpen(c.numbers.firstOrNull() ?: "", c) }.padding(vertical = 4.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDup = false }) { Text("Close", color = DT.red) } },
        )
    }
}

private fun Modifier.onSizeChangedCompat(cb: (Int) -> Unit): Modifier =
    this.onSizeChanged { cb(it.height) }

/* =============================== FAVORITES =============================== */

@Composable
fun FavoritesTab(st: DState, onOpen: (String, DContact?) -> Unit, askPerms: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val favs = remember(st.contacts) { st.contacts.filter { it.starred }.sortedBy { it.name.lowercase() } }
    var menu by remember { mutableStateOf<DContact?>(null) }
    var picking by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        DlHeader("Favorites", onSettings) {
            Box(Modifier.size(42.dp).clickable { picking = true }, contentAlignment = Alignment.Center) {
                Text("+", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (!DPerm.contacts(ctx)) { PermCard("Allow Contacts permission to see your favorites.", askPerms); return@Column }
        if (favs.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No favorites yet", color = DT.deep, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Add the people you call most for one-tap calling.", color = DT.sub, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                DlButton("Add favorite", true, { picking = true })
            }
        } else {
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(favs) { c ->
                    Column(
                        Modifier.combinedClickable(
                            onClick = { c.numbers.firstOrNull()?.let { placeCall(ctx, it) } },
                            onLongClick = { menu = c },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        DlAvatar(c.name, c.photo, 80.dp)
                        Spacer(Modifier.height(4.dp))
                        Text(c.name, color = DT.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }

    menu?.let { c ->
        AlertDialog(
            onDismissRequest = { menu = null }, containerColor = DT.bg,
            title = { Text(c.name, color = DT.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DlButton("Call", true, { menu = null; c.numbers.firstOrNull()?.let { placeCall(ctx, it) } }, Modifier.fillMaxWidth())
                    DlButton("Message", false, { menu = null; c.numbers.firstOrNull()?.let { Dial.sms(ctx, it) } }, Modifier.fillMaxWidth())
                    DlButton("Details", false, { menu = null; onOpen(c.numbers.firstOrNull() ?: "", c) }, Modifier.fillMaxWidth())
                    DlButton("Remove from favorites", false, {
                        menu = null
                        if (ContactsRepo.setStar(ctx, c.id, false)) scope.launch { st.reload(ctx) }
                        else android.widget.Toast.makeText(ctx, "Could not update (allow Contacts)", android.widget.Toast.LENGTH_SHORT).show()
                    }, Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { menu = null }) { Text("Close", color = DT.red) } },
        )
    }

    if (picking) {
        var q by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { picking = false }, containerColor = DT.bg,
            title = { Text("Add favorite", color = DT.text) },
            text = {
                Column {
                    DlField(q, { q = it }, "Search")
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(st.contacts.filter { !it.starred && ContactsRepo.matchesText(it, q) }.take(60)) { c ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    picking = false
                                    if (ContactsRepo.setStar(ctx, c.id, true)) scope.launch { st.reload(ctx) }
                                    else android.widget.Toast.makeText(ctx, "Could not update (allow Contacts)", android.widget.Toast.LENGTH_SHORT).show()
                                }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DlAvatar(c.name, c.photo, 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(c.name, color = DT.text)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Close", color = DT.red) } },
        )
    }
}
