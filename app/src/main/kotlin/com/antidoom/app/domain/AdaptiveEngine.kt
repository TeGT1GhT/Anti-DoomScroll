package com.antidoom.app.domain

import com.antidoom.app.data.AdaptiveProfile
import com.antidoom.app.data.AppSettings
import com.antidoom.app.data.CategoryStats
import com.antidoom.app.data.Difficulty
import com.antidoom.app.data.InterruptionRecord
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.TaskResult
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Адаптивний рушій: підбирає категорію та складність наступного завдання,
 * оновлює профіль користувача за результатами (точність + час реакції).
 */
object AdaptiveEngine {

    const val MIN_LEVEL = 1f
    const val MAX_LEVEL = 5f
    private const val EMA_ALPHA = 0.35f

    data class Recommendation(
        val category: TaskCategory,
        val level: Float,
        val probabilities: Map<TaskCategory, Float>,
        val reasons: List<String>,
    )

    data class Update(
        val profile: AdaptiveProfile,
        val levelBefore: Float,
        val levelAfter: Float,
        val performance: Float,
        val explanation: String,
    )

    /** Цільовий («нормальний») час реакції на один елемент завдання. */
    fun targetReactionMs(category: TaskCategory, level: Float): Long = when (category) {
        TaskCategory.MATH -> (2600 + level * 900).toLong()
        TaskCategory.LOGIC -> (3200 + level * 1000).toLong()
        TaskCategory.TRIVIA -> (4200 + level * 700).toLong()
        TaskCategory.PHYSICAL -> 1600L
    }

    /** Рівень, з яким буде запущено завдання, з урахуванням налаштування складності. */
    fun effectiveLevel(settings: AppSettings, profile: AdaptiveProfile, category: TaskCategory): Float =
        when (settings.difficulty) {
            Difficulty.EASY -> 1.5f
            Difficulty.MEDIUM -> 3f
            Difficulty.HARD -> 4.5f
            Difficulty.ADAPTIVE -> profile.statsFor(category).level
        }

    /** Індекс фокусування 0–100: 60% точність + 40% швидкість відносно цілі. */
    fun focusIndex(accuracy: Float, reactionMs: Long, category: TaskCategory, level: Float): Float {
        val target = targetReactionMs(category, level).toFloat()
        val speed = if (reactionMs <= 0) 0.5f else (target / reactionMs).coerceIn(0f, 1.5f) / 1.5f
        return ((accuracy * 0.6f + speed * 0.4f) * 100f).coerceIn(0f, 100f)
    }

    /**
     * Обчислює ймовірності категорій для «Випадкового режиму» та обирає одну з них.
     * Правила: різноманітність, тренування слабких місць, рух після тривалого скролінгу,
     * полегшення при втомі (сповільненні реакції), новизна.
     */
    fun recommend(
        settings: AppSettings,
        profile: AdaptiveProfile,
        history: List<InterruptionRecord>,
        scrollSeconds: Int,
        random: Random? = null,
    ): Recommendation {
        val enabled = settings.enabledCategories.ifEmpty { TaskCategory.entries.toSet() }.toList()
        val weights = enabled.associateWith { 1f }.toMutableMap()
        val reasons = mutableListOf<String>()
        val recent = history.mapNotNull { it.category }.take(2)

        recent.getOrNull(0)?.let { last ->
            if (last in weights && weights.size > 1) {
                weights[last] = weights.getValue(last) * 0.35f
                reasons += "Різноманітність: «${last.shortTitle}» було щойно — його вага знижена"
            }
        }
        recent.getOrNull(1)?.let { prev ->
            if (prev in weights && weights.size > 2) weights[prev] = weights.getValue(prev) * 0.7f
        }

        enabled.forEach { c ->
            val s = profile.statsFor(c)
            if (s.sessions == 0) {
                weights[c] = weights.getValue(c) * 1.3f
            } else if (s.accuracyEma < 0.6f) {
                weights[c] = weights.getValue(c) * 1.4f
                reasons += "Точність у «${c.shortTitle}» лише ${(s.accuracyEma * 100).roundToInt()}% — тренуємо слабке місце"
            }
        }

        if (TaskCategory.PHYSICAL in weights) {
            if (scrollSeconds >= 90) {
                weights[TaskCategory.PHYSICAL] = weights.getValue(TaskCategory.PHYSICAL) * 1.8f
                reasons += "Тривалий скролінг (${formatDuration(scrollSeconds)}) — тілу та очам потрібен рух"
            }
            val target = profile.stats.entries.filter { it.value.sessions > 0 }
                .map { targetReactionMs(it.key, it.value.level) }.average()
            if (!target.isNaN() && profile.reactionEmaMs > target * 1.3) {
                weights[TaskCategory.PHYSICAL] = weights.getValue(TaskCategory.PHYSICAL) * 1.5f
                reasons += "Час реакції сповільнився — ознака втоми, пропонуємо легше навантаження"
            }
        }

        val sum = weights.values.sum().takeIf { it > 0f } ?: 1f
        val probabilities = weights.mapValues { it.value / sum }
        val chosen = if (random != null) {
            var r = random.nextFloat()
            probabilities.entries.firstOrNull { r -= it.value; r <= 0f }?.key ?: probabilities.keys.last()
        } else {
            probabilities.maxByOrNull { it.value }!!.key
        }
        if (reasons.isEmpty()) reasons += "Збалансований вибір: усі категорії мають рівні шанси"
        val level = effectiveLevel(settings, profile, chosen)
        return Recommendation(chosen, level, probabilities, reasons.distinct())
    }

