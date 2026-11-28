package kz.nokia.shell.shell

import kz.nokia.shell.data.CallLogLoadState
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.SpeedDialEntry
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.NetworkState

/**
 * Пункты главного меню строго в порядке классической Nokia B1.1.
 */
enum class NokiaMenuItem(
    val number: Int,
    val title: String,
    val stageHint: String
) {
    CONTACTS(1, "Контакты", "Телефонная книга"),
    CALLS(2, "Вызовы", "Журнал вызовов"),
    MESSAGES(3, "Сообщения", "Входящие SMS будут подключены в Этапе 3"),
    FLASHLIGHT(4, "Фонарик", "Управление вспышкой будет подключено в Этапе 3"),
    ALARM(5, "Будильник", "Будильник будет подключён в Этапе 3"),
    CAMERA(6, "Камера", "Камера будет подключена в Этапе 3"),
    PHOTOS(7, "Фотографии", "Просмотр фото будет подключён в Этапе 3")
}

sealed interface ShellScreen {
    data object Home : ShellScreen

    data class Dialer(
        val rawInput: String = "",
        val matchedContactName: String? = null
    ) : ShellScreen {
        val formattedInput: String
            get() = KazakhstanPhoneUtils.formatForLcd(rawInput)

        val isEmergency: Boolean
            get() = KazakhstanPhoneUtils.isKazakhstanEmergency(rawInput)

        val isUssd: Boolean
            get() = KazakhstanPhoneUtils.isUssdCode(rawInput)
    }

    data class Menu(
        val selectedIndex: Int = 0
    ) : ShellScreen {
        val selectedItem: NokiaMenuItem
            get() = NokiaMenuItem.entries[selectedIndex.coerceIn(0, NokiaMenuItem.entries.lastIndex)]
    }

    data class ContactsList(
        val selectedIndex: Int = 0,
        val returnToMenu: Boolean
    ) : ShellScreen

    data class ContactDetail(
        val contactIndex: Int,
        val returnToMenu: Boolean
    ) : ShellScreen

    data class CallLogList(
        val selectedIndex: Int = 0,
        val returnToMenu: Boolean
    ) : ShellScreen

    data class UssdResult(
        val code: String,
        val message: String?,
        val isLoading: Boolean,
        val isError: Boolean,
        val scrollOffset: Int = 0
    ) : ShellScreen

    data class SectionPlaceholder(
        val item: NokiaMenuItem,
        val returnToMenu: Boolean
    ) : ShellScreen

    data object ServiceMenu : ShellScreen
}

sealed interface ShellEffect {
    data class PlaceCall(val rawNumber: String) : ShellEffect
    data class SendUssd(val code: String) : ShellEffect
    data class SetSystemSilent(val silent: Boolean) : ShellEffect
    data class ToggleOrAssignSpeedDial(val digit: Char, val contactIndex: Int) : ShellEffect
    data class ToggleNextSpeedDial(val contactIndex: Int) : ShellEffect
    data object RefreshData : ShellEffect
}

data class ShellNavState(
    val screen: ShellScreen = ShellScreen.Home,
    val isSilentMode: Boolean = false,
    val isFlashlightOn: Boolean = false
)

data class ShellUiState(
    val screen: ShellScreen = ShellScreen.Home,
    val isSilentMode: Boolean = false,
    val isFlashlightOn: Boolean = false,
    val battery: BatteryState = BatteryState(),
    val network: NetworkState = NetworkState(),
    val clock: ClockState = ClockState(),
    val contactsState: ContactsLoadState = ContactsLoadState.Loading,
    val callLogState: CallLogLoadState = CallLogLoadState.Loading,
    val speedDialAssignments: Map<Char, SpeedDialEntry> = emptyMap()
)
