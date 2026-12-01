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
        val clock = MutableStateFlow(ClockState(timeFormatted = "14:30", weekdayFormatted = "Суббота", dateFormatted = "28.11.2026"))
        val contacts = MutableStateFlow<ContactsLoadState>(
            ContactsLoadState.Loaded(
                listOf(ContactItem(1L, "Анна Петровна Иванова", "+77012345678", "7012345678"))
            )
        )
        val calls = MutableStateFlow<CallLogLoadState>(
            CallLogLoadState.Loaded(
                listOf(CallLogEntry(1L, "87012345678", "Анна Петровна Иванова", "8 701 234 56 78", CallLogDirection.INCOMING, 1000L, "14:20"))
            )
        )
        val sms = MutableStateFlow<SmsLoadState>(
            SmsLoadState.Loaded(
                listOf(SmsItem(1L, "+77012345678", "Анна Петровна Иванова", "+7 701 234 56 78", "Привет", 1000L, "14:25", true))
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
        val clock = MutableStateFlow(ClockState(timeFormatted = "15:00", weekdayFormatted = "Суббота", dateFormatted = "28.11.2026"))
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

        // Trigger Dialer (4), Home (5), Revoke permissions (7), and Settings (9) host actions
        viewModel.dispatch(ShellAction.PressDigit('4'))
        viewModel.dispatch(ShellAction.PressDigit('5'))
        viewModel.dispatch(ShellAction.PressDigit('7'))
        viewModel.dispatch(ShellAction.PressDigit('9'))
        assertEquals(
            listOf(
                AdminHostAction.RequestDialerRole,
                AdminHostAction.RequestHomeRole,
                AdminHostAction.RevokeRuntimePermissions,
                AdminHostAction.OpenAndroidSettings
            ),
            emittedActions
        )

        // Change PIN to 2580 (item 10 / '0' key)
        viewModel.dispatch(ShellAction.PressDigit('0'))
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

        // Exit to Home (item 11) and verify old PIN is rejected while new PIN 2580 unlocks
        viewModel.dispatch(ShellAction.TapServiceMenuItem(ServiceMenuItem.EXIT.ordinal))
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
        val clock = MutableStateFlow(ClockState(timeFormatted = "16:10", weekdayFormatted = "Суббота", dateFormatted = "28.11.2026"))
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

        // 2. Call from Contacts fails -> CallError (PressRightSoft opens Contacts at 0, OK calls selected 0)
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

    @Test
    fun `keeps ContactDetail and MessageDetail bound to stable IDs, avoids overwriting slot 2, and emits long-press feedback`() {
        val battery = MutableStateFlow(BatteryState(percent = 80, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true))
        val clock = MutableStateFlow(ClockState(timeFormatted = "17:00", weekdayFormatted = "Суббота", dateFormatted = "28.11.2026"))
        val contacts = MutableStateFlow<ContactsLoadState>(
            ContactsLoadState.Loaded(
                listOf(
                    ContactItem(10L, "Болат", "+77011111111", "7011111111"),
                    ContactItem(20L, "Светлана", "+77022222222", "7022222222")
                )
            )
        )
        val sms = MutableStateFlow<SmsLoadState>(
            SmsLoadState.Loaded(
                listOf(
                    SmsItem(101L, "+77011111111", "Болат", "+7 701 111 11 11", "Старое SMS", 1000L, "16:00", true)
                )
            )
        )
        val speedDial = InMemorySpeedDialStore().apply {
            ('2'..'9').forEachIndexed { idx, digit ->
                assign(digit, "Контакт $digit", "+7705000000$idx")
            }
        }

        val placedCalls = mutableListOf<String>()
        var longPressConfirmCount = 0
        val feedback = object : ShellFeedback {
            override fun onKeyPress(digitOrSymbol: Char?, isSilentMode: Boolean) = Unit
            override fun onLongPressConfirm() {
                longPressConfirmCount += 1
            }
        }

        val viewModel = ShellViewModel(
            batteryFlow = battery,
            networkFlow = network,
            clockFlow = clock,
            contactsFlow = contacts,
            smsFlow = sms,
            speedDialStore = speedDial,
            callExecutor = { placedCalls += it; true },
            feedback = feedback
        )

        // Open ContactDetail for Болат (id=10L at index 0), but first verify ContactsList green-call-only behavior
        viewModel.dispatch(ShellAction.PressRightSoft)
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressLeftSoft)
        viewModel.dispatch(ShellAction.TapContact(0))
        assertTrue(placedCalls.isEmpty())

        viewModel.dispatch(ShellAction.OpenContactDetail(0))
        val detailBeforeRefresh = viewModel.uiState.value.screen as ShellScreen.ContactDetail
        assertEquals(10L, detailBeforeRefresh.contactId)
        assertEquals(0, detailBeforeRefresh.returnIndex)

        // Background contact refresh inserts Анна before Болат -> Болат moves to index 1, detail ID stays 10L!
        contacts.value = ContactsLoadState.Loaded(
            listOf(
                ContactItem(5L, "Анна", "+77000000000", "7000000000"),
                ContactItem(10L, "Болат", "+77011111111", "7011111111"),
                ContactItem(20L, "Светлана", "+77022222222", "7022222222")
            )
        )
        val detailAfterRefresh = viewModel.uiState.value.screen as ShellScreen.ContactDetail
        assertEquals(10L, detailAfterRefresh.contactId)
        assertEquals(1, detailAfterRefresh.returnIndex)

        // Pressing OK on full slots 2..9 MUST NOT overwrite slot 2 and shows warning notice
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals("+77050000000", speedDial.getEntry('2')?.phone)
        assertEquals(
            "Все слоты 2–9 заняты",
            (viewModel.uiState.value.screen as ShellScreen.ContactDetail).speedDialNotice
        )

        // Go back to Contacts -> opens updated position (index 1) -> green key dials Болат -> go Home
        viewModel.dispatch(ShellAction.PressRightSoft)
        assertEquals(
            ShellScreen.ContactsList(selectedIndex = 1, returnToMenu = false),
            viewModel.uiState.value.screen
        )
        viewModel.dispatch(ShellAction.PressGreenCall)
        assertEquals(listOf("+77011111111"), placedCalls)
        viewModel.dispatch(ShellAction.PressRed)

        // Open MessageDetail for 101L, new SMS arrives at top -> 101L moves to index 1, MessageDetail stays on 101L!
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressDigit('3'))
        viewModel.dispatch(ShellAction.PressOk)
        val smsBefore = viewModel.uiState.value.screen as ShellScreen.MessageDetail
        assertEquals(101L, smsBefore.messageId)

        sms.value = SmsLoadState.Loaded(
            listOf(
                SmsItem(202L, "Kaspi.kz", "Kaspi.kz", "Kaspi.kz", "Пополнение", 2000L, "17:01", false),
                SmsItem(101L, "+77011111111", "Болат", "+7 701 111 11 11", "Старое SMS", 1000L, "16:00", true)
            )
        )
        val smsAfter = viewModel.uiState.value.screen as ShellScreen.MessageDetail
        assertEquals(101L, smsAfter.messageId)
        assertEquals(1, smsAfter.returnIndex)

        // LongPress '#' triggers onLongPressConfirm(); empty dialer + PressRed -> Home
        viewModel.dispatch(ShellAction.PressRed)
        viewModel.dispatch(ShellAction.LongPressDigit('#'))
        assertEquals(1, longPressConfirmCount)
    }

    @Test
    fun `manages speed dial 2-9 slots from service menu and saves new contact via contactAdder`() {
        val battery = MutableStateFlow(BatteryState(percent = 85, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Kcell", signalBars = 4, hasSim = true))
        val clock = MutableStateFlow(ClockState(timeFormatted = "18:00", weekdayFormatted = "Суббота", dateFormatted = "28.11.2026"))
        val contacts = MutableStateFlow<ContactsLoadState>(
            ContactsLoadState.Loaded(
                listOf(ContactItem(77L, "Дочь Алия", "+77015556677", "7015556677"))
            )
        )
        val speedDial = InMemorySpeedDialStore()
        val addedContacts = mutableListOf<Pair<String, String>>()
        var shouldSucceedSave = false

        val viewModel = ShellViewModel(
            batteryFlow = battery,
            networkFlow = network,
            clockFlow = clock,
            contactsFlow = contacts,
            speedDialStore = speedDial,
            contactAdder = { name, phone ->
                addedContacts += name to phone
                shouldSucceedSave
            }
        )

        // Enter *#9999# -> 0000 -> 2. Speed dial manager -> assign slot 2 to Дочь Алия -> clear slot 2
        "*#9999#".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        "0000".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressDigit('2'))
        assertEquals(ShellScreen.SpeedDialManager(0), viewModel.uiState.value.screen)

        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(ShellScreen.SpeedDialContactPicker('2', 0), viewModel.uiState.value.screen)
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals("Дочь Алия", speedDial.getEntry('2')?.name)
        assertEquals(
            ShellScreen.SpeedDialManager(selectedSlotIndex = 0, statusNotice = "Слот 2 назначен"),
            viewModel.uiState.value.screen
        )

        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(null, speedDial.getEntry('2'))
        assertEquals(
            ShellScreen.SpeedDialManager(selectedSlotIndex = 0, statusNotice = "Слот 2 очищен"),
            viewModel.uiState.value.screen
        )

        // Return to ServiceMenu -> open AddContactForm -> test error when permission denied, then success
        viewModel.dispatch(ShellAction.PressRightSoft)
        viewModel.dispatch(ShellAction.PressDigit('3'))
        assertEquals(ShellScreen.AddContactForm(returnToServiceMenu = true), viewModel.uiState.value.screen)

        viewModel.dispatch(ShellAction.SubmitNewContact("Қайрат", "+77029998877"))
        val errorScreen = viewModel.uiState.value.screen as ShellScreen.AddContactForm
        assertTrue(errorScreen.errorMessage?.contains("Не удалось сохранить") == true)

        shouldSucceedSave = true
        viewModel.dispatch(ShellAction.SubmitNewContact("Қайрат", "+77029998877"))
        assertEquals(listOf("Қайрат" to "+77029998877", "Қайрат" to "+77029998877"), addedContacts)
        assertEquals(
            ShellScreen.ServiceMenu(
                selectedIndex = ServiceMenuItem.ADD_CONTACT.ordinal,
                statusNotice = "Контакт сохранён"
            ),
            viewModel.uiState.value.screen
        )
    }

    @Test
    fun `adjusts sound settings via Menu 8, syncs silent mode, toggles vibration, and tracks hardware volume changes`() {
        val battery = MutableStateFlow(BatteryState(percent = 90, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true))
        val clock = MutableStateFlow(
            ClockState(timeFormatted = "19:00", weekdayFormatted = "Понедельник", dateFormatted = "30.11.2026")
        )
        val volumeFlow = MutableStateFlow(
            kz.nokia.shell.system.VolumeState(
                ringLevel = 0,
                ringMax = 7,
                callLevel = 4,
                callMax = 7,
                notificationLevel = 3,
                notificationMax = 7,
                isRingSilent = true,
                isNotificationSilent = false,
                vibrateOnCall = true,
                vibrateOnNotification = true
            )
        )
        val systemSilentFlow = MutableStateFlow(true)
        val ringer = object : RingerModeController {
            override val isSilent = systemSilentFlow
            override fun isSystemSilent(): Boolean = systemSilentFlow.value
            override fun setSilentMode(silent: Boolean): Boolean {
                systemSilentFlow.value = silent
                return true
            }
        }
        val adjustCalls = mutableListOf<Triple<kz.nokia.shell.system.VolumeChannel, Int, Boolean>>()
        val volumeController = object : kz.nokia.shell.system.VolumeController {
            override val state = volumeFlow
            override fun adjust(
                channel: kz.nokia.shell.system.VolumeChannel,
                delta: Int,
                showSystemUi: Boolean
            ) {
                adjustCalls += Triple(channel, delta, showSystemUi)
                val cur = volumeFlow.value
                volumeFlow.value = when (channel) {
                    kz.nokia.shell.system.VolumeChannel.RING -> {
                        val next = (cur.ringLevel + delta).coerceIn(0, cur.ringMax)
                        val silent = next == 0
                        systemSilentFlow.value = silent
                        cur.copy(ringLevel = next, isRingSilent = silent)
                    }
                    kz.nokia.shell.system.VolumeChannel.CALL -> {
                        val next = (cur.callLevel + delta).coerceIn(0, cur.callMax)
                        cur.copy(callLevel = next)
                    }
                    kz.nokia.shell.system.VolumeChannel.NOTIFICATION -> {
                        val next = (cur.notificationLevel + delta).coerceIn(0, cur.notificationMax)
                        cur.copy(notificationLevel = next, isNotificationSilent = next == 0)
                    }
                }
            }

            override fun toggleVibrateOnCall() {
                val cur = volumeFlow.value
                volumeFlow.value = cur.copy(vibrateOnCall = !cur.vibrateOnCall)
            }

            override fun toggleVibrateOnNotification() {
                val cur = volumeFlow.value
                volumeFlow.value = cur.copy(vibrateOnNotification = !cur.vibrateOnNotification)
            }
        }

        val viewModel = ShellViewModel(
            batteryFlow = battery,
            networkFlow = network,
            clockFlow = clock,
            ringerModeController = ringer,
            volumeController = volumeController
        )
        assertTrue(viewModel.uiState.value.isSilentMode)

        // Open Menu -> item 8 (Звук) -> raise RING from 0 to 1 -> isSilentMode clears
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressDigit('8'))
        assertEquals(
            ShellScreen.VolumeSetup(selectedIndex = SoundSettingItem.RING_VOLUME.ordinal, returnToMenu = true),
            viewModel.uiState.value.screen
        )
        viewModel.dispatch(ShellAction.PressRight)
        assertEquals(listOf(Triple(kz.nokia.shell.system.VolumeChannel.RING, +1, false)), adjustCalls)
        assertEquals(1, viewModel.uiState.value.volumeState.ringLevel)
        assertFalse(viewModel.uiState.value.isSilentMode)

        // Switch setting to CALL and adjust up
        viewModel.dispatch(ShellAction.PressDown)
        viewModel.dispatch(ShellAction.PressLeftSoft)
        assertEquals(5, viewModel.uiState.value.volumeState.callLevel)

        // Switch setting to NOTIFICATION and adjust up
        viewModel.dispatch(ShellAction.PressDown)
        viewModel.dispatch(ShellAction.PressRight)
        assertEquals(4, viewModel.uiState.value.volumeState.notificationLevel)
        assertEquals(
            Triple(kz.nokia.shell.system.VolumeChannel.NOTIFICATION, +1, false),
            adjustCalls.last()
        )

        // Switch setting to VIBRATE_CALL and toggle via Left
        viewModel.dispatch(ShellAction.PressDown)
        viewModel.dispatch(ShellAction.PressLeft)
        assertFalse(viewModel.uiState.value.volumeState.vibrateOnCall)

        // Switch setting to VIBRATE_NOTIFICATION and toggle via Ok + re-tap touch row
        viewModel.dispatch(ShellAction.PressDown)
        viewModel.dispatch(ShellAction.PressOk)
        assertFalse(viewModel.uiState.value.volumeState.vibrateOnNotification)
        viewModel.dispatch(ShellAction.SelectSoundSetting(SoundSettingItem.VIBRATE_NOTIFICATION.ordinal))
        assertTrue(viewModel.uiState.value.volumeState.vibrateOnNotification)

        // Simulate hardware volume button lowering RING to silent externally
        volumeFlow.value = volumeFlow.value.copy(ringLevel = 0, isRingSilent = true)
        assertTrue(viewModel.uiState.value.isSilentMode)
        assertEquals(0, viewModel.uiState.value.volumeState.ringLevel)
    }
}
