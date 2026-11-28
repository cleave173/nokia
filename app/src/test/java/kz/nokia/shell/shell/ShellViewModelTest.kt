package kz.nokia.shell.shell

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.nokia.shell.alarm.AlarmConfig
import kz.nokia.shell.alarm.AlarmScheduler
import kz.nokia.shell.alarm.InMemoryAlarmStore
import kz.nokia.shell.data.CallLogDirection
import kz.nokia.shell.data.CallLogEntry
import kz.nokia.shell.data.CallLogLoadState
import kz.nokia.shell.data.ContactItem
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.InMemorySpeedDialStore
import kz.nokia.shell.data.PhotoItem
import kz.nokia.shell.data.PhotosLoadState
import kz.nokia.shell.data.RingerModeController
import kz.nokia.shell.data.SmsItem
import kz.nokia.shell.data.SmsLoadState
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.FlashlightController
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
    fun `integrates contacts, sms, flashlight, alarm scheduling, camera torch safety, and ussd`() {
        val battery = MutableStateFlow(BatteryState(percent = 87, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true))
        val clock = MutableStateFlow(ClockState(timeFormatted = "14:30", dateFormatted = "Сб, 28.11.2026"))
        val contacts = MutableStateFlow<ContactsLoadState>(
            ContactsLoadState.Loaded(
                listOf(ContactItem(1L, "Анна Петровна Иванова", "+77012345678", "7012345678"))
            )
        )
        val calls = MutableStateFlow<CallLogLoadState>(
            CallLogLoadState.Loaded(
                listOf(CallLogEntry(1L, "87012345678", "Анна Петровна Иванова", "8 701 234-56-78", CallLogDirection.INCOMING, 1000L, "14:20"))
            )
        )
        val sms = MutableStateFlow<SmsLoadState>(
            SmsLoadState.Loaded(
                listOf(SmsItem(1L, "+77012345678", "Анна Петровна Иванова", "+7 701 234-56-78", "Привет", 1000L, "14:25", true))
            )
        )
        val photos = MutableStateFlow<PhotosLoadState>(
            PhotosLoadState.Loaded(
                listOf(PhotoItem(1L, "content://media/external/images/media/1", 1000L, "14:25"))
            )
        )
        val speedDial = InMemorySpeedDialStore()
        val alarmStore = InMemoryAlarmStore(AlarmConfig(7, 30, false))
        val scheduledConfigs = mutableListOf<AlarmConfig>()
        val alarmScheduler = object : AlarmScheduler {
            override fun sync(config: AlarmConfig) {
                scheduledConfigs += config
            }

            override fun scheduleNext(config: AlarmConfig) = Unit
            override fun cancel() = Unit
        }
        val flashlight = FlashlightController.NoOp
        flashlight.setEnabled(false)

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
            smsFlow = sms,
            photosFlow = photos,
            speedDialStore = speedDial,
            ringerModeController = ringer,
            flashlightController = flashlight,
            alarmStore = alarmStore,
            alarmScheduler = alarmScheduler,
            callExecutor = { placedCalls += it; true },
            ussdExecutor = { code, onResult ->
                onResult(UssdResponse(code, "Баланс: 1500 тг", isError = false))
            },
            feedback = feedback
        )

        // Toggle flashlight on via Menu -> Flashlight -> OK
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressDigit('4'))
        viewModel.dispatch(ShellAction.PressOk)
        assertTrue(viewModel.uiState.value.isFlashlightOn)

        // Go back to Menu and open Camera -> flashlight must turn off automatically
        viewModel.dispatch(ShellAction.PressRightSoft)
        viewModel.dispatch(ShellAction.PressDigit('6'))
        assertFalse(viewModel.uiState.value.isFlashlightOn)

        // Trigger photo capture
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(1, viewModel.uiState.value.cameraCaptureTrigger)

        // Open Alarm -> enable -> adjust hour -> verify scheduler synced
        viewModel.dispatch(ShellAction.PressRightSoft)
        viewModel.dispatch(ShellAction.PressDigit('5'))
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressRight)
        assertEquals(AlarmConfig(8, 30, true), viewModel.uiState.value.alarmConfig)
        assertEquals(AlarmConfig(8, 30, true), scheduledConfigs.last())

        // Open SMS -> read -> call numeric sender
        viewModel.dispatch(ShellAction.PressRightSoft)
        viewModel.dispatch(ShellAction.PressDigit('3'))
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressLeftSoft)
        assertEquals(listOf("+77012345678"), placedCalls)

        // Return Home and test USSD
        viewModel.dispatch(ShellAction.PressRed)
        "*100#".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressLeftSoft)
        val ussdScreen = viewModel.uiState.value.screen as ShellScreen.UssdResult
        assertFalse(ussdScreen.isLoading)
        assertEquals("Баланс: 1500 тг", ussdScreen.message)
    }
}
