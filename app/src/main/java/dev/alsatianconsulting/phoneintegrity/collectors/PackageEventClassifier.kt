package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Intent

object PackageEventClassifier {
    fun eventType(action: String?, replacing: Boolean): String = when (action) {
        Intent.ACTION_PACKAGE_ADDED -> if (replacing) "package_replace_added" else "package_added"
        Intent.ACTION_PACKAGE_REMOVED -> if (replacing) "package_replace_removed" else "package_removed"
        Intent.ACTION_PACKAGE_REPLACED -> "package_updated"
        else -> "package_event"
    }
}
