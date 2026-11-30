package kz.nokia.shell.ui.components

import org.junit.Assert.assertTrue
import org.junit.Test

class DpadLayoutMetricsTest {

    @Test
    fun `scales central dpad ring and OK button ergonomically for 360dp and 393dp screens`() {
        val compact320 = calculateDpadLayoutMetrics(availableWidthDp = 296f)
        val a07Metrics = calculateDpadLayoutMetrics(availableWidthDp = 336f)
        val pocoMetrics = calculateDpadLayoutMetrics(availableWidthDp = 369f)

        assertTrue(compact320.dpadSizeDp >= 148f)
        assertTrue(a07Metrics.dpadSizeDp in 160f..163f)
        assertTrue(a07Metrics.softKeyHeightDp in 58f..61f)
        assertTrue(a07Metrics.okButtonSizeDp >= 68f)
        assertTrue(a07Metrics.ringBandWidthDp >= 39f)

        assertTrue(pocoMetrics.dpadSizeDp == 174f)
        assertTrue(pocoMetrics.softKeyHeightDp == 62f)
        assertTrue(pocoMetrics.okButtonSizeDp >= 74f)
        assertTrue(pocoMetrics.ringBandWidthDp >= 42f)
    }
}
