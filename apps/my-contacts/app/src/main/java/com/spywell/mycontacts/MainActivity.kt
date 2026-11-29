package com.spywell.mycontacts

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.spywell.ads.Ads
import com.spywell.ads.WithBanner

class MainActivity : ComponentActivity() {
    /** Set when a reminder notification is tapped, so the app opens on the Tasks tab. */
    private val openTasks = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The green header sits under the status bar, so its icons stay light in both themes.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        ThemeSettings.load(applicationContext)
        val store = ContactStore.get(applicationContext)
        val work = WorkStore(applicationContext)
        val updates = UpdateController(applicationContext)
        Reminders.ensureChannel(applicationContext)
        Reminders.scheduleAll(applicationContext, work.tasks.toList())
        Reminders.scheduleDaily(applicationContext)
        Thread { CallArchive.syncIfPermitted(applicationContext) }.start()
        if (System.currentTimeMillis() - AutoSync.lastRun(applicationContext) > 6 * 60 * 60 * 1000L) {
            AutoSync.runAsync(applicationContext) { }
        }
        openTasks.value = intent?.getBooleanExtra(Reminders.EXTRA_OPEN_TASKS, false) == true
        Ads.init(this)
        Thread { Thread.sleep(3000); runOnUiThread { Ads.preloadRewarded(this, BuildConfig.REWARDED_ID) } }.start()
        setContent {
            AppTheme { WithBanner(BuildConfig.BANNER_ID) { MyContactsApp(store, updates, work, openTasks) } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(Reminders.EXTRA_OPEN_TASKS, false)) openTasks.value = true
    }
}
