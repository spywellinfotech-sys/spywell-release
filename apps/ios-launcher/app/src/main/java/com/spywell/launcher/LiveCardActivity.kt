package com.spywell.launcher

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback

/** LiveCard (livecard.in) bundled inside RedLine: same web app, with the same save / share / WhatsApp bridge. */
class LiveCardActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var chooser: ValueCallback<Array<Uri>>? = null
    private val HOME = "https://livecard.in/studio/"
    private val pick = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        val res = if (r.resultCode == RESULT_OK && data != null) {
            val clip = data.clipData
            if (clip != null) Array(clip.itemCount) { clip.getItemAt(it).uri }
            else data.data?.let { arrayOf(it) }
        } else null
        chooser?.onReceiveValue(res)
        chooser = null
    }

    inner class Bridge {
        @JavascriptInterface fun save(b64: String, name: String): String = try {
            val d = Base64.decode(b64, Base64.DEFAULT)
            val v = ContentValues()
            v.put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= 29) {
                v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LiveCard")
                v.put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
            if (u == null) "" else {
                contentResolver.openOutputStream(u)?.use { it.write(d) }
                if (Build.VERSION.SDK_INT >= 29) {
                    val w = ContentValues(); w.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(u, w, null, null)
                }
                u.toString()
            }
        } catch (e: Exception) { "" }

        private fun send(i: Intent) = runOnUiThread { try { startActivity(Intent.createChooser(i, "Share")) } catch (e: Exception) {} }

        @JavascriptInterface fun share(uri: String) =
            send(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, Uri.parse(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))

        @JavascriptInterface fun shareImgText(uri: String, text: String) =
            send(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, Uri.parse(uri)).putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))

        @JavascriptInterface fun shareText(text: String) =
            send(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))

        @JavascriptInterface fun openWa(phone: String?, text: String?, biz: Boolean): Boolean = try {
            val u = "https://wa.me/" + (phone ?: "") + "?text=" + Uri.encode(text ?: "")
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).setPackage(if (biz) "com.whatsapp.w4b" else "com.whatsapp").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) { false }
    }

    private fun inApp(host: String?): Boolean {
        val h = host ?: return false
        return h == "livecard.in" || h.endsWith(".livecard.in") || h.endsWith("razorpay.com") ||
            h.endsWith("google.com") || h.endsWith("googleapis.com") || h.endsWith("firebaseapp.com") ||
            h.endsWith("gstatic.com") || h.endsWith("spywell.in")
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        web = WebView(this)
        web.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setContentView(web)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            javaScriptCanOpenWindowsAutomatically = true
            userAgentString = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.addJavascriptInterface(Bridge(), "ViNative")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if ((u.scheme == "http" || u.scheme == "https") && inApp(u.host)) return false
                return try { startActivity(Intent(Intent.ACTION_VIEW, u)); true } catch (e: Exception) { true }
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                chooser?.onReceiveValue(null)
                chooser = cb
                return try {
                    val i = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                    val acc = p.acceptTypes?.filter { it.isNotBlank() }
                    if (!acc.isNullOrEmpty()) { i.type = if (acc.size == 1) acc[0] else "*/*"; if (acc.size > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, acc.toTypedArray()) }
                    pick.launch(i); true
                } catch (e: Exception) { chooser = null; false }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val u = web.url ?: ""
                if (web.canGoBack()) web.goBack()
                else if (u.startsWith("http") && !u.matches(Regex("https://livecard\\.in/studio/?(\\?.*)?(#.*)?"))) web.loadUrl(HOME)
                else finish()
            }
        })
        val link = intent?.data?.takeIf { it.host == "livecard.in" }
        web.loadUrl(link?.toString() ?: (HOME + "?t=" + System.currentTimeMillis()))
    }

    override fun onDestroy() {
        try { web.destroy() } catch (e: Exception) {}
        super.onDestroy()
    }
}
