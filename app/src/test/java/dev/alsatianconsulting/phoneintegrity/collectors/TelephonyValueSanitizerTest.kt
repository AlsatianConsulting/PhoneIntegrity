package dev.alsatianconsulting.phoneintegrity.collectors

import dev.alsatianconsulting.phoneintegrity.collectors.TelephonyValueSanitizer.putTelephonyInt
import dev.alsatianconsulting.phoneintegrity.collectors.TelephonyValueSanitizer.putTelephonyLong
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Test

class TelephonyValueSanitizerTest {
    @Test
    fun marksIntegerSentinelValuesUnavailable() {
        val payload = buildJsonObject {
            putTelephonyInt("valid", 42)
            putTelephonyInt("max", Int.MAX_VALUE)
            putTelephonyInt("min", Int.MIN_VALUE)
        }

        assertEquals(42, (payload.getValue("valid") as JsonPrimitive).int)
        assertEquals("Unavailable", (payload.getValue("max") as JsonPrimitive).content)
        assertEquals("Unavailable", (payload.getValue("min") as JsonPrimitive).content)
    }

    @Test
    fun marksLongSentinelValuesUnavailable() {
        val payload = buildJsonObject {
            putTelephonyLong("valid", 123456789L)
            putTelephonyLong("max", Long.MAX_VALUE)
            putTelephonyLong("min", Long.MIN_VALUE)
        }

        assertEquals(123456789L, (payload.getValue("valid") as JsonPrimitive).long)
        assertEquals("Unavailable", (payload.getValue("max") as JsonPrimitive).content)
        assertEquals("Unavailable", (payload.getValue("min") as JsonPrimitive).content)
    }
}
