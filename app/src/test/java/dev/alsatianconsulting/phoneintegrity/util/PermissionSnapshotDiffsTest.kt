package dev.alsatianconsulting.phoneintegrity.util

import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionSnapshotDiffsTest {
    @Test
    fun reportsLostAndGainedAccess() {
        val previous = snapshot(
            usageAccess = true,
            notificationAccess = true,
            fineLocation = false,
            backgroundLocation = false,
            batteryOptimizationIgnored = true
        )
        val current = snapshot(
            usageAccess = false,
            notificationAccess = true,
            fineLocation = true,
            backgroundLocation = false,
            batteryOptimizationIgnored = false
        )

        val diff = PermissionSnapshotDiffs.between(previous, current)

        assertEquals(listOf("usageAccess", "batteryOptimizationIgnored"), diff.lostAccess)
        assertEquals(listOf("fineLocation"), diff.gainedAccess)
    }

    @Test
    fun reportsNoChangesForIdenticalSnapshots() {
        val snapshot = snapshot(
            usageAccess = true,
            notificationAccess = true,
            fineLocation = true,
            backgroundLocation = true,
            batteryOptimizationIgnored = true
        )

        val diff = PermissionSnapshotDiffs.between(snapshot, snapshot)

        assertEquals(emptyList<String>(), diff.lostAccess)
        assertEquals(emptyList<String>(), diff.gainedAccess)
    }

    @Test
    fun classifiesExplicitLossEventTypes() {
        assertEquals("usage_access_disabled", PermissionAccessLossClassifier.classify("usageAccess")?.eventType)
        assertEquals("notification_access_disabled", PermissionAccessLossClassifier.classify("notificationAccess")?.eventType)
        assertEquals("location_disabled", PermissionAccessLossClassifier.classify("fineLocation")?.eventType)
        assertEquals("background_location_revoked", PermissionAccessLossClassifier.classify("backgroundLocation")?.eventType)
        assertEquals("bluetooth_permission_revoked", PermissionAccessLossClassifier.classify("bluetoothConnect")?.eventType)
        assertEquals("microphone_permission_revoked", PermissionAccessLossClassifier.classify("microphone")?.eventType)
        assertEquals("battery_optimization_enabled", PermissionAccessLossClassifier.classify("batteryOptimizationIgnored")?.eventType)
        assertEquals(null, PermissionAccessLossClassifier.classify("unknownAccess"))
    }

    private fun snapshot(
        usageAccess: Boolean,
        notificationAccess: Boolean,
        fineLocation: Boolean,
        backgroundLocation: Boolean,
        batteryOptimizationIgnored: Boolean
    ): PermissionSnapshot =
        PermissionSnapshot(
            usageAccess = usageAccess,
            notificationAccess = notificationAccess,
            postNotifications = true,
            fineLocation = fineLocation,
            backgroundLocation = backgroundLocation,
            bluetoothConnect = true,
            readPhoneState = true,
            microphone = false,
            batteryOptimizationIgnored = batteryOptimizationIgnored,
            appStandbyBucket = "Active",
            backgroundRestricted = false
        )
}
