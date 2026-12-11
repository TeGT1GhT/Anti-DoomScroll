package com.antidoom.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antidoom.app.data.ThemeMode
import com.antidoom.app.notify.IntervalNotifier
import com.antidoom.app.ui.AppRoot
import com.antidoom.app.ui.MainViewModel
import com.antidoom.app.ui.theme.AntiDoomTheme

/** Єдина Activity застосунку (Single Activity + Navigation Compose). */
class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            mainViewModel.onColdStart(fromNotification = intent.fromNotification())
        }

        setContent {
            val settings by mainViewModel.settings.collectAsStateWithLifecycle()
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            AntiDoomTheme(darkTheme = dark) {
                DisposableEffect(dark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                        navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                    )
                    onDispose {}
                }
                AppRoot(mainViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.fromNotification()) mainViewModel.onNotificationOpened()
    }

    override fun onStart() {
        super.onStart()
        mainViewModel.setForeground(true)
        mainViewModel.ensureMonitorRunning()
        IntervalNotifier.cancel(this)
    }

    override fun onStop() {
        super.onStop()
        mainViewModel.setForeground(false)
        mainViewModel.backgroundReminderDelayMs()?.let { IntervalNotifier.schedule(this, it) }
    }

    private fun Intent?.fromNotification(): Boolean =
        this?.getBooleanExtra(IntervalNotifier.EXTRA_FROM_NOTIFICATION, false) == true

    private companion object {
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}

