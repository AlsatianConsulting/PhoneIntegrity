package dev.alsatianconsulting.phoneintegrity.baseline

/**
 * What changed between two baselines, as findings. Severity says how much a change matters for a
 * phone that was out of the owner's hands, not whether it is proof of anything:
 *
 *  High   - a change that gives someone lasting access or hides the phone's state: bootloader
 *           unlocked or OS re-signed, a security patch level gone back, an app re-signed by another
 *           key, a new CA certificate, device admin, accessibility service, notification listener
 *           or keyboard, a new profile, the lock screen removed, root appearing.
 *  Medium - worth a look: apps installed, reinstalled or from another installer, a proxy, private
 *           DNS or VPN change, ADB or developer options turned on, a system app enabled or disabled.
 *  Info   - ordinary change: app updates, removals, an OS update.
 */
object BaselineComparer {

    fun compare(before: DeviceBaseline, after: DeviceBaseline): BaselineComparison {
        val f = mutableListOf<BaselineFinding>()
        bootState(before, after, f)
        build(before, after, f)
        apps(before, after, f)
        setChange(f, "Certificates", "user CA certificate",
            before.userCaCertificates.associate { it.sha256 to "${it.subject} (${it.alias})" },
            after.userCaCertificates.associate { it.sha256 to "${it.subject} (${it.alias})" },
            added = Severity.High, removed = Severity.Info,
            why = "A user CA certificate lets whoever holds its key read this phone's encrypted web traffic.")
        setChange(f, "Device admin", "device admin", before.deviceAdmins.associateWith { it },
            after.deviceAdmins.associateWith { it }, Severity.High, Severity.Medium,
            "A device admin can lock or wipe the phone and enforce policies.")
        optionalSetChange(f, "Accessibility", "accessibility service", before.accessibilityServices,
            after.accessibilityServices, "An accessibility service can read the screen and act on it.")
        optionalSetChange(f, "Notifications", "notification listener", before.notificationListeners,
            after.notificationListeners, "A notification listener reads every notification, including message text and codes.")
        setChange(f, "Keyboard", "keyboard", before.enabledInputMethods.associateWith { it },
            after.enabledInputMethods.associateWith { it }, Severity.High, Severity.Info,
            "A keyboard sees everything typed, passwords included.")
        if (before.defaultInputMethod != after.defaultInputMethod && after.defaultInputMethod != null) {
            f += BaselineFinding(Severity.High, "Keyboard", "Default keyboard changed",
                "${before.defaultInputMethod ?: "Unavailable"} -> ${after.defaultInputMethod}")
        }
        if (after.profileCount > before.profileCount) {
            f += BaselineFinding(Severity.High, "Profiles", "Profile added",
                "${before.profileCount} -> ${after.profileCount}: a work or other managed profile can be controlled by an outside administrator.")
        } else if (after.profileCount < before.profileCount) {
            f += BaselineFinding(Severity.Medium, "Profiles", "Profile removed", "${before.profileCount} -> ${after.profileCount}")
        }
        security(before, after, f)
        (after.rootIndicators - before.rootIndicators.toSet()).forEach {
            f += BaselineFinding(Severity.High, "Root", "Root indicator appeared", it)
        }
        (before.rootIndicators - after.rootIndicators.toSet()).forEach {
            f += BaselineFinding(Severity.Info, "Root", "Root indicator gone", it)
        }
        val ordered = f.sortedWith(compareBy<BaselineFinding> { it.severity.ordinal }.thenBy { it.area }.thenBy { it.title })
        return BaselineComparison(before.id, before.takenAtUtc, after.id, after.takenAtUtc, ordered)
    }

    private fun bootState(a: DeviceBaseline, b: DeviceBaseline, f: MutableList<BaselineFinding>) {
        val x = a.rootOfTrust
        val y = b.rootOfTrust
        if (x == null && y == null) return
        if (y == null) {
            f += BaselineFinding(Severity.Medium, "Boot", "Hardware attestation unavailable now",
                "It was available before (${x!!.securityLevel}). ${b.attestationNote ?: ""}".trim())
            return
        }
        if (x == null) {
            f += BaselineFinding(Severity.Info, "Boot", "Hardware attestation available now", "Not available in the earlier baseline.")
            return
        }
        if (x.deviceLocked && !y.deviceLocked) {
            f += BaselineFinding(Severity.High, "Boot", "Bootloader unlocked",
                "The secure hardware reports the bootloader unlocked; it was locked before.")
        } else if (!x.deviceLocked && y.deviceLocked) {
            f += BaselineFinding(Severity.Medium, "Boot", "Bootloader locked", "It was unlocked before.")
        }
        if (x.verifiedBootState != y.verifiedBootState) {
            val sev = if (y.verifiedBootState == "Verified") Severity.Medium else Severity.High
            f += BaselineFinding(sev, "Boot", "Verified boot state changed", "${x.verifiedBootState} -> ${y.verifiedBootState}")
        }
        if (x.verifiedBootKeySha256 != y.verifiedBootKeySha256) {
            f += BaselineFinding(Severity.High, "Boot", "OS signed by a different key",
                "The key that signs the operating system changed: another OS image was flashed. " +
                    "${x.verifiedBootKeySha256.take(16)}... -> ${y.verifiedBootKeySha256.take(16)}...")
        }
        if (x.chainRootKeySha256 != null && y.chainRootKeySha256 != null && x.chainRootKeySha256 != y.chainRootKeySha256) {
            f += BaselineFinding(Severity.High, "Boot", "Attestation root changed",
                "The attestation certificate chain now ends at a different root key.")
        }
        patch(f, "OS security patch", x.osPatchLevel, y.osPatchLevel)
        patch(f, "Boot image patch", x.bootPatchLevel, y.bootPatchLevel)
        patch(f, "Vendor patch", x.vendorPatchLevel, y.vendorPatchLevel)
    }

