package kz.nokia.shell.shell

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.nokia.shell.data.CallLogDirection
import kz.nokia.shell.data.CallLogEntry
import kz.nokia.shell.data.CallLogLoadState
import kz.nokia.shell.data.ContactItem
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.InMemorySpeedDialStore
import kz.nokia.shell.data.RingerModeController
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.system.ShellFeedback
import kz.nokia.shell.telecom.UssdResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `integrates contacts live match, speed dial, ussd response, and silent mode sync`() {
        val battery = MutableStateFlow(BatteryState(percent = 87, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true))
        val clock = MutableStateFlow(ClockState(timeFormatted = "14:30", dateFormatted = "Сб, 28.11.2026"))
        val contacts = MutableStateFlow<ContactsLoadState>(
            ContactsLoadState.Loaded(
                listOf(
                    ContactItem(1L, "Анна Петровна Иванова", "+77012345678", "7012345678")
                )
            )
        )
        val calls = MutableStateFlow<CallLogLoadState>(
            CallLogLoadState.Loaded(
                listOf(
                    CallLogEntry(1L, "87012345678", "Анна Петровна Иванова", "8 701 234-56-78", CallLogDirection.INCOMING, 1000L, "14:20")
                )
            )
        )
        val speedDial = InMemorySpeedDialStore()
        var systemSilent = false
        val ringer = object : RingerModeController {
            override fun isSystemSilent(): Boolean = systemSilent
            override fun setSilentMode(silent: Boolean): Boolean {
                systemSilent = silent
                return true
            }
        }
        val placedCalls = mutableListOf<String>()
        val feedback = object : ShellFeedback {
            override fun onKeyPress(digitOrSymbol: Char?, isSilentMode: Boolean) = Unit
        }

        val viewModel = ShellViewModel(
            batteryFlow = battery,
            networkFlow = network,
            clockFlow = clock,
            contactsFlow = contacts,
            callLogFlow = calls,
            speedDialStore = speedDial,
            ringerModeController = ringer,
            callExecutor = { placedCalls += it; true },
            ussdExecutor = { code, onResult ->
                onResult(UssdResponse(code, "Баланс: 1500 тг", isError = false))
            },
            feedback = feedback
        )

        // Dialer matches +7 contact when typing 8 701 234
        "8701234".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        val dialer = viewModel.uiState.value.screen as ShellScreen.Dialer
        assertEquals("Анна Петровна Иванова", dialer.matchedContactName)

        // Long press RightSoft returns Home
        viewModel.dispatch(ShellAction.LongPressRightSoft)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)

        // Open Contacts -> Detail -> Assign speed dial 2 -> Back Home -> Hold 2 to call
        viewModel.dispatch(ShellAction.PressRightSoft)
        viewModel.dispatch(ShellAction.PressRight)
        viewModel.dispatch(ShellAction.PressDigit('2'))
        assertEquals("Анна Петровна Иванова", speedDial.getEntry('2')?.name)

        viewModel.dispatch(ShellAction.PressRed)
        viewModel.dispatch(ShellAction.LongPressDigit('2'))
        assertEquals(listOf("+77012345678"), placedCalls)

        // Silent toggle syncs ringerModeController
        viewModel.dispatch(ShellAction.LongPressDigit('#'))
        assertTrue(viewModel.uiState.value.isSilentMode)
        assertTrue(systemSilent)

        // USSD execution updates UssdResult screen
        "*100#".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressLeftSoft)
        val ussdScreen = viewModel.uiState.value.screen as ShellScreen.UssdResult
        assertFalse(ussdScreen.isLoading)
        assertEquals("Баланс: 1500 тг", ussdScreen.message)
    }
}
