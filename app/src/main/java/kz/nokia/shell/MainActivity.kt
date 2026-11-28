package kz.nokia.shell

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
            feedback = app.shellFeedback
        )
        viewModel = ViewModelProvider(this, factory)[ShellViewModel::class.java]

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        app.batteryMonitor.start()
                        app.telephonyMonitor.start()
                        app.clockMonitor.start()
                    }

                    Lifecycle.Event.ON_STOP -> {
                        app.batteryMonitor.stop()
                        app.telephonyMonitor.stop()
                        app.clockMonitor.stop()
                    }

                    else -> Unit
                }
            }
        )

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
                    }
                )
            }
        }
    }
}
