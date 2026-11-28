package kz.nokia.shell.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.ui.components.LcdBezelContainer
import kz.nokia.shell.ui.components.LcdStatusBar
import kz.nokia.shell.ui.theme.NokiaColors
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Подбирает размер шрифта (в `sp`) для имени абонента на LCD при входящем звонке
 * с поддержкой коротких имён (1 слово) и длинных ФИО (до 3 слов и более).
 */
fun calculateCallerNameFontSizeSp(callerName: String): Int {
    val trimmed = callerName.trim()
    val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }.size
    return when {
        trimmed.length <= 10 && words <= 1 -> 29
        trimmed.length <= 14 && words <= 2 -> 25
        trimmed.length <= 24 -> 21
        else -> 18
    }
}

/**
 * Готовый LCD-компонент экрана «Входящий вызов» для подключения в `InCallService` (Этап 2).
 */
@Composable
fun IncomingCallLcdContent(
    callerName: String,
    phoneNumber: String,
    onAnswerClick: () -> Unit,
    onRejectClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayName = callerName.trim().ifEmpty {
        KazakhstanPhoneUtils.formatForLcd(phoneNumber)
    }
    val formattedPhone = KazakhstanPhoneUtils.formatForLcd(phoneNumber)
    val nameFontSp = calculateCallerNameFontSizeSp(displayName)

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Входящий вызов",
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(
                thickness = 1.dp,
                color = NokiaColors.LcdInkPrimary.copy(alpha = 0.25f)
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = displayName,
                        color = NokiaColors.LcdInkPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = nameFontSp.sp,
                        fontWeight = FontWeight.Black,
                        lineHeight = (nameFontSp * 1.16f).sp,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (formattedPhone.isNotEmpty() && displayName != formattedPhone) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = formattedPhone,
                            color = NokiaColors.LcdInkSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        LcdSoftBar(
            leftLabel = "Ответить",
            onLeftClick = onAnswerClick,
            rightLabel = "Отклонить",
            onRightClick = onRejectClick
        )
    }
}

@Preview(showBackground = true, widthDp = 336, heightDp = 250)
@Composable
private fun IncomingCallThreeWordsPreview() {
    NokiaShellTheme {
        LcdBezelContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                LcdStatusBar(
                    network = NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true),
                    battery = BatteryState(percent = 87, isCharging = false),
                    isSilentMode = false,
                    isFlashlightOn = false
                )
                IncomingCallLcdContent(
                    callerName = "Анна Петровна Иванова",
                    phoneNumber = "+77012345678",
                    onAnswerClick = {},
                    onRejectClick = {}
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 336, heightDp = 250)
@Composable
private fun IncomingCallSingleWordPreview() {
    NokiaShellTheme {
        LcdBezelContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                LcdStatusBar(
                    network = NetworkState(operatorName = "Kcell", signalBars = 3, hasSim = true),
                    battery = BatteryState(percent = 14, isCharging = false),
                    isSilentMode = true,
                    isFlashlightOn = false
                )
                IncomingCallLcdContent(
                    callerName = "Внук",
                    phoneNumber = "87012345678",
                    onAnswerClick = {},
                    onRejectClick = {}
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 336, heightDp = 250)
@Composable
private fun IncomingCallKazakhNamePreview() {
    NokiaShellTheme {
        LcdBezelContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                LcdStatusBar(
                    network = NetworkState(operatorName = "Tele2", signalBars = 4, hasSim = true),
                    battery = BatteryState(percent = 64, isCharging = true),
                    isSilentMode = false,
                    isFlashlightOn = false
                )
                IncomingCallLcdContent(
                    callerName = "Әсел Қайратқызы Нұрланова",
                    phoneNumber = "+77775554433",
                    onAnswerClick = {},
                    onRejectClick = {}
                )
            }
        }
    }
}
