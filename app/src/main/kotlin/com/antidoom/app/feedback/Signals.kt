package com.antidoom.app.feedback

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.antidoom.app.AntiDoomApp
import com.antidoom.app.data.AppSettings

enum class Signal { TRIGGER, CORRECT, WRONG, TICK, PHASE, COMPLETE, TAP }

/** Звукові сигнали на основі нативного [ToneGenerator]. */
class SoundPlayer {
    private val tone: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 70)
    } catch (e: RuntimeException) {
        null
    }

    fun play(signal: Signal) {
        val generator = tone ?: return
        val (type, duration) = when (signal) {
            Signal.TRIGGER -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD to 350
            Signal.CORRECT -> ToneGenerator.TONE_PROP_ACK to 160
            Signal.WRONG -> ToneGenerator.TONE_PROP_NACK to 220
            Signal.TICK -> ToneGenerator.TONE_PROP_BEEP to 80
            Signal.PHASE -> ToneGenerator.TONE_PROP_BEEP2 to 120
            Signal.COMPLETE -> ToneGenerator.TONE_CDMA_CONFIRM to 400
            Signal.TAP -> ToneGenerator.TONE_PROP_BEEP to 40
        }
        runCatching { generator.startTone(type, duration) }
    }

    fun release() {
        runCatching { tone?.release() }
    }
}

/** Об'єднує звук ([ToneGenerator]) та тактильний відгук ([View.performHapticFeedback]) згідно з параметрами. */
class Signals(
    private val view: View,
    private val sound: SoundPlayer,
    private val settingsProvider: () -> AppSettings,
) {
    fun fire(signal: Signal) {
        val settings = settingsProvider()
        if (settings.soundEnabled) sound.play(signal)
        if (settings.hapticEnabled) {
            val constant = when (signal) {
                Signal.TRIGGER -> HapticFeedbackConstants.LONG_PRESS
                Signal.CORRECT, Signal.COMPLETE ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
                    else HapticFeedbackConstants.VIRTUAL_KEY
                Signal.WRONG ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT
                    else HapticFeedbackConstants.LONG_PRESS
                Signal.TICK, Signal.PHASE -> HapticFeedbackConstants.CLOCK_TICK
                Signal.TAP -> HapticFeedbackConstants.KEYBOARD_TAP
            }
            view.performHapticFeedback(constant)
        }
    }
}

@Composable
fun rememberSignals(settings: AppSettings): Signals {
    val view = LocalView.current
    val app = LocalContext.current.applicationContext as AntiDoomApp
    val current = rememberUpdatedState(settings)
    return remember(view) { Signals(view, app.sound) { current.value } }
}

