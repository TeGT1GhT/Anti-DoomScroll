package com.antidoom.app.ui.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antidoom.app.data.ExerciseType
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.TaskResult
import com.antidoom.app.domain.ExercisePlan
import com.antidoom.app.domain.TaskGenerator
import com.antidoom.app.feedback.Signal
import com.antidoom.app.feedback.Signals
import com.antidoom.app.ui.components.Pill
import com.antidoom.app.ui.theme.AppColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Фізичні вправи: розтяжка, дихання «квадрат», вправи для очей + перевірки уваги. */
@Composable
fun PhysicalTask(
    level: Float,
    durationSec: Int,
    suggested: ExerciseType,
    signals: Signals,
    visualCues: Boolean,
    onFinish: (TaskResult) -> Unit,
) {
    var selected by remember { mutableStateOf(suggested) }
    var plan by remember { mutableStateOf<ExercisePlan?>(null) }

    val current = plan
    if (current == null) {
        ExercisePicker(selected, suggested, durationSec, onSelect = { selected = it }) {
            plan = TaskGenerator.exercisePlan(selected, durationSec, level)
        }
    } else {
        ExerciseRunner(current, level, signals, visualCues, onFinish)
    }
}

@Composable
private fun ExercisePicker(
    selected: ExerciseType,
    suggested: ExerciseType,
    durationSec: Int,
    onSelect: (ExerciseType) -> Unit,
    onStart: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Оберіть вправу", style = MaterialTheme.typography.titleLarge)
        Text(
            "Тривалість: $durationSec с. Під час вправи кілька разів з'явиться кнопка «Я тут!» — торкніться її якомога швидше: так ми перевіряємо увагу та час реакції.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ExerciseType.entries.forEach { type ->
            val isSel = type == selected
            Card(
                onClick = { onSelect(type) },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSel) AppColors.physical.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = if (isSel) BorderStroke(2.dp, AppColors.physical) else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(type.emoji, fontSize = 30.sp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(type.title, style = MaterialTheme.typography.titleMedium)
                        Text(type.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (type == suggested) Pill("Рекомендовано", AppColors.physical)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp)) {
            Text("Почати вправу")
        }
    }
}

