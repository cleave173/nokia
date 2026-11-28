package kz.nokia.shell.kiosk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminPinValidatorTest {

    @Test
    fun `validates default 0000 pin and 4-digit format rules`() {
        assertEquals("0000", AdminPinValidator.DEFAULT_PIN)
        assertTrue(AdminPinValidator.isValidPinFormat("0000"))
        assertTrue(AdminPinValidator.isValidPinFormat("1954"))

        assertFalse(AdminPinValidator.isValidPinFormat(""))
        assertFalse(AdminPinValidator.isValidPinFormat("123"))
        assertFalse(AdminPinValidator.isValidPinFormat("12345"))
        assertFalse(AdminPinValidator.isValidPinFormat("12*4"))

        assertTrue(AdminPinValidator.verifyPin("0000", "0000"))
        assertFalse(AdminPinValidator.verifyPin("1111", "0000"))
        assertEquals("•••", AdminPinValidator.maskPin("123"))
    }

    @Test
    fun `in-memory store verifies default pin and persists valid pin change`() {
        val store = InMemoryAdminPinStore()
        assertEquals("0000", store.getPin())
        assertTrue(store.verify("0000"))
        assertFalse(store.verify("9999"))

        assertFalse(store.updatePin("12"))
        assertFalse(store.updatePin("abcd"))
        assertEquals("0000", store.getPin())

        assertTrue(store.updatePin("2580"))
        assertEquals("2580", store.getPin())
        assertFalse(store.verify("0000"))
        assertTrue(store.verify("2580"))
    }
}
