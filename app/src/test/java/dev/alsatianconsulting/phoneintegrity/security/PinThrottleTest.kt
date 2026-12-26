package dev.alsatianconsulting.phoneintegrity.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinThrottleTest {
    @Test fun firstFourWrongPinsAreFreeThenWaitsGrowToAnHour() {
        assertEquals(listOf(0L, 0L, 0L, 0L), (1..4).map(PinThrottle::lockoutMs))
        assertEquals(30_000L, PinThrottle.lockoutMs(5))
        assertEquals(60_000L, PinThrottle.lockoutMs(6))
        assertEquals(300_000L, PinThrottle.lockoutMs(7))
        assertEquals(900_000L, PinThrottle.lockoutMs(8))
        assertEquals(3_600_000L, PinThrottle.lockoutMs(9))
        assertEquals(3_600_000L, PinThrottle.lockoutMs(10_000))
        assertEquals(3, PinThrottle.freeTriesLeft(1))
        assertEquals(0, PinThrottle.freeTriesLeft(7))
    }

    @Test fun searchingSixDigitsTakesDecades() {
        val hours = (1..1_000_000).sumOf { PinThrottle.lockoutMs(it) } / 3_600_000.0
        assertTrue(hours / 24 / 365 > 100)
    }

    @Test fun describesWaits() {
        assertEquals("30 s", PinThrottle.describe(30_000))
        assertEquals("5 min", PinThrottle.describe(299_500))
        assertEquals("1 h", PinThrottle.describe(3_600_000))
    }
}
