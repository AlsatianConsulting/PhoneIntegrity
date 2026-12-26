package dev.alsatianconsulting.phoneintegrity.baseline

import kotlinx.serialization.Serializable

/**
 * A standalone record of the phone's security posture, taken whenever the owner chooses, with no
 * recording session: before handing the phone over (a border crossing, a repair shop, a seizure)
 * and again when it comes back. Two baselines are compared by [BaselineComparer].
 *
 * Everything here is read through public Android APIs. A value Android does not let an app read is
 * recorded as unavailable, never guessed.
 */
@Serializable
data class DeviceBaseline(
    val id: String,
    val takenAtUtc: String,
    val label: String = "",
    val build: Map<String, String> = emptyMap(),
    /** From hardware key attestation; null when the phone gave none. */
    val rootOfTrust: RootOfTrust? = null,
    val attestationNote: String? = null,
    val apps: List<BaselineApp> = emptyList(),
    val userCaCertificates: List<CertificateInfo> = emptyList(),
    val deviceAdmins: List<String> = emptyList(),
    val accessibilityServices: List<String>? = null,
    val notificationListeners: List<String>? = null,
    val enabledInputMethods: List<String> = emptyList(),
    val defaultInputMethod: String? = null,
    /** Lock screen, encryption, ADB, proxy, private DNS, VPN: name -> value ("Unavailable" when unreadable). */
    val security: Map<String, String> = emptyMap(),
    /** Profiles of this user (a work profile adds one). */
    val profileCount: Int = 1,
    val rootIndicators: List<String> = emptyList()
)

@Serializable
data class BaselineApp(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val installer: String?,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    /** SHA-256 of each signing certificate, lower-case hex. */
    val signers: List<String> = emptyList(),
    val system: Boolean = false,
    val enabled: Boolean = true
)

@Serializable
data class CertificateInfo(
    val alias: String,
    val subject: String,
    val issuer: String,
    val sha256: String,
    val notAfterUtc: String?
)

/**
 * The boot state the phone's secure hardware signs into an attestation certificate (Android key
 * attestation, RootOfTrust). verifiedBootState: Verified (locked, stock-signed OS), SelfSigned
 * (locked, custom key), Unverified (bootloader unlocked), Failed.
 */
@Serializable
data class RootOfTrust(
    val deviceLocked: Boolean,
    val verifiedBootState: String,
    val verifiedBootKeySha256: String,
    val securityLevel: String,
    val osVersion: Int? = null,
    val osPatchLevel: Int? = null,
    val bootPatchLevel: Int? = null,
    val vendorPatchLevel: Int? = null,
    /** SHA-256 of the attestation chain's root public key: Google's for a genuine device. */
    val chainRootKeySha256: String? = null
)

@Serializable
enum class Severity { High, Medium, Info }

@Serializable
data class BaselineFinding(
    val severity: Severity,
    val area: String,
    val title: String,
    val detail: String
)

@Serializable
data class BaselineComparison(
    val beforeId: String,
    val beforeTakenAtUtc: String,
    val afterId: String,
    val afterTakenAtUtc: String,
    val findings: List<BaselineFinding>
) {
    val high: Int get() = findings.count { it.severity == Severity.High }
    val medium: Int get() = findings.count { it.severity == Severity.Medium }
}
