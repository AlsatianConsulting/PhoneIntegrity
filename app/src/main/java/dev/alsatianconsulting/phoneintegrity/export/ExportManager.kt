package dev.alsatianconsulting.phoneintegrity.export

import android.content.Context
import dev.alsatianconsulting.phoneintegrity.data.db.SessionEntity
import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix
import dev.alsatianconsulting.phoneintegrity.data.model.HeartbeatGap
import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.model.ReportSummary
import dev.alsatianconsulting.phoneintegrity.data.repository.HeartbeatAnalyzer
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.data.repository.ReportEvidenceDeriver
import dev.alsatianconsulting.phoneintegrity.data.repository.RouteEventPinSelector
import dev.alsatianconsulting.phoneintegrity.storage.SessionFileStore
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import dev.alsatianconsulting.phoneintegrity.util.Time
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.io.File

class ExportManager(
    private val context: Context,
    private val repository: IntegrityRepository,
    private val sessionFileStore: SessionFileStore = SessionFileStore(context)
) {
    suspend fun export(session: SessionEntity, exportPassword: String): File {
        val events = repository.events(session.id)
        val gps = repository.gpsFixes(session.id)
        val summary = repository.reportSummary(session)
        val tamper = HeartbeatAnalyzer.gaps(events)
        val baseFiles = ExportArtifacts.baseFiles(
            session = session,
            events = events,
            gps = gps,
            summary = summary,
            tamper = tamper
        )
        sessionFileStore.listSessionFiles(session.id).forEach { artifact ->
            baseFiles["session-artifacts/${artifact.relativePath}"] = artifact.file.readBytes()
        }
        val signingKey = Signer.generateSigningKey()
        val manifest = ManifestBuilder.build(
            BuildConfigVersion.value(context),
            Time.utcNow(),
            baseFiles,
            Signer.publicKeyBase64(signingKey)
        ).toByteArray(Charsets.UTF_8)
        val signature = Signer.signManifest(signingKey, manifest).signatureBase64.toByteArray(Charsets.UTF_8)
        val allFiles = baseFiles + mapOf("manifest.json" to manifest, "signature.sig" to signature)
        check(Verifier.verifyExportFiles(allFiles)) { "Generated export failed manifest/signature verification" }
        val output = File(context.getExternalFilesDir(null), "exports/phone-integrity-${session.id}.zip")
        ZipExporter.writeEncrypted(output, allFiles, exportPassword)
        return output
    }
}

object ExportArtifacts {
    val requiredBaseFileNames: Set<String> = linkedSetOf(
        "baseline.json",
        "final_state.json",
        "comparison.json",
        "activity_log.jsonl",
        "app_actions.json",
        "phone_actions.json",
        "peripheral_actions.json",
        "network_actions.json",
        "movement_actions.json",
        "notifications.json",
        "audio_actions.json",
        "screen_recording.json",
        "data_actions.json",
        "tamper_integrity.json",
        "gps_fixes.csv",
        "route.kml"
    )

    fun baseFiles(
        session: SessionEntity,
        events: List<IntegrityEvent>,
        gps: List<GpsFix>,
        summary: ReportSummary,
        tamper: List<HeartbeatGap>,
        json: kotlinx.serialization.json.Json = AppJson.instance
    ): LinkedHashMap<String, ByteArray> {
        val activityLog = events.joinToString(separator = "\n") { json.encodeToString(it) } + "\n"
        return linkedMapOf(
            "baseline.json" to (session.baselineJson ?: "{}").bytes(),
            "final_state.json" to (session.finalJson ?: "{}").bytes(),
            "comparison.json" to (session.comparisonJson ?: "{}").bytes(),
            "activity_log.jsonl" to activityLog.bytes(),
            "app_actions.json" to events.filter { it.category == "App Actions" }.jsonBytes(json),
            "phone_actions.json" to events.filter { it.category == "Phone Actions" }.jsonBytes(json),
            "peripheral_actions.json" to events.filter { it.category == "Peripheral Actions" }.jsonBytes(json),
            "network_actions.json" to events.filter { it.category == "Network Actions" }.jsonBytes(json),
            "movement_actions.json" to events.filter { it.category == "Movement Actions" }.jsonBytes(json),
            "notifications.json" to events.filter { it.category == "Notifications" }.jsonBytes(json),
            "audio_actions.json" to events.filter { it.category == "Audio Actions" }.jsonBytes(json),
            "screen_recording.json" to events.filter { it.category == "Screen Recording" }.jsonBytes(json),
            "data_actions.json" to events.filter { it.category == "Data Actions" }.jsonBytes(json),
            "tamper_integrity.json" to tamperIntegrityJson(events, tamper, json).bytes(),
            "gps_fixes.csv" to CsvWriter.gps(gps).bytes(),
            "route.kml" to KmlWriter.writeRoute(gps, routeEventPins(events, gps)).bytes(),
            "summary.json" to json.encodeToString(summary).bytes(),
            "export_warning.txt" to EXPORT_WARNING.bytes()
        )
    }

    fun allFileNames(baseFiles: Map<String, ByteArray>): Set<String> =
        baseFiles.keys + setOf("manifest.json", "signature.sig")

    private fun String.bytes(): ByteArray = toByteArray(Charsets.UTF_8)
    private fun List<IntegrityEvent>.jsonBytes(json: kotlinx.serialization.json.Json): ByteArray =
        json.encodeToString(this).bytes()

    private fun tamperIntegrityJson(
        events: List<IntegrityEvent>,
        tamper: List<HeartbeatGap>,
        json: kotlinx.serialization.json.Json
    ): String =
        json.encodeToString(
            buildJsonObject {
                put("events", json.encodeToJsonElement((events + ReportEvidenceDeriver.derivedTamperEvents(events)).filter { it.category == "Tamper / Integrity" }))
                put("heartbeatGaps", json.encodeToJsonElement(tamper))
            }
        )

    internal fun routeEventPins(events: List<IntegrityEvent>, gps: List<GpsFix>): List<KmlEventPin> {
        if (gps.isEmpty()) return emptyList()
        val maxElapsed = events.maxOfOrNull { it.elapsedMs }?.coerceAtLeast(1L) ?: 1L
        return RouteEventPinSelector.notableEvents(events)
            .sortedBy { it.elapsedMs }
            .map { event ->
                val index = ((event.elapsedMs.toFloat() / maxElapsed) * gps.lastIndex)
                    .toInt()
                    .coerceIn(0, gps.lastIndex)
                KmlEventPin(
                    name = event.eventType,
                    description = "${event.timestampUtc} ${event.category} ${event.sourceCollector}",
                    fix = gps[index]
                )
            }
    }
}

const val EXPORT_WARNING =
    "Exported files are encrypted with the export PIN. Local deletion crypto-erases the session key, removes database rows, and deletes app-owned files under session-artifacts. Store the ZIP and PIN separately; already exported copies cannot be deleted by this app."

object BuildConfigVersion {
    fun value(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
}
