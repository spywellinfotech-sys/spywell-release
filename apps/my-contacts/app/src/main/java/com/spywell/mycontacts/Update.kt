@file:OptIn(ExperimentalMaterial3Api::class)

package com.spywell.mycontacts

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val version: String,
    val assetId: Long,
    val fileName: String,
    val size: Long,
)

/**
 * Looks for a newer "my-contacts-v*" release in the (private) spywell repo and downloads its APK.
 * The GitHub token is typed in once and stays only in this phone's app storage.
 */
object Updater {
    private const val REPO = "spywellinfotech-sys/spywell-release"
    private const val TAG_PREFIX = "followup-v"
    private const val PREFS = "updater"
    private const val KEY_TOKEN = "github_token"

    fun token(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, "") ?: ""

    fun saveToken(ctx: Context, token: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_TOKEN, token.trim()).apply()
    }

    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val l = local.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun open(url: String, token: String, accept: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        return c
    }

    /** The newest release if it is newer than this app, null if this app is up to date. Throws on errors. */
    fun fetchLatest(ctx: Context): UpdateInfo? {
        val token = token(ctx)
        val conn = open("https://api.github.com/repos/$REPO/releases?per_page=30", token, "application/vnd.github+json")
        val code = conn.responseCode
        if (code == 401 || code == 403) throw IllegalStateException("Token galat hai ya is repo ki permission nahi ($code)")
        if (code != 200) throw IllegalStateException("GitHub ne $code diya")
        val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })

        var best: UpdateInfo? = null
        for (i in 0 until arr.length()) {
            val rel = arr.getJSONObject(i)
            if (rel.optBoolean("draft") || rel.optBoolean("prerelease")) continue
            val tag = rel.optString("tag_name")
            if (!tag.startsWith(TAG_PREFIX)) continue
            val version = tag.removePrefix(TAG_PREFIX)
            val assets = rel.optJSONArray("assets") ?: continue
            var apk: JSONObject? = null
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                if (a.optString("name").endsWith(".apk")) {
                    apk = a
                    break
                }
            }
            if (apk == null) continue
            val current = best
            if (current == null || isNewer(version, current.version)) {
                best = UpdateInfo(version, apk.getLong("id"), apk.getString("name"), apk.optLong("size"))
            }
        }
        val newest = best ?: return null
        return if (isNewer(newest.version, BuildConfig.VERSION_NAME)) newest else null
    }

    fun download(ctx: Context, info: UpdateInfo, onProgress: (Long, Long) -> Unit): File {
        val token = token(ctx)
        val dir = File(ctx.cacheDir, "updates")
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, info.fileName)

        var conn = open(
            "https://api.github.com/repos/$REPO/releases/assets/${info.assetId}",
            token,
            "application/octet-stream",
        )
        conn.instanceFollowRedirects = false
        var code = conn.responseCode
        var hops = 0
        while (code in 300..399 && hops < 5) {
            val location = conn.getHeaderField("Location") ?: throw IllegalStateException("Redirect adhura")
            conn.disconnect()
            // The file itself lives on GitHub's storage host: the token must not be sent there.
            conn = URL(location).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = false
            code = conn.responseCode
            hops++
        }
        if (code != 200) throw IllegalStateException("Download fail ($code)")
        val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else info.size
        conn.inputStream.use { input ->
            out.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    onProgress(done, total)
                }
            }
        }
        if (info.size > 0 && out.length() != info.size) {
            out.delete()
            throw IllegalStateException("Download adhura raha, dobara try karo")
        }
        return out
    }

    /** Opens the system installer. Returns false when "install unknown apps" must be allowed first. */
    fun install(ctx: Context, apk: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return true
    }
}

