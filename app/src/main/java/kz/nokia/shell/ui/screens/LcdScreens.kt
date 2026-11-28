package kz.nokia.shell.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.nokia.shell.shell.NokiaMenuItem
import kz.nokia.shell.shell.ShellScreen
import kz.nokia.shell.system.ClockState
import kz.nokia.shell.ui.theme.NokiaColors
import kotlin.math.max
import kotlin.math.min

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
                fontSize = 54.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = clock.dateFormatted,
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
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

/**
 * Экран набора номера: крупные форматированные цифры, распознавание экстренных/USSD и «Вызов / Стереть».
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
    val numberFontSize = when {
        display.length <= 12 -> 30.sp
        display.length <= 17 -> 25.sp
        else -> 20.sp
    }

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
                text = display,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = numberFontSize,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                lineHeight = (numberFontSize.value * 1.15f).sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
 * Меню Nokia из 7 пунктов в строгом порядке, с инверсией активной строки и поддержкой касаний.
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
    val visibleCount = min(4, items.size)
    val start = max(0, min(selectedIndex - 1, items.size - visibleCount))
    val visibleItems = items.subList(start, start + visibleCount)

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center
        ) {
            for ((offset, item) in visibleItems.withIndex()) {
                val idx = start + offset
                val active = idx == selectedIndex
                val suffix = if (item == NokiaMenuItem.FLASHLIGHT && isFlashlightOn) " [ВКЛ]" else ""

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 1.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (active) NokiaColors.LcdInkPrimary else NokiaColors.LcdBackground
                        )
                        .clickable { onPickItem(idx) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val textColor = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary
                    Text(
                        text = "${item.number}.",
                        color = textColor,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.width(20.dp)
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
        }

        LcdSoftBar(
            leftLabel = "Выбрать",
            onLeftClick = onSelectClick,
            centerLabel = "${selectedIndex + 1}/${items.size}",
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Аккуратный экран-заглушка для разделов меню (подключаемых в Этапах 2–3).
 */
@Composable
fun SectionPlaceholderLcdContent(
    item: NokiaMenuItem,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LcdMessageTemplate(
        header = item.title.uppercase(),
        body = item.title,
        hint = item.stageHint,
        rightSoftLabel = "Назад",
        onRightSoftClick = onBackClick,
        modifier = modifier
    )
}

/**
 * Экран-заглушка набора номера до подключения `TelecomManager`/`InCallService` в Этапе 2.
 */
@Composable
fun DialingPlaceholderLcdContent(
    screen: ShellScreen.DialingPlaceholder,
    onHangupClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val header = when {
        screen.isEmergency -> "ЭКСТРЕННЫЙ ВЫЗОВ"
        screen.isUssd -> "USSD-ЗАПРОС"
        else -> "ВЫЗОВ"
    }
    LcdMessageTemplate(
        header = header,
        body = screen.formattedNumber,
        hint = "Подключение вызовов в Этапе 2",
        rightSoftLabel = "Сброс",
        onRightSoftClick = onHangupClick,
        modifier = modifier
    )
}

/**
 * Базовый экран-заглушка сервисного меню `*#9999#` (будет доработан в Этапе 4).
 */
@Composable
fun ServiceMenuLcdContent(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LcdMessageTemplate(
        header = "СЕРВИСНОЕ МЕНЮ",
        body = "Настройки администратора",
        hint = "Функции управления в Этапе 4",
        rightSoftLabel = "Назад",
        onRightSoftClick = onBackClick,
        modifier = modifier
    )
}

@Composable
private fun LcdMessageTemplate(
    header: String,
    body: String,
    hint: String,
    rightSoftLabel: String,
    onRightSoftClick: () -> Unit,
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
                letterSpacing = 0.8.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = body,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 19.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = hint,
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        LcdSoftBar(
            leftLabel = "",
            onLeftClick = null,
            rightLabel = rightSoftLabel,
            onRightClick = onRightSoftClick
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LcdSoftBar(
    leftLabel: String,
    onLeftClick: (() -> Unit)?,
    rightLabel: String,
    onRightClick: (() -> Unit)?,
    onRightLongClick: (() -> Unit)? = null,
    centerLabel: String? = null,
    modifier: Modifier = Modifier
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
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (onLeftClick != null && leftLabel.isNotEmpty()) {
                            Modifier.clickable(onClick = onLeftClick)
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = leftLabel,
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1
                )
            }

            if (centerLabel != null) {
                Box(
                    modifier = Modifier.weight(0.7f),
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
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1
                )
            }
        }
    }
}
