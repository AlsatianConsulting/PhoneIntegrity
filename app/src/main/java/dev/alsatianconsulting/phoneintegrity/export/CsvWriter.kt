package dev.alsatianconsulting.phoneintegrity.export

import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix

object CsvWriter {
    fun gps(fixes: List<GpsFix>): String = buildString {
        appendLine("timestamp_utc,latitude,longitude,accuracy_meters,provider")
        fixes.forEach {
            appendLine(
                listOf(
                    it.timestampUtc,
                    it.latitude.toString(),
                    it.longitude.toString(),
                    it.accuracyMeters?.toString().orEmpty(),
                    it.provider.orEmpty()
                ).joinToString(",") { value -> csv(value) }
            )
        }
    }

    private fun csv(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return if (escaped.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"$escaped\""
        } else {
            escaped
        }
    }
}
