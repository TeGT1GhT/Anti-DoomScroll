package com.antidoom.app.data

import android.content.Context
import com.antidoom.app.domain.AdaptiveEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Єдине джерело даних застосунку. Зберігає параметри, адаптивний профіль,
 * історію переривань та щоденний час скролінгу у SharedPreferences (JSON).
 */
class AppRepository(context: Context) {

    private val prefs = context.getSharedPreferences("antidoom_store", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _profile = MutableStateFlow(loadProfile())
    val profile: StateFlow<AdaptiveProfile> = _profile.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<InterruptionRecord>> = _history.asStateFlow()

    /** Ключ — дата у форматі ISO (yyyy-MM-dd), значення — секунди скролінгу. */
    private val _dailyScroll = MutableStateFlow(loadDailyScroll())
    val dailyScroll: StateFlow<Map<String, Int>> = _dailyScroll.asStateFlow()

    // ---- Сесійний (непостійний) стан тригерів ----
    /** Секунди активного використання з моменту останнього переривання. */
    val sessionUsageSeconds = MutableStateFlow(0)

    /** Мілісекунди скролінгу стрічки з моменту останнього переривання. */
    val sessionScrollMs = MutableStateFlow(0L)

    /** Час (epoch ms), до якого тригери відкладено («Продовжити ще на 5 хв»). */
    val snoozeUntil = MutableStateFlow(0L)

    private val recentTrivia = ArrayDeque<Int>()

    // ---- Моніторинг реальних додатків ----
    private val _monitoredPackages = MutableStateFlow(loadMonitored())
    /** Пакети додатків, обраних для моніторингу («Обрані додатки»). */
    val monitoredPackages: StateFlow<Set<String>> = _monitoredPackages.asStateFlow()

    /** Відкладення тригерів для конкретних пакетів: пакет → час завершення (epoch ms). */
    private val packageSnoozes = ConcurrentHashMap(loadPackageSnoozes())

    /** Накопичений час безперервного користування обраними додатками (мс). */
    val appUsageMs = ConcurrentHashMap<String, Long>()

    fun setMonitored(packageName: String, enabled: Boolean) {
        _monitoredPackages.update { if (enabled) it + packageName else it - packageName }
        prefs.edit().putString(KEY_MONITORED, JSONArray(_monitoredPackages.value.toList()).toString()).apply()
    }

    fun snoozePackage(packageName: String, minutes: Int) {
        packageSnoozes[packageName] = System.currentTimeMillis() + minutes * 60_000L
        val now = System.currentTimeMillis()
        packageSnoozes.entries.removeIf { it.value < now }
        val o = JSONObject()
        packageSnoozes.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString(KEY_PKG_SNOOZE, o.toString()).apply()
    }

    fun packageSnoozeUntil(packageName: String): Long = packageSnoozes[packageName] ?: 0L

    fun resetAppUsage(packageName: String) {
        appUsageMs[packageName] = 0L
    }

    private fun loadMonitored(): Set<String> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_MONITORED, "[]"))
        (0 until arr.length()).map { arr.getString(it) }.toSet()
    }.getOrDefault(emptySet())

    private fun loadPackageSnoozes(): Map<String, Long> = runCatching {
        val o = JSONObject(prefs.getString(KEY_PKG_SNOOZE, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getLong(it) }
    }.getOrDefault(emptyMap())

    // ------------------------------------------------------------------ API

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        _settings.update(transform)
        saveSettings(_settings.value)
    }

    fun updateProfile(profile: AdaptiveProfile) {
        _profile.value = profile
        saveProfile(profile)
    }

    fun addRecord(record: InterruptionRecord) {
        _history.update { (listOf(record) + it).take(MAX_HISTORY) }
        saveHistory(_history.value)
    }

    fun resetSession() {
        sessionUsageSeconds.value = 0
        sessionScrollMs.value = 0L
    }

    fun snoozeFor(minutes: Int) {
        snoozeUntil.value = System.currentTimeMillis() + minutes * 60_000L
    }

    fun rememberTrivia(index: Int) {
        recentTrivia.addLast(index)
        while (recentTrivia.size > 24) recentTrivia.removeFirst()
    }

    fun recentTrivia(): Set<Int> = recentTrivia.toSet()

    fun clearStatistics() {
        _profile.value = AdaptiveProfile()
        _history.value = emptyList()
        _dailyScroll.value = emptyMap()
        saveProfile(_profile.value)
        saveHistory(_history.value)
        saveDailyScroll(_dailyScroll.value)
        resetSession()
    }

    /** Заповнює 14 днів демонстраційних даних з поступовим покращенням показників. */
    fun seedDemoData() {
        val rnd = Random(42)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val records = mutableListOf<InterruptionRecord>()
        val scroll = mutableMapOf<String, Int>()
        val days = 14
        for (d in days - 1 downTo 1) {
            val date = today.minusDays(d.toLong())
            val progress = (days - d).toFloat() / days // 0 → 1
            scroll[date.toString()] = (3300 - progress * 2100 + rnd.nextInt(-300, 300)).toInt().coerceAtLeast(300)
            val count = 3 + rnd.nextInt(3)
            repeat(count) { i ->
                val category = TaskCategory.entries[rnd.nextInt(TaskCategory.entries.size)]
                val level = (1.5f + progress * 2.5f).coerceIn(1f, 5f)
                val accuracy = (0.55f + progress * 0.35f + rnd.nextFloat() * 0.15f - 0.07f).coerceIn(0.2f, 1f)
                val target = AdaptiveEngine.targetReactionMs(category, level)
                val reaction = (target * (1.35f - progress * 0.5f) + rnd.nextInt(-400, 400)).toLong().coerceAtLeast(500)
                val total = if (category == TaskCategory.PHYSICAL) 3 else 3 + rnd.nextInt(3)
                val correct = (accuracy * total).toInt()
                val acc = correct.toFloat() / total
                val breakChance = 0.2f + progress * 0.55f
                val ts = date.atTime(9 + i * 3, rnd.nextInt(60)).atZone(zone).toInstant().toEpochMilli()
                records += InterruptionRecord(
                    timestamp = ts,
                    source = TriggerSource.entries[rnd.nextInt(3)],
                    category = category,
                    randomMode = rnd.nextBoolean(),
                    levelBefore = level,
                    levelAfter = (level + if (acc > 0.7f) 0.25f else -0.25f).coerceIn(1f, 5f),
                    totalItems = total,
                    correctItems = correct,
                    avgReactionMs = reaction,
                    accuracy = acc,
                    focusScore = AdaptiveEngine.focusIndex(acc, reaction, category, level),
                    outcome = if (rnd.nextFloat() < breakChance) Outcome.BREAK else Outcome.CONTINUE,
                    scrollSecondsBefore = (420 - progress * 300 + rnd.nextInt(-60, 60)).toInt().coerceAtLeast(15),
                )
            }
        }
        val merged = (records + _history.value)
            .distinctBy { it.timestamp }
            .sortedByDescending { it.timestamp }
            .take(MAX_HISTORY)
        _history.value = merged
        _dailyScroll.update { scroll + it }
        // Профіль, що відповідає демонстраційній історії
        val stats = TaskCategory.entries.associateWith { c ->
            val list = merged.filter { it.category == c }
            CategoryStats(
                level = list.firstOrNull()?.levelAfter ?: 2f,
                sessions = list.size,
                accuracyEma = list.take(5).map { it.accuracy }.average().toFloat().takeUnless { it.isNaN() } ?: 0f,
                reactionEmaMs = list.take(5).map { it.avgReactionMs }.average().toFloat().takeUnless { it.isNaN() } ?: 0f,
                lastUsed = list.firstOrNull()?.timestamp ?: 0L,
            )
        }
        updateProfile(
            AdaptiveProfile(
                stats = stats,
                reactionEmaMs = merged.take(8).map { it.avgReactionMs }.average().toFloat(),
                accuracyEma = merged.take(8).map { it.accuracy }.average().toFloat(),
                totalSessions = merged.size,
                lastAdjustment = "Профіль сформовано з демонстраційних даних за 14 днів.",
            )
        )
        saveHistory(_history.value)
        saveDailyScroll(_dailyScroll.value)
    }

    // ------------------------------------------------------------ Persistence

    private fun loadSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return runCatching {
            val o = JSONObject(raw)
            val d = AppSettings()
            val cats = o.optJSONArray("categories")?.let { arr ->
                (0 until arr.length()).mapNotNull { enumOrNull<TaskCategory>(arr.getString(it)) }.toSet()
            }?.takeIf { it.isNotEmpty() } ?: d.enabledCategories
            AppSettings(
                triggerMode = enumOrNull<TriggerMode>(o.optString("triggerMode")) ?: d.triggerMode,
                intervalSeconds = if (o.has("intervalSeconds")) o.optInt("intervalSeconds", d.intervalSeconds)
                else o.optInt("intervalMinutes", d.intervalSeconds / 60) * 60,
                feedTriggerEnabled = o.optBoolean("feedTriggerEnabled", d.feedTriggerEnabled),
                feedScrollSeconds = o.optInt("feedScrollSeconds", d.feedScrollSeconds),
                enabledCategories = cats,
                exerciseDurationSec = o.optInt("exerciseDurationSec", d.exerciseDurationSec),
                difficulty = enumOrNull<Difficulty>(o.optString("difficulty")) ?: d.difficulty,
                soundEnabled = o.optBoolean("soundEnabled", d.soundEnabled),
                hapticEnabled = o.optBoolean("hapticEnabled", d.hapticEnabled),
                visualCuesEnabled = o.optBoolean("visualCuesEnabled", d.visualCuesEnabled),
                notificationsEnabled = o.optBoolean("notificationsEnabled", d.notificationsEnabled),
                themeMode = enumOrNull<ThemeMode>(o.optString("themeMode")) ?: d.themeMode,
                protectionEnabled = o.optBoolean("protectionEnabled", d.protectionEnabled),
            )
        }.getOrDefault(AppSettings())
    }

    private fun saveSettings(s: AppSettings) {
        val o = JSONObject()
            .put("triggerMode", s.triggerMode.name)
            .put("intervalSeconds", s.intervalSeconds)
            .put("feedTriggerEnabled", s.feedTriggerEnabled)
            .put("feedScrollSeconds", s.feedScrollSeconds)
            .put("categories", JSONArray(s.enabledCategories.map { it.name }))
            .put("exerciseDurationSec", s.exerciseDurationSec)
            .put("difficulty", s.difficulty.name)
            .put("soundEnabled", s.soundEnabled)
            .put("hapticEnabled", s.hapticEnabled)
            .put("visualCuesEnabled", s.visualCuesEnabled)
            .put("notificationsEnabled", s.notificationsEnabled)
            .put("themeMode", s.themeMode.name)
            .put("protectionEnabled", s.protectionEnabled)
        prefs.edit().putString(KEY_SETTINGS, o.toString()).apply()
    }

    private fun loadProfile(): AdaptiveProfile {
        val raw = prefs.getString(KEY_PROFILE, null) ?: return AdaptiveProfile()
        return runCatching {
            val o = JSONObject(raw)
            val statsObj = o.optJSONObject("stats") ?: JSONObject()
            val stats = TaskCategory.entries.associateWith { c ->
                statsObj.optJSONObject(c.name)?.let { s ->
                    CategoryStats(
                        level = s.optDouble("level", 2.0).toFloat(),
                        sessions = s.optInt("sessions", 0),
                        accuracyEma = s.optDouble("accuracyEma", 0.0).toFloat(),
                        reactionEmaMs = s.optDouble("reactionEmaMs", 0.0).toFloat(),
                        lastUsed = s.optLong("lastUsed", 0L),
                    )
                } ?: CategoryStats()
            }
            AdaptiveProfile(
                stats = stats,
                reactionEmaMs = o.optDouble("reactionEmaMs", 0.0).toFloat(),
                accuracyEma = o.optDouble("accuracyEma", 0.0).toFloat(),
                totalSessions = o.optInt("totalSessions", 0),
                lastAdjustment = o.optString("lastAdjustment", ""),
            )
        }.getOrDefault(AdaptiveProfile())
    }

    private fun saveProfile(p: AdaptiveProfile) {
        val statsObj = JSONObject()
        p.stats.forEach { (c, s) ->
            statsObj.put(
                c.name,
                JSONObject()
                    .put("level", s.level.toDouble())
                    .put("sessions", s.sessions)
                    .put("accuracyEma", s.accuracyEma.toDouble())
                    .put("reactionEmaMs", s.reactionEmaMs.toDouble())
                    .put("lastUsed", s.lastUsed)
            )
        }
        val o = JSONObject()
            .put("stats", statsObj)
            .put("reactionEmaMs", p.reactionEmaMs.toDouble())
            .put("accuracyEma", p.accuracyEma.toDouble())
            .put("totalSessions", p.totalSessions)
            .put("lastAdjustment", p.lastAdjustment)
        prefs.edit().putString(KEY_PROFILE, o.toString()).apply()
    }

    private fun loadHistory(): List<InterruptionRecord> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                InterruptionRecord(
                    timestamp = o.getLong("ts"),
                    source = enumOrNull<TriggerSource>(o.optString("source")) ?: TriggerSource.MANUAL,
                    category = enumOrNull<TaskCategory>(o.optString("category")),
                    randomMode = o.optBoolean("random"),
                    levelBefore = o.optDouble("levelBefore", 2.0).toFloat(),
                    levelAfter = o.optDouble("levelAfter", 2.0).toFloat(),
                    totalItems = o.optInt("total"),
                    correctItems = o.optInt("correct"),
                    avgReactionMs = o.optLong("reaction"),
                    accuracy = o.optDouble("accuracy", 0.0).toFloat(),
                    focusScore = o.optDouble("focus", 0.0).toFloat(),
                    outcome = enumOrNull<Outcome>(o.optString("outcome")) ?: Outcome.CONTINUE,
                    scrollSecondsBefore = o.optInt("scroll"),
                    targetApp = o.optString("app").takeIf { it.isNotEmpty() },
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveHistory(list: List<InterruptionRecord>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("ts", r.timestamp)
                    .put("source", r.source.name)
                    .put("category", r.category?.name ?: "")
                    .put("random", r.randomMode)
                    .put("levelBefore", r.levelBefore.toDouble())
                    .put("levelAfter", r.levelAfter.toDouble())
                    .put("total", r.totalItems)
                    .put("correct", r.correctItems)
                    .put("reaction", r.avgReactionMs)
                    .put("accuracy", r.accuracy.toDouble())
                    .put("focus", r.focusScore.toDouble())
                    .put("outcome", r.outcome.name)
                    .put("scroll", r.scrollSecondsBefore)
                    .put("app", r.targetApp ?: "")
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    private fun loadDailyScroll(): Map<String, Int> {
        val raw = prefs.getString(KEY_SCROLL, null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.getInt(it) }
        }.getOrDefault(emptyMap())
    }

    private fun saveDailyScroll(map: Map<String, Int>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString(KEY_SCROLL, o.toString()).apply()
    }

    companion object {
        private const val KEY_SETTINGS = "settings"
        private const val KEY_PROFILE = "profile"
        private const val KEY_HISTORY = "history"
        private const val KEY_SCROLL = "daily_scroll"
        private const val KEY_MONITORED = "monitored_packages"
        private const val KEY_PKG_SNOOZE = "package_snoozes"
        private const val MAX_HISTORY = 400

        fun dayOf(timestamp: Long): LocalDate =
            Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
    }
}

private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
    if (name.isNullOrEmpty()) null else runCatching { enumValueOf<T>(name) }.getOrNull()

