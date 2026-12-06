package com.spywell.launcher

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import java.util.Random

/** RedLine screen saver: big clock + date, red on black (Dark) or red on white (Light). Drifts to protect the screen. */
class RedLineDream : DreamService() {
    private val h = Handler(Looper.getMainLooper())
    private var box: LinearLayout? = null
    private val rnd = Random()
    private val mover = object : Runnable {
        override fun run() {
            box?.let { b ->
                val p = b.parent as? FrameLayout ?: return
                val mx = (p.width - b.width).coerceAtLeast(0)
                val my = (p.height - b.height).coerceAtLeast(0)
                b.animate().x(rnd.nextInt(mx + 1).toFloat()).y(rnd.nextInt(my + 1).toFloat()).setDuration(2500).start()
            }
            h.postDelayed(this, 30_000)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        val mode = AppTheme.savedMode(this)
        val dark = when (mode) {
            1 -> true
            0 -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        val bg = if (dark) Color.BLACK else Color.WHITE
        val red = Color.parseColor("#E53935")
        val sub = if (dark) Color.parseColor("#B71C1C") else Color.parseColor("#EF9A9A")
        val root = FrameLayout(this).apply { setBackgroundColor(bg) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 36, 48, 36)
            background = GradientDrawable().apply { cornerRadius = 48f; setStroke(3, red); setColor(bg) }
        }
        col.addView(TextClock(this).apply {
            format12Hour = "hh:mm"; format24Hour = "HH:mm"
            setTextColor(red); textSize = 84f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        })
        col.addView(TextClock(this).apply {
            format12Hour = "EEEE, d MMMM"; format24Hour = "EEEE, d MMMM"
            setTextColor(red); textSize = 20f; gravity = Gravity.CENTER
        })
        col.addView(TextView(this).apply {
            text = "RedLine"; setTextColor(sub); textSize = 13f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(0, 16, 0, 0)
        })
        root.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        box = col
        setContentView(root)
        h.postDelayed(mover, 20_000)
    }

    override fun onDetachedFromWindow() {
        h.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }
}
