package com.antidoom.app.ui.adaptivity

import android.app.Application
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.antidoom.app.AntiDoomApp
import com.antidoom.app.data.AdaptiveProfile
import com.antidoom.app.data.Difficulty
import com.antidoom.app.data.InterruptionRecord
import com.antidoom.app.data.Outcome
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.domain.AdaptiveEngine
import com.antidoom.app.ui.components.EmptyState
import com.antidoom.app.ui.components.Pill
import com.antidoom.app.ui.components.RingGauge
import com.antidoom.app.ui.components.ScreenHeader
import com.antidoom.app.ui.components.SectionCard
import com.antidoom.app.ui.components.Sparkline
import com.antidoom.app.ui.components.color
import com.antidoom.app.ui.theme.AppColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class AdaptivityUi(
    val profile: AdaptiveProfile = AdaptiveProfile(),
    val recommendation: AdaptiveEngine.Recommendation? = null,
    val reactionTrend: List<Float> = emptyList(),
    val history: List<InterruptionRecord> = emptyList(),
    val difficulty: Difficulty = Difficulty.ADAPTIVE,
    val enabled: Set<TaskCategory> = TaskCategory.entries.toSet(),
)

class AdaptivityViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as AntiDoomApp).repository

    val ui: StateFlow<AdaptivityUi> = combine(repo.settings, repo.profile, repo.history, repo.sessionScrollMs) { s, p, h, scroll ->
        val completed = h.filter { it.outcome != Outcome.SKIPPED && it.category != null }
        AdaptivityUi(
            profile = p,
            recommendation = AdaptiveEngine.recommend(s, p, h, (scroll / 1000).toInt()),
            reactionTrend = completed.take(12).reversed().map { it.avgReactionMs.toFloat() },
            history = h.take(40),
            difficulty = s.difficulty,
            enabled = s.enabledCategories,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdaptivityUi())
}

