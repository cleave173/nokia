package kz.nokia.shell.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.telecom.ActiveCallState
import kz.nokia.shell.telecom.CallPhase
import kz.nokia.shell.telecom.formatCallDuration
import kz.nokia.shell.ui.components.LcdBezelContainer
import kz.nokia.shell.ui.components.LcdStatusBar
import kz.nokia.shell.ui.theme.NokiaColors
import kz.nokia.shell.ui.theme.NokiaShellTheme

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
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Входящий вызов",
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 23.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.4).sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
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
            onRightClick = onRejectClick,
            labelFontSizeSp = 17
        )
    }
}

/**
 * LCD-экран исходящего и активного разговора в стиле Nokia B1.1 с таймером `MM:SS`,
 * статусом громкой связи и отображением DTMF-цифр.
 */
@Composable
fun ActiveCallLcdContent(
    call: ActiveCallState,
    onToggleSpeakerClick: () -> Unit,
    onHangupClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var elapsedSeconds by remember(call.callId, call.connectedAtElapsedMs) {
        mutableLongStateOf(
            call.connectedAtElapsedMs?.let { ((SystemClock.elapsedRealtime() - it) / 1000L).coerceAtLeast(0L) }
                ?: 0L
        )
    }

    LaunchedEffect(call.phase, call.connectedAtElapsedMs) {
        if (call.phase == CallPhase.Active && call.connectedAtElapsedMs != null) {
            while (true) {
                elapsedSeconds = ((SystemClock.elapsedRealtime() - call.connectedAtElapsedMs) / 1000L)
                    .coerceAtLeast(0L)
                delay(500L)
            }
        }
    }

    val statusText = when (call.phase) {
        CallPhase.Dialing -> "ВЫЗОВ..."
        CallPhase.Active -> "РАЗГОВОР ${formatCallDuration(elapsedSeconds)}"
        CallPhase.Holding -> "УДЕРЖАНИЕ"
        CallPhase.Incoming -> "ВХОДЯЩИЙ"
        CallPhase.Disconnected -> "СБРОС"
    }
    val statusFontSp = when {
        call.phase == CallPhase.Dialing -> 22
        statusText.length > 11 -> 19
        else -> 21
    }

    val nameFontSp = calculateCallerNameFontSizeSp(call.displayName)
    val formattedPhone = call.formattedNumber

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = statusText,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = statusFontSp.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.2.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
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
                        text = call.displayName,
                        color = NokiaColors.LcdInkPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = nameFontSp.sp,
                        fontWeight = FontWeight.Black,
                        lineHeight = (nameFontSp * 1.14f).sp,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (formattedPhone.isNotEmpty() && call.displayName != formattedPhone) {
                        Spacer(modifier = Modifier.height(4.dp))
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
                    if (call.isSpeakerOn) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(NokiaColors.LcdInkPrimary)
                                .clickable(onClick = onToggleSpeakerClick)
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "ГРОМКАЯ ВКЛ",
                                color = NokiaColors.LcdBackground,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                        }
                    }
                    if (call.dtmfDigits.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "DTMF: ${call.dtmfDigits}",
                            color = NokiaColors.LcdInkPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        LcdSoftBar(
            leftLabel = if (call.isSpeakerOn) "Обычная" else "Громкая",
            onLeftClick = onToggleSpeakerClick,
            rightLabel = "Сброс",
            onRightClick = onHangupClick,
            leftLabelFontSizeSp = 18,
            rightLabelFontSizeSp = 17,
            leftHighlighted = call.isSpeakerOn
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
