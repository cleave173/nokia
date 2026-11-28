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
import kz.nokia.shell.data.CallLogLoadState
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.ContactsProcessor
import kz.nokia.shell.data.InMemorySpeedDialStore
import kz.nokia.shell.data.RingerModeController
import kz.nokia.shell.data.SpeedDialEntry
import kz.nokia.shell.data.SpeedDialStore
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.system.ShellFeedback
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

private data class DataSnapshot(
    val contacts: ContactsLoadState,
    val callLog: CallLogLoadState,
    val speedDial: Map<Char, SpeedDialEntry>
)

class ShellViewModel(
    batteryFlow: StateFlow<BatteryState>,
    networkFlow: StateFlow<NetworkState>,
    clockFlow: StateFlow<ClockState>,
    private val contactsFlow: StateFlow<ContactsLoadState> = MutableStateFlow(ContactsLoadState.Loaded(emptyList())),
    private val callLogFlow: StateFlow<CallLogLoadState> = MutableStateFlow(CallLogLoadState.Loaded(emptyList())),
    private val speedDialStore: SpeedDialStore = InMemorySpeedDialStore(),
    private val ringerModeController: RingerModeController = RingerModeController.NoOp,
    private val callExecutor: CallExecutor = CallExecutor { false },
    private val ussdExecutor: UssdExecutor = UssdExecutor { _, _ -> },
    private val dataRefresher: DataRefresher = DataRefresher {},
    private val feedback: ShellFeedback = ShellFeedback.NoOp
) : ViewModel() {

    private val navState = MutableStateFlow(
        ShellNavState(isSilentMode = ringerModeController.isSystemSilent())
    )

    private val dataSnapshotFlow = combine(
        contactsFlow,
        callLogFlow,
        speedDialStore.assignments
    ) { contacts, callLog, speedDial ->
        DataSnapshot(contacts = contacts, callLog = callLog, speedDial = speedDial)
    }

    val uiState: StateFlow<ShellUiState> = combine(
        navState,
        batteryFlow,
        networkFlow,
        clockFlow,
        dataSnapshotFlow
    ) { nav, battery, network, clock, data ->
        val enrichedScreen = enrichScreenWithData(nav.screen, data)
        ShellUiState(
            screen = enrichedScreen,
            isSilentMode = nav.isSilentMode,
            isFlashlightOn = nav.isFlashlightOn,
            battery = battery,
            network = network,
            clock = clock,
            contactsState = data.contacts,
            callLogState = data.callLog,
            speedDialAssignments = data.speedDial
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = ShellUiState(
            isSilentMode = navState.value.isSilentMode,
            battery = batteryFlow.value,
            network = networkFlow.value,
            clock = clockFlow.value,
            contactsState = contactsFlow.value,
            callLogState = callLogFlow.value,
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
        navState.update { current ->
            val result = ShellStateMachine.reduce(current, action, context)
            pendingEffect = result.effect
            result.state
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
        val systemSilent = ringerModeController.isSystemSilent()
        navState.update { it.copy(isSilentMode = systemSilent) }
    }

    private fun buildReduceContext(): ShellReduceContext {
        val contacts = (contactsFlow.value as? ContactsLoadState.Loaded)?.contacts.orEmpty()
        val callLog = (callLogFlow.value as? CallLogLoadState.Loaded)?.entries.orEmpty()
        return ShellReduceContext(
            contactsCount = contacts.size,
            callLogCount = callLog.size,
            contactPhoneAt = { idx -> contacts.getOrNull(idx)?.phone },
            callLogNumberAt = { idx -> callLog.getOrNull(idx)?.rawNumber },
            speedDialPhoneForDigit = { digit -> speedDialStore.getEntry(digit)?.phone }
        )
    }

    private fun executeEffect(effect: ShellEffect) {
        when (effect) {
            is ShellEffect.PlaceCall -> callExecutor.placeCall(effect.rawNumber)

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
            }

            is ShellEffect.ToggleOrAssignSpeedDial -> {
                val contact = (contactsFlow.value as? ContactsLoadState.Loaded)
                    ?.contacts?.getOrNull(effect.contactIndex) ?: return
                val existingDigitForContact = speedDialStore.findDigitForPhone(contact.phone)
                if (existingDigitForContact == effect.digit) {
                    speedDialStore.clear(effect.digit)
                } else {
                    if (existingDigitForContact != null) {
                        speedDialStore.clear(existingDigitForContact)
                    }
                    speedDialStore.assign(effect.digit, contact.name, contact.phone)
                }
            }

            is ShellEffect.ToggleNextSpeedDial -> {
                val contact = (contactsFlow.value as? ContactsLoadState.Loaded)
                    ?.contacts?.getOrNull(effect.contactIndex) ?: return
                val existingDigit = speedDialStore.findDigitForPhone(contact.phone)
                if (existingDigit != null) {
                    speedDialStore.clear(existingDigit)
                } else {
                    val freeDigit = speedDialStore.findNextFreeDigit() ?: '2'
                    speedDialStore.assign(freeDigit, contact.name, contact.phone)
                }
            }

            ShellEffect.RefreshData -> dataRefresher.refresh()
        }
    }

    private fun enrichScreenWithData(screen: ShellScreen, data: DataSnapshot): ShellScreen {
        val loadedContacts = (data.contacts as? ContactsLoadState.Loaded)?.contacts.orEmpty()
        val loadedCalls = (data.callLog as? CallLogLoadState.Loaded)?.entries.orEmpty()

        return when (screen) {
            is ShellScreen.Dialer -> {
                val match = ContactsProcessor.findBestDialerMatch(loadedContacts, screen.rawInput)
                screen.copy(matchedContactName = match?.name)
            }
            is ShellScreen.ContactsList -> {
                if (loadedContacts.isEmpty()) {
                    screen.copy(selectedIndex = 0)
                } else {
                    screen.copy(selectedIndex = screen.selectedIndex.coerceIn(0, loadedContacts.lastIndex))
                }
            }
            is ShellScreen.CallLogList -> {
                if (loadedCalls.isEmpty()) {
                    screen.copy(selectedIndex = 0)
                } else {
                    screen.copy(selectedIndex = screen.selectedIndex.coerceIn(0, loadedCalls.lastIndex))
                }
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
        private val speedDialStore: SpeedDialStore,
        private val ringerModeController: RingerModeController,
        private val callExecutor: CallExecutor,
        private val ussdExecutor: UssdExecutor,
        private val dataRefresher: DataRefresher,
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
                speedDialStore = speedDialStore,
                ringerModeController = ringerModeController,
                callExecutor = callExecutor,
                ussdExecutor = ussdExecutor,
                dataRefresher = dataRefresher,
                feedback = feedback
            ) as T
        }
    }
}
