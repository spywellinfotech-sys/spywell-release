package com.spywell.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast

/**
 * Kid mode enforcement. Reads ONLY the package name of the window that just came to the front.
 * If that app has a launcher icon, is not on the allowed list and no parent session is running,
 * the phone is sent back to the home screen. System UI, keyboards, call screens and home
 * screens are never touched.
 */
class LockService : AccessibilityService() {
    private var launchable: Set<String> = emptySet()
    private var essential: Set<String> = emptySet()
    private var refreshedAt = 0L

    private fun refresh() {
        val now = System.currentTimeMillis()
        if (now - refreshedAt < 60_000L && launchable.isNotEmpty()) return
        refreshedAt = now
        val pm = packageManager
        try {
            launchable = pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
            ).mapNotNull { it.activityInfo?.packageName }.toSet()
        } catch (e: Exception) {
        }
        val ess = mutableSetOf(
            packageName, "android", "com.android.systemui", "com.android.phone", "com.android.incallui",
            "com.android.server.telecom", "com.android.emergency",
        )
        try {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .mapNotNullTo(ess) { it.activityInfo?.packageName }
        } catch (e: Exception) {
        }
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.mapTo(ess) { it.packageName }
        } catch (e: Exception) {
        }
        essential = ess
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        KidMode.init(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        KidMode.init(applicationContext)
        if (!KidMode.isLocked()) return
        refresh()
        if (pkg in essential) return
        if (pkg !in launchable) return
        if (KidMode.isAllowed(pkg)) return
        performGlobalAction(GLOBAL_ACTION_HOME)
        Toast.makeText(applicationContext, "Locked app. Ask a parent.", Toast.LENGTH_SHORT).show()
    }

    override fun onInterrupt() {}
}
