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
        SmsLoadState.Loading -> LcdSimpleStatusScreen(
            header = "СООБЩЕНИЯ",
            message = "Загрузка SMS...",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )

        SmsLoadState.PermissionDenied -> LcdSimpleStatusScreen(
            header = "СООБЩЕНИЯ",
            message = "Нет доступа к SMS",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )

        is SmsLoadState.Loaded -> {
            val messages = smsState.messages
            if (messages.isEmpty()) {
                LcdSimpleStatusScreen(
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
        LcdSimpleStatusScreen(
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
 * Встроенный просмотрщик фотографий из `MediaStore.Images` (`◀▶` листать, `ОК` крупнее/обычный).
 */
@Composable
fun PhotosGalleryLcdContent(
    photosState: PhotosLoadState,
    selectedIndex: Int,
    isFullscreen: Boolean,
    getCachedBitmap: (String) -> Bitmap? = { null },
    loadBitmap: suspend (String) -> Bitmap?,
    onToggleFullscreen: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (photosState) {
        PhotosLoadState.Loading -> LcdSimpleStatusScreen(
            header = "ФОТОГРАФИИ",
            message = "Загрузка фото...",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )

        PhotosLoadState.PermissionDenied -> LcdSimpleStatusScreen(
            header = "ФОТОГРАФИИ",
            message = "Нет доступа к фото",
            rightLabel = "Назад",
            onRightClick = onBackClick,
            modifier = modifier
        )

        is PhotosLoadState.Loaded -> {
            val photos = photosState.photos
            if (photos.isEmpty()) {
                LcdSimpleStatusScreen(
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

@Composable
private fun LcdSimpleStatusScreen(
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

/**
 * Настоящий полноэкранный просмотрщик фотографий поверх корпуса телефона с кэшем LruCache и свайпами.
 */
@Composable
fun FullscreenPhotoViewer(
    photosState: PhotosLoadState,
    selectedIndex: Int,
    getCachedBitmap: (String) -> Bitmap? = { null },
    loadBitmap: suspend (String) -> Bitmap?,
    onPrevClick: () -> Unit,
    onNextClick: () -> Unit,
    onExitClick: () -> Unit,
    modifier: Modifier = Modifier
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
