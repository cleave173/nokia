package kz.nokia.shell.system

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class SystemModelsTest {

    @Test
    fun `maps battery percentage to 5 LCD segments`() {
        assertEquals(0, batterySegmentsForPercent(0))
        assertEquals(1, batterySegmentsForPercent(14))
        assertEquals(1, batterySegmentsForPercent(20))
        assertEquals(2, batterySegmentsForPercent(35))
        assertEquals(3, batterySegmentsForPercent(55))
        assertEquals(4, batterySegmentsForPercent(64))
        assertEquals(5, batterySegmentsForPercent(87))
        assertEquals(5, batterySegmentsForPercent(100))
    }

    @Test
    fun `formats clock in 24h time and Russian short date`() {
        val sample = LocalDateTime.of(2026, 11, 28, 14, 30)
        val formatted = formatClockState(sample)
        assertEquals("14:30", formatted.timeFormatted)
        assertEquals("Сб, 28.11.2026", formatted.dateFormatted)
    }
}
