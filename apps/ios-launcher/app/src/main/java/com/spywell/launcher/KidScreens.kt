package com.spywell.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// ---------------------------------------------------------------- helpers

private fun accessibilityOn(ctx: Context): Boolean = try {
    val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
    s.contains(ctx.packageName) && s.contains("LockService")
} catch (e: Exception) {
    false
}

private fun open(ctx: Context, i: Intent) {
    try {
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "Not available on this phone", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun KidSettingsRow(onClick: () -> Unit) {
    Text(
        "Kid mode (parental control)  ›",
        color = Th.overlayText,
        fontSize = 15.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Th.row)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    )
}

@Composable
private fun Pill(text: String, filled: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (filled) Th.chipOnText else Th.header,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) Th.chipOn else Th.row)
            .border(1.5.dp, Th.tileBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

// ---------------------------------------------------------------- PIN pad

@Composable
fun PinPad(
    title: String,
    hint: String,
    error: String?,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    Box(
        Modifier
            .fillMaxSize()
            .background(Th.overlayBg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, color = Th.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (hint.isNotEmpty()) Text(hint, color = Th.sub, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in 0 until 4) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (i < pin.length) Th.chipOn else Th.track)
                    )
                }
            }
            Text(error ?: " ", color = Th.header, fontSize = 13.sp)
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "<"))
            for (r in rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (k in r) {
                        if (k.isEmpty()) {
                            Spacer(Modifier.size(64.dp))
                        } else {
                            Box(
                                Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Th.row)
                                    .border(1.5.dp, Th.tileBorder, CircleShape)
                                    .clickable {
                                        if (k == "<") {
                                            if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                        } else if (pin.length < 4) {
                                            pin += k
                                            if (pin.length == 4) {
                                                val p = pin
                                                pin = ""
                                                onDone(p)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (k == "<") "⌫" else k, color = Th.ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            Text(
                "Cancel",
                color = Th.overlayAccent,
                fontSize = 15.sp,
                modifier = Modifier.clickable { onCancel() }.padding(12.dp),
            )
        }
    }
}

@Composable
private fun RecoveryPinCheck(onOk: () -> Unit, onCancel: () -> Unit) {
    var err by remember { mutableStateOf<String?>(null) }
    PinPad(
        title = "Recovery PIN",
        hint = "Only for when the fingerprint does not work",
        error = err,
        onDone = { p ->
            if (KidMode.lockoutLeftSec() > 0) {
                err = "Too many tries. Wait ${KidMode.lockoutLeftSec()} s"
            } else if (KidMode.tryPin(p)) {
                onOk()
            } else {
                err = if (KidMode.lockoutLeftSec() > 0) "Too many tries. Wait ${KidMode.lockoutLeftSec()} s" else "Wrong PIN"
            }
        },
        onCancel = onCancel,
    )
}

@Composable
private fun NewPinFlow(title: String, onSet: (String) -> Unit, onCancel: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    PinPad(
        title = if (first == null) title else "Enter the same PIN again",
        hint = if (first == null) "4 digits. Keep it secret from the child." else "",
        error = err,
        onDone = { p ->
            val f = first
            if (f == null) {
                first = p
                err = null
            } else if (f == p) {
                onSet(p)
            } else {
                first = null
                err = "PINs did not match. Start again."
            }
        },
        onCancel = onCancel,
    )
}

// ---------------------------------------------------------------- admin

@Composable
fun KidAdmin(state: HomeState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var changePin by remember { mutableStateOf(false) }
    val accOn = remember(tick) { accessibilityOn(ctx) }
    val bioOn = remember(tick) { Biometric.available(ctx) }
    val apps = remember(state.apps) { state.apps.filter { it.pkg != ctx.packageName } }

    if (changePin) {
        NewPinFlow("New recovery PIN", onSet = { KidMode.setPin(it); changePin = false }, onCancel = { changePin = false })
        return
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Th.overlayBg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("KID MODE", color = Th.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("Close", color = Th.overlayAccent, fontSize = 16.sp, modifier = Modifier.clickable { onClose() }.padding(8.dp))
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Kid mode shows only the allowed apps. Everything else sits in a locked folder that opens with a parent's fingerprint.",
                            color = Th.overlayText, fontSize = 13.sp,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (KidMode.enabled) "Kid mode is ON" else "Kid mode is OFF",
                                color = Th.header, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            Pill(if (KidMode.enabled) "Turn off" else "Turn on", !KidMode.enabled) {
                                if (KidMode.enabled) {
                                    KidMode.turn(false)
                                } else {
                                    if (KidMode.allowed.isEmpty()) KidMode.setAllowedAll(KidMode.defaultAllowed(ctx, state.apps))
                                    KidMode.turn(true)
                                    onClose()
                                }
                            }
                        }

                        Text("Fingerprint", color = Th.header, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (bioOn) "Ready. Only a fingerprint opens the locked folder; the phone's pattern or PIN is NOT accepted."
                            else "Not available (needs Android 9+ and an enrolled fingerprint). Until then only the recovery PIN opens the folder.",
                            color = Th.overlayText, fontSize = 13.sp,
                        )
                        Text(
                            "Keep only parents' fingerprints enrolled on this phone. A child's enrolled fingerprint would open the folder too.",
                            color = Th.sub, fontSize = 12.sp,
                        )

                        Text("Blocking other apps", color = Th.header, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (accOn) "ON: if a locked app is opened from notifications or recent apps it is closed immediately."
                            else "OFF: apps are hidden on the RedLine screen, but a child could still open them from notifications or recent apps. Turn on the RedLine Kid Lock accessibility service to block them everywhere.",
                            color = if (accOn) Th.overlayText else Th.header, fontSize = 13.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Open Accessibility", !accOn) { open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            Pill("Check again", false) { tick++ }
                        }
                        Text(
                            "If the switch is grey: App info > menu (three dots) > Allow restricted settings, then try again.",
                            color = Th.sub, fontSize = 12.sp,
                        )
                        Pill("Open RedLine App info", false) {
                            open(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                        }

                        Text("Parent session length", color = Th.header, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 10, 30, 60).forEach { m ->
                                Pill("$m min", KidMode.sessionMinutes == m) { KidMode.chooseMinutes(m) }
                            }
                        }
                        Pill("Change recovery PIN", false) { changePin = true }
                        Text("Allowed apps (shown to the child)", color = Th.header, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        Pill("Reset to basic phone apps", false) { KidMode.setAllowedAll(KidMode.defaultAllowed(ctx, state.apps)) }
                    }
                }
                items(apps, key = { it.key }) { app ->
                    val on = KidMode.isAllowed(app.pkg)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Th.row)
                            .clickable { KidMode.setAllowed(app.pkg, !on) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            bitmap = app.icon,
                            contentDescription = app.label,
                            modifier = Modifier.size(34.dp).clip(LocalIconShape.current).border(1.dp, Th.tileBorder, LocalIconShape.current),
                        )
                        Text(app.label, color = Th.overlayText, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
                        Text(if (on) "Allowed" else "Locked", color = if (on) Th.chipOnText else Th.header, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) Th.chipOn else Th.card)
                                .border(1.dp, Th.tileBorder, RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/** From Settings: first time create a recovery PIN, otherwise verify the parent first. */
@Composable
fun KidSetupFlow(state: HomeState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var stage by remember { mutableIntStateOf(if (KidMode.hasPin()) 1 else 0) }
    var recovery by remember { mutableStateOf(false) }

    when (stage) {
        0 -> NewPinFlow(
            "Set a recovery PIN",
            onSet = {
                KidMode.setPin(it)
                if (KidMode.allowed.isEmpty()) KidMode.setAllowedAll(KidMode.defaultAllowed(ctx, state.apps))
                stage = 2
            },
            onCancel = onClose,
        )
        1 -> {
            if (recovery) {
                RecoveryPinCheck(onOk = { stage = 2 }, onCancel = { recovery = false })
            } else {
                LaunchedEffect(Unit) {
                    if (Biometric.available(ctx)) {
                        Biometric.prompt(ctx, "Parent verification", "Use your fingerprint") { ok ->
                            if (ok) stage = 2 else recovery = true
                        }
                    } else {
                        recovery = true
                    }
                }
                Box(Modifier.fillMaxSize().background(Th.overlayBg), contentAlignment = Alignment.Center) {
                    Text("Waiting for fingerprint…", color = Th.sub, fontSize = 15.sp)
                }
            }
        }
        else -> KidAdmin(state, onClose)
    }
}

// ---------------------------------------------------------------- kid home

@Composable
fun KidHome(state: HomeState, homeSignal: Int) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showParent by remember { mutableStateOf(false) }
    var showLocked by remember { mutableStateOf(false) }
    var showAdmin by remember { mutableStateOf(false) }
    var showRecovery by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val sessionActive = now < KidMode.sessionUntil
    LaunchedEffect(sessionActive, homeSignal) {
        if (!sessionActive) {
            showParent = false
            showLocked = false
            showAdmin = false
        }
    }
    BackHandler {
        when {
            showAdmin -> showAdmin = false
            showLocked -> showLocked = false
            showRecovery -> showRecovery = false
            showParent -> showParent = false
            else -> Unit
        }
    }

    fun unlocked() {
        KidMode.startSession()
        showRecovery = false
        showParent = true
    }

    fun openFolder() {
        if (Biometric.available(ctx)) {
            Biometric.prompt(ctx, "Parent verification", "Use your fingerprint to open the locked folder") { ok ->
                if (ok) unlocked() else Toast.makeText(ctx, "Fingerprint not recognised", Toast.LENGTH_SHORT).show()
            }
        } else {
            showRecovery = true
        }
    }

    val allowedApps = remember(state.apps, KidMode.allowed) {
        state.apps.filter { it.pkg != ctx.packageName && KidMode.isAllowed(it.pkg) }
    }
    val lockedApps = remember(state.apps, KidMode.allowed) {
        state.apps.filter { it.pkg != ctx.packageName && !KidMode.isAllowed(it.pkg) }
    }

    Box(Modifier.fillMaxSize().background(Th.overlayBg)) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.spywell_logo),
                    contentDescription = "SpyWell",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(30.dp).width(72.dp),
                )
                Text("KIDS", color = Th.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
            }
            if (allowedApps.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No apps allowed yet. A parent can add them.", color = Th.sub, fontSize = 14.sp, textAlign = TextAlign.Center)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    gridItems(allowedApps, key = { it.key }) { app ->
                        Column(
                            Modifier.fillMaxWidth().clickable { launchApp(ctx, app) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(
                                bitmap = app.icon,
                                contentDescription = app.label,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(LocalIconShape.current)
                                    .border(2.dp, Th.tileBorder, LocalIconShape.current),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(app.label, color = Th.overlayText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            Text(
                "LOCKED FOLDER",
                color = Th.chipOnText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Th.chipOn)
                    .clickable { openFolder() }
                    .padding(vertical = 18.dp),
            )
            Text(
                "Parents only: fingerprint",
                color = Th.sub,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            Text(
                "Fingerprint not working? Recovery PIN",
                color = Th.overlayAccent,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { showRecovery = true }.padding(bottom = 14.dp, top = 6.dp),
            )
        }

        if (showParent) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Th.overlayBg)
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .pointerInput(Unit) { detectTapGestures { } },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("PARENT AREA", color = Th.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    val left = ((KidMode.sessionUntil - now) / 1000).coerceAtLeast(0)
                    Text("Unlocked for %d:%02d".format(left / 60, left % 60), color = Th.sub, fontSize = 13.sp)
                    Pill("Open locked apps", true) { showLocked = true }
                    Pill("Kid mode settings", false) { showAdmin = true }
                    Pill("Lock now", false) {
                        KidMode.lockNow()
                        showParent = false
                    }
                }
            }
        }
        if (showLocked) {
            AppOverlay(
                apps = lockedApps,
                suggestions = emptyList(),
                title = "LOCKED FOLDER",
                autoFocus = false,
                onClose = { showLocked = false },
                onLaunch = { app ->
                    KidMode.startSession()
                    launchApp(ctx, app)
                },
            )
        }
        if (showAdmin) KidAdmin(state) { showAdmin = false }
        if (showRecovery) {
            RecoveryPinCheck(onOk = { unlocked() }, onCancel = { showRecovery = false })
        }
    }
}
