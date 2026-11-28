package kz.nokia.shell.shell

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.system.ShellFeedback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShellViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `combines system flows and dispatches actions with silent-aware feedback`() {
        val battery = MutableStateFlow(BatteryState(percent = 87, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true))
        val clock = MutableStateFlow(ClockState(timeFormatted = "14:30", dateFormatted = "Сб, 28.11.2026"))

        val recordedFeedback = mutableListOf<Pair<Char?, Boolean>>()
        val feedback = object : ShellFeedback {
            override fun onKeyPress(digitOrSymbol: Char?, isSilentMode: Boolean) {
                recordedFeedback += digitOrSymbol to isSilentMode
            }
        }

        val viewModel = ShellViewModel(
            batteryFlow = battery,
            networkFlow = network,
            clockFlow = clock,
            feedback = feedback
        )

        assertEquals(87, viewModel.uiState.value.battery.percent)
        assertEquals("Beeline", viewModel.uiState.value.network.operatorName)
        assertEquals("14:30", viewModel.uiState.value.clock.timeFormatted)

        viewModel.dispatch(ShellAction.LongPressDigit('#'))
        assertTrue(viewModel.uiState.value.isSilentMode)
        assertEquals('#' to false, recordedFeedback.last())

        viewModel.dispatch(ShellAction.PressDigit('7'))
        assertEquals(ShellScreen.Dialer("7"), viewModel.uiState.value.screen)
        assertEquals('7' to true, recordedFeedback.last())
    }
}
