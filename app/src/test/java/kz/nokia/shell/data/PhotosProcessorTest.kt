package kz.nokia.shell.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PhotosProcessorTest {

    @Test
    fun `computes safe downsampling for 50MP Galaxy A07 images`() {
        // 50MP ~ 8160 x 6120
        val sample = PhotosProcessor.calculateSampleSize(8160, 6120, 960)
        assertEquals(16, sample)

        val (w, h) = PhotosProcessor.calculateTargetDimensions(8160, 6120, 960)
        assertEquals(960, w)
        assertEquals(720, h)

        val (smallW, smallH) = PhotosProcessor.calculateTargetDimensions(640, 480, 960)
        assertEquals(640, smallW)
        assertEquals(480, smallH)
    }

    @Test
    fun `formats photo date consistently`() {
        val zone = ZoneId.of("Asia/Almaty")
        val now = LocalDateTime.of(2026, 11, 28, 18, 0)
        val todaySec = LocalDateTime.of(2026, 11, 28, 14, 15).atZone(zone).toEpochSecond()

        assertEquals("14:15", PhotosProcessor.formatPhotoDate(todaySec, now, zone))
    }
}
