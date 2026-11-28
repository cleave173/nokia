package kz.nokia.shell.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.nokia.shell.data.CallLogLoadState
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.SpeedDialEntry
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import kz.nokia.shell.shell.ShellScreen
import kz.nokia.shell.ui.theme.NokiaColors
import kotlin.math.max
import kotlin.math.min

/**
 * Экран «Контакты» на LCD: 4 видимые строки, инверсия активной, метка быстрого набора `[2..9]`.
 */
@Composable
fun ContactsLcdContent(
    contactsState: ContactsLoadState,
    selectedIndex: Int,
    speedDialAssignments: Map<Char, SpeedDialEntry>,
    onCallContact: (Int) -> Unit,
    onOpenDetail: (Int) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (contactsState) {
        ContactsLoadState.Loading -> {
            LcdSimpleNotice(
                header = "КОНТАКТЫ",
                message = "Загрузка контактов...",
                rightLabel = "Назад",
                onRightClick = onBackClick,
                modifier = modifier
            )
        }

        ContactsLoadState.PermissionDenied -> {
            LcdSimpleNotice(
                header = "КОНТАКТЫ",
                message = "Нет доступа к контактам",
                rightLabel = "Назад",
                onRightClick = onBackClick,
                modifier = modifier
            )
        }

        is ContactsLoadState.Loaded -> {
            val contacts = contactsState.contacts
            if (contacts.isEmpty()) {
                LcdSimpleNotice(
                    header = "КОНТАКТЫ",
                    message = "Список контактов пуст",
                    rightLabel = "Назад",
                    onRightClick = onBackClick,
                    modifier = modifier
                )
                return
            }

            val safeIndex = selectedIndex.coerceIn(0, contacts.lastIndex)
            val visibleCount = min(4, contacts.size)
            val start = max(0, min(safeIndex - 1, contacts.size - visibleCount))
            val visible = contacts.subList(start, start + visibleCount)

            Column(modifier = modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    for ((offset, contact) in visible.withIndex()) {
                        val idx = start + offset
                        val active = idx == safeIndex
                        val speedDigit = speedDialAssignments.entries.firstOrNull {
                            KazakhstanPhoneUtils.areEquivalent(it.value.phone, contact.phone)
                        }?.key

                        val rowBg = if (active) NokiaColors.LcdInkPrimary else NokiaColors.LcdBackground
                        val rowText = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 1.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(rowBg)
                                .clickable { onCallContact(idx) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = contact.name,
                                color = rowText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp)
                            )
                            if (speedDigit != null) {
                                Text(
                                    text = "[$speedDigit]",
                                    color = rowText.copy(alpha = 0.85f),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                LcdSoftBar(
                    leftLabel = "Вызов",
                    onLeftClick = { onCallContact(safeIndex) },
                    centerLabel = "${safeIndex + 1}/${contacts.size}",
                    onCenterClick = { onOpenDetail(safeIndex) },
                    rightLabel = "Назад",
                    onRightClick = onBackClick
                )
            }
        }
    }
}

/**
 * Карточка контакта с форматированным номером и настройкой быстрого набора (`2–9` или `ОК`).
 */
@Composable
fun ContactDetailLcdContent(
    contactsState: ContactsLoadState,
    contactIndex: Int,
    speedDialAssignments: Map<Char, SpeedDialEntry>,
    onCallClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contact = (contactsState as? ContactsLoadState.Loaded)?.contacts?.getOrNull(contactIndex)
    if (contact == null) {
        LcdSimpleNotice(
            header = "КОНТАКТ",
            message = "Контакт не найден",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )
        return
    }

    val assignedDigit = speedDialAssignments.entries.firstOrNull {
        KazakhstanPhoneUtils.areEquivalent(it.value.phone, contact.phone)
    }?.key
    val nameSizeSp = calculateCallerNameFontSizeSp(contact.name).coerceAtMost(22)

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
                text = "КОНТАКТ",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = contact.name,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = nameSizeSp.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = contact.formattedPhone,
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (assignedDigit != null) {
                    "Быстрый набор: [$assignedDigit]"
                } else {
                    "Быстрый набор: нет"
                },
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = "Нажмите 2–9 или ОК",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        LcdSoftBar(
            leftLabel = "Вызов",
            onLeftClick = onCallClick,
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Экран «Вызовы» на LCD: до 50 последних записей с направлением `↙ / ↗ / ✕`, именем и временем.
 */
@Composable
fun CallLogLcdContent(
    callLogState: CallLogLoadState,
    selectedIndex: Int,
    onCallEntry: (Int) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (callLogState) {
        CallLogLoadState.Loading -> {
            LcdSimpleNotice(
                header = "ВЫЗОВЫ",
                message = "Загрузка вызовов...",
                rightLabel = "Назад",
                onRightClick = onBackClick,
                modifier = modifier
            )
        }

        CallLogLoadState.PermissionDenied -> {
            LcdSimpleNotice(
                header = "ВЫЗОВЫ",
                message = "Нет доступа к журналу",
                rightLabel = "Назад",
                onRightClick = onBackClick,
                modifier = modifier
            )
        }

        is CallLogLoadState.Loaded -> {
            val entries = callLogState.entries
            if (entries.isEmpty()) {
                LcdSimpleNotice(
                    header = "ВЫЗОВЫ",
                    message = "Список вызовов пуст",
                    rightLabel = "Назад",
                    onRightClick = onBackClick,
                    modifier = modifier
                )
                return
            }

            val safeIndex = selectedIndex.coerceIn(0, entries.lastIndex)
            val visibleCount = min(4, entries.size)
            val start = max(0, min(safeIndex - 1, entries.size - visibleCount))
            val visible = entries.subList(start, start + visibleCount)

            Column(modifier = modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    for ((offset, entry) in visible.withIndex()) {
                        val idx = start + offset
                        val active = idx == safeIndex
                        val rowBg = if (active) NokiaColors.LcdInkPrimary else NokiaColors.LcdBackground
                        val rowText = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 1.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(rowBg)
                                .clickable { onCallEntry(idx) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.direction.symbol,
                                color = rowText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.width(18.dp)
                            )
                            Text(
                                text = entry.displayName,
                                color = rowText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp)
                            )
                            Text(
                                text = entry.formattedTime,
                                color = rowText.copy(alpha = 0.85f),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                LcdSoftBar(
                    leftLabel = "Вызов",
                    onLeftClick = { onCallEntry(safeIndex) },
                    centerLabel = "${safeIndex + 1}/${entries.size}",
                    rightLabel = "Назад",
                    onRightClick = onBackClick
                )
            }
        }
    }
}

/**
 * Экран отображения ответа на USSD-код РК (`*100#`, `*102#` и др.) с прокруткой ▲/▼ и касанием.
 */
@Composable
fun UssdResultLcdContent(
    screen: ShellScreen.UssdResult,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    LaunchedEffect(screen.scrollOffset) {
        val target = (screen.scrollOffset * 48).coerceIn(0, scrollState.maxValue)
        scrollState.animateScrollTo(target)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = "USSD ${screen.code}",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
            Spacer(modifier = Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = screen.message.orEmpty(),
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 20.sp
                )
            }
        }

        LcdSoftBar(
            leftLabel = "",
            onLeftClick = null,
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Экран уведомления при сбое исходящего вызова на LCD Nokia.
 */
@Composable
fun CallErrorLcdContent(
    screen: ShellScreen.CallError,
    onConfirmClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val formattedNumber = KazakhstanPhoneUtils.formatForLcd(screen.rawNumber)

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
                text = "ОШИБКА ВЫЗОВА",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            if (formattedNumber.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = formattedNumber,
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = screen.message,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )
        }

        LcdSoftBar(
            leftLabel = "ОК",
            onLeftClick = onConfirmClick,
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

@Composable
private fun LcdSimpleNotice(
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
