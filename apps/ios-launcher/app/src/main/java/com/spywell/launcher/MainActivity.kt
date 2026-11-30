package com.spywell.launcher

import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private lateinit var homeState: HomeState
    private lateinit var settings: LauncherSettings

    private var homeSignal by mutableIntStateOf(0)
    private var reloadTick by mutableIntStateOf(0)
    private var isDefault by mutableStateOf(false)

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // An app update fires REMOVED (replacing) then ADDED; only react to the final state.
            if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            ) return
            reloadTick++
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        AppTheme.apply(this, settings.theme)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= 28) {
            // Draw under the notch / punch-hole so the display cutout area is used too.
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        PhoneWidgets.init(this)
        KidMode.init(applicationContext)
        Usage.init(applicationContext)
        homeState = HomeState(applicationContext)
        settings = LauncherSettings(applicationContext)
        AppTheme.apply(this, settings.theme)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, filter, ContextCompat.RECEIVER_EXPORTED)

        setContent {
            LaunchedEffect(Th.dark) {
                if (!Th.dark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                    )
                }
            }
            LaunchedEffect(reloadTick) {
                homeState.sync(AppRepo.load(applicationContext, settings.iconPack, settings.iconStyle))
            }
            CompositionLocalProvider(
                LocalIconShape provides settings.shape(),
                LocalIconScale provides settings.scale(),
                LocalShowLabels provides settings.showLabels,
            ) {
                if (KidMode.enabled) {
                    KidHome(state = homeState, homeSignal = homeSignal)
                } else if (settings.simpleMode) {
                    SimpleHome(
                        state = homeState,
                        homeSignal = homeSignal,
                        settings = settings,
                        onSetDefault = { requestDefaultLauncher() },
                        onReloadIcons = { reloadTick++ },
                    )
                } else {
                    HomeScreen(
                        state = homeState,
                        homeSignal = homeSignal,
                        isDefault = isDefault,
                        settings = settings,
                        onSetDefault = { requestDefaultLauncher() },
                        onReloadIcons = { reloadTick++ },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AutoUpdate.maybeCheck(applicationContext)
        PhoneWidgets.start()
    }

    override fun onStop() {
        PhoneWidgets.stop()
        super.onStop()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        PhoneWidgets.onResult(this, requestCode, resultCode)
    }

    override fun onResume() {
        super.onResume()
        isDefault = checkDefault()
        // the dialer's Settings can change the theme too
        settings.theme = AppTheme.savedMode(this)
        AppTheme.apply(this, settings.theme)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home button pressed while the launcher is already on screen.
        if (intent.action == Intent.ACTION_MAIN) homeSignal++
    }

    override fun onDestroy() {
        PhoneWidgets.release(this)
        try {
            unregisterReceiver(packageReceiver)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    private fun checkDefault(): Boolean {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName == packageName
    }

    private fun requestDefaultLauncher() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    @Suppress("DEPRECATION")
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 1001)
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (e2: Exception) {
            }
        }
    }
}
