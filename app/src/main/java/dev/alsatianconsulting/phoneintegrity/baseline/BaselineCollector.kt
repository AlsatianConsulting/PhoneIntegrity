package dev.alsatianconsulting.phoneintegrity.baseline

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.view.inputmethod.InputMethodManager
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.Instant

/** Takes a [DeviceBaseline] of this phone. Reads only; changes nothing on the phone. */
class BaselineCollector(private val context: Context) {

    fun capture(id: String, label: String, takenAtUtc: String): DeviceBaseline {
        val (rot, note) = attest()
        return DeviceBaseline(
            id = id,
            takenAtUtc = takenAtUtc,
            label = label,
            build = buildInfo(),
            rootOfTrust = rot,
            attestationNote = note,
            apps = apps(),
            userCaCertificates = userCaCertificates(),
            deviceAdmins = deviceAdmins(),
            accessibilityServices = secureList("enabled_accessibility_services"),
            notificationListeners = secureList("enabled_notification_listeners"),
            enabledInputMethods = inputMethods(),
            defaultInputMethod = secure(Settings.Secure.DEFAULT_INPUT_METHOD),
            security = security(),
            profileCount = runCatching { context.getSystemService(UserManager::class.java).userProfiles.size }.getOrDefault(1),
            rootIndicators = rootIndicators()
        )
    }

    private fun buildInfo(): Map<String, String> = linkedMapOf(
        "fingerprint" to Build.FINGERPRINT,
        "tags" to Build.TAGS,
        "type" to Build.TYPE,
        "securityPatch" to Build.VERSION.SECURITY_PATCH,
        "release" to Build.VERSION.RELEASE,
        "sdk" to Build.VERSION.SDK_INT.toString(),
        "bootloader" to Build.BOOTLOADER,
        "radio" to (Build.getRadioVersion() ?: BaselineComparer.UNAVAILABLE),
        "manufacturer" to Build.MANUFACTURER,
        "model" to Build.MODEL
    )

    /**
     * A fresh hardware-backed key with an attestation challenge; its certificate carries the boot
     * state the secure hardware saw. The key is deleted afterwards.
     */
    private fun attest(): Pair<RootOfTrust?, String?> {
        val alias = "phone_integrity_baseline_attest"
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return try {
            val challenge = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val gen = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            gen.initialize(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setAttestationChallenge(challenge)
                    .build()
            )
            gen.generateKeyPair()
            val chain = ks.getCertificateChain(alias)?.map { it as X509Certificate }.orEmpty()
            val leaf = chain.firstOrNull() ?: return null to "No attestation certificate"
            val ext = leaf.getExtensionValue(AttestationParser.OID) ?: return null to "The certificate has no attestation record"
            val rootKey = chain.lastOrNull()?.publicKey?.encoded?.let(AttestationParser::sha256Hex)
            val parsed = AttestationParser.parse(ext, rootKey) ?: return null to "The attestation record could not be read"
            if (!parsed.challenge.contentEquals(challenge)) return null to "The attestation answered another challenge"
            parsed.rootOfTrust to null
        } catch (e: Exception) {
            null to "Attestation failed: ${e.javaClass.simpleName}"
        } finally {
            runCatching { ks.deleteEntry(alias) }
        }
    }

    private fun apps(): List<BaselineApp> {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
        val infos: List<PackageInfo> = if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(flags.toInt())
        }
        return infos.map { info ->
            val ai = info.applicationInfo
            val signers = runCatching {
                val si = info.signingInfo
                val certs = if (si == null) emptyArray() else if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
                certs.map { sha256(it.toByteArray()) }.distinct().sorted()
            }.getOrDefault(emptyList())
            BaselineApp(
                packageName = info.packageName,
                label = ai?.loadLabel(pm)?.toString() ?: info.packageName,
                versionName = info.versionName,
                versionCode = info.longVersionCode,
                installer = runCatching { pm.getInstallSourceInfo(info.packageName).installingPackageName }.getOrNull(),
                firstInstallTime = info.firstInstallTime,
                lastUpdateTime = info.lastUpdateTime,
                signers = signers,
                system = ai != null && (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                enabled = ai?.enabled ?: true
            )
        }.sortedBy { it.packageName }
    }

