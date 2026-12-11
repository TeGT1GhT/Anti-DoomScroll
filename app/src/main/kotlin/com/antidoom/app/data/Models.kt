package com.antidoom.app.data

/** Категорії мікро-завдань (Етап 3 — Показ завдання). */
enum class TaskCategory(
    val title: String,
    val shortTitle: String,
    val emoji: String,
    val description: String,
) {
    MATH("Математичні задачі", "Математика", "🧮", "3–6 швидких обчислень з динамічною складністю"),
    PHYSICAL("Фізичні вправи", "Вправи", "🧘", "Розтяжка, дихання «квадрат» або вправи для очей"),
    LOGIC("Логічні міні-завдання", "Логіка", "🧩", "Патерни, блоки пам'яті та числові послідовності"),
    TRIVIA("Запитання загальної ерудиції", "Ерудиція", "💡", "Коротка вікторина з цікавими фактами"),
}

enum class Difficulty(val label: String) {
    EASY("Легка"),
    MEDIUM("Середня"),
    HARD("Складна"),
    ADAPTIVE("Адаптивна"),
}

enum class TriggerMode(val label: String, val description: String) {
    ON_LAUNCH("При запуску додатка", "Переривання щойно відкривається обраний додаток"),
    INTERVAL("Після інтервалу користування", "Переривання після заданого часу безперервного користування"),
}

enum class TriggerSource(val label: String) {
    LAUNCH("Запуск застосунку"),
    INTERVAL("Інтервальний таймер"),
    FEED_SCROLL("Скролінг стрічки"),
    MANUAL("Ручний тест тригера"),
    APP_LAUNCH("Запуск обраного додатка"),
    APP_INTERVAL("Інтервал у обраному додатку"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("Системна"),
    LIGHT("Світла"),
    DARK("Темна"),
}

enum class ExerciseType(val title: String, val emoji: String, val description: String) {
    STRETCH("Розтяжка", "🙆", "М'яка розминка шиї, плечей та спини"),
    BREATHING("Дихання «квадрат»", "🌬️", "Вдих 4 с · затримка 4 с · видих 4 с · затримка 4 с"),
    EYES("Вправи для очей", "👀", "Розслаблення очних м'язів після екрана"),
}

enum class Outcome(val label: String) {
    BREAK("Добровільна перерва"),
    CONTINUE("Продовжено на 5 хв"),
    SKIPPED("Пропущено"),
}

data class AppSettings(
    val triggerMode: TriggerMode = TriggerMode.ON_LAUNCH,
    /** Інтервал користування в секундах: 15 (тест) або 5–60 хв. */
    val intervalSeconds: Int = 15 * 60,
    val feedTriggerEnabled: Boolean = true,
    val feedScrollSeconds: Int = 10,
    val enabledCategories: Set<TaskCategory> = TaskCategory.entries.toSet(),
    val exerciseDurationSec: Int = 30,
    val difficulty: Difficulty = Difficulty.ADAPTIVE,
    val soundEnabled: Boolean = true,
    val hapticEnabled: Boolean = true,
    val visualCuesEnabled: Boolean = true,
    val notificationsEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Головний перемикач «Захист активний» — моніторинг реальних додатків. */
    val protectionEnabled: Boolean = false,
)

/** Статистика адаптивного профілю для однієї категорії. */
data class CategoryStats(
    val level: Float = 2f,
    val sessions: Int = 0,
    val accuracyEma: Float = 0f,
    val reactionEmaMs: Float = 0f,
    val lastUsed: Long = 0L,
)

data class AdaptiveProfile(
    val stats: Map<TaskCategory, CategoryStats> = TaskCategory.entries.associateWith { CategoryStats() },
    val reactionEmaMs: Float = 0f,
    val accuracyEma: Float = 0f,
    val totalSessions: Int = 0,
    val lastAdjustment: String = "",
) {
    fun statsFor(category: TaskCategory): CategoryStats = stats[category] ?: CategoryStats()
}

/** Запис історії переривань (Етап 4 — Перевірка). */
data class InterruptionRecord(
    val timestamp: Long,
    val source: TriggerSource,
    val category: TaskCategory?,
    val randomMode: Boolean,
    val levelBefore: Float,
    val levelAfter: Float,
    val totalItems: Int,
    val correctItems: Int,
    val avgReactionMs: Long,
    val accuracy: Float,
    val focusScore: Float,
    val outcome: Outcome,
    val scrollSecondsBefore: Int,
    /** Назва реального додатка, у якому спрацював тригер (якщо є). */
    val targetApp: String? = null,
)

/** Результат виконання мікро-завдання, що передається на етап перевірки. */
data class TaskResult(
    val category: TaskCategory,
    val levelUsed: Float,
    val total: Int,
    val correct: Int,
    val reactionTimesMs: List<Long>,
    val summary: String,
) {
    val accuracy: Float get() = if (total == 0) 0f else correct.toFloat() / total
    val avgReactionMs: Long get() = if (reactionTimesMs.isEmpty()) 0L else reactionTimesMs.average().toLong()
}

