package kz.nokia.shell.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.nokia.shell.data.ContactsLoadState
import kz.nokia.shell.data.SpeedDialEntry
import kz.nokia.shell.data.SpeedDialStore
import kz.nokia.shell.kiosk.AdminPinValidator
import kz.nokia.shell.kiosk.KioskSystemStatus
import kz.nokia.shell.shell.ServiceMenuItem
import kz.nokia.shell.shell.ShellScreen
import kz.nokia.shell.ui.theme.NokiaColors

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

    Column(modifier = modifier.fillMaxSize()) {
        if (!screen.statusNotice.isNullOrBlank()) {
            Text(
                text = screen.statusNotice,
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }

        NokiaLcdLazyList(
            itemCount = items.size,
            selectedIndex = safeIndex,
            modifier = Modifier.weight(1f)
        ) { idx ->
            val item = items[idx]
            val active = idx == safeIndex
            val rowText = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary

            NokiaLcdSelectableRow(
                active = active,
                onClick = { onPickItem(idx) }
            ) {
                Text(
                    text = "${item.number}.",
                    color = rowText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.width(24.dp)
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
 * Диагностическая сводка ролей, режима киоска, разрешений и политик Android 15 (с прокруткой ▲▼ и касанием).
 */
@Composable
fun AdminStatusLcdContent(
    status: KioskSystemStatus,
    scrollRequestSeq: Int,
    scrollDirection: Int,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    NokiaDpScrollEffect(
        scrollState = scrollState,
        scrollRequestSeq = scrollRequestSeq,
        scrollDirection = scrollDirection
    )

    val launcherLabel = if (status.isDefaultLauncher) "ДА" else "НЕТ"
    val dialerLabel = if (status.isDefaultDialer) "ДА" else "НЕТ"
    val kioskLabel = when {
        !status.isDeviceOwner -> "НЕТ"
        status.isAdminPaused -> "ПАУЗА"
        status.isInLockTaskMode -> "ВКЛ"
        else -> "ГОТОВ"
    }
    val fsiLabel = if (status.canUseFullScreenIntent) "ОК" else "ЗАПРЕТ"
    val alarmLabel = if (status.canScheduleExactAlarms) "ОК" else "ЗАПРЕТ"
    val batteryLabel = if (status.isIgnoringBatteryOptimizations) "ОК" else "ОГР."

    val phoneRow = buildString {
        append("Тел:"); append(if (status.hasCallPhonePermission) "+" else "-")
        append(" SIM:"); append(if (status.hasPhoneStatePermission) "+" else "-")
        append(" Увед:"); append(if (status.hasNotificationsPermission) "+" else "-")
    }
    val dataRow = buildString {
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
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "СТАТУС (ANDROID 15)",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                StatusSummaryLine("Лаунчер: $launcherLabel")
                StatusSummaryLine("Звонилка: $dialerLabel")
                StatusSummaryLine("Киоск (DO): $kioskLabel")
                StatusSummaryLine("Поверх экрана: $fsiLabel")
                StatusSummaryLine("Точн. будильн.: $alarmLabel")
                StatusSummaryLine("Батарея (Doze): $batteryLabel")
                Spacer(modifier = Modifier.height(2.dp))
                StatusSummaryLine(phoneRow)
                StatusSummaryLine(dataRow)
                StatusSummaryLine(mediaRow)
            }
        }

        LcdSoftBar(
            leftLabel = "",
            onLeftClick = null,
            centerLabel = "▲▼",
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

/**
 * Управление слотами быстрого набора (`2..9`) в сервисном меню `*#9999#`.
 */
@Composable
fun SpeedDialManagerLcdContent(
    screen: ShellScreen.SpeedDialManager,
    speedDialAssignments: Map<Char, SpeedDialEntry>,
    onSlotTap: (Int) -> Unit,
    onActionClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val digits = SpeedDialStore.ALLOWED_DIGITS
    val safeIndex = screen.selectedSlotIndex.coerceIn(0, digits.lastIndex)
    val selectedDigit = digits[safeIndex]
    val selectedOccupied = speedDialAssignments.containsKey(selectedDigit)

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = screen.statusNotice ?: "БЫСТРЫЙ НАБОР (2–9)",
            color = NokiaColors.LcdInkSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 3.dp)
        )

        NokiaLcdLazyList(
            itemCount = digits.size,
            selectedIndex = safeIndex,
            modifier = Modifier.weight(1f)
        ) { idx ->
            val digit = digits[idx]
            val entry = speedDialAssignments[digit]
            val active = idx == safeIndex
            val rowText = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary
            val label = entry?.name ?: "(пусто)"

            NokiaLcdSelectableRow(
                active = active,
                onClick = { onSlotTap(idx) }
            ) {
                Text(
                    text = "$digit:",
                    color = rowText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.width(24.dp)
                )
                Text(
                    text = label,
                    color = rowText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        LcdSoftBar(
            leftLabel = if (selectedOccupied) "Очистить" else "Назначить",
            onLeftClick = onActionClick,
            centerLabel = "${safeIndex + 1}/${digits.size}",
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Выбор контакта из телефонной книги для назначения на слот быстрого набора.
 */
@Composable
fun SpeedDialContactPickerLcdContent(
    digit: Char,
    contactsState: ContactsLoadState,
    selectedContactIndex: Int,
    onPickContact: (Int) -> Unit,
    onConfirmClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contacts = (contactsState as? ContactsLoadState.Loaded)?.contacts.orEmpty()
    if (contacts.isEmpty()) {
        Column(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Нет контактов для выбора",
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
            LcdSoftBar(
                leftLabel = "",
                onLeftClick = null,
                rightLabel = "Назад",
                onRightClick = onBackClick
            )
        }
        return
    }

    val safeIndex = selectedContactIndex.coerceIn(0, contacts.lastIndex)

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = "КЛАВИША [$digit]: КОНТАКТ",
            color = NokiaColors.LcdInkSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 3.dp)
        )

        NokiaLcdLazyList(
            itemCount = contacts.size,
            selectedIndex = safeIndex,
            modifier = Modifier.weight(1f)
        ) { idx ->
            val contact = contacts[idx]
            val active = idx == safeIndex
            val rowText = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary

            NokiaLcdSelectableRow(
                active = active,
                onClick = { onPickContact(idx) }
            ) {
                Text(
                    text = contact.name,
                    color = rowText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        LcdSoftBar(
            leftLabel = "Выбрать",
            onLeftClick = onConfirmClick,
            centerLabel = "${safeIndex + 1}/${contacts.size}",
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Крупная высококонтрастная форма добавления контакта с поддержкой системной клавиатуры (кириллица и казахские буквы).
 */
@Composable
fun AddContactOverlay(
    screen: ShellScreen.AddContactForm,
    onSaveClick: (name: String, phone: String) -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    val nameFocusRequester = remember { FocusRequester() }
    val phoneFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        nameFocusRequester.requestFocus()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NokiaColors.LcdBackground)
            .windowInsetsPadding(
                WindowInsets.displayCutout
                    .union(WindowInsets.statusBars)
                    .union(WindowInsets.navigationBars)
            )
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "НОВЫЙ КОНТАКТ",
            color = NokiaColors.LcdInkPrimary,
            fontFamily = FontFamily.Monospace,
            fontSize = 20.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp
        )

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            enabled = !screen.isSaving,
            singleLine = true,
            label = {
                Text(
                    text = "Имя (Алия, Внук...)",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            textStyle = TextStyle(
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { phoneFocusRequester.requestFocus() }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NokiaColors.LcdInkPrimary,
                unfocusedBorderColor = NokiaColors.LcdInkSecondary,
                focusedTextColor = NokiaColors.LcdInkPrimary,
                unfocusedTextColor = NokiaColors.LcdInkPrimary,
                cursorColor = NokiaColors.LcdInkPrimary,
                focusedLabelColor = NokiaColors.LcdInkPrimary,
                unfocusedLabelColor = NokiaColors.LcdInkSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(nameFocusRequester)
        )

        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            enabled = !screen.isSaving,
            singleLine = true,
            label = {
                Text(
                    text = "Телефон (+7 701... или 8...)",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            textStyle = TextStyle(
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (!screen.isSaving) {
                        onSaveClick(name, phone)
                    }
                }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = NokiaColors.LcdInkPrimary,
                unfocusedBorderColor = NokiaColors.LcdInkSecondary,
                focusedTextColor = NokiaColors.LcdInkPrimary,
                unfocusedTextColor = NokiaColors.LcdInkPrimary,
                cursorColor = NokiaColors.LcdInkPrimary,
                focusedLabelColor = NokiaColors.LcdInkPrimary,
                unfocusedLabelColor = NokiaColors.LcdInkSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(phoneFocusRequester)
        )

        if (!screen.errorMessage.isNullOrBlank()) {
            Text(
                text = screen.errorMessage,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NokiaColors.LcdSoftBarBg)
                    .border(2.dp, NokiaColors.LcdInkPrimary, RoundedCornerShape(10.dp))
                    .clickable(enabled = !screen.isSaving, onClick = onCancelClick),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Отмена",
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NokiaColors.LcdInkPrimary)
                    .border(2.dp, NokiaColors.LcdInkPrimary, RoundedCornerShape(10.dp))
                    .clickable(enabled = !screen.isSaving) { onSaveClick(name, phone) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (screen.isSaving) "Сохранение..." else "Сохранить",
                    color = NokiaColors.LcdBackground,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}
