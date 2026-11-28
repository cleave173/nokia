package kz.nokia.shell.data

import kz.nokia.shell.phone.KazakhstanPhoneUtils
import java.time.LocalDateTime
import java.time.ZoneId

data class SmsItem(
    val id: Long,
    val rawAddress: String,
    val senderName: String,
    val formattedAddress: String,
    val body: String,
    val timestampMs: Long,
    val formattedTime: String,
    val isNumericSender: Boolean
)

sealed interface SmsLoadState {
    data object Loading : SmsLoadState
    data object PermissionDenied : SmsLoadState
    data class Loaded(val messages: List<SmsItem>) : SmsLoadState
}

/**
 * Чистые функции обработки входящих SMS: определение числового отправителя,
 * сопоставление с контактами РК (`+7`/`8`) и сохранение буквенных отправителей (`Kaspi.kz`, `Beeline`, `1414`).
 */
object SmsProcessor {

    fun isNumericSender(rawAddress: String): Boolean {
        val trimmed = rawAddress.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isLetter() }) return false
        return KazakhstanPhoneUtils.extractDigits(trimmed).length >= 3
    }

    fun buildSmsItem(
        id: Long,
        rawAddress: String,
        body: String,
        timestampMs: Long,
        contacts: List<ContactItem>,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SmsItem {
        val cleanAddress = rawAddress.trim()
        val numeric = isNumericSender(cleanAddress)
        val matchedName = if (numeric) {
            ContactsProcessor.findContactNameByNumber(contacts, cleanAddress)
        } else {
            null
        }
        val formattedAddress = if (numeric) {
            KazakhstanPhoneUtils.formatForLcd(cleanAddress)
        } else {
            cleanAddress
        }
        val senderName = matchedName?.takeIf { it.isNotBlank() }
            ?: formattedAddress.ifBlank { "Неизвестный" }

        return SmsItem(
            id = id,
            rawAddress = cleanAddress,
            senderName = senderName,
            formattedAddress = formattedAddress,
            body = body,
            timestampMs = timestampMs,
            formattedTime = CallLogFormatter.formatCallLogTimestamp(timestampMs, now, zoneId),
            isNumericSender = numeric
        )
    }
}
