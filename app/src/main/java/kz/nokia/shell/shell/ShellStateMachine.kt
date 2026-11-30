package kz.nokia.shell.shell

import kz.nokia.shell.data.SpeedDialStore
import kz.nokia.shell.kiosk.AdminPinValidator
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import kz.nokia.shell.system.VolumeChannel

data class ShellReduceContext(
    val contactsCount: Int = 0,
    val callLogCount: Int = 0,
    val smsCount: Int = 0,
    val photosCount: Int = 0,
    val contactIdAt: (Int) -> Long? = { idx -> if (idx in 0 until contactsCount) idx.toLong() + 1L else null },
    val contactPhoneAt: (Int) -> String? = { null },
    val contactPhoneById: (Long) -> String? = { id -> contactPhoneAt((id - 1L).toInt()) },
    val contactIndexById: (Long) -> Int? = { null },
    val callLogNumberAt: (Int) -> String? = { null },
    val messageIdAt: (Int) -> Long? = { idx -> if (idx in 0 until smsCount) idx.toLong() + 1L else null },
    val smsSenderPhoneAt: (Int) -> String? = { null },
    val smsSenderPhoneById: (Long) -> String? = { id -> smsSenderPhoneAt((id - 1L).toInt()) },
    val messageIndexById: (Long) -> Int? = { null },
    val speedDialPhoneForDigit: (Char) -> String? = { null },
    val verifyAdminPin: (String) -> Boolean = { it == AdminPinValidator.DEFAULT_PIN }
)

data class ShellReduceResult(
    val state: ShellNavState,
    val effect: ShellEffect? = null
)

/**
 * Чистый конечный автомат навигации оболочки Nokia (Этап 4).
 */
object ShellStateMachine {

    const val MAX_DIAL_LENGTH = 20

