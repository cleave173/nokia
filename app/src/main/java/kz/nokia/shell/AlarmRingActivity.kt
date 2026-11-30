package kz.nokia.shell

import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.view.KeyEvent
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kz.nokia.shell.alarm.AlarmRingingPolicy
import kz.nokia.shell.alarm.AlarmRingingService
import kz.nokia.shell.alarm.AlarmTimeCalculator
import kz.nokia.shell.ui.components.NokiaHardwareFrame
import kz.nokia.shell.ui.configureLockScreenWindow
import kz.nokia.shell.ui.hideSystemNavigationBar
import kz.nokia.shell.ui.screens.LcdSoftBar
import kz.nokia.shell.ui.theme.NokiaColors
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Полноэкранное окно срабатывания будильника Nokia поверх экрана блокировки Android 15.
 * Воспроизведением звука и вибрации управляет `AlarmRingingService`.
 */
class AlarmRingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        configureLockScreenWindow()
        hideSystemNavigationBar()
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
                    Lifecycle.Event.ON_RESUME -> hideSystemNavigationBar()
                    Lifecycle.Event.ON_STOP -> app.releaseMonitors()
                    else -> Unit
                }
            }
        )

        setContent {
            NokiaShellTheme {
                val battery by app.batteryMonitor.state.collectAsStateWithLifecycle()
                val network by app.telephonyMonitor.state.collectAsStateWithLifecycle()
                val isFlashlightOn by app.flashlightController.isOn.collectAsStateWithLifecycle()
                val isRinging by AlarmRingingService.isRinging.collectAsStateWithLifecycle()
                val activeCall by app.callStateRepository.activeCall.collectAsStateWithLifecycle()
                val isSilent by app.ringerModeController.isSilent.collectAsStateWithLifecycle()

                var seenRinging by remember { mutableStateOf(AlarmRingingService.isRinging.value) }

                LaunchedEffect(isRinging) {
                    if (isRinging) {
                        seenRinging = true
                    } else if (seenRinging) {
                        finish()
                    }
                }

                LaunchedEffect(activeCall) {
                    if (AlarmRingingPolicy.shouldSilenceForCall(activeCall != null)) {
                        dismissAlarm()
                    }
                }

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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemNavigationBar()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (AlarmRingingPolicy.isDismissVolumeKey(keyCode)) {
            dismissAlarm()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun dismissAlarm() {
        val app = application as NokiaApplication
        AlarmRingingService.dismiss(this)
        AlarmNotificationHelper(this).cancelAlarmNotification()
        app.alarmScheduler.sync(app.alarmStore.config.value)
        finish()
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
