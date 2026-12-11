package com.antidoom.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun rememberEntryProgress(key: Any?): Float {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(key) {
        anim.snapTo(0f)
        anim.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }
    return anim.value
}

/** Стовпчикова діаграма на чистому Compose Canvas. */
@Composable
fun BarChart(
    values: List<Float>,
    labels: List<String>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 170.dp,
    valueLabel: (Float) -> String = { it.toInt().toString() },
    highlightIndex: Int = values.lastIndex,
) {
    val progress = rememberEntryProgress(values)
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelStyle = TextStyle(fontSize = 10.sp, color = labelColor)
    val valueStyle = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface)

    Canvas(modifier.fillMaxWidth().height(height)) {
        if (values.isEmpty()) return@Canvas
        val bottomPad = 20.dp.toPx()
        val topPad = 16.dp.toPx()
        val chartH = size.height - bottomPad - topPad
        val maxV = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val slot = size.width / values.size
        val barW = slot * 0.56f

        for (i in 0..3) {
            val y = topPad + chartH * i / 3f
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }

        values.forEachIndexed { i, v ->
            val h = chartH * (v / maxV) * progress
            val x = slot * i + (slot - barW) / 2f
            val top = topPad + chartH - h
            val c = if (i == highlightIndex) color else color.copy(alpha = 0.45f)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(c, c.copy(alpha = c.alpha * 0.7f)), startY = top, endY = topPad + chartH),
                topLeft = Offset(x, top),
                size = Size(barW, h.coerceAtLeast(2f)),
                cornerRadius = CornerRadius(barW / 3f, barW / 3f),
            )
            if (v > 0f && progress > 0.95f) {
                val text = measurer.measure(valueLabel(v), valueStyle)
                drawText(text, topLeft = Offset(x + barW / 2 - text.size.width / 2, (top - text.size.height - 2f).coerceAtLeast(0f)))
            }
            labels.getOrNull(i)?.let { l ->
                val text = measurer.measure(l, labelStyle)
                drawText(text, topLeft = Offset(slot * i + slot / 2 - text.size.width / 2, size.height - text.size.height))
            }
        }
    }
}

/** Лінійний графік з градієнтною заливкою; null-значення пропускаються. */
@Composable
fun LineChart(
    values: List<Float?>,
    labels: List<String>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 170.dp,
    maxY: Float? = null,
    valueLabel: (Float) -> String = { it.toInt().toString() },
) {
    val progress = rememberEntryProgress(values)
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val labelStyle = TextStyle(fontSize = 10.sp, color = labelColor)
    val valueStyle = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface)

    Canvas(modifier.fillMaxWidth().height(height)) {
        if (values.isEmpty()) return@Canvas
        val bottomPad = 20.dp.toPx()
        val topPad = 18.dp.toPx()
        val chartH = size.height - bottomPad - topPad
        val top = maxY ?: (values.filterNotNull().maxOrNull() ?: 1f).coerceAtLeast(1f) * 1.15f
        val slot = size.width / values.size

        for (i in 0..3) {
            val y = topPad + chartH * i / 3f
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }
        labels.forEachIndexed { i, l ->
            val text = measurer.measure(l, labelStyle)
            drawText(text, topLeft = Offset(slot * i + slot / 2 - text.size.width / 2, size.height - text.size.height))
        }

        val points = values.mapIndexedNotNull { i, v ->
            v?.let { Offset(slot * i + slot / 2, topPad + chartH - chartH * (it / top).coerceIn(0f, 1f) * progress) }
        }
        if (points.isEmpty()) return@Canvas

        val line = Path().apply {
            points.forEachIndexed { i, p ->
                if (i == 0) moveTo(p.x, p.y) else {
                    val prev = points[i - 1]
                    val midX = (prev.x + p.x) / 2
                    cubicTo(midX, prev.y, midX, p.y, p.x, p.y)
                }
            }
        }
        if (points.size > 1) {
            val fill = Path().apply {
                addPath(line)
                lineTo(points.last().x, topPad + chartH)
                lineTo(points.first().x, topPad + chartH)
                close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0.02f)),
                startY = topPad, endY = topPad + chartH))
            drawPath(line, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        }
        val nonNull = values.withIndex().filter { it.value != null }
        points.forEachIndexed { i, p ->
            drawCircle(color, radius = 5.dp.toPx(), center = p)
            drawCircle(surface, radius = 2.5.dp.toPx(), center = p)
            if (progress > 0.95f && (i == points.lastIndex || points.size <= 7)) {
                val v = nonNull[i].value!!
                val text = measurer.measure(valueLabel(v), valueStyle)
                drawText(text, topLeft = Offset(p.x - text.size.width / 2, (p.y - text.size.height - 6f).coerceAtLeast(0f)))
            }
        }
    }
}

/** Кругова шкала прогресу (точність, частка перерв тощо). */
@Composable
fun RingGauge(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    stroke: Dp = 10.dp,
    content: @Composable () -> Unit = {},
) {
    val anim = rememberEntryProgress(progress)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val sw = stroke.toPx()
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            val tl = Offset(sw / 2, sw / 2)
            drawArc(track, -90f, 360f, false, tl, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(
                brush = Brush.sweepGradient(listOf(color.copy(alpha = 0.6f), color, color.copy(alpha = 0.6f))),
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f) * anim,
                useCenter = false,
                topLeft = tl,
                size = arcSize,
                style = Stroke(sw, cap = StrokeCap.Round),
            )
        }
        content()
    }
}

/** Мініатюрний графік тренду. */
@Composable
fun Sparkline(values: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val min = values.min()
        val max = values.max().let { if (it - min < 1e-3f) min + 1f else it }
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(i * step, size.height - (v - min) / (max - min) * size.height)
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        val last = values.last()
        drawCircle(color, 3.5.dp.toPx(), Offset(size.width, size.height - (last - min) / (max - min) * size.height))
    }
}

