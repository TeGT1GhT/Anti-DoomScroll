package com.antidoom.app.ui.tasks

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.TaskResult
import com.antidoom.app.domain.LogicPuzzle
import com.antidoom.app.domain.ShapeKind
import com.antidoom.app.domain.ShapeToken
import com.antidoom.app.domain.TaskGenerator
import com.antidoom.app.feedback.Signal
import com.antidoom.app.feedback.Signals
import com.antidoom.app.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Логічні міні-завдання: патерни, блоки пам'яті та послідовності (3 раунди). */
@Composable
fun LogicTask(level: Float, signals: Signals, visualCues: Boolean, onFinish: (TaskResult) -> Unit) {
    val rounds = remember { TaskGenerator.logicRounds(level) }
    var index by remember { mutableIntStateOf(0) }
    var correct by remember { mutableIntStateOf(0) }
    var answered by remember { mutableStateOf(false) }
    val reactions = remember { mutableStateListOf<Long>() }
    val outcomes = remember { mutableStateListOf<Boolean>() }
    val flash = rememberFlashState()
    val scope = rememberCoroutineScope()

    fun onAnswer(ok: Boolean, reactionMs: Long, revealMs: Long) {
        if (answered) return
        answered = true
        reactions += reactionMs
        outcomes += ok
        if (ok) correct++
        signals.fire(if (ok) Signal.CORRECT else Signal.WRONG)
        scope.launch {
            if (visualCues) launch { flash.flash(if (ok) AppColors.success else AppColors.error) }
            delay(revealMs)
            if (index + 1 >= rounds.size) {
                val names = rounds.mapIndexed { i, p ->
                    val n = when (p) {
                        is LogicPuzzle.Pattern -> "патерни"
                        is LogicPuzzle.Memory -> "блоки"
                        is LogicPuzzle.NumberSequence -> "послідовності"
                    }
                    "$n ${if (outcomes.getOrNull(i) == true) "✓" else "✗"}"
                }
                onFinish(
                    TaskResult(
                        category = TaskCategory.LOGIC,
                        levelUsed = level,
                        total = rounds.size,
                        correct = correct,
                        reactionTimesMs = reactions.toList(),
                        summary = "Розв'язано $correct з ${rounds.size}: ${names.joinToString(", ")}",
                    )
                )
            } else {
                index++
                answered = false
            }
        }
    }

    val puzzle = rounds[index]
    Column(
        Modifier.fillMaxSize().flashOverlay(flash, visualCues).padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Раунд ${index + 1} з ${rounds.size}", style = MaterialTheme.typography.labelLarge, color = AppColors.logic)
        Spacer(Modifier.height(4.dp))
        Text(puzzle.title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        key(index) {
            when (puzzle) {
                is LogicPuzzle.Pattern -> PatternRound(puzzle) { ok, rt -> onAnswer(ok, rt, 1300) }
                is LogicPuzzle.Memory -> MemoryRound(puzzle, signals) { ok, rt -> onAnswer(ok, rt, 1400) }
                is LogicPuzzle.NumberSequence -> SequenceRound(puzzle) { ok, rt -> onAnswer(ok, rt, 2000) }
            }
        }
    }
}

// ------------------------------------------------------------------ Patterns

@Composable
private fun PatternRound(p: LogicPuzzle.Pattern, onAnswer: (Boolean, Long) -> Unit) {
    val shownAt = remember { System.currentTimeMillis() }
    var chosen by remember { mutableIntStateOf(-1) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(20.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                p.sequence.forEach { t -> ShapeView(t, Modifier.weight(1f).aspectRatio(1f)) }
                Box(
                    Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                        .border(2.dp, AppColors.logic, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (chosen >= 0) ShapeView(p.options[p.correctIndex], Modifier.fillMaxSize().padding(4.dp))
                    else Text("?", fontWeight = FontWeight.Bold, color = AppColors.logic, fontSize = 20.sp)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Text("Оберіть фігуру, що продовжує патерн:", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            p.options.forEachIndexed { i, t ->
                val border = when {
                    chosen < 0 -> MaterialTheme.colorScheme.outlineVariant
                    i == p.correctIndex -> AppColors.success
                    i == chosen -> AppColors.error
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                OutlinedCard(
                    onClick = {
                        if (chosen < 0) {
                            chosen = i
                            onAnswer(i == p.correctIndex, System.currentTimeMillis() - shownAt)
                        }
                    },
                    modifier = Modifier.weight(1f).aspectRatio(1f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(if (chosen >= 0 && (i == chosen || i == p.correctIndex)) 3.dp else 1.dp, border),
                ) {
                    ShapeView(t, Modifier.fillMaxSize().padding(14.dp))
                }
            }
        }
    }
}

@Composable
fun ShapeView(token: ShapeToken, modifier: Modifier = Modifier) {
    val color = AppColors.shapes[token.colorIndex % AppColors.shapes.size]
    Canvas(modifier) { drawShape(token.shape, color) }
}

private fun DrawScope.drawShape(shape: ShapeKind, color: Color) {
    val s = size.minDimension
    val c = Offset(size.width / 2, size.height / 2)
    val r = s * 0.42f
    when (shape) {
        ShapeKind.CIRCLE -> drawCircle(color, r, c)
        ShapeKind.SQUARE -> drawRoundRect(color, Offset(c.x - r * 0.88f, c.y - r * 0.88f), Size(r * 1.76f, r * 1.76f), CornerRadius(r * 0.2f))
        ShapeKind.TRIANGLE -> drawPath(polygon(c, r, 3, -90f), color)
        ShapeKind.DIAMOND -> drawPath(polygon(c, r, 4, -90f), color)
        ShapeKind.HEXAGON -> drawPath(polygon(c, r, 6, 0f), color)
        ShapeKind.STAR -> drawPath(star(c, r), color)
    }
}

private fun polygon(c: Offset, r: Float, n: Int, startDeg: Float) = Path().apply {
    for (i in 0 until n) {
        val a = (startDeg + 360f / n * i) * PI.toFloat() / 180f
        val p = Offset(c.x + r * cos(a), c.y + r * sin(a))
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

private fun star(c: Offset, r: Float) = Path().apply {
    for (i in 0 until 10) {
        val rr = if (i % 2 == 0) r else r * 0.45f
        val a = (-90f + 36f * i) * PI.toFloat() / 180f
        val p = Offset(c.x + rr * cos(a), c.y + rr * sin(a))
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

// ------------------------------------------------------------------ Memory blocks

@Composable
private fun MemoryRound(m: LogicPuzzle.Memory, signals: Signals, onAnswer: (Boolean, Long) -> Unit) {
    var showing by remember { mutableStateOf(true) }
    var recallStart by remember { mutableLongStateOf(0L) }
    val selected = remember { mutableStateListOf<Int>() }
    var done by remember { mutableStateOf(false) }
    val countdown = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        countdown.animateTo(0f, tween(m.showMs.toInt(), easing = LinearEasing))
        showing = false
        recallStart = System.currentTimeMillis()
        signals.fire(Signal.PHASE)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (showing) "Запам'ятайте ${m.targets.size} клітинок…"
            else if (!done) "Торкніться клітинок, що світилися (${selected.size}/${m.targets.size})"
            else "Правильні клітинки підсвічено",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { if (showing) countdown.value else 0f },
            modifier = Modifier.fillMaxWidth(0.6f).height(4.dp).clip(RoundedCornerShape(2.dp)),
            color = AppColors.logic,
        )
        Spacer(Modifier.height(16.dp))
        Column(
            Modifier.widthIn(max = 340.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (row in 0 until m.gridSize) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (col in 0 until m.gridSize) {
                        val idx = row * m.gridSize + col
                        val isTarget = idx in m.targets
                        val isSelected = idx in selected
                        val target = when {
                            showing && isTarget -> AppColors.logic
                            isSelected && isTarget -> AppColors.success
                            isSelected && !isTarget -> AppColors.error
                            done && isTarget -> AppColors.logic.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                        val color by animateColorAsState(target, label = "cell")
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(color)
                                .clickable(enabled = !showing && !done && !isSelected) {
                                    selected += idx
                                    signals.fire(if (isTarget) Signal.TAP else Signal.WRONG)
                                    if (selected.size == m.targets.size) {
                                        done = true
                                        val ok = selected.toSet() == m.targets
                                        val rt = (System.currentTimeMillis() - recallStart) / m.targets.size
                                        onAnswer(ok, rt)
                                    }
                                },
                        )
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Sequences

@Composable
private fun SequenceRound(s: LogicPuzzle.NumberSequence, onAnswer: (Boolean, Long) -> Unit) {
    val shownAt = remember { System.currentTimeMillis() }
    var chosen by remember { mutableIntStateOf(-1) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (s.shown.map { it.toString() } + listOf(if (chosen >= 0) s.options[s.correctIndex].toString() else "?")).forEachIndexed { i, txt ->
                val isLast = i == s.shown.size
                Box(
                    Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (isLast) AppColors.logic.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        txt,
                        fontSize = if (txt.length > 3) 15.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isLast) AppColors.logic else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        for (row in 0 until 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (col in 0 until 2) {
                    val i = row * 2 + col
                    val border = when {
                        chosen < 0 -> MaterialTheme.colorScheme.outlineVariant
                        i == s.correctIndex -> AppColors.success
                        i == chosen -> AppColors.error
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }
                    OutlinedCard(
                        onClick = {
                            if (chosen < 0) {
                                chosen = i
                                onAnswer(i == s.correctIndex, System.currentTimeMillis() - shownAt)
                            }
                        },
                        modifier = Modifier.weight(1f).height(64.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(if (chosen >= 0 && (i == chosen || i == s.correctIndex)) 3.dp else 1.dp, border),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(s.options[i].toString(), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (chosen >= 0) {
            Spacer(Modifier.height(8.dp))
            Text("Правило: ${s.rule}", style = MaterialTheme.typography.titleSmall, color = AppColors.logic, textAlign = TextAlign.Center)
        }
    }
}

