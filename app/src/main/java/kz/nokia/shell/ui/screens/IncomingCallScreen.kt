package kz.nokia.shell.ui.screens

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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

private const val INCOMING_RING_TICK_MS = 275L

/**
 * Возвращает текст плашки индикатора громкой связи на экране звонка либо `null`,
 * если громкая связь выключена.
 */
internal fun speakerBannerLabel(isSpeakerOn: Boolean): String? =
    if (isSpeakerOn) "Громкая" else null

/**
 * Готовый LCD-компонент экрана «Входящий вызов» с классической инверсией шапки Nokia
 * и живой анимацией звонящей телефонной трубки.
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

    var ringTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(INCOMING_RING_TICK_MS)
            ringTick = (ringTick + 1) % 4
        }
    }

    val isHeaderInverted = ringTick < 2
    val waveStage = ringTick % 3
    val infiniteTransition = rememberInfiniteTransition(label = "incomingRingIcon")
    val handsetTiltDeg by infiniteTransition.animateFloat(
        initialValue = -11f,
        targetValue = 11f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "handsetTiltDeg"
    )

    val headerBackground by animateColorAsState(
        targetValue = if (isHeaderInverted) NokiaColors.LcdInkPrimary else Color.Transparent,
        animationSpec = tween(durationMillis = 100),
        label = "incomingHeaderBg"
    )
    val headerInk by animateColorAsState(
        targetValue = if (isHeaderInverted) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary,
        animationSpec = tween(durationMillis = 100),
        label = "incomingHeaderInk"
    )

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .background(headerBackground)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    RingingHandsetIcon(
                        color = headerInk,
                        tiltDegrees = handsetTiltDeg,
                        waveStage = waveStage,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Входящий вызов",
                        color = headerInk,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }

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
 * Чистый LCD-экран исходящего и активного разговора в стиле Nokia B1.1 без нижней софт-панели:
 * при включённой громкой связи показывает одну контрастную плашку «Громкая».
 */
