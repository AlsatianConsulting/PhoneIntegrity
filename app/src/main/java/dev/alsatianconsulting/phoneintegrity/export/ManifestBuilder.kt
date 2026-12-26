package dev.alsatianconsulting.phoneintegrity.export

import dev.alsatianconsulting.phoneintegrity.util.AppJson
import dev.alsatianconsulting.phoneintegrity.util.Hashing
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
data class ExportManifest(
    val appName: String = "Phone Integrity",
    val version: String,
    val createdAtUtc: String,
    val files: Map<String, String>,
    val signatureAlgorithm: String = "Ed25519",
    val publicKeyBase64: String? = null,
    val warning: String = EXPORT_WARNING
)

object ManifestBuilder {
    fun build(
        version: String,
        createdAtUtc: String,
        files: Map<String, ByteArray>,
        publicKeyBase64: String? = null
    ): String {
        val manifest = ExportManifest(
            version = version,
            createdAtUtc = createdAtUtc,
            files = files.mapValues { Hashing.sha256Hex(it.value) }.toSortedMap(),
            publicKeyBase64 = publicKeyBase64
        )
        return AppJson.instance.encodeToString(manifest)
    }
}
