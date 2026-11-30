package kz.nokia.shell.shell

import kz.nokia.shell.system.VolumeChannel

/**
 * Все пользовательские действия (как с 3D-кнопок нижней панели, так и касанием по LCD).
 */
sealed interface ShellAction {
    data class PressDigit(val symbol: Char) : ShellAction
    data class LongPressDigit(val symbol: Char) : ShellAction
    data object PressLeftSoft : ShellAction
    data object PressRightSoft : ShellAction
    data object LongPressRightSoft : ShellAction
    data object PressOk : ShellAction
    data object PressUp : ShellAction
    data object PressDown : ShellAction
    data object PressLeft : ShellAction
    data object PressRight : ShellAction
    data object PressGreenCall : ShellAction
    data object PressRed : ShellAction
    data object PressSystemBack : ShellAction
    data class TapMenuItem(val index: Int) : ShellAction
    data class TapContact(val index: Int) : ShellAction
    data class OpenContactDetail(val index: Int) : ShellAction
    data class TapCallLogEntry(val index: Int) : ShellAction
    data class TapSmsItem(val index: Int) : ShellAction
    data class TapServiceMenuItem(val index: Int) : ShellAction
    data class TapSpeedDialSlot(val slotIndex: Int) : ShellAction
    data class PickSpeedDialContact(val contactIndex: Int) : ShellAction
    data class OpenAddContact(val returnToServiceMenu: Boolean) : ShellAction
    data class SubmitNewContact(val name: String, val phone: String) : ShellAction
    data class SelectSoundSetting(val index: Int) : ShellAction
    data class AdjustVolume(val channel: VolumeChannel, val delta: Int) : ShellAction
    data object ToggleVibrateOnCall : ShellAction
    data object ToggleVibrateOnNotification : ShellAction
    data object CapturePhoto : ShellAction
    data object TogglePhotoFullscreen : ShellAction
    data class OpenDialerWithNumber(val rawNumber: String) : ShellAction
    data object ReturnHome : ShellAction
    data object CloseAdminIfOpen : ShellAction
}
