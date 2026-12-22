package dev.lighthome

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.collectAsState
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class MainActivity : ComponentActivity() {
    private lateinit var repo: AppRepository

    private var allApps by mutableStateOf(emptyList<AppEntry>())
    private var hidden by mutableStateOf(emptySet<String>())
    private var dotsEnabled by mutableStateOf(true)
    private var listenerGranted by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)
    private var reveal: SearchReveal? = null
    private var homeSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        repo = AppRepository(this)
        refresh()

        setContent {
            LightHomeTheme {
                val notified by NotificationDotsService.notifiedPackages.collectAsState()
                BackHandler(enabled = showSettings) { showSettings = false }
                val scope = rememberCoroutineScope()
                val searchReveal = remember { SearchReveal(scope) }
                reveal = searchReveal
                val searchVisible by remember { derivedStateOf { searchReveal.progress > 0f } }
                BackHandler(enabled = searchVisible && !showSettings) { searchReveal.close() }
                if (showSettings) {
                    SettingsScreen(
                        apps = allApps,
                        hidden = hidden,
                        onToggle = ::toggle,
                        onMove = ::move,
                        dotsEnabled = dotsEnabled,
                        listenerGranted = listenerGranted,
                        onDotsToggle = ::toggleDots,
                        onNotificationAccess = ::openListenerSettings,
                        onWallpaper = ::openWallpaper,
                        onDisplay = { launchSettings(Settings.ACTION_DISPLAY_SETTINGS) },
                        onBack = { showSettings = false },
                    )
                } else {
                    // Search sits like one more page below the last one: both slide together with the finger.
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val height = constraints.maxHeight.toFloat()
                        searchReveal.height = height
                        Box(Modifier.graphicsLayer { translationY = -searchReveal.progress * height }) {
                            HomeScreen(
                                apps = allApps.filter { it.key !in hidden },
                                resetSignal = homeSignal,
                                notifiedPackages = if (dotsEnabled && listenerGranted) notified else emptyMap(),
                                onLaunch = ::launch,
                                onOpenSettings = { showSettings = true },
                                onPullDownAtTop = ::expandNotifications,
                                searchReveal = searchReveal,
                            )
                        }
                        if (searchVisible) {
                            Box(Modifier.graphicsLayer { translationY = (1f - searchReveal.progress) * height }) {
                                SearchScreen(
                                    apps = allApps,
                                    notifiedPackages = if (dotsEnabled && listenerGranted) notified else emptyMap(),
                                    reveal = searchReveal,
                                    onLaunch = ::launch,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-assert in case the system restored a nav bar scrim while we were in the background.
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        refresh()
    }

    // Pressing Home while already here returns to the first page.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        showSettings = false
        reveal?.close()
        homeSignal++
    }

    // Leaving the launcher (e.g. after launching from search) starts fresh next time.
    override fun onStop() {
        super.onStop()
        reveal?.snapClosed()
    }

    private fun refresh() {
        allApps = repo.applyOrder(repo.loadInstalled())
        hidden = repo.hidden()
        dotsEnabled = repo.dotsEnabled()
        listenerGranted = NotificationDotsService.isGranted(this)
        if (listenerGranted) NotificationDotsService.rebind(this)
    }

    private fun toggleDots(enabled: Boolean) {
        dotsEnabled = enabled
        repo.saveDotsEnabled(enabled)
        if (enabled && !listenerGranted) openListenerSettings()
    }

    private fun openListenerSettings() {
        val component = ComponentName(this, NotificationDotsService::class.java)
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        try {
            startActivity(detail)
        } catch (_: ActivityNotFoundException) {
            launchSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
    }

    private fun toggle(app: AppEntry) {
        hidden = if (app.key in hidden) hidden - app.key else hidden + app.key
        repo.saveHidden(hidden)
    }

    private fun move(fromKey: String, toKey: String) {
        val list = allApps.toMutableList()
        val from = list.indexOfFirst { it.key == fromKey }
        val to = list.indexOfFirst { it.key == toKey }
        if (from < 0 || to < 0 || from == to) return
        list.add(to, list.removeAt(from))
        allApps = list
        repo.saveOrder(list)
    }

    private fun launch(app: AppEntry) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            refresh()
        }
    }

    /** StatusBarManager.expandNotificationsPanel() isn't public API, but launchers have long called it this way. */
    @android.annotation.SuppressLint("WrongConstant")
    private fun expandNotifications() {
        try {
            val statusBar = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(statusBar)
        } catch (_: Exception) {
        }
    }

    private fun openWallpaper() {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null))
        } catch (_: ActivityNotFoundException) {
            launchSettings(Settings.ACTION_DISPLAY_SETTINGS)
        }
    }

    private fun launchSettings(action: String) {
        try {
            startActivity(Intent(action))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}
