package dev.alsatianconsulting.phoneintegrity.data.repository

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import dev.alsatianconsulting.phoneintegrity.data.model.AppSnapshot
import dev.alsatianconsulting.phoneintegrity.data.model.SessionSnapshot
import dev.alsatianconsulting.phoneintegrity.util.DeviceInfo
import dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot
import dev.alsatianconsulting.phoneintegrity.util.Permissions
import dev.alsatianconsulting.phoneintegrity.util.Time

class SnapshotBuilder(private val context: Context) {
    fun capture(sessionId: String): SessionSnapshot {
        val permissionSnapshot = Permissions.snapshot(context)
        return SessionSnapshot(
            sessionId = sessionId,
            timestampUtc = Time.utcNow(),
            packages = installedPackages(),
            permissions = permissionSnapshotMap(
                permissionSnapshot = permissionSnapshot,
                developerOptionsEnabled = developerOptionsEnabled(),
                adbEnabled = adbEnabled()
            ),
            device = DeviceInfo.summary(),
            battery = batteryState(permissionSnapshot),
            settings = accessibleSettingsState()
        )
    }

    private fun installedPackages(): List<AppSnapshot> {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 33) {
            PackageManager.PackageInfoFlags.of(0)
        } else {
            @Suppress("DEPRECATION")
            null
        }
        val infos = if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(flags!!)
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
        return infos.map { info ->
            val versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            val installer = if (Build.VERSION.SDK_INT >= 30) {
                runCatching { pm.getInstallSourceInfo(info.packageName).installingPackageName }.getOrNull()
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(info.packageName)
            }
            AppSnapshot(
                packageName = info.packageName,
                label = info.applicationInfo?.loadLabel(pm)?.toString() ?: info.packageName,
                versionName = info.versionName,
                versionCode = versionCode,
                installerSource = installer,
                firstInstallTime = info.firstInstallTime,
                lastUpdateTime = info.lastUpdateTime
            )
        }.sortedBy { it.packageName }
    }

    private fun batteryState(permissionSnapshot: PermissionSnapshot): Map<String, String> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return mapOf(
            "status" to status.toString(),
            "plugged" to plugged.toString(),
            "level" to level.toString(),
            "scale" to scale.toString(),
            "batteryOptimizationIgnored" to permissionSnapshot.batteryOptimizationIgnored.toString(),
            "appStandbyBucket" to permissionSnapshot.appStandbyBucket,
            "backgroundRestricted" to permissionSnapshot.backgroundRestricted.toString()
        )
    }

    private fun developerOptionsEnabled(): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    private fun adbEnabled(): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1

    private fun accessibleSettingsState(): Map<String, String> =
        mapOf(
            "developmentSettingsEnabled" to developerOptionsEnabled().toString(),
            "adbEnabled" to adbEnabled().toString(),
            "airplaneModeOn" to Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0).toString(),
            "autoTime" to Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME, 0).toString(),
            "autoTimeZone" to Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME_ZONE, 0).toString(),
            "screenBrightnessMode" to Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1).toString()
        )
}

internal fun permissionSnapshotMap(
    permissionSnapshot: PermissionSnapshot,
    developerOptionsEnabled: Boolean,
    adbEnabled: Boolean
): Map<String, Boolean> =
    mapOf(
        "usageAccess" to permissionSnapshot.usageAccess,
        "notificationAccess" to permissionSnapshot.notificationAccess,
        "postNotifications" to permissionSnapshot.postNotifications,
        "fineLocation" to permissionSnapshot.fineLocation,
        "backgroundLocation" to permissionSnapshot.backgroundLocation,
        "bluetoothConnect" to permissionSnapshot.bluetoothConnect,
        "readPhoneState" to permissionSnapshot.readPhoneState,
        "microphone" to permissionSnapshot.microphone,
        "batteryOptimizationIgnored" to permissionSnapshot.batteryOptimizationIgnored,
        "backgroundRestricted" to permissionSnapshot.backgroundRestricted,
        "developerOptionsEnabled" to developerOptionsEnabled,
        "adbEnabled" to adbEnabled
    )
