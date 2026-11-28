package kz.nokia.shell.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class SmsProcessorTest {

    private val contacts = listOf(
        ContactItem(1L, "Анна Петровна Иванова", "+77012345678", "7012345678"),
        ContactItem(2L, "Қайрат Нұрланұлы", "87071112233", "7071112233")
    )

    @Test
    fun `matches numeric senders via +7 and 8 normalization`() {
        val zone = ZoneId.of("Asia/Almaty")
        val now = LocalDateTime.of(2026, 11, 28, 16, 0)
        val todayMs = LocalDateTime.of(2026, 11, 28, 15, 10).atZone(zone).toInstant().toEpochMilli()

        val smsFrom8 = SmsProcessor.buildSmsItem(
            id = 1L,
            rawAddress = "87012345678",
            body = "Сәлем, қалайсың?",
            timestampMs = todayMs,
            contacts = contacts,
            now = now,
            zoneId = zone
        )
        assertEquals("Анна Петровна Иванова", smsFrom8.senderName)
        assertEquals("8 701 234-56-78", smsFrom8.formattedAddress)
        assertTrue(smsFrom8.isNumericSender)
        assertEquals("15:10", smsFrom8.formattedTime)
        assertEquals("Сәлем, қалайсың?", smsFrom8.body)

        val smsFromPlus7 = SmsProcessor.buildSmsItem(
            id = 2L,
            rawAddress = "+77071112233",
            body = "Келдім",
            timestampMs = todayMs,
            contacts = contacts,
            now = now,
            zoneId = zone
        )
        assertEquals("Қайрат Нұрланұлы", smsFromPlus7.senderName)
        assertTrue(smsFromPlus7.isNumericSender)
    }

    @Test
    fun `preserves Kazakhstan alphanumeric senders and recognizes numeric short codes`() {
        val zone = ZoneId.of("Asia/Almaty")
        val now = LocalDateTime.of(2026, 11, 28, 16, 0)
        val yesterdayMs = LocalDateTime.of(2026, 11, 27, 12, 0).atZone(zone).toInstant().toEpochMilli()

        val kaspi = SmsProcessor.buildSmsItem(
            id = 3L,
            rawAddress = "Kaspi.kz",
            body = "Перевод 5000 тг Әселден",
            timestampMs = yesterdayMs,
            contacts = contacts,
            now = now,
            zoneId = zone
        )
        assertEquals("Kaspi.kz", kaspi.senderName)
        assertFalse(kaspi.isNumericSender)
        assertEquals("Вчера", kaspi.formattedTime)

        val beeline = SmsProcessor.buildSmsItem(
            id = 4L,
            rawAddress = "Beeline",
            body = "Баланс пополнен",
            timestampMs = yesterdayMs,
            contacts = contacts,
            now = now,
            zoneId = zone
        )
        assertEquals("Beeline", beeline.senderName)
        assertFalse(beeline.isNumericSender)

        val egov = SmsProcessor.buildSmsItem(
            id = 5L,
            rawAddress = "1414",
            body = "Код подтверждения: 4829",
            timestampMs = yesterdayMs,
            contacts = contacts,
            now = now,
            zoneId = zone
        )
        assertEquals("1414", egov.senderName)
        assertTrue(egov.isNumericSender)
    }
}
