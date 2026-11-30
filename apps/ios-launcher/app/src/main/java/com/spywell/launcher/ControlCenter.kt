package com.spywell.launcher

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Invisible strip on the right screen edge: drag left to open the Control Centre. */
@Composable
fun ControlEdgeHandle(modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Box(
        modifier
            .width(18.dp)
            .fillMaxHeight(0.45f)
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        total += dx
                        if (total < -40.dp.toPx()) {
                            total = 0f
                            onOpen()
                        }
                    },
                )
            }
    )
}

internal fun openSettings(ctx: Context, action: String, panel: String? = null) {
    val actions = listOfNotNull(if (Build.VERSION.SDK_INT >= 29) panel else null, action)
    for (a in actions) {
        try {
            ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) {
        }
    }
}

private fun startSafe2(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        android.widget.Toast.makeText(ctx, "Not available on this phone", android.widget.Toast.LENGTH_SHORT).show()
    }
}

private class Cc(val title: String, val hint: String, val on: Boolean, val action: () -> Unit)

@Composable
private fun CcTile(c: Cc, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .height(72.dp)
            .clip(shape)
            .background(if (c.on) Th.chipOn else Th.row)
            .border(1.5.dp, Th.tileBorder, shape)
            .clickable(onClick = c.action)
            .padding(12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            c.title,
            color = if (c.on) Th.chipOnText else Th.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(c.hint, color = if (c.on) Th.chipOnText else Th.sub, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
fun ControlCenter(visible: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val cam = remember { ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager }
    val nm = remember { ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    val torchId = remember {
        try {
            cam.cameraIdList.firstOrNull {
                cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) {
            null
        }
    }
    var torchOn by remember { mutableStateOf(false) }
    var vol by remember { mutableFloatStateOf(0f) }
    var bright by remember { mutableFloatStateOf(0.5f) }
    var refresh by remember { mutableIntStateOf(0) }
    val canWrite = remember(visible, refresh) {
        try { Settings.System.canWrite(ctx) } catch (e: Exception) { false }
    }

    DisposableEffect(visible) {
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == torchId) torchOn = enabled
            }
        }
        try {
            cam.registerTorchCallback(cb, null)
        } catch (e: Exception) {
        }
        if (visible) {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            vol = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
            try {
                bright = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
            } catch (e: Exception) {
            }
            refresh++
        }
        onDispose {
            try {
                cam.unregisterTorchCallback(cb)
            } catch (e: Exception) {
            }
        }
    }

    // Read the real system state each time the panel opens or a tile is tapped
    val wifiOn = remember(visible, refresh) {
        try {
            (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled
        } catch (e: Exception) { false }
    }
    val airplane = remember(visible, refresh) {
        try { Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1 } catch (e: Exception) { false }
    }
    val rotate = remember(visible, refresh) {
        try { Settings.System.getInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1 } catch (e: Exception) { false }
    }
    val dnd = remember(visible, refresh) {
        try { nm.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN } } catch (e: Exception) { false }
    }
    val saver = remember(visible, refresh) {
        try { (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode } catch (e: Exception) { false }
    }
    val location = remember(visible, refresh) {
        try {
            if (Build.VERSION.SDK_INT >= 28) (ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled else false
        } catch (e: Exception) { false }
    }
    val ringMode = remember(visible, refresh) { audio.ringerMode }

    fun allowWrite() {
        startSafe2(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }

    val tiles = listOf(
        Cc("Wi-Fi", if (wifiOn) "On" else "Off", wifiOn) {
            openSettings(ctx, Settings.ACTION_WIFI_SETTINGS, "android.settings.panel.action.INTERNET_CONNECTIVITY"); refresh++
        },
        Cc("Mobile data", "Open", false) {
            openSettings(ctx, Settings.ACTION_DATA_ROAMING_SETTINGS, "android.settings.panel.action.INTERNET_CONNECTIVITY")
        },
        Cc("Bluetooth", "Open", false) { openSettings(ctx, Settings.ACTION_BLUETOOTH_SETTINGS) },
        Cc("Airplane", if (airplane) "On" else "Off", airplane) { openSettings(ctx, Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
        Cc("Torch", if (torchId == null) "No flash" else if (torchOn) "On" else "Off", torchOn) {
            if (torchId != null) {
                try { cam.setTorchMode(torchId, !torchOn) } catch (e: Exception) { }
            }
        },
        Cc(
            "Sound",
            when (ringMode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                else -> "Ring"
            },
            ringMode == AudioManager.RINGER_MODE_NORMAL,
        ) {
            try {
                audio.ringerMode = if (ringMode == AudioManager.RINGER_MODE_NORMAL)
                    AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
            } catch (e: Exception) {
                openSettings(ctx, Settings.ACTION_SOUND_SETTINGS)
            }
            refresh++
        },
        Cc("Auto-rotate", if (rotate) "On" else "Off", rotate) {
            if (canWrite) {
                try {
                    Settings.System.putInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (rotate) 0 else 1)
                } catch (e: Exception) { }
                refresh++
            } else allowWrite()
        },
        Cc("Do not disturb", if (dnd) "On" else "Off", dnd) {
            try {
                if (nm.isNotificationPolicyAccessGranted) {
                    nm.setInterruptionFilter(
                        if (dnd) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    )
                    refresh++
                } else {
                    openSettings(ctx, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                }
            } catch (e: Exception) { }
        },
        Cc("Location", if (location) "On" else "Off", location) { openSettings(ctx, Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
        Cc("Battery saver", if (saver) "On" else "Off", saver) { openSettings(ctx, Settings.ACTION_BATTERY_SAVER_SETTINGS) },
        Cc("Hotspot", "Open", false) {
            try {
                ctx.startActivity(
                    Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                openSettings(ctx, Settings.ACTION_WIRELESS_SETTINGS)
            }
        },
        Cc("NFC", "Open", false) { openSettings(ctx, Settings.ACTION_NFC_SETTINGS) },
        Cc("Cast", "Open", false) { openSettings(ctx, Settings.ACTION_CAST_SETTINGS) },
        Cc("Display", "Open", false) { openSettings(ctx, Settings.ACTION_DISPLAY_SETTINGS) },
        Cc("Camera", "Open", false) { startSafe2(ctx, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) },
        Cc("Calculator", "Open", false) {
            startSafe2(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR))
        },
        Cc("Alarm", "Open", false) { startSafe2(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) },
        Cc("Settings", "Open", false) { openSettings(ctx, Settings.ACTION_SETTINGS) },
    )

    if (visible) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x33000000))
                .pointerInput(Unit) { detectTapGestures { onClose() } }
        )
    }
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally { it },
        exit = slideOutHorizontally { it },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(10.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier
                    .width(310.dp)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(Th.card)
                    .border(2.dp, Th.cardBorder, shape)
                    .pointerInput(Unit) {
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { total = 0f },
                            onHorizontalDrag = { change, dx ->
                                total += dx
                                if (total > 90.dp.toPx()) {
                                    change.consume()
                                    total = 0f
                                    onClose()
                                }
                            },
                        )
                    },
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(R.drawable.spywell_logo),
                        contentDescription = "Spywell",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.height(30.dp).width(72.dp),
                    )
                    Text(
                        "CONTROL CENTRE",
                        color = Th.header,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Th.divider))
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    tiles.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { CcTile(it, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }

                    Text("Volume", color = Th.header, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = vol,
                        onValueChange = {
                            vol = it
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            try {
                                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (it * max).toInt(), 0)
                            } catch (e: Exception) {
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Th.chipOn,
                            activeTrackColor = Th.chipOn,
                            inactiveTrackColor = Th.track,
                        ),
                    )

                    Text("Brightness", color = Th.header, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (canWrite) {
                        Slider(
                            value = bright,
                            onValueChange = {
                                bright = it
                                try {
                                    Settings.System.putInt(
                                        ctx.contentResolver,
                                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                                    )
                                    Settings.System.putInt(
                                        ctx.contentResolver,
                                        Settings.System.SCREEN_BRIGHTNESS,
                                        (it * 255).toInt().coerceIn(1, 255),
                                    )
                                } catch (e: Exception) {
                                }
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Th.chipOn,
                                activeTrackColor = Th.chipOn,
                                inactiveTrackColor = Th.track,
                            ),
                        )
                    } else {
                        CcTile(Cc("Allow brightness control", "One-time permission", false) { allowWrite() }, Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
