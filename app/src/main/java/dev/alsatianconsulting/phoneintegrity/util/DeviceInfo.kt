package dev.alsatianconsulting.phoneintegrity.util

import android.os.Build

object DeviceInfo {
    fun summary(): Map<String, String> = mapOf(
        "manufacturer" to Build.MANUFACTURER,
        "model" to Build.MODEL,
        "device" to Build.DEVICE,
        "sdk" to Build.VERSION.SDK_INT.toString(),
        "release" to Build.VERSION.RELEASE
    )
}
