package dev.alsatianconsulting.phoneintegrity.export

import dev.alsatianconsulting.phoneintegrity.data.db.SessionEntity
import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix
import dev.alsatianconsulting.phoneintegrity.data.model.HeartbeatGap
import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.model.ReportSummary
import dev.alsatianconsulting.phoneintegrity.util.Hashing
import net.lingala.zip4j.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExportWritersTest {
    @Test
    fun exportArtifactsIncludeRequiredReportFiles() {
        val files = ExportArtifacts.baseFiles(
            session = session(),
            events = listOf(
                event("App Actions", "app_foreground"),
                event("Phone Actions", "permission_state_changed"),
                event("Peripheral Actions", "usb_event"),
                event("Network Actions", "wifi_joined"),
                event("Movement Actions", "gps_fix"),
                event("Notifications", "notification_posted"),
                event("Data Actions", "saf_file_created"),
                event("Tamper / Integrity", "heartbeat", "2026-06-05T00:00:00Z", 0),
                event("Tamper / Integrity", "service_start", "2026-06-05T00:02:00Z", 120_000),
                event("Tamper / Integrity", "heartbeat", "2026-06-05T00:03:00Z", 180_000),
                event("Tamper / Integrity", "service_stop")
            ),
            gps = listOf(GpsFix("2026-06-05T00:00:00Z", 40.0, -75.0, 5f, "fused")),
            summary = summary(),
            tamper = listOf(HeartbeatGap("2026-06-05T00:00:00Z", "2026-06-05T00:02:00Z", 120_000, "Inferred", "Logging Interruption"))
        )

        assertTrue(files.keys.containsAll(ExportArtifacts.requiredBaseFileNames))
        assertTrue(ExportArtifacts.allFileNames(files).containsAll(ExportArtifacts.requiredBaseFileNames + setOf("manifest.json", "signature.sig")))
        assertTrue(files["activity_log.jsonl"]!!.toString(Charsets.UTF_8).lines().first().contains("app_foreground"))
        assertTrue(files["data_actions.json"]!!.toString(Charsets.UTF_8).contains("saf_file_created"))
        val tamperIntegrity = files["tamper_integrity.json"]!!.toString(Charsets.UTF_8)
        assertTrue(tamperIntegrity.contains("\"events\""))
        assertTrue(tamperIntegrity.contains("\"heartbeatGaps\""))
        assertTrue(tamperIntegrity.contains("Logging Interruption"))
        assertTrue(tamperIntegrity.contains("service_restart_inferred"))
        assertTrue(tamperIntegrity.contains("service_stop"))
        assertTrue(files["summary.json"]!!.toString(Charsets.UTF_8).contains("\"totalEvents\":11"))
    }

    @Test
    fun kmlWriterCreatesLineString() {
        val kml = KmlWriter.writeRoute(
            listOf(
                GpsFix("2026-06-05T00:00:00Z", 40.0, -75.0, 5f, "gps"),
                GpsFix("2026-06-05T00:01:00Z", 41.0, -76.0, 5f, "gps")
            ),
            listOf(
                KmlEventPin(
                    name = "wifi_joined",
                    description = "2026-06-05T00:00:30Z Network Actions WifiStateCollector",
                    fix = GpsFix("2026-06-05T00:00:00Z", 40.0, -75.0, 5f, "gps")
                )
            )
        )

        assertTrue(kml.contains("<LineString>"))
        assertTrue(kml.contains("-75.0,40.0,0 -76.0,41.0,0"))
        assertTrue(kml.contains("<name>Start</name>"))
        assertTrue(kml.contains("<coordinates>-75.0,40.0,0</coordinates>"))
        assertTrue(kml.contains("<name>End</name>"))
        assertTrue(kml.contains("<coordinates>-76.0,41.0,0</coordinates>"))
        assertTrue(kml.contains("<name>wifi_joined</name>"))
        assertTrue(kml.contains("Network Actions WifiStateCollector"))
    }

    @Test
    fun exportArtifactsIncludeRouteEventPinsInKml() {
        val files = ExportArtifacts.baseFiles(
            session = session(),
            events = listOf(
                event("Tamper / Integrity", "heartbeat", "2026-06-05T00:00:00Z", 0),
                event("Network Actions", "wifi_joined", "2026-06-05T00:01:00Z", 60_000),
                event("Peripheral Actions", "usb_event", "2026-06-05T00:02:00Z", 120_000),
                event("Tamper / Integrity", "heartbeat", "2026-06-05T00:03:00Z", 180_000)
            ),
            gps = listOf(
                GpsFix("2026-06-05T00:00:00Z", 40.0, -75.0, 5f, "fused"),
                GpsFix("2026-06-05T00:01:00Z", 41.0, -76.0, 5f, "fused"),
                GpsFix("2026-06-05T00:02:00Z", 42.0, -77.0, 5f, "fused")
            ),
            summary = summary(),
            tamper = emptyList()
        )

        val kml = files["route.kml"]!!.toString(Charsets.UTF_8)

        assertTrue(kml.contains("<name>wifi_joined</name>"))
        assertTrue(kml.contains("<name>usb_event</name>"))
        assertTrue(kml.contains("Network Actions"))
        assertTrue(kml.contains("Peripheral Actions"))
    }

    @Test
    fun gpsCsvEscapesProviderFields() {
        val csv = CsvWriter.gps(
            listOf(
                GpsFix(
                    timestampUtc = "2026-06-05T00:00:00Z",
                    latitude = 40.0,
                    longitude = -75.0,
                    accuracyMeters = 5f,
                    provider = "fused,\"gps\"\nnetwork"
                )
            )
        )

        assertEquals(
            "timestamp_utc,latitude,longitude,accuracy_meters,provider\n" +
                "2026-06-05T00:00:00Z,40.0,-75.0,5.0,\"fused,\"\"gps\"\"\nnetwork\"\n",
            csv
        )
    }

    @Test
    fun manifestHashesMatchFiles() {
        val files = mapOf("a.txt" to "alpha".toByteArray(), "b.txt" to "beta".toByteArray())
        val manifest = ManifestBuilder.build("0.1.0", "2026-06-05T00:00:00Z", files)

        assertTrue(manifest.contains(Hashing.sha256Hex("alpha")))
        assertTrue(manifest.contains(Hashing.sha256Hex("beta")))
        assertEquals(true, manifest.contains("Exported files are encrypted with the export PIN"))
    }

    @Test
    fun verifierAcceptsMatchingManifestHashesAndRejectsChangedFiles() {
        val files = mapOf("a.txt" to "alpha".toByteArray(), "b.txt" to "beta".toByteArray())
        val manifest = ManifestBuilder.build("0.1.0", "2026-06-05T00:00:00Z", files).toByteArray(Charsets.UTF_8)

        assertTrue(Verifier.verifyManifestHashes(manifest, files))
        assertFalse(Verifier.verifyManifestHashes(manifest, files + ("b.txt" to "changed".toByteArray())))
        assertFalse(Verifier.verifyManifestHashes(manifest, files - "b.txt"))
    }

    @Test
    fun verifierAcceptsMatchingManifestSignature() {
        val key = Signer.generateSigningKey()
        val manifest = ManifestBuilder.build(
            version = "0.1.0",
            createdAtUtc = "2026-06-05T00:00:00Z",
            files = mapOf("activity_log.jsonl" to "{}\n".toByteArray()),
            publicKeyBase64 = Signer.publicKeyBase64(key)
        ).toByteArray()

        val signature = Signer.signManifest(key, manifest)

        assertTrue(
            Verifier.verifyManifestSignature(
                manifest,
                signature.signatureBase64,
                signature.publicKeyBase64
            )
        )
    }

    @Test
    fun verifierAcceptsCompleteExportFileSetAndRejectsTampering() {
        val key = Signer.generateSigningKey()
        val baseFiles = mapOf(
            "activity_log.jsonl" to "{}\n".toByteArray(),
            "route.kml" to "<kml />".toByteArray()
        )
        val manifest = ManifestBuilder.build(
            version = "0.1.0",
            createdAtUtc = "2026-06-05T00:00:00Z",
            files = baseFiles,
            publicKeyBase64 = Signer.publicKeyBase64(key)
        ).toByteArray(Charsets.UTF_8)
        val signature = Signer.signManifest(key, manifest).signatureBase64.toByteArray(Charsets.UTF_8)
        val exportFiles = baseFiles + mapOf("manifest.json" to manifest, "signature.sig" to signature)

        assertTrue(Verifier.verifyExportFiles(exportFiles))
        assertFalse(Verifier.verifyExportFiles(exportFiles + ("route.kml" to "<changed />".toByteArray())))
        assertFalse(Verifier.verifyExportFiles(exportFiles + ("signature.sig" to "bad-signature".toByteArray())))
        assertFalse(Verifier.verifyExportFiles(exportFiles - "manifest.json"))
    }

    @Test
    fun zipExporterEncryptsFilesWithPassword() {
        val output = File.createTempFile("phone-integrity-export", ".zip")
        output.deleteOnExit()

        ZipExporter.writeEncrypted(
            output,
            mapOf("activity_log.jsonl" to "{}\n".toByteArray()),
            "1234"
        )

        val wrongPasswordZip = ZipFile(output, "0000".toCharArray())
        assertTrue(wrongPasswordZip.isEncrypted)
        assertFalse(runCatching { wrongPasswordZip.getInputStream(wrongPasswordZip.fileHeaders.first()).readBytes() }.isSuccess)

        val correctPasswordZip = ZipFile(output, "1234".toCharArray())
        val bytes = correctPasswordZip.getInputStream(correctPasswordZip.fileHeaders.first()).readBytes()
        assertEquals("{}\n", bytes.toString(Charsets.UTF_8))
    }

    @Test
    fun encryptedZipContainsFullRequiredExportSetManifestAndSignature() {
        val baseFiles = ExportArtifacts.baseFiles(
            session = session(),
            events = listOf(
                event("App Actions", "app_foreground"),
                event("Phone Actions", "permission_state_changed"),
                event("Peripheral Actions", "usb_event"),
                event("Network Actions", "wifi_joined"),
                event("Movement Actions", "gps_fix"),
                event("Notifications", "notification_posted"),
                event("Data Actions", "saf_file_created"),
                event("Tamper / Integrity", "heartbeat", "2026-06-05T00:00:00Z", 0),
                event("Tamper / Integrity", "service_start", "2026-06-05T00:02:00Z", 120_000),
                event("Tamper / Integrity", "heartbeat", "2026-06-05T00:03:00Z", 180_000),
                event("Tamper / Integrity", "service_stop")
            ),
            gps = listOf(GpsFix("2026-06-05T00:00:00Z", 40.0, -75.0, 5f, "fused")),
            summary = summary(),
            tamper = listOf(HeartbeatGap("2026-06-05T00:00:00Z", "2026-06-05T00:02:00Z", 120_000, "Inferred", "Logging Interruption"))
        )
        val signingKey = Signer.generateSigningKey()
        val manifest = ManifestBuilder.build(
            version = "0.1.0",
            createdAtUtc = "2026-06-05T00:00:00Z",
            files = baseFiles,
            publicKeyBase64 = Signer.publicKeyBase64(signingKey)
        ).toByteArray(Charsets.UTF_8)
        val signature = Signer.signManifest(signingKey, manifest).signatureBase64.toByteArray(Charsets.UTF_8)
        val allFiles = baseFiles + mapOf("manifest.json" to manifest, "signature.sig" to signature)
        val output = File.createTempFile("phone-integrity-full-export", ".zip")
        output.deleteOnExit()

        assertTrue(Verifier.verifyExportFiles(allFiles))
        ZipExporter.writeEncrypted(output, allFiles, "1234")

        val wrongPasswordZip = ZipFile(output, "0000".toCharArray())
        assertFalse(runCatching { wrongPasswordZip.getInputStream(wrongPasswordZip.getFileHeader("manifest.json")).readBytes() }.isSuccess)

        val correctPasswordZip = ZipFile(output, "1234".toCharArray())
        val fileNames = correctPasswordZip.fileHeaders.map { it.fileName }.toSet()
        assertEquals(ExportArtifacts.allFileNames(baseFiles), fileNames)
        assertTrue(fileNames.containsAll(ExportArtifacts.requiredBaseFileNames))
        assertTrue(correctPasswordZip.isEncrypted)
        assertTrue(
            correctPasswordZip
                .getInputStream(correctPasswordZip.getFileHeader("manifest.json"))
                .readBytes()
                .toString(Charsets.UTF_8)
                .contains("\"activity_log.jsonl\"")
        )
        assertTrue(
            correctPasswordZip
                .getInputStream(correctPasswordZip.getFileHeader("signature.sig"))
                .readBytes()
                .isNotEmpty()
        )
    }

    @Test
    fun encryptedZipCanIncludeEncryptedSessionArtifactsInManifest() {
        val baseFiles = ExportArtifacts.baseFiles(
            session = session(),
            events = listOf(
                event("Audio Actions", "audio_chunk_recorded"),
                event("Screen Recording", "screen_recording_saved")
            ),
            gps = emptyList(),
            summary = summary(),
            tamper = emptyList()
        )
        baseFiles["session-artifacts/audio/audio-1.m4a.enc"] = "encrypted-audio".toByteArray()
        baseFiles["session-artifacts/screen/screen-1.mp4.enc"] = "encrypted-screen".toByteArray()
        val signingKey = Signer.generateSigningKey()
        val manifest = ManifestBuilder.build(
            version = "0.1.0",
            createdAtUtc = "2026-06-05T00:00:00Z",
            files = baseFiles,
            publicKeyBase64 = Signer.publicKeyBase64(signingKey)
        ).toByteArray(Charsets.UTF_8)
        val signature = Signer.signManifest(signingKey, manifest).signatureBase64.toByteArray(Charsets.UTF_8)
        val allFiles = baseFiles + mapOf("manifest.json" to manifest, "signature.sig" to signature)
        val output = File.createTempFile("phone-integrity-audio-export", ".zip")
        output.deleteOnExit()

        assertTrue(Verifier.verifyExportFiles(allFiles))
        ZipExporter.writeEncrypted(output, allFiles, "1234")

        val correctPasswordZip = ZipFile(output, "1234".toCharArray())
        val fileNames = correctPasswordZip.fileHeaders.map { it.fileName }.toSet()
        assertTrue(fileNames.contains("session-artifacts/audio/audio-1.m4a.enc"))
        assertTrue(fileNames.contains("session-artifacts/screen/screen-1.mp4.enc"))
        assertTrue(
            correctPasswordZip
                .getInputStream(correctPasswordZip.getFileHeader("manifest.json"))
                .readBytes()
                .toString(Charsets.UTF_8)
                .contains("session-artifacts/audio/audio-1.m4a.enc")
        )
        assertTrue(
            correctPasswordZip
                .getInputStream(correctPasswordZip.getFileHeader("manifest.json"))
                .readBytes()
                .toString(Charsets.UTF_8)
                .contains("session-artifacts/screen/screen-1.mp4.enc")
        )
    }

    private fun session(): SessionEntity =
        SessionEntity(
            id = "session-1",
            startedAtUtc = "2026-06-05T00:00:00Z",
            endedAtUtc = "2026-06-05T00:10:00Z",
            startElapsedRealtime = 0,
            active = false,
            baselineJson = """{"baseline":true}""",
            finalJson = """{"final":true}""",
            comparisonJson = """{"installed":[],"uninstalled":[],"updated":[]}""",
            lastHash = "h"
        )

    private fun event(
        category: String,
        eventType: String,
        timestampUtc: String = "2026-06-05T00:00:00Z",
        elapsedMs: Long = 0
    ): IntegrityEvent =
        IntegrityEvent(
            sessionId = "session-1",
            timestampUtc = timestampUtc,
            elapsedMs = elapsedMs,
            category = category,
            eventType = eventType,
            sourceCollector = "test",
            evidence = "Observed",
            payloadJson = "{}",
            previousHash = "p",
            eventHash = "h"
        )

    private fun summary(): ReportSummary =
        ReportSummary(
            sessionId = "session-1",
            startTimeUtc = "2026-06-05T00:00:00Z",
            endTimeUtc = "2026-06-05T00:10:00Z",
            sessionLengthMs = 600_000,
            totalEvents = 11,
            highPriorityFindings = listOf("Logging Interruption: 120000 ms"),
            appsOpenedCount = 1,
            appsInstalledCount = 0,
            appsRemovedCount = 0,
            settingsChangedCount = 0,
            usbEventsCount = 1,
            bluetoothPairingCount = 0,
            wifiJoinsCount = 1,
            notificationCount = 1,
            distanceMeters = 0.0,
            loggingInterruptionsCount = 1
        )
}
