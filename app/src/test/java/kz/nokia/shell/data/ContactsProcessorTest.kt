package kz.nokia.shell.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsProcessorTest {

    @Test
    fun `deduplicates +7 and 8 entries for same contact preferring +7`() {
        val rows = listOf(
            RawContactRow(1L, "Внук", "8 (701) 234-56-78"),
            RawContactRow(2L, "Внук", "+77012345678"),
            RawContactRow(3L, "Дочь Оля", "+7 702 111-22-33")
        )

        val contacts = ContactsProcessor.processRawContacts(rows)
        assertEquals(2, contacts.size)

        val grandson = contacts.first { it.name == "Внук" }
        assertEquals("+77012345678", grandson.phone)
        assertEquals("+7 701 234-56-78", grandson.formattedPhone)
        assertEquals("7012345678", grandson.normalizedKey)
    }

    @Test
    fun `sorts Russian and Kazakh names via ru-KZ Collator preserving Kazakh letters`() {
        val rows = listOf(
            RawContactRow(1L, "Үміт", "+77011111111"),
            RawContactRow(2L, "Анна", "+77012222222"),
            RawContactRow(3L, "Қайрат", "+77013333333"),
            RawContactRow(4L, "Әсел", "+77014444444"),
            RawContactRow(5L, "Болат", "+77015555555"),
            RawContactRow(6L, "Ғалым", "+77016666666"),
            RawContactRow(7L, "Нұрлан", "+77017777777"),
            RawContactRow(8L, "Өмірбек", "+77018888888"),
            RawContactRow(9L, "Ұлан", "+77019999999"),
            RawContactRow(10L, "Һадиша", "+77021111111"),
            RawContactRow(11L, "Ілияс", "+77022222222")
        )

        val sorted = ContactsProcessor.processRawContacts(rows).map { it.name }
        assertEquals(11, sorted.size)
        assertTrue(sorted.containsAll(listOf("Әсел", "Ғалым", "Қайрат", "Нұрлан", "Өмірбек", "Ұлан", "Үміт", "Һадиша", "Ілияс")))
        assertTrue(sorted.indexOf("Анна") < sorted.indexOf("Болат"))
        assertTrue(sorted.indexOf("Болат") < sorted.indexOf("Ғалым"))
        assertTrue(sorted.indexOf("Ғалым") < sorted.indexOf("Ілияс"))
        assertTrue(sorted.indexOf("Ілияс") < sorted.indexOf("Қайрат"))
        assertTrue(sorted.indexOf("Қайрат") < sorted.indexOf("Нұрлан"))
        assertTrue(sorted.indexOf("Нұрлан") < sorted.indexOf("Үміт"))
    }

    @Test
    fun `matches +7 and 8 numbers for caller ID and live dialer prefix`() {
        val contacts = ContactsProcessor.processRawContacts(
            listOf(
                RawContactRow(1L, "Анна Петровна Иванова", "+7 701 234-56-78"),
                RawContactRow(2L, "Внук", "8 777 555-44-33")
            )
        )

        assertEquals(
            "Анна Петровна Иванова",
            ContactsProcessor.findContactNameByNumber(contacts, "87012345678")
        )
        assertEquals(
            "Внук",
            ContactsProcessor.findContactNameByNumber(contacts, "+77775554433")
        )

        // Live dialer match when typing 8701234 against +77012345678
        val match = ContactsProcessor.findBestDialerMatch(contacts, "8701234")
        assertNotNull(match)
        assertEquals("Анна Петровна Иванова", match?.name)

        // Less than 3 digits -> no match
        assertNull(ContactsProcessor.findBestDialerMatch(contacts, "87"))
    }

    @Test
    fun `avoids false dialer matches on short shared carrier prefixes until unique or 6+ digits`() {
        val contacts = ContactsProcessor.processRawContacts(
            listOf(
                RawContactRow(1L, "Алия", "+7 701 234-56-78"),
                RawContactRow(2L, "Болат", "8 701 987-65-43"),
                RawContactRow(3L, "Сергей", "+7 777 555-44-33")
            )
        )

        // Shared prefix '8 701' matches 2 different contacts (< 6 digits) -> null
        assertNull(ContactsProcessor.findBestDialerMatch(contacts, "8701"))
        assertNull(ContactsProcessor.findBestDialerMatch(contacts, "+7701"))

        // Typing >= 6 national digits disambiguates cleanly
        assertEquals("Алия", ContactsProcessor.findBestDialerMatch(contacts, "8701234")?.name)
        assertEquals("Болат", ContactsProcessor.findBestDialerMatch(contacts, "+7701987")?.name)

        // Unique match among all contacts resolves even at 4 digits (3 national digits)
        assertEquals("Сергей", ContactsProcessor.findBestDialerMatch(contacts, "8777")?.name)
    }
}
