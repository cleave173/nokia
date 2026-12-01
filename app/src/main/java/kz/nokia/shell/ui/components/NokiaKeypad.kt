package kz.nokia.shell.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.nokia.shell.R
import kz.nokia.shell.ui.theme.NokiaColors

private data class KeypadKeySpec(
    val digit: Char,
    val subLabel: String,
    val hasTactileBump: Boolean = false
)

private val KEYPAD_ROWS = listOf(
    listOf(
        KeypadKeySpec('1', ".,?!"),
        KeypadKeySpec('2', "АБВГ"),
        KeypadKeySpec('3', "ДЕЖЗ")
    ),
    listOf(
        KeypadKeySpec('4', "ИЙКЛ"),
        KeypadKeySpec('5', "МНОП", hasTactileBump = true),
        KeypadKeySpec('6', "РСТУ")
    ),
    listOf(
        KeypadKeySpec('7', "ФХЦЧ"),
        KeypadKeySpec('8', "ШЩЪЫ"),
        KeypadKeySpec('9', "ЬЭЮЯ")
    ),
    listOf(
        KeypadKeySpec('*', "+"),
        KeypadKeySpec('0', "␣"),
        KeypadKeySpec('#', "звук")
    )
)

internal data class DpadLayoutMetrics(
    val dpadSizeDp: Float,
    val softKeyHeightDp: Float,
    val ringSizeDp: Float,
    val okSocketSizeDp: Float,
    val okButtonSizeDp: Float,
    val ringBandWidthDp: Float
)

internal fun calculateDpadLayoutMetrics(availableWidthDp: Float): DpadLayoutMetrics {
    val dpadSizeDp = (availableWidthDp * 0.48f).coerceIn(148f, 174f)
    val softKeyHeightDp = (dpadSizeDp * 0.37f).coerceIn(50f, 62f)
    val ringSizeDp = dpadSizeDp - 6f
    val okSocketSizeDp = ringSizeDp * 0.49f
    val okButtonSizeDp = okSocketSizeDp - 7f
    val ringBandWidthDp = (ringSizeDp - okSocketSizeDp) / 2f
    return DpadLayoutMetrics(
        dpadSizeDp = dpadSizeDp,
        softKeyHeightDp = softKeyHeightDp,
        ringSizeDp = ringSizeDp,
        okSocketSizeDp = okSocketSizeDp,
        okButtonSizeDp = okButtonSizeDp,
        ringBandWidthDp = ringBandWidthDp
    )
}

/**
 * Средний блок навигации (строго 3 колонки одинаковой высоты):
 * левая софт-кнопка + зелёная поднятая трубка, хромированное кольцо ▲▼◀▶ с кнопкой «ОК» строго по центру,
 * правая софт-кнопка + красная горизонтальная трубка сброса.
 */
