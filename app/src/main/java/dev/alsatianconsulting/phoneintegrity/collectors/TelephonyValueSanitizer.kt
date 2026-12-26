package dev.alsatianconsulting.phoneintegrity.collectors

import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

object TelephonyValueSanitizer {
    private const val UNAVAILABLE = "Unavailable"

    private fun isUnavailable(value: Int): Boolean =
        value == Int.MAX_VALUE || value == Int.MIN_VALUE

    private fun isUnavailable(value: Long): Boolean =
        value == Long.MAX_VALUE || value == Long.MIN_VALUE

    fun JsonObjectBuilder.putTelephonyInt(key: String, value: Int) {
        if (isUnavailable(value)) {
            put(key, UNAVAILABLE)
        } else {
            put(key, value)
        }
    }

    fun JsonObjectBuilder.putTelephonyLong(key: String, value: Long) {
        if (isUnavailable(value)) {
            put(key, UNAVAILABLE)
        } else {
            put(key, value)
        }
    }
}
