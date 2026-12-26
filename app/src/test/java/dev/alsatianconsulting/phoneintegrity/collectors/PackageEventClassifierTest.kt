package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Test

class PackageEventClassifierTest {
    @Test
    fun classifiesPackageInstallRemoveUpdateAndReplacementStages() {
        assertEquals("package_added", PackageEventClassifier.eventType(Intent.ACTION_PACKAGE_ADDED, replacing = false))
        assertEquals("package_removed", PackageEventClassifier.eventType(Intent.ACTION_PACKAGE_REMOVED, replacing = false))
        assertEquals("package_updated", PackageEventClassifier.eventType(Intent.ACTION_PACKAGE_REPLACED, replacing = false))
        assertEquals("package_replace_added", PackageEventClassifier.eventType(Intent.ACTION_PACKAGE_ADDED, replacing = true))
        assertEquals("package_replace_removed", PackageEventClassifier.eventType(Intent.ACTION_PACKAGE_REMOVED, replacing = true))
    }
}
