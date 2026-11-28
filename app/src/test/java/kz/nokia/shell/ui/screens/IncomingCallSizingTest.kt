package kz.nokia.shell.ui.screens

import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingCallSizingTest {

    @Test
    fun `scales caller font size gracefully for 1 to 3+ word names`() {
        val shortSize = calculateCallerNameFontSizeSp("Внук")
        val twoWordSize = calculateCallerNameFontSizeSp("Дочь Оля")
        val threeWordSize = calculateCallerNameFontSizeSp("Анна Петровна Иванова")
        val longKazakhSize = calculateCallerNameFontSizeSp("Әсел Қайратқызы Нұрланова")

        assertTrue(shortSize >= 28)
        assertTrue(twoWordSize in 24..28)
        assertTrue(threeWordSize in 20..22)
        assertTrue(longKazakhSize in 18..21)
    }
}
