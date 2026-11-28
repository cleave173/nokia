package kz.nokia.shell.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellStateMachineTest {

    private fun dispatchAll(vararg actions: ShellAction, initial: ShellNavState = ShellNavState()): ShellNavState {
        var state = initial
        for (action in actions) {
            state = ShellStateMachine.reduce(state, action)
        }
        return state
    }

    @Test
    fun `home shortcuts open Menu, Contacts, and Calls`() {
        val menuViaLeftSoft = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressLeftSoft)
        assertEquals(ShellScreen.Menu(0), menuViaLeftSoft.screen)

        val menuViaOk = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressOk)
        assertEquals(ShellScreen.Menu(0), menuViaOk.screen)

        val contactsViaRightSoft = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressRightSoft)
        assertEquals(
            ShellScreen.SectionPlaceholder(NokiaMenuItem.CONTACTS, returnToMenu = false),
            contactsViaRightSoft.screen
        )

        val callsViaGreen = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressGreenCall)
        assertEquals(
            ShellScreen.SectionPlaceholder(NokiaMenuItem.CALLS, returnToMenu = false),
            callsViaGreen.screen
        )
    }

    @Test
    fun `menu navigates circularly through all 7 Nokia items in exact order`() {
        val expectedTitles = listOf(
            "Контакты",
            "Вызовы",
            "Сообщения",
            "Фонарик",
            "Будильник",
            "Камера",
            "Фотографии"
        )
        assertEquals(expectedTitles, NokiaMenuItem.entries.map { it.title })

        var state = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressOk)
        assertEquals(ShellScreen.Menu(0), state.screen)

        // Wrap backwards from 0 -> 6
        state = ShellStateMachine.reduce(state, ShellAction.PressUp)
        assertEquals(ShellScreen.Menu(6), state.screen)

        // Wrap forwards from 6 -> 0
        state = ShellStateMachine.reduce(state, ShellAction.PressDown)
        assertEquals(ShellScreen.Menu(0), state.screen)

        // Step down to item 4 (Фонарик, index 3), open it, and return back to Menu on item 4
        state = dispatchAll(
            ShellAction.PressDown,
            ShellAction.PressDown,
            ShellAction.PressDown,
            ShellAction.PressOk,
            initial = state
        )
        assertEquals(
            ShellScreen.SectionPlaceholder(NokiaMenuItem.FLASHLIGHT, returnToMenu = true),
            state.screen
        )

        state = ShellStateMachine.reduce(state, ShellAction.PressRed)
        assertEquals(ShellScreen.Menu(3), state.screen)

        // Red again returns to Home
        state = ShellStateMachine.reduce(state, ShellAction.PressRed)
        assertEquals(ShellScreen.Home, state.screen)
    }

    @Test
    fun `menu digit shortcuts and direct tap open corresponding sections`() {
        val menuState = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressOk)

        val viaDigit = ShellStateMachine.reduce(menuState, ShellAction.PressDigit('5'))
        assertEquals(
            ShellScreen.SectionPlaceholder(NokiaMenuItem.ALARM, returnToMenu = true),
            viaDigit.screen
        )

        val viaTap = ShellStateMachine.reduce(menuState, ShellAction.TapMenuItem(6))
        assertEquals(
            ShellScreen.SectionPlaceholder(NokiaMenuItem.PHOTOS, returnToMenu = true),
            viaTap.screen
        )
    }

    @Test
    fun `dialing from home, erasing via left or right soft, and long-press clear`() {
        var state = dispatchAll(
            ShellAction.PressDigit('8'),
            ShellAction.PressDigit('7'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('1')
        )
        assertEquals(ShellScreen.Dialer("8701"), state.screen)
        assertEquals("8 701", (state.screen as ShellScreen.Dialer).formattedInput)

        // Left arrow deletes one character
        state = ShellStateMachine.reduce(state, ShellAction.PressLeft)
        assertEquals(ShellScreen.Dialer("870"), state.screen)

        // Right soft deletes one character
        state = ShellStateMachine.reduce(state, ShellAction.PressRightSoft)
        assertEquals(ShellScreen.Dialer("87"), state.screen)

        // Long press right soft clears entire input
        state = ShellStateMachine.reduce(state, ShellAction.LongPressRightSoft)
        assertEquals(ShellScreen.Dialer(""), state.screen)

        // Right soft when empty returns to Home
        state = ShellStateMachine.reduce(state, ShellAction.PressRightSoft)
        assertEquals(ShellScreen.Home, state.screen)

        // Deleting last single digit returns directly to Home
        val singleDigit = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressDigit('1'))
        val afterErase = ShellStateMachine.reduce(singleDigit, ShellAction.PressLeft)
        assertEquals(ShellScreen.Home, afterErase.screen)
    }

    @Test
    fun `long press 0 inserts plus on home and empty dialer`() {
        val fromHome = dispatchAll(
            ShellAction.LongPressDigit('0'),
            ShellAction.PressDigit('7'),
            ShellAction.PressDigit('7'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('1')
        )
        val dialer = fromHome.screen as ShellScreen.Dialer
        assertEquals("+7701", dialer.rawInput)
        assertEquals("+7 701", dialer.formattedInput)

        val clearedThenPlus = dispatchAll(
            ShellAction.PressDigit('8'),
            ShellAction.LongPressRightSoft,
            ShellAction.LongPressDigit('0')
        )
        assertEquals(ShellScreen.Dialer("+"), clearedThenPlus.screen)
    }

    @Test
    fun `long press hash toggles silent mode on home`() {
        val first = ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('#'))
        assertTrue(first.isSilentMode)
        assertEquals(ShellScreen.Home, first.screen)

        val second = ShellStateMachine.reduce(first, ShellAction.LongPressDigit('#'))
        assertFalse(second.isSilentMode)
        assertEquals(ShellScreen.Home, second.screen)
    }

    @Test
    fun `typing admin secret code opens ServiceMenu and Red returns Home`() {
        val state = dispatchAll(
            ShellAction.PressDigit('*'),
            ShellAction.PressDigit('#'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('#')
        )
        assertEquals(ShellScreen.ServiceMenu, state.screen)

        val backHome = ShellStateMachine.reduce(state, ShellAction.PressRed)
        assertEquals(ShellScreen.Home, backHome.screen)
    }

    @Test
    fun `red button always navigates back or returns to home`() {
        val fromDialer = dispatchAll(
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('2'),
            ShellAction.PressRed
        )
        assertEquals(ShellScreen.Home, fromDialer.screen)

        val fromHomeContacts = dispatchAll(
            ShellAction.PressRightSoft,
            ShellAction.PressRed
        )
        assertEquals(ShellScreen.Home, fromHomeContacts.screen)

        val fromDialing = dispatchAll(
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('2'),
            ShellAction.PressGreenCall,
            ShellAction.PressRed
        )
        assertEquals(ShellScreen.Home, fromDialing.screen)
    }
}