    private fun patch(f: MutableList<BaselineFinding>, what: String, a: Int?, b: Int?) {
        if (a == null || b == null || a == b) return
        if (b < a) f += BaselineFinding(Severity.High, "Boot", "$what level went back", "$a -> $b: an older image was installed.")
        else f += BaselineFinding(Severity.Info, "Boot", "$what level updated", "$a -> $b")
    }

    private fun build(a: DeviceBaseline, b: DeviceBaseline, f: MutableList<BaselineFinding>) {
        val keys = (a.build.keys + b.build.keys).sorted()
        for (k in keys) {
            val x = a.build[k] ?: continue
            val y = b.build[k] ?: continue
            if (x == y) continue
            val sev = when (k) {
                "tags" -> if (y.contains("test-keys")) Severity.High else Severity.Medium
                "securityPatch" -> if (y < x) Severity.High else Severity.Info
                else -> Severity.Info
            }
            f += BaselineFinding(sev, "System", "Build $k changed", "$x -> $y")
        }
    }

    private fun apps(a: DeviceBaseline, b: DeviceBaseline, f: MutableList<BaselineFinding>) {
        val before = a.apps.associateBy { it.packageName }
        val after = b.apps.associateBy { it.packageName }
        for (p in (after.keys - before.keys).sorted()) {
            val app = after.getValue(p)
            val sideloaded = !app.system && app.installer !in STORES
            f += BaselineFinding(if (sideloaded) Severity.High else Severity.Medium, "Apps",
                if (sideloaded) "App installed from outside a store" else "App installed",
                "${app.label} ($p) ${app.versionName ?: ""}, installer ${app.installer ?: "none recorded"}".trim())
        }
        for (p in (before.keys - after.keys).sorted()) {
            val app = before.getValue(p)
            f += BaselineFinding(Severity.Info, "Apps", "App removed", "${app.label} ($p)")
        }
        for (p in (before.keys intersect after.keys).sorted()) {
            val x = before.getValue(p)
            val y = after.getValue(p)
            if (x.signers.isNotEmpty() && y.signers.isNotEmpty() && x.signers.toSet() != y.signers.toSet()) {
                f += BaselineFinding(Severity.High, "Apps", "App re-signed by a different key",
                    "${y.label} ($p): the same app name now carries another developer's signature.")
            }
            if (x.firstInstallTime != y.firstInstallTime) {
                f += BaselineFinding(Severity.Medium, "Apps", "App reinstalled", "${y.label} ($p)")
            }
            if (x.installer != y.installer) {
                f += BaselineFinding(Severity.Medium, "Apps", "App installer changed",
                    "${y.label} ($p): ${x.installer ?: "none"} -> ${y.installer ?: "none"}")
            }
            if (x.enabled != y.enabled) {
                f += BaselineFinding(Severity.Medium, "Apps", if (y.enabled) "App enabled" else "App disabled", "${y.label} ($p)")
            }
            if (x.versionCode != y.versionCode) {
                val down = y.versionCode < x.versionCode
                f += BaselineFinding(if (down) Severity.Medium else Severity.Info, "Apps",
                    if (down) "App downgraded" else "App updated",
                    "${y.label} ($p): ${x.versionName ?: x.versionCode} -> ${y.versionName ?: y.versionCode}")
            }
        }
    }

    private fun security(a: DeviceBaseline, b: DeviceBaseline, f: MutableList<BaselineFinding>) {
        for (k in (a.security.keys + b.security.keys).sorted()) {
            val x = a.security[k] ?: UNAVAILABLE
            val y = b.security[k] ?: UNAVAILABLE
            if (x == y || y == UNAVAILABLE) continue
            val sev = when (k) {
                "lockScreenSecure" -> if (y == "false") Severity.High else Severity.Info
                "adbEnabled", "adbWifiEnabled", "developerOptions" -> if (y == "true" || y == "1") Severity.Medium else Severity.Info
                "httpProxy", "privateDnsMode", "privateDnsHost", "vpnActive", "alwaysOnVpn" -> Severity.Medium
                "storageEncryption" -> Severity.High
                else -> Severity.Info
            }
            f += BaselineFinding(sev, "Security", "$k changed", "$x -> $y")
        }
    }

    private fun setChange(
        f: MutableList<BaselineFinding>, area: String, what: String,
        before: Map<String, String>, after: Map<String, String>,
        added: Severity, removed: Severity, why: String
    ) {
        (after.keys - before.keys).sorted().forEach {
            f += BaselineFinding(added, area, "New $what", "${after.getValue(it)}. $why")
        }
        (before.keys - after.keys).sorted().forEach {
            f += BaselineFinding(removed, area, "${what.replaceFirstChar { c -> c.uppercase() }} removed", before.getValue(it))
        }
    }

    /** A list Android may not let the app read (null): compared only when both were read. */
    private fun optionalSetChange(
        f: MutableList<BaselineFinding>, area: String, what: String,
        before: List<String>?, after: List<String>?, why: String
    ) {
        if (before == null || after == null) return
        setChange(f, area, what, before.associateWith { it }, after.associateWith { it }, Severity.High, Severity.Info, why)
    }

    const val UNAVAILABLE = "Unavailable"

    /** Installers that are app stores; anything else (or none) is treated as sideloaded. */
    val STORES = setOf(
        "com.android.vending", "com.google.android.packageinstaller.store", "com.sec.android.app.samsungapps",
        "com.amazon.venezia", "org.fdroid.fdroid", "com.aurora.store", "com.huawei.appmarket",
        "com.motorola.ccc.ota", "com.google.android.feedback"
    )
}
