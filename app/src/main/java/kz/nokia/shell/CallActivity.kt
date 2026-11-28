package kz.nokia.shell

import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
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
import kz.nokia.shell.telecom.CallPhase
import kz.nokia.shell.telecom.ProximityWakeLockController
import kz.nokia.shell.ui.components.NokiaHardwareFrame
import kz.nokia.shell.ui.screens.ActiveCallLcdContent
import kz.nokia.shell.ui.screens.IncomingCallLcdContent
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Полноэкранный экран входящего, исходящего и активного звонка в дизайне Nokia B1.1.
 */
class CallActivity : ComponentActivity() {

    private lateinit var proximityController: ProximityWakeLockController

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        configureLockScreenWindow()
        volumeControlStream = AudioManager.STREAM_VOICE_CALL
        proximityController = ProximityWakeLockController(this)

        val app = application as NokiaApplication

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> app.retainMonitors()
                    Lifecycle.Event.ON_STOP -> {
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
                val isSilent = app.ringerModeController.isSystemSilent()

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
                        onUp = {},
                        onDown = {},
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

    override fun onDestroy() {
        proximityController.release()
        super.onDestroy()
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
}
