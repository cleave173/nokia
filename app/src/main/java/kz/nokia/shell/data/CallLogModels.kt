package kz.nokia.shell.data

import android.provider.CallLog
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class CallLogDirection(val symbol: String) {
    INCOMING("↙"),
    OUTGOING("↗"),
    MISSED("✕"),
    REJECTED("✕")
}

data class CallLogEntry(
    val id: Long,
    val rawNumber: String,
    val displayName: String,
    val formattedNumber: String,
    val direction: CallLogDirection,
    val timestampMs: Long,
    val formattedTime: String
)

sealed interface CallLogLoadState {
    data object Loading : CallLogLoadState
    data object PermissionDenied : CallLogLoadState
    data class Loaded(val entries: List<CallLogEntry>) : CallLogLoadState
}

/**
 * Чистые функции преобразования и форматирования записей системного журнала вызовов.
 */
object CallLogFormatter {

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
    private val SHORT_DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM")

    fun mapCallLogType(callType: Int): CallLogDirection = when (callType) {
        CallLog.Calls.INCOMING_TYPE -> CallLogDirection.INCOMING
        CallLog.Calls.OUTGOING_TYPE -> CallLogDirection.OUTGOING
        CallLog.Calls.MISSED_TYPE -> CallLogDirection.MISSED
        CallLog.Calls.REJECTED_TYPE,
        CallLog.Calls.BLOCKED_TYPE -> CallLogDirection.REJECTED
        else -> CallLogDirection.INCOMING
    }

    fun formatCallLogTimestamp(
        timestampMs: Long,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        if (timestampMs <= 0L) return ""
        val entryDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestampMs), zoneId)
        val entryDate = entryDateTime.toLocalDate()
        val today = now.toLocalDate()

        return when {
            entryDate == today -> entryDateTime.format(TIME_FORMAT)
            entryDate == today.minusDays(1) -> "Вчера"
            else -> entryDateTime.format(SHORT_DATE_FORMAT)
        }
    }

    fun buildCallLogEntry(
        id: Long,
        rawNumber: String,
        cachedName: String?,
        resolvedContactName: String?,
        callType: Int,
        timestampMs: Long,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): CallLogEntry {
        val cleanNumber = rawNumber.trim()
        val formatted = KazakhstanPhoneUtils.formatForLcd(cleanNumber)
        val displayName = resolvedContactName?.trim()?.takeIf { it.isNotEmpty() }
            ?: cachedName?.trim()?.takeIf { it.isNotEmpty() }
            ?: formatted.ifEmpty { "Скрытый номер" }

        return CallLogEntry(
            id = id,
            rawNumber = cleanNumber,
            displayName = displayName,
            formattedNumber = formatted,
            direction = mapCallLogType(callType),
            timestampMs = timestampMs,
            formattedTime = formatCallLogTimestamp(timestampMs, now, zoneId)
        )
    }
}
