package kz.nokia.shell.shell

import kz.nokia.shell.alarm.AlarmConfig
import kz.nokia.shell.data.CallLogLoadState
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.PhotosLoadState
import kz.nokia.shell.data.SmsLoadState
import kz.nokia.shell.data.SpeedDialEntry
import kz.nokia.shell.kiosk.KioskSystemStatus
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.system.VolumeChannel
import kz.nokia.shell.system.VolumeState

/**
 * Пункты главного меню строго в порядке классической Nokia B1.1 + «Громкость».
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
    PHOTOS(7, "Фотографии"),
    VOLUME(8, "Звук")
}

/**
 * Строки экрана настройки звука («Меню → 8. Звук»).
 */
enum class SoundSettingItem(
    val number: Int,
    val title: String
) {
    RING_VOLUME(1, "Звонок"),
    CALL_VOLUME(2, "Разговор"),
    NOTIFICATION_VOLUME(3, "Уведомления"),
    VIBRATE_CALL(4, "Вибро звонка"),
    VIBRATE_NOTIFICATION(5, "Вибро уведомл.")
}

/**
 * Пункты скрытого сервисного меню администратора (`*#9999#`).
 */
enum class ServiceMenuItem(
    val number: Int,
    val title: String
) {
    STATUS(1, "Статус ролей и прав"),
    SPEED_DIAL(2, "Быстрый набор (2–9)"),
    ADD_CONTACT(3, "Добавить контакт"),
    SET_DIALER(4, "Назначить звонилкой"),
    SET_HOME(5, "Назначить главным экраном"),
    REQUEST_PERMISSIONS(6, "Запросить разрешения"),
    REVOKE_PERMISSIONS(7, "Отозвать разрешения"),
    TOGGLE_KIOSK(8, "Киоск: Вкл/Пауза"),
    ANDROID_SETTINGS(9, "Настройки Android"),
    CHANGE_PIN(10, "Сменить PIN"),
    EXIT(11, "Выход на главный экран")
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
        val contactId: Long,
        val returnIndex: Int = 0,
        val returnToMenu: Boolean,
        val speedDialNotice: String? = null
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
        val messageId: Long,
        val returnIndex: Int = 0,
        val scrollRequestSeq: Int = 0,
        val scrollDirection: Int = 0,
        val returnToMenu: Boolean
    ) : ShellScreen

    data class FlashlightControl(
        val returnToMenu: Boolean = true
    ) : ShellScreen

    data class AlarmSetup(
        val returnToMenu: Boolean = true
    ) : ShellScreen

    data class VolumeSetup(
        val selectedIndex: Int = 0,
        val returnToMenu: Boolean = true
    ) : ShellScreen {
        val selectedSetting: SoundSettingItem
            get() = SoundSettingItem.entries[selectedIndex.coerceIn(0, SoundSettingItem.entries.lastIndex)]
    }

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
        val scrollRequestSeq: Int = 0,
        val scrollDirection: Int = 0
    ) : ShellScreen

    data class CallError(
        val rawNumber: String,
        val message: String
    ) : ShellScreen

    data class AdminPinPrompt(
        val enteredPin: String = "",
        val errorMessage: String? = null
    ) : ShellScreen

    data class ServiceMenu(
        val selectedIndex: Int = 0,
        val statusNotice: String? = null
    ) : ShellScreen

    data class AdminStatusView(
        val scrollRequestSeq: Int = 0,
        val scrollDirection: Int = 0
    ) : ShellScreen

    data class AdminPinChange(
        val newPin: String = "",
        val errorMessage: String? = null
    ) : ShellScreen

    data class SpeedDialManager(
        val selectedSlotIndex: Int = 0,
        val statusNotice: String? = null
    ) : ShellScreen

    data class SpeedDialContactPicker(
        val digit: Char,
        val selectedContactIndex: Int = 0
    ) : ShellScreen

    data class AddContactForm(
        val returnToServiceMenu: Boolean,
        val returnContactsToMenu: Boolean = false,
        val isSaving: Boolean = false,
        val errorMessage: String? = null
    ) : ShellScreen
}

sealed interface ShellEffect {
    data class PlaceCall(val rawNumber: String) : ShellEffect
    data class SendUssd(val code: String) : ShellEffect
    data class SetSystemSilent(val silent: Boolean) : ShellEffect
    data class ToggleOrAssignSpeedDial(val digit: Char, val contactId: Long) : ShellEffect
    data class ToggleNextSpeedDial(val contactId: Long) : ShellEffect
    data class AssignSpeedDialSlot(val digit: Char, val contactId: Long) : ShellEffect
    data class ClearSpeedDialSlot(val digit: Char) : ShellEffect
    data class SaveNewContact(
        val name: String,
        val phone: String,
        val returnToServiceMenu: Boolean,
        val returnContactsToMenu: Boolean
    ) : ShellEffect
    data object ToggleFlashlight : ShellEffect
    data object TurnOffFlashlightForCamera : ShellEffect
    data object ToggleAlarmEnabled : ShellEffect
    data class AdjustAlarmHour(val delta: Int) : ShellEffect
    data class AdjustAlarmMinute(val deltaSteps: Int) : ShellEffect
    data class AdjustSystemVolume(val channel: VolumeChannel, val delta: Int) : ShellEffect
    data object ToggleVibrateOnCall : ShellEffect
    data object ToggleVibrateOnNotification : ShellEffect
    data object CaptureCameraPhoto : ShellEffect
    data object RefreshData : ShellEffect
    data object RefreshAdminStatus : ShellEffect
    data object RequestDialerRole : ShellEffect
    data object RequestHomeRole : ShellEffect
    data object RequestRuntimePermissions : ShellEffect
    data object RevokeRuntimePermissions : ShellEffect
    data object ToggleKioskMode : ShellEffect
    data object OpenAndroidSettings : ShellEffect
    data class SaveAdminPin(val newPin: String) : ShellEffect
}

sealed interface AdminHostAction {
    data object RequestDialerRole : AdminHostAction
    data object RequestHomeRole : AdminHostAction
    data object RequestRuntimePermissions : AdminHostAction
    data object RevokeRuntimePermissions : AdminHostAction
    data object ToggleKioskMode : AdminHostAction
    data object OpenAndroidSettings : AdminHostAction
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
    val volumeState: VolumeState = VolumeState(),
    val kioskStatus: KioskSystemStatus = KioskSystemStatus(),
    val speedDialAssignments: Map<Char, SpeedDialEntry> = emptyMap(),
    val cameraCaptureTrigger: Int = 0
)
