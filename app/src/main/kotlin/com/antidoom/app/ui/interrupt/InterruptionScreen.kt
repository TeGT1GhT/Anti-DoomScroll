package com.antidoom.app.ui.interrupt

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.antidoom.app.data.AppSettings
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.TriggerSource
import com.antidoom.app.domain.AdaptiveEngine
import com.antidoom.app.domain.formatDuration
import com.antidoom.app.feedback.Signal
import com.antidoom.app.feedback.Signals
import com.antidoom.app.feedback.rememberSignals
import com.antidoom.app.ui.components.Pill
import com.antidoom.app.ui.components.StatTile
import com.antidoom.app.ui.components.color
import com.antidoom.app.ui.components.formatReaction
import com.antidoom.app.ui.tasks.GetReadyCountdown
import com.antidoom.app.ui.tasks.LogicTask
import com.antidoom.app.ui.tasks.MathTask
import com.antidoom.app.ui.tasks.PhysicalTask
import com.antidoom.app.ui.tasks.TriviaTask
import com.antidoom.app.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Повноекранне переривання: Етапи 2–4 та добровільна перерва. */
@Composable
fun InterruptionScreen(
    onFinished: () -> Unit,
    onVoluntaryBreak: (() -> Unit)? = null,
    viewModel: InterruptionViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val signals = rememberSignals(settings)
    val context = LocalContext.current
    var finished by remember { mutableStateOf(false) }
    val finish = {
        if (!finished) {
            finished = true
            onFinished()
        }
    }

    LaunchedEffect(Unit) {
        if (!viewModel.triggerSignalPlayed) {
            viewModel.triggerSignalPlayed = true
            signals.fire(Signal.TRIGGER)
        }
    }

    BackHandler(enabled = true) {
        if (state.stage is Stage.Break) {
            viewModel.finishBreak()
            finish()
        } else {
            Toast.makeText(context, "Завершіть завдання або натисніть «Пропустити»", Toast.LENGTH_SHORT).show()
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AnimatedContent(
            targetState = state.stage,
            contentKey = { it::class },
            transitionSpec = { (slideInHorizontally { it / 4 } + fadeIn()) togetherWith fadeOut() },
            label = "stage",
        ) { stage ->
            when (stage) {
                Stage.ModeSelection -> ModeSelection(
                    state = state,
                    settings = settings,
                    onCategory = viewModel::chooseCategory,
                    onRandom = viewModel::chooseRandom,
                    onSkip = { viewModel.skip(); finish() },
                )
                is Stage.Task -> TaskHost(
                    stage = stage,
                    settings = settings,
                    signals = signals,
                    onFinish = viewModel::onTaskFinished,
                    onSkip = { viewModel.skip(); finish() },
                )
                is Stage.Verification -> Verification(
                    stage = stage,
                    targetLabel = state.targetLabel,
                    onBreak = {
                        viewModel.takeBreak()
                        if (onVoluntaryBreak != null) {
                            onVoluntaryBreak()
                        }
                    },
                    onContinue = { viewModel.continueFiveMinutes(); finish() },
                )
                is Stage.Break -> BreakScreen(stage) {
                    viewModel.finishBreak()
                    finish()
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Етап 2

@Composable
private fun ModeSelection(
    state: InterruptionUiState,
    settings: AppSettings,
    onCategory: (TaskCategory) -> Unit,
    onRandom: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PulseBadge(visualCues = settings.visualCuesEnabled)
        Spacer(Modifier.height(12.dp))
        val pillText = if (state.targetLabel != null) {
            "Тригер: ${state.source.label} · ${state.targetLabel}"
        } else {
            "Тригер: ${state.source.label}"
        }
        Pill(pillText, MaterialTheme.colorScheme.tertiary)
        Spacer(Modifier.height(12.dp))
        Text("Час для свідомої паузи", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            triggerMessage(state),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))

        // Випадковий режим (керований алгоритмом)
        val rec = state.recommendation
        Card(
            onClick = onRandom,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        ) {
            Box(
                Modifier.fillMaxWidth().background(
                    Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary))
                ).padding(18.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🎲", fontSize = 30.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Випадковий режим", style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text("Керований алгоритмом", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Найімовірніше: ${rec.category.emoji} ${rec.category.shortTitle} · рівень ${AdaptiveEngine.fmt(rec.level)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                    Text(
                        rec.reasons.first(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "або оберіть категорію вручну",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        val categories = TaskCategory.entries
        for (row in categories.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { c ->
                    val enabled = c in settings.enabledCategories
                    Card(
                        onClick = { onCategory(c) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f).height(150.dp).alpha(if (enabled) 1f else 0.45f),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = c.color().copy(alpha = 0.14f)),
                        border = BorderStroke(1.dp, c.color().copy(alpha = 0.35f)),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(c.emoji, fontSize = 28.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (enabled) c.description else "Вимкнено в параметрах",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onSkip) {
            Text("Пропустити цього разу", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun triggerMessage(state: InterruptionUiState): String = when (state.source) {
    TriggerSource.APP_LAUNCH ->
        "Ви відкрили «${state.targetLabel ?: "обраний додаток"}». Зробіть коротку вправу для уваги, щоб вхід у додаток був свідомим."
    TriggerSource.APP_INTERVAL ->
        "Ви провели в «${state.targetLabel ?: "обраному додатку"}» ${formatDuration(state.usageSeconds)}. Зупиніться на хвилину й перемкніть увагу."
    TriggerSource.FEED_SCROLL ->
        "Ви скролили стрічку ${formatDuration(state.scrollSeconds)}. Коротке завдання допоможе перервати автоматизм і повернути увагу."
    TriggerSource.INTERVAL ->
        "Минув інтервал використання (${formatDuration(state.usageSeconds)}). Зупиніться на хвилину й перемкніть увагу."
    TriggerSource.LAUNCH ->
        "Перш ніж почати, зробіть коротку вправу для уваги — так вхід у застосунок стане свідомим."
    TriggerSource.MANUAL ->
        "Тестовий запуск тригера. Оберіть режим, щоб пройти повний цикл переривання."
}

@Composable
private fun PulseBadge(visualCues: Boolean) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val pulse by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "p")
    val primary = MaterialTheme.colorScheme.primary
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (visualCues) {
                for (k in 0..1) {
                    val f = (pulse + k * 0.5f) % 1f
                    drawCircle(primary.copy(alpha = (1f - f) * 0.35f), radius = size.minDimension / 4 + f * size.minDimension / 4)
                }
            }
            drawCircle(primary, radius = size.minDimension / 4)
            val w = size.minDimension / 22
            val h = size.minDimension / 5
            drawRect(Color.White, Offset(center.x - w * 2f, center.y - h / 2), androidx.compose.ui.geometry.Size(w * 1.4f, h))
            drawRect(Color.White, Offset(center.x + w * 0.6f, center.y - h / 2), androidx.compose.ui.geometry.Size(w * 1.4f, h))
        }
    }
}

// ------------------------------------------------------------------ Етап 3

@Composable
private fun TaskHost(
    stage: Stage.Task,
    settings: AppSettings,
    signals: Signals,
    onFinish: (com.antidoom.app.data.TaskResult) -> Unit,
    onSkip: () -> Unit,
) {
    var started by remember(stage) { mutableStateOf(stage.category == TaskCategory.PHYSICAL) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stage.category.emoji, fontSize = 22.sp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(stage.category.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    (if (stage.randomMode) "Випадковий режим · " else "") +
                        "рівень ${AdaptiveEngine.fmt(stage.level)} (${AdaptiveEngine.levelLabel(stage.level)})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onSkip) { Text("Пропустити") }
        }
        if (stage.randomMode && stage.reasons.isNotEmpty()) {
            Text(
                "🤖 " + stage.reasons.first(),
                modifier = Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f)) {
            if (!started) {
                GetReadyCountdown(stage.category.title, stage.category.description, signals) { started = true }
            } else {
                val cues = settings.visualCuesEnabled
                when (stage.category) {
                    TaskCategory.MATH -> MathTask(stage.level, signals, cues, onFinish)
                    TaskCategory.PHYSICAL -> PhysicalTask(stage.level, settings.exerciseDurationSec, stage.suggestedExercise, signals, cues, onFinish)
                    TaskCategory.LOGIC -> LogicTask(stage.level, signals, cues, onFinish)
                    TaskCategory.TRIVIA -> TriviaTask(stage.trivia, stage.level, signals, cues, onFinish)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Етап 4

@Composable
private fun Verification(
    stage: Stage.Verification,
    targetLabel: String? = null,
    onBreak: () -> Unit,
    onContinue: () -> Unit,
) {
    val r = stage.result
    val accuracyPct = (r.accuracy * 100).roundToInt()
    val good = r.accuracy >= 0.5f
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedCheck(if (good) AppColors.success else AppColors.trivia)
        Spacer(Modifier.height(10.dp))
        Text("Перевірка", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(
            if (good) "Завдання виконано!" else "Завдання завершено",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(r.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Точність", "$accuracyPct%", Modifier.weight(1f), AppColors.success, "${r.correct} з ${r.total}")
            StatTile("Час реакції", formatReaction(r.avgReactionMs), Modifier.weight(1f), AppColors.math, "у середньому")
            StatTile("Фокус", "${stage.focusScore.roundToInt()}", Modifier.weight(1f), AppColors.logic, "індекс 0–100")
        }
        Spacer(Modifier.height(14.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Column(Modifier.padding(16.dp)) {
                val u = stage.update
                val arrow = when {
                    u.levelAfter > u.levelBefore -> "↑"
                    u.levelAfter < u.levelBefore -> "↓"
                    else -> "→"
                }
                Text("🧠 Профіль адаптивності оновлено", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Рівень «${r.category.shortTitle}»: ${AdaptiveEngine.fmt(u.levelBefore)} $arrow ${AdaptiveEngine.fmt(u.levelAfter)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(Modifier.height(4.dp))
                Text(u.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Наступного разу алгоритм найімовірніше запропонує: ${stage.next.category.emoji} ${stage.next.category.shortTitle} (рівень ${AdaptiveEngine.fmt(stage.next.level)})",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("Що далі?", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onBreak,
            modifier = Modifier.fillMaxWidth().height(60.dp),
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🌿 Зробити добровільну перерву", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (targetLabel != null) "вийти з «$targetLabel» на головний екран (перемога)"
                    else "зараховується як перемога",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(20.dp),
        ) {
            Text(if (targetLabel != null) "Продовжити на 5 хв у «$targetLabel»" else "Продовжити ще на 5 хв")
        }
    }
}

@Composable
private fun AnimatedCheck(color: Color) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    Canvas(Modifier.size(88.dp)) {
        val p = progress.value
        drawCircle(color.copy(alpha = 0.15f), radius = size.minDimension / 2 * (0.6f + 0.4f * p))
        drawArc(color, -90f, 360f * p, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
            topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
            size = androidx.compose.ui.geometry.Size(size.width - 12.dp.toPx(), size.height - 12.dp.toPx()))
        val a = Offset(size.width * 0.3f, size.height * 0.52f)
        val b = Offset(size.width * 0.44f, size.height * 0.66f)
        val c = Offset(size.width * 0.72f, size.height * 0.38f)
        val path = Path().apply {
            moveTo(a.x, a.y)
            val t = (p * 2f).coerceIn(0f, 1f)
            if (t <= 0.4f) {
                val f = t / 0.4f
                lineTo(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)
            } else {
                lineTo(b.x, b.y)
                val f = (t - 0.4f) / 0.6f
                lineTo(b.x + (c.x - b.x) * f, b.y + (c.y - b.y) * f)
            }
        }
        drawPath(path, color, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// ------------------------------------------------------------------ Перерва

@Composable
private fun BreakScreen(stage: Stage.Break, onDone: () -> Unit) {
    var elapsedSec by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            elapsedSec = (System.currentTimeMillis() - stage.startedAt) / 1000
        }
    }
    val transition = rememberInfiniteTransition(label = "breath")
    val breath by transition.animateFloat(0.6f, 1f, infiniteRepeatable(tween(4000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Text("🏆 Перерву зараховано!", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            "Це ваша ${stage.totalBreaks}-а добровільна перерва. Чудовий вибір — мозок дякує!",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Brush.radialGradient(listOf(primary.copy(alpha = 0.35f), Color.Transparent)), radius = size.minDimension / 2)
                drawCircle(Brush.linearGradient(listOf(primary, secondary)), radius = size.minDimension / 2 * 0.7f * breath)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (breath > 0.8f) "Видих" else "Вдих", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    "%d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ідеї для перерви", style = MaterialTheme.typography.titleSmall)
                listOf(
                    "💧 Випийте склянку води",
                    "🪟 Подивіться у вікно на найдальший об'єкт",
                    "🚶 Пройдіться кімнатою або потягніться",
                    "🌬️ Зробіть 5 повільних вдихів і видихів",
                ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(20.dp)) {
            Text("Завершити перерву")
        }
    }
}