@Composable
private fun ExerciseRunner(
    plan: ExercisePlan,
    level: Float,
    signals: Signals,
    visualCues: Boolean,
    onFinish: (TaskResult) -> Unit,
) {
    val totalMs = plan.durationSec * 1000L
    var elapsed by remember { mutableLongStateOf(0L) }
    var checkVisibleSince by remember { mutableLongStateOf(-1L) }
    var checksShown by remember { mutableIntStateOf(0) }
    var checkAlign by remember { mutableStateOf(Alignment.BottomEnd) }
    val reactions = remember { mutableStateListOf<Long>() }
    val flash = rememberFlashState()
    val finish by rememberUpdatedState(onFinish)

    LaunchedEffect(plan) {
        val alignments = listOf(Alignment.BottomEnd, Alignment.BottomStart, Alignment.TopEnd, Alignment.TopStart, Alignment.BottomCenter)
        val start = withFrameMillis { it }
        while (true) {
            val t = withFrameMillis { it } - start
            elapsed = t
            // Перевірки уваги
            if (checkVisibleSince < 0 && checksShown < plan.attentionChecksAt.size &&
                t >= plan.attentionChecksAt[checksShown] * 1000L
            ) {
                checkVisibleSince = t
                checkAlign = alignments[Random.nextInt(alignments.size)]
                checksShown++
                signals.fire(Signal.TICK)
            } else if (checkVisibleSince >= 0 && t - checkVisibleSince > plan.attentionWindowMs) {
                checkVisibleSince = -1L // пропущено
                signals.fire(Signal.WRONG)
                if (visualCues) launch { flash.flash(AppColors.error) }
            }
            if (t >= totalMs) break
        }
        signals.fire(Signal.COMPLETE)
        val hits = reactions.size
        val total = plan.attentionChecksAt.size
        finish(
            TaskResult(
                category = TaskCategory.PHYSICAL,
                levelUsed = level,
                total = total,
                correct = hits,
                reactionTimesMs = reactions.toList(),
                summary = "Виконано: ${plan.type.title}, ${plan.durationSec} с. Перевірки уваги: $hits з $total",
            )
        )
    }

    // Поточний крок
    var acc = 0L
    var stepIndex = plan.steps.lastIndex
    for ((i, s) in plan.steps.withIndex()) {
        acc += s.durationSec * 1000L
        if (elapsed < acc) { stepIndex = i; break }
    }
    val step = plan.steps[stepIndex]
    val stepStart = plan.steps.take(stepIndex).sumOf { it.durationSec * 1000L }
    val stepElapsed = elapsed - stepStart

    var lastStep by remember { mutableIntStateOf(0) }
    LaunchedEffect(stepIndex) {
        if (stepIndex != lastStep) {
            lastStep = stepIndex
            signals.fire(Signal.PHASE)
        }
    }

    val remainingSec = ceil((totalMs - elapsed).coerceAtLeast(0) / 1000.0).toInt()

    Column(
        Modifier.fillMaxSize().flashOverlay(flash, visualCues).padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(step.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            step.instruction,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (plan.steps.size > 1) {
            Spacer(Modifier.height(6.dp))
            Text("Крок ${stepIndex + 1} з ${plan.steps.size}", style = MaterialTheme.typography.labelMedium, color = AppColors.physical)
        }
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val side = minOf(maxWidth, maxHeight)
            Box(Modifier.width(side).aspectRatio(1f).align(Alignment.Center)) {
                val primary = MaterialTheme.colorScheme.primary
                val track = MaterialTheme.colorScheme.surfaceVariant
                val onSurface = MaterialTheme.colorScheme.onSurface
                Canvas(Modifier.fillMaxSize()) {
                    // Кільце загального прогресу
                    val sw = 8.dp.toPx()
                    val arc = Size(size.width - sw, size.height - sw)
                    drawArc(track, -90f, 360f, false, Offset(sw / 2, sw / 2), arc, style = Stroke(sw))
                    drawArc(AppColors.physical, -90f, 360f * (elapsed.toFloat() / totalMs).coerceIn(0f, 1f), false,
                        Offset(sw / 2, sw / 2), arc, style = Stroke(sw, cap = StrokeCap.Round))
                    when (plan.type) {
                        ExerciseType.BREATHING -> drawBreathing(elapsed, primary, track)
                        ExerciseType.EYES -> drawEyes(stepElapsed, step.motion, primary, track)
                        ExerciseType.STRETCH -> drawStretch(stepElapsed, step.motion, onSurface, primary)
                    }
                }
                if (plan.type == ExerciseType.BREATHING) {
                    val phase = ((elapsed % 16_000) / 4_000).toInt()
                    val phaseLeft = 4 - ((elapsed % 4_000) / 1_000).toInt()
                    var lastPhase by remember { mutableIntStateOf(0) }
                    LaunchedEffect(phase) {
                        if (phase != lastPhase) { lastPhase = phase; signals.fire(Signal.PHASE) }
                    }
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            listOf("Вдих", "Затримка", "Видих", "Затримка")[phase],
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Text("$phaseLeft", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                Text(
                    "$remainingSec с",
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = checkVisibleSince >= 0,
                    modifier = Modifier.align(checkAlign).padding(8.dp),
                    enter = scaleIn() + fadeIn(),
                    exit = scaleOut() + fadeOut(),
                ) {
                    val pulse = rememberInfiniteTransition(label = "pulse")
                    val s by pulse.animateFloat(1f, 1.12f, infiniteRepeatable(tween(400), RepeatMode.Reverse), label = "s")
                    Button(
                        onClick = {
                            if (checkVisibleSince >= 0) {
                                reactions += (elapsed - checkVisibleSince).coerceAtLeast(1)
                                checkVisibleSince = -1L
                                signals.fire(Signal.CORRECT)
                            }
                        },
                        modifier = Modifier.scale(s),
                        shape = RoundedCornerShape(50),
                    ) { Text("👆 Я тут!", fontSize = 16.sp) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Перевірки уваги: ${reactions.size} з ${plan.attentionChecksAt.size}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }
}

private fun ease(x: Float): Float = (1 - cos(x * PI.toFloat())) / 2f

/** Дихання «квадрат»: точка рухається по сторонах квадрата, коло дихає разом із фазами. */
private fun DrawScope.drawBreathing(t: Long, color: Color, track: Color) {
    val c = Offset(size.width / 2, size.height / 2)
    val side = size.minDimension * 0.58f
    val tl = Offset(c.x - side / 2, c.y - side / 2)
    drawRoundRect(track, tl, Size(side, side), androidx.compose.ui.geometry.CornerRadius(24f), style = Stroke(4.dp.toPx()))
    val phase = ((t % 16_000) / 4_000).toInt()
    val f = (t % 4_000) / 4_000f
    val rMin = side * 0.22f
    val rMax = side * 0.42f
    val r = when (phase) {
        0 -> rMin + (rMax - rMin) * ease(f)
        1 -> rMax
        2 -> rMax - (rMax - rMin) * ease(f)
        else -> rMin
    }
    drawCircle(color.copy(alpha = 0.18f), r * 1.18f, c)
    drawCircle(color, r, c)
    val bl = Offset(tl.x, tl.y + side)
    val tr = Offset(tl.x + side, tl.y)
    val br = Offset(tl.x + side, tl.y + side)
    val dot = when (phase) {
        0 -> lerp(bl, tl, f)
        1 -> lerp(tl, tr, f)
        2 -> lerp(tr, br, f)
        else -> lerp(br, bl, f)
    }
    drawCircle(Color.White, 11.dp.toPx(), dot)
    drawCircle(color, 8.dp.toPx(), dot)
}

private fun lerp(a: Offset, b: Offset, f: Float) = Offset(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)

/** Вправи для очей: точка рухається вісімкою / горизонтально / вертикально / по колу. */
private fun DrawScope.drawEyes(t: Long, motion: Int, color: Color, track: Color) {
    val c = Offset(size.width / 2, size.height / 2)
    val ax = size.width * 0.32f
    val ay = size.height * 0.30f
    fun pos(time: Long): Offset {
        val w = (time % 4_000) / 4_000f * 2f * PI.toFloat()
        return when (motion) {
            0 -> Offset(c.x + ax * sin(w), c.y + ay * 0.6f * sin(2 * w))
            1 -> Offset(c.x + ax * sin(w), c.y)
            2 -> Offset(c.x, c.y + ay * sin(w))
            3 -> Offset(c.x + ax * 0.8f * cos(w), c.y + ay * 0.8f * sin(w))
            else -> c
        }
    }
    // Контур траєкторії
    if (motion in 0..3) {
        val guide = Path()
        for (i in 0..80) {
            val p = pos((i / 80f * 4_000).toLong())
            if (i == 0) guide.moveTo(p.x, p.y) else guide.lineTo(p.x, p.y)
        }
        drawPath(guide, track, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        for (k in 6 downTo 1) {
            drawCircle(color.copy(alpha = 0.08f * (7 - k)), (14 - k).dp.toPx(), pos(t - k * 60L))
        }
        drawCircle(color, 16.dp.toPx(), pos(t))
        drawCircle(Color.White, 5.dp.toPx(), pos(t))
    } else {
        // «Погляд удалину»: концентричні хвилі, що віддаляються
        for (k in 0 until 4) {
            val f = ((t % 3_000) / 3_000f + k / 4f) % 1f
            drawCircle(color.copy(alpha = (1f - f) * 0.5f), size.minDimension * 0.08f + f * size.minDimension * 0.32f, c, style = Stroke(3.dp.toPx()))
        }
        drawCircle(color, 6.dp.toPx(), c)
    }
}

/** Розтяжка: анімована фігурка, що демонструє рух. */
private fun DrawScope.drawStretch(t: Long, motion: Int, body: Color, accent: Color) {
    val h = size.height
    val cx = size.width / 2
    val wave = sin((t % 4_000) / 4_000f * 2f * PI.toFloat())
    val up = (wave + 1f) / 2f
    val sw = 7.dp.toPx()

    val bend = if (motion == 3) wave * 22f else 0f
    val headTilt = if (motion == 0) wave * 28f else 0f
    val shrug = if (motion == 1) up * h * 0.04f else 0f
    val armAngle = when (motion) {
        2 -> 25f + 150f * up
        3 -> 165f
        else -> 22f
    }

    val hip = Offset(cx, h * 0.62f)
    val torso = h * 0.22f
    fun rot(dx: Float, dy: Float, deg: Float): Offset {
        val r = Math.toRadians(deg.toDouble())
        return Offset((dx * cos(r) - dy * sin(r)).toFloat(), (dx * sin(r) + dy * cos(r)).toFloat())
    }
    val neck = hip + rot(0f, -torso, bend)
    val shoulder = neck + rot(0f, torso * 0.12f, bend) - Offset(0f, shrug)
    val headCenter = neck + rot(0f, -h * 0.075f, bend + headTilt)
    val armLen = h * 0.2f

    // Ноги
    drawLine(body, hip, Offset(cx - h * 0.08f, h * 0.84f), sw, StrokeCap.Round)
    drawLine(body, hip, Offset(cx + h * 0.08f, h * 0.84f), sw, StrokeCap.Round)
    // Тулуб
    drawLine(if (motion == 3) accent else body, hip, neck, sw, StrokeCap.Round)
    // Руки
    val armColor = if (motion == 1 || motion == 2) accent else body
    val la = Math.toRadians((armAngle - bend).toDouble())
    val ra = Math.toRadians((armAngle + bend).toDouble())
    drawLine(armColor, shoulder, shoulder + Offset((-sin(la) * armLen).toFloat(), (cos(la) * armLen).toFloat()), sw, StrokeCap.Round)
    drawLine(armColor, shoulder, shoulder + Offset((sin(ra) * armLen).toFloat(), (cos(ra) * armLen).toFloat()), sw, StrokeCap.Round)
    // Голова
    drawLine(body, neck, headCenter, sw * 0.8f, StrokeCap.Round)
    drawCircle(if (motion == 0) accent else body, h * 0.055f, headCenter)
}