@Composable
fun NokiaNavigationCluster(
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
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val metrics = calculateDpadLayoutMetrics(maxWidth.value)
        val dpadSize = metrics.dpadSizeDp.dp
        val softKeyHeight = metrics.softKeyHeightDp.dp

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(dpadSize),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Left column: Left Soft + Green Raised Call
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                SoftKeyButton(
                    onClick = onLeftSoft,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(softKeyHeight)
                )
                CallKeyButton(
                    onClick = onGreenCall,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }

            // Center column: Chrome Circular Ring + Centered Sapphire OK
            NokiaCircularDpad(
                size = dpadSize,
                onUp = onUp,
                onDown = onDown,
                onLeft = onLeft,
                onRight = onRight,
                onOk = onOk,
                onTouchDown = onTouchDown
            )

            // Right column: Right Soft + Red Horizontal Hangup
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                SoftKeyButton(
                    onClick = onRightSoft,
                    onLongClick = onLongRightSoft,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(softKeyHeight)
                )
                HangupKeyButton(
                    onClick = onRedHangup,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}

/**
 * Центральный скруглённо-квадратный D-Pad Nokia (squircle-рамка ▲▼◀▶ и кнопка «ОК» строго по центру).
 */
@Composable
fun NokiaCircularDpad(
    size: Dp,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val wellRadius = (size * 0.175f).coerceIn(22.dp, 30.dp)
    val wellShape = RoundedCornerShape(wellRadius)
    val ringSize = size - 6.dp
    val ringShape = RoundedCornerShape((wellRadius - 3.dp).coerceAtLeast(18.dp))
    val okSocketSize = ringSize * 0.49f
    val okSocketShape = RoundedCornerShape((okSocketSize * 0.22f).coerceIn(14.dp, 20.dp))
    val okButtonSize = okSocketSize - 7.dp
    val okButtonShape = RoundedCornerShape(((okSocketSize * 0.22f) - 3.dp).coerceIn(11.dp, 17.dp))
    val arrowCenterOffset = ringSize * 0.045f

    val upInteraction = remember { MutableInteractionSource() }
    val downInteraction = remember { MutableInteractionSource() }
    val leftInteraction = remember { MutableInteractionSource() }
    val rightInteraction = remember { MutableInteractionSource() }

    val upPressed by upInteraction.collectIsPressedAsState()
    val downPressed by downInteraction.collectIsPressedAsState()
    val leftPressed by leftInteraction.collectIsPressedAsState()
    val rightPressed by rightInteraction.collectIsPressedAsState()

    val upGlow by animateFloatAsState(
        targetValue = if (upPressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (upPressed) 60 else 180),
        label = "dpadUpGlow"
    )
    val downGlow by animateFloatAsState(
        targetValue = if (downPressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (downPressed) 60 else 180),
        label = "dpadDownGlow"
    )
    val leftGlow by animateFloatAsState(
        targetValue = if (leftPressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (leftPressed) 60 else 180),
        label = "dpadLeftGlow"
    )
    val rightGlow by animateFloatAsState(
        targetValue = if (rightPressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (rightPressed) 60 else 180),
        label = "dpadRightGlow"
    )
    val sectorPath = remember { Path() }

    Box(
        modifier = modifier
            .size(size)
            .clip(wellShape)
            .background(
                Brush.verticalGradient(
                    listOf(NokiaColors.DpadWellTop, NokiaColors.DpadWellBottom)
                )
            )
            .padding(3.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer 3D bottom lip of chrome squircle ring
        Box(
            modifier = Modifier
                .size(ringSize)
                .clip(ringShape)
                .background(NokiaColors.ChromeShadow)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 3.dp)
                    .clip(ringShape)
                    .background(
                        Brush.verticalGradient(
                            0.0f to NokiaColors.ChromeTop,
                            0.48f to NokiaColors.ChromeMid,
                            1.0f to NokiaColors.ChromeBottom
                        )
                    )
                    .border(2.dp, NokiaColors.ChromeBorder, ringShape)
            ) {
                // Pressed sapphire triangular glow sectors clipped by ringShape + diagonal 45° notches
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    val cx = w / 2f
                    val cy = h / 2f
                    val highlightInset = 3.dp.toPx()
                    val highlightStroke = 3.2.dp.toPx()

                    fun drawSectorGlow(
                        glow: Float,
                        x1: Float,
                        y1: Float,
                        x2: Float,
                        y2: Float,
                        hlStart: Offset,
                        hlEnd: Offset
                    ) {
                        if (glow <= 0.01f) return
                        sectorPath.reset()
                        sectorPath.moveTo(cx, cy)
                        sectorPath.lineTo(x1, y1)
                        sectorPath.lineTo(x2, y2)
                        sectorPath.close()
                        drawPath(
                            path = sectorPath,
                            color = NokiaColors.DpadGlowFill.copy(alpha = 0.85f * glow)
                        )
                        drawLine(
                            color = NokiaColors.DpadGlowHighlight.copy(alpha = 0.85f * glow),
                            start = hlStart,
                            end = hlEnd,
                            strokeWidth = highlightStroke,
                            cap = StrokeCap.Round
                        )
                    }

                    drawSectorGlow(
                        glow = upGlow,
                        x1 = 0f, y1 = 0f, x2 = w, y2 = 0f,
                        hlStart = Offset(w * 0.18f, highlightInset),
                        hlEnd = Offset(w * 0.82f, highlightInset)
                    )
                    drawSectorGlow(
                        glow = rightGlow,
                        x1 = w, y1 = 0f, x2 = w, y2 = h,
                        hlStart = Offset(w - highlightInset, h * 0.18f),
                        hlEnd = Offset(w - highlightInset, h * 0.82f)
                    )
                    drawSectorGlow(
                        glow = downGlow,
                        x1 = w, y1 = h, x2 = 0f, y2 = h,
                        hlStart = Offset(w * 0.18f, h - highlightInset),
                        hlEnd = Offset(w * 0.82f, h - highlightInset)
                    )
                    drawSectorGlow(
                        glow = leftGlow,
                        x1 = 0f, y1 = h, x2 = 0f, y2 = 0f,
                        hlStart = Offset(highlightInset, h * 0.18f),
                        hlEnd = Offset(highlightInset, h * 0.82f)
                    )

                    val notchStroke = 2.6.dp.toPx()
                    val bevelStroke = 1.dp.toPx()
                    val bevelOffsetY = 1.2.dp.toPx()
                    val outer = 0.055f
                    val inner = 0.255f
                    for (xFlip in listOf(false, true)) {
                        for (yFlip in listOf(false, true)) {
                            val ox = if (xFlip) 1f - outer else outer
                            val ix = if (xFlip) 1f - inner else inner
                            val oy = if (yFlip) 1f - outer else outer
                            val iy = if (yFlip) 1f - inner else inner
                            drawLine(
                                color = NokiaColors.ChromeNotch,
                                start = Offset(w * ox, h * oy),
                                end = Offset(w * ix, h * iy),
                                strokeWidth = notchStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = NokiaColors.ChromeNotchHighlight,
                                start = Offset(w * ox, h * oy + bevelOffsetY),
                                end = Offset(w * ix, h * iy + bevelOffsetY),
                                strokeWidth = bevelStroke,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }

                // 4 direction buttons with widened hit targets along squircle sides
                DpadDirectionButton(
                    symbol = "▲",
                    contentPadding = PaddingValues(bottom = arrowCenterOffset),
                    interactionSource = upInteraction,
                    onClick = onUp,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 1.dp)
                        .size(width = ringSize * 0.64f, height = ringSize * 0.30f)
                )
                DpadDirectionButton(
                    symbol = "▼",
                    contentPadding = PaddingValues(top = arrowCenterOffset),
                    interactionSource = downInteraction,
                    onClick = onDown,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 1.dp)
                        .size(width = ringSize * 0.64f, height = ringSize * 0.30f)
                )
                DpadDirectionButton(
                    symbol = "◀",
                    contentPadding = PaddingValues(end = arrowCenterOffset),
                    interactionSource = leftInteraction,
                    onClick = onLeft,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 1.dp)
                        .size(width = ringSize * 0.30f, height = ringSize * 0.64f)
                )
                DpadDirectionButton(
                    symbol = "▶",
                    contentPadding = PaddingValues(start = arrowCenterOffset),
                    interactionSource = rightInteraction,
                    onClick = onRight,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 1.dp)
                        .size(width = ringSize * 0.30f, height = ringSize * 0.64f)
                )

                // Strictly centered dark squircle socket + sapphire 3D OK button (last in z-order)
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(okSocketSize)
                        .clip(okSocketShape)
                        .background(NokiaColors.OkWell),
                    contentAlignment = Alignment.Center
                ) {
                    OkSapphireButton(
                        size = okButtonSize,
                        shape = okButtonShape,
                        onClick = onOk,
                        onTouchDown = onTouchDown
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DpadDirectionButton(
    symbol: String,
    contentPadding: PaddingValues,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPressed by interactionSource.collectIsPressedAsState()
    val arrowColor by animateColorAsState(
        targetValue = if (isPressed) Color.White else NokiaColors.DpadInk,
        animationSpec = tween(durationMillis = if (isPressed) 60 else 180),
        label = "dpadArrowColor"
    )
    val arrowScale by animateFloatAsState(
        targetValue = if (isPressed) 1.18f else 1f,
        animationSpec = tween(durationMillis = if (isPressed) 60 else 180),
        label = "dpadArrowScale"
    )

    LaunchedEffect(isPressed) {
        if (isPressed) onTouchDown()
    }

    Box(
        modifier = modifier
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            color = arrowColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier
                .padding(contentPadding)
                .scale(arrowScale)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OkSapphireButton(
    size: Dp,
    shape: Shape,
    onClick: () -> Unit,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val borderColor by animateColorAsState(
        targetValue = if (isPressed) NokiaColors.OkPressedBorder else NokiaColors.OkBorder,
        animationSpec = tween(durationMillis = if (isPressed) 60 else 180),
        label = "okBorderColor"
    )

    LaunchedEffect(isPressed) {
        if (isPressed) onTouchDown()
    }

    Box(
        modifier = modifier
            .size(size)
            .scale(if (isPressed) 0.95f else 1f)
            .clip(shape)
            .background(NokiaColors.OkShadow)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (isPressed) 1.dp else 3.dp)
                .offset(y = if (isPressed) 1.5.dp else 0.dp)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        0.0f to NokiaColors.OkTop,
                        0.58f to NokiaColors.OkMid,
                        1.0f to NokiaColors.OkBottom
                    )
                )
                .border(2.dp, borderColor, shape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "ОК",
                color = Color.White,
                fontFamily = FontFamily.Monospace,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun SoftKeyButton(
    onClick: () -> Unit,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    Nokia3dSocketKey(
        modifier = modifier,
        topColor = NokiaColors.KeyTop,
        midColor = NokiaColors.KeyMid,
        bottomColor = NokiaColors.KeyBottom,
        borderColor = NokiaColors.KeyBorder,
        shadowColor = NokiaColors.KeyShadow,
        onClick = onClick,
        onLongClick = onLongClick,
        onTouchDown = onTouchDown
    ) {
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(3.5.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f))
        )
    }
}

@Composable
private fun CallKeyButton(
    onClick: () -> Unit,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    Nokia3dSocketKey(
        modifier = modifier,
        topColor = NokiaColors.GreenTop,
        midColor = NokiaColors.GreenMid,
        bottomColor = NokiaColors.GreenBottom,
        borderColor = NokiaColors.GreenBorder,
        shadowColor = NokiaColors.GreenShadow,
        onClick = onClick,
        onTouchDown = onTouchDown
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_handset_call),
            contentDescription = "Вызов",
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(width = 36.dp, height = 26.dp)
        )
    }
}

@Composable
private fun HangupKeyButton(
    onClick: () -> Unit,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    Nokia3dSocketKey(
        modifier = modifier,
        topColor = NokiaColors.RedTop,
        midColor = NokiaColors.RedMid,
        bottomColor = NokiaColors.RedBottom,
        borderColor = NokiaColors.RedBorder,
        shadowColor = NokiaColors.RedShadow,
        onClick = onClick,
        onTouchDown = onTouchDown
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_handset_hangup),
            contentDescription = "Сброс",
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(width = 36.dp, height = 28.dp)
        )
    }
}

