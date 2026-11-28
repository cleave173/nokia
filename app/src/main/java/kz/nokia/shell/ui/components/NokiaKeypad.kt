package kz.nokia.shell.ui.components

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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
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
        val dpadSize = minOf(140.dp, maxWidth * 0.42f).coerceIn(116.dp, 140.dp)
        val softKeyHeight = (dpadSize * 0.36f).coerceIn(42.dp, 50.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(dpadSize),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left column: Left Soft + Green Raised Call
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                verticalArrangement = Arrangement.spacedBy(8.dp)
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
    val ringSize = size - 8.dp
    val okSocketSize = ringSize * 0.56f
    val okButtonSize = okSocketSize - 8.dp

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(NokiaColors.DpadWellTop, NokiaColors.DpadWellBottom)
                )
            )
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer 3D bottom lip of chrome ring
        Box(
            modifier = Modifier
                .size(ringSize)
                .clip(CircleShape)
                .background(NokiaColors.ChromeShadow)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 3.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            0.0f to NokiaColors.ChromeTop,
                            0.48f to NokiaColors.ChromeMid,
                            1.0f to NokiaColors.ChromeBottom
                        )
                    )
                    .border(2.dp, NokiaColors.ChromeBorder, CircleShape)
            ) {
                // 4 diagonal 45-degree notches
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    val stroke = 1.5.dp.toPx()
                    val outer = 0.15f
                    val inner = 0.31f

                    drawLine(
                        color = NokiaColors.ChromeNotch,
                        start = Offset(w * outer, h * outer),
                        end = Offset(w * inner, h * inner),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = NokiaColors.ChromeNotch,
                        start = Offset(w * (1f - outer), h * outer),
                        end = Offset(w * (1f - inner), h * inner),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = NokiaColors.ChromeNotch,
                        start = Offset(w * outer, h * (1f - outer)),
                        end = Offset(w * inner, h * (1f - inner)),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = NokiaColors.ChromeNotch,
                        start = Offset(w * (1f - outer), h * (1f - outer)),
                        end = Offset(w * (1f - inner), h * (1f - inner)),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }

                // 4 direction buttons with widened elderly-friendly hit targets
                DpadDirectionButton(
                    symbol = "▲",
                    onClick = onUp,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 1.dp)
                        .size(width = ringSize * 0.48f, height = ringSize * 0.28f)
                )
                DpadDirectionButton(
                    symbol = "▼",
                    onClick = onDown,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 1.dp)
                        .size(width = ringSize * 0.48f, height = ringSize * 0.28f)
                )
                DpadDirectionButton(
                    symbol = "◀",
                    onClick = onLeft,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 1.dp)
                        .size(width = ringSize * 0.28f, height = ringSize * 0.48f)
                )
                DpadDirectionButton(
                    symbol = "▶",
                    onClick = onRight,
                    onTouchDown = onTouchDown,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 1.dp)
                        .size(width = ringSize * 0.28f, height = ringSize * 0.48f)
                )

                // Strictly centered dark socket + sapphire 3D OK button
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(okSocketSize)
                        .clip(CircleShape)
                        .background(NokiaColors.OkWell),
                    contentAlignment = Alignment.Center
                ) {
                    OkSapphireButton(
                        size = okButtonSize,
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
    onClick: () -> Unit,
    onTouchDown: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(isPressed) {
        if (isPressed) onTouchDown()
    }

    Box(
        modifier = modifier
            .scale(if (isPressed) 0.86f else 1f)
            .alpha(if (isPressed) 0.7f else 1f)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            color = NokiaColors.DpadInk,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OkSapphireButton(
    size: Dp,
    onClick: () -> Unit,
    onTouchDown: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    LaunchedEffect(isPressed) {
        if (isPressed) onTouchDown()
    }

    Box(
        modifier = Modifier
            .size(size)
            .scale(if (isPressed) 0.95f else 1f)
            .clip(CircleShape)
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
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        0.0f to NokiaColors.OkTop,
                        0.58f to NokiaColors.OkMid,
                        1.0f to NokiaColors.OkBottom
                    )
                )
                .border(2.dp, NokiaColors.OkBorder, CircleShape),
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
            modifier = Modifier.size(26.dp)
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
            modifier = Modifier.size(width = 30.dp, height = 22.dp)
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
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Black,
                                lineHeight = 23.sp
                            )
                            Text(
                                text = key.subLabel,
                                color = NokiaColors.KeySubLabel,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                lineHeight = 12.sp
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
