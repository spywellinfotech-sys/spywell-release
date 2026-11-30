package com.spywell.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One-time welcome card with the basic gestures. */
@Composable
fun TipsCard(onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(horizontal = 28.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White)
                .border(2.dp, Color(0xFFE53935), RoundedCornerShape(26.dp))
                .padding(22.dp)
        ) {
            Text("Welcome to RedLine", color = Color(0xFFE53935), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Tip("Touch and hold an icon: options, or drag it to move it.")
            Tip("Drag one icon onto another and wait: a folder is made.")
            Tip("Swipe down for search, swipe up for all apps (A to Z).")
            Tip("Page left of home: Today widgets. Last page: App Library.")
            Tip("Apps you open often are grouped in \"Frequently used\" on the Today page, in App Library and in search.")
            Spacer(Modifier.height(16.dp))
            Text(
                "Got it",
                color = Color.White,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Th.chipOn)
                    .clickable { onDismiss() }
                    .padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun Tip(text: String) {
    Text(
        "•  $text",
        color = Color(0xFFC62828),
        fontSize = 14.sp,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}
