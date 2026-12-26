package dev.alsatianconsulting.phoneintegrity.collectors

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

abstract class BaseCollector(
    protected val context: Context,
    protected val repository: IntegrityRepository
) : Collector {
    protected var receiver: android.content.BroadcastReceiver? = null

    /** [dataScheme] is required for broadcasts that carry a data URI, such as "package" for installs. */
    protected fun register(scope: CoroutineScope, actions: List<String>, dataScheme: String? = null, block: suspend (Intent) -> Unit) {
        val filter = IntentFilter().apply {
            actions.forEach(::addAction)
            dataScheme?.let(::addDataScheme)
        }
        receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                scope.launchCollector { block(intent) }
            }
        }
        runCatching { context.registerReceiver(receiver, filter) }
            .onFailure { error ->
                scope.launch(Dispatchers.IO) {
                    logCollectorFailure(error, "collector_registration_failed")
                }
            }
    }

    override fun stop() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
    }

    protected fun CoroutineScope.log(
        category: String,
        type: String,
        payload: JsonObject,
        evidence: String = "Observed",
        confidence: Double? = null
    ) {
        launch {
            repository.activeSession()?.let {
                repository.appendEvent(it, category, type, name, payload, evidence, confidence)
            }
        }
    }

    protected fun CoroutineScope.launchCollector(block: suspend CoroutineScope.() -> Unit): Job =
        launch(Dispatchers.IO) {
            runCatching { block() }
                .onFailure {
                    if (it is CancellationException) throw it
                    logCollectorFailure(it, "collector_failed")
                }
        }

    protected suspend fun logCollectorFailure(error: Throwable, eventType: String) {
        repository.activeSession()?.let {
            repository.appendEvent(
                session = it,
                category = "Tamper / Integrity",
                eventType = eventType,
                sourceCollector = name,
                payload = buildJsonObject {
                    put("collector", name)
                    put("errorType", error::class.java.name)
                    put("message", error.message.orEmpty())
                },
                evidence = "Failed"
            )
        }
    }
}
