package kz.nokia.shell.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kz.nokia.shell.shell.ShellAction
import kz.nokia.shell.shell.ShellScreen
import kz.nokia.shell.shell.ShellUiState
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.ui.components.LcdBezelContainer
import kz.nokia.shell.ui.components.LcdStatusBar
import kz.nokia.shell.ui.components.NokiaNavigationCluster
import kz.nokia.shell.ui.components.NokiaNumericKeypad
import kz.nokia.shell.ui.components.NokiaSectionDivider
import kz.nokia.shell.ui.theme.NokiaColors
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Корневой экран оболочки Nokia B1.1 с учётом выреза Infinity-V и системных панелей.
 */
@Composable
fun NokiaShellScreen(
    state: ShellUiState,
    onAction: (ShellAction) -> Unit,
    onKeyTouchDown: (Char?) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NokiaColors.HousingGradient)
            .windowInsetsPadding(
                WindowInsets.displayCutout
                    .union(WindowInsets.statusBars)
                    .union(WindowInsets.navigationBars)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Upper ~39% LCD display inside 3D metallic bezel
        LcdBezelContainer(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.39f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                LcdStatusBar(
                    network = state.network,
                    battery = state.battery,
                    isSilentMode = state.isSilentMode,
                    isFlashlightOn = state.isFlashlightOn
                )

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

                    is ShellScreen.SectionPlaceholder -> SectionPlaceholderLcdContent(
                        item = screen.item,
                        onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                        modifier = Modifier.weight(1f)
                    )

                    is ShellScreen.DialingPlaceholder -> DialingPlaceholderLcdContent(
                        screen = screen,
                        onHangupClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                        modifier = Modifier.weight(1f)
                    )

                    ShellScreen.ServiceMenu -> ServiceMenuLcdContent(
                        onBackClick = { dispatchWithTouch(onKeyTouchDown, onAction, ShellAction.PressRightSoft) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Middle 3-column Navigation Cluster
        NokiaNavigationCluster(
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
            onTouchDown = { onKeyTouchDown(null) }
        )

        NokiaSectionDivider()

        // Bottom 3x4 Physical-Style Numeric Keypad
        NokiaNumericKeypad(
            onDigitClick = { ch -> onAction(ShellAction.PressDigit(ch)) },
            onDigitLongClick = { ch -> onAction(ShellAction.LongPressDigit(ch)) },
            onDigitTouchDown = { ch -> onKeyTouchDown(ch) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.42f)
        )

        Spacer(modifier = Modifier.height(2.dp))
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
                clock = ClockState(timeFormatted = "14:30", dateFormatted = "Сб, 28.11.2026")
            ),
            onAction = {},
            onKeyTouchDown = {}
        )
    }
}
