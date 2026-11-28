package kz.nokia.shell.shell

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
import kz.nokia.shell.kiosk.InMemoryAdminPinStore
import kz.nokia.shell.kiosk.KioskController
import kz.nokia.shell.kiosk.KioskSystemStatus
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

        val systemSilentFlow = MutableStateFlow(false)
        val ringer = object : RingerModeController {
            override val isSilent = systemSilentFlow
            override fun isSystemSilent(): Boolean = systemSilentFlow.value
            override fun setSilentMode(silent: Boolean): Boolean {
                systemSilentFlow.value = silent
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

    @Test
    fun `admin code requires PIN, emits host actions, and persists PIN update`() {
        val battery = MutableStateFlow(BatteryState(percent = 95, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Kcell", signalBars = 3, hasSim = true))
        val clock = MutableStateFlow(ClockState(timeFormatted = "15:00", dateFormatted = "Сб, 28.11.2026"))
        val pinStore = InMemoryAdminPinStore("0000")
        val statusFlow = MutableStateFlow(KioskSystemStatus(isDefaultDialer = false, isDefaultLauncher = false))
        var refreshCount = 0
        val kioskController = object : KioskController by KioskController.NoOp {
            override val status = statusFlow
            override fun refreshStatus() {
                refreshCount += 1
            }

            override fun isInLockTaskMode(): Boolean = statusFlow.value.isInLockTaskMode
        }

        val viewModel = ShellViewModel(
            batteryFlow = battery,
            networkFlow = network,
            clockFlow = clock,
            adminPinStore = pinStore,
            kioskController = kioskController
        )

        val collectorScope = CoroutineScope(testDispatcher)
        val emittedActions = mutableListOf<AdminHostAction>()
        collectorScope.launch {
            viewModel.adminHostActions.collect { emittedActions += it }
        }

        // Open admin PIN prompt with *#9999#
        "*#9999#".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        assertEquals(ShellScreen.AdminPinPrompt(), viewModel.uiState.value.screen)

        // Default PIN 0000 enters ServiceMenu and refreshes kiosk status
        "0000".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(ShellScreen.ServiceMenu(selectedIndex = 0), viewModel.uiState.value.screen)
        assertEquals(1, refreshCount)

        // Trigger Dialer, Home, and Settings host actions
        viewModel.dispatch(ShellAction.PressDigit('2'))
        viewModel.dispatch(ShellAction.PressDigit('3'))
        viewModel.dispatch(ShellAction.PressDigit('6'))
        assertEquals(
            listOf(
                AdminHostAction.RequestDialerRole,
                AdminHostAction.RequestHomeRole,
                AdminHostAction.OpenAndroidSettings
            ),
            emittedActions
        )

        // Change PIN to 2580
        viewModel.dispatch(ShellAction.PressDigit('7'))
        assertEquals(ShellScreen.AdminPinChange(), viewModel.uiState.value.screen)
        "2580".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals("2580", pinStore.getPin())
        assertEquals(
            ShellScreen.ServiceMenu(
                selectedIndex = ServiceMenuItem.CHANGE_PIN.ordinal,
                statusNotice = "PIN обновлён"
            ),
            viewModel.uiState.value.screen
        )

        // Exit to Home and verify old PIN is rejected while new PIN 2580 unlocks
        viewModel.dispatch(ShellAction.PressDigit('8'))
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)

        "*#9999#".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        "0000".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(
            ShellScreen.AdminPinPrompt(enteredPin = "", errorMessage = "Неверный PIN"),
            viewModel.uiState.value.screen
        )

        "2580".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(ShellScreen.ServiceMenu(selectedIndex = 0), viewModel.uiState.value.screen)

        // System HOME and ON_STOP auto-lock behavior in ViewModel
        viewModel.dispatch(ShellAction.CloseAdminIfOpen)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(ShellScreen.Menu(0), viewModel.uiState.value.screen)
        viewModel.dispatch(ShellAction.ReturnHome)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)

        collectorScope.cancel()
    }

    @Test
    fun `failed callExecutor transitions to CallError from dialer, contacts, call log, and speed dial`() {
        val battery = MutableStateFlow(BatteryState(percent = 70, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true))
        val clock = MutableStateFlow(ClockState(timeFormatted = "16:10", dateFormatted = "Сб, 28.11.2026"))
        val contacts = MutableStateFlow<ContactsLoadState>(
            ContactsLoadState.Loaded(
                listOf(ContactItem(1L, "Серик", "+77012345678", "7012345678"))
            )
        )
        val calls = MutableStateFlow<CallLogLoadState>(
            CallLogLoadState.Loaded(
                listOf(CallLogEntry(1L, "112", "112", "112", CallLogDirection.OUTGOING, 1000L, "16:00"))
            )
        )
        val speedDial = InMemorySpeedDialStore().apply {
            assign('2', "Серик", "+77012345678")
        }

        val attemptedNumbers = mutableListOf<String>()
        val viewModel = ShellViewModel(
            batteryFlow = battery,
            networkFlow = network,
            clockFlow = clock,
            contactsFlow = contacts,
            callLogFlow = calls,
            speedDialStore = speedDial,
            callExecutor = { number ->
                attemptedNumbers += number
                false
            }
        )

        // 1. Call from Dialer fails -> CallError
        "87012345678".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressGreenCall)
        val dialerError = viewModel.uiState.value.screen as ShellScreen.CallError
        assertEquals("87012345678", dialerError.rawNumber)
        assertTrue(dialerError.message.contains("выполнить вызов"))
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)

        // 2. Call from Contacts fails -> CallError
        viewModel.dispatch(ShellAction.PressRightSoft)
        viewModel.dispatch(ShellAction.PressGreenCall)
        val contactsError = viewModel.uiState.value.screen as ShellScreen.CallError
        assertEquals("+77012345678", contactsError.rawNumber)
        viewModel.dispatch(ShellAction.PressRightSoft)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)

        // 3. Emergency call from Call Log fails -> emergency CallError
        viewModel.dispatch(ShellAction.PressGreenCall)
        viewModel.dispatch(ShellAction.PressOk)
        val emergencyError = viewModel.uiState.value.screen as ShellScreen.CallError
        assertEquals("112", emergencyError.rawNumber)
        assertTrue(emergencyError.message.contains("экстренный вызов"))
        viewModel.dispatch(ShellAction.PressRed)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)

        // 4. Speed dial 2 from Home fails -> CallError
        viewModel.dispatch(ShellAction.LongPressDigit('2'))
        val speedDialError = viewModel.uiState.value.screen as ShellScreen.CallError
        assertEquals("+77012345678", speedDialError.rawNumber)
        viewModel.dispatch(ShellAction.PressLeftSoft)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)

        assertEquals(
            listOf("87012345678", "+77012345678", "112", "+77012345678"),
            attemptedNumbers
        )
    }
}
