package com.antidoom.app.ui.tasks

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.TaskResult
import com.antidoom.app.domain.AdaptiveEngine
import com.antidoom.app.domain.TaskGenerator
import com.antidoom.app.feedback.Signal
import com.antidoom.app.feedback.Signals
import com.antidoom.app.ui.components.Pill
import com.antidoom.app.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Математичні задачі: 3–6 обчислень з динамічним масштабуванням складності всередині сесії. */
@Composable
fun MathTask(level: Float, signals: Signals, visualCues: Boolean, onFinish: (TaskResult) -> Unit) {
    val total = remember { TaskGenerator.mathProblemCount(level) }
    var currentLevel by remember { mutableIntStateOf(level.roundToInt().coerceIn(1, 5)) }
    var index by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf(TaskGenerator.mathProblem(currentLevel)) }
    var input by remember { mutableStateOf("") }
    var shownAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var correct by remember { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf<Boolean?>(null) }
    var levelTrend by remember { mutableIntStateOf(0) }
    val reactions = remember { mutableStateListOf<Long>() }
    val levels = remember { mutableStateListOf(currentLevel) }
    val flash = rememberFlashState()
    val scope = rememberCoroutineScope()

    fun submit() {
        if (input.isEmpty() || feedback != null) return
        val rt = System.currentTimeMillis() - shownAt
        reactions += rt
        val ok = input.toIntOrNull() == problem.answer
        if (ok) correct++
        feedback = ok
        signals.fire(if (ok) Signal.CORRECT else Signal.WRONG)
        scope.launch {
            if (visualCues) launch { flash.flash(if (ok) AppColors.success else AppColors.error) }
            delay(if (ok) 650 else 1400)
            val target = AdaptiveEngine.targetReactionMs(TaskCategory.MATH, currentLevel.toFloat())
            val newLevel = when {
                ok && rt < target -> currentLevel + 1
                !ok -> currentLevel - 1
                else -> currentLevel
            }.coerceIn(1, 5)
            levelTrend = newLevel.compareTo(currentLevel)
            currentLevel = newLevel
            if (index + 1 >= total) {
                onFinish(
                    TaskResult(
                        category = TaskCategory.MATH,
                        levelUsed = level,
                        total = total,
                        correct = correct,
                        reactionTimesMs = reactions.toList(),
                        summary = "Розв'язано $correct з $total. Рівень у сесії: ${levels.joinToString(" → ")}",
                    )
                )
            } else {
                levels += newLevel
                index++
                problem = TaskGenerator.mathProblem(currentLevel)
                input = ""
                feedback = null
                shownAt = System.currentTimeMillis()
            }
        }
    }

    val boxColor by animateColorAsState(
        when (feedback) {
            true -> AppColors.success
            false -> AppColors.error
            null -> MaterialTheme.colorScheme.outline
        },
        label = "answerBorder",
    )

    Column(
        Modifier.fillMaxSize().flashOverlay(flash, visualCues).padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { i ->
                Box(
                    Modifier.size(if (i == index) 12.dp else 9.dp).clip(CircleShape).background(
                        when {
                            i < index -> MaterialTheme.colorScheme.primary
                            i == index -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Задача ${index + 1} з $total", style = MaterialTheme.typography.labelLarge)
            val arrow = when (levelTrend) { 1 -> " ↑"; -1 -> " ↓"; else -> "" }
            Pill("Рівень $currentLevel$arrow", MaterialTheme.colorScheme.secondary)
        }
        Spacer(Modifier.weight(0.6f))
        Text(
            "${problem.text} = ?",
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .fillMaxWidth(0.6f)
                .height(68.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(2.dp, boxColor, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                input.ifEmpty { "…" },
                fontSize = 34.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (feedback == null) MaterialTheme.colorScheme.onSurface else boxColor,
            )
        }
        Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) {
            when (feedback) {
                true -> Text("Правильно! ✓", color = AppColors.success, style = MaterialTheme.typography.titleSmall)
                false -> Text("Правильна відповідь: ${problem.answer}", color = AppColors.error, style = MaterialTheme.typography.titleSmall)
                null -> {}
            }
        }
        Spacer(Modifier.weight(0.4f))
        NumericKeypad(
            onDigit = { d -> if (feedback == null && input.length < 5) { input += d; signals.fire(Signal.TAP) } },
            onDelete = { if (feedback == null) input = input.dropLast(1) },
            onSubmit = ::submit,
            submitEnabled = input.isNotEmpty() && feedback == null,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NumericKeypad(
    onDigit: (String) -> Unit,
    onDelete: () -> Unit,
    onSubmit: () -> Unit,
    submitEnabled: Boolean,
) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "✓"))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    val mod = Modifier.weight(1f).height(58.dp)
                    when (key) {
                        "✓" -> Button(onClick = onSubmit, enabled = submitEnabled, modifier = mod, shape = RoundedCornerShape(16.dp)) {
                            Text("✓", fontSize = 24.sp)
                        }
                        "⌫" -> FilledTonalButton(onClick = onDelete, modifier = mod, shape = RoundedCornerShape(16.dp)) {
                            Text("⌫", fontSize = 22.sp)
                        }
                        else -> FilledTonalButton(onClick = { onDigit(key) }, modifier = mod, shape = RoundedCornerShape(16.dp)) {
                            Text(key, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

