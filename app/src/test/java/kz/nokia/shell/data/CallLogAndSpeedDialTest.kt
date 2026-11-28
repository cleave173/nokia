package kz.nokia.shell.data

import android.provider.CallLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class CallLogAndSpeedDialTest {

    @Test
    fun `maps call log types and formats timestamps for today, yesterday, and older`() {
        val zone = ZoneId.of("Asia/Almaty")
        val now = LocalDateTime.of(2026, 11, 28, 16, 0)

        val todayMs = LocalDateTime.of(2026, 11, 28, 14, 20).atZone(zone).toInstant().toEpochMilli()
        val yesterdayMs = LocalDateTime.of(2026, 11, 27, 19, 10).atZone(zone).toInstant().toEpochMilli()
        val olderMs = LocalDateTime.of(2026, 11, 25, 9, 5).atZone(zone).toInstant().toEpochMilli()

        assertEquals("14:20", CallLogFormatter.formatCallLogTimestamp(todayMs, now, zone))
        assertEquals("Вчера", CallLogFormatter.formatCallLogTimestamp(yesterdayMs, now, zone))
        assertEquals("25.11", CallLogFormatter.formatCallLogTimestamp(olderMs, now, zone))

        val incoming = CallLogFormatter.buildCallLogEntry(
            id = 1L,
            rawNumber = "+77012345678",
            cachedName = null,
            resolvedContactName = "Внук",
            callType = CallLog.Calls.INCOMING_TYPE,
            timestampMs = todayMs,
            now = now,
            zoneId = zone
        )
        assertEquals(CallLogDirection.INCOMING, incoming.direction)
        assertEquals("↙", incoming.direction.symbol)
        assertEquals("Внук", incoming.displayName)
        assertEquals("+7 701 234-56-78", incoming.formattedNumber)
        assertEquals("14:20", incoming.formattedTime)

        assertEquals(CallLogDirection.OUTGOING, CallLogFormatter.mapCallLogType(CallLog.Calls.OUTGOING_TYPE))
        assertEquals(CallLogDirection.MISSED, CallLogFormatter.mapCallLogType(CallLog.Calls.MISSED_TYPE))
        assertEquals(CallLogDirection.REJECTED, CallLogFormatter.mapCallLogType(CallLog.Calls.REJECTED_TYPE))
    }

    @Test
    fun `speed dial store assigns, finds equivalent +7 or 8 contacts, and clears slots 2 to 9`() {
        val store = InMemorySpeedDialStore()
        assertEquals('2', store.findNextFreeDigit())

        store.assign('2', "Внук", "+77012345678")
        store.assign('1', "Ignored", "+77010000000") // 1 is not valid speed dial
        assertNull(store.getEntry('1'))

        assertEquals("Внук", store.getEntry('2')?.name)
        assertEquals('2', store.findDigitForPhone("8 (701) 234-56-78"))
        assertEquals('3', store.findNextFreeDigit())

        store.clear('2')
        assertNull(store.getEntry('2'))
        assertEquals('2', store.findNextFreeDigit())
    }
}
