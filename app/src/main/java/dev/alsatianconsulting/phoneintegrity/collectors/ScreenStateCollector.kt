package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.content.Intent
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class ScreenStateCollector(context: Context, repository: IntegrityRepository) : BaseCollector(context, repository) {
    override val name = "ScreenStateCollector"
    override fun start(scope: CoroutineScope) {
        register(scope, listOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT)) { intent ->
            repository.activeSession()?.let {
                repository.appendEvent(it, "Phone Actions", intent.action?.substringAfterLast(".")?.lowercase() ?: "screen_event", name, buildJsonObject {
                    put("action", intent.action ?: "")
                })
            }
        }
    }
}
