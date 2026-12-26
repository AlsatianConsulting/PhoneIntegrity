package dev.alsatianconsulting.phoneintegrity.baseline

import dev.alsatianconsulting.phoneintegrity.export.BaselineExport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaselineComparerTest {

    private val rot = RootOfTrust(true, "Verified", "aa", "TrustedEnvironment", 160000, 202611, 20261105, 20261105, "g")
    private fun app(p: String, signer: String = "s1", installer: String? = "com.android.vending", v: Long = 1, first: Long = 10, system: Boolean = false) =
        BaselineApp(p, p, "1.$v", v, installer, first, first, listOf(signer), system)

    private val before = DeviceBaseline(
        id = "a", takenAtUtc = "2026-12-01T10:00:00Z",
        build = mapOf("tags" to "release-keys", "securityPatch" to "2026-11-05", "fingerprint" to "fp1"),
        rootOfTrust = rot,
        apps = listOf(app("com.example.mail"), app("com.example.bank"), app("com.example.old")),
        deviceAdmins = emptyList(),
        accessibilityServices = emptyList(),
        notificationListeners = listOf("com.example.watch/.Listener"),
        enabledInputMethods = listOf("com.google.android.inputmethod.latin/.LatinIME"),
        defaultInputMethod = "com.google.android.inputmethod.latin/.LatinIME",
        security = mapOf("lockScreenSecure" to "true", "adbEnabled" to "0", "httpProxy" to "none"),
        profileCount = 1
    )

    @Test
    fun nothingChangedGivesNoFindings() {
        assertTrue(BaselineComparer.compare(before, before.copy(id = "b")).findings.isEmpty())
    }

    @Test
    fun aTamperedPhoneIsRankedHighFirst() {
        val after = before.copy(
            id = "b", takenAtUtc = "2026-12-03T10:00:00Z",
            rootOfTrust = rot.copy(deviceLocked = false, verifiedBootState = "Unverified", verifiedBootKeySha256 = "bb", osPatchLevel = 202609),
            apps = listOf(
                app("com.example.mail", signer = "evil"),       // re-signed
                app("com.example.bank", v = 2),                  // updated (info)
                app("com.spy.agent", installer = null)           // sideloaded
            ),
            userCaCertificates = listOf(CertificateInfo("user:abc.0", "CN=Inspect", "CN=Inspect", "ff", null)),
            deviceAdmins = listOf("com.spy.agent/.Admin"),
            accessibilityServices = listOf("com.spy.agent/.Reader"),
            enabledInputMethods = before.enabledInputMethods + "com.spy.agent/.Keys",
            security = mapOf("lockScreenSecure" to "false", "adbEnabled" to "1", "httpProxy" to "10.1.1.1:8080"),
            profileCount = 2,
            rootIndicators = listOf("root manager app com.topjohnwu.magisk")
        )
        val c = BaselineComparer.compare(before, after)
        val titles = c.findings.map { "${it.severity} ${it.title}" }
        listOf(
            "High Bootloader unlocked", "High Verified boot state changed", "High OS signed by a different key",
            "High OS security patch level went back", "High App re-signed by a different key",
            "High App installed from outside a store", "High New user CA certificate", "High New device admin",
            "High New accessibility service", "High New keyboard", "High Profile added",
            "High lockScreenSecure changed", "High Root indicator appeared",
            "Medium adbEnabled changed", "Medium httpProxy changed",
            "Info App updated", "Info App removed"
        ).forEach { assertTrue("missing: $it in $titles", it in titles) }
        // High findings come first.
        val firstNonHigh = c.findings.indexOfFirst { it.severity != Severity.High }
        assertTrue(c.findings.drop(firstNonHigh).none { it.severity == Severity.High })
        assertEquals(13, c.high)
    }

    @Test
    fun anOsUpdateIsInformationNotAlarm() {
        val after = before.copy(
            id = "b", build = before.build + ("securityPatch" to "2026-12-05") + ("fingerprint" to "fp2"),
            rootOfTrust = rot.copy(osPatchLevel = 202612, bootPatchLevel = 20261205, vendorPatchLevel = 20261205)
        )
        val c = BaselineComparer.compare(before, after)
        assertTrue(c.findings.isNotEmpty())
        assertTrue(c.findings.all { it.severity == Severity.Info })
    }

    @Test
    fun listsAndroidWouldNotShowAreNotCompared() {
        val after = before.copy(id = "b", notificationListeners = null)
        assertTrue(BaselineComparer.compare(before, after).findings.none { it.area == "Notifications" })
    }

    @Test
    fun exportCsvQuotesCells() {
        val c = BaselineComparison("a", "t1", "b", "t2", listOf(BaselineFinding(Severity.High, "Apps", "x", "a, \"b\"")))
        assertEquals("severity,area,title,detail\nHigh,Apps,x,\"a, \"\"b\"\"\"\n", BaselineExport.csv(c))
    }
}
