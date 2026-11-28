package kz.nokia.shell.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.system.ShellFeedback

class ShellViewModel(
    batteryFlow: StateFlow<BatteryState>,
    networkFlow: StateFlow<NetworkState>,
    clockFlow: StateFlow<ClockState>,
    private val feedback: ShellFeedback = ShellFeedback.NoOp
) : ViewModel() {

    private val navState = MutableStateFlow(ShellNavState())

    val uiState: StateFlow<ShellUiState> = combine(
        navState,
        batteryFlow,
        networkFlow,
        clockFlow
    ) { nav, battery, network, clock ->
        ShellUiState(
            screen = nav.screen,
            isSilentMode = nav.isSilentMode,
            isFlashlightOn = nav.isFlashlightOn,
            battery = battery,
            network = network,
            clock = clock
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ShellUiState(
            battery = batteryFlow.value,
            network = networkFlow.value,
            clock = clockFlow.value
        )
    )

    fun dispatch(action: ShellAction, emitFeedback: Boolean = true) {
        if (emitFeedback) {
            val symbol = when (action) {
                is ShellAction.PressDigit -> action.symbol
                is ShellAction.LongPressDigit -> action.symbol
                else -> null
            }
            feedback.onKeyPress(
                digitOrSymbol = symbol,
                isSilentMode = navState.value.isSilentMode
            )
        }
        navState.update { current -> ShellStateMachine.reduce(current, action) }
    }

    fun emitKeyTouchFeedback(digitOrSymbol: Char? = null) {
        feedback.onKeyPress(
            digitOrSymbol = digitOrSymbol,
            isSilentMode = navState.value.isSilentMode
        )
    }

    class Factory(
        private val batteryFlow: StateFlow<BatteryState>,
        private val networkFlow: StateFlow<NetworkState>,
        private val clockFlow: StateFlow<ClockState>,
        private val feedback: ShellFeedback
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ShellViewModel(
                batteryFlow = batteryFlow,
                networkFlow = networkFlow,
                clockFlow = clockFlow,
                feedback = feedback
            ) as T
        }
    }
}
