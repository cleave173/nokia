package kz.nokia.shell.alarm

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class AlarmTimeCalculatorTest {

    private val zone = ZoneId.of("Asia/Almaty")

    @Test
    fun `schedules same day when target time is in the future`() {
        val nowMs = LocalDateTime.of(2026, 11, 28, 6, 45).atZone(zone).toInstant().toEpochMilli()
        val triggerMs = AlarmTimeCalculator.nextTriggerMillis(7, 30, nowMs, zone)
        val trigger = LocalDateTime.ofInstant(Instant.ofEpochMilli(triggerMs), zone)

        assertEquals(LocalDateTime.of(2026, 11, 28, 7, 30, 0), trigger)
    }

    @Test
    fun `schedules next day when target time already passed or equals now`() {
        val passedMs = LocalDateTime.of(2026, 11, 28, 8, 15).atZone(zone).toInstant().toEpochMilli()
        val triggerAfter = LocalDateTime.ofInstant(
            Instant.ofEpochMilli(AlarmTimeCalculator.nextTriggerMillis(7, 30, passedMs, zone)),
            zone
        )
        assertEquals(LocalDateTime.of(2026, 11, 29, 7, 30, 0), triggerAfter)

        val exactMs = LocalDateTime.of(2026, 11, 28, 7, 30, 0).atZone(zone).toInstant().toEpochMilli()
        val triggerExact = LocalDateTime.ofInstant(
            Instant.ofEpochMilli(AlarmTimeCalculator.nextTriggerMillis(7, 30, exactMs, zone)),
            zone
        )
        assertEquals(LocalDateTime.of(2026, 11, 29, 7, 30, 0), triggerExact)
    }

    @Test
    fun `handles month and year rollover across midnight and hour-minute stepping`() {
        val newYearsEveMs = LocalDateTime.of(2026, 12, 31, 23, 55).atZone(zone).toInstant().toEpochMilli()
        val trigger = LocalDateTime.ofInstant(
            Instant.ofEpochMilli(AlarmTimeCalculator.nextTriggerMillis(0, 15, newYearsEveMs, zone)),
            zone
        )
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 15, 0), trigger)

        assertEquals(23, AlarmTimeCalculator.stepHour(0, -1))
        assertEquals(0, AlarmTimeCalculator.stepHour(23, 1))
        assertEquals(55, AlarmTimeCalculator.stepMinute(0, -1))
        assertEquals(0, AlarmTimeCalculator.stepMinute(55, 1))
        assertEquals("07:05", AlarmTimeCalculator.formatAlarmTime(7, 5))
    }
}
