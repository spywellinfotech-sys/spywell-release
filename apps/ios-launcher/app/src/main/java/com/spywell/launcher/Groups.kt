package com.spywell.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val GROUP_MINE = "Mere Apps"
private const val GROUP_MONEY = "Money & Shopping"
private val GROUP_ORDER = listOf(GROUP_MINE, "Social", "Entertainment", "Productivity", GROUP_MONEY, "Games", "Utilities")

private val MINE_WORDS = listOf("spywell", "nirog", "familo", "lokallo", "propdeal", "cctv", "protech", "promate", "padhai")
private val MONEY_WORDS = listOf(
    "paytm", "phonepe", "gpay", "tez", "bank", "upi", "amazon", "flipkart", "meesho", "myntra",
    "swiggy", "zomato", "bigbasket", "blinkit", "wallet", "pay.", "razorpay", "ola", "uber", "irctc",
)

/** True when the app is one the user built (or added by hand to "Mere Apps"). */
fun isMine(app: AppEntry, extra: Set<String>, removed: Set<String>): Boolean {
    if (app.pkg == "com.spywell.iui") return false // the launcher itself
    if (app.pkg in removed) return false
    if (app.pkg in extra) return true
    val p = app.pkg.lowercase()
    return p == "com.olo.app" || MINE_WORDS.any { p.contains(it) }
}

fun groupOf(app: AppEntry, extra: Set<String>, removed: Set<String>): String {
    if (isMine(app, extra, removed)) return GROUP_MINE
    val p = app.pkg.lowercase()
    if (MONEY_WORDS.any { p.contains(it) }) return GROUP_MONEY
    return if (app.category in GROUP_ORDER) app.category else "Utilities"
}

fun buildGroups(apps: List<AppEntry>, extra: Set<String>, removed: Set<String>): List<Pair<String, List<AppEntry>>> {
    val by = apps.groupBy { groupOf(it, extra, removed) }
    return GROUP_ORDER.mapNotNull { g -> by[g]?.takeIf { it.isNotEmpty() }?.let { g to it.sortedBy { a -> a.label.lowercase() } } }
}

/** All groups on ONE screen (no scrolling): cards share the height equally. */
@Composable
fun GroupsScreen(
    apps: List<AppEntry>,
    extra: Set<String>,
    removed: Set<String>,
    onOpen: (String, List<AppEntry>) -> Unit,
    onClose: () -> Unit,
) {
    val groups = remember(apps, extra, removed) { buildGroups(apps, extra, removed) }
    val rows = groups.chunked(2)
    Column(
        Modifier
            .fillMaxSize()
            .background(Th.overlayBg)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = 12.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "GROUPS",
                color = Th.title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Close",
                color = Th.overlayAccent,
                fontSize = 15.sp,
                modifier = Modifier
                    .clickable { onClose() }
                    .padding(8.dp),
            )
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rows.forEach { pair ->
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { (name, list) ->
                        val mine = name == GROUP_MINE
                        val shape = RoundedCornerShape(18.dp)
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(shape)
                                .background(if (mine) Th.chipOn else Th.card)
                                .border(2.dp, if (mine) Th.chipOn else Th.cardBorder, shape)
                                .clickable { onOpen(name, list) }
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                            ) {
                                list.take(4).chunked(2).forEach { r ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        r.forEach { app ->
                                            Image(
                                                bitmap = app.icon,
                                                contentDescription = app.label,
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(LocalIconShape.current)
                                                    .border(1.dp, Th.tileBorder, LocalIconShape.current),
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "$name (${list.size})",
                                color = if (mine) Th.chipOnText else Th.ink,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}
