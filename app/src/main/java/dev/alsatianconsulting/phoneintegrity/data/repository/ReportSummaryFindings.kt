package dev.alsatianconsulting.phoneintegrity.data.repository

import dev.alsatianconsulting.phoneintegrity.data.model.HeartbeatGap
import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

object ReportSummaryFindings {
    fun highPriorityFindings(
        events: List<IntegrityEvent>,
        heartbeatGaps: List<HeartbeatGap> = HeartbeatAnalyzer.gaps(events)
    ): List<String> {
        val findings = mutableListOf<String>()
        heartbeatGaps.forEach { findings += "Logging Interruption: ${it.gapMs} ms" }
        ReportEvidenceDeriver.serviceRestartEvidenceEvents(events).forEach {
            findings += "Service restart after interruption: ${it.timestampUtc}"
        }
        events.forEach { event ->
            if (isCollectorFailure(event)) findings += "Collector failure: ${event.sourceCollector} ${event.eventType}"
            AccessLosses.lostAccess(event).forEach { findings += "Permission/access lost: $it" }
            if (batteryConcern(event)) findings += "Battery/background restriction concern: ${event.eventType}"
        }
        return findings.distinct()
    }

    private fun isCollectorFailure(event: IntegrityEvent): Boolean =
        event.evidence == "Failed" ||
            event.eventType == "collector_failed" ||
            event.eventType.endsWith("_failed") ||
            event.eventType.endsWith("_failure")

    private fun batteryConcern(event: IntegrityEvent): Boolean {
        if (event.eventType !in setOf("permission_state_changed", "heartbeat", "collector_health")) return false
        val payload = event.payloadObject()
        return payload.value("batteryOptimizationIgnored") == "false" ||
            payload.value("backgroundRestricted") == "true" ||
            payload.value("appStandbyBucket") in setOf("Restricted", "Rare")
    }

    private fun IntegrityEvent.payloadObject(): JsonObject =
        runCatching { AppJson.instance.parseToJsonElement(payloadJson).jsonObject }
            .getOrDefault(JsonObject(emptyMap()))

    private fun JsonObject.value(key: String): String =
        when (val value = this[key]) {
            is JsonPrimitive -> value.booleanOrNull?.toString() ?: value.contentOrNull.orEmpty()
            else -> value?.toString().orEmpty()
        }

}
