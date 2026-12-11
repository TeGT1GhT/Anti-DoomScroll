package com.antidoom.app.ui.metrics

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.antidoom.app.AntiDoomApp
import com.antidoom.app.data.AppRepository
import com.antidoom.app.data.InterruptionRecord
import com.antidoom.app.data.Outcome
import com.antidoom.app.ui.components.BarChart
import com.antidoom.app.ui.components.EmptyState
import com.antidoom.app.ui.components.LegendDot
import com.antidoom.app.ui.components.LineChart
import com.antidoom.app.ui.components.RingGauge
import com.antidoom.app.ui.components.ScreenHeader
import com.antidoom.app.ui.components.SectionCard
import com.antidoom.app.ui.components.StatTile
import com.antidoom.app.ui.components.plural
import com.antidoom.app.ui.theme.AppColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

data class MetricsUi(
    val hasData: Boolean = false,
    val labels: List<String> = emptyList(),
    val scrollMinutes: List<Float> = emptyList(),
    val todayScrollMin: Float = 0f,
    val scrollReductionPct: Float? = null,
    val scrollBeforeFirst: Int? = null,
    val scrollBeforeRecent: Int? = null,
    val breakRatePerDay: List<Float?> = emptyList(),
    val overallBreakRate: Float = 0f,
    val breaksThisWeek: Int = 0,
    val interruptionsThisWeek: Int = 0,
    val focusPerDay: List<Float?> = emptyList(),
    val focusNow: Float? = null,
    val focusImprovement: Float? = null,
)

class MetricsViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as AntiDoomApp).repository

    val ui: StateFlow<MetricsUi> = combine(repo.history, repo.dailyScroll) { history, scroll ->
        compute(history, scroll)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MetricsUi())

    fun seedDemo() = repo.seedDemoData()

    private fun compute(history: List<InterruptionRecord>, scroll: Map<String, Int>): MetricsUi {
        val today = LocalDate.now()
        val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val dayNames = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд")
        val labels = days.map { if (it == today) "Сьогодні" else dayNames[it.dayOfWeek.value - 1] }
        val byDay = history.groupBy { AppRepository.dayOf(it.timestamp) }
        val counted = history

        // 1) Скорочення часу скролінгу
        val scrollMinutes = days.map { (scroll[it.toString()] ?: 0) / 60f }
        val scrollDays = scroll.entries.filter { it.value > 0 }.sortedBy { it.key }
        val reduction = if (scrollDays.size >= 2) {
            val n = minOf(3, scrollDays.size / 2).coerceAtLeast(1)
            val base = scrollDays.take(n).map { it.value }.average()
            val recent = scrollDays.takeLast(n).map { it.value }.average()
            if (base > 0) ((base - recent) / base * 100).toFloat() else null
        } else null
        val completedChrono = history.filter { it.outcome != Outcome.SKIPPED }.sortedBy { it.timestamp }
        val half = completedChrono.size / 2
        val before1 = completedChrono.take(half).map { it.scrollSecondsBefore }.averageOrNull()
        val before2 = completedChrono.drop(half).map { it.scrollSecondsBefore }.averageOrNull()

        // 2) Частота добровільних перерв
        val breakRate = days.map { d ->
            val list = byDay[d].orEmpty()
            if (list.isEmpty()) null else list.count { it.outcome == Outcome.BREAK } * 100f / list.size
        }
        val week = days.flatMap { byDay[it].orEmpty() }
        val overall = if (counted.isEmpty()) 0f else counted.count { it.outcome == Outcome.BREAK }.toFloat() / counted.size

        // 3) Покращення фокусування
        val focusPerDay = days.map { d ->
            byDay[d].orEmpty().filter { it.outcome != Outcome.SKIPPED && it.category != null }
                .map { it.focusScore }.averageOrNull()?.toFloat()
        }
        val focusDays = completedChrono.groupBy { AppRepository.dayOf(it.timestamp) }.toSortedMap()
            .values.map { list -> list.map { it.focusScore }.average() }
        val improvement = if (focusDays.size >= 2) {
            val n = minOf(3, focusDays.size / 2).coerceAtLeast(1)
            (focusDays.takeLast(n).average() - focusDays.take(n).average()).toFloat()
        } else if (completedChrono.size >= 2) {
            (completedChrono.last().focusScore - completedChrono.first().focusScore)
        } else null
        val focusNow = week.filter { it.outcome != Outcome.SKIPPED && it.category != null }
            .map { it.focusScore }.averageOrNull()?.toFloat()

        return MetricsUi(
            hasData = history.isNotEmpty() || scroll.isNotEmpty(),
            labels = labels,
            scrollMinutes = scrollMinutes,
            todayScrollMin = scrollMinutes.last(),
            scrollReductionPct = reduction,
            scrollBeforeFirst = before1?.roundToInt(),
            scrollBeforeRecent = before2?.roundToInt(),
            breakRatePerDay = breakRate,
            overallBreakRate = overall,
            breaksThisWeek = week.count { it.outcome == Outcome.BREAK },
            interruptionsThisWeek = week.size,
            focusPerDay = focusPerDay,
            focusNow = focusNow,
            focusImprovement = improvement,
        )
    }

    private fun List<Number>.averageOrNull(): Double? = if (isEmpty()) null else map { it.toDouble() }.average()
}

