package dev.alsatianconsulting.phoneintegrity.session

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectorHealthSnapshotTest {
    @Test
    fun marksPermissionBoundCollectorsMissingWhenAccessIsAbsent() {
        val payload = CollectorHealthSnapshot.payload(
            permissions = PermissionSnapshot(
                usageAccess = false,
                notificationAccess = false,
                postNotifications = false,
                fineLocation = false,
                backgroundLocation = false,
                bluetoothConnect = false,
                readPhoneState = false,
                microphone = false,
                batteryOptimizationIgnored = false,
                appStandbyBucket = "Restricted",
                backgroundRestricted = true
            ),
            events = emptyList(),
            safFolderCount = 0
        )
        val collectors = payload.collectorsByName()

        assertEquals("Permission missing", collectors.status("UsageCollector"))
        assertEquals("Permission missing", collectors.status("BluetoothBondCollector"))
        assertEquals("Permission missing", collectors.status("TelephonyCollector"))
        assertEquals("Permission missing", collectors.status("LocationCollector"))
        assertEquals("Permission missing", collectors.status("NotificationCollector"))
        assertEquals("Disabled by user", collectors.status("AudioRecorderCollector"))
        assertEquals("Disabled by user", collectors.status("ScreenRecorderCollector"))
        assertEquals(false, (payload["batteryOptimizationIgnored"] as JsonPrimitive).boolean)
        assertEquals("Restricted", payload.string("appStandbyBucket"))
        assertEquals(true, (payload["backgroundRestricted"] as JsonPrimitive).boolean)
        assertEquals("0", payload["safFolderCount"].toString())
    }

    @Test
    fun includesLastSuccessfulEventForCollector() {
        val payload = CollectorHealthSnapshot.payload(
            permissions = PermissionSnapshot(
                usageAccess = true,
                notificationAccess = true,
                postNotifications = true,
                fineLocation = true,
                backgroundLocation = true,
                bluetoothConnect = true,
                readPhoneState = true,
                microphone = false,
                batteryOptimizationIgnored = true,
                appStandbyBucket = "Active",
                backgroundRestricted = false
            ),
            events = listOf(
                event(sourceCollector = "UsageCollector", eventType = "app_foreground", elapsedMs = 10, timestampUtc = "2026-06-06T00:00:10Z"),
                event(sourceCollector = "UsageCollector", eventType = "app_background", elapsedMs = 20, timestampUtc = "2026-06-06T00:00:20Z")
            ),
            safFolderCount = 2
        )
        val usage = payload.collectorsByName().getValue("UsageCollector")

        assertEquals("Active", usage.string("status"))
        assertEquals("2026-06-06T00:00:20Z", usage.string("lastSuccessfulEventUtc"))
        assertEquals("app_background", usage.string("lastEventType"))
        assertEquals(true, (payload["batteryOptimizationIgnored"] as JsonPrimitive).boolean)
        assertEquals("Active", payload.string("appStandbyBucket"))
        assertEquals(false, (payload["backgroundRestricted"] as JsonPrimitive).boolean)
        assertEquals("2", payload["safFolderCount"].toString())
    }

    @Test
    fun marksActiveCollectorFailedWhenLatestCollectorEventIsFailure() {
        val payload = CollectorHealthSnapshot.payload(
            permissions = allPermissionsGranted(),
            events = listOf(
                event(sourceCollector = "NetworkCollector", eventType = "connectivity_changed", elapsedMs = 10, timestampUtc = "2026-06-06T00:00:10Z"),
                event(
                    sourceCollector = "NetworkCollector",
                    eventType = "network_poll_failed",
                    elapsedMs = 20,
                    timestampUtc = "2026-06-06T00:00:20Z",
                    evidence = "Failed"
                )
            ),
            safFolderCount = 1
        )
        val network = payload.collectorsByName().getValue("NetworkCollector")

        assertEquals("Failed", network.string("status"))
        assertEquals("2026-06-06T00:00:10Z", network.string("lastSuccessfulEventUtc"))
        assertEquals("connectivity_changed", network.string("lastEventType"))
        assertEquals("2026-06-06T00:00:20Z", network.string("lastFailureEventUtc"))
        assertEquals("network_poll_failed", network.string("lastFailureEventType"))
    }

    @Test
    fun marksCollectorActiveWhenSuccessIsNewerThanPriorFailure() {
        val payload = CollectorHealthSnapshot.payload(
            permissions = allPermissionsGranted(),
            events = listOf(
                event(
                    sourceCollector = "NetworkCollector",
                    eventType = "network_poll_failed",
                    elapsedMs = 20,
                    timestampUtc = "2026-06-06T00:00:20Z",
                    evidence = "Failed"
                ),
                event(sourceCollector = "NetworkCollector", eventType = "connectivity_changed", elapsedMs = 30, timestampUtc = "2026-06-06T00:00:30Z")
            ),
            safFolderCount = 1
        )
        val network = payload.collectorsByName().getValue("NetworkCollector")

        assertEquals("Active", network.string("status"))
        assertEquals("2026-06-06T00:00:30Z", network.string("lastSuccessfulEventUtc"))
        assertEquals("connectivity_changed", network.string("lastEventType"))
        assertEquals("2026-06-06T00:00:20Z", network.string("lastFailureEventUtc"))
    }

    private fun event(
        sourceCollector: String,
        eventType: String,
        elapsedMs: Long,
        timestampUtc: String,
        evidence: String = "Observed"
    ) = IntegrityEvent(
        sessionId = "session",
        timestampUtc = timestampUtc,
        elapsedMs = elapsedMs,
        category = "Test",
        eventType = eventType,
        sourceCollector = sourceCollector,
        evidence = evidence,
        payloadJson = "{}",
        previousHash = "previous",
        eventHash = "event"
    )

    private fun allPermissionsGranted(): PermissionSnapshot =
        PermissionSnapshot(
            usageAccess = true,
            notificationAccess = true,
            postNotifications = true,
            fineLocation = true,
            backgroundLocation = true,
            bluetoothConnect = true,
            readPhoneState = true,
            microphone = false,
            batteryOptimizationIgnored = true,
            appStandbyBucket = "Active",
            backgroundRestricted = false
        )

    private fun JsonObject.collectorsByName(): Map<String, JsonObject> {
        val collectors = this["collectors"] as JsonArray
        return collectors
            .map { it as JsonObject }
            .associateBy { it.string("collector") }
            .also { assertTrue(it.size >= 18) }
    }

    private fun Map<String, JsonObject>.status(collector: String): String =
        getValue(collector).string("status")

    private fun JsonObject.string(key: String): String =
        (getValue(key) as JsonPrimitive).content
}
