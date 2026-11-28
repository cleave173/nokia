package kz.nokia.shell.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellStateMachineTest {

    private val defaultContacts = listOf("+77012345678", "+77021112233")
    private val defaultCalls = listOf("87012345678", "112")
    private val defaultSpeedDial = mapOf('2' to "+77012345678")

    private val testContext = ShellReduceContext(
        contactsCount = defaultContacts.size,
        callLogCount = defaultCalls.size,
        contactPhoneAt = { defaultContacts.getOrNull(it) },
        callLogNumberAt = { defaultCalls.getOrNull(it) },
        speedDialPhoneForDigit = { defaultSpeedDial[it] }
    )

    private fun dispatchAll(
        vararg actions: ShellAction,
        initial: ShellNavState = ShellNavState(),
        ctx: ShellReduceContext = testContext
    ): ShellReduceResult {
        var result = ShellReduceResult(initial)
        for (action in actions) {
            result = ShellStateMachine.reduce(result.state, action, ctx)
        }
        return result
    }

    @Test
    fun `home shortcuts open Menu, Contacts, and Calls`() {
        val menuViaLeftSoft = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressLeftSoft, testContext)
        assertEquals(ShellScreen.Menu(0), menuViaLeftSoft.state.screen)

        val menuViaOk = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressOk, testContext)
        assertEquals(ShellScreen.Menu(0), menuViaOk.state.screen)

        val contactsViaRightSoft = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressRightSoft, testContext)
        assertEquals(
            ShellScreen.ContactsList(selectedIndex = 0, returnToMenu = false),
            contactsViaRightSoft.state.screen
        )
        assertEquals(ShellEffect.RefreshData, contactsViaRightSoft.effect)

        val callsViaGreen = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressGreenCall, testContext)
        assertEquals(
            ShellScreen.CallLogList(selectedIndex = 0, returnToMenu = false),
            callsViaGreen.state.screen
        )
        assertEquals(ShellEffect.RefreshData, callsViaGreen.effect)
    }

    @Test
    fun `menu navigates circularly, opens real Contacts and Calls, and distinguishes Red vs RightSoft`() {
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

        var state = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressOk, testContext).state
        assertEquals(ShellScreen.Menu(0), state.screen)

        // Wrap backwards from 0 -> 6
        state = ShellStateMachine.reduce(state, ShellAction.PressUp, testContext).state
        assertEquals(ShellScreen.Menu(6), state.screen)

        // Wrap forwards from 6 -> 0
        state = ShellStateMachine.reduce(state, ShellAction.PressDown, testContext).state
        assertEquals(ShellScreen.Menu(0), state.screen)

        // Item 1 (Контакты) opens ContactsList with returnToMenu = true
        state = ShellStateMachine.reduce(state, ShellAction.PressOk, testContext).state
        assertEquals(ShellScreen.ContactsList(0, returnToMenu = true), state.screen)

        // RightSoft returns 1 step back to Menu
        state = ShellStateMachine.reduce(state, ShellAction.PressRightSoft, testContext).state
        assertEquals(ShellScreen.Menu(0), state.screen)

        // Open item 4 (Фонарик, index 3), verify PressSystemBack -> Menu while PressRed -> Home
        state = dispatchAll(
            ShellAction.PressDown,
            ShellAction.PressDown,
            ShellAction.PressDown,
            ShellAction.PressOk,
            initial = state
        ).state
        assertEquals(ShellScreen.SectionPlaceholder(NokiaMenuItem.FLASHLIGHT, returnToMenu = true), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressSystemBack, testContext).state
        assertEquals(ShellScreen.Menu(3), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressOk, testContext).state
        state = ShellStateMachine.reduce(state, ShellAction.PressRed, testContext).state
        assertEquals(ShellScreen.Home, state.screen)
    }

    @Test
    fun `contacts navigation, contact detail speed dial, and calling from contacts or call log`() {
        // Open Contacts from Home -> Down -> Right opens ContactDetail for index 1
        val detail = dispatchAll(
            ShellAction.PressRightSoft,
            ShellAction.PressDown,
            ShellAction.PressRight,
            ctx = testContext
        )
        assertEquals(ShellScreen.ContactDetail(contactIndex = 1, returnToMenu = false), detail.state.screen)

        // Pressing digit 3 assigns speed dial 3
        val assignEffect = ShellStateMachine.reduce(detail.state, ShellAction.PressDigit('3'), testContext)
        assertEquals(ShellEffect.ToggleOrAssignSpeedDial('3', 1), assignEffect.effect)

        // Pressing GreenCall calls contact 1
        val callFromDetail = ShellStateMachine.reduce(detail.state, ShellAction.PressGreenCall, testContext)
        assertEquals(ShellEffect.PlaceCall("+77021112233"), callFromDetail.effect)

        // Red returns straight to Home
        val homeFromDetail = ShellStateMachine.reduce(detail.state, ShellAction.PressRed, testContext)
        assertEquals(ShellScreen.Home, homeFromDetail.state.screen)

        // Calls from Home -> Down -> Ok dials second call log entry (112)
        val callFromLog = dispatchAll(
            ShellAction.PressGreenCall,
            ShellAction.PressDown,
            ShellAction.PressOk,
            ctx = testContext
        )
        assertEquals(ShellEffect.PlaceCall("112"), callFromLog.effect)
    }

    @Test
    fun `speed dial long press 2 to 9 on home places call`() {
        val assigned = ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('2'), testContext)
        assertEquals(ShellEffect.PlaceCall("+77012345678"), assigned.effect)
        assertEquals(ShellScreen.Home, assigned.state.screen)

        val unassigned = ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('9'), testContext)
        assertNull(unassigned.effect)
        assertEquals(ShellScreen.Home, unassigned.state.screen)
    }

    @Test
    fun `dialing, erasing, long-press right soft to home, emergency call, and USSD`() {
        var state = dispatchAll(
            ShellAction.PressDigit('8'),
            ShellAction.PressDigit('7'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('1')
        ).state
        assertEquals(ShellScreen.Dialer("8701"), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressLeft, testContext).state
        assertEquals(ShellScreen.Dialer("870"), state.screen)

        // Long press right soft clears input and returns to Home
        state = ShellStateMachine.reduce(state, ShellAction.LongPressRightSoft, testContext).state
        assertEquals(ShellScreen.Home, state.screen)

        // Dialing 112 + Call triggers PlaceCall("112") and returns Home
        val emergencyCall = dispatchAll(
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('2'),
            ShellAction.PressGreenCall
        )
        assertEquals(ShellScreen.Home, emergencyCall.state.screen)
        assertEquals(ShellEffect.PlaceCall("112"), emergencyCall.effect)

        // Dialing *100# + Call opens UssdResult loading and emits SendUssd
        val ussdCall = dispatchAll(
            ShellAction.PressDigit('*'),
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('#'),
            ShellAction.PressLeftSoft
        )
        assertEquals(
            ShellScreen.UssdResult(
                code = "*100#",
                message = "Отправка запроса...",
                isLoading = true,
                isError = false
            ),
            ussdCall.state.screen
        )
        assertEquals(ShellEffect.SendUssd("*100#"), ussdCall.effect)

        // Red closes UssdResult back to Home
        val closedUssd = ShellStateMachine.reduce(ussdCall.state, ShellAction.PressRed, testContext)
        assertEquals(ShellScreen.Home, closedUssd.state.screen)
    }

    @Test
    fun `long press 0 inserts plus and long press hash toggles silent mode with system sync`() {
        val fromHome = dispatchAll(
            ShellAction.LongPressDigit('0'),
            ShellAction.PressDigit('7'),
            ShellAction.PressDigit('7'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('1')
        ).state
        assertEquals("+7701", (fromHome.screen as ShellScreen.Dialer).rawInput)

        val silentOn = ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('#'), testContext)
        assertTrue(silentOn.state.isSilentMode)
        assertEquals(ShellEffect.SetSystemSilent(true), silentOn.effect)

        val silentOff = ShellStateMachine.reduce(silentOn.state, ShellAction.LongPressDigit('#'), testContext)
        assertFalse(silentOff.state.isSilentMode)
        assertEquals(ShellEffect.SetSystemSilent(false), silentOff.effect)
    }

    @Test
    fun `typing admin secret code opens ServiceMenu and Red returns Home`() {
        val res = dispatchAll(
            ShellAction.PressDigit('*'),
            ShellAction.PressDigit('#'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('#')
        )
        assertEquals(ShellScreen.ServiceMenu, res.state.screen)

        val backHome = ShellStateMachine.reduce(res.state, ShellAction.PressRed, testContext)
        assertEquals(ShellScreen.Home, backHome.state.screen)
    }
}
