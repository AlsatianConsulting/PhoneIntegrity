package dev.alsatianconsulting.phoneintegrity.data

import dev.alsatianconsulting.phoneintegrity.data.repository.permissionSnapshotMap
import dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test

class SnapshotBuilderTest {
    @Test
    fun permissionSnapshotMapIncludesAllTrackedAccessAndDeveloperSignals() {
        val permissions = PermissionSnapshot(
            usageAccess = true,
            notificationAccess = false,
            postNotifications = true,
            fineLocation = false,
            backgroundLocation = true,
            bluetoothConnect = false,
            readPhoneState = true,
            microphone = false,
            batteryOptimizationIgnored = true,
            appStandbyBucket = "Restricted",
            backgroundRestricted = true
        )

        val map = permissionSnapshotMap(
            permissionSnapshot = permissions,
            developerOptionsEnabled = true,
            adbEnabled = false
        )

        assertEquals(true, map.getValue("usageAccess"))
        assertEquals(false, map.getValue("notificationAccess"))
        assertEquals(true, map.getValue("postNotifications"))
        assertEquals(false, map.getValue("fineLocation"))
        assertEquals(true, map.getValue("backgroundLocation"))
        assertEquals(false, map.getValue("bluetoothConnect"))
        assertEquals(true, map.getValue("readPhoneState"))
        assertEquals(false, map.getValue("microphone"))
        assertEquals(true, map.getValue("batteryOptimizationIgnored"))
        assertEquals(true, map.getValue("backgroundRestricted"))
        assertEquals(true, map.getValue("developerOptionsEnabled"))
        assertEquals(false, map.getValue("adbEnabled"))
        assertEquals(12, map.size)
    }
}
