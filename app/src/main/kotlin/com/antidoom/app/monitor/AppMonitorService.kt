package com.antidoom.app.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.antidoom.app.AntiDoomApp
import com.antidoom.app.InterruptionActivity
import com.antidoom.app.MainActivity
import com.antidoom.app.R
import com.antidoom.app.data.AppSettings
import com.antidoom.app.data.TriggerMode
import com.antidoom.app.data.TriggerSource
import com.antidoom.app.domain.formatDuration
import com.antidoom.app.notify.IntervalNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Фонова служба (foregroundServiceType="specialUse"), яка щосекунди визначає активний додаток
 * через [UsageStatsManager.queryEvents] і запускає [InterruptionActivity] для обраних додатків.
 */
class AppMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private val repo by lazy { (application as AntiDoomApp).repository }
    private lateinit var detector: ForegroundAppDetector

    private var lastForeground: String? = null
    private val lastSeen = HashMap<String, Long>()
    private val awaitingSnoozeEnd = HashSet<String>()
    private var lastNotificationText = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        detector = ForegroundAppDetector(getSystemService(UsageStatsManager::class.java))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            repo.updateSettings { it.copy(protectionEnabled = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        val settings = repo.settings.value
        if (!settings.protectionEnabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        val started = try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else 0
            lastNotificationText = notificationText(settings)
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(lastNotificationText), type)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Не вдалося запустити службу на передньому плані", e)
            false
        }
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        MonitorState.running.value = true
        if (loopJob?.isActive != true) loopJob = scope.launch { monitorLoop() }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        MonitorState.running.value = false
        MonitorState.foregroundPackage.value = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ Моніторинг

    private suspend fun monitorLoop() {
        val power = getSystemService(PowerManager::class.java)
        var lastTick = SystemClock.elapsedRealtime()
        while (scope.isActive) {
            delay(POLL_MS)
            val nowElapsed = SystemClock.elapsedRealtime()
            val delta = (nowElapsed - lastTick).coerceIn(0L, 3_000L)
            lastTick = nowElapsed

            val settings = repo.settings.value
            if (!settings.protectionEnabled) {
                withContext(Dispatchers.Main) { stopSelf() }
                return
            }
            refreshNotification(settings)
            if (!PermissionChecks.hasUsageAccess(this)) continue

            val foreground = if (power?.isInteractive != false) detector.poll(System.currentTimeMillis()) else null
            MonitorState.foregroundPackage.value = foreground
            handleForeground(foreground, delta, settings)
        }
    }

    private suspend fun handleForeground(fg: String?, delta: Long, settings: AppSettings) {
        val previous = lastForeground
        lastForeground = fg
        if (fg == null) return
        // Захист від циклів: ніколи не перериваємо власний застосунок / InterruptionActivity.
        if (fg == packageName || MonitorState.interruptionVisible) return
        if (fg !in repo.monitoredPackages.value) return

        val now = System.currentTimeMillis()
        // «Безперервне» користування скидається, якщо додаток не використовувався понад 2 хв.
        if (now - (lastSeen[fg] ?: 0L) > CONTINUITY_RESET_MS) repo.resetAppUsage(fg)
        lastSeen[fg] = now
        val usedMs = (repo.appUsageMs[fg] ?: 0L) + delta
        repo.appUsageMs[fg] = usedMs

        val snoozed = now < repo.packageSnoozeUntil(fg)
        if (now - MonitorState.lastTriggerAt < TRIGGER_COOLDOWN_MS) return

        when (settings.triggerMode) {
            TriggerMode.ON_LAUNCH -> {
                if (snoozed) {
                    awaitingSnoozeEnd += fg
                    return
                }
                val entered = previous != fg
                if (entered || fg in awaitingSnoozeEnd) {
                    awaitingSnoozeEnd -= fg
                    trigger(fg, TriggerSource.APP_LAUNCH, usedMs)
                }
            }
            TriggerMode.INTERVAL -> {
                if (!snoozed && usedMs >= settings.intervalSeconds * 1000L) {
                    trigger(fg, TriggerSource.APP_INTERVAL, usedMs)
                }
            }
        }
    }

    private suspend fun trigger(packageName: String, source: TriggerSource, usedMs: Long) {
        MonitorState.lastTriggerAt = System.currentTimeMillis()
        repo.resetAppUsage(packageName)
        val label = InstalledApps.labelOf(this, packageName)
        val intent = InterruptionActivity.intent(this, source, packageName, label, (usedMs / 1000).toInt())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        Log.i(TAG, "Тригер ${source.name} для $packageName")
        withContext(Dispatchers.Main) {
            try {
                startActivity(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Не вдалося відкрити InterruptionActivity", e)
            }
        }
        // Резервний варіант, якщо система заблокувала запуск з фону.
        scope.launch {
            delay(FALLBACK_CHECK_MS)
            if (!MonitorState.interruptionVisible) showFallbackNotification(intent, label)
        }
    }

    // ------------------------------------------------------------------ Сповіщення

    private fun notificationText(settings: AppSettings): String {
        val count = repo.monitoredPackages.value.size
        val mode = when (settings.triggerMode) {
            TriggerMode.ON_LAUNCH -> "при запуску"
            TriggerMode.INTERVAL -> "після ${formatDuration(settings.intervalSeconds)}"
        }
        return if (count == 0) "Оберіть додатки для моніторингу" else "Обраних додатків: $count · переривання $mode"
    }

    private fun refreshNotification(settings: AppSettings) {
        val text = notificationText(settings)
        if (text == lastNotificationText) return
        lastNotificationText = text
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(text)) }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 10, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 11, Intent(this, AppMonitorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Протидумскролінгу: моніторинг активний")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .addAction(0, "Зупинити", stop)
            .build()
    }

    private fun showFallbackNotification(intent: Intent, label: String) {
        if (!IntervalNotifier.hasPermission(this)) return
        val pi = PendingIntent.getActivity(
            this, 12, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, IntervalNotifier.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Час для свідомої паузи · $label")
            .setContentText("Натисніть, щоб виконати коротке мікро-завдання.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(FALLBACK_NOTIFICATION_ID, n)
        } catch (e: SecurityException) {
            // дозвіл на сповіщення відкликано
        }
    }

    companion object {
        private const val TAG = "AppMonitorService"
        const val CHANNEL_ID = "app_monitoring"
        const val ACTION_STOP = "com.antidoom.app.action.STOP_MONITORING"
        private const val NOTIFICATION_ID = 42
        private const val FALLBACK_NOTIFICATION_ID = 43
        private const val POLL_MS = 1_000L
        private const val TRIGGER_COOLDOWN_MS = 4_000L
        private const val FALLBACK_CHECK_MS = 2_500L
        private const val CONTINUITY_RESET_MS = 120_000L

        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Моніторинг додатків",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Постійне сповіщення, поки активний захист від думскролінгу" }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }
}

/**
 * Визначає додаток на передньому плані за подіями ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
 * за останні 10 секунд (під час першого опитування — за останню годину).
 */
class ForegroundAppDetector(private val usm: UsageStatsManager?) {
    private var current: String? = null
    private var lastEventTs = 0L
    private var initialized = false

    fun poll(now: Long): String? {
        val manager = usm ?: return current
        val window = if (initialized) 10_000L else 3_600_000L
        initialized = true
        val events = runCatching { manager.queryEvents(now - window, now) }.getOrNull() ?: return current
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            @Suppress("DEPRECATION")
            val resumed = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (resumed && event.timeStamp >= lastEventTs) {
                current = event.packageName
                lastEventTs = event.timeStamp
            }
        }
        return current
    }
}

