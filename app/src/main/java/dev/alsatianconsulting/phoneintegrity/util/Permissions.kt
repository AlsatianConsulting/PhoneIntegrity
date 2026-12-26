package dev.alsatianconsulting.phoneintegrity.util

import android.Manifest
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

@kotlinx.serialization.Serializable
data class PermissionSnapshot(
    val usageAccess: Boolean,
    val notificationAccess: Boolean,
    val postNotifications: Boolean,
    val fineLocation: Boolean,
    val backgroundLocation: Boolean,
    val bluetoothConnect: Boolean,
    val readPhoneState: Boolean,
    val microphone: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val appStandbyBucket: String,
    val backgroundRestricted: Boolean,
    /** Full media-library read (images, video, audio); "Allow limited access" on 14+ counts as false. */
    val mediaLibrary: Boolean = false
)

data class PermissionSnapshotDiff(
    val lostAccess: List<String>,
    val gainedAccess: List<String>
)

object PermissionSnapshotDiffs {
    fun between(previous: PermissionSnapshot, current: PermissionSnapshot): PermissionSnapshotDiff {
        val previousValues = trackedAccess(previous)
        val currentValues = trackedAccess(current)
        return PermissionSnapshotDiff(
            lostAccess = previousValues.keys.filter { previousValues.getValue(it) && !currentValues.getValue(it) },
            gainedAccess = previousValues.keys.filter { !previousValues.getValue(it) && currentValues.getValue(it) }
        )
    }

    private fun trackedAccess(snapshot: PermissionSnapshot): LinkedHashMap<String, Boolean> = linkedMapOf(
        "usageAccess" to snapshot.usageAccess,
        "notificationAccess" to snapshot.notificationAccess,
        "postNotifications" to snapshot.postNotifications,
        "fineLocation" to snapshot.fineLocation,
        "backgroundLocation" to snapshot.backgroundLocation,
        "bluetoothConnect" to snapshot.bluetoothConnect,
        "readPhoneState" to snapshot.readPhoneState,
        "microphone" to snapshot.microphone,
        "batteryOptimizationIgnored" to snapshot.batteryOptimizationIgnored,
        "mediaLibrary" to snapshot.mediaLibrary
    )
}

object Permissions {
    fun snapshot(context: Context): PermissionSnapshot {
        val packageName = context.packageName
        val powerManager = context.getSystemService(PowerManager::class.java)
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val usageStatsManager = context.getSystemService(UsageStatsManager::class.java)
        return PermissionSnapshot(
            usageAccess = hasUsageAccess(context),
            notificationAccess = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            )?.contains(packageName) == true,
            postNotifications = Build.VERSION.SDK_INT < 33 ||
                has(context, Manifest.permission.POST_NOTIFICATIONS),
            fineLocation = has(context, Manifest.permission.ACCESS_FINE_LOCATION),
            backgroundLocation = Build.VERSION.SDK_INT < 29 ||
                has(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION),
            bluetoothConnect = Build.VERSION.SDK_INT < 31 ||
                has(context, Manifest.permission.BLUETOOTH_CONNECT),
            readPhoneState = has(context, Manifest.permission.READ_PHONE_STATE),
            microphone = has(context, Manifest.permission.RECORD_AUDIO),
            batteryOptimizationIgnored = powerManager?.isIgnoringBatteryOptimizations(packageName) == true,
            appStandbyBucket = runCatching {
                usageStatsManager?.appStandbyBucket?.let(::standbyBucketLabel) ?: "Unavailable"
            }.getOrDefault("Unavailable"),
            backgroundRestricted = activityManager?.isBackgroundRestricted == true,
            mediaLibrary = if (Build.VERSION.SDK_INT >= 33) {
                has(context, Manifest.permission.READ_MEDIA_IMAGES) &&
                    has(context, Manifest.permission.READ_MEDIA_VIDEO) &&
                    has(context, Manifest.permission.READ_MEDIA_AUDIO)
            } else {
                has(context, Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        )
    }

    fun usageAccessIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
    fun notificationAccessIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    fun batteryOptimizationIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${context.packageName}"))

    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${context.packageName}"))

    private fun has(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun standbyBucketLabel(bucket: Int): String = when (bucket) {
        5 -> "Exempted"
        UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "Active"
        UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "Working set"
        UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "Frequent"
        UsageStatsManager.STANDBY_BUCKET_RARE -> "Rare"
        UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "Restricted"
        50 -> "Never"
        else -> "Unknown ($bucket)"
    }

    private fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }
}
