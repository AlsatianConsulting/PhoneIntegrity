package dev.alsatianconsulting.phoneintegrity.collectors

import android.net.TrafficStats
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put

object TrafficStatsValueSanitizer {
    private const val UNAVAILABLE = "Unavailable"

    fun isUnavailable(value: Long): Boolean =
        value == TrafficStats.UNSUPPORTED.toLong()

    fun JsonObjectBuilder.putTrafficBytes(key: String, value: Long) {
        if (isUnavailable(value)) {
            put(key, UNAVAILABLE)
        } else {
            put(key, value)
        }
    }
}
