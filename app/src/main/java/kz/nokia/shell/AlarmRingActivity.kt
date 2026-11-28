package kz.nokia.shell

import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.nokia.shell.alarm.AlarmNotificationHelper
import kz.nokia.shell.alarm.AlarmTimeCalculator
import kz.nokia.shell.ui.components.NokiaHardwareFrame
import kz.nokia.shell.ui.screens.LcdSoftBar
import kz.nokia.shell.ui.theme.NokiaColors
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Полноэкранное окно срабатывания будильника Nokia поверх экрана блокировки Android 15.
 */
class AlarmRingActivity : ComponentActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private var fallbackRingtone: Ringtone? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        configureLockScreenWindow()
        volumeControlStream = AudioManager.STREAM_ALARM

        val app = application as NokiaApplication
        val config = app.alarmStore.config.value
        val hour = intent.getIntExtra(EXTRA_HOUR, config.hour)
        val minute = intent.getIntExtra(EXTRA_MINUTE, config.minute)
        val formattedTime = AlarmTimeCalculator.formatAlarmTime(hour, minute)

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> app.retainMonitors()
                    Lifecycle.Event.ON_STOP -> app.releaseMonitors()
                    else -> Unit
                }
            }
        )

        startAlarmFeedback()

        setContent {
            NokiaShellTheme {
                val battery by app.batteryMonitor.state.collectAsStateWithLifecycle()
                val network by app.telephonyMonitor.state.collectAsStateWithLifecycle()
                val isFlashlightOn by app.flashlightController.isOn.collectAsStateWithLifecycle()
                val isSilent = app.ringerModeController.isSystemSilent()

                BackHandler(enabled = true) {
                    dismissAlarm()
                }

                val dismissWithFeedback: (Char?) -> Unit = { symbol ->
                    app.shellFeedback.onKeyPress(digitOrSymbol = symbol, isSilentMode = isSilent)
                }

                NokiaHardwareFrame(
                    network = network,
                    battery = battery,
                    isSilentMode = isSilent,
                    isFlashlightOn = isFlashlightOn,
                    onLeftSoft = { dismissAlarm() },
                    onRightSoft = { dismissAlarm() },
                    onLongRightSoft = { dismissAlarm() },
                    onGreenCall = { dismissAlarm() },
                    onRedHangup = { dismissAlarm() },
                    onUp = {},
                    onDown = {},
                    onLeft = {},
                    onRight = {},
                    onOk = { dismissAlarm() },
                    onDigitClick = {},
                    onDigitLongClick = {},
                    onTouchDown = dismissWithFeedback
                ) {
                    AlarmRingLcdContent(
                        formattedTime = formattedTime,
                        onDismissClick = {
                            dismissWithFeedback(null)
                            dismissAlarm()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        stopAlarmFeedback()
        super.onDestroy()
    }

    private fun dismissAlarm() {
        stopAlarmFeedback()
        val app = application as NokiaApplication
        AlarmNotificationHelper(this).cancelAlarmNotification()
        app.alarmScheduler.sync(app.alarmStore.config.value)
        finish()
    }

    private fun startAlarmFeedback() {
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        var startedPlayer = false
        if (alarmUri != null) {
            try {
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(alarmAttrs)
                    setDataSource(this@AlarmRingActivity, alarmUri)
                    isLooping = true
                    prepare()
                    start()
                }
                startedPlayer = true
            } catch (_: Exception) {
                mediaPlayer?.release()
                mediaPlayer = null
            }

            if (!startedPlayer) {
                try {
                    fallbackRingtone = RingtoneManager.getRingtone(this, alarmUri)?.apply {
                        audioAttributes = alarmAttrs
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            isLooping = true
                        }
                        play()
                    }
                } catch (_: RuntimeException) {
                    fallbackRingtone = null
                }
            }
        }

        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator = vib
            if (vib != null && vib.hasVibrator()) {
                vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 500L, 400L), 0))
            }
        } catch (_: RuntimeException) {
            // Safe fallback if vibrator unavailable.
        }
    }

    private fun stopAlarmFeedback() {
        try {
            mediaPlayer?.stop()
        } catch (_: RuntimeException) {
            // Ignore stop state.
        }
        try {
            mediaPlayer?.release()
        } catch (_: RuntimeException) {
            // Ignore release state.
        } finally {
            mediaPlayer = null
        }

        try {
            fallbackRingtone?.stop()
        } catch (_: RuntimeException) {
            // Ignore.
        } finally {
            fallbackRingtone = null
        }

        try {
            vibrator?.cancel()
        } catch (_: RuntimeException) {
            // Ignore.
        }
    }

    @Suppress("DEPRECATION")
    private fun configureLockScreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }

    companion object {
        const val EXTRA_HOUR = "alarm_hour"
        const val EXTRA_MINUTE = "alarm_minute"
    }
}

@Composable
private fun AlarmRingLcdContent(
    formattedTime: String,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "БУДИЛЬНИК",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = formattedTime,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 48.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Ежедневный сигнал",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        LcdSoftBar(
            leftLabel = "Выключить",
            onLeftClick = onDismissClick,
            rightLabel = "Выключить",
            onRightClick = onDismissClick
        )
    }
}
