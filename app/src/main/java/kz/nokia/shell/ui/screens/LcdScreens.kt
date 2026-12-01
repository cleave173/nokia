package kz.nokia.shell.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.nokia.shell.shell.NokiaMenuItem
import kz.nokia.shell.shell.ShellScreen
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.ui.theme.NokiaColors
import kotlin.math.roundToInt

/**
 * Главный экран LCD: крупные 24ч часы, русская дата и софт-подписи «Меню / Контакты».
 */
@Composable
fun HomeLcdContent(
    clock: ClockState,
    onMenuClick: () -> Unit,
    onContactsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = clock.timeFormatted,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 66.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-2).sp,
                lineHeight = 64.sp,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = clock.weekdayFormatted,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 21.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = clock.dateFormatted,
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.3.sp,
                maxLines = 1
            )
        }

        LcdSoftBar(
            leftLabel = "Меню",
            onLeftClick = onMenuClick,
            rightLabel = "Контакты",
            onRightClick = onContactsClick
        )
    }
}

internal const val DIALER_MIN_FONT_SIZE_SP = 15
internal const val DIALER_SPACE_SCALE = 0.45f

internal fun calculateDialerFontSizeSp(display: String): Int = when {
    display.length <= 11 -> 29
    display.length <= 16 -> 25
    display.length <= 20 -> 21
    else -> 18
}

internal fun buildCompactDialerAnnotatedString(
    display: String,
    fontSizeSp: Int
): AnnotatedString = buildAnnotatedString {
    val spaceSpan = SpanStyle(
        fontSize = (fontSizeSp * DIALER_SPACE_SCALE).sp,
        letterSpacing = 0.sp
    )
    var index = 0
    while (index < display.length) {
        val nextSpace = display.indexOf(' ', startIndex = index)
        if (nextSpace < 0) {
            append(display.substring(index))
            break
        }
        if (nextSpace > index) {
            append(display.substring(index, nextSpace))
        }
        withStyle(spaceSpan) {
            append(' ')
        }
        index = nextSpace + 1
    }
}

/**
 * Экран набора номера: крупные форматированные цифры с компактными пробелами,
 * гарантированное размещение стандартного номера в одну строку и «Вызов / Стереть».
 */
@Composable
fun DialerLcdContent(
    screen: ShellScreen.Dialer,
    onCallClick: () -> Unit,
    onBackspaceClick: () -> Unit,
    onClearAllLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val display = screen.formattedInput.ifEmpty { "—" }
    val initialFontSizeSp = calculateDialerFontSizeSp(display)
    var fittedFontSizeSp by remember(display) { mutableIntStateOf(initialFontSizeSp) }
    var allowWrap by remember(display) { mutableStateOf(false) }
    val styledDisplay = remember(display, fittedFontSizeSp) {
        buildCompactDialerAnnotatedString(display, fittedFontSizeSp)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = styledDisplay,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = fittedFontSizeSp.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.sp,
                lineHeight = (fittedFontSizeSp * 1.15f).sp,
                textAlign = TextAlign.Center,
                softWrap = allowWrap,
                maxLines = if (allowWrap) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!allowWrap && (result.hasVisualOverflow || result.didOverflowWidth)) {
                        if (fittedFontSizeSp > DIALER_MIN_FONT_SIZE_SP) {
                            fittedFontSizeSp -= 1
                        } else {
                            allowWrap = true
                        }
                    }
                }
            )

            val subtitle = when {
                screen.isEmergency -> "Экстренный вызов"
                screen.isUssd -> "USSD-запрос"
                !screen.matchedContactName.isNullOrBlank() -> screen.matchedContactName
                else -> null
            }
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    color = NokiaColors.LcdInkSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        LcdSoftBar(
            leftLabel = "Вызов",
            onLeftClick = onCallClick,
            rightLabel = "Стереть",
            onRightClick = onBackspaceClick,
            onRightLongClick = onClearAllLongClick
        )
    }
}

/**
 * Меню Nokia из 7 пунктов в строгом порядке, с инверсией активной строки и прокруткой касанием.
 */
