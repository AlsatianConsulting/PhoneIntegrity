package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.content.Intent
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.util.AppPackageMetadataReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class PackageCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "PackageCollector"
    override fun start(scope: CoroutineScope) {
        // Package broadcasts carry a package: URI and are only delivered to filters with that scheme.
        register(scope, listOf(Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REMOVED, Intent.ACTION_PACKAGE_REPLACED), dataScheme = "package") { intent ->
            repository.activeSession()?.let {
                val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                val type = PackageEventClassifier.eventType(intent.action, replacing)
                val packageName = intent.data?.schemeSpecificPart ?: ""
                val metadata = AppPackageMetadataReader.read(context, packageName)
                repository.appendEvent(it, "App Actions", type, name, buildJsonObject {
                    put("packageName", packageName)
                    put("appLabel", metadata?.label.orEmpty())
                    put("versionName", metadata?.versionName.orEmpty())
                    put("versionCode", metadata?.versionCode ?: -1L)
                    put("installerSource", metadata?.installerSource.orEmpty())
                    put("firstInstallTime", metadata?.firstInstallTime ?: -1L)
                    put("lastUpdateTime", metadata?.lastUpdateTime ?: -1L)
                    put("replacing", replacing)
                })
            }
        }
    }
}
