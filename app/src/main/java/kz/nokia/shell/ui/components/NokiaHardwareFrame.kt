package kz.nokia.shell.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.unit.dp
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.ui.theme.NokiaColors

/**
 * Общий корпус телефона Nokia B1.1 (LCD-экран сверху, блок навигации и 3×4 клавиатура снизу),
 * переиспользуемый между основным экраном и `CallActivity`.
 */
@Composable
fun NokiaHardwareFrame(
    network: NetworkState,
    battery: BatteryState,
    isSilentMode: Boolean,
    isFlashlightOn: Boolean,
    onLeftSoft: () -> Unit,
    onRightSoft: () -> Unit,
    onLongRightSoft: () -> Unit,
    onGreenCall: () -> Unit,
    onRedHangup: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit,
    onDigitClick: (Char) -> Unit,
    onDigitLongClick: (Char) -> Unit,
    onTouchDown: (Char?) -> Unit,
    modifier: Modifier = Modifier,
    lcdBody: @Composable ColumnScope.() -> Unit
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
        LcdBezelContainer(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.39f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                LcdStatusBar(
                    network = network,
                    battery = battery,
                    isSilentMode = isSilentMode,
                    isFlashlightOn = isFlashlightOn
                )
                lcdBody()
            }
        }

        NokiaNavigationCluster(
            onLeftSoft = onLeftSoft,
            onRightSoft = onRightSoft,
            onLongRightSoft = onLongRightSoft,
            onGreenCall = onGreenCall,
            onRedHangup = onRedHangup,
            onUp = onUp,
            onDown = onDown,
            onLeft = onLeft,
            onRight = onRight,
            onOk = onOk,
            onTouchDown = { onTouchDown(null) }
        )

        NokiaSectionDivider()

        NokiaNumericKeypad(
            onDigitClick = onDigitClick,
            onDigitLongClick = onDigitLongClick,
            onDigitTouchDown = onTouchDown,
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.42f)
        )

        Spacer(modifier = Modifier.height(2.dp))
    }
}
