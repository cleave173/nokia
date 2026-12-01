package kz.nokia.shell

import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.nokia.shell.system.VolumeChannel
import kz.nokia.shell.telecom.CallKeyCommand
import kz.nokia.shell.telecom.CallPhase
import kz.nokia.shell.telecom.CallScreenKey
import kz.nokia.shell.telecom.resolveCallKeyCommand
import kz.nokia.shell.ui.components.NokiaHardwareFrame
import kz.nokia.shell.ui.configureLockScreenWindow
import kz.nokia.shell.ui.hideSystemBars
import kz.nokia.shell.ui.screens.ActiveCallLcdContent
import kz.nokia.shell.ui.screens.IncomingCallLcdContent
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Полноэкранный экран входящего, исходящего и активного звонка в дизайне Nokia B1.1.
 */
class CallActivity : ComponentActivity() {

    private var cancelCallNotificationRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        configureLockScreenWindow()
        hideSystemBars()
        volumeControlStream = AudioManager.STREAM_VOICE_CALL

        val app = application as NokiaApplication
        updateKeepScreenOnFlag(shouldKeepScreenOn(app.callStateRepository.activeCall.value))
        val cancelNotificationTask = Runnable {
            app.callNotificationHelper.cancelCallNotification()
        }.also { cancelCallNotificationRunnable = it }

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        isForeground = true
                        app.retainMonitors()
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        isForeground = true
                        hideSystemBars()
                        window.decorView.removeCallbacks(cancelNotificationTask)
                        window.decorView.postDelayed(cancelNotificationTask, CALL_NOTIFICATION_DISMISS_DELAY_MS)
                    }
                    Lifecycle.Event.ON_STOP -> {
                        isForeground = false
                        window.decorView.removeCallbacks(cancelNotificationTask)
                        app.releaseMonitors()
                    }
                    else -> Unit
                }
            }
        )

        setContent {
            NokiaShellTheme {
                val activeCall by app.callStateRepository.activeCall.collectAsStateWithLifecycle()
                val battery by app.batteryMonitor.state.collectAsStateWithLifecycle()
                val network by app.telephonyMonitor.state.collectAsStateWithLifecycle()
                val isFlashlightOn by app.flashlightController.isOn.collectAsStateWithLifecycle()
                val isSilent by app.ringerModeController.isSilent.collectAsStateWithLifecycle()
                val wakeLockSupported = remember { app.proximityController.isWakeLockSupported() }
                var isNearEarFallback by remember { mutableStateOf(false) }

                BackHandler(enabled = true) {
                    // Prevent accidental back dismissal during incoming or active calls.
                }

                LaunchedEffect(activeCall?.phase, activeCall?.isSpeakerOn) {
                    updateKeepScreenOnFlag(shouldKeepScreenOn(activeCall))
                    if (activeCall == null || activeCall?.phase == CallPhase.Disconnected) {
                        app.callNotificationHelper.cancelCallNotification()
                        finish()
                    }
                }

                val needFallbackProximity = !wakeLockSupported &&
                    activeCall != null &&
                    (activeCall?.phase == CallPhase.Dialing || activeCall?.phase == CallPhase.Active) &&
                    activeCall?.isSpeakerOn == false

                DisposableEffect(needFallbackProximity) {
                    if (!needFallbackProximity) {
                        isNearEarFallback = false
                        onDispose {}
                    } else {
                        val sensorManager = getSystemService(SensorManager::class.java)
                        val proximitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
                        if (sensorManager == null || proximitySensor == null) {
                            isNearEarFallback = false
                            onDispose {}
                        } else {
                            val threshold = if (proximitySensor.maximumRange > 0f) {
                                proximitySensor.maximumRange.coerceAtMost(5f)
                            } else {
                                5f
                            }
                            val listener = object : SensorEventListener {
                                override fun onSensorChanged(event: SensorEvent) {
                                    val distance = event.values.firstOrNull() ?: return
                                    isNearEarFallback = distance < threshold
                                }

                                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                            }
                            sensorManager.registerListener(
                                listener,
                                proximitySensor,
                                SensorManager.SENSOR_DELAY_NORMAL
                            )
                            onDispose {
                                sensorManager.unregisterListener(listener)
                                isNearEarFallback = false
                            }
                        }
                    }
                }

                val call = activeCall
                if (call != null) {
                    val isIncoming = call.phase == CallPhase.Incoming
                    val onTouchDown: (Char?) -> Unit = { symbol ->
                        app.shellFeedback.onKeyPress(
                            digitOrSymbol = symbol,
                            isSilentMode = isSilent
                        )
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        NokiaHardwareFrame(
                            network = network,
                            battery = battery,
                            isSilentMode = isSilent,
                            isFlashlightOn = isFlashlightOn,
                            onLeftSoft = { dispatchCallKey(app, call.phase, CallScreenKey.LEFT_SOFT) },
                            onRightSoft = { dispatchCallKey(app, call.phase, CallScreenKey.RIGHT_SOFT) },
                            onLongRightSoft = { dispatchCallKey(app, call.phase, CallScreenKey.LONG_RIGHT_SOFT) },
                            onGreenCall = { dispatchCallKey(app, call.phase, CallScreenKey.GREEN_CALL) },
                            onRedHangup = { dispatchCallKey(app, call.phase, CallScreenKey.RED_HANGUP) },
                            onUp = { dispatchCallKey(app, call.phase, CallScreenKey.UP) },
                            onDown = { dispatchCallKey(app, call.phase, CallScreenKey.DOWN) },
                            onLeft = {},
                            onRight = {},
                            onOk = { dispatchCallKey(app, call.phase, CallScreenKey.OK) },
                            onDigitClick = { ch ->
                                if (!isIncoming) app.callStateRepository.sendDtmf(ch)
                            },
                            onDigitLongClick = {},
                            onTouchDown = onTouchDown
                        ) {
                            if (isIncoming) {
                                IncomingCallLcdContent(
                                    callerName = call.displayName,
                                    phoneNumber = call.rawNumber,
                                    onAnswerClick = {
                                        onTouchDown(null)
                                        app.callStateRepository.answer()
                                    },
                                    onRejectClick = {
                                        onTouchDown(null)
                                        app.callStateRepository.hangupOrReject()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                ActiveCallLcdContent(
                                    call = call,
                                    onToggleSpeakerClick = {
                                        onTouchDown(null)
                                        app.callStateRepository.toggleSpeaker()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (needFallbackProximity && isNearEarFallback) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ComposeColor.Black)
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                event.changes.forEach { it.consume() }
                                            }
                                        }
                                    }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun dispatchCallKey(
        app: NokiaApplication,
        phase: CallPhase,
        key: CallScreenKey
    ) {
        when (resolveCallKeyCommand(phase, key)) {
            CallKeyCommand.ANSWER -> app.callStateRepository.answer()
            CallKeyCommand.HANGUP_OR_REJECT -> app.callStateRepository.hangupOrReject()
            CallKeyCommand.TOGGLE_SPEAKER -> app.callStateRepository.toggleSpeaker()
            CallKeyCommand.VOLUME_UP -> app.volumeController.adjust(VolumeChannel.CALL, +1, showSystemUi = true)
            CallKeyCommand.VOLUME_DOWN -> app.volumeController.adjust(VolumeChannel.CALL, -1, showSystemUi = true)
            CallKeyCommand.NONE -> Unit
        }
    }

    private fun shouldKeepScreenOn(call: kz.nokia.shell.telecom.ActiveCallState?): Boolean {
        if (call == null) return false
        return call.phase == CallPhase.Incoming || call.isSpeakerOn
    }

    private fun updateKeepScreenOnFlag(keepOn: Boolean) {
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun onDestroy() {
        isForeground = false
        cancelCallNotificationRunnable?.let { window.decorView.removeCallbacks(it) }
        super.onDestroy()
    }

    companion object {
        private const val CALL_NOTIFICATION_DISMISS_DELAY_MS = 150L

        @Volatile
        var isForeground: Boolean = false
            private set
    }
}
