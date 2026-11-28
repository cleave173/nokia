package kz.nokia.shell.alarm

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

data class AlarmConfig(
    val hour: Int = 7,
    val minute: Int = 30,
    val enabled: Boolean = false
)

interface AlarmScheduler {
    fun sync(config: AlarmConfig)
    fun scheduleNext(config: AlarmConfig)
    fun cancel()

    object NoOp : AlarmScheduler {
        override fun sync(config: AlarmConfig) = Unit
        override fun scheduleNext(config: AlarmConfig) = Unit
        override fun cancel() = Unit
    }
}

/**
 * Чистые вычисления времени будильника (с учётом перехода на завтра, если время сегодня уже прошло).
 */
object AlarmTimeCalculator {

    fun nextTriggerMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zoneId)
        var candidate = now
            .withHour(safeHour)
            .withMinute(safeMinute)
            .withSecond(0)
            .withNano(0)

        if (!candidate.isAfter(now)) {
            candidate = candidate.plusDays(1)
        }
        return candidate.atZone(zoneId).toInstant().toEpochMilli()
    }

    fun formatAlarmTime(hour: Int, minute: Int): String =
        "%02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun stepHour(hour: Int, delta: Int): Int =
        ((hour + delta) % 24 + 24) % 24

    fun stepMinute(minute: Int, deltaStepsOfFive: Int): Int =
        ((minute + deltaStepsOfFive * 5) % 60 + 60) % 60
}
