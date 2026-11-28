package kz.nokia.shell.system

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Логика тайм-аута повторной инициализации `ToneGenerator` после сбоя аудиосервера.
 */
object ToneRetryPolicy {
    const val RETRY_COOLDOWN_MS = 10_000L

    fun shouldAttemptInit(lastFailureElapsedMs: Long?, nowElapsedMs: Long): Boolean {
        val lastFail = lastFailureElapsedMs ?: return true
        return (nowElapsedMs - lastFail) >= RETRY_COOLDOWN_MS
    }
}

/**
 * Тактильный и звуковой отклик клавиш оболочки Nokia.
 */
interface ShellFeedback {
    fun onKeyPress(digitOrSymbol: Char? = null, isSilentMode: Boolean = false)
    fun onLongPressConfirm() {}
    fun release() {}

    object NoOp : ShellFeedback {
        override fun onKeyPress(digitOrSymbol: Char?, isSilentMode: Boolean) = Unit
    }
}

/**
 * Реализация обратной связи через `Vibrator` и тихий классический тон `ToneGenerator`.
 */
class AndroidShellFeedback(context: Context) : ShellFeedback {

    private val appContext = context.applicationContext

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private var toneGenerator: ToneGenerator? = null

    @Volatile
    private var lastToneInitFailureElapsedMs: Long? = null

    override fun onKeyPress(digitOrSymbol: Char?, isSilentMode: Boolean) {
        triggerVibration(KEY_VIBRATION_MS)
        if (!isSilentMode) {
            playKeyTone(digitOrSymbol)
        }
    }

    override fun onLongPressConfirm() {
        triggerVibration(LONG_PRESS_VIBRATION_MS)
    }

    private fun triggerVibration(durationMs: Long) {
        try {
            val vib = vibrator ?: return
            if (!vib.hasVibrator()) return
            vib.vibrate(
                VibrationEffect.createOneShot(
                    durationMs,
                    VibrationEffect.DEFAULT_AMPLITUDE
                )
            )
        } catch (_: SecurityException) {
            // Ignore missing vibration permission edge cases.
        } catch (_: RuntimeException) {
            // Ignore hardware vibrator failures.
        }
    }

    private fun playKeyTone(digitOrSymbol: Char?) {
        val generator = getOrCreateToneGenerator() ?: return
        val toneType = when (digitOrSymbol) {
            '0' -> ToneGenerator.TONE_DTMF_0
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> ToneGenerator.TONE_PROP_BEEP
        }
        val durationMs = if (digitOrSymbol != null) DIGIT_TONE_MS else NAV_TONE_MS
        try {
            generator.startTone(toneType, durationMs)
        } catch (_: RuntimeException) {
            // Release stale ToneGenerator so the next press can recreate it cleanly.
            release()
            lastToneInitFailureElapsedMs = SystemClock.elapsedRealtime()
        }
    }

    private fun getOrCreateToneGenerator(): ToneGenerator? {
        toneGenerator?.let { return it }
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!ToneRetryPolicy.shouldAttemptInit(lastToneInitFailureElapsedMs, nowElapsed)) {
            return null
        }
        return try {
            ToneGenerator(AudioManager.STREAM_SYSTEM, KEY_TONE_VOLUME).also {
                toneGenerator = it
                lastToneInitFailureElapsedMs = null
            }
        } catch (_: RuntimeException) {
            lastToneInitFailureElapsedMs = nowElapsed
            null
        }
    }

    override fun release() {
        try {
            toneGenerator?.release()
        } catch (_: RuntimeException) {
            // Ignore release errors.
        } finally {
            toneGenerator = null
        }
    }

    private companion object {
        const val KEY_VIBRATION_MS = 18L
        const val LONG_PRESS_VIBRATION_MS = 35L
        const val KEY_TONE_VOLUME = 24
        const val DIGIT_TONE_MS = 45
        const val NAV_TONE_MS = 28
    }
}
