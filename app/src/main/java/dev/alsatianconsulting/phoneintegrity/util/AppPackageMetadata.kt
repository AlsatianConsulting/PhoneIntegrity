package dev.alsatianconsulting.phoneintegrity.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

data class AppPackageMetadata(
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val installerSource: String,
    val firstInstallTime: Long,
    val lastUpdateTime: Long
)

object AppPackageMetadataReader {
    fun read(context: Context, packageName: String): AppPackageMetadata? {
        if (packageName.isBlank()) return null
        val pm = context.packageManager
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.getOrNull() ?: return null
        val versionCode = if (Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        val installer = if (Build.VERSION.SDK_INT >= 30) {
            runCatching { pm.getInstallSourceInfo(packageName).installingPackageName }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(packageName)
        }
        return AppPackageMetadata(
            label = info.applicationInfo?.loadLabel(pm)?.toString() ?: packageName,
            versionName = info.versionName.orEmpty(),
            versionCode = versionCode,
            installerSource = installer.orEmpty(),
            firstInstallTime = info.firstInstallTime,
            lastUpdateTime = info.lastUpdateTime
        )
    }
}
