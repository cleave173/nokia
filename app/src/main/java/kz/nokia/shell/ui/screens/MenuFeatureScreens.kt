package kz.nokia.shell.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kz.nokia.shell.alarm.AlarmConfig
import kz.nokia.shell.alarm.AlarmTimeCalculator
import kz.nokia.shell.data.PhotosLoadState
import kz.nokia.shell.data.SmsLoadState
import kz.nokia.shell.shell.SoundSettingItem
import kz.nokia.shell.system.VolumeChannel
import kz.nokia.shell.system.VolumeState
import kz.nokia.shell.system.volumeSegmentsFor
import kz.nokia.shell.ui.theme.NokiaColors

/**
 * Список входящих SMS на LCD: 4 строки (отправитель + время), инверсия активной строки.
 */
@Composable
fun MessagesListLcdContent(
    smsState: SmsLoadState,
    selectedIndex: Int,
    onOpenMessage: (Int) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (smsState) {
        SmsLoadState.Loading -> LcdNoticeScreen(
            header = "СООБЩЕНИЯ",
            message = "Загрузка SMS...",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )

        SmsLoadState.PermissionDenied -> LcdNoticeScreen(
            header = "СООБЩЕНИЯ",
            message = "Нет доступа к SMS",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )

        is SmsLoadState.Loaded -> {
            val messages = smsState.messages
            if (messages.isEmpty()) {
                LcdNoticeScreen(
                    header = "СООБЩЕНИЯ",
                    message = "Сообщений нет",
                    rightLabel = "Назад",
                    onRightClick = onBackClick,
                    modifier = modifier
                )
                return
            }

            val safeIndex = selectedIndex.coerceIn(0, messages.lastIndex)

            Column(modifier = modifier.fillMaxSize()) {
                NokiaLcdLazyList(
                    itemCount = messages.size,
                    selectedIndex = safeIndex,
                    modifier = Modifier.weight(1f)
                ) { idx ->
                    val item = messages[idx]
                    val active = idx == safeIndex
                    val rowText = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary

                    NokiaLcdSelectableRow(
                        active = active,
                        onClick = { onOpenMessage(idx) },
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = item.senderName,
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
                            text = item.formattedTime,
                            color = rowText.copy(alpha = 0.85f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                LcdSoftBar(
                    leftLabel = "Читать",
                    onLeftClick = { onOpenMessage(safeIndex) },
                    centerLabel = "${safeIndex + 1}/${messages.size}",
                    rightLabel = "Назад",
                    onRightClick = onBackClick
                )
            }
        }
    }
}

/**
 * Просмотр одного SMS крупным шрифтом с прокруткой ▲/▼ и звонком цифровому отправителю.
 */
@Composable
fun MessageDetailLcdContent(
    smsState: SmsLoadState,
    messageId: Long,
    scrollRequestSeq: Int,
    scrollDirection: Int,
    onCallSenderClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = (smsState as? SmsLoadState.Loaded)?.messages?.firstOrNull { it.id == messageId }
    if (item == null) {
        LcdNoticeScreen(
            header = "СООБЩЕНИЕ",
            message = "Сообщение не найдено",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )
        return
    }

    val scrollState = rememberScrollState()
    NokiaDpScrollEffect(
        scrollState = scrollState,
        scrollRequestSeq = scrollRequestSeq,
        scrollDirection = scrollDirection
    )

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.senderName,
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                )
                Text(
                    text = item.formattedTime,
                    color = NokiaColors.LcdInkSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            HorizontalDivider(
                thickness = 1.dp,
                color = NokiaColors.LcdDivider
            )
            Spacer(modifier = Modifier.height(5.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
            ) {
                Text(
                    text = item.body,
                    color = NokiaColors.LcdInkPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 20.sp
                )
            }
        }

        LcdSoftBar(
            leftLabel = if (item.isNumericSender) "Позвонить" else "",
            onLeftClick = if (item.isNumericSender) onCallSenderClick else null,
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Экран фонарика строго в стиле `nokia-b1-final.html`.
 */
@Composable
fun FlashlightLcdContent(
    isFlashlightOn: Boolean,
    isAvailable: Boolean,
    onToggleClick: () -> Unit,
    onBackClick: () -> Unit,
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
                text = "ФОНАРИК",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = when {
                    !isAvailable -> "Вспышка недоступна"
                    isFlashlightOn -> "Фонарик: ВКЛ"
                    else -> "Фонарик: ВЫКЛ"
                },
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )
            if (isAvailable) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "ОК — переключить",
                    color = NokiaColors.LcdInkSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        LcdSoftBar(
            leftLabel = if (isAvailable) "ОК" else "",
            onLeftClick = if (isAvailable) onToggleClick else null,
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Экран настройки ежедневного будильника (`◀▶` часы, `▲▼` минуты, `ОК` вкл/выкл).
 */
@Composable
fun AlarmSetupLcdContent(
    config: AlarmConfig,
    onToggleClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timeText = AlarmTimeCalculator.formatAlarmTime(config.hour, config.minute)
    val statusText = if (config.enabled) "Ежедневно (ВКЛ)" else "Выключен"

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
                text = "БУДИЛЬНИК",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = timeText,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                maxLines = 1
            )
            Text(
                text = statusText,
                color = NokiaColors.LcdInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "◀▶ часы  ▲▼ мин",
                color = NokiaColors.LcdInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        LcdSoftBar(
            leftLabel = if (config.enabled) "Выкл" else "Вкл",
            onLeftClick = onToggleClick,
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

/**
 * Экран настройки звука: громкость звонка, разговора, уведомлений и вибросигналы («Меню → 8. Звук»).
 */
@Composable
fun VolumeSetupLcdContent(
    selectedIndex: Int,
    volumeState: VolumeState,
    onSelectSetting: (Int) -> Unit,
    onAdjustVolume: (VolumeChannel, Int) -> Unit,
    onPrimaryActionClick: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val items = SoundSettingItem.entries
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val activeItem = items[safeIndex]
    val leftActionLabel = when (activeItem) {
        SoundSettingItem.VIBRATE_CALL,
        SoundSettingItem.VIBRATE_NOTIFICATION -> "Изменить"
        else -> "Громче"
    }

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = "ЗВУК",
            color = NokiaColors.LcdInkSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.8.sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            textAlign = TextAlign.Center
        )

        NokiaLcdLazyList(
            itemCount = items.size,
            selectedIndex = safeIndex,
            modifier = Modifier.weight(1f)
        ) { idx ->
            val item = items[idx]
            val active = idx == safeIndex
            when (item) {
                SoundSettingItem.RING_VOLUME -> VolumeChannelRow(
                    title = item.title,
                    valueLabel = if (volumeState.isRingSilent) "ТИХО" else "${volumeState.ringLevel}/${volumeState.ringMax}",
                    level = if (volumeState.isRingSilent) 0 else volumeState.ringLevel,
                    max = volumeState.ringMax,
                    active = active,
                    onSelect = { onSelectSetting(idx) },
                    onDecrease = { onAdjustVolume(VolumeChannel.RING, -1) },
                    onIncrease = { onAdjustVolume(VolumeChannel.RING, +1) }
                )

                SoundSettingItem.CALL_VOLUME -> VolumeChannelRow(
                    title = item.title,
                    valueLabel = "${volumeState.callLevel}/${volumeState.callMax}",
                    level = volumeState.callLevel,
                    max = volumeState.callMax,
                    active = active,
                    onSelect = { onSelectSetting(idx) },
                    onDecrease = { onAdjustVolume(VolumeChannel.CALL, -1) },
                    onIncrease = { onAdjustVolume(VolumeChannel.CALL, +1) }
                )

                SoundSettingItem.NOTIFICATION_VOLUME -> VolumeChannelRow(
                    title = item.title,
                    valueLabel = if (volumeState.isNotificationSilent) {
                        "ТИХО"
                    } else {
                        "${volumeState.notificationLevel}/${volumeState.notificationMax}"
                    },
                    level = if (volumeState.isNotificationSilent) 0 else volumeState.notificationLevel,
                    max = volumeState.notificationMax,
                    active = active,
                    onSelect = { onSelectSetting(idx) },
                    onDecrease = { onAdjustVolume(VolumeChannel.NOTIFICATION, -1) },
                    onIncrease = { onAdjustVolume(VolumeChannel.NOTIFICATION, +1) }
                )

                SoundSettingItem.VIBRATE_CALL -> VolumeToggleRow(
                    title = item.title,
                    enabled = volumeState.vibrateOnCall,
                    active = active,
                    onSelect = { onSelectSetting(idx) }
                )

                SoundSettingItem.VIBRATE_NOTIFICATION -> VolumeToggleRow(
                    title = item.title,
                    enabled = volumeState.vibrateOnNotification,
                    active = active,
                    onSelect = { onSelectSetting(idx) }
                )
            }
        }

        Text(
            text = "▲▼ выбор  ◀▶ уровень/вкл",
            color = NokiaColors.LcdInkSecondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 1.dp),
            textAlign = TextAlign.Center
        )

        LcdSoftBar(
            leftLabel = leftActionLabel,
            onLeftClick = onPrimaryActionClick,
            centerLabel = "${safeIndex + 1}/${items.size}",
            rightLabel = "Назад",
            onRightClick = onBackClick
        )
    }
}

@Composable
private fun VolumeToggleRow(
    title: String,
    enabled: Boolean,
    active: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryInk = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary
    val stateInk = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkSecondary

    NokiaLcdSelectableRow(
        active = active,
        onClick = onSelect,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
    ) {
        Text(
            text = title,
            color = primaryInk,
            fontFamily = FontFamily.Monospace,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            text = if (enabled) "ВКЛ" else "ВЫКЛ",
            color = stateInk,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
    }
}

@Composable
private fun VolumeChannelRow(
    title: String,
    valueLabel: String,
    level: Int,
    max: Int,
    active: Boolean,
    onSelect: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalSegments = 7
    val filledSegments = volumeSegmentsFor(level = level, max = max, totalSegments = totalSegments)
    val rowBg = if (active) NokiaColors.LcdInkPrimary else Color.Transparent
    val primaryInk = if (active) NokiaColors.LcdBackground else NokiaColors.LcdInkPrimary
    val secondaryInk = if (active) NokiaColors.LcdBackground.copy(alpha = 0.85f) else NokiaColors.LcdInkSecondary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(rowBg)
            .clickable(onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = primaryInk,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = valueLabel,
                color = secondaryInk,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VolumeStepButton(
                label = "−",
                inkColor = primaryInk,
                onClick = onDecrease
            )
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (segment in 1..totalSegments) {
                    val filled = segment <= filledSegments
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(10.dp)
                            .border(1.dp, primaryInk, RoundedCornerShape(1.dp))
                            .background(
                                if (filled) primaryInk else Color.Transparent,
                                RoundedCornerShape(1.dp)
                            )
                    )
                }
            }
            VolumeStepButton(
                label = "+",
                inkColor = primaryInk,
                onClick = onIncrease
            )
        }
    }
}

@Composable
private fun VolumeStepButton(
    label: String,
    inkColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(28.dp)
            .height(22.dp)
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, inkColor.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = inkColor,
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
    }
}

/**
 * Встроенный просмотрщик фотографий из `MediaStore.Images` (`◀▶` листать, `ОК` крупнее/обычный).
 */
@Composable
fun PhotosGalleryLcdContent(
    photosState: PhotosLoadState,
    selectedIndex: Int,
    isFullscreen: Boolean,
    loadBitmap: suspend (String) -> Bitmap?,
    onToggleFullscreen: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    getCachedBitmap: (String) -> Bitmap? = { null }
) {
    when (photosState) {
        PhotosLoadState.Loading -> LcdNoticeScreen(
            header = "ФОТОГРАФИИ",
            message = "Загрузка фото...",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )

        PhotosLoadState.PermissionDenied -> LcdNoticeScreen(
            header = "ФОТОГРАФИИ",
            message = "Нет доступа к фото",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )

        is PhotosLoadState.Loaded -> {
            val photos = photosState.photos
            if (photos.isEmpty()) {
                LcdNoticeScreen(
                    header = "ФОТОГРАФИИ",
                    message = "Нет фотографий",
                    rightLabel = "Назад",
                    onRightClick = onBackClick,
                    modifier = modifier
                )
                return
            }

            val safeIndex = selectedIndex.coerceIn(0, photos.lastIndex)
            val currentPhoto = photos[safeIndex]
            var bitmap by remember(currentPhoto.uriString) {
                mutableStateOf(getCachedBitmap(currentPhoto.uriString))
            }
            var loadedUri by remember(currentPhoto.uriString) {
                mutableStateOf(if (bitmap != null) currentPhoto.uriString else null)
            }

            LaunchedEffect(currentPhoto.uriString) {
                if (bitmap == null) {
                    bitmap = loadBitmap(currentPhoto.uriString)
                }
                loadedUri = currentPhoto.uriString
            }

            Column(modifier = modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = if (isFullscreen) 4.dp else 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!isFullscreen) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ФОТО ${safeIndex + 1}/${photos.size}",
                                color = NokiaColors.LcdInkSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = currentPhoto.formattedDate,
                                color = NokiaColors.LcdInkSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(NokiaColors.LcdInkPrimary.copy(alpha = 0.08f))
                            .clickable(onClick = onToggleFullscreen),
                        contentAlignment = Alignment.Center
                    ) {
                        val currentBitmap = bitmap
                        when {
                            currentBitmap != null -> {
                                Image(
                                    bitmap = currentBitmap.asImageBitmap(),
                                    contentDescription = "Фото ${safeIndex + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            loadedUri != currentPhoto.uriString -> {
                                Text(
                                    text = "Загрузка...",
                                    color = NokiaColors.LcdInkSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            else -> {
                                Text(
                                    text = "Не удалось открыть фото",
                                    color = NokiaColors.LcdInkSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    if (!isFullscreen) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "◀▶ листать  ОК — во весь экран",
                            color = NokiaColors.LcdInkSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                LcdSoftBar(
                    leftLabel = if (isFullscreen) "Обычный" else "Крупнее",
                    onLeftClick = onToggleFullscreen,
                    rightLabel = "Назад",
                    onRightClick = onBackClick
                )
            }
        }
    }
}

/**
 * Настоящий полноэкранный просмотрщик фотографий поверх корпуса телефона с кэшем LruCache и свайпами.
 */
@Composable
fun FullscreenPhotoViewer(
    photosState: PhotosLoadState,
    selectedIndex: Int,
    loadBitmap: suspend (String) -> Bitmap?,
    onPrevClick: () -> Unit,
    onNextClick: () -> Unit,
    onExitClick: () -> Unit,
    modifier: Modifier = Modifier,
    getCachedBitmap: (String) -> Bitmap? = { null }
) {
    val photos = (photosState as? PhotosLoadState.Loaded)?.photos.orEmpty()
    if (photos.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .windowInsetsPadding(
                    WindowInsets.displayCutout
                        .union(WindowInsets.statusBars)
                        .union(WindowInsets.navigationBars)
                )
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Нет фотографий",
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(16.dp))
                FullscreenActionButton(
                    label = "Назад",
                    onClick = onExitClick,
                    modifier = Modifier.width(160.dp)
                )
            }
        }
        return
    }

    val safeIndex = selectedIndex.coerceIn(0, photos.lastIndex)
    val currentPhoto = photos[safeIndex]
    var bitmap by remember(currentPhoto.uriString) {
        mutableStateOf(getCachedBitmap(currentPhoto.uriString))
    }
    var loadedUri by remember(currentPhoto.uriString) {
        mutableStateOf(if (bitmap != null) currentPhoto.uriString else null)
    }

    LaunchedEffect(currentPhoto.uriString) {
        if (bitmap == null) {
            bitmap = loadBitmap(currentPhoto.uriString)
        }
        loadedUri = currentPhoto.uriString
    }

    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    var dragAccumulatedPx by remember(safeIndex) { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF090B0E))
            .windowInsetsPadding(
                WindowInsets.displayCutout
                    .union(WindowInsets.statusBars)
                    .union(WindowInsets.navigationBars)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ФОТО ${safeIndex + 1}/${photos.size}",
                color = Color.White,
                fontFamily = FontFamily.Monospace,
                fontSize = 15.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = currentPhoto.formattedDate,
                color = Color(0xFFD0D8E0),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(safeIndex, photos.size) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccumulatedPx = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragAccumulatedPx += dragAmount
                        },
                        onDragEnd = {
                            if (dragAccumulatedPx > swipeThresholdPx) {
                                onPrevClick()
                            } else if (dragAccumulatedPx < -swipeThresholdPx) {
                                onNextClick()
                            }
                            dragAccumulatedPx = 0f
                        },
                        onDragCancel = { dragAccumulatedPx = 0f }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val currentBitmap = bitmap
            when {
                currentBitmap != null -> {
                    Image(
                        bitmap = currentBitmap.asImageBitmap(),
                        contentDescription = "Фото ${safeIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                loadedUri != currentPhoto.uriString -> {
                    Text(
                        text = "Загрузка...",
                        color = Color(0xFFD0D8E0),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                else -> {
                    Text(
                        text = "Не удалось открыть фото",
                        color = Color(0xFFD0D8E0),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FullscreenActionButton(
                label = "◀",
                onClick = onPrevClick,
                modifier = Modifier.weight(1f)
            )
            FullscreenActionButton(
                label = "Назад",
                onClick = onExitClick,
                modifier = Modifier.weight(1.3f)
            )
            FullscreenActionButton(
                label = "▶",
                onClick = onNextClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FullscreenActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1F2733))
            .border(1.5.dp, Color(0xFF475569), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontFamily = FontFamily.Monospace,
            fontSize = 17.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
    }
}
