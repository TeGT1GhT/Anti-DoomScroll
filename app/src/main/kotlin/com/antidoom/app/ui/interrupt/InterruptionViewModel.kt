package com.antidoom.app.ui.interrupt

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.antidoom.app.AntiDoomApp
import com.antidoom.app.data.AppSettings
import com.antidoom.app.data.Difficulty
import com.antidoom.app.data.ExerciseType
import com.antidoom.app.data.InterruptionRecord
import com.antidoom.app.data.Outcome
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.TaskResult
import com.antidoom.app.data.TriggerSource
import com.antidoom.app.domain.AdaptiveEngine
import com.antidoom.app.domain.TaskGenerator
import com.antidoom.app.domain.TriviaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlin.random.Random

/** Етапи переривання: 2 — Вибір режиму, 3 — Показ завдання, 4 — Перевірка, далі — перерва. */
sealed interface Stage {
    data object ModeSelection : Stage
    data class Task(
        val category: TaskCategory,
        val level: Float,
        val randomMode: Boolean,
        val reasons: List<String>,
        val suggestedExercise: ExerciseType,
        val trivia: List<TriviaItem>,
    ) : Stage

    data class Verification(
        val result: TaskResult,
        val update: AdaptiveEngine.Update,
        val randomMode: Boolean,
        val focusScore: Float,
        val next: AdaptiveEngine.Recommendation,
    ) : Stage

    data class Break(val startedAt: Long, val totalBreaks: Int) : Stage
}

data class InterruptionUiState(
    val source: TriggerSource,
    val scrollSeconds: Int,
    val usageSeconds: Int,
    val targetPackage: String? = null,
    val targetLabel: String? = null,
    val stage: Stage,
    val recommendation: AdaptiveEngine.Recommendation,
)

class InterruptionViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    private val repo = (application as AntiDoomApp).repository
    private val random = Random(System.nanoTime())

    val settings: StateFlow<AppSettings> = repo.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, repo.settings.value)

    private var source: TriggerSource = savedStateHandle.get<String>("source")
        ?.let { runCatching { TriggerSource.valueOf(it) }.getOrNull() } ?: TriggerSource.MANUAL

    private var targetPackage: String? = savedStateHandle.get<String>("target_package")?.takeIf { it.isNotEmpty() }
    private var targetLabel: String? = savedStateHandle.get<String>("target_label")?.takeIf { it.isNotEmpty() }
    private var appUsageSeconds: Int = savedStateHandle.get<Int>("usage_seconds") ?: 0

    private var scrollSecondsAtTrigger = if (targetPackage != null) {
        maxOf(appUsageSeconds, (repo.sessionScrollMs.value / 1000).toInt())
    } else {
        (repo.sessionScrollMs.value / 1000).toInt()
    }

    private var usageSecondsAtTrigger = if (targetPackage != null && appUsageSeconds > 0) {
        appUsageSeconds
    } else {
        repo.sessionUsageSeconds.value
    }

    private val _state = MutableStateFlow(
        InterruptionUiState(
            source = source,
            scrollSeconds = scrollSecondsAtTrigger,
            usageSeconds = usageSecondsAtTrigger,
            targetPackage = targetPackage,
            targetLabel = targetLabel,
            stage = Stage.ModeSelection,
            recommendation = recommendation(),
        )
    )
    val state: StateFlow<InterruptionUiState> = _state.asStateFlow()

    var triggerSignalPlayed = false

    fun configureTarget(
        source: TriggerSource,
        targetPackage: String?,
        targetLabel: String?,
        usageSeconds: Int,
    ) {
        this.source = source
        this.targetPackage = targetPackage
        this.targetLabel = targetLabel
        this.appUsageSeconds = usageSeconds
        this.scrollSecondsAtTrigger = if (targetPackage != null) {
            maxOf(usageSeconds, (repo.sessionScrollMs.value / 1000).toInt())
        } else {
            (repo.sessionScrollMs.value / 1000).toInt()
        }
        this.usageSecondsAtTrigger = if (targetPackage != null && usageSeconds > 0) {
            usageSeconds
        } else {
            repo.sessionUsageSeconds.value
        }
        _state.update {
            it.copy(
                source = source,
                scrollSeconds = scrollSecondsAtTrigger,
                usageSeconds = usageSecondsAtTrigger,
                targetPackage = targetPackage,
                targetLabel = targetLabel,
            )
        }
    }

    private fun recommendation(rnd: Random? = null) = AdaptiveEngine.recommend(
        settings = repo.settings.value,
        profile = repo.profile.value,
        history = repo.history.value,
        scrollSeconds = scrollSecondsAtTrigger,
        random = rnd,
    )

    fun chooseCategory(category: TaskCategory) = startTask(category, randomMode = false, reasons = emptyList())

    fun chooseRandom() {
        val rec = recommendation(random)
        startTask(rec.category, randomMode = true, reasons = rec.reasons)
    }

    private fun startTask(category: TaskCategory, randomMode: Boolean, reasons: List<String>) {
        val s = repo.settings.value
        val level = AdaptiveEngine.effectiveLevel(s, repo.profile.value, category)
        val exercise = suggestExercise()
        val trivia = if (category == TaskCategory.TRIVIA) {
            TaskGenerator.trivia(level, repo.recentTrivia(), random).also { list ->
                list.forEach { repo.rememberTrivia(it.bankIndex) }
            }
        } else emptyList()
        _state.update {
            it.copy(stage = Stage.Task(category, level, randomMode, reasons, exercise, trivia))
        }
    }

    /** Після тривалого скролінгу — очі, при втомі — дихання, інакше випадково. */
    private fun suggestExercise(): ExerciseType = when {
        scrollSecondsAtTrigger >= 120 -> ExerciseType.EYES
        repo.profile.value.reactionEmaMs > 6000f -> ExerciseType.BREATHING
        else -> ExerciseType.entries.random(random)
    }

    fun onTaskFinished(result: TaskResult) {
        val current = _state.value.stage as? Stage.Task ?: return
        val s = repo.settings.value
        val update = AdaptiveEngine.update(repo.profile.value, result, adaptive = s.difficulty == Difficulty.ADAPTIVE)
        repo.updateProfile(update.profile)
        val focus = AdaptiveEngine.focusIndex(result.accuracy, result.avgReactionMs, result.category, result.levelUsed)
        val next = AdaptiveEngine.recommend(s, update.profile, pseudoHistory(result.category), 0)
        _state.update {
            it.copy(stage = Stage.Verification(result, update, current.randomMode, focus, next))
        }
    }

    private fun pseudoHistory(last: TaskCategory): List<InterruptionRecord> =
        listOf(record(last, Outcome.CONTINUE, 0f, 0f, null)) + repo.history.value

    private fun record(
        category: TaskCategory?,
        outcome: Outcome,
        before: Float,
        after: Float,
        result: TaskResult?,
        randomMode: Boolean = false,
        focus: Float = 0f,
    ) = InterruptionRecord(
        timestamp = System.currentTimeMillis(),
        source = source,
        category = category,
        randomMode = randomMode,
        levelBefore = before,
        levelAfter = after,
        totalItems = result?.total ?: 0,
        correctItems = result?.correct ?: 0,
        avgReactionMs = result?.avgReactionMs ?: 0L,
        accuracy = result?.accuracy ?: 0f,
        focusScore = focus,
        outcome = outcome,
        scrollSecondsBefore = scrollSecondsAtTrigger,
        targetApp = targetLabel,
    )

    private fun saveOutcome(outcome: Outcome) {
        val v = _state.value.stage as? Stage.Verification ?: return
        repo.addRecord(
            record(
                category = v.result.category,
                outcome = outcome,
                before = v.update.levelBefore,
                after = v.update.levelAfter,
                result = v.result,
                randomMode = v.randomMode,
                focus = v.focusScore,
            )
        )
        repo.resetSession()
        targetPackage?.let { repo.resetAppUsage(it) }
    }

    /** «Зробити добровільну перерву» — зараховується як перемога. */
    fun takeBreak() {
        saveOutcome(Outcome.BREAK)
        val breaks = repo.history.value.count { it.outcome == Outcome.BREAK }
        _state.update { it.copy(stage = Stage.Break(System.currentTimeMillis(), breaks)) }
    }

    /** «Продовжити на 5 хв» — тригери відкладаються на 5 хвилин. */
    fun continueFiveMinutes() {
        saveOutcome(Outcome.CONTINUE)
        val pkg = targetPackage
        if (pkg != null) {
            repo.snoozePackage(pkg, 5)
        } else {
            repo.snoozeFor(5)
        }
    }

    fun finishBreak() {
        repo.resetSession()
        targetPackage?.let { repo.resetAppUsage(it) }
    }

    fun skip() {
        val stage = _state.value.stage
        val category = (stage as? Stage.Task)?.category
        repo.addRecord(record(category, Outcome.SKIPPED, 0f, 0f, null))
        repo.resetSession()
        val pkg = targetPackage
        if (pkg != null) {
            repo.resetAppUsage(pkg)
            repo.snoozePackage(pkg, 1)
        } else {
            repo.snoozeFor(1)
        }
    }
}

