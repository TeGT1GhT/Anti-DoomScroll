package com.antidoom.app.monitor

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow

/** Спільний стан моніторингу в межах процесу (служба ↔ UI ↔ InterruptionActivity). */
object MonitorState {
    /** Служба моніторингу запущена. */
    val running = MutableStateFlow(false)

    /** Пакет, який зараз на передньому плані (за даними UsageStatsManager). */
    val foregroundPackage = MutableStateFlow<String?>(null)

    /** InterruptionActivity зараз видима — тригери заборонені (захист від циклів). */
    @Volatile
    var interruptionVisible: Boolean = false

    @Volatile
    var lastTriggerAt: Long = 0L
}

/** Запуск і зупинка служби [AppMonitorService]. */
object MonitorController {
    fun start(context: Context) {
        val intent = Intent(context, AppMonitorService::class.java)
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, AppMonitorService::class.java))
    }
}

