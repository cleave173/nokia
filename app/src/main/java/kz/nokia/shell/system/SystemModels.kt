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

data class SimSlotSignalState(
    val slotNumber: Int,
    val operatorName: String,
    val signalBars: Int,
    val inService: Boolean = true
)

data class NetworkState(
    val operatorName: String = "Нет сети",
    val signalBars: Int = 0,
    val hasSim: Boolean = false,
    val simSlots: List<SimSlotSignalState> = emptyList()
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

    fun resolveSimSlotState(
        slotNumber: Int,
        serviceState: Int?,
        rawOperatorName: String?,
        signalBars: Int
    ): SimSlotSignalState {
        return when (serviceState) {
            ServiceState.STATE_OUT_OF_SERVICE,
            ServiceState.STATE_POWER_OFF -> SimSlotSignalState(
                slotNumber = slotNumber,
                operatorName = "Нет сети",
                signalBars = 0,
                inService = false
            )

            ServiceState.STATE_EMERGENCY_ONLY -> SimSlotSignalState(
                slotNumber = slotNumber,
                operatorName = "Экстр.",
                signalBars = 0,
                inService = false
            )

            else -> SimSlotSignalState(
                slotNumber = slotNumber,
                operatorName = KazakhstanPhoneUtils.formatOperatorName(rawOperatorName),
                signalBars = signalBars.coerceIn(0, 4),
                inService = true
            )
        }
    }

    fun resolveDualSimNetworkState(
        slots: List<SimSlotSignalState>,
        primarySlotNumber: Int? = null
    ): NetworkState {
        if (slots.isEmpty()) return NetworkState()
        val sortedSlots = slots.sortedBy { it.slotNumber }.take(2)
        val primary = sortedSlots.firstOrNull { it.slotNumber == primarySlotNumber } ?: sortedSlots.first()

        val seenLower = mutableSetOf<String>()
        val uniqueValidNames = buildList {
            sortedSlots.forEach { slot ->
                if (!slot.inService) return@forEach
                val clean = slot.operatorName.trim()
                val ignored = clean.isEmpty() ||
                    clean.equals("Нет сети", ignoreCase = true) ||
                    clean.equals("Экстр.", ignoreCase = true) ||
                    clean.equals("Поиск...", ignoreCase = true)
                if (!ignored && seenLower.add(clean.lowercase())) {
                    add(clean)
                }
            }
        }

        val combinedName = when {
            uniqueValidNames.isNotEmpty() -> uniqueValidNames.joinToString("/")
            sortedSlots.any { it.operatorName.equals("Экстр.", ignoreCase = true) } -> "Экстр."
            else -> "Нет сети"
        }

        return NetworkState(
            operatorName = combinedName,
            signalBars = primary.signalBars,
            hasSim = true,
            simSlots = sortedSlots
        )
    }

    fun resolveNetworkState(
        serviceState: Int?,
        rawOperatorName: String?,
        signalBars: Int,
        hasSim: Boolean
    ): NetworkState {
        val resolved = resolveSimSlotState(
            slotNumber = 1,
            serviceState = serviceState,
            rawOperatorName = rawOperatorName,
            signalBars = signalBars
        )
        return NetworkState(
            operatorName = resolved.operatorName,
            signalBars = resolved.signalBars,
            hasSim = hasSim
        )
    }
}
