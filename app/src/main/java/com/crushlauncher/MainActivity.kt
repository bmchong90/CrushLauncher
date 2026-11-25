package com.crushlauncher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crushlauncher.ui.apps.AllAppsScreen
import com.crushlauncher.ui.home.HomeScreen
import com.crushlauncher.ui.settings.SettingsScreen
import com.crushlauncher.ui.theme.CrushTheme

enum class Screen { Home, AllApps, Settings }

class MainActivity : ComponentActivity() {
    private val vm: HomeViewModel by viewModels()
    private var screen by mutableStateOf(Screen.Home)
    private var homeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CrushTheme {
                val apps by vm.apps.collectAsStateWithLifecycle()
                val favorites by vm.favorites.collectAsStateWithLifecycle()
                val rows by vm.rows.collectAsStateWithLifecycle()
                // Back on Home is swallowed; elsewhere it returns Home.
                BackHandler { screen = Screen.Home }
                when (screen) {
                    Screen.Home -> HomeScreen(
                        apps = apps,
                        favorites = favorites,
                        rows = rows,
                        onLaunch = vm::launch,
                        onOpenAllApps = { screen = Screen.AllApps },
                        onOpenSettings = { screen = Screen.Settings },
                        resetSignal = homeTick,
                    )
                    Screen.AllApps -> AllAppsScreen(
                        apps = apps,
                        onLaunch = vm::launch,
                        onBack = { screen = Screen.Home },
                    )
                    Screen.Settings -> SettingsScreen(onBack = { screen = Screen.Home })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            screen = Screen.Home
            homeTick++
        }
    }
}
