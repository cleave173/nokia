package kz.nokia.shell.ui.screens

import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DialerDisplayFormattingTest {

    @Test
    fun `selects starting dialer font size cleanly by display length`() {
        assertEquals(29, calculateDialerFontSizeSp("—"))
        assertEquals(29, calculateDialerFontSizeSp("8 701 234"))
        assertEquals(29, calculateDialerFontSizeSp("87012345678"))
        assertEquals(25, calculateDialerFontSizeSp("701 234 56 78"))
        assertEquals(25, calculateDialerFontSizeSp("8 701 234 56 78"))
        assertEquals(25, calculateDialerFontSizeSp("+7 701 234 56 78"))
        assertEquals(21, calculateDialerFontSizeSp("*123456789012345678#"))
        assertEquals(18, calculateDialerFontSizeSp("+12345678901234567890"))
    }

    @Test
    fun `builds compact annotated string shrinking only inter-group spaces`() {
        val number = "+7 701 234 56 78"
        val styled = buildCompactDialerAnnotatedString(number, fontSizeSp = 25)

        assertEquals(number, styled.text)
        assertEquals(4, styled.spanStyles.size)

        val expectedSpaceSize = (25 * DIALER_SPACE_SCALE).sp
        styled.spanStyles.forEach { range ->
            assertEquals(" ", number.substring(range.start, range.end))
            assertEquals(expectedSpaceSize, range.item.fontSize)
            assertEquals(0.sp, range.item.letterSpacing)
        }

        val compactNoSpaces = buildCompactDialerAnnotatedString("112", fontSizeSp = 29)
        assertEquals("112", compactNoSpaces.text)
        assertTrue(compactNoSpaces.spanStyles.isEmpty())
    }
}