    private val VALID_DIAL_CHARS = setOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '#', '+'
    )

    fun reduce(
        state: ShellNavState,
        action: ShellAction,
        context: ShellReduceContext = ShellReduceContext()
    ): ShellReduceResult {
        return when (action) {
            is ShellAction.PressDigit -> handleDigitPress(state, action.symbol)
            is ShellAction.LongPressDigit -> handleDigitLongPress(state, action.symbol, context)
            ShellAction.PressLeftSoft -> handleLeftSoft(state, context)
            ShellAction.PressRightSoft -> handleRightSoft(state, context)
            ShellAction.LongPressRightSoft -> handleLongRightSoft(state, context)
            ShellAction.PressOk -> handleOk(state, context)
            ShellAction.PressUp -> handleUp(state, context)
            ShellAction.PressDown -> handleDown(state, context)
            ShellAction.PressLeft -> handleLeft(state, context)
            ShellAction.PressRight -> handleRight(state, context)
            ShellAction.PressGreenCall -> handleGreenCall(state, context)
            ShellAction.PressRed -> handleRed(state)
            ShellAction.PressSystemBack -> handleSystemBack(state, context)
            is ShellAction.TapMenuItem -> openMenuItem(state, action.index)
            is ShellAction.TapContact -> handleTapContact(state, action.index, context)
            is ShellAction.OpenContactDetail -> openContactDetail(state, action.index, context)
            is ShellAction.TapCallLogEntry -> handleTapCallLogEntry(state, action.index, context)
            is ShellAction.TapSmsItem -> openMessageDetail(state, action.index, context)
            is ShellAction.TapServiceMenuItem -> activateServiceMenuItem(state, action.index)
            is ShellAction.TapSpeedDialSlot -> handleTapSpeedDialSlot(state, action.slotIndex, context)
            is ShellAction.PickSpeedDialContact -> handlePickSpeedDialContact(state, action.contactIndex, context)
            is ShellAction.OpenAddContact -> openAddContactForm(state, action.returnToServiceMenu)
            is ShellAction.SubmitNewContact -> submitNewContact(state, action.name, action.phone)
            is ShellAction.SelectSoundSetting -> selectSoundSetting(state, action.index)
            is ShellAction.AdjustVolume -> adjustVolume(state, action.channel, action.delta)
            ShellAction.ToggleVibrateOnCall -> ShellReduceResult(state, ShellEffect.ToggleVibrateOnCall)
            ShellAction.ToggleVibrateOnNotification ->
                ShellReduceResult(state, ShellEffect.ToggleVibrateOnNotification)
            ShellAction.CapturePhoto -> triggerCameraCapture(state)
            ShellAction.TogglePhotoFullscreen -> togglePhotoFullscreen(state)
            is ShellAction.OpenDialerWithNumber -> openDialerWithNumber(state, action.rawNumber)
            ShellAction.ReturnHome -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
            ShellAction.CloseAdminIfOpen -> closeAdminIfOpen(state)
        }
    }

    private fun handleDigitPress(state: ShellNavState, symbol: Char): ShellReduceResult {
        if (symbol !in VALID_DIAL_CHARS) return ShellReduceResult(state)
        return when (val screen = state.screen) {
            ShellScreen.Home -> {
                ShellReduceResult(state.copy(screen = ShellScreen.Dialer(rawInput = symbol.toString())))
            }

            is ShellScreen.Dialer -> {
                if (screen.rawInput.length >= MAX_DIAL_LENGTH) return ShellReduceResult(state)
                val nextInput = screen.rawInput + symbol
                if (KazakhstanPhoneUtils.isAdminCode(nextInput)) {
                    ShellReduceResult(state.copy(screen = ShellScreen.AdminPinPrompt()))
                } else {
                    ShellReduceResult(state.copy(screen = screen.copy(rawInput = nextInput)))
                }
            }

            is ShellScreen.Menu -> {
                if (symbol in '1'..'9') {
                    val idx = symbol - '1'
                    if (idx in NokiaMenuItem.entries.indices) {
                        openMenuItem(state, idx)
                    } else {
                        ShellReduceResult(state)
                    }
                } else {
                    ShellReduceResult(state)
                }
            }

            is ShellScreen.ContactDetail -> {
                if (SpeedDialStore.isValidDigit(symbol)) {
                    ShellReduceResult(
                        state = state.copy(screen = screen.copy(speedDialNotice = null)),
                        effect = ShellEffect.ToggleOrAssignSpeedDial(symbol, screen.contactId)
                    )
                } else {
                    ShellReduceResult(state)
                }
            }

            is ShellScreen.AdminPinPrompt -> {
                if (symbol in '0'..'9' && screen.enteredPin.length < AdminPinValidator.PIN_LENGTH) {
                    ShellReduceResult(
                        state.copy(
                            screen = screen.copy(
                                enteredPin = screen.enteredPin + symbol,
                                errorMessage = null
                            )
                        )
                    )
                } else {
                    ShellReduceResult(state)
                }
            }

            is ShellScreen.ServiceMenu -> {
                when (symbol) {
                    in '1'..'9' -> activateServiceMenuItem(state, symbol - '1')
                    '0' -> activateServiceMenuItem(state, 9)
                    else -> ShellReduceResult(state)
                }
            }

            is ShellScreen.SpeedDialManager -> {
                if (SpeedDialStore.isValidDigit(symbol)) {
                    ShellReduceResult(state.copy(screen = screen.copy(selectedSlotIndex = symbol - '2', statusNotice = null)))
                } else {
                    ShellReduceResult(state)
                }
            }

            is ShellScreen.AdminPinChange -> {
                if (symbol in '0'..'9' && screen.newPin.length < AdminPinValidator.PIN_LENGTH) {
                    ShellReduceResult(
                        state.copy(
                            screen = screen.copy(
                                newPin = screen.newPin + symbol,
                                errorMessage = null
                            )
                        )
                    )
                } else {
                    ShellReduceResult(state)
                }
            }

            else -> ShellReduceResult(state)
        }
    }

    private fun handleDigitLongPress(
        state: ShellNavState,
        symbol: Char,
        context: ShellReduceContext
    ): ShellReduceResult {
        return when (val screen = state.screen) {
            ShellScreen.Home -> when {
                symbol == '0' || symbol == '*' -> {
                    ShellReduceResult(state.copy(screen = ShellScreen.Dialer(rawInput = "+")))
                }
                symbol == '#' -> {
                    val nextSilent = !state.isSilentMode
                    ShellReduceResult(
                        state = state.copy(isSilentMode = nextSilent),
                        effect = ShellEffect.SetSystemSilent(nextSilent)
                    )
                }
                SpeedDialStore.isValidDigit(symbol) -> {
                    val targetPhone = context.speedDialPhoneForDigit(symbol)?.trim().orEmpty()
                    if (targetPhone.isNotEmpty()) {
                        ShellReduceResult(
                            state = state,
                            effect = ShellEffect.PlaceCall(targetPhone)
                        )
                    } else {
                        ShellReduceResult(state)
                    }
                }
                else -> ShellReduceResult(state)
            }

            is ShellScreen.Dialer -> when (symbol) {
                '0', '*' -> {
                    if (screen.rawInput.isEmpty()) {
                        ShellReduceResult(state.copy(screen = screen.copy(rawInput = "+")))
                    } else {
                        ShellReduceResult(state)
                    }
                }
                else -> ShellReduceResult(state)
            }

            else -> ShellReduceResult(state)
        }
    }

    private fun handleLeftSoft(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        return when (val screen = state.screen) {
            ShellScreen.Home -> ShellReduceResult(state.copy(screen = ShellScreen.Menu(selectedIndex = 0)))
            is ShellScreen.Menu -> openMenuItem(state, screen.selectedIndex)
            is ShellScreen.Dialer -> initiateCallFromDialer(state, screen)
            is ShellScreen.ContactsList -> {
                if (context.contactsCount <= 0) {
                    openAddContactForm(state, returnToServiceMenu = false)
                } else {
                    callContactAt(state, screen.selectedIndex, context)
                }
            }
            is ShellScreen.ContactDetail -> callContactById(state, screen.contactId, context)
            is ShellScreen.CallLogList -> callLogEntryAt(state, screen.selectedIndex, context)
            is ShellScreen.MessagesList -> openMessageDetail(state, screen.selectedIndex, context)
            is ShellScreen.MessageDetail -> callSmsSenderById(state, screen.messageId, context)
            is ShellScreen.FlashlightControl -> ShellReduceResult(state, ShellEffect.ToggleFlashlight)
            is ShellScreen.AlarmSetup -> ShellReduceResult(state, ShellEffect.ToggleAlarmEnabled)
            is ShellScreen.VolumeSetup -> activateSoundSetting(state, screen, +1)
            is ShellScreen.CameraCapture -> ShellReduceResult(state, ShellEffect.CaptureCameraPhoto)
            is ShellScreen.PhotosGallery -> togglePhotoFullscreen(state)
            is ShellScreen.AdminPinPrompt -> submitAdminPin(state, screen, context)
            is ShellScreen.ServiceMenu -> activateServiceMenuItem(state, screen.selectedIndex)
            is ShellScreen.SpeedDialManager -> activateSpeedDialSlot(state, screen.selectedSlotIndex, context)
            is ShellScreen.SpeedDialContactPicker -> assignSpeedDialFromPicker(state, screen.digit, screen.selectedContactIndex, context)
            is ShellScreen.AdminPinChange -> submitNewAdminPin(state, screen)
            is ShellScreen.CallError -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
            is ShellScreen.AddContactForm,
            is ShellScreen.UssdResult,
            is ShellScreen.AdminStatusView -> ShellReduceResult(state)
        }
    }

    private fun handleRightSoft(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        return when (val screen = state.screen) {
            ShellScreen.Home -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.ContactsList(selectedIndex = 0, returnToMenu = false)),
                effect = ShellEffect.RefreshData
            )

            is ShellScreen.Dialer -> eraseLastDialChar(state, screen)

            is ShellScreen.ContactsList -> backFromContacts(state, screen.returnToMenu)

            is ShellScreen.ContactDetail -> ShellReduceResult(
                state.copy(
                    screen = ShellScreen.ContactsList(
                        selectedIndex = context.contactIndexById(screen.contactId) ?: screen.returnIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )

            is ShellScreen.CallLogList -> backFromCallLog(state, screen.returnToMenu)

            is ShellScreen.MessagesList -> backToMenuOrHome(state, NokiaMenuItem.MESSAGES, screen.returnToMenu)

            is ShellScreen.MessageDetail -> ShellReduceResult(
                state.copy(
                    screen = ShellScreen.MessagesList(
                        selectedIndex = context.messageIndexById(screen.messageId) ?: screen.returnIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )

            is ShellScreen.FlashlightControl -> backToMenuOrHome(state, NokiaMenuItem.FLASHLIGHT, screen.returnToMenu)
            is ShellScreen.AlarmSetup -> backToMenuOrHome(state, NokiaMenuItem.ALARM, screen.returnToMenu)
            is ShellScreen.VolumeSetup -> backToMenuOrHome(state, NokiaMenuItem.VOLUME, screen.returnToMenu)
            is ShellScreen.CameraCapture -> backToMenuOrHome(state, NokiaMenuItem.CAMERA, screen.returnToMenu)
            is ShellScreen.PhotosGallery -> {
                if (screen.isFullscreen) {
                    ShellReduceResult(state.copy(screen = screen.copy(isFullscreen = false)))
                } else {
                    backToMenuOrHome(state, NokiaMenuItem.PHOTOS, screen.returnToMenu)
                }
            }

            is ShellScreen.AdminPinPrompt -> {
                if (screen.enteredPin.isEmpty()) {
                    ShellReduceResult(state.copy(screen = ShellScreen.Home))
                } else {
                    ShellReduceResult(
                        state.copy(
                            screen = screen.copy(
                                enteredPin = screen.enteredPin.dropLast(1),
                                errorMessage = null
                            )
                        )
                    )
                }
            }

            is ShellScreen.AdminStatusView -> ShellReduceResult(
                state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.STATUS.ordinal))
            )

            is ShellScreen.SpeedDialManager -> ShellReduceResult(
                state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.SPEED_DIAL.ordinal))
            )

            is ShellScreen.SpeedDialContactPicker -> ShellReduceResult(
                state.copy(screen = ShellScreen.SpeedDialManager(selectedSlotIndex = (screen.digit - '2').coerceIn(0, 7)))
            )

            is ShellScreen.AddContactForm -> closeAddContactForm(state, screen)

            is ShellScreen.AdminPinChange -> {
                if (screen.newPin.isEmpty()) {
                    ShellReduceResult(
                        state.copy(
                            screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.CHANGE_PIN.ordinal)
                        )
                    )
                } else {
                    ShellReduceResult(
                        state.copy(
                            screen = screen.copy(
                                newPin = screen.newPin.dropLast(1),
                                errorMessage = null
                            )
                        )
                    )
                }
            }

            is ShellScreen.Menu,
            is ShellScreen.UssdResult,
            is ShellScreen.CallError,
            is ShellScreen.ServiceMenu -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }
    }

    private fun handleLongRightSoft(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        return when (state.screen) {
            is ShellScreen.Dialer,
            is ShellScreen.AdminPinPrompt -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
            is ShellScreen.AdminPinChange -> ShellReduceResult(
                state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.CHANGE_PIN.ordinal))
            )
            else -> handleRightSoft(state, context)
        }
    }

    private fun handleOk(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        return when (val screen = state.screen) {
            ShellScreen.Home -> ShellReduceResult(state.copy(screen = ShellScreen.Menu(selectedIndex = 0)))
            is ShellScreen.Menu -> openMenuItem(state, screen.selectedIndex)
            is ShellScreen.Dialer -> initiateCallFromDialer(state, screen)
            is ShellScreen.ContactsList -> callContactAt(state, screen.selectedIndex, context)
            is ShellScreen.ContactDetail -> ShellReduceResult(
                state = state.copy(screen = screen.copy(speedDialNotice = null)),
                effect = ShellEffect.ToggleNextSpeedDial(screen.contactId)
            )
            is ShellScreen.CallLogList -> callLogEntryAt(state, screen.selectedIndex, context)
            is ShellScreen.MessagesList -> openMessageDetail(state, screen.selectedIndex, context)
            is ShellScreen.MessageDetail -> callSmsSenderById(state, screen.messageId, context)
            is ShellScreen.FlashlightControl -> ShellReduceResult(state, ShellEffect.ToggleFlashlight)
            is ShellScreen.AlarmSetup -> ShellReduceResult(state, ShellEffect.ToggleAlarmEnabled)
            is ShellScreen.VolumeSetup -> activateSoundSetting(state, screen, +1)
            is ShellScreen.CameraCapture -> ShellReduceResult(state, ShellEffect.CaptureCameraPhoto)
            is ShellScreen.PhotosGallery -> togglePhotoFullscreen(state)
            is ShellScreen.AdminPinPrompt -> submitAdminPin(state, screen, context)
            is ShellScreen.ServiceMenu -> activateServiceMenuItem(state, screen.selectedIndex)
            is ShellScreen.SpeedDialManager -> activateSpeedDialSlot(state, screen.selectedSlotIndex, context)
            is ShellScreen.SpeedDialContactPicker -> assignSpeedDialFromPicker(state, screen.digit, screen.selectedContactIndex, context)
            is ShellScreen.AdminPinChange -> submitNewAdminPin(state, screen)
            is ShellScreen.CallError -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
            is ShellScreen.AddContactForm,
            is ShellScreen.UssdResult,
            is ShellScreen.AdminStatusView -> ShellReduceResult(state)
        }
    }

    private fun handleUp(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        val menuCount = NokiaMenuItem.entries.size
        return when (val screen = state.screen) {
            ShellScreen.Home -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.ContactsList(selectedIndex = 0, returnToMenu = false)),
                effect = ShellEffect.RefreshData
            )
            is ShellScreen.Menu -> {
                val next = (screen.selectedIndex - 1 + menuCount) % menuCount
                ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
            }
            is ShellScreen.ServiceMenu -> {
                val count = ServiceMenuItem.entries.size
                val next = (screen.selectedIndex - 1 + count) % count
                ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next, statusNotice = null)))
            }
            is ShellScreen.SpeedDialManager -> {
                val count = SpeedDialStore.ALLOWED_DIGITS.size
                val next = (screen.selectedSlotIndex - 1 + count) % count
                ShellReduceResult(state.copy(screen = screen.copy(selectedSlotIndex = next, statusNotice = null)))
            }
            is ShellScreen.SpeedDialContactPicker -> {
                stepList(context.contactsCount, screen.selectedContactIndex, -1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedContactIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.ContactsList -> {
                stepList(context.contactsCount, screen.selectedIndex, -1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.CallLogList -> {
                stepList(context.callLogCount, screen.selectedIndex, -1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.MessagesList -> {
                stepList(context.smsCount, screen.selectedIndex, -1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.MessageDetail -> {
                ShellReduceResult(
                    state.copy(
                        screen = screen.copy(
                            scrollRequestSeq = screen.scrollRequestSeq + 1,
                            scrollDirection = -1
                        )
                    )
                )
            }
            is ShellScreen.AlarmSetup -> ShellReduceResult(state, ShellEffect.AdjustAlarmMinute(+1))
            is ShellScreen.VolumeSetup -> stepSoundSetting(state, screen, -1)
            is ShellScreen.PhotosGallery -> {
                stepList(context.photosCount, screen.selectedIndex, -1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.UssdResult -> {
                ShellReduceResult(
                    state.copy(
                        screen = screen.copy(
                            scrollRequestSeq = screen.scrollRequestSeq + 1,
                            scrollDirection = -1
                        )
                    )
                )
            }
            is ShellScreen.AdminStatusView -> {
                ShellReduceResult(
                    state.copy(
                        screen = screen.copy(
                            scrollRequestSeq = screen.scrollRequestSeq + 1,
                            scrollDirection = -1
                        )
                    )
                )
            }
            else -> ShellReduceResult(state)
        }
    }

    private fun handleDown(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        val menuCount = NokiaMenuItem.entries.size
        return when (val screen = state.screen) {
            ShellScreen.Home -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.ContactsList(selectedIndex = 0, returnToMenu = false)),
                effect = ShellEffect.RefreshData
            )
            is ShellScreen.Menu -> {
                val next = (screen.selectedIndex + 1) % menuCount
                ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
            }
            is ShellScreen.ServiceMenu -> {
                val count = ServiceMenuItem.entries.size
                val next = (screen.selectedIndex + 1) % count
                ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next, statusNotice = null)))
            }
            is ShellScreen.SpeedDialManager -> {
                val count = SpeedDialStore.ALLOWED_DIGITS.size
                val next = (screen.selectedSlotIndex + 1) % count
                ShellReduceResult(state.copy(screen = screen.copy(selectedSlotIndex = next, statusNotice = null)))
            }
            is ShellScreen.SpeedDialContactPicker -> {
                stepList(context.contactsCount, screen.selectedContactIndex, +1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedContactIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.ContactsList -> {
                stepList(context.contactsCount, screen.selectedIndex, +1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.CallLogList -> {
                stepList(context.callLogCount, screen.selectedIndex, +1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.MessagesList -> {
                stepList(context.smsCount, screen.selectedIndex, +1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.MessageDetail -> {
                ShellReduceResult(
                    state.copy(
                        screen = screen.copy(
                            scrollRequestSeq = screen.scrollRequestSeq + 1,
                            scrollDirection = +1
                        )
                    )
                )
            }
            is ShellScreen.AlarmSetup -> ShellReduceResult(state, ShellEffect.AdjustAlarmMinute(-1))
            is ShellScreen.VolumeSetup -> stepSoundSetting(state, screen, +1)
            is ShellScreen.PhotosGallery -> {
                stepList(context.photosCount, screen.selectedIndex, +1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.UssdResult -> {
                ShellReduceResult(
                    state.copy(
                        screen = screen.copy(
                            scrollRequestSeq = screen.scrollRequestSeq + 1,
                            scrollDirection = +1
                        )
                    )
                )
            }
            is ShellScreen.AdminStatusView -> {
                ShellReduceResult(
                    state.copy(
                        screen = screen.copy(
                            scrollRequestSeq = screen.scrollRequestSeq + 1,
                            scrollDirection = +1
                        )
                    )
                )
            }
            else -> ShellReduceResult(state)
        }
    }

    private fun handleLeft(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        val menuCount = NokiaMenuItem.entries.size
        return when (val screen = state.screen) {
            is ShellScreen.Dialer -> eraseLastDialChar(state, screen)
            is ShellScreen.Menu -> {
                val next = (screen.selectedIndex - 1 + menuCount) % menuCount
                ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
            }
            is ShellScreen.ContactDetail -> ShellReduceResult(
                state.copy(
                    screen = ShellScreen.ContactsList(
                        selectedIndex = context.contactIndexById(screen.contactId) ?: screen.returnIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )
            is ShellScreen.MessageDetail -> ShellReduceResult(
                state.copy(
                    screen = ShellScreen.MessagesList(
                        selectedIndex = context.messageIndexById(screen.messageId) ?: screen.returnIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )
            is ShellScreen.AlarmSetup -> ShellReduceResult(state, ShellEffect.AdjustAlarmHour(-1))
            is ShellScreen.VolumeSetup -> activateSoundSetting(state, screen, -1)
            is ShellScreen.SpeedDialManager -> ShellReduceResult(
                state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.SPEED_DIAL.ordinal))
            )
            is ShellScreen.SpeedDialContactPicker -> ShellReduceResult(
                state.copy(screen = ShellScreen.SpeedDialManager(selectedSlotIndex = (screen.digit - '2').coerceIn(0, 7)))
            )
            is ShellScreen.PhotosGallery -> {
                stepList(context.photosCount, screen.selectedIndex, -1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            is ShellScreen.AdminPinPrompt -> {
                if (screen.enteredPin.isEmpty()) {
                    ShellReduceResult(state)
                } else {
                    ShellReduceResult(
                        state.copy(
                            screen = screen.copy(
                                enteredPin = screen.enteredPin.dropLast(1),
                                errorMessage = null
                            )
                        )
                    )
                }
            }
            is ShellScreen.AdminPinChange -> {
                if (screen.newPin.isEmpty()) {
                    ShellReduceResult(state)
                } else {
                    ShellReduceResult(
                        state.copy(
                            screen = screen.copy(
                                newPin = screen.newPin.dropLast(1),
                                errorMessage = null
                            )
                        )
                    )
                }
            }
            else -> ShellReduceResult(state)
        }
    }

    private fun handleRight(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        val menuCount = NokiaMenuItem.entries.size
        return when (val screen = state.screen) {
            is ShellScreen.Menu -> {
                val next = (screen.selectedIndex + 1) % menuCount
                ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
            }
            is ShellScreen.ContactsList -> openContactDetail(state, screen.selectedIndex, context)
            is ShellScreen.MessagesList -> openMessageDetail(state, screen.selectedIndex, context)
            is ShellScreen.AlarmSetup -> ShellReduceResult(state, ShellEffect.AdjustAlarmHour(+1))
            is ShellScreen.VolumeSetup -> activateSoundSetting(state, screen, +1)
            is ShellScreen.PhotosGallery -> {
                stepList(context.photosCount, screen.selectedIndex, +1)?.let { next ->
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                } ?: ShellReduceResult(state)
            }
            else -> ShellReduceResult(state)
        }
    }

    private fun handleGreenCall(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        return when (val screen = state.screen) {
            ShellScreen.Home -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.CallLogList(selectedIndex = 0, returnToMenu = false)),
                effect = ShellEffect.RefreshData
            )
            is ShellScreen.Dialer -> initiateCallFromDialer(state, screen)
            is ShellScreen.ContactsList -> callContactAt(state, screen.selectedIndex, context)
            is ShellScreen.ContactDetail -> callContactById(state, screen.contactId, context)
            is ShellScreen.CallLogList -> callLogEntryAt(state, screen.selectedIndex, context)
            is ShellScreen.MessageDetail -> callSmsSenderById(state, screen.messageId, context)
            is ShellScreen.CameraCapture -> ShellReduceResult(state, ShellEffect.CaptureCameraPhoto)
            else -> ShellReduceResult(state)
        }
    }

    private fun handleRed(state: ShellNavState): ShellReduceResult {
        return when (state.screen) {
            ShellScreen.Home -> ShellReduceResult(state)
            else -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }
    }

    private fun handleSystemBack(
        state: ShellNavState,
        context: ShellReduceContext
    ): ShellReduceResult {
        return when (val screen = state.screen) {
            ShellScreen.Home -> ShellReduceResult(state)
            is ShellScreen.ContactsList -> backFromContacts(state, screen.returnToMenu)
            is ShellScreen.ContactDetail -> ShellReduceResult(
                state.copy(
                    screen = ShellScreen.ContactsList(
                        selectedIndex = context.contactIndexById(screen.contactId) ?: screen.returnIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )
            is ShellScreen.CallLogList -> backFromCallLog(state, screen.returnToMenu)
            is ShellScreen.MessagesList -> backToMenuOrHome(state, NokiaMenuItem.MESSAGES, screen.returnToMenu)
            is ShellScreen.MessageDetail -> ShellReduceResult(
                state.copy(
                    screen = ShellScreen.MessagesList(
                        selectedIndex = context.messageIndexById(screen.messageId) ?: screen.returnIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )
            is ShellScreen.FlashlightControl -> backToMenuOrHome(state, NokiaMenuItem.FLASHLIGHT, screen.returnToMenu)
            is ShellScreen.AlarmSetup -> backToMenuOrHome(state, NokiaMenuItem.ALARM, screen.returnToMenu)
            is ShellScreen.VolumeSetup -> backToMenuOrHome(state, NokiaMenuItem.VOLUME, screen.returnToMenu)
            is ShellScreen.CameraCapture -> backToMenuOrHome(state, NokiaMenuItem.CAMERA, screen.returnToMenu)
            is ShellScreen.PhotosGallery -> {
                if (screen.isFullscreen) {
                    ShellReduceResult(state.copy(screen = screen.copy(isFullscreen = false)))
                } else {
                    backToMenuOrHome(state, NokiaMenuItem.PHOTOS, screen.returnToMenu)
                }
            }
            is ShellScreen.AdminStatusView -> ShellReduceResult(
                state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.STATUS.ordinal))
            )

            is ShellScreen.SpeedDialManager -> ShellReduceResult(
                state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.SPEED_DIAL.ordinal))
            )

            is ShellScreen.SpeedDialContactPicker -> ShellReduceResult(
                state.copy(screen = ShellScreen.SpeedDialManager(selectedSlotIndex = (screen.digit - '2').coerceIn(0, 7)))
            )

            is ShellScreen.AddContactForm -> closeAddContactForm(state, screen)
            is ShellScreen.AdminPinChange -> ShellReduceResult(
                state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.CHANGE_PIN.ordinal))
            )
            is ShellScreen.Menu,
            is ShellScreen.Dialer,
            is ShellScreen.UssdResult,
            is ShellScreen.CallError,
            is ShellScreen.AdminPinPrompt,
            is ShellScreen.ServiceMenu -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }
    }

    private fun submitAdminPin(
        state: ShellNavState,
        screen: ShellScreen.AdminPinPrompt,
        context: ShellReduceContext
    ): ShellReduceResult {
        return if (context.verifyAdminPin(screen.enteredPin)) {
            ShellReduceResult(
                state = state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = 0)),
                effect = ShellEffect.RefreshAdminStatus
            )
        } else {
            ShellReduceResult(
                state.copy(
                    screen = screen.copy(
                        enteredPin = "",
                        errorMessage = "Неверный PIN"
                    )
                )
            )
        }
    }

    private fun submitNewAdminPin(
        state: ShellNavState,
        screen: ShellScreen.AdminPinChange
    ): ShellReduceResult {
        if (!AdminPinValidator.isValidPinFormat(screen.newPin)) {
            return ShellReduceResult(
                state.copy(screen = screen.copy(errorMessage = "Введите 4 цифры"))
            )
        }
        return ShellReduceResult(
            state = state.copy(
                screen = ShellScreen.ServiceMenu(
                    selectedIndex = ServiceMenuItem.CHANGE_PIN.ordinal,
                    statusNotice = "PIN обновлён"
                )
            ),
            effect = ShellEffect.SaveAdminPin(screen.newPin)
        )
    }

    private fun activateServiceMenuItem(state: ShellNavState, index: Int): ShellReduceResult {
        if (state.screen !is ShellScreen.ServiceMenu) return ShellReduceResult(state)
        val safeIndex = index.coerceIn(0, ServiceMenuItem.entries.lastIndex)
        val item = ServiceMenuItem.entries[safeIndex]
        val updatedMenu = ShellScreen.ServiceMenu(selectedIndex = safeIndex)

        return when (item) {
            ServiceMenuItem.STATUS -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.AdminStatusView()),
                effect = ShellEffect.RefreshAdminStatus
            )
            ServiceMenuItem.SPEED_DIAL -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.SpeedDialManager()),
                effect = ShellEffect.RefreshData
            )
            ServiceMenuItem.ADD_CONTACT -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.AddContactForm(returnToServiceMenu = true))
            )
            ServiceMenuItem.SET_DIALER -> ShellReduceResult(
                state = state.copy(screen = updatedMenu),
                effect = ShellEffect.RequestDialerRole
            )
            ServiceMenuItem.SET_HOME -> ShellReduceResult(
                state = state.copy(screen = updatedMenu),
                effect = ShellEffect.RequestHomeRole
            )
            ServiceMenuItem.REQUEST_PERMISSIONS -> ShellReduceResult(
                state = state.copy(screen = updatedMenu),
                effect = ShellEffect.RequestRuntimePermissions
            )
            ServiceMenuItem.REVOKE_PERMISSIONS -> ShellReduceResult(
                state = state.copy(screen = updatedMenu),
                effect = ShellEffect.RevokeRuntimePermissions
            )
            ServiceMenuItem.TOGGLE_KIOSK -> ShellReduceResult(
                state = state.copy(screen = updatedMenu),
                effect = ShellEffect.ToggleKioskMode
            )
            ServiceMenuItem.ANDROID_SETTINGS -> ShellReduceResult(
                state = state.copy(screen = updatedMenu),
                effect = ShellEffect.OpenAndroidSettings
            )
            ServiceMenuItem.CHANGE_PIN -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.AdminPinChange())
            )
            ServiceMenuItem.EXIT -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.Home)
            )
        }
    }

    private fun handleTapSpeedDialSlot(
        state: ShellNavState,
        slotIndex: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        val screen = state.screen as? ShellScreen.SpeedDialManager ?: return ShellReduceResult(state)
        val safeIdx = slotIndex.coerceIn(0, SpeedDialStore.ALLOWED_DIGITS.lastIndex)
        return if (screen.selectedSlotIndex == safeIdx) {
            activateSpeedDialSlot(state, safeIdx, context)
        } else {
            ShellReduceResult(state.copy(screen = screen.copy(selectedSlotIndex = safeIdx, statusNotice = null)))
        }
    }

    private fun activateSpeedDialSlot(
        state: ShellNavState,
        slotIndex: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        if (state.screen !is ShellScreen.SpeedDialManager) return ShellReduceResult(state)
        val safeIdx = slotIndex.coerceIn(0, SpeedDialStore.ALLOWED_DIGITS.lastIndex)
        val digit = SpeedDialStore.ALLOWED_DIGITS[safeIdx]
        val hasExisting = !context.speedDialPhoneForDigit(digit).isNullOrBlank()
        return if (hasExisting) {
            ShellReduceResult(
                state = state.copy(
                    screen = ShellScreen.SpeedDialManager(
                        selectedSlotIndex = safeIdx,
                        statusNotice = "Слот $digit очищен"
                    )
                ),
                effect = ShellEffect.ClearSpeedDialSlot(digit)
            )
        } else if (context.contactsCount > 0) {
            ShellReduceResult(
                state = state.copy(screen = ShellScreen.SpeedDialContactPicker(digit = digit, selectedContactIndex = 0)),
                effect = ShellEffect.RefreshData
            )
        } else {
            ShellReduceResult(
                state.copy(
                    screen = ShellScreen.SpeedDialManager(
                        selectedSlotIndex = safeIdx,
                        statusNotice = "Нет контактов"
                    )
                )
            )
        }
    }

    private fun handlePickSpeedDialContact(
        state: ShellNavState,
        contactIndex: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        val screen = state.screen as? ShellScreen.SpeedDialContactPicker ?: return ShellReduceResult(state)
        if (context.contactsCount <= 0) return ShellReduceResult(state)
        val safeIdx = contactIndex.coerceIn(0, context.contactsCount - 1)
        return if (screen.selectedContactIndex == safeIdx) {
            assignSpeedDialFromPicker(state, screen.digit, safeIdx, context)
        } else {
            ShellReduceResult(state.copy(screen = screen.copy(selectedContactIndex = safeIdx)))
        }
    }

    private fun assignSpeedDialFromPicker(
        state: ShellNavState,
        digit: Char,
        contactIndex: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        if (context.contactsCount <= 0) return ShellReduceResult(state)
        val safeIdx = contactIndex.coerceIn(0, context.contactsCount - 1)
        val contactId = context.contactIdAt(safeIdx) ?: return ShellReduceResult(state)
        return ShellReduceResult(
            state = state.copy(
                screen = ShellScreen.SpeedDialManager(
                    selectedSlotIndex = (digit - '2').coerceIn(0, 7),
                    statusNotice = "Слот $digit назначен"
                )
            ),
            effect = ShellEffect.AssignSpeedDialSlot(digit, contactId)
        )
    }

    private fun openAddContactForm(state: ShellNavState, returnToServiceMenu: Boolean): ShellReduceResult {
        val returnContactsToMenu = (state.screen as? ShellScreen.ContactsList)?.returnToMenu ?: false
        return ShellReduceResult(
            state.copy(
                screen = ShellScreen.AddContactForm(
                    returnToServiceMenu = returnToServiceMenu,
                    returnContactsToMenu = returnContactsToMenu
                )
            )
        )
    }

    private fun submitNewContact(state: ShellNavState, name: String, phone: String): ShellReduceResult {
        val screen = state.screen as? ShellScreen.AddContactForm ?: return ShellReduceResult(state)
        if (screen.isSaving) return ShellReduceResult(state)
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isEmpty()) {
            return ShellReduceResult(state.copy(screen = screen.copy(errorMessage = "Введите имя")))
        }
        if (KazakhstanPhoneUtils.extractDigits(cleanPhone).isEmpty()) {
            return ShellReduceResult(state.copy(screen = screen.copy(errorMessage = "Введите номер")))
        }
        return ShellReduceResult(
            state = state.copy(screen = screen.copy(isSaving = true, errorMessage = null)),
            effect = ShellEffect.SaveNewContact(
                name = cleanName,
                phone = cleanPhone,
                returnToServiceMenu = screen.returnToServiceMenu,
                returnContactsToMenu = screen.returnContactsToMenu
            )
        )
    }

    private fun closeAddContactForm(state: ShellNavState, screen: ShellScreen.AddContactForm): ShellReduceResult {
        return if (screen.returnToServiceMenu) {
            ShellReduceResult(state.copy(screen = ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.ADD_CONTACT.ordinal)))
        } else {
            ShellReduceResult(
                state.copy(
                    screen = ShellScreen.ContactsList(
                        selectedIndex = 0,
                        returnToMenu = screen.returnContactsToMenu
                    )
                )
            )
        }
    }

    private fun closeAdminIfOpen(state: ShellNavState): ShellReduceResult {
        return when (val screen = state.screen) {
            is ShellScreen.AdminPinPrompt,
            is ShellScreen.ServiceMenu,
            is ShellScreen.AdminStatusView,
            is ShellScreen.SpeedDialManager,
            is ShellScreen.SpeedDialContactPicker,
            is ShellScreen.AdminPinChange -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
            is ShellScreen.AddContactForm -> {
                if (screen.returnToServiceMenu) ShellReduceResult(state.copy(screen = ShellScreen.Home))
                else ShellReduceResult(state)
            }
            else -> ShellReduceResult(state)
        }
    }

    private fun openMenuItem(state: ShellNavState, index: Int): ShellReduceResult {
        if (state.screen !is ShellScreen.Menu) return ShellReduceResult(state)
        val safeIndex = index.coerceIn(0, NokiaMenuItem.entries.lastIndex)
        val item = NokiaMenuItem.entries[safeIndex]
        return when (item) {
            NokiaMenuItem.CONTACTS -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.ContactsList(selectedIndex = 0, returnToMenu = true)),
                effect = ShellEffect.RefreshData
            )
            NokiaMenuItem.CALLS -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.CallLogList(selectedIndex = 0, returnToMenu = true)),
                effect = ShellEffect.RefreshData
            )
            NokiaMenuItem.MESSAGES -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.MessagesList(selectedIndex = 0, returnToMenu = true)),
                effect = ShellEffect.RefreshData
            )
            NokiaMenuItem.FLASHLIGHT -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.FlashlightControl(returnToMenu = true))
            )
            NokiaMenuItem.ALARM -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.AlarmSetup(returnToMenu = true))
            )
            NokiaMenuItem.CAMERA -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.CameraCapture(returnToMenu = true)),
                effect = ShellEffect.TurnOffFlashlightForCamera
            )
            NokiaMenuItem.PHOTOS -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.PhotosGallery(selectedIndex = 0, isFullscreen = false, returnToMenu = true)),
                effect = ShellEffect.RefreshData
            )
            NokiaMenuItem.VOLUME -> ShellReduceResult(
                state = state.copy(screen = ShellScreen.VolumeSetup(returnToMenu = true))
            )
        }
    }

    private fun stepSoundSetting(
        state: ShellNavState,
        screen: ShellScreen.VolumeSetup,
        delta: Int
    ): ShellReduceResult {
        val count = SoundSettingItem.entries.size
        val current = screen.selectedIndex.coerceIn(0, count - 1)
        val step = if (delta < 0) -1 else 1
        val nextIndex = (current + step + count) % count
        return ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = nextIndex)))
    }

    private fun activateSoundSetting(
        state: ShellNavState,
        screen: ShellScreen.VolumeSetup,
        delta: Int
    ): ShellReduceResult = when (screen.selectedSetting) {
        SoundSettingItem.RING_VOLUME -> adjustVolume(state, VolumeChannel.RING, delta)
        SoundSettingItem.CALL_VOLUME -> adjustVolume(state, VolumeChannel.CALL, delta)
        SoundSettingItem.NOTIFICATION_VOLUME -> adjustVolume(state, VolumeChannel.NOTIFICATION, delta)
        SoundSettingItem.VIBRATE_CALL -> ShellReduceResult(state, ShellEffect.ToggleVibrateOnCall)
        SoundSettingItem.VIBRATE_NOTIFICATION ->
            ShellReduceResult(state, ShellEffect.ToggleVibrateOnNotification)
    }

    private fun selectSoundSetting(
        state: ShellNavState,
        index: Int
    ): ShellReduceResult {
        val screen = state.screen as? ShellScreen.VolumeSetup ?: return ShellReduceResult(state)
        val normalizedIndex = index.coerceIn(0, SoundSettingItem.entries.lastIndex)
        val currentIndex = screen.selectedIndex.coerceIn(0, SoundSettingItem.entries.lastIndex)
        if (currentIndex == normalizedIndex) {
            return when (screen.selectedSetting) {
                SoundSettingItem.VIBRATE_CALL -> ShellReduceResult(state, ShellEffect.ToggleVibrateOnCall)
                SoundSettingItem.VIBRATE_NOTIFICATION ->
                    ShellReduceResult(state, ShellEffect.ToggleVibrateOnNotification)
                SoundSettingItem.RING_VOLUME,
                SoundSettingItem.CALL_VOLUME,
                SoundSettingItem.NOTIFICATION_VOLUME -> ShellReduceResult(state)
            }
        }
        return ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = normalizedIndex)))
    }

    private fun adjustVolume(
        state: ShellNavState,
        channel: VolumeChannel,
        delta: Int
    ): ShellReduceResult {
        val screen = state.screen as? ShellScreen.VolumeSetup ?: return ShellReduceResult(state)
        val settingIndex = when (channel) {
            VolumeChannel.RING -> SoundSettingItem.RING_VOLUME.ordinal
            VolumeChannel.CALL -> SoundSettingItem.CALL_VOLUME.ordinal
            VolumeChannel.NOTIFICATION -> SoundSettingItem.NOTIFICATION_VOLUME.ordinal
        }
        val clampedDelta = delta.coerceIn(-1, 1)
        val nextState = state.copy(screen = screen.copy(selectedIndex = settingIndex))
        if (clampedDelta == 0) return ShellReduceResult(nextState)
        return ShellReduceResult(
            state = nextState,
            effect = ShellEffect.AdjustSystemVolume(channel, clampedDelta)
        )
    }

    private fun handleTapContact(
        state: ShellNavState,
        index: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        val current = state.screen as? ShellScreen.ContactsList ?: return ShellReduceResult(state)
        if (context.contactsCount <= 0) return ShellReduceResult(state)
        val safeIndex = index.coerceIn(0, context.contactsCount - 1)
        return if (current.selectedIndex == safeIndex) {
            callContactAt(state, safeIndex, context)
        } else {
            ShellReduceResult(state.copy(screen = current.copy(selectedIndex = safeIndex)))
        }
    }

    private fun handleTapCallLogEntry(
        state: ShellNavState,
        index: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        val current = state.screen as? ShellScreen.CallLogList ?: return ShellReduceResult(state)
        if (context.callLogCount <= 0) return ShellReduceResult(state)
        val safeIndex = index.coerceIn(0, context.callLogCount - 1)
        return if (current.selectedIndex == safeIndex) {
            callLogEntryAt(state, safeIndex, context)
        } else {
            ShellReduceResult(state.copy(screen = current.copy(selectedIndex = safeIndex)))
        }
    }

    private fun openContactDetail(
        state: ShellNavState,
        index: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        val current = state.screen as? ShellScreen.ContactsList ?: return ShellReduceResult(state)
        if (context.contactsCount <= 0) return ShellReduceResult(state)
        val safeIndex = index.coerceIn(0, context.contactsCount - 1)
        val contactId = context.contactIdAt(safeIndex) ?: return ShellReduceResult(state)
        return ShellReduceResult(
            state.copy(
                screen = ShellScreen.ContactDetail(
                    contactId = contactId,
                    returnIndex = safeIndex,
                    returnToMenu = current.returnToMenu
                )
            )
        )
    }

    private fun openMessageDetail(
        state: ShellNavState,
        index: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        val current = state.screen as? ShellScreen.MessagesList ?: return ShellReduceResult(state)
        if (context.smsCount <= 0) return ShellReduceResult(state)
        val safeIndex = index.coerceIn(0, context.smsCount - 1)
        val messageId = context.messageIdAt(safeIndex) ?: return ShellReduceResult(state)
        return ShellReduceResult(
            state.copy(
                screen = ShellScreen.MessageDetail(
                    messageId = messageId,
                    returnIndex = safeIndex,
                    scrollRequestSeq = 0,
                    scrollDirection = 0,
                    returnToMenu = current.returnToMenu
                )
            )
        )
    }

    private fun callContactAt(
        state: ShellNavState,
        index: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        if (context.contactsCount <= 0) return ShellReduceResult(state)
        val safeIndex = index.coerceIn(0, context.contactsCount - 1)
        val phone = context.contactPhoneAt(safeIndex)?.trim().orEmpty()
        if (phone.isEmpty()) return ShellReduceResult(state)
        return ShellReduceResult(state = state, effect = ShellEffect.PlaceCall(phone))
    }

    private fun callContactById(
        state: ShellNavState,
        contactId: Long,
        context: ShellReduceContext
    ): ShellReduceResult {
        val phone = context.contactPhoneById(contactId)?.trim().orEmpty()
        if (phone.isEmpty()) return ShellReduceResult(state)
        return ShellReduceResult(state = state, effect = ShellEffect.PlaceCall(phone))
    }

    private fun callLogEntryAt(
        state: ShellNavState,
        index: Int,
        context: ShellReduceContext
    ): ShellReduceResult {
        if (context.callLogCount <= 0) return ShellReduceResult(state)
        val safeIndex = index.coerceIn(0, context.callLogCount - 1)
        val number = context.callLogNumberAt(safeIndex)?.trim().orEmpty()
        if (number.isEmpty()) return ShellReduceResult(state)
        return ShellReduceResult(state = state, effect = ShellEffect.PlaceCall(number))
    }

    private fun callSmsSenderById(
        state: ShellNavState,
        messageId: Long,
        context: ShellReduceContext
    ): ShellReduceResult {
        val phone = context.smsSenderPhoneById(messageId)?.trim().orEmpty()
        if (phone.isEmpty()) return ShellReduceResult(state)
        return ShellReduceResult(state = state, effect = ShellEffect.PlaceCall(phone))
    }

    private fun triggerCameraCapture(state: ShellNavState): ShellReduceResult {
        if (state.screen !is ShellScreen.CameraCapture) return ShellReduceResult(state)
        return ShellReduceResult(state, ShellEffect.CaptureCameraPhoto)
    }

    private fun togglePhotoFullscreen(state: ShellNavState): ShellReduceResult {
        val current = state.screen as? ShellScreen.PhotosGallery ?: return ShellReduceResult(state)
        return ShellReduceResult(state.copy(screen = current.copy(isFullscreen = !current.isFullscreen)))
    }

    private fun openDialerWithNumber(state: ShellNavState, rawNumber: String): ShellReduceResult {
        val sanitized = buildString(rawNumber.length) {
            for (ch in rawNumber.trim()) {
                if (ch in VALID_DIAL_CHARS) append(ch)
            }
        }.take(MAX_DIAL_LENGTH)
        return if (sanitized.isEmpty()) {
            ShellReduceResult(state.copy(screen = ShellScreen.Dialer("")))
        } else if (KazakhstanPhoneUtils.isAdminCode(sanitized)) {
            ShellReduceResult(state.copy(screen = ShellScreen.AdminPinPrompt()))
        } else {
            ShellReduceResult(state.copy(screen = ShellScreen.Dialer(rawInput = sanitized)))
        }
    }

    private fun stepList(count: Int, current: Int, delta: Int): Int? {
        if (count <= 0) return null
        val safe = current.coerceIn(0, count - 1)
        return (safe + delta + count) % count
    }

    private fun backFromContacts(state: ShellNavState, returnToMenu: Boolean): ShellReduceResult =
        backToMenuOrHome(state, NokiaMenuItem.CONTACTS, returnToMenu)

    private fun backFromCallLog(state: ShellNavState, returnToMenu: Boolean): ShellReduceResult =
        backToMenuOrHome(state, NokiaMenuItem.CALLS, returnToMenu)

    private fun backToMenuOrHome(
        state: ShellNavState,
        item: NokiaMenuItem,
        returnToMenu: Boolean
    ): ShellReduceResult = if (returnToMenu) {
        ShellReduceResult(state.copy(screen = ShellScreen.Menu(selectedIndex = item.ordinal)))
    } else {
        ShellReduceResult(state.copy(screen = ShellScreen.Home))
    }

    private fun eraseLastDialChar(state: ShellNavState, screen: ShellScreen.Dialer): ShellReduceResult {
        if (screen.rawInput.length <= 1) {
            return ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }
        return ShellReduceResult(state.copy(screen = screen.copy(rawInput = screen.rawInput.dropLast(1))))
    }

    private fun initiateCallFromDialer(
        state: ShellNavState,
        screen: ShellScreen.Dialer
    ): ShellReduceResult {
        if (screen.rawInput.isEmpty()) return ShellReduceResult(state)
        if (KazakhstanPhoneUtils.isAdminCode(screen.rawInput)) {
            return ShellReduceResult(state.copy(screen = ShellScreen.AdminPinPrompt()))
        }
        if (KazakhstanPhoneUtils.isUssdCode(screen.rawInput)) {
            return ShellReduceResult(
                state = state.copy(
                    screen = ShellScreen.UssdResult(
                        code = screen.rawInput,
                        message = "Отправка запроса...",
                        isLoading = true,
                        isError = false
                    )
                ),
                effect = ShellEffect.SendUssd(screen.rawInput)
            )
        }
        return ShellReduceResult(
            state = state.copy(screen = ShellScreen.Home),
            effect = ShellEffect.PlaceCall(screen.rawInput)
        )
    }
}
