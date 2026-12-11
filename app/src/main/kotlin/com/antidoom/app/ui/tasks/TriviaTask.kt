package com.antidoom.app.ui.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.TaskResult
import com.antidoom.app.domain.TaskGenerator
import com.antidoom.app.domain.TriviaItem
import com.antidoom.app.feedback.Signal
import com.antidoom.app.feedback.Signals
import com.antidoom.app.ui.theme.AppColors
import kotlinx.coroutines.launch

/** Запитання загальної ерудиції: вікторина з відліком часу та цікавими фактами. */
@Composable
fun TriviaTask(
    items: List<TriviaItem>,
    level: Float,
    signals: Signals,
    visualCues: Boolean,
    onFinish: (TaskResult) -> Unit,
) {
    val secondsPerQuestion = remember { TaskGenerator.triviaSecondsPerQuestion(level) }
    var index by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableIntStateOf(NOT_ANSWERED) }
    var correct by remember { mutableIntStateOf(0) }
    val reactions = remember { mutableStateListOf<Long>() }
    val timer = remember { Animatable(1f) }
    val flash = rememberFlashState()
    val scope = rememberCoroutineScope()

    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onFinish(TaskResult(TaskCategory.TRIVIA, level, 0, 0, emptyList(), "Немає запитань")) }
        return
    }
    val item = items[index]

    fun answer(i: Int) {
        if (chosen != NOT_ANSWERED) return
        val elapsed = ((1f - timer.value) * secondsPerQuestion * 1000).toLong()
        chosen = i
        scope.launch { timer.stop() }
        reactions += if (i == TIMEOUT) secondsPerQuestion * 1000L else elapsed.coerceAtLeast(1)
        val ok = i == item.correctIndex
        if (ok) correct++
        signals.fire(if (ok) Signal.CORRECT else Signal.WRONG)
        if (visualCues) scope.launch { flash.flash(if (ok) AppColors.success else AppColors.error) }
    }

    LaunchedEffect(index) {
        chosen = NOT_ANSWERED
        timer.snapTo(1f)
        timer.animateTo(0f, tween(secondsPerQuestion * 1000, easing = LinearEasing))
        if (chosen == NOT_ANSWERED) answer(TIMEOUT)
    }

    Column(
        Modifier.fillMaxSize().flashOverlay(flash, visualCues).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Запитання ${index + 1} з ${items.size}", style = MaterialTheme.typography.labelLarge, color = AppColors.trivia, modifier = Modifier.weight(1f))
            val left = kotlin.math.ceil(timer.value * secondsPerQuestion).toInt()
            Text("⏳ $left с", style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(8.dp))
        val barColor = when {
            timer.value > 0.5f -> AppColors.success
            timer.value > 0.2f -> AppColors.trivia
            else -> AppColors.error
        }
        LinearProgressIndicator(
            progress = { timer.value },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {},
        )
        Spacer(Modifier.height(20.dp))
        Text(item.question.question, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item.options.forEachIndexed { i, option ->
                val answered = chosen != NOT_ANSWERED
                val borderColor = when {
                    !answered -> MaterialTheme.colorScheme.outlineVariant
                    i == item.correctIndex -> AppColors.success
                    i == chosen -> AppColors.error
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                val letter = "АБВГ"[i]
                OutlinedCard(
                    onClick = { answer(i) },
                    enabled = !answered,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(if (answered && (i == chosen || i == item.correctIndex)) 2.5.dp else 1.dp, borderColor),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$letter.", fontWeight = FontWeight.Bold, color = AppColors.trivia)
                        Spacer(Modifier.padding(start = 10.dp))
                        Text(option, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (answered && i == item.correctIndex) Text("✓", color = AppColors.success, fontWeight = FontWeight.Bold)
                        if (answered && i == chosen && i != item.correctIndex) Text("✗", color = AppColors.error, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        AnimatedVisibility(chosen != NOT_ANSWERED, enter = fadeIn() + expandVertically()) {
            Column {
                Spacer(Modifier.height(16.dp))
                if (chosen == TIMEOUT) {
                    Text("Час вичерпано ⌛", style = MaterialTheme.typography.titleSmall, color = AppColors.error)
                    Spacer(Modifier.height(8.dp))
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = AppColors.trivia.copy(alpha = 0.14f)),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("💡 Цікавий факт", style = MaterialTheme.typography.titleSmall, color = AppColors.trivia)
                        Spacer(Modifier.height(6.dp))
                        Text(item.question.fact, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = {
                            if (index + 1 >= items.size) {
                                onFinish(
                                    TaskResult(
                                        category = TaskCategory.TRIVIA,
                                        levelUsed = level,
                                        total = items.size,
                                        correct = correct,
                                        reactionTimesMs = reactions.toList(),
                                        summary = "Правильних відповідей: $correct з ${items.size}",
                                    )
                                )
                            } else {
                                index++
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                    ) { Text(if (index + 1 >= items.size) "Завершити" else "Наступне запитання") }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

private const val NOT_ANSWERED = -1
private const val TIMEOUT = -2

