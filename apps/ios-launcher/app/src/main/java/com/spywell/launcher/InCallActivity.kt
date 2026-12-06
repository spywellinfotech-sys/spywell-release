package com.spywell.launcher

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer

class InCallActivity : ComponentActivity() {

    private var prox: PowerManager.WakeLock? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        DSet.init(applicationContext)
        AppTheme.apply(this, AppTheme.savedMode(this))
        enableEdgeToEdge(
            statusBarStyle = if (DT.dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = if (DT.dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent {
            InCallScreen(onProximity = { setProximity(it) }, onFinish = { finish() }, onAddCall = {
                startActivity(Intent(this, DialerActivity::class.java))
            })
        }
    }

    private fun setProximity(on: Boolean) {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
            if (prox == null) prox = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "redline:prox")
            val w = prox ?: return
            if (on && !w.isHeld) w.acquire(60 * 60 * 1000L)
            if (!on && w.isHeld) w.release()
        } catch (e: Exception) {
        }
    }

    override fun onDestroy() {
        setProximity(false)
        super.onDestroy()
    }
}

@Composable
private fun InCallScreen(onProximity: (Boolean) -> Unit, onFinish: () -> Unit, onAddCall: () -> Unit) {
    val ctx = LocalContext.current
    val call = CallManager.primary
    var showPad by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    val audio = CallManager.audio
    val speaker = audio?.route == CallAudioState.ROUTE_SPEAKER
    val state = if (call != null) CallManager.stateOf(call) else Call.STATE_DISCONNECTED
    val active = state == Call.STATE_ACTIVE
    LaunchedEffect(active, speaker) { onProximity(active && !speaker) }

    if (call == null) {
        LaunchedEffect(Unit) { delay(600); onFinish() }
        Box(Modifier.fillMaxSize().background(DT.bg), contentAlignment = Alignment.Center) {
            Text("Call ended", color = DT.deep, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        return
    }

    val number = CallManager.numberOf(call)
    val name = remember(number) { ContactsRepo.nameFor(ctx, number) }
    val ringing = state == Call.STATE_RINGING
    val connectTime = try { call.details.connectTimeMillis } catch (e: Exception) { 0L }
    val status = when (state) {
        Call.STATE_RINGING -> "Incoming call"
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_PULLING_CALL -> "Calling…"
        Call.STATE_HOLDING -> "On hold"
        Call.STATE_ACTIVE -> if (connectTime > 0) {
            val s = ((now - connectTime) / 1000).coerceAtLeast(0)
            "%02d:%02d".format(s / 60, s % 60)
        } else "Connected"
        Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> "Call ended"
        else -> ""
    }
    val muted = audio?.isMuted == true
    val btSupported = audio != null && (audio.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0
    val onBt = audio?.route == CallAudioState.ROUTE_BLUETOOTH
    val others = CallManager.others()

    Column(
        Modifier.fillMaxSize().background(DT.bg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))
        Text("RedLine Phone", color = DT.red, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        val pulse = rememberInfiniteTransition(label = "pulse")
        val ringing0 = state == Call.STATE_RINGING
        val calling0 = state == Call.STATE_DIALING || state == Call.STATE_CONNECTING
        val anim = ringing0 || calling0
        val p1 by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "p1")
        val p2 by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, delayMillis = 600, easing = LinearEasing), RepeatMode.Restart), label = "p2")
        val p3 by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, delayMillis = 1200, easing = LinearEasing), RepeatMode.Restart), label = "p3")
        val shake by pulse.animateFloat(-6f, 6f, infiniteRepeatable(tween(120), RepeatMode.Reverse), label = "shake")
        Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
            if (anim) listOf(p1, p2, p3).forEach { p ->
                Box(
                    Modifier.size((104 + 96 * p).dp).graphicsLayer { alpha = (1f - p) * 0.55f }
                        .border(2.dp, DT.red, RoundedCornerShape((22 + 40 * p).dp)),
                )
            }
            Box(
                Modifier.size(104.dp).graphicsLayer { rotationZ = if (ringing0) shake else 0f }
                    .clip(RoundedCornerShape(22.dp)).background(DT.card).border(1.5.dp, DT.red, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    (name ?: number).firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
                    color = DT.deep, fontSize = 44.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(name ?: number.ifBlank { "Unknown" }, color = DT.text, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (name != null) Text(number, color = DT.sub, fontSize = 16.sp)
        Spacer(Modifier.height(6.dp))
        Text(status, color = DT.deep, fontSize = 18.sp, fontWeight = FontWeight.Medium)

        others.forEach { o ->
            val on = ContactsRepo.nameFor(ctx, CallManager.numberOf(o)) ?: CallManager.numberOf(o).ifBlank { "Unknown" }
            val hold = CallManager.stateOf(o) == Call.STATE_HOLDING
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(DT.card)
                    .clickable { if (hold) CallManager.hold(o, false) else if (CallManager.isRinging(o)) CallManager.answer(o) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(on, color = DT.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(if (hold) "On hold · tap to swap" else if (CallManager.isRinging(o)) "Waiting · tap to answer" else "", color = DT.deep, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.weight(1f))

        if (showPad) {
            Text(typed, color = DT.text, fontSize = 26.sp, modifier = Modifier.height(36.dp))
            listOf("123", "456", "789", "*0#").forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    r.forEach { ch ->
                        Box(
                            Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(DT.card)
                                .clickable { typed += ch; CallManager.dtmf(call, ch) },
                            contentAlignment = Alignment.Center,
                        ) { Text(ch.toString(), color = DT.deep, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (!ringing) {
            var recOn by remember { mutableStateOf(CallRecorder.recording) }
            val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) recOn = CallRecorder.start(ctx, number) else Toast.makeText(ctx, "Microphone permission needed", Toast.LENGTH_SHORT).show()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                CallBtn("\uD83C\uDFA4", if (muted) "Unmute" else "Mute", muted) { CallManager.setMuted(!muted) }
                CallBtn("\u2328", "Keypad", showPad) { showPad = !showPad }
                CallBtn("\uD83D\uDD0A", "Speaker", speaker) {
                    CallManager.setRoute(if (speaker) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
                }
                CallBtn("\u16D2", "Bluetooth", onBt) {
                    if (!btSupported) Toast.makeText(ctx, "No Bluetooth device connected", Toast.LENGTH_SHORT).show()
                    else CallManager.setRoute(if (onBt) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_BLUETOOTH)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                CallBtn("\u23F8", if (state == Call.STATE_HOLDING) "Resume" else "Hold", state == Call.STATE_HOLDING) {
                    CallManager.hold(call, state != Call.STATE_HOLDING)
                }
                CallBtn("\u2795", "Add call", false) { onAddCall() }
                CallBtn("\u23FA", if (recOn) "Stop rec" else "Record", recOn) {
                    if (recOn) { CallRecorder.stop(); recOn = false }
                    else if (!CallRecorder.hasPermission(ctx)) micAsk.launch(android.Manifest.permission.RECORD_AUDIO)
                    else {
                        recOn = CallRecorder.start(ctx, number)
                        if (!recOn) Toast.makeText(ctx, "Recording not possible on this phone", Toast.LENGTH_SHORT).show()
                    }
                }
                Spacer(Modifier.size(64.dp))
            }
            Spacer(Modifier.height(20.dp))
        }

        if (ringing) {
            Row(Modifier.fillMaxWidth().padding(bottom = 36.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                BigBtn("Decline", DT.red, outlined = true) { CallManager.reject(call) }
                BigBtn("Answer", DT.red) { CallManager.answer(call) }
            }
        } else {
            Box(Modifier.fillMaxWidth().padding(bottom = 28.dp), contentAlignment = Alignment.Center) {
                BigBtn("End", DT.red) { CallManager.hangUp(call) }
            }
        }
    }
}

@Composable
private fun CallBtn(icon: String, label: String, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                .background(if (on) DT.red else DT.card)
                .border(1.5.dp, DT.red, RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Text(icon, color = if (on) Color.White else DT.deep, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(4.dp))
        Text(label, color = DT.sub, fontSize = 12.sp)
    }
}

@Composable
private fun BigBtn(label: String, color: Color, outlined: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 130.dp, height = 60.dp).clip(RoundedCornerShape(18.dp))
            .background(if (outlined) Color.White else color).border(2.dp, color, RoundedCornerShape(18.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (outlined) color else Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}
