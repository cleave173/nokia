package kz.nokia.shell.system

import android.telephony.ServiceState
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class BatteryState(
    val percent: Int = 100,
    val isCharging: Boolean = false
)

data class NetworkState(
    val operatorName: String = "Нет сети",
    val signalBars: Int = 0,
    val hasSim: Boolean = false
)

data class ClockState(
    val timeFormatted: String = "00:00",
    val weekdayFormatted: String = "Понедельник",
    val dateFormatted: String = "01.01.2026"
)

/**
 * Вычисляет число заполненных сегментов (0..5) крупной батареи Nokia по проценту заряда.
 */
fun batterySegmentsForPercent(percent: Int): Int {
    val clamped = percent.coerceIn(0, 100)
    return when {
        clamped <= 0 -> 0
        clamped <= 20 -> 1
        clamped <= 40 -> 2
        clamped <= 60 -> 3
        clamped <= 80 -> 4
        else -> 5
    }
}

private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/**
 * Форматирует локальные время, полный день недели и дату в русском 24-часовом формате LCD (`Суббота`, `28.11.2026`).
 */
fun formatClockState(dateTime: LocalDateTime): ClockState {
    val weekday = when (dateTime.dayOfWeek) {
        DayOfWeek.MONDAY -> "Понедельник"
        DayOfWeek.TUESDAY -> "Вторник"
        DayOfWeek.WEDNESDAY -> "Среда"
        DayOfWeek.THURSDAY -> "Четверг"
        DayOfWeek.FRIDAY -> "Пятница"
        DayOfWeek.SATURDAY -> "Суббота"
        DayOfWeek.SUNDAY -> "Воскресенье"
    }
    return ClockState(
        timeFormatted = dateTime.format(TIME_FORMATTER),
        weekdayFormatted = weekday,
        dateFormatted = dateTime.format(DATE_FORMATTER)
    )
}

/**
 * Чистые правила вычисления состояния сети по `ServiceState` и GSM ASU.
 */
object TelephonySignalMapper {

    fun mapGsmAsuToBars(asu: Int): Int = when {
        asu <= 0 || asu == 99 -> 0
        asu <= 5 -> 1
        asu <= 11 -> 2
        asu <= 17 -> 3
        else -> 4
    }

    fun resolveNetworkState(
        serviceState: Int?,
        rawOperatorName: String?,
        signalBars: Int,
        hasSim: Boolean
    ): NetworkState {
        return when (serviceState) {
            ServiceState.STATE_OUT_OF_SERVICE,
            ServiceState.STATE_POWER_OFF -> NetworkState(
                operatorName = "Нет сети",
                signalBars = 0,
                hasSim = hasSim
            )

            ServiceState.STATE_EMERGENCY_ONLY -> NetworkState(
                operatorName = "Экстр.",
                signalBars = 0,
                hasSim = hasSim
            )

            else -> NetworkState(
                operatorName = KazakhstanPhoneUtils.formatOperatorName(rawOperatorName),
                signalBars = signalBars.coerceIn(0, 4),
                hasSim = hasSim
            )
        }
    }
}