@Composable
fun MenuLcdContent(
    selectedIndex: Int,
    isFlashlightOn: Boolean,
    onPickItem: (Int) -> Unit,
    onSelectClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val items = NokiaMenuItem.entries
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)

    Column(modifier = modifier.fillMaxSize()) {
        NokiaLcdLazyList(
            itemCount = items.size,
            selectedIndex = safeIndex,
            modifier = Modifier.weight(1f)
        ) { idx ->
            val item = items[idx]
            val active = idx == safeIndex
            val suffix = if (item == NokiaMenuItem.FLASHLIGHT && isFlashlightOn) " [ВКЛ]" else ""
            val textColor = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary

            NokiaLcdSelectableRow(
                active = active,
                onClick = { onPickItem(idx) }
            ) {
                Text(
                    text = "${item.number}.",
                    color = textColor,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.width(22.dp)
                )
                Text(
                    text = "${item.title}$suffix",
                    color = textColor,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        LcdSoftBar(
            leftLabel = "Выбрать",
            onLeftClick = onSelectClick,
            centerLabel = "${safeIndex + 1}/${items.size}",
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Прокручиваемый касанием и кнопками D-Pad список для LCD-экрана Nokia.
 */
@Composable
fun NokiaLcdLazyList(
    itemCount: Int,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    itemContent: @Composable (Int) -> Unit
) {
    val safeIndex = selectedIndex.coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    val listState = rememberLazyListState()

    LaunchedEffect(safeIndex, itemCount) {
        if (itemCount <= 0) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        val fullyVisible = visible.any {
            it.index == safeIndex &&
                it.offset >= 0 &&
                it.offset + it.size <= listState.layoutInfo.viewportEndOffset
        }
        if (!fullyVisible) {
            listState.animateScrollToItem((safeIndex - 1).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(count = itemCount, key = { it }) { idx ->
            itemContent(idx)
        }
    }
}

/**
 * Стандартная строка LCD-списка с инверсией активного пункта.
 */
@Composable
fun NokiaLcdSelectableRow(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) NokiaColors.LcdInkPrimary else NokiaColors.LcdBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = horizontalArrangement,
        content = content
    )
}

/**
 * Синхронный пошаговый скролл в dp для текстовых экранов при нажатии ▲▼.
 */
@Composable
fun NokiaDpScrollEffect(
    scrollState: ScrollState,
    scrollRequestSeq: Int,
    scrollDirection: Int,
    stepDp: Int = 44
) {
    val density = LocalDensity.current
    LaunchedEffect(scrollRequestSeq) {
        if (scrollRequestSeq <= 0 || scrollDirection == 0) return@LaunchedEffect
        val stepPx = with(density) { stepDp.dp.toPx() }
        val target = (scrollState.value + stepPx * scrollDirection)
            .roundToInt()
            .coerceIn(0, scrollState.maxValue)
        scrollState.animateScrollTo(target)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LcdSoftBar(
    leftLabel: String,
    onLeftClick: (() -> Unit)?,
    rightLabel: String,
    onRightClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onRightLongClick: (() -> Unit)? = null,
    centerLabel: String? = null,
    onCenterClick: (() -> Unit)? = null,
    labelFontSizeSp: Int = 14,
    leftLabelFontSizeSp: Int = labelFontSizeSp,
    rightLabelFontSizeSp: Int = labelFontSizeSp,
    leftHighlighted: Boolean? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(
            thickness = 1.dp,
            color = NokiaColors.LcdDivider
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(NokiaColors.LcdSoftBarBg)
                .padding(horizontal = 12.dp, vertical = if (leftHighlighted != null) 6.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (leftHighlighted == null && onLeftClick != null && leftLabel.isNotEmpty()) {
                            Modifier.clickable(onClick = onLeftClick)
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                if (leftHighlighted != null) {
                    val pillShape = RoundedCornerShape(6.dp)
                    Box(
                        modifier = Modifier
                            .clip(pillShape)
                            .background(
                                if (leftHighlighted) NokiaColors.LcdInkPrimary else Color.Transparent
                            )
                            .border(1.5.dp, NokiaColors.LcdInkPrimary, pillShape)
                            .then(
                                if (onLeftClick != null && leftLabel.isNotEmpty()) {
                                    Modifier.clickable(onClick = onLeftClick)
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = leftLabel,
                            color = if (leftHighlighted) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = leftLabelFontSizeSp.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    Text(
                        text = leftLabel,
                        color = NokiaColors.LcdInkPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = leftLabelFontSizeSp.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }

            if (centerLabel != null) {
                Box(
                    modifier = Modifier
                        .weight(0.7f)
                        .then(
                            if (onCenterClick != null) {
                                Modifier.clickable(onClick = onCenterClick)
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = centerLabel,
                        color = NokiaColors.LcdInkPrimary.copy(alpha = 0.75f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (onRightClick != null && rightLabel.isNotEmpty()) {
                            Modifier.combinedClickable(
                                onClick = onRightClick,
                                onLongClick = onRightLongClick
                            )
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = rightLabel,
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = rightLabelFontSizeSp.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Общий экран простого статусного уведомления/пустого состояния на LCD Nokia.
 */
@Composable
fun LcdNoticeScreen(
    header: String,
    message: String,
    rightLabel: String,
    onRightClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = header,
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )
        }

        LcdSoftBar(
            leftLabel = "",
            onLeftClick = null,
            rightLabel = rightLabel,
            onRightClick = onRightClick
        )
    }
}