    /** CA certificates the user (or someone with the phone) added: AndroidCAStore aliases "user:...". */
    private fun userCaCertificates(): List<CertificateInfo> = runCatching {
        val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        ks.aliases().toList().filter { it.startsWith("user:") }.mapNotNull { alias ->
            val c = ks.getCertificate(alias) as? X509Certificate ?: return@mapNotNull null
            CertificateInfo(
                alias = alias,
                subject = c.subjectX500Principal.name,
                issuer = c.issuerX500Principal.name,
                sha256 = sha256(c.encoded),
                notAfterUtc = Instant.ofEpochMilli(c.notAfter.time).toString()
            )
        }.sortedBy { it.sha256 }
    }.getOrDefault(emptyList())

    private fun deviceAdmins(): List<String> = runCatching {
        context.getSystemService(DevicePolicyManager::class.java).activeAdmins.orEmpty().map { it.flattenToShortString() }.sorted()
    }.getOrDefault(emptyList())

    private fun inputMethods(): List<String> = runCatching {
        context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.id }.sorted()
    }.getOrDefault(emptyList())

    private fun security(): Map<String, String> {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val vpn = runCatching {
            @Suppress("DEPRECATION")
            cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }.toString()
        }.getOrDefault(BaselineComparer.UNAVAILABLE)
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        return linkedMapOf(
            "lockScreenSecure" to runCatching { context.getSystemService(KeyguardManager::class.java).isDeviceSecure.toString() }.getOrDefault(BaselineComparer.UNAVAILABLE),
            "storageEncryption" to runCatching { dpm.storageEncryptionStatus.toString() }.getOrDefault(BaselineComparer.UNAVAILABLE),
            "developerOptions" to global(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED),
            "adbEnabled" to global(Settings.Global.ADB_ENABLED),
            "adbWifiEnabled" to global("adb_wifi_enabled"),
            "httpProxy" to (runCatching { cm.defaultProxy?.let { "${it.host}:${it.port}" } ?: "none" }.getOrDefault(BaselineComparer.UNAVAILABLE)),
            "privateDnsMode" to global("private_dns_mode"),
            "privateDnsHost" to global("private_dns_specifier"),
            "vpnActive" to vpn,
            "installNonMarketApps" to secure("install_non_market_apps").orUnavailable()
        )
    }

    private fun rootIndicators(): List<String> {
        val out = mutableListOf<String>()
        listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/sbin/su", "/vendor/bin/su", "/debug_ramdisk/su")
            .filter { runCatching { File(it).exists() }.getOrDefault(false) }
            .forEach { out += "su binary at $it" }
        val pm = context.packageManager
        listOf("com.topjohnwu.magisk", "io.github.huskydg.magisk", "me.weishu.kernelsu", "eu.chainfire.supersu", "com.kingroot.kinguser")
            .filter { runCatching { pm.getPackageInfo(it, 0); true }.getOrDefault(false) }
            .forEach { out += "root manager app $it" }
        if (Build.TAGS?.contains("test-keys") == true) out += "build signed with test-keys"
        return out.sorted()
    }

    private fun secure(key: String): String? = runCatching { Settings.Secure.getString(context.contentResolver, key) }.getOrNull()
    private fun global(key: String): String = runCatching { Settings.Global.getString(context.contentResolver, key) ?: "unset" }.getOrDefault(BaselineComparer.UNAVAILABLE)
    private fun String?.orUnavailable() = this ?: BaselineComparer.UNAVAILABLE

    /** A colon-separated component list from Settings.Secure; null when Android will not say. */
    private fun secureList(key: String): List<String>? = runCatching {
        Settings.Secure.getString(context.contentResolver, key)
    }.fold(
        onSuccess = { raw -> raw.orEmpty().split(':').map { it.trim() }.filter { it.isNotEmpty() }.sorted() },
        onFailure = { null } // Android refused: unknown, not empty
    )

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
