package com.daveans.frequency

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.daveans.frequency.core.design.theme.FrequencyTheme
import com.daveans.frequency.core.model.ThemeMode
import com.daveans.frequency.core.model.UserSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)

        val container = (application as FrequencyApplication).container
        // Settings are read once at start; the splash stays until they are in, so the first
        // frame already has the right theme.
        val settings: StateFlow<UserSettings?> = container.settingsRepository.settings
            .stateIn(lifecycleScope, SharingStarted.Eagerly, null)
        splash.setKeepOnScreenCondition { settings.value == null }
        // The splash fades out instead of vanishing in one cut. With "Remove animations" on, the
        // fade takes no time and the splash goes at once.
        splash.setOnExitAnimationListener { provider ->
            provider.view.animate()
                .alpha(0f)
                .setDuration(SPLASH_FADE_MS)
                .withEndAction { provider.remove() }
                .start()
        }

        enableEdgeToEdge()
        setContent {
            val current by settings.collectAsStateWithLifecycle()
            current?.let { userSettings -> AppRoot(userSettings, container) }
        }
    }

    @Composable
    private fun AppRoot(userSettings: UserSettings, container: AppContainer) {
        val dark = when (userSettings.themeMode) {
            ThemeMode.System -> isSystemInDarkTheme()
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
        }

        // Status and navigation bar icons follow the app's theme, not only the phone's.
        DisposableEffect(dark) {
            val style = if (dark) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
            enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            onDispose {}
        }

        FrequencyTheme(darkTheme = dark, colorStyle = userSettings.colorStyle) {
            FrequencyApp(
                container = container,
                settings = userSettings,
                appInfoVersionName = BuildConfig.VERSION_NAME,
                appInfoVersionCode = BuildConfig.VERSION_CODE,
            )
        }
    }
}

private const val SPLASH_FADE_MS = 150L
