package dev.alsatianconsulting.phoneintegrity.data

import dev.alsatianconsulting.phoneintegrity.data.model.AppSnapshot
import dev.alsatianconsulting.phoneintegrity.data.model.SessionSnapshot
import dev.alsatianconsulting.phoneintegrity.data.repository.DiffEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class DiffEngineTest {
    @Test
    fun detectsInstalledUninstalledAndUpdatedApps() {
        val oldOnly = app("old.only", 1)
        val unchanged = app("same", 1)
        val updatedOld = app("updated", 1)
        val updatedNew = app("updated", 2)
        val newOnly = app("new.only", 1)

        val diff = DiffEngine.diffApps(
            baseline = listOf(oldOnly, unchanged, updatedOld),
            final = listOf(unchanged, updatedNew, newOnly)
        )

        assertEquals(listOf("new.only"), diff.installed.map { it.packageName })
        assertEquals(listOf("old.only"), diff.uninstalled.map { it.packageName })
        assertEquals(listOf("updated"), diff.updated.map { it.packageName })
    }

    @Test
    fun snapshotDiffIncludesPermissionSettingsAndBatteryChanges() {
        val baseline = SessionSnapshot(
            sessionId = "session",
            timestampUtc = "2026-06-05T00:00:00Z",
            packages = listOf(app("same", 1)),
            permissions = mapOf("usageAccess" to true, "fineLocation" to true),
            settings = mapOf("adbEnabled" to "false", "airplaneModeOn" to "false"),
            battery = mapOf("batteryOptimizationIgnored" to "true", "appStandbyBucket" to "Active")
        )
        val final = baseline.copy(
            timestampUtc = "2026-06-05T00:10:00Z",
            packages = listOf(app("same", 2), app("new", 1)),
            permissions = mapOf("usageAccess" to false, "fineLocation" to true),
            settings = mapOf("adbEnabled" to "true", "airplaneModeOn" to "false"),
            battery = mapOf("batteryOptimizationIgnored" to "false", "appStandbyBucket" to "Restricted")
        )

        val diff = DiffEngine.diffSnapshots(baseline, final)

        assertEquals(listOf("new"), diff.installed.map { it.packageName })
        assertEquals(listOf("same"), diff.updated.map { it.packageName })
        assertEquals(listOf("usageAccess"), diff.permissionChanges.map { it.key })
        assertEquals("true", diff.permissionChanges.single().baseline)
        assertEquals("false", diff.permissionChanges.single().final)
        assertEquals(listOf("adbEnabled"), diff.settingsChanges.map { it.key })
        assertEquals(listOf("appStandbyBucket", "batteryOptimizationIgnored"), diff.batteryChanges.map { it.key })
    }

    private fun app(packageName: String, versionCode: Long): AppSnapshot =
        AppSnapshot(packageName, packageName, versionCode.toString(), versionCode, null, 1L, versionCode)
}
