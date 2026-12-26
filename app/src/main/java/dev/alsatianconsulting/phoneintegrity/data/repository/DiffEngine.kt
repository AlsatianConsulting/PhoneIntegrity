package dev.alsatianconsulting.phoneintegrity.data.repository

import dev.alsatianconsulting.phoneintegrity.data.model.AppDiff
import dev.alsatianconsulting.phoneintegrity.data.model.AppSnapshot
import dev.alsatianconsulting.phoneintegrity.data.model.SessionSnapshot
import dev.alsatianconsulting.phoneintegrity.data.model.StateChange

object DiffEngine {
    fun diffApps(baseline: List<AppSnapshot>, final: List<AppSnapshot>): AppDiff {
        val before = baseline.associateBy { it.packageName }
        val after = final.associateBy { it.packageName }
        val installed = after.keys.minus(before.keys).mapNotNull { after[it] }.sortedBy { it.packageName }
        val uninstalled = before.keys.minus(after.keys).mapNotNull { before[it] }.sortedBy { it.packageName }
        val updated = after.keys.intersect(before.keys)
            .mapNotNull { packageName ->
                val old = before.getValue(packageName)
                val new = after.getValue(packageName)
                new.takeIf { old.versionCode != new.versionCode || old.lastUpdateTime != new.lastUpdateTime }
            }
            .sortedBy { it.packageName }
        return AppDiff(installed, uninstalled, updated)
    }

    fun diffSnapshots(baseline: SessionSnapshot, final: SessionSnapshot): AppDiff {
        val appDiff = diffApps(baseline.packages, final.packages)
        return appDiff.copy(
            permissionChanges = diffStringMaps(
                baseline.permissions.mapValues { it.value.toString() },
                final.permissions.mapValues { it.value.toString() }
            ),
            settingsChanges = diffStringMaps(baseline.settings, final.settings),
            batteryChanges = diffStringMaps(baseline.battery, final.battery)
        )
    }

    private fun diffStringMaps(baseline: Map<String, String>, final: Map<String, String>): List<StateChange> =
        (baseline.keys + final.keys)
            .distinct()
            .sorted()
            .mapNotNull { key ->
                val before = baseline[key] ?: "Unavailable"
                val after = final[key] ?: "Unavailable"
                StateChange(key, before, after).takeIf { before != after }
            }
}
