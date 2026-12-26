package dev.alsatianconsulting.phoneintegrity.export

import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix

data class KmlEventPin(
    val name: String,
    val description: String,
    val fix: GpsFix
)

object KmlWriter {
    fun writeRoute(fixes: List<GpsFix>, eventPins: List<KmlEventPin> = emptyList()): String {
        val coordinates = fixes.joinToString(" ") { "${it.longitude},${it.latitude},0" }
        val markers = listOfNotNull(
            fixes.firstOrNull()?.let { marker("Start", it) },
            fixes.lastOrNull()?.takeIf { fixes.size > 1 }?.let { marker("End", it) }
        ).joinToString("\n")
        val pins = eventPins.joinToString("\n") { marker(it.name, it.fix, it.description) }
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <kml xmlns="http://www.opengis.net/kml/2.2">
              <Document>
                <name>Phone Integrity Route</name>
                $markers
                $pins
                <Placemark>
                  <name>Session Route</name>
                  <LineString>
                    <tessellate>1</tessellate>
                    <coordinates>$coordinates</coordinates>
                  </LineString>
                </Placemark>
              </Document>
            </kml>
        """.trimIndent()
    }

    private fun marker(name: String, fix: GpsFix, description: String = fix.timestampUtc): String =
        """
                <Placemark>
                  <name>${xml(name)}</name>
                  <description>${xml(description)}</description>
                  <Point>
                    <coordinates>${fix.longitude},${fix.latitude},0</coordinates>
                  </Point>
                </Placemark>
        """.trimIndent()

    private fun xml(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
