package com.antidoom.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antidoom.app.data.TriggerSource
import com.antidoom.app.monitor.MonitorState
import com.antidoom.app.ui.interrupt.InterruptionScreen
import com.antidoom.app.ui.interrupt.InterruptionViewModel
import com.antidoom.app.ui.theme.AntiDoomThemeFor

/**
 * Повноекранне переривання поверх реальних додатків. Запускається службою моніторингу з фону
 * (дозвіл SYSTEM_ALERT_WINDOW) і відображає наявний 4-етапний Compose-сценарій.
 */
class InterruptionActivity : ComponentActivity() {

    private val interruptionViewModel: InterruptionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyIntent(intent)
        val repo = (application as AntiDoomApp).repository
        setContent {
            val settings by repo.settings.collectAsStateWithLifecycle()
            AntiDoomThemeFor(settings.themeMode) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    InterruptionScreen(
                        onFinished = { finish() },
                        onVoluntaryBreak = { goHome() },
                        viewModel = interruptionViewModel,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    private fun applyIntent(intent: Intent?) {
        val i = intent ?: return
        val source = i.getStringExtra(EXTRA_SOURCE)?.let { runCatching { TriggerSource.valueOf(it) }.getOrNull() }
        val pkg = i.getStringExtra(EXTRA_PACKAGE)?.takeIf { it.isNotEmpty() }
        val label = i.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotEmpty() }
        val usage = i.getIntExtra(EXTRA_USAGE_SECONDS, 0)
        if (source != null || pkg != null) {
            interruptionViewModel.configureTarget(
                source = source ?: TriggerSource.APP_LAUNCH,
                targetPackage = pkg,
                targetLabel = label,
                usageSeconds = usage,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        MonitorState.interruptionVisible = true
    }

    override fun onStop() {
        super.onStop()
        MonitorState.interruptionVisible = false
        MonitorState.lastTriggerAt = System.currentTimeMillis()
    }

    /** «Зробити добровільну перерву» — виходимо на головний екран Android. */
    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(home) }
        finish()
    }

    companion object {
        const val EXTRA_SOURCE = "source"
        const val EXTRA_PACKAGE = "target_package"
        const val EXTRA_LABEL = "target_label"
        const val EXTRA_USAGE_SECONDS = "usage_seconds"

        fun intent(
            context: Context,
            source: TriggerSource,
            packageName: String,
            label: String,
            usageSeconds: Int,
        ): Intent = Intent(context, InterruptionActivity::class.java)
            .putExtra(EXTRA_SOURCE, source.name)
            .putExtra(EXTRA_PACKAGE, packageName)
            .putExtra(EXTRA_LABEL, label)
            .putExtra(EXTRA_USAGE_SECONDS, usageSeconds)
    }
}

