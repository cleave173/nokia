package kz.nokia.shell

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.nokia.shell.shell.ShellAction
import kz.nokia.shell.shell.ShellViewModel
import kz.nokia.shell.ui.screens.NokiaShellScreen
import kz.nokia.shell.ui.theme.NokiaShellTheme

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: ShellViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val app = application as NokiaApplication
        val factory = ShellViewModel.Factory(
            batteryFlow = app.batteryMonitor.state,
            networkFlow = app.telephonyMonitor.state,
            clockFlow = app.clockMonitor.state,
            contactsFlow = app.contactsRepository.state,
            callLogFlow = app.callLogRepository.state,
            smsFlow = app.smsRepository.state,
            photosFlow = app.photosRepository.state,
            speedDialStore = app.speedDialStore,
            ringerModeController = app.ringerModeController,
            flashlightController = app.flashlightController,
            alarmStore = app.alarmStore,
            alarmScheduler = app.alarmScheduler,
            callExecutor = { rawNumber -> app.phoneCallController.placeVoiceCall(rawNumber) },
            ussdExecutor = { code, onResult -> app.phoneCallController.sendUssd(code, onResult) },
            dataRefresher = {
                app.contactsRepository.refreshAsync()
                app.callLogRepository.refreshAsync()
                app.smsRepository.refreshAsync()
                app.photosRepository.refreshAsync()
            },
            photosRefresher = { app.photosRepository.refreshAsync() },
            feedback = app.shellFeedback
        )
        viewModel = ViewModelProvider(this, factory)[ShellViewModel::class.java]

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        app.retainMonitors()
                    }

                    Lifecycle.Event.ON_RESUME -> {
                        app.contactsRepository.refreshAsync()
                        app.callLogRepository.refreshAsync()
                        app.smsRepository.refreshAsync()
                        app.photosRepository.refreshAsync()
                        viewModel.syncSilentFromSystem()
                    }

                    Lifecycle.Event.ON_STOP -> {
                        app.releaseMonitors()
                    }

                    else -> Unit
                }
            }
        )

        handleDialIntent(intent)

        setContent {
            NokiaShellTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                BackHandler(enabled = true) {
                    viewModel.dispatch(ShellAction.PressSystemBack)
                }

                NokiaShellScreen(
                    state = uiState,
                    onAction = { action ->
                        viewModel.dispatch(action, emitFeedback = false)
                    },
                    onKeyTouchDown = { symbol ->
                        viewModel.emitKeyTouchFeedback(symbol)
                    },
                    loadPhotoBitmap = { uriString ->
                        app.photosRepository.loadPreviewBitmap(uriString)
                    },
                    onPhotoSaved = {
                        viewModel.onPhotoSavedToGallery()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDialIntent(intent)
    }

    private fun handleDialIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action == Intent.ACTION_DIAL || action == Intent.ACTION_VIEW) {
            val number = intent.data
                ?.takeIf { it.scheme.equals("tel", ignoreCase = true) }
                ?.schemeSpecificPart
                .orEmpty()
            viewModel.dispatch(
                ShellAction.OpenDialerWithNumber(number),
                emitFeedback = false
            )
        }
    }
}
