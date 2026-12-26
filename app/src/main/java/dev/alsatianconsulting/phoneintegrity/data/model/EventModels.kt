package dev.alsatianconsulting.phoneintegrity.data.model

import kotlinx.serialization.Serializable

enum class EvidenceLabel { Observed, Inferred, Unavailable }

@Serializable
data class IntegrityEvent(
    val id: Long = 0,
    val sessionId: String,
    val timestampUtc: String,
    val elapsedMs: Long,
    val category: String,
    val eventType: String,
    val sourceCollector: String,
    val evidence: String,
    val confidence: Double? = null,
    val payloadJson: String,
    val previousHash: String,
    val eventHash: String
)

@Serializable
data class SessionSnapshot(
    val sessionId: String,
    val timestampUtc: String,
    val packages: List<AppSnapshot> = emptyList(),
    val permissions: Map<String, Boolean> = emptyMap(),
    val device: Map<String, String> = emptyMap(),
    val battery: Map<String, String> = emptyMap(),
    val settings: Map<String, String> = emptyMap()
)

@Serializable
data class AppSnapshot(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val installerSource: String?,
    val firstInstallTime: Long,
    val lastUpdateTime: Long
)

@Serializable
data class AppDiff(
    val installed: List<AppSnapshot>,
    val uninstalled: List<AppSnapshot>,
    val updated: List<AppSnapshot>,
    val permissionChanges: List<StateChange> = emptyList(),
    val settingsChanges: List<StateChange> = emptyList(),
    val batteryChanges: List<StateChange> = emptyList()
)

@Serializable
data class StateChange(
    val key: String,
    val baseline: String,
    val final: String
)

@Serializable
data class ReportSummary(
    val sessionId: String,
    val startTimeUtc: String,
    val endTimeUtc: String?,
    val sessionLengthMs: Long,
    val totalEvents: Int,
    val highPriorityFindings: List<String>,
    val appsOpenedCount: Int,
    val appsInstalledCount: Int,
    val appsRemovedCount: Int,
    val settingsChangedCount: Int,
    val usbEventsCount: Int,
    val bluetoothPairingCount: Int,
    val wifiJoinsCount: Int,
    val notificationCount: Int,
    val distanceMeters: Double,
    val loggingInterruptionsCount: Int
)

@Serializable
data class GpsFix(
    val timestampUtc: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val provider: String?
)

@Serializable
data class HeartbeatGap(
    val previousTimestampUtc: String,
    val nextTimestampUtc: String,
    val gapMs: Long,
    val evidence: String,
    val cause: String
)