/**
 * Нижняя цифровая клавиатура 3×4 с 3D-клавишами в тёмных колодцах и тактильной полоской на клавише 5.
 */
@Composable
fun NokiaNumericKeypad(
    onDigitClick: (Char) -> Unit,
    onDigitLongClick: (Char) -> Unit,
    onDigitTouchDown: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (row in KEYPAD_ROWS) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (key in row) {
                    Nokia3dSocketKey(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        topColor = NokiaColors.KeyTop,
                        midColor = NokiaColors.KeyMid,
                        bottomColor = NokiaColors.KeyBottom,
                        borderColor = NokiaColors.KeyBorder,
                        shadowColor = NokiaColors.KeyShadow,
                        onClick = { onDigitClick(key.digit) },
                        onLongClick = { onDigitLongClick(key.digit) },
                        onTouchDown = { onDigitTouchDown(key.digit) }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = key.digit.toString(),
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black,
                                lineHeight = 22.sp
                            )
                            Text(
                                text = key.subLabel,
                                color = NokiaColors.KeySubLabel,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                lineHeight = 11.sp
                            )
                            if (key.hasTactileBump) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .width(18.dp)
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.78f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Nokia3dSocketKey(
    topColor: Color,
    midColor: Color,
    bottomColor: Color,
    borderColor: Color,
    shadowColor: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(isPressed) {
        if (isPressed) onTouchDown()
    }

    // Dark recessed well (#0B0D11)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(NokiaColors.KeyWell)
            .padding(2.dp)
    ) {
        // 3D bottom extrusion
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(shadowColor)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (isPressed) 1.dp else 3.dp)
                    .offset(y = if (isPressed) 1.5.dp else 0.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.verticalGradient(
                            0.0f to topColor,
                            0.52f to midColor,
                            1.0f to bottomColor
                        )
                    )
                    .border(
                        width = 1.5.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        }
    }
}

@Composable
fun NokiaSectionDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = 4.dp),
        thickness = 1.dp,
        color = NokiaColors.SectionDivider
    )
}
