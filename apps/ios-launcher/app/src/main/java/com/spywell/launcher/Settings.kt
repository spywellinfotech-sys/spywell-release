package com.spywell.launcher

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val LocalIconShape = compositionLocalOf<Shape> { RoundedCornerShape(percent = 20) }
val LocalIconScale = compositionLocalOf { 1f }
val LocalShowLabels = compositionLocalOf { true }

/** User options, persisted in SharedPreferences. */
class LauncherSettings(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 0 = squircle, 1 = circle, 2 = square */
    var iconShape by mutableIntStateOf(prefs.getInt("shape", 0))
    /** 0 = small, 1 = medium, 2 = large */
    var iconSize by mutableIntStateOf(prefs.getInt("size", 1))
    var showLabels by mutableStateOf(prefs.getBoolean("labels", true))
    /** Package name of the chosen icon pack, "" = none. */
    var iconPack by mutableStateOf(prefs.getString("pack", "") ?: "")
    var tipsSeen by mutableStateOf(prefs.getBoolean("tips_seen", false))
    /** 0 = Red & White, 1 = Classic */
    var theme by mutableIntStateOf(prefs.getInt("theme", 0))
    /** 0 = large digital, 1 = minimal digital, 2 = analog */
    var clockStyle by mutableIntStateOf(prefs.getInt("clock_style", 0))
    /** 0 = original, 1 = red on white, 2 = white on red, 3 = black on white */
    var iconStyle by mutableIntStateOf(prefs.getInt("icon_style", 1))
    /** true = only the app drawer, no home pages / widgets / dock */
    var mineExtra by mutableStateOf<Set<String>>(prefs.getStringSet("mine_extra", emptySet()) ?: emptySet())
    var mineRemoved by mutableStateOf<Set<String>>(prefs.getStringSet("mine_removed", emptySet()) ?: emptySet())
    var simpleMode by mutableStateOf(prefs.getBoolean("simple_mode", true))

    fun save() {
        prefs.edit()
            .putInt("shape", iconShape)
            .putInt("size", iconSize)
            .putBoolean("labels", showLabels)
            .putString("pack", iconPack)
            .putBoolean("tips_seen", tipsSeen)
            .putInt("theme", theme)
            .putInt("clock_style", clockStyle)
            .putInt("icon_style", iconStyle)
            .putBoolean("simple_mode", simpleMode)
            .putStringSet("mine_extra", mineExtra)
            .putStringSet("mine_removed", mineRemoved)
            .apply()
    }

    fun shape(): Shape = when (iconShape) {
        1 -> CircleShape
        2 -> RoundedCornerShape(6.dp)
        else -> RoundedCornerShape(percent = 20)
    }

    fun scale(): Float = when (iconSize) {
        0 -> 0.85f
        2 -> 1.15f
        else -> 1f
    }
}

