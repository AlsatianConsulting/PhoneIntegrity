package dev.alsatianconsulting.phoneintegrity.session

import dev.alsatianconsulting.phoneintegrity.collectors.AudioRecorderCollector
import dev.alsatianconsulting.phoneintegrity.collectors.ScreenRecorderCollector
import dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot

data class CollectorInventoryState(
    val name: String,
    val status: String,
    val detail: String = ""
)

object CollectorInventory {
    fun states(
        permissions: PermissionSnapshot,
        audioEnabled: Boolean = false,
        screenEnabled: Boolean = false,
        screenConsentAvailable: Boolean = false
    ): List<CollectorInventoryState> = listOf(
        CollectorInventoryState("UsageCollector", if (permissions.usageAccess) "Active" else "Permission missing"),
        CollectorInventoryState("PackageCollector", "Active"),
        CollectorInventoryState("SettingsCollector", "Active"),
        CollectorInventoryState("ScreenStateCollector", "Active"),
        CollectorInventoryState("PowerBatteryCollector", "Active"),
        CollectorInventoryState("UsbCollector", "Active"),
        CollectorInventoryState("BluetoothBondCollector", if (permissions.bluetoothConnect) "Active" else "Permission missing"),
        CollectorInventoryState("NetworkCollector", "Active"),
        CollectorInventoryState("WifiStateCollector", "Active"),
        CollectorInventoryState("VpnStateCollector", "Active"),
        CollectorInventoryState("TrafficStatsCollector", "Active"),
        CollectorInventoryState("TelephonyCollector", if (permissions.readPhoneState) "Active" else "Permission missing"),
        CollectorInventoryState("LocationCollector", locationStatus(permissions.fineLocation, permissions.backgroundLocation)),
        CollectorInventoryState("MotionSensorCollector", "Active"),
        CollectorInventoryState("NotificationCollector", if (permissions.notificationAccess) "Active" else "Permission missing"),
        CollectorInventoryState("DataActionsCollector", "Active"),
        CollectorInventoryState(AudioRecorderCollector.NAME, audioStatus(permissions.microphone, audioEnabled), AudioRecorderCollector.DETAIL),
        CollectorInventoryState(ScreenRecorderCollector.NAME, screenStatus(screenEnabled, screenConsentAvailable), ScreenRecorderCollector.DETAIL)
    )

    fun activeCollectorNames(
        permissions: PermissionSnapshot,
        audioEnabled: Boolean = false,
        screenEnabled: Boolean = false,
        screenConsentAvailable: Boolean = false
    ): List<String> =
        states(permissions, audioEnabled, screenEnabled, screenConsentAvailable)
            .filter { it.status == "Active" }
            .map { it.name }

    private fun locationStatus(fineLocation: Boolean, backgroundLocation: Boolean): String =
        when {
            !fineLocation -> "Permission missing"
            !backgroundLocation -> "Permission missing"
            else -> "Active"
        }

    private fun audioStatus(microphone: Boolean, audioEnabled: Boolean): String =
        when {
            !audioEnabled -> "Disabled by user"
            !microphone -> "Permission missing"
            else -> "Active"
        }

    private fun screenStatus(screenEnabled: Boolean, screenConsentAvailable: Boolean): String =
        when {
            !screenEnabled -> "Disabled by user"
            !screenConsentAvailable -> "Permission missing"
            else -> "Active"
        }
}
