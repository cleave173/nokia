package kz.nokia.shell.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kz.nokia.shell.system.BatteryState
import kz.nokia.shell.system.NetworkState
import kz.nokia.shell.system.SimSlotSignalState
import kz.nokia.shell.system.batterySegmentsForPercent
import kz.nokia.shell.ui.theme.NokiaColors
import kz.nokia.shell.ui.theme.NokiaShellTheme

/**
 * Статус-бар LCD: слева одна шкала + оператор (или две компактные строки Dual SIM `1`/`2` со своей шкалой
 * и оператором рядом) и монохромные иконки; справа крупный индикатор батареи.
 */
@Composable
fun LcdStatusBar(
    network: NetworkState,
    battery: BatteryState,
    isSilentMode: Boolean,
    isFlashlightOn: Boolean,
    modifier: Modifier = Modifier
) {
    val isDualSim = network.simSlots.size >= 2

    ColumnStatusBarWrapper(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = if (isDualSim) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isDualSim) {
                    DualSimStackedSignalColumn(
                        slots = network.simSlots,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                } else {
                    SignalBarsIcon(
                        bars = network.signalBars,
                        modifier = Modifier.size(width = 18.dp, height = 13.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = network.operatorName,
                        color = NokiaColors.LcdInkPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (isSilentMode) {
                    Spacer(modifier = Modifier.width(5.dp))
                    SilentSpeakerIcon(modifier = Modifier.size(13.dp))
                }
                if (isFlashlightOn) {
                    Spacer(modifier = Modifier.width(4.dp))
                    SmallFlashlightIcon(modifier = Modifier.size(13.dp))
                }
            }

            NokiaBatteryIndicator(
                percent = battery.percent,
                isCharging = battery.isCharging
            )
        }
    }
}

@Composable
private fun DualSimStackedSignalColumn(
    slots: List<SimSlotSignalState>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        slots.take(2).forEach { slot ->
            DualSimSlotRow(slot = slot)
        }
    }
}

@Composable
private fun DualSimSlotRow(
    slot: SimSlotSignalState,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(2.5.dp))
                .background(NokiaColors.LcdInkPrimary)
                .padding(horizontal = 3.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = slot.slotNumber.toString(),
                color = NokiaColors.LcdBackground,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Black,
                lineHeight = 10.sp,
                maxLines = 1,
                softWrap = false
            )
        }
        Spacer(modifier = Modifier.width(2.5.dp))
        SignalBarsIcon(
            bars = slot.signalBars,
            modifier = Modifier.size(width = 14.dp, height = 11.dp)
        )
        Spacer(modifier = Modifier.width(3.5.dp))
        Text(
            text = slot.operatorName,
            color = NokiaColors.LcdInkPrimary,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 12.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ColumnStatusBarWrapper(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        content()
        HorizontalDivider(
            thickness = 2.dp,
            color = NokiaColors.LcdDivider
        )
    }
}

/**
 * Крупный индикатор заряда: жирные проценты (`19–20sp` ExtraBold) + 5-сегментная батарейка (`52×22dp`).
 * При зарядке сегменты циклически заполняются 1→5; при низком заряде отображается спокойно без мигания.
 */
@Composable
fun NokiaBatteryIndicator(
    percent: Int,
    isCharging: Boolean,
    modifier: Modifier = Modifier
) {
    var chargingStep by remember { mutableIntStateOf(1) }

    LaunchedEffect(isCharging) {
        if (!isCharging) {
            chargingStep = 1
            return@LaunchedEffect
        }
        while (true) {
            delay(650L)
            chargingStep = (chargingStep % 5) + 1
        }
    }

    val activeSegments = if (isCharging) {
        chargingStep
    } else {
        batterySegmentsForPercent(percent)
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = "${percent.coerceIn(0, 100)}%",
            color = NokiaColors.LcdInkPrimary,
            fontFamily = FontFamily.Monospace,
            fontSize = 19.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            softWrap = false
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .width(52.dp)
                    .height(22.dp)
                    .border(
                        width = 2.5.dp,
                        color = NokiaColors.LcdInkPrimary,
                        shape = RoundedCornerShape(4.dp)
                    )
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (segmentIndex in 0 until 5) {
                    val filled = segmentIndex < activeSegments
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(
                                if (filled) {
                                    NokiaColors.LcdInkPrimary
                                } else {
                                    NokiaColors.LcdInkPrimary.copy(alpha = 0.15f)
                                }
                            )
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(10.dp)
                    .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                    .background(NokiaColors.LcdInkPrimary)
            )
        }
    }
}

