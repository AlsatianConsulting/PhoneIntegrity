package dev.alsatianconsulting.phoneintegrity.collectors

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.util.AppPackageMetadataReader
import dev.alsatianconsulting.phoneintegrity.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class UsageCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "UsageCollector"
    private var running = true
    private var lastQuery = System.currentTimeMillis()

    override fun start(scope: CoroutineScope) {
        scope.launchCollector {
            val usageStats = context.getSystemService(UsageStatsManager::class.java)
            while (running) {
                if (!Permissions.snapshot(context).usageAccess) {
                    log("Tamper / Integrity", "usage_access_missing", buildJsonObject { put("state", "permission missing") }, "Observed")
                } else {
                    val now = System.currentTimeMillis()
                    val events = usageStats.queryEvents(lastQuery, now)
                    val event = UsageEvents.Event()
                    while (events.hasNextEvent()) {
                        events.getNextEvent(event)
                        val type = when (event.eventType) {
                            UsageEvents.Event.ACTIVITY_RESUMED -> "app_foreground"
                            UsageEvents.Event.ACTIVITY_PAUSED -> "app_background"
                            else -> null
                        }
                        if (type != null) {
                            val packageName = event.packageName ?: ""
                            val metadata = AppPackageMetadataReader.read(context, packageName)
                            log("App Actions", type, buildJsonObject {
                                put("packageName", packageName)
                                put("appLabel", metadata?.label.orEmpty())
                                put("versionName", metadata?.versionName.orEmpty())
                                put("versionCode", metadata?.versionCode ?: -1L)
                                put("installerSource", metadata?.installerSource.orEmpty())
                                put("firstInstallTime", metadata?.firstInstallTime ?: -1L)
                                put("lastUpdateTime", metadata?.lastUpdateTime ?: -1L)
                                put("className", event.className ?: "")
                                put("eventTime", event.timeStamp)
                            })
                        }
                    }
                    lastQuery = now
                }
                delay(15_000L)
            }
        }
    }

    override fun stop() {
        running = false
        super.stop()
    }
}
