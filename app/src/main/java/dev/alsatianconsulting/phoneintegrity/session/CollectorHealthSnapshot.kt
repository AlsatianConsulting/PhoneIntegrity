package dev.alsatianconsulting.phoneintegrity.session

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.util.PermissionSnapshot
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object CollectorHealthSnapshot {
    fun payload(
        permissions: PermissionSnapshot,
        events: List<IntegrityEvent>,
        safFolderCount: Int,
        audioEnabled: Boolean = false,
        screenEnabled: Boolean = false,
        screenConsentAvailable: Boolean = false
    ): JsonObject = buildJsonObject {
        put("collectors", JsonArray(collectorStates(permissions, events, audioEnabled, screenEnabled, screenConsentAvailable)))
        put("batteryOptimizationIgnored", permissions.batteryOptimizationIgnored)
        put("appStandbyBucket", permissions.appStandbyBucket)
        put("backgroundRestricted", permissions.backgroundRestricted)
        put("safFolderCount", safFolderCount)
        put("note", "Active means the collector is registered or polling; lastSuccessfulEventUtc is empty until Android exposes an event.")
    }

    fun collectorStates(
        permissions: PermissionSnapshot,
        events: List<IntegrityEvent>,
        audioEnabled: Boolean = false,
        screenEnabled: Boolean = false,
        screenConsentAvailable: Boolean = false
    ): List<JsonObject> =
        CollectorInventory.states(permissions, audioEnabled, screenEnabled, screenConsentAvailable).map { inventoryState ->
            state(inventoryState.name, inventoryState.status, events, inventoryState.detail)
        }

    private fun state(
        collector: String,
        status: String,
        events: List<IntegrityEvent>,
        detail: String = ""
    ): JsonObject {
        val collectorEvents = events
            .asSequence()
            .filter { it.sourceCollector == collector }
        val lastSuccess = collectorEvents
            .filterNot(::isFailureEvent)
            .filterNot(::isUnavailableEvent)
            .maxByOrNull { it.elapsedMs }
        val lastFailure = events
            .asSequence()
            .filter { it.sourceCollector == collector }
            .filter(::isFailureEvent)
            .maxByOrNull { it.elapsedMs }
        val computedStatus = if (
            status == "Active" &&
            lastFailure != null &&
            lastFailure.elapsedMs >= (lastSuccess?.elapsedMs ?: Long.MIN_VALUE)
        ) {
            "Failed"
        } else {
            status
        }
        return buildJsonObject {
            put("collector", collector)
            put("status", computedStatus)
            put("lastSuccessfulEventUtc", lastSuccess?.timestampUtc ?: "")
            put("lastEventType", lastSuccess?.eventType ?: "")
            put("lastFailureEventUtc", lastFailure?.timestampUtc ?: "")
            put("lastFailureEventType", lastFailure?.eventType ?: "")
            put("detail", if (computedStatus == "Failed" && detail.isBlank()) "Latest collector event indicates failure" else detail)
        }
    }

    private fun isFailureEvent(event: IntegrityEvent): Boolean =
        event.evidence == "Failed" ||
            event.eventType == "collector_failed" ||
            event.eventType.endsWith("_failed") ||
            event.eventType.endsWith("_failure")

    private fun isUnavailableEvent(event: IntegrityEvent): Boolean =
        event.evidence == "Unavailable" ||
            event.eventType.endsWith("_unavailable") ||
            event.eventType.endsWith("_permission_missing")
}
