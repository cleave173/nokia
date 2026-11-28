package kz.nokia.shell.shell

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
    CONTACTS(1, "Контакты", "Телефонная книга будет подключена в Этапе 2"),
    CALLS(2, "Вызовы", "Журнал звонков будет подключён в Этапе 2"),
    MESSAGES(3, "Сообщения", "Входящие SMS будут подключены в Этапе 2"),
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

    data class SectionPlaceholder(
        val item: NokiaMenuItem,
        val returnToMenu: Boolean
    ) : ShellScreen

    data class DialingPlaceholder(
        val rawNumber: String,
        val formattedNumber: String,
        val isEmergency: Boolean,
        val isUssd: Boolean
    ) : ShellScreen

    data object ServiceMenu : ShellScreen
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
    val clock: ClockState = ClockState()
)
