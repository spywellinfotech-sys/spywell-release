package com.spywell.launcher

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/** Simple mode: the launcher is just the app drawer (search + frequent + A to Z). */
@Composable
fun SimpleHome(
    state: HomeState,
    homeSignal: Int,
    settings: LauncherSettings,
    onSetDefault: () -> Unit,
    onReloadIcons: () -> Unit,
) {
    val ctx = LocalContext.current
    val layout = remember { TileLayout(ctx) }
    val frequent = Usage.top(8, state.byKey.keys).mapNotNull { state.byKey[it] }
    var menuKey by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showControl by remember { mutableStateOf(false) }
    var drawer by remember { mutableStateOf<OverlayMode?>(null) }
    var showKidSetup by remember { mutableStateOf(false) }
    var showGroups by remember { mutableStateOf(false) }
    var openGroup by remember { mutableStateOf<Pair<String, List<AppEntry>>?>(null) }

    LaunchedEffect(homeSignal) {
        drawer = null
        showGroups = false
        openGroup = null
        menuKey = null
        showSettings = false
        showControl = false
    }

    BackHandler {
        when {
            showControl -> showControl = false
            showSettings -> showSettings = false
            menuKey != null -> menuKey = null
            drawer != null -> drawer = null
            openGroup != null -> openGroup = null
            showGroups -> showGroups = false
            else -> Unit
        }
    }

    Box(Modifier.fillMaxSize().background(Th.overlayBg)) {
        TileHome(
            state = state,
            frequent = frequent,
            layout = layout,
            homeSignal = homeSignal,
            onOpenDrawer = { drawer = it },
            onControl = { showControl = true },
            onSettings = { showSettings = true },
            onGroups = { showGroups = true },
        )

        if (showGroups) {
            GroupsScreen(
                apps = state.apps,
                extra = settings.mineExtra,
                removed = settings.mineRemoved,
                onOpen = { name, list -> openGroup = name to list },
                onClose = { showGroups = false },
            )
        }

        val og = openGroup
        if (og != null) {
            key(og.first) {
                AppOverlay(
                    apps = og.second,
                    suggestions = emptyList(),
                    title = og.first,
                    autoFocus = false,
                    onClose = { openGroup = null },
                    onLaunch = { app -> openGroup = null; showGroups = false; launchApp(ctx, app) },
                    onLongPress = { app -> menuKey = app.key },
                )
            }
        }

        val dm = drawer
        if (dm != null) {
            key(dm) {
                AppOverlay(
                    apps = state.apps,
                    suggestions = frequent.take(8),
                    title = if (dm == OverlayMode.All) "ALL APPS" else null,
                    autoFocus = dm == OverlayMode.Search,
                    onClose = { drawer = null },
                    onLaunch = { app -> drawer = null; launchApp(ctx, app) },
                    onLongPress = { app -> menuKey = app.key },
                )
            }
        }

        val mk = menuKey
        val app = mk?.let { state.byKey[it] }
        if (app != null) {
            AppMenu(
                app = app,
                onHome = false,
                onDismiss = { menuKey = null },
                onOpen = { menuKey = null; launchApp(ctx, app) },
                onEdit = null,
                onRemoveFromHome = { menuKey = null },
                onInfo = {
                    menuKey = null
                    try {
                        ctx.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.pkg, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) { }
                },
                mineLabel = if (isMine(app, settings.mineExtra, settings.mineRemoved)) "Remove from Mere Apps" else "Add to Mere Apps",
                onMine = {
                    menuKey = null
                    if (isMine(app, settings.mineExtra, settings.mineRemoved)) {
                        settings.mineExtra = settings.mineExtra - app.pkg
                        settings.mineRemoved = settings.mineRemoved + app.pkg
                    } else {
                        settings.mineExtra = settings.mineExtra + app.pkg
                        settings.mineRemoved = settings.mineRemoved - app.pkg
                    }
                    settings.save()
                },
                onDelete = {
                    menuKey = null
                    try {
                        ctx.startActivity(
                            Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) { }
                },
            )
        }

        if (showSettings) {
            SettingsPanel(
                settings = settings,
                onClose = { showSettings = false },
                onSetDefault = onSetDefault,
                onResetLayout = {
                    showSettings = false
                    state.resetLayout()
                },
                onPackChanged = onReloadIcons,
                onKidMode = { showSettings = false; showKidSetup = true },
                onShowTips = { showSettings = false },
            )
        }

        if (showKidSetup) KidSetupFlow(state) { showKidSetup = false }

        if (!showControl && !showSettings && menuKey == null && drawer == null && !showGroups && openGroup == null) {
            ControlEdgeHandle(Modifier.align(Alignment.CenterEnd)) { showControl = true }
        }
        ControlCenter(visible = showControl, onClose = { showControl = false })
    }
}
