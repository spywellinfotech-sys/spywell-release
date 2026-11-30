package com.spywell.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CATEGORY_ORDER = listOf("Social", "Productivity", "Entertainment", "Games", "Utilities")

/** Last pager page: apps grouped automatically by category (like an App Library). */
@Composable
fun LibraryPage(
    apps: List<AppEntry>,
    frequent: List<AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    onOpenCategory: (String) -> Unit,
    onSearch: () -> Unit,
) {
    val groups = remember(apps, frequent) {
        val base = apps.groupBy { it.category }.toList()
            .sortedBy { val i = CATEGORY_ORDER.indexOf(it.first); if (i < 0) 99 else i }
        if (frequent.isNotEmpty()) listOf("Frequent" to frequent) + base else base
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Text(
            "App Library",
            color = Th.title,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
        )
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
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(groups, key = { it.first }) { group ->
                val cat = group.first
                val list = group.second
                Column(
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Th.card)
                        .border(2.dp, Th.cardBorder, RoundedCornerShape(18.dp))
                        .clickable { onOpenCategory(cat) }
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        list.take(4).chunked(2).forEach { rowApps ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowApps.forEach { app ->
                                    Image(
                                        bitmap = app.icon,
                                        contentDescription = app.label,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(LocalIconShape.current)
                                            .border(1.dp, Th.tileBorder, LocalIconShape.current)
                                            .clickable { onLaunch(app) },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("$cat (${list.size})", color = Th.ink, fontSize = 13.sp)
                }
            }
        }
    }
}
