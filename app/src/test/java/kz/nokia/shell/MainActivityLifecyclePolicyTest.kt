package kz.nokia.shell

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.nokia.shell.data.ContactItem
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.PhotoItem
import kz.nokia.shell.data.PhotosLoadState
import kz.nokia.shell.data.RingerModeController
import kz.nokia.shell.shell.ShellAction
import kz.nokia.shell.shell.ShellScreen
import kz.nokia.shell.shell.ShellViewModel
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.FlashlightController
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.system.ShellFeedback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainActivityLifecyclePolicyTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `resolveOnStopShellAction covers all screen interactivity and admin flag combinations`() {
        assertEquals(
            ShellAction.ReturnHome,
            resolveOnStopShellAction(keepAdminOpenOnNextStop = false, isScreenInteractive = false)
        )
        assertEquals(
            ShellAction.ReturnHome,
            resolveOnStopShellAction(keepAdminOpenOnNextStop = true, isScreenInteractive = false)
        )
        assertEquals(
            ShellAction.CloseAdminIfOpen,
            resolveOnStopShellAction(keepAdminOpenOnNextStop = false, isScreenInteractive = true)
        )
        assertNull(
            resolveOnStopShellAction(keepAdminOpenOnNextStop = true, isScreenInteractive = true)
        )
    }

    @Test
    fun `ReturnHome resets ContactsList, fullscreen PhotosGallery, and ServiceMenu to Home while preserving flashlight and silent mode`() {
        val battery = MutableStateFlow(BatteryState(percent = 87, isCharging = false))
        val network = MutableStateFlow(NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true))
        val clock = MutableStateFlow(ClockState(timeFormatted = "18:00", weekdayFormatted = "Вторник", dateFormatted = "01.12.2026"))
        val contacts = MutableStateFlow<ContactsLoadState>(
            ContactsLoadState.Loaded(
                listOf(ContactItem(1L, "Мама", "+77012345678", "7012345678"))
            )
        )
        val photos = MutableStateFlow<PhotosLoadState>(
            PhotosLoadState.Loaded(
                listOf(PhotoItem(10L, "content://media/external/images/media/10", 1000L, "18:00"))
            )
        )
        val systemSilentFlow = MutableStateFlow(true)
        val ringer = object : RingerModeController {
            override val isSilent = systemSilentFlow
            override fun isSystemSilent(): Boolean = systemSilentFlow.value
            override fun setSilentMode(silent: Boolean): Boolean {
                systemSilentFlow.value = silent
                return true
            }
        }
        val flashlight = FlashlightController.NoOp
        flashlight.setEnabled(false)

        var keyFeedbackCount = 0
        val feedback = object : ShellFeedback {
            override fun onKeyPress(digitOrSymbol: Char?, isSilentMode: Boolean) {
                keyFeedbackCount += 1
            }
        }

        val viewModel = ShellViewModel(
            batteryFlow = battery,
            networkFlow = network,
            clockFlow = clock,
            contactsFlow = contacts,
            photosFlow = photos,
            ringerModeController = ringer,
            flashlightController = flashlight,
            feedback = feedback
        )

        // Enable flashlight via Menu -> 4 -> Ok, keep silent mode active
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressDigit('4'))
        viewModel.dispatch(ShellAction.PressOk)
        assertTrue(viewModel.uiState.value.isFlashlightOn)
        assertTrue(viewModel.uiState.value.isSilentMode)

        // 1. ContactsList -> ReturnHome -> Home (CloseAdminIfOpen leaves ContactsList intact)
        viewModel.dispatch(ShellAction.PressRed)
        viewModel.dispatch(ShellAction.PressRightSoft)
        assertTrue(viewModel.uiState.value.screen is ShellScreen.ContactsList)
        viewModel.dispatch(ShellAction.CloseAdminIfOpen, emitFeedback = false)
        assertTrue(viewModel.uiState.value.screen is ShellScreen.ContactsList)

        val feedbackBeforeReturn1 = keyFeedbackCount
        viewModel.dispatch(ShellAction.ReturnHome, emitFeedback = false)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)
        assertEquals(feedbackBeforeReturn1, keyFeedbackCount)
        assertTrue(viewModel.uiState.value.isFlashlightOn)
        assertTrue(viewModel.uiState.value.isSilentMode)

        // 2. PhotosGallery(isFullscreen = true) -> ReturnHome -> Home
        viewModel.dispatch(ShellAction.PressOk)
        viewModel.dispatch(ShellAction.PressDigit('7'))
        viewModel.dispatch(ShellAction.PressOk)
        assertEquals(
            ShellScreen.PhotosGallery(selectedIndex = 0, isFullscreen = true, returnToMenu = true),
            viewModel.uiState.value.screen
        )
        val feedbackBeforeReturn2 = keyFeedbackCount
        viewModel.dispatch(ShellAction.ReturnHome, emitFeedback = false)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)
        assertEquals(feedbackBeforeReturn2, keyFeedbackCount)
        assertTrue(viewModel.uiState.value.isFlashlightOn)
        assertTrue(viewModel.uiState.value.isSilentMode)

        // 3. ServiceMenu -> ReturnHome -> Home
        "*#9999#".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        "0000".forEach { viewModel.dispatch(ShellAction.PressDigit(it)) }
        viewModel.dispatch(ShellAction.PressOk)
        assertTrue(viewModel.uiState.value.screen is ShellScreen.ServiceMenu)

        val feedbackBeforeReturn3 = keyFeedbackCount
        viewModel.dispatch(ShellAction.ReturnHome, emitFeedback = false)
        assertEquals(ShellScreen.Home, viewModel.uiState.value.screen)
        assertEquals(feedbackBeforeReturn3, keyFeedbackCount)
        assertTrue(viewModel.uiState.value.isFlashlightOn)
        assertTrue(viewModel.uiState.value.isSilentMode)
    }
}
