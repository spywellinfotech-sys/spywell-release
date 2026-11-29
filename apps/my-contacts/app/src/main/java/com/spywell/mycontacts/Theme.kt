package com.spywell.mycontacts

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** One colour choice: the main colour, its soft container and the header gradient, for light and dark. */
internal class Accent(
    val name: String,
    val light: Long,
    val lightContainer: Long,
    val onLightContainer: Long,
    val dark: Long,
    val darkContainer: Long,
    val onDarkContainer: Long,
    val headerLight: Pair<Long, Long>,
    val headerDark: Pair<Long, Long>,
)

internal val ACCENTS = listOf(
    Accent("Teal", 0xFF0F766E, 0xFFD5F5F0, 0xFF064E48, 0xFF2DD4BF, 0xFF134E4A, 0xFFCCFBF1,
        0xFF0F766E to 0xFF14917F, 0xFF0A3431 to 0xFF0F4A45),
    Accent("Blue", 0xFF1D4ED8, 0xFFDBE7FF, 0xFF12327E, 0xFF8AB4FF, 0xFF1E3A8A, 0xFFDBE7FF,
        0xFF1D4ED8 to 0xFF3B82F6, 0xFF14285E to 0xFF1E3A8A),
    Accent("Purple", 0xFF6D28D9, 0xFFEADDFF, 0xFF3B1783, 0xFFC4B5FD, 0xFF4C1D95, 0xFFEDE9FE,
        0xFF6D28D9 to 0xFF8B5CF6, 0xFF2E1065 to 0xFF4C1D95),
    Accent("Orange", 0xFFC2410C, 0xFFFFE4D2, 0xFF6B1F05, 0xFFFDBA74, 0xFF7C2D12, 0xFFFFEDD5,
        0xFFC2410C to 0xFFEA580C, 0xFF431407 to 0xFF7C2D12),
    Accent("Rose", 0xFFBE123C, 0xFFFFD9E2, 0xFF5F0A20, 0xFFFDA4AF, 0xFF881337, 0xFFFFE4E6,
        0xFFBE123C to 0xFFE11D48, 0xFF4C0519 to 0xFF881337),
    Accent("Green", 0xFF15803D, 0xFFD3F5DF, 0xFF0A4220, 0xFF86EFAC, 0xFF14532D, 0xFFDCFCE7,
        0xFF15803D to 0xFF22A55A, 0xFF052E16 to 0xFF14532D),
)

/** Saved theme choice: mode 0 = like the phone, 1 = light, 2 = dark. */
internal object ThemeSettings {
    private const val PREFS = "theme"
    var mode by mutableStateOf(0)
    var accent by mutableStateOf(0)

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mode = p.getInt("mode", 0).coerceIn(0, 2)
        accent = p.getInt("accent", 0).coerceIn(0, ACCENTS.lastIndex)
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("mode", mode).putInt("accent", accent).apply()
    }
}

@Composable
internal fun isAppDark(): Boolean = when (ThemeSettings.mode) {
    1 -> false
    2 -> true
    else -> isSystemInDarkTheme()
}

internal fun currentAccent(): Accent = ACCENTS[ThemeSettings.accent.coerceIn(0, ACCENTS.lastIndex)]

@Composable
internal fun AppTheme(content: @Composable () -> Unit) {
    val a = currentAccent()
    val scheme = if (isAppDark()) {
        darkColorScheme(
            primary = Color(a.dark),
            onPrimary = Color(0xFF00201D),
            primaryContainer = Color(a.darkContainer),
            onPrimaryContainer = Color(a.onDarkContainer),
            background = Color(0xFF0B1214),
            onBackground = Color(0xFFE6EEF0),
            surface = Color(0xFF131D20),
            onSurface = Color(0xFFE6EEF0),
            surfaceVariant = Color(0xFF1D2D31),
            onSurfaceVariant = Color(0xFF9FB3B8),
            error = Color(0xFFFF7A7A),
        )
    } else {
        lightColorScheme(
            primary = Color(a.light),
            onPrimary = Color.White,
            primaryContainer = Color(a.lightContainer),
            onPrimaryContainer = Color(a.onLightContainer),
            background = Color(0xFFF2F6F6),
            onBackground = Color(0xFF10201F),
            surface = Color.White,
            onSurface = Color(0xFF10201F),
            surfaceVariant = Color(0xFFE4EEEE),
            onSurfaceVariant = Color(0xFF516664),
            error = Color(0xFFD93025),
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(28.dp),
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            content = content,
        )
    }
}

@Composable
internal fun ThemeDialog(onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Theme") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Mode", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Phone jaisa", "Light", "Dark").forEachIndexed { i, label ->
                        FilterChip(
                            selected = ThemeSettings.mode == i,
                            onClick = { ThemeSettings.mode = i; ThemeSettings.save(ctx) },
                            label = { Text(label) },
                        )
                    }
                }
                Text("Rang", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    ACCENTS.forEachIndexed { i, a ->
                        val selected = ThemeSettings.accent == i
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(a.light))
                                .then(
                                    if (selected) Modifier.border(BorderStroke(3.dp, Color(0xFF111111)), CircleShape)
                                    else Modifier
                                )
                                .clickable { ThemeSettings.accent = i; ThemeSettings.save(ctx) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(
                    ACCENTS[ThemeSettings.accent].name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 0.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
