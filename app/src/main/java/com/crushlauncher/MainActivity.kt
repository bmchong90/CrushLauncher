package com.crushlauncher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.crushlauncher.data.Prefs
import com.crushlauncher.ui.setup.SetupScreen
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crushlauncher.content.tvprovider.TvListingsPermission
import com.crushlauncher.media.PlayerNav
import com.crushlauncher.media.PlayerScreen
import com.crushlauncher.ui.apps.AllAppsScreen
import com.crushlauncher.ui.home.HomeScreen
import com.crushlauncher.ui.home.StartSkeleton
import com.crushlauncher.ui.settings.SettingsScreen
import com.crushlauncher.ui.theme.CrushMotion
import com.crushlauncher.ui.theme.CrushTheme
import com.crushlauncher.update.Updater

enum class Screen { Home, AllApps, Settings, Player }

class MainActivity : ComponentActivity() {
    private val vm: HomeViewModel by viewModels()
    private var screen by mutableStateOf(Screen.Home)
    private var homeTick by mutableIntStateOf(0)
    private var resumedOnce = false
    private var settingsSection by mutableStateOf<String?>(null)

    // Media keys reach the window first (not consumed here, they go on to the playing app); Spotify's state is polled, so ask it now.
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_UP && event.keyCode in MEDIA_KEYS) com.crushlauncher.media.Spotify.nudge()
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.crushlauncher.ui.widgets.ActivityOverlayService.bindToLauncher(this)
        setContent {
            CrushTheme {
                val apps by vm.apps.collectAsStateWithLifecycle()
                val favorites by vm.favorites.collectAsStateWithLifecycle()
                val rows by vm.rows.collectAsStateWithLifecycle()
                val allApps by vm.allApps.collectAsStateWithLifecycle()
                val recents by vm.recents.collectAsStateWithLifecycle()
                val appRows by vm.appRows.collectAsStateWithLifecycle()
                val showRecents by vm.showRecents.collectAsStateWithLifecycle()
                val wallpaper by vm.wallpaper.collectAsStateWithLifecycle()
                // null until the pref is read: draw nothing rather than flash Home before setup.
                val setupDone by remember { Prefs(this@MainActivity).string("setup.done", "") }.collectAsStateWithLifecycle(null)
                if (setupDone != "true") {
                    if (setupDone != null) SetupScreen(onDone = { screen = Screen.Home }) else StartSkeleton() // the same shapes Home's curtain then shows
                    return@CrushTheme
                }
                TvListingsPermission(onGranted = { vm.tv.refresh() })
                LaunchedEffect(Unit) { PlayerNav.openRequests.collect { screen = Screen.Player } }
                // Back on Home is swallowed; elsewhere it returns Home.
                BackHandler { screen = Screen.Home }
                // A short fade with a slight scale; both screens stay interruptible.
                AnimatedContent(
                    screen,
                    transitionSpec = {
                        (fadeIn(tween(CrushMotion.ScreenMs)) + scaleIn(tween(CrushMotion.ScreenMs), initialScale = 0.97f)) togetherWith
                            fadeOut(tween(CrushMotion.ScreenMs / 2))
                    },
                    label = "screen",
                ) {
                    when (it) {
                        Screen.Home -> HomeScreen(
                            apps = apps,
                            favorites = favorites,
                            recents = recents,
                            appRows = appRows,
                            rows = rows,
                            wallpaper = wallpaper,
                            showRecents = showRecents,
                            onLaunch = vm::launch,
                            onOpenAllApps = { screen = Screen.AllApps },
                            onOpenSettings = { settingsSection = null; screen = Screen.Settings },
                            onOpenUpdates = { settingsSection = "updates"; screen = Screen.Settings },
                            onOpenSection = { settingsSection = it; screen = Screen.Settings },
                            onHideItem = vm::hideItem,
                            resetSignal = homeTick,
                        )
                        Screen.AllApps -> AllAppsScreen(
                            apps = apps,
                            onLaunch = vm::launch,
                            onBack = { screen = Screen.Home },
                        )
                        Screen.Settings -> SettingsScreen(allApps = allApps, initialSectionId = settingsSection, onBack = { screen = Screen.Home })
                        Screen.Player -> PlayerScreen(onBack = { screen = Screen.Home })
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (resumedOnce) vm.tv.refresh() // the ViewModel's init already loads it for the first resume
        resumedOnce = true
        Updater.onHomeResumed(this) // check, then automatic download or install prompt; on every return to Home: a launcher process lives for weeks
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            screen = Screen.Home
            homeTick++
        }
    }
}

private val MEDIA_KEYS = setOf(
    android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, android.view.KeyEvent.KEYCODE_MEDIA_PLAY, android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,
    android.view.KeyEvent.KEYCODE_MEDIA_NEXT, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS,
)
