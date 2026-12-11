package com.antidoom.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.antidoom.app.AntiDoomApp
import com.antidoom.app.data.AppSettings
import com.antidoom.app.data.TriggerMode
import com.antidoom.app.data.TriggerSource
import com.antidoom.app.monitor.MonitorController
import com.antidoom.app.monitor.MonitorState
import com.antidoom.app.monitor.PermissionChecks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Координатор головного екрана: відновлює службу моніторингу та обробляє
 * ручний тест тригера або відкриття зі сповіщення.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as AntiDoomApp).repository

    val settings: StateFlow<AppSettings> = repo.settings

    private val _pendingTrigger = MutableStateFlow<TriggerSource?>(null)
    val pendingTrigger: StateFlow<TriggerSource?> = _pendingTrigger.asStateFlow()

    private var foreground = false
    private var interruptionActive = false

    private fun fire(source: TriggerSource) {
        if (interruptionActive || _pendingTrigger.value != null) return
        _pendingTrigger.value = source
    }

    fun onColdStart(fromNotification: Boolean) {
        if (fromNotification) fire(TriggerSource.INTERVAL)
    }

    fun onNotificationOpened() = fire(TriggerSource.INTERVAL)

    fun testTriggerNow() = fire(TriggerSource.MANUAL)

    fun consumeTrigger() {
        _pendingTrigger.value = null
    }

    fun setInterruptionActive(active: Boolean) {
        interruptionActive = active
    }

    fun setForeground(value: Boolean) {
        foreground = value
    }

    /** Відновлює службу після перезапуску застосунку, якщо захист увімкнено. */
    fun ensureMonitorRunning() {
        val app = getApplication<Application>()
        if (repo.settings.value.protectionEnabled && !MonitorState.running.value &&
            PermissionChecks.hasUsageAccess(app)
        ) {
            MonitorController.start(app)
        }
    }

    /** Затримка для нагадування у фоні або null, якщо нагадування не потрібне. */
    fun backgroundReminderDelayMs(): Long? {
        val s = repo.settings.value
        if (!s.notificationsEnabled || s.triggerMode != TriggerMode.INTERVAL || interruptionActive) return null
        if (s.protectionEnabled) return null
        val remainingSec = (s.intervalSeconds - repo.sessionUsageSeconds.value).coerceAtLeast(5)
        val snoozeMs = (repo.snoozeUntil.value - System.currentTimeMillis()).coerceAtLeast(0)
        return maxOf(remainingSec * 1000L, snoozeMs)
    }
}