@Composable
fun SettingsPanel(
    settings: LauncherSettings,
    onClose: () -> Unit,
    onSetDefault: () -> Unit,
    onResetLayout: () -> Unit,
    onPackChanged: () -> Unit,
    onShowTips: () -> Unit,
    onKidMode: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val packs = remember { IconPacks.list(ctx) }
    var confirmReset by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Th.overlayBg)
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Launcher Settings",
                    color = Th.title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Done",
                    color = Th.overlayAccent,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .clickable { onClose() }
                        .padding(8.dp),
                )
            }

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                SectionTitle("Parental control")
                KidSettingsRow(onKidMode)
                SectionTitle("Screen saver")
                ChipRow(listOf("Choose RedLine Clock screen saver"), -1) {
                    try {
                        ctx.startActivity(Intent(android.provider.Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) {
                        try { ctx.startActivity(Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (x: Exception) {}
                    }
                }
                SectionTitle("Updates")
                var autoUp by remember { mutableStateOf(AutoUpdate.enabled(ctx)) }
                ToggleRow("Update RedLine automatically", autoUp) {
                    autoUp = it
                    AutoUpdate.setEnabled(ctx, it)
                }
                ChipRow(listOf("Check for update now"), -1) { AutoUpdate.check(ctx, true) }
                SectionTitle("Layout")
                ToggleRow("Simple: tiles + app drawer", settings.simpleMode) {
                    settings.simpleMode = it
                    settings.save()
                }
                SectionTitle("Theme")
                ChipRow(listOf("Light (white + red)", "Dark (black + red)", "Auto"), settings.theme) {
                    settings.theme = it
                    settings.save()
                    AppTheme.apply(ctx, it)
                }

                SectionTitle("Clock style")
                ChipRow(listOf("Large digital", "Minimal", "Analog"), settings.clockStyle) {
                    settings.clockStyle = it
                    settings.save()
                }

                SectionTitle("Icon style")
                ChipRow(listOf("Original", "Red on white", "White on red", "Black on white"), settings.iconStyle) {
                    settings.iconStyle = it
                    settings.save()
                    onPackChanged()
                }

                SectionTitle("Icon shape")
                ChipRow(listOf("Rounded square", "Circle", "Sharp square"), settings.iconShape) {
                    settings.iconShape = it
                    settings.save()
                }

                SectionTitle("Icon size")
                ChipRow(listOf("Small", "Medium", "Large"), settings.iconSize) {
                    settings.iconSize = it
                    settings.save()
                }

                SectionTitle("App names")
                ToggleRow("Show names under icons", settings.showLabels) {
                    settings.showLabels = it
                    settings.save()
                }

                SectionTitle("Icon pack")
                OptionRow("System default", settings.iconPack.isEmpty()) {
                    if (settings.iconPack.isNotEmpty()) {
                        settings.iconPack = ""
                        settings.save()
                        onPackChanged()
                    }
                }
                packs.forEach { pack ->
                    OptionRow(pack.second, settings.iconPack == pack.first) {
                        if (settings.iconPack != pack.first) {
                            settings.iconPack = pack.first
                            settings.save()
                            onPackChanged()
                        }
                    }
                }
                if (packs.isEmpty()) {
                    Text(
                        "No icon packs installed. Install an ADW/Nova-compatible icon pack from the Play Store and it will show up here.",
                        color = Th.overlayMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }

                SectionTitle("Launcher")
                ActionRow("Make RedLine default") { onSetDefault() }
                ActionRow("Show tips again") { onShowTips() }
                ActionRow("Clear frequently used list") { Usage.clear() }

                SectionTitle("Navigation gestures")
                Text(
                    "Android turns its own gesture navigation off for every launcher that is not the phone's original one. " +
                        "This cannot be changed from inside a launcher. Full Screen Gesture gives you back / home / recents swipes on any launcher.",
                    color = Th.overlayMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                ActionRow("Open Full Screen Gesture") {
                    try {
                        val i = ctx.packageManager.getLaunchIntentForPackage("com.spywell.fullscreengesture")
                        if (i != null) {
                            ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        } else {
                            android.widget.Toast.makeText(ctx, "Full Screen Gesture is not installed", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                    }
                }
                ActionRow(if (confirmReset) "Tap again to reset home screen" else "Reset home layout") {
                    if (confirmReset) {
                        confirmReset = false
                        onResetLayout()
                    } else {
                        confirmReset = true
                    }
                }

                Spacer(Modifier.height(20.dp))
                Text(
                    "RedLine v${BuildConfig.VERSION_NAME}",
                    color = Th.overlayMuted,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 28.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        color = Th.overlayHeader,
        fontSize = 12.sp,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun ChipRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { i, label ->
            Text(
                label,
                color = if (i == selected) Th.chipOnText else Th.chipOffText,
                fontSize = 14.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (i == selected) Th.chipOn else Th.chipOff)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun ToggleRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Th.row)
            .clickable { onChange(!on) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Th.overlayText, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .width(44.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(50))
                .background(if (on) Th.toggleOn else Th.toggleOff),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .padding(2.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun OptionRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Th.row)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Th.overlayText, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (selected) Text("✓", color = Th.overlayAccent, fontSize = 16.sp)
    }
}

@Composable
private fun ActionRow(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = Th.overlayAccent,
        fontSize = 15.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Th.row)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}
