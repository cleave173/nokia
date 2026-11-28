package kz.nokia.shell.system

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
    val dateFormatted: String = "Пн, 01.01.2026"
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
 * Форматирует локальные дату и время в эталонном 24-часовом русском формате LCD (`Сб, 28.11.2026`).
 */
fun formatClockState(dateTime: LocalDateTime): ClockState {
    val weekday = when (dateTime.dayOfWeek) {
        DayOfWeek.MONDAY -> "Пн"
        DayOfWeek.TUESDAY -> "Вт"
        DayOfWeek.WEDNESDAY -> "Ср"
        DayOfWeek.THURSDAY -> "Чт"
        DayOfWeek.FRIDAY -> "Пт"
        DayOfWeek.SATURDAY -> "Сб"
        DayOfWeek.SUNDAY -> "Вс"
    }
    return ClockState(
        timeFormatted = dateTime.format(TIME_FORMATTER),
        dateFormatted = "$weekday, ${dateTime.format(DATE_FORMATTER)}"
    )
}
