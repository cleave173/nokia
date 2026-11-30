package kz.nokia.shell.ui.screens

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import kz.nokia.shell.shell.ShellAction
import kz.nokia.shell.shell.ShellScreen
import kz.nokia.shell.shell.ShellUiState
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.ui.components.NokiaHardwareFrame
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Корневой экран оболочки Nokia B1.1 с учётом выреза Infinity-U и системных панелей Android 15.
 */
@Composable
fun NokiaShellScreen(
    state: ShellUiState,
    onAction: (ShellAction) -> Unit,
    onKeyTouchDown: (Char?) -> Unit,
    modifier: Modifier = Modifier,
    getCachedPhotoBitmap: (String, Int) -> Bitmap? = { _, _ -> null },
    loadPhotoBitmap: suspend (String, Int) -> Bitmap? = { _, _ -> null },
    onPhotoSaved: () -> Unit = {}
) {
    val activeScreen = state.screen
    if (activeScreen is ShellScreen.PhotosGallery && activeScreen.isFullscreen) {
        FullscreenPhotoViewer(
            photosState = state.photosState,
            selectedIndex = activeScreen.selectedIndex,
            getCachedBitmap = { uri -> getCachedPhotoBitmap(uri, 1600) },
            loadBitmap = { uri -> loadPhotoBitmap(uri, 1600) },
            onPrevClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeft) },
            onNextClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRight) },
            onExitClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
            modifier = modifier
        )
        return
    }
    if (activeScreen is ShellScreen.AddContactForm) {
        AddContactOverlay(
            screen = activeScreen,
            onSaveClick = { name, phone ->
                dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.SubmitNewContact(name, phone))
            },
            onCancelClick = {
                dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft)
            },
            modifier = modifier
        )
        return
    }

    NokiaHardwareFrame(
        network = state.network,
        battery = state.battery,
        isSilentMode = state.isSilentMode,
        isFlashlightOn = state.isFlashlightOn,
        onLeftSoft = { onAction(ShellAction.PressLeftSoft) },
        onRightSoft = { onAction(ShellAction.PressRightSoft) },
        onLongRightSoft = { onAction(ShellAction.LongPressRightSoft) },
        onGreenCall = { onAction(ShellAction.PressGreenCall) },
        onRedHangup = { onAction(ShellAction.PressRed) },
        onUp = { onAction(ShellAction.PressUp) },
        onDown = { onAction(ShellAction.PressDown) },
        onLeft = { onAction(ShellAction.PressLeft) },
        onRight = { onAction(ShellAction.PressRight) },
        onOk = { onAction(ShellAction.PressOk) },
        onDigitClick = { ch -> onAction(ShellAction.PressDigit(ch)) },
        onDigitLongClick = { ch -> onAction(ShellAction.LongPressDigit(ch)) },
        onTouchDown = onKeyTouchDown,
        modifier = modifier
    ) {
        when (val screen = state.screen) {
            ShellScreen.Home -> HomeLcdContent(
                clock = state.clock,
                onMenuClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onContactsClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.Dialer -> DialerLcdContent(
                screen = screen,
                onCallClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackspaceClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                onClearAllLongClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.LongPressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.Menu -> MenuLcdContent(
                selectedIndex = screen.selectedIndex,
                isFlashlightOn = state.isFlashlightOn,
                onPickItem = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.TapMenuItem(idx))
                },
                onSelectClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.ContactsList -> ContactsLcdContent(
                contactsState = state.contactsState,
                selectedIndex = screen.selectedIndex,
                speedDialAssignments = state.speedDialAssignments,
                onRowTap = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.TapContact(idx))
                },
                onCallSelectedClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onOpenDetail = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.OpenContactDetail(idx))
                },
                onAddContactClick = {
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.OpenAddContact(returnToServiceMenu = false))
                },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.ContactDetail -> ContactDetailLcdContent(
                contactsState = state.contactsState,
                contactId = screen.contactId,
                speedDialNotice = screen.speedDialNotice,
                speedDialAssignments = state.speedDialAssignments,
                onCallClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.CallLogList -> CallLogLcdContent(
                callLogState = state.callLogState,
                selectedIndex = screen.selectedIndex,
                onRowTap = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.TapCallLogEntry(idx))
                },
                onCallSelectedClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.MessagesList -> MessagesListLcdContent(
                smsState = state.smsState,
                selectedIndex = screen.selectedIndex,
                onOpenMessage = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.TapSmsItem(idx))
                },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.MessageDetail -> MessageDetailLcdContent(
                smsState = state.smsState,
                messageId = screen.messageId,
                scrollRequestSeq = screen.scrollRequestSeq,
                scrollDirection = screen.scrollDirection,
                onCallSenderClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.FlashlightControl -> FlashlightLcdContent(
                isFlashlightOn = state.isFlashlightOn,
                isAvailable = state.isFlashlightAvailable,
                onToggleClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressOk) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.AlarmSetup -> AlarmSetupLcdContent(
                config = state.alarmConfig,
                onToggleClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressOk) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.CameraCapture -> CameraCaptureLcdContent(
                captureTrigger = state.cameraCaptureTrigger,
                onCaptureClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.CapturePhoto) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                onPhotoSaved = onPhotoSaved,
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.PhotosGallery -> PhotosGalleryLcdContent(
                photosState = state.photosState,
                selectedIndex = screen.selectedIndex,
                isFullscreen = screen.isFullscreen,
                getCachedBitmap = { uri -> getCachedPhotoBitmap(uri, 960) },
                loadBitmap = { uri -> loadPhotoBitmap(uri, 960) },
                onToggleFullscreen = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.TogglePhotoFullscreen) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.VolumeSetup -> VolumeSetupLcdContent(
                selectedIndex = screen.selectedIndex,
                volumeState = state.volumeState,
                onSelectSetting = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.SelectSoundSetting(idx))
                },
                onAdjustVolume = { channel, delta ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.AdjustVolume(channel, delta))
                },
                onPrimaryActionClick = {
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft)
                },
                onBackClick = {
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft)
                },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.UssdResult -> UssdResultLcdContent(
                screen = screen,
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.CallError -> CallErrorLcdContent(
                screen = screen,
                onConfirmClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressOk) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.AdminPinPrompt -> AdminPinPromptLcdContent(
                screen = screen,
                onLoginClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackspaceClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                onClearExitLongClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.LongPressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.ServiceMenu -> ServiceMenuLcdContent(
                screen = screen,
                onPickItem = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.TapServiceMenuItem(idx))
                },
                onSelectClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.AdminStatusView -> AdminStatusLcdContent(
                status = state.kioskStatus,
                scrollRequestSeq = screen.scrollRequestSeq,
                scrollDirection = screen.scrollDirection,
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.AdminPinChange -> AdminPinChangeLcdContent(
                screen = screen,
                onSaveClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackspaceClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                onCancelLongClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.LongPressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.SpeedDialManager -> SpeedDialManagerLcdContent(
                screen = screen,
                speedDialAssignments = state.speedDialAssignments,
                onSlotTap = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.TapSpeedDialSlot(idx))
                },
                onActionClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.SpeedDialContactPicker -> SpeedDialContactPickerLcdContent(
                digit = screen.digit,
                contactsState = state.contactsState,
                selectedContactIndex = screen.selectedContactIndex,
                onPickContact = { idx ->
                    dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PickSpeedDialContact(idx))
                },
                onConfirmClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressLeftSoft) },
                onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                modifier = Modifier.weight(1f)
            )

            is ShellScreen.AddContactForm -> {
                // Handled above as full-screen AddContactOverlay.
            }
        }
    }
}

private fun dispatchWithTouch(
    onKeyTouchDown: (Char?) -> Unit,
    onAction: (ShellAction) -> Unit,
    action: ShellAction
) {
    onKeyTouchDown(null)
    onAction(action)
}

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun NokiaShellHomePreview() {
    NokiaShellTheme {
        NokiaShellScreen(
            state = ShellUiState(
                screen = ShellScreen.Home,
                battery = BatteryState(percent = 87, isCharging = false),
                network = NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true),
                clock = ClockState(
                    timeFormatted = "14:30",
                    weekdayFormatted = "Суббота",
                    dateFormatted = "28.11.2026"
                )
            ),
            onAction = {},
            onKeyTouchDown = {}
        )
    }
}
