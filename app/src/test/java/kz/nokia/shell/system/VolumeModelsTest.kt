package kz.nokia.shell.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VolumeModelsTest {

    @Test
    fun `maps volume levels into discrete LCD segments cleanly`() {
        assertEquals(0, volumeSegmentsFor(level = 0, max = 7))
        assertEquals(0, volumeSegmentsFor(level = 3, max = 0))
        assertEquals(0, volumeSegmentsFor(level = 3, max = 7, totalSegments = 0))
        assertEquals(1, volumeSegmentsFor(level = 1, max = 15))
        assertEquals(4, volumeSegmentsFor(level = 8, max = 15))
        assertEquals(5, volumeSegmentsFor(level = 5, max = 7))
        assertEquals(7, volumeSegmentsFor(level = 7, max = 7))
        assertEquals(7, volumeSegmentsFor(level = 10, max = 7))
    }

    @Test
    fun `default volume state stays well-formed`() {
        val defaults = VolumeState()
        assertEquals(5, defaults.ringLevel)
        assertEquals(7, defaults.ringMax)
        assertEquals(5, defaults.callLevel)
        assertEquals(7, defaults.callMax)
        assertFalse(defaults.isRingSilent)
    }
}
