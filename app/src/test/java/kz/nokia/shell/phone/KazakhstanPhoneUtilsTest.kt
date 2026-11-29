package kz.nokia.shell.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KazakhstanPhoneUtilsTest {

    @Test
    fun `normalizes +7, 8, and 10-digit formats to unified 10-digit key`() {
        assertEquals("7012345678", KazakhstanPhoneUtils.normalizeToTenDigits("+7 701 234-56-78"))
        assertEquals("7012345678", KazakhstanPhoneUtils.normalizeToTenDigits("8 (701) 234-56-78"))
        assertEquals("7012345678", KazakhstanPhoneUtils.normalizeToTenDigits("87012345678"))
        assertEquals("7012345678", KazakhstanPhoneUtils.normalizeToTenDigits("7012345678"))
        assertEquals("7172123456", KazakhstanPhoneUtils.normalizeToTenDigits("007 717 212-34-56"))
        assertEquals("9123456789", KazakhstanPhoneUtils.normalizeToTenDigits("+7 912 345-67-89"))
        assertEquals("9123456789", KazakhstanPhoneUtils.normalizeToTenDigits("8 912 345-67-89"))
        assertEquals("8005553535", KazakhstanPhoneUtils.normalizeToTenDigits("8 800 555-35-35"))
        assertEquals("9123456789", KazakhstanPhoneUtils.normalizeToTenDigits("007 912 345-67-89"))

        assertNull(KazakhstanPhoneUtils.normalizeToTenDigits("112"))
        assertNull(KazakhstanPhoneUtils.normalizeToTenDigits("*100#"))
        assertNull(KazakhstanPhoneUtils.normalizeToTenDigits("8701"))
    }

    @Test
    fun `compares equivalent +7 and 8 numbers accurately`() {
        assertTrue(KazakhstanPhoneUtils.areEquivalent("+7 701 234-56-78", "87012345678"))
        assertTrue(KazakhstanPhoneUtils.areEquivalent("+7 912 345-67-89", "8 912 345-67-89"))
        assertTrue(KazakhstanPhoneUtils.areEquivalent("8 (727) 250-10-20", "+77272501020"))
        assertTrue(KazakhstanPhoneUtils.areEquivalent("112", "112"))
        assertFalse(KazakhstanPhoneUtils.areEquivalent("+7 701 234-56-78", "+7 702 234-56-78"))
    }

    @Test
    fun `detects Kazakhstan mobile and landline prefixes`() {
        val mobileCodes = listOf(
            "700", "701", "702", "705", "706", "707", "708",
            "747", "771", "775", "776", "777", "778"
        )
        for (code in mobileCodes) {
            assertTrue("Expected $code to be mobile", KazakhstanPhoneUtils.isKazakhstanMobile("+7 $code 123-45-67"))
            assertTrue("Expected $code to be KZ number", KazakhstanPhoneUtils.isKazakhstanNumber("8$code" + "1234567"))
        }

        assertTrue(KazakhstanPhoneUtils.isKazakhstanLandline("+7 717 212-34-56"))
        assertTrue(KazakhstanPhoneUtils.isKazakhstanLandline("8 727 300-11-22"))
        assertFalse(KazakhstanPhoneUtils.isKazakhstanMobile("+7 727 300-11-22"))
        assertFalse(KazakhstanPhoneUtils.isKazakhstanMobile("+7 912 345-67-89"))
        assertFalse(KazakhstanPhoneUtils.isKazakhstanLandline("+7 912 345-67-89"))
        assertFalse(KazakhstanPhoneUtils.isKazakhstanNumber("8 800 555-35-35"))
    }

    @Test
    fun `formats numbers for LCD cleanly`() {
        assertEquals("", KazakhstanPhoneUtils.formatForLcd(""))
        assertEquals("+", KazakhstanPhoneUtils.formatForLcd("+"))
        assertEquals("+7", KazakhstanPhoneUtils.formatForLcd("+7"))
        assertEquals("+7 701 234 56 78", KazakhstanPhoneUtils.formatForLcd("+77012345678"))
        assertEquals("+7 701 234 56 78", KazakhstanPhoneUtils.formatForLcd("+7 (701) 234-56-78"))
        assertEquals("+7 912 345 67 89", KazakhstanPhoneUtils.formatForLcd("+79123456789"))
        assertEquals("8 701 234 56 78", KazakhstanPhoneUtils.formatForLcd("87012345678"))
        assertEquals("8 912 345 67 89", KazakhstanPhoneUtils.formatForLcd("89123456789"))
        assertEquals("8 800 555 35 35", KazakhstanPhoneUtils.formatForLcd("88005553535"))
        assertEquals("8 701 234", KazakhstanPhoneUtils.formatForLcd("8701234"))
        assertEquals("701 234 56 78", KazakhstanPhoneUtils.formatForLcd("7012345678"))
        assertEquals("112", KazakhstanPhoneUtils.formatForLcd("112"))
        assertEquals("*100#", KazakhstanPhoneUtils.formatForLcd("*100#"))
        assertEquals("*#9999#", KazakhstanPhoneUtils.formatForLcd("*#9999#"))
    }

    @Test
    fun `recognizes USSD, Kazakhstan emergency numbers, and admin secret code`() {
        assertTrue(KazakhstanPhoneUtils.isUssdCode("*100#"))
        assertTrue(KazakhstanPhoneUtils.isUssdCode("*102#"))
        assertTrue(KazakhstanPhoneUtils.isUssdCode("*111#"))
        assertTrue(KazakhstanPhoneUtils.isUssdCode("*145*1#"))
        assertTrue(KazakhstanPhoneUtils.isUssdCode("*#06#"))
        assertTrue(KazakhstanPhoneUtils.isUssdCode("*#21#"))
        assertTrue(KazakhstanPhoneUtils.isUssdCode("*#62#"))
        assertFalse(KazakhstanPhoneUtils.isUssdCode("*#9999#"))
        assertFalse(KazakhstanPhoneUtils.isUssdCode("112"))

        for (code in listOf("112", "101", "102", "103", "104")) {
            assertTrue("Expected $code to be emergency", KazakhstanPhoneUtils.isKazakhstanEmergency(code))
        }
        assertFalse(KazakhstanPhoneUtils.isKazakhstanEmergency("911"))
        assertFalse(KazakhstanPhoneUtils.isKazakhstanEmergency("*112#"))

        assertTrue(KazakhstanPhoneUtils.isAdminCode("*#9999#"))
        assertFalse(KazakhstanPhoneUtils.isAdminCode("*#06#"))
    }

    @Test
    fun `formats Kazakhstan carrier names within LCD status bar budget`() {
        assertEquals("Beeline", KazakhstanPhoneUtils.formatOperatorName("Beeline KZ"))
        assertEquals("Kcell", KazakhstanPhoneUtils.formatOperatorName("Kcell"))
        assertEquals("Activ", KazakhstanPhoneUtils.formatOperatorName("activ"))
        assertEquals("Tele2", KazakhstanPhoneUtils.formatOperatorName("TELE2 KZ"))
        assertEquals("Altel", KazakhstanPhoneUtils.formatOperatorName("Altel 4G"))
        assertEquals("IZI", KazakhstanPhoneUtils.formatOperatorName("izi"))
        assertEquals("Нет сети", KazakhstanPhoneUtils.formatOperatorName(null))
        assertEquals("Нет сети", KazakhstanPhoneUtils.formatOperatorName("   "))

        val longName = KazakhstanPhoneUtils.formatOperatorName("VeryLongCarrierName", maxLength = 10)
        assertTrue(longName.length <= 10)
    }
}
