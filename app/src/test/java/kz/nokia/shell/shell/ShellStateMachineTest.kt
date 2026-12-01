package kz.nokia.shell.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellStateMachineTest {

    private val defaultContacts = listOf("+77012345678", "+77021112233")
    private val defaultCalls = listOf("87012345678", "112")
    private val defaultSmsPhones = listOf("+77012345678", null)
    private val defaultSpeedDial = mapOf('2' to "+77012345678")

    private val testContext = ShellReduceContext(
        contactsCount = defaultContacts.size,
        callLogCount = defaultCalls.size,
        smsCount = defaultSmsPhones.size,
        photosCount = 3,
        contactPhoneAt = { defaultContacts.getOrNull(it) },
        callLogNumberAt = { defaultCalls.getOrNull(it) },
        smsSenderPhoneAt = { defaultSmsPhones.getOrNull(it) },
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
    fun `menu navigates circularly through all 8 live Nokia sections and distinguishes Red vs Back`() {
        val expectedTitles = listOf(
            "Контакты",
            "Вызовы",
            "Сообщения",
            "Фонарик",
            "Будильник",
            "Камера",
            "Фотографии",
            "Звук"
        )
        assertEquals(expectedTitles, NokiaMenuItem.entries.map { it.title })

        var state = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressOk, testContext).state
        assertEquals(ShellScreen.Menu(0), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressUp, testContext).state
        assertEquals(ShellScreen.Menu(7), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressDown, testContext).state
        assertEquals(ShellScreen.Menu(0), state.screen)

        // Open item 8 (Звук, index 7), cycle all 5 SoundSettingItem entries, adjust levels and vibrations
        val soundOpen = ShellStateMachine.reduce(state, ShellAction.PressDigit('8'), testContext)
        assertEquals(
            ShellScreen.VolumeSetup(selectedIndex = SoundSettingItem.RING_VOLUME.ordinal, returnToMenu = true),
            soundOpen.state.screen
        )
        val wrappedUpToVibSms = ShellStateMachine.reduce(soundOpen.state, ShellAction.PressUp, testContext)
        assertEquals(
            ShellScreen.VolumeSetup(selectedIndex = SoundSettingItem.VIBRATE_NOTIFICATION.ordinal, returnToMenu = true),
            wrappedUpToVibSms.state.screen
        )
        assertEquals(
            ShellEffect.ToggleVibrateOnNotification,
            ShellStateMachine.reduce(wrappedUpToVibSms.state, ShellAction.PressOk, testContext).effect
        )
        // Re-tap already selected vibration row toggles immediately
        assertEquals(
            ShellEffect.ToggleVibrateOnNotification,
            ShellStateMachine.reduce(
                wrappedUpToVibSms.state,
                ShellAction.SelectSoundSetting(SoundSettingItem.VIBRATE_NOTIFICATION.ordinal),
                testContext
            ).effect
        )

        val switchToCall = ShellStateMachine.reduce(soundOpen.state, ShellAction.PressDown, testContext)
        assertEquals(
            ShellScreen.VolumeSetup(selectedIndex = SoundSettingItem.CALL_VOLUME.ordinal, returnToMenu = true),
            switchToCall.state.screen
        )
        assertEquals(
            ShellEffect.AdjustSystemVolume(kz.nokia.shell.system.VolumeChannel.CALL, -1),
            ShellStateMachine.reduce(switchToCall.state, ShellAction.PressLeft, testContext).effect
        )
        assertEquals(
            ShellEffect.AdjustSystemVolume(kz.nokia.shell.system.VolumeChannel.CALL, +1),
            ShellStateMachine.reduce(switchToCall.state, ShellAction.PressRight, testContext).effect
        )

        val switchToNotification = ShellStateMachine.reduce(switchToCall.state, ShellAction.PressDown, testContext)
        assertEquals(
            ShellEffect.AdjustSystemVolume(kz.nokia.shell.system.VolumeChannel.NOTIFICATION, +1),
            ShellStateMachine.reduce(switchToNotification.state, ShellAction.PressOk, testContext).effect
        )

        val switchToVibCall = ShellStateMachine.reduce(switchToNotification.state, ShellAction.PressDown, testContext)
        assertEquals(
            ShellEffect.ToggleVibrateOnCall,
            ShellStateMachine.reduce(switchToVibCall.state, ShellAction.PressLeft, testContext).effect
        )

        val touchRingMinus = ShellStateMachine.reduce(
            switchToVibCall.state,
            ShellAction.AdjustVolume(kz.nokia.shell.system.VolumeChannel.RING, -1),
            testContext
        )
        assertEquals(
            ShellScreen.VolumeSetup(selectedIndex = SoundSettingItem.RING_VOLUME.ordinal, returnToMenu = true),
            touchRingMinus.state.screen
        )
        assertEquals(
            ShellEffect.AdjustSystemVolume(kz.nokia.shell.system.VolumeChannel.RING, -1),
            touchRingMinus.effect
        )
        assertEquals(
            ShellScreen.Menu(NokiaMenuItem.VOLUME.ordinal),
            ShellStateMachine.reduce(touchRingMinus.state, ShellAction.PressRightSoft, testContext).state.screen
        )
        assertEquals(
            ShellScreen.Menu(NokiaMenuItem.VOLUME.ordinal),
            ShellStateMachine.reduce(touchRingMinus.state, ShellAction.PressSystemBack, testContext).state.screen
        )
        assertEquals(
            ShellScreen.Home,
            ShellStateMachine.reduce(touchRingMinus.state, ShellAction.PressRed, testContext).state.screen
        )

        // Open item 4 (Фонарик, index 3), verify PressRightSoft/PressSystemBack -> Menu while PressRed -> Home
        state = dispatchAll(
            ShellAction.PressDown,
            ShellAction.PressDown,
            ShellAction.PressDown,
            ShellAction.PressOk,
            initial = state
        ).state
        assertEquals(ShellScreen.FlashlightControl(returnToMenu = true), state.screen)

        val toggleTorch = ShellStateMachine.reduce(state, ShellAction.PressOk, testContext)
        assertEquals(ShellEffect.ToggleFlashlight, toggleTorch.effect)

        state = ShellStateMachine.reduce(state, ShellAction.PressSystemBack, testContext).state
        assertEquals(ShellScreen.Menu(3), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressOk, testContext).state
        state = ShellStateMachine.reduce(state, ShellAction.PressRed, testContext).state
        assertEquals(ShellScreen.Home, state.screen)
    }

    @Test
    fun `sms list opens detail, scrolls body, calls numeric sender, ignores alphanumeric sender`() {
        var res = dispatchAll(ShellAction.PressOk, ShellAction.PressDigit('3'))
        assertEquals(ShellScreen.MessagesList(0, returnToMenu = true), res.state.screen)
        assertEquals(ShellEffect.RefreshData, res.effect)

        // Open first message (numeric sender, id=1)
        res = ShellStateMachine.reduce(res.state, ShellAction.PressOk, testContext)
        assertEquals(
            ShellScreen.MessageDetail(messageId = 1L, returnIndex = 0, returnToMenu = true),
            res.state.screen
        )

        res = ShellStateMachine.reduce(res.state, ShellAction.PressDown, testContext)
        assertEquals(
            ShellScreen.MessageDetail(
                messageId = 1L,
                returnIndex = 0,
                scrollRequestSeq = 1,
                scrollDirection = +1,
                returnToMenu = true
            ),
            res.state.screen
        )

        val callFromSms = ShellStateMachine.reduce(res.state, ShellAction.PressLeftSoft, testContext)
        assertEquals(ShellEffect.PlaceCall("+77012345678"), callFromSms.effect)

        // Back to list -> Down -> Open second message (id=2, Kaspi.kz alphanumeric -> no call effect)
        res = ShellStateMachine.reduce(res.state, ShellAction.PressRightSoft, testContext)
        res = ShellStateMachine.reduce(res.state, ShellAction.PressDown, testContext)
        res = ShellStateMachine.reduce(res.state, ShellAction.PressOk, testContext)
        assertEquals(
            ShellScreen.MessageDetail(messageId = 2L, returnIndex = 1, returnToMenu = true),
            res.state.screen
        )

        val callAlphanumeric = ShellStateMachine.reduce(res.state, ShellAction.PressGreenCall, testContext)
        assertNull(callAlphanumeric.effect)
    }

    @Test
    fun `alarm setup adjusts hours, minutes, toggles enabled, and camera turns off flashlight`() {
        var state = dispatchAll(ShellAction.PressOk, ShellAction.PressDigit('5')).state
        assertEquals(ShellScreen.AlarmSetup(returnToMenu = true), state.screen)

        assertEquals(ShellEffect.AdjustAlarmHour(+1), ShellStateMachine.reduce(state, ShellAction.PressRight, testContext).effect)
        assertEquals(ShellEffect.AdjustAlarmHour(-1), ShellStateMachine.reduce(state, ShellAction.PressLeft, testContext).effect)
        assertEquals(ShellEffect.AdjustAlarmMinute(+1), ShellStateMachine.reduce(state, ShellAction.PressUp, testContext).effect)
        assertEquals(ShellEffect.AdjustAlarmMinute(-1), ShellStateMachine.reduce(state, ShellAction.PressDown, testContext).effect)
        assertEquals(ShellEffect.ToggleAlarmEnabled, ShellStateMachine.reduce(state, ShellAction.PressOk, testContext).effect)

        state = ShellStateMachine.reduce(state, ShellAction.PressRightSoft, testContext).state
        assertEquals(ShellScreen.Menu(4), state.screen)

        // Opening camera turns off flashlight
        val camResult = ShellStateMachine.reduce(state, ShellAction.PressDigit('6'), testContext)
        assertEquals(ShellScreen.CameraCapture(returnToMenu = true), camResult.state.screen)
        assertEquals(ShellEffect.TurnOffFlashlightForCamera, camResult.effect)

        val capture = ShellStateMachine.reduce(camResult.state, ShellAction.PressOk, testContext)
        assertEquals(ShellEffect.CaptureCameraPhoto, capture.effect)
    }

    @Test
    fun `photos gallery flips with arrows and toggles fullscreen with OK and Back`() {
        var state = dispatchAll(ShellAction.PressOk, ShellAction.PressDigit('7')).state
        assertEquals(ShellScreen.PhotosGallery(0, isFullscreen = false, returnToMenu = true), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressRight, testContext).state
        assertEquals(ShellScreen.PhotosGallery(1, isFullscreen = false, returnToMenu = true), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressLeft, testContext).state
        assertEquals(ShellScreen.PhotosGallery(0, isFullscreen = false, returnToMenu = true), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressUp, testContext).state
        assertEquals(ShellScreen.PhotosGallery(2, isFullscreen = false, returnToMenu = true), state.screen)

        // OK enters fullscreen; arrows continue flipping; Back exits fullscreen first
        state = ShellStateMachine.reduce(state, ShellAction.PressOk, testContext).state
        assertEquals(ShellScreen.PhotosGallery(2, isFullscreen = true, returnToMenu = true), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressRight, testContext).state
        assertEquals(ShellScreen.PhotosGallery(0, isFullscreen = true, returnToMenu = true), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressRightSoft, testContext).state
        assertEquals(ShellScreen.PhotosGallery(0, isFullscreen = false, returnToMenu = true), state.screen)

        state = ShellStateMachine.reduce(state, ShellAction.PressRightSoft, testContext).state
        assertEquals(ShellScreen.Menu(6), state.screen)
    }

    @Test
    fun `contacts navigation, green-call-only contact dialing, detail speed dial, and call log`() {
        // ContactsList: TapContact selects only (re-tap does NOT call), PressOk/PressLeftSoft do NOT call,
        // PressGreenCall dials selected contact, empty ContactsList PressLeftSoft opens AddContactForm
        val emptyContacts = ShellReduceContext(contactsCount = 0)
        val openAddFromEmpty = ShellStateMachine.reduce(
            ShellNavState(ShellScreen.ContactsList(selectedIndex = 0, returnToMenu = false)),
            ShellAction.PressLeftSoft,
            emptyContacts
        )
        assertEquals(
            ShellScreen.AddContactForm(returnToServiceMenu = false),
            openAddFromEmpty.state.screen
        )

        val contactsOpen = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressRightSoft, testContext)
        assertEquals(ShellScreen.ContactsList(selectedIndex = 0, returnToMenu = false), contactsOpen.state.screen)

        val tapUnselected = ShellStateMachine.reduce(contactsOpen.state, ShellAction.TapContact(1), testContext)
        assertNull(tapUnselected.effect)
        assertEquals(ShellScreen.ContactsList(selectedIndex = 1, returnToMenu = false), tapUnselected.state.screen)

        val tapSelected = ShellStateMachine.reduce(tapUnselected.state, ShellAction.TapContact(1), testContext)
        assertNull(tapSelected.effect)
        assertEquals(ShellScreen.ContactsList(selectedIndex = 1, returnToMenu = false), tapSelected.state.screen)

        val okInContacts = ShellStateMachine.reduce(tapUnselected.state, ShellAction.PressOk, testContext)
        assertNull(okInContacts.effect)
        assertEquals(ShellScreen.ContactsList(selectedIndex = 1, returnToMenu = false), okInContacts.state.screen)

        val leftSoftInContacts = ShellStateMachine.reduce(tapUnselected.state, ShellAction.PressLeftSoft, testContext)
        assertNull(leftSoftInContacts.effect)
        assertEquals(ShellScreen.ContactsList(selectedIndex = 1, returnToMenu = false), leftSoftInContacts.state.screen)

        val greenCallInContacts = ShellStateMachine.reduce(tapUnselected.state, ShellAction.PressGreenCall, testContext)
        assertEquals(ShellEffect.PlaceCall("+77021112233"), greenCallInContacts.effect)

        val detail = ShellStateMachine.reduce(tapUnselected.state, ShellAction.PressRight, testContext)
        assertEquals(
            ShellScreen.ContactDetail(contactId = 2L, returnIndex = 1, returnToMenu = false),
            detail.state.screen
        )

        val assignEffect = ShellStateMachine.reduce(detail.state, ShellAction.PressDigit('3'), testContext)
        assertEquals(ShellEffect.ToggleOrAssignSpeedDial('3', 2L), assignEffect.effect)

        val callFromDetail = ShellStateMachine.reduce(detail.state, ShellAction.PressGreenCall, testContext)
        assertEquals(ShellEffect.PlaceCall("+77021112233"), callFromDetail.effect)

        val homeFromDetail = ShellStateMachine.reduce(detail.state, ShellAction.PressRed, testContext)
        assertEquals(ShellScreen.Home, homeFromDetail.state.screen)

        // Call log safe tap: unselected selects, second tap places call
        val logOpen = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressGreenCall, testContext)
        val logTapFirst = ShellStateMachine.reduce(logOpen.state, ShellAction.TapCallLogEntry(1), testContext)
        assertNull(logTapFirst.effect)
        assertEquals(ShellScreen.CallLogList(selectedIndex = 1, returnToMenu = false), logTapFirst.state.screen)

        val callFromLog = ShellStateMachine.reduce(logTapFirst.state, ShellAction.TapCallLogEntry(1), testContext)
        assertEquals(ShellEffect.PlaceCall("112"), callFromLog.effect)
    }

    @Test
    fun `speed dial, dialer ergonomics, USSD, silent mode, and admin code`() {
        val assigned = ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('2'), testContext)
        assertEquals(ShellEffect.PlaceCall("+77012345678"), assigned.effect)

        val unassigned = ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('9'), testContext)
        assertNull(unassigned.effect)

        val clearedDialer = dispatchAll(
            ShellAction.PressDigit('8'),
            ShellAction.PressDigit('7'),
            ShellAction.LongPressRightSoft
        )
        assertEquals(ShellScreen.Home, clearedDialer.state.screen)

        val ussdCall = dispatchAll(
            ShellAction.PressDigit('*'),
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('#'),
            ShellAction.PressLeftSoft
        )
        assertEquals(ShellEffect.SendUssd("*100#"), ussdCall.effect)
        assertTrue(ussdCall.state.screen is ShellScreen.UssdResult)

        val silentOn = ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('#'), testContext)
        assertTrue(silentOn.state.isSilentMode)
        assertEquals(ShellEffect.SetSystemSilent(true), silentOn.effect)
        assertFalse(ShellStateMachine.reduce(silentOn.state, ShellAction.LongPressDigit('#'), testContext).state.isSilentMode)

        val admin = dispatchAll(
            ShellAction.PressDigit('*'),
            ShellAction.PressDigit('#'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('9'),
            ShellAction.PressDigit('#')
        )
        assertEquals(ShellScreen.AdminPinPrompt(), admin.state.screen)

        // Wrong PIN clears input and reports error without entering ServiceMenu
        val wrongPin = dispatchAll(
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('2'),
            ShellAction.PressDigit('3'),
            ShellAction.PressDigit('4'),
            ShellAction.PressOk,
            initial = admin.state
        )
        assertEquals(
            ShellScreen.AdminPinPrompt(enteredPin = "", errorMessage = "Неверный PIN"),
            wrongPin.state.screen
        )

        // Correct PIN (0000) opens ServiceMenu and requests status refresh
        val rightPin = dispatchAll(
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('0'),
            ShellAction.PressDigit('0'),
            ShellAction.PressOk,
            initial = wrongPin.state
        )
        assertEquals(ShellScreen.ServiceMenu(selectedIndex = 0), rightPin.state.screen)
        assertEquals(ShellEffect.RefreshAdminStatus, rightPin.effect)

        // Circular navigation across all 11 ServiceMenu items
        val upWrapped = ShellStateMachine.reduce(rightPin.state, ShellAction.PressUp, testContext)
        assertEquals(ShellScreen.ServiceMenu(selectedIndex = 10), upWrapped.state.screen)
        val downWrapped = ShellStateMachine.reduce(upWrapped.state, ShellAction.PressDown, testContext)
        assertEquals(ShellScreen.ServiceMenu(selectedIndex = 0), downWrapped.state.screen)

        // Item 1 (Status view) -> scroll ▲/▼ -> Back to ServiceMenu
        val statusView = ShellStateMachine.reduce(downWrapped.state, ShellAction.PressOk, testContext)
        assertEquals(ShellScreen.AdminStatusView(), statusView.state.screen)
        assertEquals(ShellEffect.RefreshAdminStatus, statusView.effect)
        val statusScrolledDown = ShellStateMachine.reduce(statusView.state, ShellAction.PressDown, testContext)
        assertEquals(
            ShellScreen.AdminStatusView(scrollRequestSeq = 1, scrollDirection = +1),
            statusScrolledDown.state.screen
        )
        val statusScrolledUp = ShellStateMachine.reduce(statusScrolledDown.state, ShellAction.PressUp, testContext)
        assertEquals(
            ShellScreen.AdminStatusView(scrollRequestSeq = 2, scrollDirection = -1),
            statusScrolledUp.state.screen
        )
        val backFromStatus = ShellStateMachine.reduce(statusScrolledUp.state, ShellAction.PressRightSoft, testContext)
        assertEquals(ShellScreen.ServiceMenu(selectedIndex = 0), backFromStatus.state.screen)

        // Item 2 -> SpeedDialManager -> occupied slot 2 clears; empty slot 3 opens ContactPicker & assigns
        val speedManager = ShellStateMachine.reduce(backFromStatus.state, ShellAction.PressDigit('2'), testContext)
        assertEquals(ShellScreen.SpeedDialManager(selectedSlotIndex = 0), speedManager.state.screen)
        val clearedSlot2 = ShellStateMachine.reduce(speedManager.state, ShellAction.PressOk, testContext)
        assertEquals(ShellEffect.ClearSpeedDialSlot('2'), clearedSlot2.effect)
        assertEquals(
            ShellScreen.SpeedDialManager(selectedSlotIndex = 0, statusNotice = "Слот 2 очищен"),
            clearedSlot2.state.screen
        )
        val slot3Selected = ShellStateMachine.reduce(clearedSlot2.state, ShellAction.PressDown, testContext)
        val pickerOpened = ShellStateMachine.reduce(slot3Selected.state, ShellAction.PressOk, testContext)
        assertEquals(
            ShellScreen.SpeedDialContactPicker(digit = '3', selectedContactIndex = 0),
            pickerOpened.state.screen
        )
        val assignedSlot3 = ShellStateMachine.reduce(pickerOpened.state, ShellAction.PressOk, testContext)
        assertEquals(ShellEffect.AssignSpeedDialSlot('3', 1L), assignedSlot3.effect)
        assertEquals(
            ShellScreen.SpeedDialManager(selectedSlotIndex = 1, statusNotice = "Слот 3 назначен"),
            assignedSlot3.state.screen
        )
        val backFromSpeedManager = ShellStateMachine.reduce(assignedSlot3.state, ShellAction.PressRightSoft, testContext)
        assertEquals(
            ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.SPEED_DIAL.ordinal),
            backFromSpeedManager.state.screen
        )

        // Item 3 -> AddContactForm -> validates empty input -> produces SaveNewContact -> Back to ServiceMenu
        val addContactScreen = ShellStateMachine.reduce(backFromSpeedManager.state, ShellAction.PressDigit('3'), testContext)
        assertEquals(ShellScreen.AddContactForm(returnToServiceMenu = true), addContactScreen.state.screen)
        val emptyNameErr = ShellStateMachine.reduce(
            addContactScreen.state,
            ShellAction.SubmitNewContact("  ", "+7701"),
            testContext
        )
        assertEquals(
            ShellScreen.AddContactForm(returnToServiceMenu = true, errorMessage = "Введите имя"),
            emptyNameErr.state.screen
        )
        val submitValid = ShellStateMachine.reduce(
            emptyNameErr.state,
            ShellAction.SubmitNewContact("Алия", "+77012345678"),
            testContext
        )
        assertEquals(
            ShellEffect.SaveNewContact("Алия", "+77012345678", returnToServiceMenu = true, returnContactsToMenu = false),
            submitValid.effect
        )
        val backFromAddContact = ShellStateMachine.reduce(addContactScreen.state, ShellAction.PressRightSoft, testContext)
        assertEquals(
            ShellScreen.ServiceMenu(selectedIndex = ServiceMenuItem.ADD_CONTACT.ordinal),
            backFromAddContact.state.screen
        )

        // Digit shortcuts 4..9 emit expected host effects
        assertEquals(
            ShellEffect.RequestDialerRole,
            ShellStateMachine.reduce(backFromAddContact.state, ShellAction.PressDigit('4'), testContext).effect
        )
        assertEquals(
            ShellEffect.RequestHomeRole,
            ShellStateMachine.reduce(backFromAddContact.state, ShellAction.PressDigit('5'), testContext).effect
        )
        assertEquals(
            ShellEffect.RequestRuntimePermissions,
            ShellStateMachine.reduce(backFromAddContact.state, ShellAction.PressDigit('6'), testContext).effect
        )
        assertEquals(
            ShellEffect.RevokeRuntimePermissions,
            ShellStateMachine.reduce(backFromAddContact.state, ShellAction.PressDigit('7'), testContext).effect
        )
        assertEquals(
            ShellEffect.ToggleKioskMode,
            ShellStateMachine.reduce(backFromAddContact.state, ShellAction.PressDigit('8'), testContext).effect
        )
        assertEquals(
            ShellEffect.OpenAndroidSettings,
            ShellStateMachine.reduce(backFromAddContact.state, ShellAction.PressDigit('9'), testContext).effect
        )

        // Item 10 ('0' key) -> AdminPinChange -> short PIN error -> valid 4-digit PIN saves and sets notice
        val changePinScreen = ShellStateMachine.reduce(backFromAddContact.state, ShellAction.PressDigit('0'), testContext)
        assertEquals(ShellScreen.AdminPinChange(), changePinScreen.state.screen)
        val shortPinError = dispatchAll(
            ShellAction.PressDigit('1'),
            ShellAction.PressDigit('2'),
            ShellAction.PressOk,
            initial = changePinScreen.state
        )
        assertEquals(
            ShellScreen.AdminPinChange(newPin = "12", errorMessage = "Введите 4 цифры"),
            shortPinError.state.screen
        )
        val savedPin = dispatchAll(
            ShellAction.PressDigit('3'),
            ShellAction.PressDigit('4'),
            ShellAction.PressLeftSoft,
            initial = shortPinError.state
        )
        assertEquals(
            ShellScreen.ServiceMenu(
                selectedIndex = ServiceMenuItem.CHANGE_PIN.ordinal,
                statusNotice = "PIN обновлён"
            ),
            savedPin.state.screen
        )
        assertEquals(ShellEffect.SaveAdminPin("1234"), savedPin.effect)

        // Item 11 (Exit) exits cleanly back to Home
        val exitHome = ShellStateMachine.reduce(
            savedPin.state,
            ShellAction.TapServiceMenuItem(ServiceMenuItem.EXIT.ordinal),
            testContext
        )
        assertEquals(ShellScreen.Home, exitHome.state.screen)
    }

    @Test
    fun `long press zero and asterisk enter plus, ReturnHome resets any subscreen, and CloseAdminIfOpen secures admin screens`() {
        // Both '*' and '0' long press from Home start Dialer("+")
        assertEquals(
            ShellScreen.Dialer(rawInput = "+"),
            ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('0'), testContext).state.screen
        )
        assertEquals(
            ShellScreen.Dialer(rawInput = "+"),
            ShellStateMachine.reduce(ShellNavState(), ShellAction.LongPressDigit('*'), testContext).state.screen
        )

        // Inside empty Dialer, both '0' and '*' long press insert "+"; non-empty Dialer ignores it
        assertEquals(
            ShellScreen.Dialer(rawInput = "+"),
            ShellStateMachine.reduce(ShellNavState(ShellScreen.Dialer("")), ShellAction.LongPressDigit('*'), testContext).state.screen
        )
        assertEquals(
            ShellScreen.Dialer(rawInput = "+"),
            ShellStateMachine.reduce(ShellNavState(ShellScreen.Dialer("")), ShellAction.LongPressDigit('0'), testContext).state.screen
        )
        assertEquals(
            ShellScreen.Dialer(rawInput = "8701"),
            ShellStateMachine.reduce(ShellNavState(ShellScreen.Dialer("8701")), ShellAction.LongPressDigit('*'), testContext).state.screen
        )

        // ReturnHome returns from any screen (Menu, ContactsList, Dialer, ServiceMenu)
        listOf(
            ShellScreen.Menu(2),
            ShellScreen.ContactsList(1, returnToMenu = true),
            ShellScreen.Dialer("112"),
            ShellScreen.ServiceMenu(1)
        ).forEach { screen ->
            val returned = ShellStateMachine.reduce(ShellNavState(screen), ShellAction.ReturnHome, testContext)
            assertEquals(ShellScreen.Home, returned.state.screen)
        }

        // CloseAdminIfOpen locks all admin screens back to Home, leaving regular screens intact
        listOf(
            ShellScreen.AdminPinPrompt("12"),
            ShellScreen.ServiceMenu(2),
            ShellScreen.AdminStatusView(1),
            ShellScreen.SpeedDialManager(2),
            ShellScreen.SpeedDialContactPicker('3'),
            ShellScreen.AddContactForm(returnToServiceMenu = true),
            ShellScreen.AdminPinChange("99")
        ).forEach { adminScreen ->
            val locked = ShellStateMachine.reduce(ShellNavState(adminScreen), ShellAction.CloseAdminIfOpen, testContext)
            assertEquals(ShellScreen.Home, locked.state.screen)
        }

        // Empty contacts list allows opening AddContactForm via LeftSoft or OpenAddContact
        val emptyCtx = ShellReduceContext(contactsCount = 0)
        val emptyContacts = ShellStateMachine.reduce(ShellNavState(), ShellAction.PressRightSoft, emptyCtx).state
        val openFromEmpty = ShellStateMachine.reduce(emptyContacts, ShellAction.PressLeftSoft, emptyCtx).state
        assertEquals(
            ShellScreen.AddContactForm(returnToServiceMenu = false, returnContactsToMenu = false),
            openFromEmpty.screen
        )

        listOf(
            ShellScreen.Home,
            ShellScreen.Menu(1),
            ShellScreen.Dialer("701"),
            ShellScreen.ContactsList(0, returnToMenu = false),
            ShellScreen.VolumeSetup()
        ).forEach { regularScreen ->
            val untouched = ShellStateMachine.reduce(ShellNavState(regularScreen), ShellAction.CloseAdminIfOpen, testContext)
            assertEquals(regularScreen, untouched.state.screen)
        }
    }

    @Test
    fun `call error screen returns cleanly to Home from any dismiss action`() {
        val errorState = ShellNavState(ShellScreen.CallError("+77012345678", "Ошибка"))
        listOf(
            ShellAction.PressLeftSoft,
            ShellAction.PressRightSoft,
            ShellAction.LongPressRightSoft,
            ShellAction.PressOk,
            ShellAction.PressRed,
            ShellAction.PressSystemBack
        ).forEach { dismissAction ->
            val dismissed = ShellStateMachine.reduce(errorState, dismissAction, testContext)
            assertEquals(ShellScreen.Home, dismissed.state.screen)
        }
    }
}
