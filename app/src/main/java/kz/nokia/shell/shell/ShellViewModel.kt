package kz.nokia.shell.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kz.nokia.shell.alarm.AlarmConfig
import kz.nokia.shell.alarm.AlarmScheduler
import kz.nokia.shell.alarm.AlarmStore
import kz.nokia.shell.alarm.InMemoryAlarmStore
import kz.nokia.shell.data.CallLogLoadState
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.ContactsProcessor
import kz.nokia.shell.data.InMemorySpeedDialStore
import kz.nokia.shell.data.PhotosLoadState
import kz.nokia.shell.data.RingerModeController
import kz.nokia.shell.data.SmsLoadState
import kz.nokia.shell.data.SpeedDialEntry
import kz.nokia.shell.data.SpeedDialStore
import kz.nokia.shell.kiosk.AdminPinStore
import kz.nokia.shell.kiosk.InMemoryAdminPinStore
import kz.nokia.shell.kiosk.KioskController
import kz.nokia.shell.kiosk.KioskSystemStatus
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.FlashlightController
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.system.ShellFeedback
import kz.nokia.shell.system.VolumeChannel
import kz.nokia.shell.system.VolumeController
import kz.nokia.shell.system.VolumeState
import kz.nokia.shell.telecom.UssdResponse

fun interface CallExecutor {
    fun placeCall(rawNumber: String): Boolean
}

fun interface UssdExecutor {
    fun sendUssd(code: String, onResult: (UssdResponse) -> Unit)
}

fun interface DataRefresher {
    fun refresh()
}

fun interface ContactAdder {
    suspend fun addContact(name: String, phone: String): Boolean
}

private data class DataSnapshot(
    val contacts: ContactsLoadState,
    val callLog: CallLogLoadState,
    val sms: SmsLoadState,
    val photos: PhotosLoadState,
    val speedDial: Map<Char, SpeedDialEntry>
)

private data class HardwareSnapshot(
    val battery: BatteryState,
    val network: NetworkState,
    val clock: ClockState,
    val isFlashlightOn: Boolean,
    val isFlashlightAvailable: Boolean
)

private data class UtilitySnapshot(
    val alarmConfig: AlarmConfig,
    val volumeState: VolumeState,
    val kioskStatus: KioskSystemStatus,
    val cameraCaptureTrigger: Int
)

