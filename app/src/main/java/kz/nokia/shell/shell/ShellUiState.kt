package kz.nokia.shell.shell

import kz.nokia.shell.alarm.AlarmConfig
import kz.nokia.shell.data.CallLogLoadState
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.PhotosLoadState
import kz.nokia.shell.data.SmsLoadState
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
    val title: String
) {
    CONTACTS(1, "Контакты"),
    CALLS(2, "Вызовы"),
    MESSAGES(3, "Сообщения"),
    FLASHLIGHT(4, "Фонарик"),
    ALARM(5, "Будильник"),
    CAMERA(6, "Камера"),
    PHOTOS(7, "Фотографии")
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

    data class MessagesList(
        val selectedIndex: Int = 0,
        val returnToMenu: Boolean
    ) : ShellScreen

    data class MessageDetail(
        val messageIndex: Int,
        val scrollOffset: Int = 0,
        val returnToMenu: Boolean
    ) : ShellScreen

    data class FlashlightControl(
        val returnToMenu: Boolean = true
    ) : ShellScreen

    data class AlarmSetup(
        val returnToMenu: Boolean = true
    ) : ShellScreen

    data class CameraCapture(
        val returnToMenu: Boolean = true
    ) : ShellScreen

    data class PhotosGallery(
        val selectedIndex: Int = 0,
        val isFullscreen: Boolean = false,
        val returnToMenu: Boolean = true
    ) : ShellScreen

    data class UssdResult(
        val code: String,
        val message: String?,
        val isLoading: Boolean,
        val isError: Boolean,
        val scrollOffset: Int = 0
    ) : ShellScreen

    data object ServiceMenu : ShellScreen
}

sealed interface ShellEffect {
    data class PlaceCall(val rawNumber: String) : ShellEffect
    data class SendUssd(val code: String) : ShellEffect
    data class SetSystemSilent(val silent: Boolean) : ShellEffect
    data class ToggleOrAssignSpeedDial(val digit: Char, val contactIndex: Int) : ShellEffect
    data class ToggleNextSpeedDial(val contactIndex: Int) : ShellEffect
    data object ToggleFlashlight : ShellEffect
    data object TurnOffFlashlightForCamera : ShellEffect
    data object ToggleAlarmEnabled : ShellEffect
    data class AdjustAlarmHour(val delta: Int) : ShellEffect
    data class AdjustAlarmMinute(val deltaSteps: Int) : ShellEffect
    data object CaptureCameraPhoto : ShellEffect
    data object RefreshData : ShellEffect
}

data class ShellNavState(
    val screen: ShellScreen = ShellScreen.Home,
    val isSilentMode: Boolean = false
)

data class ShellUiState(
    val screen: ShellScreen = ShellScreen.Home,
    val isSilentMode: Boolean = false,
    val isFlashlightOn: Boolean = false,
    val isFlashlightAvailable: Boolean = true,
    val battery: BatteryState = BatteryState(),
    val network: NetworkState = NetworkState(),
    val clock: ClockState = ClockState(),
    val contactsState: ContactsLoadState = ContactsLoadState.Loading,
    val callLogState: CallLogLoadState = CallLogLoadState.Loading,
    val smsState: SmsLoadState = SmsLoadState.Loading,
    val photosState: PhotosLoadState = PhotosLoadState.Loading,
    val alarmConfig: AlarmConfig = AlarmConfig(),
    val speedDialAssignments: Map<Char, SpeedDialEntry> = emptyMap(),
    val cameraCaptureTrigger: Int = 0
)
