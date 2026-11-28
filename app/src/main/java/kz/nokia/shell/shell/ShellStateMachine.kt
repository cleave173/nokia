package kz.nokia.shell.shell

import kz.nokia.shell.phone.KazakhstanPhoneUtils

/**
 * Чистый конечный автомат навигации оболочки Nokia.
 */
object ShellStateMachine {

    const val MAX_DIAL_LENGTH = 20

    private val VALID_DIAL_CHARS = setOf(
        '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '#', '+'
    )

    fun reduce(state: ShellNavState, action: ShellAction): ShellNavState {
        return when (action) {
            is ShellAction.PressDigit -> handleDigitPress(state, action.symbol)
            is ShellAction.LongPressDigit -> handleDigitLongPress(state, action.symbol)
            ShellAction.PressLeftSoft -> handleLeftSoft(state)
            ShellAction.PressRightSoft -> handleRightSoft(state)
            ShellAction.LongPressRightSoft -> handleLongRightSoft(state)
            ShellAction.PressOk -> handleOk(state)
            ShellAction.PressUp -> handleUp(state)
            ShellAction.PressDown -> handleDown(state)
            ShellAction.PressLeft -> handleLeft(state)
            ShellAction.PressRight -> handleRight(state)
            ShellAction.PressGreenCall -> handleGreenCall(state)
            ShellAction.PressRed -> handleRed(state)
            ShellAction.PressSystemBack -> handleSystemBack(state)
            is ShellAction.TapMenuItem -> handleTapMenuItem(state, action.index)
        }
    }

    private fun handleDigitPress(state: ShellNavState, symbol: Char): ShellNavState {
        if (symbol !in VALID_DIAL_CHARS) return state
        return when (val screen = state.screen) {
            ShellScreen.Home -> {
                state.copy(screen = ShellScreen.Dialer(rawInput = symbol.toString()))
            }

            is ShellScreen.Dialer -> {
                if (screen.rawInput.length >= MAX_DIAL_LENGTH) return state
                val nextInput = screen.rawInput + symbol
                if (KazakhstanPhoneUtils.isAdminCode(nextInput)) {
                    state.copy(screen = ShellScreen.ServiceMenu)
                } else {
                    state.copy(screen = screen.copy(rawInput = nextInput))
                }
            }

            is ShellScreen.Menu -> {
                if (symbol in '1'..'7') {
                    val idx = symbol - '1'
                    val item = NokiaMenuItem.entries[idx]
                    state.copy(
                        screen = ShellScreen.SectionPlaceholder(
                            item = item,
                            returnToMenu = true
                        )
                    )
                } else {
                    state
                }
            }

            is ShellScreen.SectionPlaceholder,
            is ShellScreen.DialingPlaceholder,
            ShellScreen.ServiceMenu -> state
        }
    }

    private fun handleDigitLongPress(state: ShellNavState, symbol: Char): ShellNavState {
        return when (val screen = state.screen) {
            ShellScreen.Home -> when (symbol) {
                '0' -> state.copy(screen = ShellScreen.Dialer(rawInput = "+"))
                '#' -> state.copy(isSilentMode = !state.isSilentMode)
                else -> state
            }

            is ShellScreen.Dialer -> when (symbol) {
                '0' -> {
                    if (screen.rawInput.isEmpty()) {
                        state.copy(screen = screen.copy(rawInput = "+"))
                    } else {
                        state
                    }
                }
                else -> state
            }

            else -> state
        }
    }

    private fun handleLeftSoft(state: ShellNavState): ShellNavState {
        return when (val screen = state.screen) {
            ShellScreen.Home -> state.copy(screen = ShellScreen.Menu(selectedIndex = 0))
            is ShellScreen.Menu -> openSelectedMenuItem(state, screen.selectedIndex)
            is ShellScreen.Dialer -> initiateCallFromDialer(state, screen)
            is ShellScreen.SectionPlaceholder,
            is ShellScreen.DialingPlaceholder,
            ShellScreen.ServiceMenu -> state
        }
    }

    private fun handleRightSoft(state: ShellNavState): ShellNavState {
        return when (val screen = state.screen) {
            ShellScreen.Home -> state.copy(
                screen = ShellScreen.SectionPlaceholder(
                    item = NokiaMenuItem.CONTACTS,
                    returnToMenu = false
                )
            )

            is ShellScreen.Dialer -> eraseLastDialChar(state, screen)

            is ShellScreen.Menu,
            is ShellScreen.DialingPlaceholder,
            ShellScreen.ServiceMenu -> state.copy(screen = ShellScreen.Home)

            is ShellScreen.SectionPlaceholder -> backFromPlaceholder(state, screen)
        }
    }

    private fun handleLongRightSoft(state: ShellNavState): ShellNavState {
        return when (state.screen) {
            is ShellScreen.Dialer -> state.copy(screen = ShellScreen.Home)
            else -> handleRightSoft(state)
        }
    }

    private fun handleOk(state: ShellNavState): ShellNavState {
        return when (val screen = state.screen) {
            ShellScreen.Home -> state.copy(screen = ShellScreen.Menu(selectedIndex = 0))
            is ShellScreen.Menu -> openSelectedMenuItem(state, screen.selectedIndex)
            is ShellScreen.Dialer -> initiateCallFromDialer(state, screen)
            is ShellScreen.SectionPlaceholder,
            is ShellScreen.DialingPlaceholder,
            ShellScreen.ServiceMenu -> state
        }
    }

