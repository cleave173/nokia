package kz.nokia.shell

import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.nokia.shell.system.VolumeChannel
import kz.nokia.shell.telecom.CallPhase
import kz.nokia.shell.telecom.ProximityWakeLockController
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

    private lateinit var proximityController: ProximityWakeLockController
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
        proximityController = ProximityWakeLockController(this)

        val app = application as NokiaApplication
        val cancelNotificationTask = Runnable {
            app.callNotificationHelper.cancelCallNotification()
        }.also { cancelCallNotificationRunnable = it }

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        isForeground = true
                        app.retainMonitors()
                        proximityController.updateForCall(app.callStateRepository.activeCall.value)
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
                        proximityController.release()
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

                BackHandler(enabled = true) {
                    // Prevent accidental back dismissal during incoming or active calls.
                }

                LaunchedEffect(activeCall) {
                    proximityController.updateForCall(activeCall)
                    if (activeCall == null || activeCall?.phase == CallPhase.Disconnected) {
                        app.callNotificationHelper.cancelCallNotification()
                        finish()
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

                    NokiaHardwareFrame(
                        network = network,
                        battery = battery,
                        isSilentMode = isSilent,
                        isFlashlightOn = isFlashlightOn,
                        onLeftSoft = {
                            if (isIncoming) app.callStateRepository.answer()
                            else app.callStateRepository.toggleSpeaker()
                        },
                        onRightSoft = { app.callStateRepository.hangupOrReject() },
                        onLongRightSoft = { app.callStateRepository.hangupOrReject() },
                        onGreenCall = {
                            if (isIncoming) app.callStateRepository.answer()
                        },
                        onRedHangup = { app.callStateRepository.hangupOrReject() },
                        onUp = {
                            if (!isIncoming) {
                                app.volumeController.adjust(VolumeChannel.CALL, +1, showSystemUi = true)
                            }
                        },
                        onDown = {
                            if (!isIncoming) {
                                app.volumeController.adjust(VolumeChannel.CALL, -1, showSystemUi = true)
                            }
                        },
                        onLeft = {},
                        onRight = {},
                        onOk = {
                            if (isIncoming) app.callStateRepository.answer()
                            else app.callStateRepository.toggleSpeaker()
                        },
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
                                onHangupClick = {
                                    onTouchDown(null)
                                    app.callStateRepository.hangupOrReject()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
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
        proximityController.release()
        super.onDestroy()
    }

    companion object {
        private const val CALL_NOTIFICATION_DISMISS_DELAY_MS = 150L

        @Volatile
        var isForeground: Boolean = false
            private set
    }
}
