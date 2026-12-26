package dev.alsatianconsulting.phoneintegrity.collectors

import android.net.TrafficStats
import dev.alsatianconsulting.phoneintegrity.collectors.TrafficStatsValueSanitizer.putTrafficBytes
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Test

class TrafficStatsValueSanitizerTest {
    @Test
    fun keepsSupportedTrafficCountersNumeric() {
        val payload = buildJsonObject {
            putTrafficBytes("rxBytes", 1234L)
        }

        assertEquals(1234L, (payload.getValue("rxBytes") as JsonPrimitive).long)
    }

    @Test
    fun marksUnsupportedTrafficCountersUnavailable() {
        val payload = buildJsonObject {
            putTrafficBytes("rxBytes", TrafficStats.UNSUPPORTED.toLong())
        }

        assertEquals("Unavailable", (payload.getValue("rxBytes") as JsonPrimitive).content)
    }
}
