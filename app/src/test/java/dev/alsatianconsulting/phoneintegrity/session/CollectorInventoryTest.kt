package dev.alsatianconsulting.phoneintegrity.session

import dev.alsatianconsulting.phoneintegrity.collectors.AudioRecorderCollector
import dev.alsatianconsulting.phoneintegrity.collectors.ScreenRecorderCollector
import dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectorInventoryTest {
    @Test
    fun activeCollectorNamesFollowPermissionGatedCollectorStates() {
        val activeNames = CollectorInventory.activeCollectorNames(
            permissions(
                usageAccess = true,
                notificationAccess = false,
                fineLocation = true,
                backgroundLocation = false,
                bluetoothConnect = true,
                readPhoneState = false
            )
        )

        assertTrue(activeNames.contains("UsageCollector"))
        assertTrue(activeNames.contains("BluetoothBondCollector"))
        assertFalse(activeNames.contains("NotificationCollector"))
        assertFalse(activeNames.contains("LocationCollector"))
        assertFalse(activeNames.contains("TelephonyCollector"))
        assertFalse(activeNames.contains("AudioRecorderCollector"))
        assertFalse(activeNames.contains("ScreenRecorderCollector"))
    }

    @Test
    fun statesIncludeDisabledOptionalCollectorsAndNotificationCollector() {
        val states = CollectorInventory.states(permissions()).associateBy { it.name }

        assertEquals("Active", states.getValue("NotificationCollector").status)
        assertEquals("Disabled by user", states.getValue(AudioRecorderCollector.NAME).status)
        assertEquals("Disabled by user", states.getValue(ScreenRecorderCollector.NAME).status)
        assertEquals(true, states.getValue(AudioRecorderCollector.NAME).detail.contains("explicit user opt-in"))
        assertEquals(true, states.getValue(AudioRecorderCollector.NAME).detail.contains("visible microphone notification"))
        assertEquals(true, states.getValue(AudioRecorderCollector.NAME).detail.contains("encrypted audio chunks"))
        assertEquals(true, states.getValue(ScreenRecorderCollector.NAME).detail.contains("MediaProjection consent"))
        assertEquals(true, states.getValue(ScreenRecorderCollector.NAME).detail.contains("visible screen-recording notification"))
        assertEquals(true, states.getValue(ScreenRecorderCollector.NAME).detail.contains("encrypted recordings"))
        assertEquals(18, states.size)
    }

    @Test
    fun enabledAudioCollectorFollowsMicrophonePermission() {
        val missing = CollectorInventory.states(permissions(microphone = false), audioEnabled = true)
            .associateBy { it.name }
        val granted = CollectorInventory.states(permissions(microphone = true), audioEnabled = true)
            .associateBy { it.name }

        assertEquals("Permission missing", missing.getValue(AudioRecorderCollector.NAME).status)
        assertEquals("Active", granted.getValue(AudioRecorderCollector.NAME).status)
        assertTrue(CollectorInventory.activeCollectorNames(permissions(microphone = true), audioEnabled = true).contains(AudioRecorderCollector.NAME))
    }

    @Test
    fun enabledScreenRecorderFollowsMediaProjectionConsent() {
        val missing = CollectorInventory.states(permissions(), screenEnabled = true, screenConsentAvailable = false)
            .associateBy { it.name }
        val granted = CollectorInventory.states(permissions(), screenEnabled = true, screenConsentAvailable = true)
            .associateBy { it.name }

        assertEquals("Permission missing", missing.getValue(ScreenRecorderCollector.NAME).status)
        assertEquals("Active", granted.getValue(ScreenRecorderCollector.NAME).status)
        assertTrue(
            CollectorInventory.activeCollectorNames(
                permissions(),
                screenEnabled = true,
                screenConsentAvailable = true
            ).contains(ScreenRecorderCollector.NAME)
        )
    }

    private fun permissions(
        usageAccess: Boolean = true,
        notificationAccess: Boolean = true,
        fineLocation: Boolean = true,
        backgroundLocation: Boolean = true,
        bluetoothConnect: Boolean = true,
        readPhoneState: Boolean = true,
        microphone: Boolean = false
    ): PermissionSnapshot =
        PermissionSnapshot(
            usageAccess = usageAccess,
            notificationAccess = notificationAccess,
            postNotifications = true,
            fineLocation = fineLocation,
            backgroundLocation = backgroundLocation,
            bluetoothConnect = bluetoothConnect,
            readPhoneState = readPhoneState,
            microphone = microphone,
            batteryOptimizationIgnored = true,
            appStandbyBucket = "Active",
            backgroundRestricted = false
        )
}