/** Holds the update state for the whole app. */
class UpdateController(private val appContext: Context) {
    var tokenSet by mutableStateOf(Updater.token(appContext).isNotEmpty())
        private set
    var available by mutableStateOf<UpdateInfo?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    var downloading by mutableStateOf(false)
        private set
    var progress by mutableStateOf(0f)
        private set
    var downloaded by mutableStateOf<File?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    suspend fun check() {
        if (checking) return
        checking = true
        message = "Check ho raha hai..."
        try {
            val r = withContext(Dispatchers.IO) { Updater.fetchLatest(appContext) }
            available = r
            message = if (r == null) {
                "Aap latest version par ho (v${BuildConfig.VERSION_NAME})."
            } else {
                "Naya version v${r.version} mila."
            }
        } catch (e: Exception) {
            // Offline or a bad token never blocks the app; only a real newer release does.
            message = "Check nahi ho paya: ${e.message ?: "internet ya token dekho"}"
        } finally {
            checking = false
        }
    }

    fun saveToken(token: String) {
        Updater.saveToken(appContext, token)
        tokenSet = token.trim().isNotEmpty()
    }

    fun clearToken() {
        Updater.saveToken(appContext, "")
        tokenSet = false
        available = null
        message = "Force update band kar diya."
    }

    suspend fun download(ctx: Context) {
        val info = available ?: return
        if (downloading) return
        downloading = true
        error = null
        progress = 0f
        try {
            val f = withContext(Dispatchers.IO) {
                Updater.download(appContext, info) { done, total ->
                    if (total > 0) progress = done.toFloat() / total
                }
            }
            downloaded = f
            Updater.install(ctx, f)
        } catch (e: Exception) {
            error = "Download nahi ho paya: ${e.message ?: "internet dekho"}"
        } finally {
            downloading = false
        }
    }

    fun install(ctx: Context) {
        downloaded?.let { Updater.install(ctx, it) }
    }
}

/** Full-screen, cannot be dismissed: shown whenever a newer release exists. */
@Composable
internal fun UpdateScreen(c: UpdateController) {
    val info = c.available
    if (info != null) {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        BackHandler { }
        // The update starts by itself: download, then the installer opens. Only the system's own "Install" tap is left.
        LaunchedEffect(info.version) {
            if (c.downloaded == null && !c.downloading) c.download(ctx)
        }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "↑",
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    "Update zaroori hai",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Naya version v${info.version} aa gaya hai (aapke paas v${BuildConfig.VERSION_NAME} hai). " +
                        "Update apne aap download ho raha hai, phir Install dabana hai. Aapke contacts safe rahenge.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))
                if (c.downloading) {
                    LinearProgressIndicator(progress = { c.progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("Download ho raha hai... ${(c.progress * 100).toInt()}%")
                } else if (c.downloaded != null) {
                    Button(onClick = { c.install(ctx) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Install karo")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Agar install nahi khula to \"Is source se install allow\" karke wapas aao aur dobara dabao.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    val mb = if (info.size > 0) " (%.1f MB)".format(info.size / 1048576.0) else ""
                    Button(
                        onClick = { scope.launch { c.download(ctx) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Dobara try karo$mb") }
                }
                c.error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun UpdateSetupDialog(c: UpdateController, onDismiss: () -> Unit) {
    var token by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Force update") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    if (c.tokenSet) {
                        "Status: ON ✓ — naya version aate hi app update karwayega."
                    } else {
                        "Status: OFF — GitHub token daalo."
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Token sirf is phone mein save hota hai aur sirf GitHub se update check / download ke liye " +
                        "use hota hai. GitHub > Settings > Developer settings > Fine-grained tokens: " +
                        "sirf spywell repo chuno, Contents = Read-only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(if (c.tokenSet) "Naya token (optional)" else "GitHub token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (c.message.isNotEmpty()) {
                    Text(
                        c.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (c.tokenSet) {
                    TextButton(onClick = { c.clearToken() }) { Text("Token hatao (force update band)") }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !c.checking,
                onClick = {
                    if (token.isNotBlank()) {
                        c.saveToken(token)
                        token = ""
                    }
                    scope.launch { c.check() }
                },
            ) { Text(if (c.checking) "Check ho raha hai..." else "Save + check karo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Band karo") } },
    )
}