@Composable
fun ActiveCallLcdContent(
    call: ActiveCallState,
    onToggleSpeakerClick: () -> Unit,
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
    val speakerLabel = speakerBannerLabel(call.isSpeakerOn)

    Column(
        modifier = modifier
            .fillMaxSize()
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
                if (speakerLabel != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NokiaColors.LcdInkPrimary)
                            .clickable(onClick = onToggleSpeakerClick)
                            .padding(horizontal = 18.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SpeakerWaveIcon(
                                color = NokiaColors.LcdBackground,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = speakerLabel,
                                color = NokiaColors.LcdBackground,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                        }
                    }
                }
                if (call.dtmfDigits.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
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
}

@Composable
private fun RingingHandsetIcon(
    color: Color,
    tiltDegrees: Float,
    waveStage: Int,
    modifier: Modifier = Modifier
) {
    val handsetPath = remember { Path() }
    Canvas(modifier = modifier) {
        val sx = size.width / 22f
        val sy = size.height / 22f

        rotate(degrees = tiltDegrees, pivot = Offset(9.5f * sx, 13.0f * sy)) {
            handsetPath.reset()
            handsetPath.moveTo(5.0f * sx, 6.5f * sy)
            handsetPath.cubicTo(5.5f * sx, 6.0f * sy, 6.4f * sx, 6.1f * sy, 6.8f * sx, 6.7f * sy)
            handsetPath.lineTo(8.4f * sx, 8.8f * sy)
            handsetPath.cubicTo(8.8f * sx, 9.3f * sy, 8.8f * sx, 10.0f * sy, 8.3f * sx, 10.4f * sy)
            handsetPath.lineTo(7.2f * sx, 11.5f * sy)
            handsetPath.cubicTo(7.0f * sx, 11.7f * sy, 6.9f * sx, 12.1f * sy, 7.1f * sx, 12.4f * sy)
            handsetPath.cubicTo(7.8f * sx, 13.8f * sy, 8.9f * sx, 14.9f * sy, 10.3f * sx, 15.6f * sy)
            handsetPath.cubicTo(10.6f * sx, 15.8f * sy, 11.0f * sx, 15.7f * sy, 11.2f * sx, 15.5f * sy)
            handsetPath.lineTo(12.3f * sx, 14.4f * sy)
            handsetPath.cubicTo(12.7f * sx, 13.9f * sy, 13.4f * sx, 13.9f * sy, 13.9f * sx, 14.3f * sy)
            handsetPath.lineTo(16.0f * sx, 15.9f * sy)
            handsetPath.cubicTo(16.6f * sx, 16.3f * sy, 16.7f * sx, 17.2f * sy, 16.2f * sx, 17.7f * sy)
            handsetPath.lineTo(15.2f * sx, 18.8f * sy)
            handsetPath.cubicTo(14.3f * sx, 19.8f * sy, 12.9f * sx, 20.1f * sy, 11.7f * sx, 19.7f * sy)
            handsetPath.cubicTo(7.6f * sx, 18.4f * sy, 4.3f * sx, 15.1f * sy, 3.0f * sx, 11.0f * sy)
            handsetPath.cubicTo(2.6f * sx, 9.8f * sy, 2.9f * sx, 8.4f * sy, 3.9f * sx, 7.5f * sy)
            handsetPath.close()
            drawPath(path = handsetPath, color = color, style = Fill)
        }

        val waveStroke = 1.75.dp.toPx()
        val innerAlpha = when (waveStage) {
            0 -> 1f
            1 -> 0.9f
            else -> 0.28f
        }
        val outerAlpha = when (waveStage) {
            1 -> 1f
            else -> 0.24f
        }

        drawArc(
            color = color.copy(alpha = innerAlpha),
            startAngle = -85f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = Offset(6.7f * sx, 5.7f * sy),
            size = Size(9.6f * sx, 9.6f * sy),
            style = Stroke(width = waveStroke, cap = StrokeCap.Round)
        )
        drawArc(
            color = color.copy(alpha = outerAlpha),
            startAngle = -85f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = Offset(3.1f * sx, 2.1f * sy),
            size = Size(16.8f * sx, 16.8f * sy),
            style = Stroke(width = waveStroke, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun SpeakerWaveIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    val hornPath = remember { Path() }
    Canvas(modifier = modifier) {
        val sx = size.width / 20f
        val sy = size.height / 20f

        hornPath.reset()
        hornPath.moveTo(2.5f * sx, 7.5f * sy)
        hornPath.lineTo(6.0f * sx, 7.5f * sy)
        hornPath.lineTo(10.5f * sx, 3.8f * sy)
        hornPath.lineTo(10.5f * sx, 16.2f * sy)
        hornPath.lineTo(6.0f * sx, 12.5f * sy)
        hornPath.lineTo(2.5f * sx, 12.5f * sy)
        hornPath.close()
        drawPath(path = hornPath, color = color, style = Fill)

        val arcStroke = 1.8.dp.toPx()
        drawArc(
            color = color,
            startAngle = -52f,
            sweepAngle = 104f,
            useCenter = false,
            topLeft = Offset(6.7f * sx, 6.2f * sy),
            size = Size(7.6f * sx, 7.6f * sy),
            style = Stroke(width = arcStroke, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = -52f,
            sweepAngle = 104f,
            useCenter = false,
            topLeft = Offset(3.7f * sx, 3.2f * sy),
            size = Size(13.6f * sx, 13.6f * sy),
            style = Stroke(width = arcStroke, cap = StrokeCap.Round)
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

@Preview(showBackground = true, widthDp = 336, heightDp = 250)
@Composable
private fun ActiveCallSpeakerOffPreview() {
    NokiaShellTheme {
        LcdBezelContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                LcdStatusBar(
                    network = NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true),
                    battery = BatteryState(percent = 82, isCharging = false),
                    isSilentMode = false,
                    isFlashlightOn = false
                )
                ActiveCallLcdContent(
                    call = ActiveCallState(
                        callId = "preview-1",
                        rawNumber = "+77012345678",
                        displayName = "Мама",
                        phase = CallPhase.Active,
                        isSpeakerOn = false
                    ),
                    onToggleSpeakerClick = {}
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 336, heightDp = 250)
@Composable
private fun ActiveCallSpeakerOnPreview() {
    NokiaShellTheme {
        LcdBezelContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                LcdStatusBar(
                    network = NetworkState(operatorName = "Beeline", signalBars = 4, hasSim = true),
                    battery = BatteryState(percent = 82, isCharging = false),
                    isSilentMode = false,
                    isFlashlightOn = false
                )
                ActiveCallLcdContent(
                    call = ActiveCallState(
                        callId = "preview-2",
                        rawNumber = "+77012345678",
                        displayName = "Анна Петровна Иванова",
                        phase = CallPhase.Active,
                        isSpeakerOn = true
                    ),
                    onToggleSpeakerClick = {}
                )
            }
        }
    }
}