class ShellViewModel(
    batteryFlow: StateFlow<BatteryState>,
    networkFlow: StateFlow<NetworkState>,
    clockFlow: StateFlow<ClockState>,
    private val contactsFlow: StateFlow<ContactsLoadState> = MutableStateFlow(ContactsLoadState.Loaded(emptyList())),
    private val callLogFlow: StateFlow<CallLogLoadState> = MutableStateFlow(CallLogLoadState.Loaded(emptyList())),
    private val smsFlow: StateFlow<SmsLoadState> = MutableStateFlow(SmsLoadState.Loaded(emptyList())),
    private val photosFlow: StateFlow<PhotosLoadState> = MutableStateFlow(PhotosLoadState.Loaded(emptyList())),
    private val speedDialStore: SpeedDialStore = InMemorySpeedDialStore(),
    private val ringerModeController: RingerModeController = RingerModeController.NoOp,
    private val flashlightController: FlashlightController = FlashlightController.NoOp,
    private val volumeController: VolumeController = VolumeController.NoOp,
    private val alarmStore: AlarmStore = InMemoryAlarmStore(),
    private val alarmScheduler: AlarmScheduler = AlarmScheduler.NoOp,
    private val adminPinStore: AdminPinStore = InMemoryAdminPinStore(),
    private val kioskController: KioskController = KioskController.NoOp,
    private val callExecutor: CallExecutor = CallExecutor { false },
    private val ussdExecutor: UssdExecutor = UssdExecutor { _, _ -> },
    private val dataRefresher: DataRefresher = DataRefresher {},
    private val photosRefresher: DataRefresher = DataRefresher {},
    private val contactAdder: ContactAdder = ContactAdder { _, _ -> false },
    private val feedback: ShellFeedback = ShellFeedback.NoOp
) : ViewModel() {

    private val navState = MutableStateFlow(
        ShellNavState(isSilentMode = ringerModeController.isSystemSilent())
    )
    private val cameraCaptureTrigger = MutableStateFlow(0)

    private val _adminHostActions = MutableSharedFlow<AdminHostAction>(extraBufferCapacity = 8)
    val adminHostActions: SharedFlow<AdminHostAction> = _adminHostActions.asSharedFlow()

    init {
        viewModelScope.launch {
            ringerModeController.isSilent.drop(1).collect { systemSilent ->
                navState.update { it.copy(isSilentMode = systemSilent) }
            }
        }
        viewModelScope.launch {
            volumeController.state.drop(1).collect { volume ->
                navState.update { it.copy(isSilentMode = volume.isRingSilent) }
            }
        }
    }

    private val dataSnapshotFlow = combine(
        contactsFlow,
        callLogFlow,
        smsFlow,
        photosFlow,
        speedDialStore.assignments
    ) { contacts, callLog, sms, photos, speedDial ->
        DataSnapshot(
            contacts = contacts,
            callLog = callLog,
            sms = sms,
            photos = photos,
            speedDial = speedDial
        )
    }

    private val hardwareSnapshotFlow = combine(
        batteryFlow,
        networkFlow,
        clockFlow,
        flashlightController.isOn,
        flashlightController.isAvailable
    ) { battery, network, clock, torchOn, torchAvailable ->
        HardwareSnapshot(
            battery = battery,
            network = network,
            clock = clock,
            isFlashlightOn = torchOn,
            isFlashlightAvailable = torchAvailable
        )
    }

    private val utilitySnapshotFlow = combine(
        alarmStore.config,
        volumeController.state,
        kioskController.status,
        cameraCaptureTrigger
    ) { alarm, volume, kioskStatus, captureTrigger ->
        UtilitySnapshot(
            alarmConfig = alarm,
            volumeState = volume,
            kioskStatus = kioskStatus,
            cameraCaptureTrigger = captureTrigger
        )
    }

    val uiState: StateFlow<ShellUiState> = combine(
        navState,
        hardwareSnapshotFlow,
        dataSnapshotFlow,
        utilitySnapshotFlow
    ) { nav, hw, data, util ->
        val enrichedScreen = enrichScreenWithData(nav.screen, data)
        ShellUiState(
            screen = enrichedScreen,
            isSilentMode = nav.isSilentMode,
            isFlashlightOn = hw.isFlashlightOn,
            isFlashlightAvailable = hw.isFlashlightAvailable,
            battery = hw.battery,
            network = hw.network,
            clock = hw.clock,
            contactsState = data.contacts,
            callLogState = data.callLog,
            smsState = data.sms,
            photosState = data.photos,
            alarmConfig = util.alarmConfig,
            volumeState = util.volumeState,
            kioskStatus = util.kioskStatus,
            speedDialAssignments = data.speedDial,
            cameraCaptureTrigger = util.cameraCaptureTrigger
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ShellUiState(
            isSilentMode = navState.value.isSilentMode,
            isFlashlightOn = flashlightController.isOn.value,
            isFlashlightAvailable = flashlightController.isAvailable.value,
            battery = batteryFlow.value,
            network = networkFlow.value,
            clock = clockFlow.value,
            contactsState = contactsFlow.value,
            callLogState = callLogFlow.value,
            smsState = smsFlow.value,
            photosState = photosFlow.value,
            alarmConfig = alarmStore.config.value,
            volumeState = volumeController.state.value,
            kioskStatus = kioskController.status.value,
            speedDialAssignments = speedDialStore.assignments.value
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

        val context = buildReduceContext()
        var pendingEffect: ShellEffect? = null
        var previousState: ShellNavState? = null
        var nextState: ShellNavState? = null
        navState.update { current ->
            previousState = current
            val result = ShellStateMachine.reduce(current, action, context)
            pendingEffect = result.effect
            nextState = result.state
            result.state
        }

        if (emitFeedback &&
            (action is ShellAction.LongPressDigit || action is ShellAction.LongPressRightSoft) &&
            (pendingEffect != null || previousState != nextState)
        ) {
            feedback.onLongPressConfirm()
        }

        pendingEffect?.let { executeEffect(it) }
    }

    fun emitKeyTouchFeedback(digitOrSymbol: Char? = null) {
        feedback.onKeyPress(
            digitOrSymbol = digitOrSymbol,
            isSilentMode = navState.value.isSilentMode
        )
    }

    fun syncSilentFromSystem() {
        volumeController.refresh()
        val systemSilent = ringerModeController.isSystemSilent() || volumeController.state.value.isRingSilent
        navState.update { it.copy(isSilentMode = systemSilent) }
    }

    fun onPhotoSavedToGallery() {
        photosRefresher.refresh()
    }

    fun setServiceMenuNotice(notice: String) {
        navState.update { current ->
            val screen = current.screen
            if (screen is ShellScreen.ServiceMenu) {
                current.copy(screen = screen.copy(statusNotice = notice))
            } else {
                current
            }
        }
    }

    private fun buildReduceContext(): ShellReduceContext {
        val contacts = (contactsFlow.value as? ContactsLoadState.Loaded)?.contacts.orEmpty()
        val callLog = (callLogFlow.value as? CallLogLoadState.Loaded)?.entries.orEmpty()
        val sms = (smsFlow.value as? SmsLoadState.Loaded)?.messages.orEmpty()
        val photos = (photosFlow.value as? PhotosLoadState.Loaded)?.photos.orEmpty()

        return ShellReduceContext(
            contactsCount = contacts.size,
            callLogCount = callLog.size,
            smsCount = sms.size,
            photosCount = photos.size,
            contactIdAt = { idx -> contacts.getOrNull(idx)?.id },
            contactPhoneAt = { idx -> contacts.getOrNull(idx)?.phone },
            contactPhoneById = { id -> contacts.firstOrNull { it.id == id }?.phone },
            contactIndexById = { id -> contacts.indexOfFirst { it.id == id }.takeIf { it >= 0 } },
            callLogNumberAt = { idx -> callLog.getOrNull(idx)?.rawNumber },
            messageIdAt = { idx -> sms.getOrNull(idx)?.id },
            smsSenderPhoneAt = { idx ->
                val item = sms.getOrNull(idx)
                if (item != null && item.isNumericSender) item.rawAddress else null
            },
            smsSenderPhoneById = { id ->
                val item = sms.firstOrNull { it.id == id }
                if (item != null && item.isNumericSender) item.rawAddress else null
            },
            messageIndexById = { id -> sms.indexOfFirst { it.id == id }.takeIf { it >= 0 } },
            speedDialPhoneForDigit = { digit -> speedDialStore.getEntry(digit)?.phone },
            verifyAdminPin = { candidate -> adminPinStore.verify(candidate) }
        )
    }

    private fun executeEffect(effect: ShellEffect) {
        when (effect) {
            is ShellEffect.PlaceCall -> {
                val started = callExecutor.placeCall(effect.rawNumber)
                if (!started) {
                    navState.update { current ->
                        current.copy(
                            screen = ShellScreen.CallError(
                                rawNumber = effect.rawNumber,
                                message = buildCallErrorMessage(effect.rawNumber)
                            )
                        )
                    }
                }
            }

            is ShellEffect.SendUssd -> {
                ussdExecutor.sendUssd(effect.code) { response ->
                    navState.update { current ->
                        val screen = current.screen
                        if (screen is ShellScreen.UssdResult && screen.code == response.code) {
                            current.copy(
                                screen = screen.copy(
                                    message = response.message,
                                    isLoading = false,
                                    isError = response.isError
                                )
                            )
                        } else {
                            current
                        }
                    }
                }
            }

            is ShellEffect.SetSystemSilent -> {
                ringerModeController.setSilentMode(effect.silent)
                volumeController.refresh()
            }

            is ShellEffect.ToggleOrAssignSpeedDial -> {
                val contact = (contactsFlow.value as? ContactsLoadState.Loaded)
                    ?.contacts?.firstOrNull { it.id == effect.contactId } ?: return
                val existingDigitForContact = speedDialStore.findDigitForPhone(contact.phone)
                if (existingDigitForContact == effect.digit) {
                    speedDialStore.clear(effect.digit)
                } else {
                    if (existingDigitForContact != null) {
                        speedDialStore.clear(existingDigitForContact)
                    }
                    speedDialStore.assign(effect.digit, contact.name, contact.phone)
                }
                setContactSpeedDialNotice(effect.contactId, null)
            }

            is ShellEffect.ToggleNextSpeedDial -> {
                val contact = (contactsFlow.value as? ContactsLoadState.Loaded)
                    ?.contacts?.firstOrNull { it.id == effect.contactId } ?: return
                val existingDigit = speedDialStore.findDigitForPhone(contact.phone)
                if (existingDigit != null) {
                    speedDialStore.clear(existingDigit)
                    setContactSpeedDialNotice(effect.contactId, null)
                } else {
                    val freeDigit = speedDialStore.findNextFreeDigit()
                    if (freeDigit != null) {
                        speedDialStore.assign(freeDigit, contact.name, contact.phone)
                        setContactSpeedDialNotice(effect.contactId, null)
                    } else {
                        setContactSpeedDialNotice(effect.contactId, "Все слоты 2–9 заняты")
                    }
                }
            }

            is ShellEffect.AssignSpeedDialSlot -> {
                val contact = (contactsFlow.value as? ContactsLoadState.Loaded)
                    ?.contacts?.firstOrNull { it.id == effect.contactId } ?: return
                val existingDigit = speedDialStore.findDigitForPhone(contact.phone)
                if (existingDigit != null && existingDigit != effect.digit) {
                    speedDialStore.clear(existingDigit)
                }
                speedDialStore.assign(effect.digit, contact.name, contact.phone)
            }

            is ShellEffect.ClearSpeedDialSlot -> {
                speedDialStore.clear(effect.digit)
            }

            is ShellEffect.SaveNewContact -> {
                viewModelScope.launch {
                    val saved = contactAdder.addContact(effect.name, effect.phone)
                    if (saved) {
                        dataRefresher.refresh()
                        navState.update { current ->
                            if (current.screen is ShellScreen.AddContactForm) {
                                val nextScreen = if (effect.returnToServiceMenu) {
                                    ShellScreen.ServiceMenu(
                                        selectedIndex = ServiceMenuItem.ADD_CONTACT.ordinal,
                                        statusNotice = "Контакт сохранён"
                                    )
                                } else {
                                    ShellScreen.ContactsList(
                                        selectedIndex = 0,
                                        returnToMenu = effect.returnContactsToMenu
                                    )
                                }
                                current.copy(screen = nextScreen)
                            } else {
                                current
                            }
                        }
                    } else {
                        navState.update { current ->
                            val screen = current.screen
                            if (screen is ShellScreen.AddContactForm) {
                                current.copy(
                                    screen = screen.copy(
                                        isSaving = false,
                                        errorMessage = "Не удалось сохранить. Проверьте права Контактов"
                                    )
                                )
                            } else {
                                current
                            }
                        }
                    }
                }
            }

            ShellEffect.ToggleFlashlight -> {
                flashlightController.toggle()
            }

            ShellEffect.TurnOffFlashlightForCamera -> {
                flashlightController.turnOffForCamera()
            }

            ShellEffect.ToggleAlarmEnabled -> {
                val updated = alarmStore.toggleEnabled()
                alarmScheduler.sync(updated)
            }

            is ShellEffect.AdjustAlarmHour -> {
                val updated = alarmStore.adjustHour(effect.delta)
                if (updated.enabled) {
                    alarmScheduler.sync(updated)
                }
            }

            is ShellEffect.AdjustAlarmMinute -> {
                val updated = alarmStore.adjustMinute(effect.deltaSteps)
                if (updated.enabled) {
                    alarmScheduler.sync(updated)
                }
            }

            is ShellEffect.AdjustSystemVolume -> {
                volumeController.adjust(effect.channel, effect.delta, showSystemUi = false)
                if (effect.channel == VolumeChannel.RING || effect.channel == VolumeChannel.NOTIFICATION) {
                    ringerModeController.refresh()
                    syncSilentFromSystem()
                }
            }

            ShellEffect.ToggleVibrateOnCall -> {
                volumeController.toggleVibrateOnCall()
            }

            ShellEffect.ToggleVibrateOnNotification -> {
                volumeController.toggleVibrateOnNotification()
            }

            ShellEffect.CaptureCameraPhoto -> {
                cameraCaptureTrigger.update { it + 1 }
            }

            ShellEffect.RefreshData -> dataRefresher.refresh()

            ShellEffect.RefreshAdminStatus -> kioskController.refreshStatus()

            ShellEffect.RequestDialerRole -> {
                _adminHostActions.tryEmit(AdminHostAction.RequestDialerRole)
            }

            ShellEffect.RequestHomeRole -> {
                _adminHostActions.tryEmit(AdminHostAction.RequestHomeRole)
            }

            ShellEffect.RequestRuntimePermissions -> {
                _adminHostActions.tryEmit(AdminHostAction.RequestRuntimePermissions)
            }

            ShellEffect.RevokeRuntimePermissions -> {
                _adminHostActions.tryEmit(AdminHostAction.RevokeRuntimePermissions)
            }

            ShellEffect.ToggleKioskMode -> {
                _adminHostActions.tryEmit(AdminHostAction.ToggleKioskMode)
            }

            ShellEffect.OpenAndroidSettings -> {
                _adminHostActions.tryEmit(AdminHostAction.OpenAndroidSettings)
            }

            is ShellEffect.SaveAdminPin -> {
                adminPinStore.updatePin(effect.newPin)
            }
        }
    }

    private fun buildCallErrorMessage(rawNumber: String): String {
        return if (KazakhstanPhoneUtils.isKazakhstanEmergency(rawNumber)) {
            "Не удалось открыть экстренный вызов.\nПроверьте SIM и права в *#9999#"
        } else {
            "Не удалось выполнить вызов.\nПроверьте права телефона в *#9999#"
        }
    }

    private fun setContactSpeedDialNotice(contactId: Long, notice: String?) {
        navState.update { current ->
            val screen = current.screen
            if (screen is ShellScreen.ContactDetail && screen.contactId == contactId) {
                current.copy(screen = screen.copy(speedDialNotice = notice))
            } else {
                current
            }
        }
    }

    private fun enrichScreenWithData(screen: ShellScreen, data: DataSnapshot): ShellScreen {
        val loadedContacts = (data.contacts as? ContactsLoadState.Loaded)?.contacts.orEmpty()
        val loadedCalls = (data.callLog as? CallLogLoadState.Loaded)?.entries.orEmpty()
        val loadedSms = (data.sms as? SmsLoadState.Loaded)?.messages.orEmpty()
        val loadedPhotos = (data.photos as? PhotosLoadState.Loaded)?.photos.orEmpty()

        return when (screen) {
            is ShellScreen.Dialer -> {
                val match = ContactsProcessor.findBestDialerMatch(loadedContacts, screen.rawInput)
                screen.copy(matchedContactName = match?.name)
            }
            is ShellScreen.ContactsList -> {
                if (loadedContacts.isEmpty()) screen.copy(selectedIndex = 0)
                else screen.copy(selectedIndex = screen.selectedIndex.coerceIn(0, loadedContacts.lastIndex))
            }
            is ShellScreen.ContactDetail -> {
                val updatedIdx = loadedContacts.indexOfFirst { it.id == screen.contactId }
                if (updatedIdx >= 0) screen.copy(returnIndex = updatedIdx) else screen
            }
            is ShellScreen.CallLogList -> {
                if (loadedCalls.isEmpty()) screen.copy(selectedIndex = 0)
                else screen.copy(selectedIndex = screen.selectedIndex.coerceIn(0, loadedCalls.lastIndex))
            }
            is ShellScreen.MessagesList -> {
                if (loadedSms.isEmpty()) screen.copy(selectedIndex = 0)
                else screen.copy(selectedIndex = screen.selectedIndex.coerceIn(0, loadedSms.lastIndex))
            }
            is ShellScreen.MessageDetail -> {
                val updatedIdx = loadedSms.indexOfFirst { it.id == screen.messageId }
                if (updatedIdx >= 0) screen.copy(returnIndex = updatedIdx) else screen
            }
            is ShellScreen.PhotosGallery -> {
                if (loadedPhotos.isEmpty()) screen.copy(selectedIndex = 0, isFullscreen = false)
                else screen.copy(selectedIndex = screen.selectedIndex.coerceIn(0, loadedPhotos.lastIndex))
            }
            is ShellScreen.SpeedDialContactPicker -> {
                if (loadedContacts.isEmpty()) screen.copy(selectedContactIndex = 0)
                else screen.copy(selectedContactIndex = screen.selectedContactIndex.coerceIn(0, loadedContacts.lastIndex))
            }
            else -> screen
        }
    }

    class Factory(
        private val batteryFlow: StateFlow<BatteryState>,
        private val networkFlow: StateFlow<NetworkState>,
        private val clockFlow: StateFlow<ClockState>,
        private val contactsFlow: StateFlow<ContactsLoadState>,
        private val callLogFlow: StateFlow<CallLogLoadState>,
        private val smsFlow: StateFlow<SmsLoadState>,
        private val photosFlow: StateFlow<PhotosLoadState>,
        private val speedDialStore: SpeedDialStore,
        private val ringerModeController: RingerModeController,
        private val flashlightController: FlashlightController,
        private val volumeController: VolumeController,
        private val alarmStore: AlarmStore,
        private val alarmScheduler: AlarmScheduler,
        private val adminPinStore: AdminPinStore,
        private val kioskController: KioskController,
        private val callExecutor: CallExecutor,
        private val ussdExecutor: UssdExecutor,
        private val dataRefresher: DataRefresher,
        private val photosRefresher: DataRefresher,
        private val contactAdder: ContactAdder,
        private val feedback: ShellFeedback
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ShellViewModel(
                batteryFlow = batteryFlow,
                networkFlow = networkFlow,
                clockFlow = clockFlow,
                contactsFlow = contactsFlow,
                callLogFlow = callLogFlow,
                smsFlow = smsFlow,
                photosFlow = photosFlow,
                speedDialStore = speedDialStore,
                ringerModeController = ringerModeController,
                flashlightController = flashlightController,
                volumeController = volumeController,
                alarmStore = alarmStore,
                alarmScheduler = alarmScheduler,
                adminPinStore = adminPinStore,
                kioskController = kioskController,
                callExecutor = callExecutor,
                ussdExecutor = ussdExecutor,
                dataRefresher = dataRefresher,
                photosRefresher = photosRefresher,
                contactAdder = contactAdder,
                feedback = feedback
            ) as T
        }
    }
}
