package com.spywell.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Records the phone call to a file on this phone. Android only lets apps hear their own side
 *  (or both sides on speaker) on most phones, so this is best-effort. */
object CallRecorder {
    private var rec: MediaRecorder? = null
    var current: File? = null
        private set
    val recording get() = rec != null

    fun dir(ctx: Context): File =
        File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "CallRecordings").apply { mkdirs() }

    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start(ctx: Context, who: String): Boolean {
        if (rec != null) return true
        if (!hasPermission(ctx)) return false
        val clean = who.filter { it.isLetterOrDigit() || it == '+' }.ifBlank { "Unknown" }
        val f = File(dir(ctx), SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + "_" + clean + ".m4a")
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_CALL,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC,
        )
        for (src in sources) {
            try {
                @Suppress("DEPRECATION")
                val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
                r.setAudioSource(src)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(64000)
                r.setAudioSamplingRate(44100)
                r.setOutputFile(f.absolutePath)
                r.prepare()
                r.start()
                rec = r
                current = f
                return true
            } catch (e: Exception) {
                try { f.delete() } catch (x: Exception) {}
            }
        }
        return false
    }

    fun stop() {
        val r = rec ?: return
        rec = null
        try { r.stop() } catch (e: Exception) { current?.delete() }
        try { r.release() } catch (e: Exception) {}
        current = null
    }

    fun files(ctx: Context): List<File> =
        dir(ctx).listFiles()?.filter { it.length() > 1500 }?.sortedByDescending { it.name } ?: emptyList()
}

@Composable
fun RecordingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val list = remember { mutableStateListOf<File>().apply { addAll(CallRecorder.files(ctx)) } }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf<File?>(null) }
    DisposableEffect(Unit) { onDispose { try { player?.release() } catch (e: Exception) {} } }
    fun play(f: File) {
        try { player?.release() } catch (e: Exception) {}
        if (playing == f) { playing = null; player = null; return }
        try {
            val p = MediaPlayer()
            p.setDataSource(f.absolutePath)
            p.prepare(); p.start()
            p.setOnCompletionListener { playing = null }
            player = p; playing = f
        } catch (e: Exception) {
            Toast.makeText(ctx, "Cannot play this recording", Toast.LENGTH_SHORT).show()
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        DlHeader("Call recordings", null) {
            Box(Modifier.size(42.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 22.sp) }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            items(list, key = { it.name }) { f ->
                val p = f.nameWithoutExtension.split("_")
                val title = (p.getOrNull(2) ?: "Unknown")
                val ts = try { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(p[0] + "_" + p[1])!!) } catch (e: Exception) { "" }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(DT.card).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(ContactsRepo.nameFor(ctx, title) ?: title, color = DT.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text(ts, color = DT.sub, fontSize = 12.sp)
                    }
                    Text(if (playing == f) "■ Stop" else "▶ Play", color = DT.deep, modifier = Modifier.clickable { play(f) }.padding(8.dp))
                    Text("Delete", color = DT.red, modifier = Modifier.clickable {
                        if (playing == f) { try { player?.release() } catch (e: Exception) {}; playing = null }
                        f.delete(); list.remove(f)
                    }.padding(8.dp))
                }
            }
            if (list.isEmpty()) item { Text("No recordings yet", color = DT.sub, modifier = Modifier.padding(8.dp)) }
        }
        Text("Saved only on this phone. Recording both sides works best on speaker.", color = DT.sub, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
    }
}
