package dev.alsatianconsulting.phoneintegrity.util

data class PermissionAccessLoss(
    val accessKey: String,
    val eventType: String,
    val finding: String
)

object PermissionAccessLossClassifier {
    fun classify(lostAccess: String): PermissionAccessLoss? =
        when (lostAccess) {
            "usageAccess" -> PermissionAccessLoss(lostAccess, "usage_access_disabled", "Usage Access disabled")
            "notificationAccess" -> PermissionAccessLoss(lostAccess, "notification_access_disabled", "Notification Access disabled")
            "postNotifications" -> PermissionAccessLoss(lostAccess, "post_notifications_permission_revoked", "Notification permission revoked")
            "fineLocation" -> PermissionAccessLoss(lostAccess, "location_disabled", "Location permission revoked or disabled")
            "backgroundLocation" -> PermissionAccessLoss(lostAccess, "background_location_revoked", "Background Location revoked")
            "bluetoothConnect" -> PermissionAccessLoss(lostAccess, "bluetooth_permission_revoked", "Bluetooth permission revoked")
            "readPhoneState" -> PermissionAccessLoss(lostAccess, "phone_state_permission_revoked", "Phone state permission revoked")
            "microphone" -> PermissionAccessLoss(lostAccess, "microphone_permission_revoked", "Microphone permission revoked")
            "batteryOptimizationIgnored" -> PermissionAccessLoss(lostAccess, "battery_optimization_enabled", "Battery optimization enabled")
            "mediaLibrary" -> PermissionAccessLoss(lostAccess, "media_permission_revoked", "Photos, videos and audio permission revoked")
            else -> null
        }

    fun eventTypes(): Set<String> = eventTypes

    private val eventTypes = setOf(
        "usage_access_disabled",
        "notification_access_disabled",
        "post_notifications_permission_revoked",
        "location_disabled",
        "background_location_revoked",
        "bluetooth_permission_revoked",
        "phone_state_permission_revoked",
        "microphone_permission_revoked",
        "battery_optimization_enabled",
        "media_permission_revoked"
    )
}
