package kz.nokia.shell.shell

import kz.nokia.shell.data.SpeedDialStore
import kz.nokia.shell.phone.KazakhstanPhoneUtils

data class ShellReduceContext(
    val contactsCount: Int = 0,
    val callLogCount: Int = 0,
    val contactPhoneAt: (Int) -> String? = { null },
    val callLogNumberAt: (Int) -> String? = { null },
    val speedDialPhoneForDigit: (Char) -> String? = { null }
)

data class ShellReduceResult(
    val state: ShellNavState,
    val effect: ShellEffect? = null
)

/**
 * Чистый конечный автомат навигации оболочки Nokia (Этап 2).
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
            ShellAction.PressRightSoft -> handleRightSoft(state)
            ShellAction.LongPressRightSoft -> handleLongRightSoft(state)
            ShellAction.PressOk -> handleOk(state, context)
            ShellAction.PressUp -> handleUp(state, context)
            ShellAction.PressDown -> handleDown(state, context)
            ShellAction.PressLeft -> handleLeft(state)
            ShellAction.PressRight -> handleRight(state, context)
            ShellAction.PressGreenCall -> handleGreenCall(state, context)
            ShellAction.PressRed -> handleRed(state)
            ShellAction.PressSystemBack -> handleSystemBack(state)
            is ShellAction.TapMenuItem -> openMenuItem(state, action.index)
            is ShellAction.TapContact -> callContactAt(state, action.index, context)
            is ShellAction.OpenContactDetail -> openContactDetail(state, action.index, context)
            is ShellAction.TapCallLogEntry -> callLogEntryAt(state, action.index, context)
            is ShellAction.OpenDialerWithNumber -> openDialerWithNumber(state, action.rawNumber)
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
                    ShellReduceResult(state.copy(screen = ShellScreen.ServiceMenu))
                } else {
                    ShellReduceResult(state.copy(screen = screen.copy(rawInput = nextInput)))
                }
            }

            is ShellScreen.Menu -> {
                if (symbol in '1'..'7') {
                    openMenuItem(state, symbol - '1')
                } else {
                    ShellReduceResult(state)
                }
            }

            is ShellScreen.ContactDetail -> {
                if (SpeedDialStore.isValidDigit(symbol)) {
                    ShellReduceResult(
                        state = state,
                        effect = ShellEffect.ToggleOrAssignSpeedDial(symbol, screen.contactIndex)
                    )
                } else {
                    ShellReduceResult(state)
                }
            }

            is ShellScreen.ContactsList,
            is ShellScreen.CallLogList,
            is ShellScreen.UssdResult,
            is ShellScreen.SectionPlaceholder,
            ShellScreen.ServiceMenu -> ShellReduceResult(state)
        }
    }

    private fun handleDigitLongPress(
        state: ShellNavState,
        symbol: Char,
        context: ShellReduceContext
    ): ShellReduceResult {
        return when (val screen = state.screen) {
            ShellScreen.Home -> when {
                symbol == '0' -> {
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
                '0' -> {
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
            is ShellScreen.ContactsList -> callContactAt(state, screen.selectedIndex, context)
            is ShellScreen.ContactDetail -> callContactAt(state, screen.contactIndex, context)
            is ShellScreen.CallLogList -> callLogEntryAt(state, screen.selectedIndex, context)
            is ShellScreen.UssdResult,
            is ShellScreen.SectionPlaceholder,
            ShellScreen.ServiceMenu -> ShellReduceResult(state)
        }
    }

    private fun handleRightSoft(state: ShellNavState): ShellReduceResult {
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
                        selectedIndex = screen.contactIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )

            is ShellScreen.CallLogList -> backFromCallLog(state, screen.returnToMenu)

            is ShellScreen.SectionPlaceholder -> backFromPlaceholder(state, screen)

            is ShellScreen.Menu,
            is ShellScreen.UssdResult,
            ShellScreen.ServiceMenu -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }
    }

    private fun handleLongRightSoft(state: ShellNavState): ShellReduceResult {
        return when (state.screen) {
            is ShellScreen.Dialer -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
            else -> handleRightSoft(state)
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
                state = state,
                effect = ShellEffect.ToggleNextSpeedDial(screen.contactIndex)
            )
            is ShellScreen.CallLogList -> callLogEntryAt(state, screen.selectedIndex, context)
            is ShellScreen.UssdResult,
            is ShellScreen.SectionPlaceholder,
            ShellScreen.ServiceMenu -> ShellReduceResult(state)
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
            is ShellScreen.ContactsList -> {
                if (context.contactsCount <= 0) {
                    ShellReduceResult(state)
                } else {
                    val safe = screen.selectedIndex.coerceIn(0, context.contactsCount - 1)
                    val next = (safe - 1 + context.contactsCount) % context.contactsCount
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                }
            }
            is ShellScreen.CallLogList -> {
                if (context.callLogCount <= 0) {
                    ShellReduceResult(state)
                } else {
                    val safe = screen.selectedIndex.coerceIn(0, context.callLogCount - 1)
                    val next = (safe - 1 + context.callLogCount) % context.callLogCount
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                }
            }
            is ShellScreen.UssdResult -> {
                val nextScroll = (screen.scrollOffset - 1).coerceAtLeast(0)
                ShellReduceResult(state.copy(screen = screen.copy(scrollOffset = nextScroll)))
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
            is ShellScreen.ContactsList -> {
                if (context.contactsCount <= 0) {
                    ShellReduceResult(state)
                } else {
                    val safe = screen.selectedIndex.coerceIn(0, context.contactsCount - 1)
                    val next = (safe + 1) % context.contactsCount
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                }
            }
            is ShellScreen.CallLogList -> {
                if (context.callLogCount <= 0) {
                    ShellReduceResult(state)
                } else {
                    val safe = screen.selectedIndex.coerceIn(0, context.callLogCount - 1)
                    val next = (safe + 1) % context.callLogCount
                    ShellReduceResult(state.copy(screen = screen.copy(selectedIndex = next)))
                }
            }
            is ShellScreen.UssdResult -> {
                ShellReduceResult(state.copy(screen = screen.copy(scrollOffset = screen.scrollOffset + 1)))
            }
            else -> ShellReduceResult(state)
        }
    }

    private fun handleLeft(state: ShellNavState): ShellReduceResult {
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
                        selectedIndex = screen.contactIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )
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
            is ShellScreen.ContactDetail -> callContactAt(state, screen.contactIndex, context)
            is ShellScreen.CallLogList -> callLogEntryAt(state, screen.selectedIndex, context)
            is ShellScreen.Menu,
            is ShellScreen.UssdResult,
            is ShellScreen.SectionPlaceholder,
            ShellScreen.ServiceMenu -> ShellReduceResult(state)
        }
    }

    private fun handleRed(state: ShellNavState): ShellReduceResult {
        return when (state.screen) {
            ShellScreen.Home -> ShellReduceResult(state)
            else -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }
    }

    private fun handleSystemBack(state: ShellNavState): ShellReduceResult {
        return when (val screen = state.screen) {
            ShellScreen.Home -> ShellReduceResult(state)
            is ShellScreen.ContactsList -> backFromContacts(state, screen.returnToMenu)
            is ShellScreen.ContactDetail -> ShellReduceResult(
                state.copy(
                    screen = ShellScreen.ContactsList(
                        selectedIndex = screen.contactIndex,
                        returnToMenu = screen.returnToMenu
                    )
                )
            )
            is ShellScreen.CallLogList -> backFromCallLog(state, screen.returnToMenu)
            is ShellScreen.SectionPlaceholder -> backFromPlaceholder(state, screen)
            is ShellScreen.Menu,
            is ShellScreen.Dialer,
            is ShellScreen.UssdResult,
            ShellScreen.ServiceMenu -> ShellReduceResult(state.copy(screen = ShellScreen.Home))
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
            else -> ShellReduceResult(
                state.copy(
                    screen = ShellScreen.SectionPlaceholder(
                        item = item,
                        returnToMenu = true
                    )
                )
            )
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
        return ShellReduceResult(
            state.copy(
                screen = ShellScreen.ContactDetail(
                    contactIndex = safeIndex,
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
        return ShellReduceResult(
            state = state,
            effect = ShellEffect.PlaceCall(phone)
        )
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
        return ShellReduceResult(
            state = state,
            effect = ShellEffect.PlaceCall(number)
        )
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
            ShellReduceResult(state.copy(screen = ShellScreen.ServiceMenu))
        } else {
            ShellReduceResult(state.copy(screen = ShellScreen.Dialer(rawInput = sanitized)))
        }
    }

    private fun backFromContacts(state: ShellNavState, returnToMenu: Boolean): ShellReduceResult =
        if (returnToMenu) {
            ShellReduceResult(state.copy(screen = ShellScreen.Menu(selectedIndex = NokiaMenuItem.CONTACTS.ordinal)))
        } else {
            ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }

    private fun backFromCallLog(state: ShellNavState, returnToMenu: Boolean): ShellReduceResult =
        if (returnToMenu) {
            ShellReduceResult(state.copy(screen = ShellScreen.Menu(selectedIndex = NokiaMenuItem.CALLS.ordinal)))
        } else {
            ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }

    private fun backFromPlaceholder(
        state: ShellNavState,
        screen: ShellScreen.SectionPlaceholder
    ): ShellReduceResult {
        return if (screen.returnToMenu) {
            ShellReduceResult(state.copy(screen = ShellScreen.Menu(selectedIndex = screen.item.ordinal)))
        } else {
            ShellReduceResult(state.copy(screen = ShellScreen.Home))
        }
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
            return ShellReduceResult(state.copy(screen = ShellScreen.ServiceMenu))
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
