package dev.alsatianconsulting.phoneintegrity.collectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenRecorderCollectorTest {
    @Test
    fun recordingSizeCapsLongSideAndKeepsEvenDimensions() {
        val portrait = ScreenRecorderCollector.recordingSize(1080, 2400)
        val landscape = ScreenRecorderCollector.recordingSize(2400, 1080)

        assertEquals(576 to 1280, portrait)
        assertEquals(1280 to 576, landscape)
        assertTrue(portrait.first % 2 == 0)
        assertTrue(portrait.second % 2 == 0)
    }
}
