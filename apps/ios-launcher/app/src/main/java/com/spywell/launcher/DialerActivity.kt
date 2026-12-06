@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.spywell.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image

/** RedLine Phone: the dialer. Keypad, Recents (date-wise), Contacts, Favorites, Follow-up. */
class DialerActivity : ComponentActivity() {

    private var permTick by mutableIntStateOf(0)
    private var resumeTick by mutableIntStateOf(0)
    private var tab by mutableIntStateOf(3)
    private var startNumber by mutableStateOf<String?>(null)
    private val state = DState()

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permTick++ }
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        permTick++
        if (!Dial.isDefaultDialer(this)) {
            android.widget.Toast.makeText(this, "Not set yet. Open Settings > Apps > Default apps > Phone app and choose RedLine.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DSet.init(applicationContext)
        AppTheme.apply(this, AppTheme.savedMode(this))
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = if (DT.dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        WReminders.ensureChannel(applicationContext)
        WReminders.scheduleDaily(applicationContext)
        val work = WWorkStore(applicationContext)
        handle(intent)
        setContent {
            DialerRoot(
                st = state, work = work, tab = tab, onTab = { tab = it },
                startNumber = startNumber, permTick = permTick, resumeTick = resumeTick,
                askPerms = { permLauncher.launch(DPerm.all()) },
                askRole = {
                    val problem = Dial.roleProblem(this)
                    val i = if (problem == null) Dial.roleIntent(this) else null
                    if (i == null) {
                        android.widget.Toast.makeText(this, problem ?: "Choose RedLine under Phone app in Default apps.", android.widget.Toast.LENGTH_LONG).show()
                        if (problem == null) Dial.openDefaultAppsSettings(this)
                    } else {
                        try { roleLauncher.launch(i) } catch (e: Exception) { Dial.openDefaultAppsSettings(this) }
                    }
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    private fun handle(i: Intent?) {
        if (i == null) return
        val d = i.data
        if ((i.action == Intent.ACTION_DIAL || i.action == Intent.ACTION_VIEW) && d != null && d.scheme == "tel") {
            startNumber = android.net.Uri.decode(d.schemeSpecificPart ?: "")
            tab = 3
        }
        val t = i.getIntExtra("tab", -1)
        if (t in 0..4) tab = t
    }
}

class DState {
    var contacts by mutableStateOf<List<DContact>>(emptyList())
    var calls by mutableStateOf<List<DCall>>(emptyList())
    var byKey by mutableStateOf<Map<String, DContact>>(emptyMap())

    suspend fun reload(ctx: android.content.Context) {
        val c = ContactsRepo.load(ctx)
        contacts = c
        // newest calls first so the screen opens fast, then the whole call log (all years)
        if (calls.isEmpty()) calls = CallLogRepo.load(ctx, 300)
        val l = CallLogRepo.load(ctx)
        calls = l
        val m = HashMap<String, DContact>()
        c.forEach { ct -> ct.numbers.forEach { n -> val k = nkey(n); if (k.isNotEmpty()) m.putIfAbsent(k, ct) } }
        byKey = m
    }

    fun nameOf(number: String, cached: String? = null): String =
        byKey[nkey(number)]?.name ?: cached ?: number.ifBlank { "Unknown" }
}

sealed class DScr {
    object Main : DScr()
    class Detail(val number: String, val contact: DContact?) : DScr()
    object Settings : DScr()
    object BlockedList : DScr()
    object Dups : DScr()
    object Recordings : DScr()
}

@Composable
fun DialerRoot(
    st: DState, work: WWorkStore, tab: Int, onTab: (Int) -> Unit, startNumber: String?,
    permTick: Int, resumeTick: Int, askPerms: () -> Unit, askRole: () -> Unit,
) {
    val ctx = LocalContext.current
    var scr by remember { mutableStateOf<DScr>(DScr.Main) }
    var skipped by remember { mutableStateOf(false) }
    val missing = remember(permTick) { DPerm.missingCore(ctx) }
    var defaultDialer by remember { mutableStateOf(Dial.isDefaultDialer(ctx)) }
    LaunchedEffect(permTick, resumeTick) {
        defaultDialer = Dial.isDefaultDialer(ctx)
        st.reload(ctx)
    }
    BackHandler(enabled = scr != DScr.Main) { scr = DScr.Main }

    Box(Modifier.fillMaxSize().background(DT.bg)) {
        if (missing && !skipped) {
            PermissionIntro(onAllow = askPerms, onSkip = { skipped = true })
            return@Box
        }
        when (val s = scr) {
            is DScr.Detail -> DetailScreen(s.number, s.contact, st, work, onBack = { scr = DScr.Main }, onOpen = { n, c -> scr = DScr.Detail(n, c) }, askPerms)
            DScr.Settings -> SettingsScreen(defaultDialer, askRole, onBlocked = { scr = DScr.BlockedList }, onRecordings = { scr = DScr.Recordings }, onBack = { scr = DScr.Main })
            DScr.BlockedList -> BlockedScreen(onBack = { scr = DScr.Settings })
            DScr.Recordings -> RecordingsScreen(onBack = { scr = DScr.Settings })
            DScr.Dups -> DuplicatesScreen(st, onBack = { scr = DScr.Main })
            DScr.Main -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    val open = { n: String, c: DContact? -> scr = DScr.Detail(n, c) }
                    when (tab) {
                        0 -> FavoritesTab(st, open, askPerms) { scr = DScr.Settings }
                        1 -> RecentsTab(st, work, open, askPerms) { scr = DScr.Settings }
                        2 -> ContactsTab(st, open, askPerms, onDups = { scr = DScr.Dups }) { scr = DScr.Settings }
                        3 -> KeypadTab(st, startNumber, open) { scr = DScr.Settings }
                        else -> FollowTab(st, work, resumeTick, open) { scr = DScr.Settings }
                    }
                }
                if (!defaultDialer && tab == 3) {
                    Row(
                        Modifier.fillMaxWidth().background(DT.card).clickable { askRole() }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Make RedLine your phone app to get incoming calls here", color = DT.deep, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("SET", color = DT.red, fontWeight = FontWeight.Bold)
                    }
                }
                NavBar(tab, onTab, FollowDot = work.tasks.any { !it.done && it.dueAt <= System.currentTimeMillis() })
            }
        }
    }
}

@Composable
private fun NavBar(tab: Int, onTab: (Int) -> Unit, FollowDot: Boolean) {
    val items = listOf("★" to "Favorites", "↺" to "Recents", "☰" to "Contacts", "⌗" to "Keypad", "✓" to "Follow-up")
    Row(
        Modifier.fillMaxWidth().background(DT.bg).border(1.dp, DT.line).navigationBarsPadding().padding(vertical = 6.dp),
    ) {
        items.forEachIndexed { i, (g, label) ->
            Column(
                Modifier.weight(1f).clickable { onTab(i) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(width = 46.dp, height = 28.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (tab == i) DT.red else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) { Text(g, color = if (tab == i) Color.White else DT.sub, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                Text(label + if (i == 4 && FollowDot) " •" else "", color = if (tab == i) DT.red else DT.sub, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun PermissionIntro(onAllow: () -> Unit, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("RedLine Phone", color = DT.red, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Allow a few permissions so the dialer can work. Nothing leaves your phone.", color = DT.text, fontSize = 16.sp)
        listOf(
            "Contacts" to "show names, favorites, create / edit / delete contacts",
            "Call log" to "show Recents and delete call records",
            "Phone" to "place and answer calls, choose SIM 1 / SIM 2",
            "Notifications" to "incoming call screen and follow-up reminders",
        ).forEach { (a, b) ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(DT.card).padding(12.dp)) {
                Text(a, color = DT.deep, fontWeight = FontWeight.Bold)
                Text(b, color = DT.sub, fontSize = 14.sp)
            }
        }
        DlButton("Allow", filled = true, onClick = onAllow, modifier = Modifier.fillMaxWidth())
        DlButton("Not now", filled = false, onClick = onSkip, modifier = Modifier.fillMaxWidth())
    }
}

/* ------------------------- shared small widgets ------------------------- */

@Composable
fun DlButton(text: String, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = DT.red) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp))
            .background(if (filled) color else Color.Transparent)
            .border(1.5.dp, color, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (filled) Color.White else color, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
}

@Composable
fun DlChip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) DT.red else DT.card)
            .border(1.dp, DT.red, RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(text, color = if (on) Color.White else DT.deep, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

@Composable
fun DlHeader(title: String, onSettings: (() -> Unit)?, extra: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(DT.deep, DT.red)))
            .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("RedLine Phone · SpyWell InfoTech", color = Color(0xFFFFCDD2), fontSize = 11.sp)
        }
        extra()
        if (onSettings != null) {
            Box(Modifier.size(42.dp).clickable(onClick = onSettings), contentAlignment = Alignment.Center) {
                Text("⚙", color = Color.White, fontSize = 22.sp)
            }
        }
    }
}

@Composable
fun DlField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, singleLine: Boolean = true) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(DT.card).border(1.dp, DT.line, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) Text(hint, color = DT.sub, fontSize = 15.sp)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = singleLine,
            textStyle = TextStyle(color = DT.text, fontSize = 15.sp),
            cursorBrush = SolidColor(DT.red), modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun DlAvatar(name: String, photo: String?, size: Dp) {
    val ctx = LocalContext.current
    val img by produceState<ImageBitmap?>(null, photo) { value = if (photo != null) Photos.get(ctx, photo) else null }
    val shape = RoundedCornerShape(size * 0.22f)
    Box(Modifier.size(size).clip(shape).background(DT.card).border(1.dp, DT.line, shape), contentAlignment = Alignment.Center) {
        val bmp = img
        if (bmp != null) Image(bitmap = bmp, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Text(name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#", color = DT.deep, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
    }
}

@Composable
fun PermCard(text: String, onAllow: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(14.dp)).background(DT.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, color = DT.text, fontSize = 15.sp)
        DlButton("Allow", true, onAllow)
    }
}
