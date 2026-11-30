package com.spywell.launcher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Page to the left of the home screen: search, frequently used apps and built-in widgets. */
@Composable
fun TodayPage(
    frequent: List<AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    onSearch: () -> Unit,
    clockStyle: Int,
    onMakeFolder: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "Today",
            color = Th.title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(greeting(), color = Th.sub, fontSize = 14.sp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Th.field)
                .border(1.5.dp, Th.fieldBorder, RoundedCornerShape(12.dp))
                .clickable { onSearch() }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("Search apps", color = Th.fieldHint, fontSize = 16.sp)
        }
        FrequentWidget(frequent, onLaunch, onMakeFolder)
        ClockWidget(clockStyle)
        BatteryWidget()
        StorageWidget()
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun FrequentWidget(
    apps: List<AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    onMakeFolder: () -> Unit,
) {
    WidgetCard {
        Text("FREQUENTLY USED", color = Th.header, fontSize = 12.sp)
        if (apps.isEmpty()) {
            Text(
                "Apps you open often will show up here by themselves.",
                color = Th.sub,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else {
            Spacer(Modifier.height(8.dp))
            apps.chunked(4).forEach { rowApps ->
                Row(Modifier.fillMaxWidth()) {
                    rowApps.forEach { app ->
                        Column(
                            Modifier
                                .weight(1f)
                                .clickable { onLaunch(app) }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(
                                bitmap = app.icon,
                                contentDescription = app.label,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(LocalIconShape.current)
                                    .border(1.dp, Th.tileBorder, LocalIconShape.current),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                app.label,
                                color = Th.ink,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    repeat(4 - rowApps.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (apps.size >= 2) {
                Text(
                    "Make a folder on home screen  ›",
                    color = Th.link,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clickable { onMakeFolder() }
                        .padding(vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun WidgetCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Th.card)
            .border(2.dp, Th.cardBorder, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) { content() }
}

private fun greeting(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when {
        h < 12 -> "Good morning"
        h < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}

/** style 0 = large digital, 1 = minimal digital, 2 = analog */
@Composable
private fun ClockWidget(style: Int) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val date = Date(now)
    val time = SimpleDateFormat("h:mm", Locale.getDefault()).format(date)
    val ampm = SimpleDateFormat("a", Locale.getDefault()).format(date)
    val day = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(date)
    WidgetCard {
        when (style) {
            1 -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$time $ampm", color = Th.ink, fontSize = 28.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text(
                    SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(date),
                    color = Th.header,
                    fontSize = 15.sp,
                )
            }
            2 -> Row(verticalAlignment = Alignment.CenterVertically) {
                AnalogClock(now)
                Column(Modifier.padding(start = 18.dp)) {
                    Text("$time $ampm", color = Th.ink, fontSize = 30.sp, fontWeight = FontWeight.Medium)
                    Text(day, color = Th.header, fontSize = 15.sp)
                }
            }
            else -> {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(time, color = Th.ink, fontSize = 56.sp, fontWeight = FontWeight.Light)
                    Text(
                        ampm,
                        color = Th.header,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
                    )
                }
                Text(day, color = Th.header, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun AnalogClock(now: Long) {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
    val minute = cal.get(java.util.Calendar.MINUTE)
    val second = cal.get(java.util.Calendar.SECOND)
    val hourDeg = (cal.get(java.util.Calendar.HOUR) + minute / 60f) * 30f
    val minDeg = (minute + second / 60f) * 6f
    val secDeg = second * 6f
    val ring = Th.header
    val ink = if (Th.isRed && !Th.dark) Color(0xFF111111) else Th.ink
    Canvas(Modifier.size(118.dp)) {
        val c = center
        val r = size.minDimension / 2f
        drawCircle(ring, radius = r - 2.dp.toPx(), style = Stroke(width = 3.dp.toPx()))
        for (i in 0 until 12) {
            val a = Math.toRadians((i * 30 - 90).toDouble()).toFloat()
            val long = i % 3 == 0
            val inner = r - (if (long) 17.dp.toPx() else 12.dp.toPx())
            val outer = r - 8.dp.toPx()
            drawLine(
                color = if (long) ink else ring,
                start = Offset(c.x + kotlin.math.cos(a) * inner, c.y + kotlin.math.sin(a) * inner),
                end = Offset(c.x + kotlin.math.cos(a) * outer, c.y + kotlin.math.sin(a) * outer),
                strokeWidth = if (long) 2.5.dp.toPx() else 1.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        fun hand(deg: Float, len: Float, w: Float, color: Color) {
            val a = Math.toRadians((deg - 90f).toDouble()).toFloat()
            drawLine(
                color = color,
                start = c,
                end = Offset(c.x + kotlin.math.cos(a) * len, c.y + kotlin.math.sin(a) * len),
                strokeWidth = w,
                cap = StrokeCap.Round,
            )
        }
        hand(hourDeg, r * 0.45f, 4.dp.toPx(), ink)
        hand(minDeg, r * 0.68f, 3.dp.toPx(), ink)
        hand(secDeg, r * 0.74f, 1.5.dp.toPx(), ring)
        drawCircle(ring, radius = 4.dp.toPx(), center = c)
    }
}

private data class BatteryInfo(val percent: Int, val charging: Boolean, val tempC: Float)

private fun readBattery(ctx: Context): BatteryInfo {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?: return BatteryInfo(-1, false, 0f)
    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
    val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    return BatteryInfo(pct, charging, temp)
}

@Composable
private fun BatteryWidget() {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf(readBattery(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            info = readBattery(ctx)
            delay(15000)
        }
    }
    val pct = info.percent.coerceIn(0, 100)
    val barColor = when {
        info.charging -> Th.charging
        pct <= 20 -> Th.warn
        else -> Th.barFill
    }
    WidgetCard {
        Text("BATTERY", color = Th.header, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                if (info.percent >= 0) "$pct%" else "--",
                color = Th.ink,
                fontSize = 36.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                (if (info.charging) "Charging" else "On battery") + "  ·  " +
                    String.format(Locale.US, "%.1f", info.tempC) + "°C",
                color = Th.sub,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 10.dp, bottom = 6.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(Th.track)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(pct / 100f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun StorageWidget() {
    val stat = remember {
        try {
            val s = StatFs(Environment.getDataDirectory().path)
            val total = s.blockCountLong * s.blockSizeLong
            val free = s.availableBlocksLong * s.blockSizeLong
            Pair(total, free)
        } catch (e: Exception) {
            Pair(0L, 0L)
        }
    }
    val total = stat.first
    val used = stat.first - stat.second
    val frac = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    fun gb(b: Long) = String.format(Locale.US, "%.1f GB", b / 1_000_000_000.0)
    WidgetCard {
        Text("STORAGE", color = Th.header, fontSize = 12.sp)
        Text(
            if (total > 0) "${gb(used)} used of ${gb(total)}" else "Not available",
            color = Th.ink,
            fontSize = 18.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(Th.track)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac)
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (frac > 0.9f) Th.warn else Th.barFill)
            )
        }
    }
}
