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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kz.nokia.shell.kiosk.AdminPinValidator
import kz.nokia.shell.kiosk.KioskSystemStatus
import kz.nokia.shell.shell.ServiceMenuItem
import kz.nokia.shell.shell.ShellScreen
import kz.nokia.shell.ui.theme.NokiaColors
import kotlin.math.max
import kotlin.math.min

/**
 * Экран ввода 4-значного PIN-кода администратора при наборе `*#9999#`.
 */
@Composable
fun AdminPinPromptLcdContent(
    screen: ShellScreen.AdminPinPrompt,
    onLoginClick: () -> Unit,
    onBackspaceClick: () -> Unit,
    onClearExitLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val masked = AdminPinValidator.maskPin(screen.enteredPin)
        .padEnd(AdminPinValidator.PIN_LENGTH, '_')
        .toCharArray()
        .joinToString(" ")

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
                text = "СЕРВИСНОЕ МЕНЮ",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Введите PIN",
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = masked,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp
            )
            if (!screen.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = screen.errorMessage,
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        LcdSoftBar(
            leftLabel = "Войти",
            onLeftClick = onLoginClick,
            rightLabel = "Стереть",
            onRightClick = onBackspaceClick,
            onRightLongClick = onClearExitLongClick
        )
    }
}

/**
 * Список настроек администратора в стиле LCD Nokia.
 */
@Composable
fun ServiceMenuLcdContent(
    screen: ShellScreen.ServiceMenu,
    onPickItem: (Int) -> Unit,
    onSelectClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val items = ServiceMenuItem.entries
    val safeIndex = screen.selectedIndex.coerceIn(0, items.lastIndex)
    val visibleCount = min(4, items.size)
    val start = max(0, min(safeIndex - 1, items.size - visibleCount))
    val visible = items.subList(start, start + visibleCount)

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center
        ) {
            if (!screen.statusNotice.isNullOrBlank()) {
                Text(
                    text = screen.statusNotice,
                    color = NokiaColors.LcdInkSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            for ((offset, item) in visible.withIndex()) {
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
                        .clickable { onPickItem(idx) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${item.number}.",
                        color = rowText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.width(20.dp)
                    )
                    Text(
                        text = item.title,
                        color = rowText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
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
            centerLabel = "${safeIndex + 1}/${items.size}",
            rightLabel = "Выход",
            onRightClick = onBackClick
        )
    }
}

/**
 * Компактная сводка системных ролей, режима киоска и ключевых разрешений.
 */
@Composable
fun AdminStatusLcdContent(
    status: KioskSystemStatus,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val launcherLabel = if (status.isDefaultLauncher) "ДА" else "НЕТ"
    val dialerLabel = if (status.isDefaultDialer) "ДА" else "НЕТ"
    val kioskLabel = when {
        !status.isDeviceOwner -> "НЕТ"
        status.isAdminPaused -> "ПАУЗА"
        status.isInLockTaskMode -> "ВКЛ"
        else -> "ГОТОВ"
    }
    val permRow = buildString {
        append("Конт:"); append(if (status.hasContactsPermission) "+" else "-")
        append(" Журн:"); append(if (status.hasCallLogPermission) "+" else "-")
        append(" SMS:"); append(if (status.hasSmsPermission) "+" else "-")
    }
    val mediaRow = buildString {
        append("Кам:"); append(if (status.hasCameraPermission) "+" else "-")
        append(" Фото:"); append(if (status.hasPhotosPermission) "+" else "-")
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "СТАТУС СИСТЕМЫ",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            StatusSummaryLine("Лаунчер: $launcherLabel")
            StatusSummaryLine("Звонилка: $dialerLabel")
            StatusSummaryLine("Киоск (DO): $kioskLabel")
            Spacer(modifier = Modifier.height(4.dp))
            StatusSummaryLine(permRow)
            StatusSummaryLine(mediaRow)
        }

        LcdSoftBar(
            leftLabel = "",
            onLeftClick = null,
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

@Composable
private fun StatusSummaryLine(text: String) {
    Text(
        text = text,
        color = NokiaColors.LcdInkPrimary,
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * Экран смены 4-значного PIN-кода администратора.
 */
@Composable
fun AdminPinChangeLcdContent(
    screen: ShellScreen.AdminPinChange,
    onSaveClick: () -> Unit,
    onBackspaceClick: () -> Unit,
    onCancelLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val display = screen.newPin
        .padEnd(AdminPinValidator.PIN_LENGTH, '_')
        .toCharArray()
        .joinToString(" ")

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
                text = "НОВЫЙ PIN",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Введите 4 цифры",
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = display,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp
            )
            if (!screen.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = screen.errorMessage,
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        LcdSoftBar(
            leftLabel = "Сохранить",
            onLeftClick = onSaveClick,
            rightLabel = "Стереть",
            onRightClick = onBackspaceClick,
            onRightLongClick = onCancelLongClick
        )
    }
}