@Composable
fun SignalBarsIcon(
    bars: Int,
    modifier: Modifier = Modifier
) {
    val activeBars = bars.coerceIn(0, 4)
    Canvas(modifier = modifier) {
        val count = 4
        val gap = size.width * 0.1f
        val barWidth = (size.width - gap * (count - 1)) / count
        val ink = NokiaColors.LcdInkPrimary
        for (i in 0 until count) {
            val heightFraction = (i + 1) * 0.25f
            val barHeight = size.height * heightFraction
            val left = i * (barWidth + gap)
            val top = size.height - barHeight
            drawRoundRect(
                color = if (i < activeBars) ink else ink.copy(alpha = 0.18f),
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}

@Composable
fun SilentSpeakerIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val ink = NokiaColors.LcdInkPrimary
        val w = size.width
        val h = size.height

        val bodyPath = Path().apply {
            moveTo(w * 0.12f, h * 0.36f)
            lineTo(w * 0.34f, h * 0.36f)
            lineTo(w * 0.62f, h * 0.14f)
            lineTo(w * 0.62f, h * 0.86f)
            lineTo(w * 0.34f, h * 0.64f)
            lineTo(w * 0.12f, h * 0.64f)
            close()
        }
        drawPath(path = bodyPath, color = ink)

        drawLine(
            color = ink,
            start = Offset(w * 0.12f, h * 0.88f),
            end = Offset(w * 0.90f, h * 0.12f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun SmallFlashlightIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val ink = NokiaColors.LcdInkPrimary
        val w = size.width
        val h = size.height

        val headPath = Path().apply {
            moveTo(w * 0.15f, h * 0.25f)
            lineTo(w * 0.62f, h * 0.25f)
            lineTo(w * 0.78f, h * 0.12f)
            lineTo(w * 0.78f, h * 0.88f)
            lineTo(w * 0.62f, h * 0.75f)
            lineTo(w * 0.15f, h * 0.75f)
            close()
        }
        drawPath(path = headPath, color = ink)

        drawLine(
            color = ink,
            start = Offset(w * 0.88f, h * 0.28f),
            end = Offset(w * 0.98f, h * 0.20f),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = ink,
            start = Offset(w * 0.88f, h * 0.50f),
            end = Offset(w * 0.98f, h * 0.50f),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = ink,
            start = Offset(w * 0.88f, h * 0.72f),
            end = Offset(w * 0.98f, h * 0.80f),
            strokeWidth = 1.4.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/**
 * Тонкий внутренний стиль LCD-рамки с пиксельной сеткой и лёгким бликом.
 */
@Composable
fun LcdBezelContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(NokiaColors.BezelGradient)
            .padding(3.5.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(NokiaColors.LcdBackground)
                .border(
                    width = 1.dp,
                    color = NokiaColors.LcdInkPrimary.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val step = 3.dp.toPx()
                        val gridPath = Path().apply {
                            var x = 0f
                            while (x < size.width) {
                                moveTo(x, 0f)
                                lineTo(x, size.height)
                                x += step
                            }
                            var y = 0f
                            while (y < size.height) {
                                moveTo(0f, y)
                                lineTo(size.width, y)
                                y += step
                            }
                        }
                        val gridStroke = Stroke(width = 1f)
                        val shadowColor = NokiaColors.LcdInkPrimary.copy(alpha = 0.08f)
                        val shadowStroke = Stroke(width = 3.dp.toPx())
                        val cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())

                        onDrawBehind {
                            drawPath(
                                path = gridPath,
                                color = NokiaColors.LcdGridLine,
                                style = gridStroke
                            )
                            drawRoundRect(
                                color = shadowColor,
                                style = shadowStroke,
                                cornerRadius = cornerRadius
                            )
                        }
                    }
            )
            content()
        }
    }
}

@Preview(showBackground = true, widthDp = 336, heightDp = 64)
@Composable
private fun DualSimStackedNormalPreview() {
    NokiaShellTheme {
        LcdBezelContainer(modifier = Modifier.fillMaxWidth()) {
            LcdStatusBar(
                network = NetworkState(
                    operatorName = "Beeline/Tele2",
                    signalBars = 4,
                    hasSim = true,
                    simSlots = listOf(
                        SimSlotSignalState(slotNumber = 1, operatorName = "Beeline", signalBars = 4),
                        SimSlotSignalState(slotNumber = 2, operatorName = "Tele2", signalBars = 2)
                    )
                ),
                battery = BatteryState(percent = 87, isCharging = false),
                isSilentMode = false,
                isFlashlightOn = false
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 336, heightDp = 64)
@Composable
private fun DualSimStackedOneOfflinePreview() {
    NokiaShellTheme {
        LcdBezelContainer(modifier = Modifier.fillMaxWidth()) {
            LcdStatusBar(
                network = NetworkState(
                    operatorName = "Beeline",
                    signalBars = 4,
                    hasSim = true,
                    simSlots = listOf(
                        SimSlotSignalState(slotNumber = 1, operatorName = "Beeline", signalBars = 4),
                        SimSlotSignalState(slotNumber = 2, operatorName = "Нет сети", signalBars = 0, inService = false)
                    )
                ),
                battery = BatteryState(percent = 100, isCharging = false),
                isSilentMode = true,
                isFlashlightOn = true
            )
        }
    }
}