/** Показники успіху: скорочення скролінгу, частота добровільних перерв, покращення фокусування. */
@Composable
fun MetricsScreen(viewModel: MetricsViewModel = viewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenHeader("Показники успіху", "Ваш прогрес за останні 7 днів") }

        if (!ui.hasData) {
            item {
                SectionCard {
                    EmptyState("Даних ще немає. Скрольте стрічку та проходьте переривання — або заповніть демо-дані, щоб побачити графіки.")
                    Button(
                        onClick = viewModel::seedDemo,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) { Text("Заповнити демо-даними") }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    "Скролінг",
                    ui.scrollReductionPct?.let { (if (it >= 0) "−" else "+") + "${abs(it).roundToInt()}%" } ?: "—",
                    Modifier.weight(1f),
                    AppColors.math,
                    "зміна часу",
                )
                StatTile(
                    "Перерви",
                    "${(ui.overallBreakRate * 100).roundToInt()}%",
                    Modifier.weight(1f),
                    AppColors.success,
                    "добровільні",
                )
                StatTile(
                    "Фокус",
                    ui.focusImprovement?.let { (if (it >= 0) "+" else "−") + abs(it).roundToInt() } ?: "—",
                    Modifier.weight(1f),
                    AppColors.logic,
                    "пунктів індексу",
                )
            }
        }

        item {
            SectionCard(title = "1. Скорочення часу скролінгу", subtitle = "Хвилини скролінгу стрічки на день") {
                BarChart(
                    values = ui.scrollMinutes,
                    labels = ui.labels,
                    color = AppColors.math,
                    valueLabel = { if (it >= 10) "${it.roundToInt()}" else "%.1f".format(it) },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Сьогодні: ${"%.1f".format(ui.todayScrollMin)} хв" +
                        (ui.scrollReductionPct?.let {
                            if (it >= 0) " · скорочення на ${it.roundToInt()}% від початкового рівня"
                            else " · зростання на ${abs(it).roundToInt()}% від початкового рівня"
                        } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (ui.scrollBeforeFirst != null && ui.scrollBeforeRecent != null) {
                    Text(
                        "Середній скролінг до переривання: ${ui.scrollBeforeFirst} с → ${ui.scrollBeforeRecent} с",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard(title = "2. Частота добровільних перерв", subtitle = "Частка переривань, що завершились перервою") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RingGauge(ui.overallBreakRate, AppColors.success, size = 92.dp) {
                        Text("${(ui.overallBreakRate * 100).roundToInt()}%", style = MaterialTheme.typography.titleMedium, color = AppColors.success)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            "${ui.breaksThisWeek} ${plural(ui.breaksThisWeek, "перерва", "перерви", "перерв")} за тиждень",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            "з ${ui.interruptionsThisWeek} ${plural(ui.interruptionsThisWeek, "переривання", "переривань", "переривань")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        LegendDot(AppColors.success, "% перерв за день")
                    }
                }
                Spacer(Modifier.height(10.dp))
                LineChart(
                    values = ui.breakRatePerDay,
                    labels = ui.labels,
                    color = AppColors.success,
                    maxY = 100f,
                    valueLabel = { "${it.roundToInt()}%" },
                )
            }
        }

        item {
            SectionCard(title = "3. Покращення фокусування", subtitle = "Індекс 0–100: точність (60%) + швидкість реакції (40%)") {
                LineChart(
                    values = ui.focusPerDay,
                    labels = ui.labels,
                    color = AppColors.logic,
                    maxY = 100f,
                    valueLabel = { "${it.roundToInt()}" },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    buildString {
                        append("Поточний індекс: ")
                        append(ui.focusNow?.roundToInt()?.toString() ?: "—")
                        ui.focusImprovement?.let {
                            append(if (it >= 0) " · покращення на " else " · зниження на ")
                            append("${abs(it).roundToInt()} п.")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            Text(
                "Порада: обирайте «Зробити добровільну перерву» частіше — саме добровільні перерви найкраще руйнують звичку бездумного скролінгу.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
