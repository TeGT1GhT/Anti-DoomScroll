package com.antidoom.app.ui.tasks

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antidoom.app.feedback.Signal
import com.antidoom.app.feedback.Signals
import kotlinx.coroutines.delay

/** Візуальний сигнал (спалах кольору) поверх вмісту завдання. */
class FlashState {
    val alpha = Animatable(0f)
    var color by mutableStateOf(Color.Transparent)

    suspend fun flash(c: Color) {
        color = c
        alpha.snapTo(0.28f)
        alpha.animateTo(0f, tween(650))
    }
}

@Composable
fun rememberFlashState() = remember { FlashState() }

fun Modifier.flashOverlay(state: FlashState, enabled: Boolean): Modifier =
    if (!enabled) this else drawWithContent {
        drawContent()
        val a = state.alpha.value
        if (a > 0f) drawRect(state.color.copy(alpha = a))
    }

/** Відлік «3-2-1» перед стартом завдання. */
@Composable
fun GetReadyCountdown(title: String, subtitle: String, signals: Signals, onDone: () -> Unit) {
    var count by remember { mutableIntStateOf(3) }
    val scale = remember { Animatable(1f) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        while (count > 0) {
            signals.fire(Signal.TICK)
            scale.snapTo(1.4f)
            scale.animateTo(1f, tween(500))
            delay(500)
            count--
        }
        done()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            Text(
                if (count > 0) count.toString() else "Старт!",
                fontSize = 72.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.scale(scale.value),
            )
        }
    }
}