/** Адаптивність: панель алгоритму в реальному часі. */
@Composable
fun AdaptivityScreen(viewModel: AdaptivityViewModel = viewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val p = ui.profile

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenHeader("Адаптивність", "Як алгоритм підлаштовує складність і тип наступного завдання") }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Card(
                    Modifier.weight(1f).height(150.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = AppColors.math.copy(alpha = 0.12f)),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Час реакції", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (p.totalSessions == 0) "—" else "${p.reactionEmaMs.roundToInt()} мс",
                            style = MaterialTheme.typography.headlineSmall,
                            color = AppColors.math,
                            fontWeight = FontWeight.Bold,
                        )
                        Text("ковзне середнє", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Sparkline(ui.reactionTrend, AppColors.math, Modifier.fillMaxWidth().height(32.dp))
                    }
                }
                Card(
                    Modifier.weight(1f).height(150.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = AppColors.success.copy(alpha = 0.12f)),
                ) {
                    Row(Modifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Точність", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${p.totalSessions} сесій", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        RingGauge(p.accuracyEma, AppColors.success, size = 78.dp, stroke = 9.dp) {
                            Text(
                                if (p.totalSessions == 0) "—" else "${(p.accuracyEma * 100).roundToInt()}%",
                                style = MaterialTheme.typography.titleMedium,
                                color = AppColors.success,
                            )
                        }
                    }
                }
            }
        }

        ui.recommendation?.let { rec ->
            item {
                SectionCard(title = "Наступне завдання", subtitle = "Прогноз «Випадкового режиму» на цей момент") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(rec.category.emoji, style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(rec.category.title, style = MaterialTheme.typography.titleMedium, color = rec.category.color())
                            Text(
                                "Рівень ${AdaptiveEngine.fmt(rec.level)} · ${AdaptiveEngine.levelLabel(rec.level)}" +
                                    if (ui.difficulty != Difficulty.ADAPTIVE) " (фіксовано: ${ui.difficulty.label})" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Ймовірності вибору", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    TaskCategory.entries.forEach { c ->
                        val prob = rec.probabilities[c] ?: 0f
                        ProbabilityBar(c, prob, enabled = c in ui.enabled)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Чому так", style = MaterialTheme.typography.labelLarge)
                    rec.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 3.dp)) }
                }
            }
        }

        item {
            SectionCard(title = "Рівні складності за категоріями", subtitle = "Шкала 1–5, оновлюється після кожного завдання") {
                TaskCategory.entries.forEachIndexed { i, c ->
                    val st = p.statsFor(c)
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${c.emoji} ${c.shortTitle}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("рівень ${AdaptiveEngine.fmt(st.level)}", style = MaterialTheme.typography.labelLarge, color = c.color())
                    }
                    Spacer(Modifier.height(6.dp))
                    LevelBar(st.level, c.color())
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (st.sessions == 0) "Ще немає даних"
                        else "Сесій: ${st.sessions} · точність ${(st.accuracyEma * 100).roundToInt()}% · реакція ${st.reactionEmaMs.roundToInt()} мс",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (p.lastAdjustment.isNotBlank()) {
            item {
                SectionCard(title = "Останнє коригування") {
                    Text(p.lastAdjustment, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        item {
            SectionCard(title = "Як працює алгоритм") {
                listOf(
                    "Продуктивність = 70% точності + 30% швидкості відносно цільового часу реакції для рівня.",
                    "≥ 85% → рівень +0.5 · ≥ 70% → +0.25 · 50–70% → без змін · < 50% → −0.25 · < 35% → −0.5.",
                    "У математиці складність також змінюється між задачами: швидка правильна відповідь → +1, помилка → −1.",
                    "Випадковий режим знижує вагу щойно використаної категорії (×0.35) для різноманітності.",
                    "Категорії з точністю < 60% отримують вагу ×1.4 — тренуємо слабкі місця.",
                    "Після ≥ 90 с скролінгу або сповільнення реакції (> 130% цілі) зростає вага фізичних вправ.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp)) }
            }
        }

        item {
            Text(
                "Історія переривань",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }
        if (ui.history.isEmpty()) {
            item { EmptyState("Переривань ще не було. Натисніть «Тестувати тригер зараз» на вкладці «Стрічка».") }
        } else {
            items(ui.history) { r -> HistoryRow(r) }
        }
    }
}

@Composable
private fun ProbabilityBar(category: TaskCategory, prob: Float, enabled: Boolean) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(category.shortTitle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(92.dp),
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.weight(1f).height(10.dp)) {
            drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
            drawRoundRect(
                category.color(),
                size = Size(size.width * prob.coerceIn(0f, 1f), size.height),
                cornerRadius = CornerRadius(size.height / 2),
            )
        }
        Text(
            if (enabled) "${(prob * 100).roundToInt()}%" else "вимк.",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(48.dp).padding(start = 8.dp),
        )
    }
}

@Composable
private fun LevelBar(level: Float, color: Color) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val gap = 4.dp.toPx()
        val w = (size.width - gap * 4) / 5
        for (i in 0 until 5) {
            val fill = (level - i).coerceIn(0f, 1f)
            val x = i * (w + gap)
            drawRoundRect(track, Offset(x, 0f), Size(w, size.height), CornerRadius(size.height / 2))
            if (fill > 0f) drawRoundRect(color, Offset(x, 0f), Size(w * fill, size.height), CornerRadius(size.height / 2))
        }
    }
}

@Composable
private fun HistoryRow(r: InterruptionRecord) {
    val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.forLanguageTag("uk"))
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(r.category?.emoji ?: "⏭️", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    r.category?.shortTitle ?: "Без завдання",
                    style = MaterialTheme.typography.titleSmall,
                )
                val sourceText = if (r.targetApp != null) "${r.source.label} (${r.targetApp})" else r.source.label
                Text(
                    "${fmt.format(Date(r.timestamp))} · $sourceText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (r.outcome != Outcome.SKIPPED) {
                    Text(
                        "Точність ${(r.accuracy * 100).roundToInt()}% · ${r.avgReactionMs} мс · рівень ${AdaptiveEngine.fmt(r.levelBefore)}→${AdaptiveEngine.fmt(r.levelAfter)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            val color = when (r.outcome) {
                Outcome.BREAK -> AppColors.success
                Outcome.CONTINUE -> AppColors.trivia
                Outcome.SKIPPED -> MaterialTheme.colorScheme.outline
            }
            Pill(
                when (r.outcome) {
                    Outcome.BREAK -> "Перерва"
                    Outcome.CONTINUE -> "+5 хв"
                    Outcome.SKIPPED -> "Пропуск"
                },
                color,
            )
        }
    }
}