    /** Оновлює профіль після завершеного завдання. */
    fun update(
        profile: AdaptiveProfile,
        result: TaskResult,
        adaptive: Boolean,
        now: Long = System.currentTimeMillis(),
    ): Update {
        val category = result.category
        val stats = profile.statsFor(category)
        val target = targetReactionMs(category, result.levelUsed).toFloat()
        val reaction = result.avgReactionMs.toFloat().takeIf { it > 0f } ?: target * 1.5f
        val speed = (target / reaction).coerceIn(0.3f, 1.5f)
        val performance = (result.accuracy * 0.7f + (speed / 1.5f) * 0.3f).coerceIn(0f, 1f)

        val delta = when {
            performance >= 0.85f -> 0.5f
            performance >= 0.70f -> 0.25f
            performance >= 0.50f -> 0f
            performance >= 0.35f -> -0.25f
            else -> -0.5f
        }
        val before = stats.level
        val after = if (adaptive) (before + delta).coerceIn(MIN_LEVEL, MAX_LEVEL) else before

        val newStats = CategoryStats(
            level = after,
            sessions = stats.sessions + 1,
            accuracyEma = ema(stats.accuracyEma, result.accuracy, stats.sessions == 0),
            reactionEmaMs = ema(stats.reactionEmaMs, reaction, stats.sessions == 0),
            lastUsed = now,
        )
        val first = profile.totalSessions == 0
        val explanation = buildString {
            append("Точність ${(result.accuracy * 100).roundToInt()}%, ")
            append("реакція ${result.avgReactionMs} мс (ціль ${target.toLong()} мс) → ")
            append("продуктивність ${(performance * 100).roundToInt()}%. ")
            if (!adaptive) {
                append("Фіксована складність — рівень «${category.shortTitle}» не змінюється.")
            } else when {
                after > before -> append("Рівень «${category.shortTitle}» підвищено: ${fmt(before)} → ${fmt(after)}.")
                after < before -> append("Рівень «${category.shortTitle}» знижено: ${fmt(before)} → ${fmt(after)}.")
                else -> append("Рівень «${category.shortTitle}» стабільний: ${fmt(after)}.")
            }
        }
        val newProfile = profile.copy(
            stats = profile.stats + (category to newStats),
            reactionEmaMs = ema(profile.reactionEmaMs, reaction, first),
            accuracyEma = ema(profile.accuracyEma, result.accuracy, first),
            totalSessions = profile.totalSessions + 1,
            lastAdjustment = explanation,
        )
        return Update(newProfile, before, after, performance, explanation)
    }

    private fun ema(old: Float, value: Float, first: Boolean) =
        if (first) value else old + EMA_ALPHA * (value - old)

    fun fmt(level: Float): String = String.format(java.util.Locale.US, "%.1f", level)

    fun levelLabel(level: Float): String = when {
        level < 1.75f -> "Легкий"
        level < 2.75f -> "Нижче середнього"
        level < 3.5f -> "Середній"
        level < 4.25f -> "Вище середнього"
        else -> "Складний"
    }
}

fun formatDuration(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return when {
        m == 0 -> "$s с"
        s == 0 -> "$m хв"
        else -> "$m хв $s с"
    }
}