    private fun handleUp(state: ShellNavState): ShellNavState {
        val count = NokiaMenuItem.entries.size
        return when (val screen = state.screen) {
            is ShellScreen.Menu -> {
                val nextIndex = (screen.selectedIndex - 1 + count) % count
                state.copy(screen = screen.copy(selectedIndex = nextIndex))
            }
            ShellScreen.Home -> state.copy(
                screen = ShellScreen.SectionPlaceholder(
                    item = NokiaMenuItem.CONTACTS,
                    returnToMenu = false
                )
            )
            else -> state
        }
    }

    private fun handleDown(state: ShellNavState): ShellNavState {
        val count = NokiaMenuItem.entries.size
        return when (val screen = state.screen) {
            is ShellScreen.Menu -> {
                val nextIndex = (screen.selectedIndex + 1) % count
                state.copy(screen = screen.copy(selectedIndex = nextIndex))
            }
            ShellScreen.Home -> state.copy(
                screen = ShellScreen.SectionPlaceholder(
                    item = NokiaMenuItem.CONTACTS,
                    returnToMenu = false
                )
            )
            else -> state
        }
    }

    private fun handleLeft(state: ShellNavState): ShellNavState {
        val count = NokiaMenuItem.entries.size
        return when (val screen = state.screen) {
            is ShellScreen.Dialer -> eraseLastDialChar(state, screen)
            is ShellScreen.Menu -> {
                val nextIndex = (screen.selectedIndex - 1 + count) % count
                state.copy(screen = screen.copy(selectedIndex = nextIndex))
            }
            else -> state
        }
    }

    private fun handleRight(state: ShellNavState): ShellNavState {
        val count = NokiaMenuItem.entries.size
        return when (val screen = state.screen) {
            is ShellScreen.Menu -> {
                val nextIndex = (screen.selectedIndex + 1) % count
                state.copy(screen = screen.copy(selectedIndex = nextIndex))
            }
            else -> state
        }
    }

    private fun handleGreenCall(state: ShellNavState): ShellNavState {
        return when (val screen = state.screen) {
            ShellScreen.Home -> state.copy(
                screen = ShellScreen.SectionPlaceholder(
                    item = NokiaMenuItem.CALLS,
                    returnToMenu = false
                )
            )
            is ShellScreen.Dialer -> initiateCallFromDialer(state, screen)
            is ShellScreen.Menu,
            is ShellScreen.SectionPlaceholder,
            is ShellScreen.DialingPlaceholder,
            ShellScreen.ServiceMenu -> state
        }
    }

    private fun handleRed(state: ShellNavState): ShellNavState {
        return when (state.screen) {
            ShellScreen.Home -> state
            else -> state.copy(screen = ShellScreen.Home)
        }
    }

    private fun handleSystemBack(state: ShellNavState): ShellNavState {
        return when (val screen = state.screen) {
            ShellScreen.Home -> state
            is ShellScreen.SectionPlaceholder -> backFromPlaceholder(state, screen)
            is ShellScreen.Menu,
            is ShellScreen.Dialer,
            is ShellScreen.DialingPlaceholder,
            ShellScreen.ServiceMenu -> state.copy(screen = ShellScreen.Home)
        }
    }

    private fun handleTapMenuItem(state: ShellNavState, index: Int): ShellNavState {
        if (state.screen !is ShellScreen.Menu) return state
        return openSelectedMenuItem(state, index)
    }

    private fun openSelectedMenuItem(state: ShellNavState, index: Int): ShellNavState {
        val safeIndex = index.coerceIn(0, NokiaMenuItem.entries.lastIndex)
        val item = NokiaMenuItem.entries[safeIndex]
        return state.copy(
            screen = ShellScreen.SectionPlaceholder(
                item = item,
                returnToMenu = true
            )
        )
    }

    private fun backFromPlaceholder(
        state: ShellNavState,
        screen: ShellScreen.SectionPlaceholder
    ): ShellNavState {
        return if (screen.returnToMenu) {
            state.copy(screen = ShellScreen.Menu(selectedIndex = screen.item.ordinal))
        } else {
            state.copy(screen = ShellScreen.Home)
        }
    }

    private fun eraseLastDialChar(state: ShellNavState, screen: ShellScreen.Dialer): ShellNavState {
        if (screen.rawInput.length <= 1) {
            return state.copy(screen = ShellScreen.Home)
        }
        return state.copy(screen = screen.copy(rawInput = screen.rawInput.dropLast(1)))
    }

    private fun initiateCallFromDialer(
        state: ShellNavState,
        screen: ShellScreen.Dialer
    ): ShellNavState {
        if (screen.rawInput.isEmpty()) return state
        if (KazakhstanPhoneUtils.isAdminCode(screen.rawInput)) {
            return state.copy(screen = ShellScreen.ServiceMenu)
        }
        return state.copy(
            screen = ShellScreen.DialingPlaceholder(
                rawNumber = screen.rawInput,
                formattedNumber = screen.formattedInput,
                isEmergency = screen.isEmergency,
                isUssd = screen.isUssd
            )
        )
    }
}
