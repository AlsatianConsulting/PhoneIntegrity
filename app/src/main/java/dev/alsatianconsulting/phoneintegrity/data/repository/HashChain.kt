package dev.alsatianconsulting.phoneintegrity.data.repository

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.util.CanonicalJson
import dev.alsatianconsulting.phoneintegrity.util.Hashing
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object HashChain {
    const val GENESIS_HASH = "GENESIS"

    fun eventHash(
        previousHash: String,
        sessionId: String,
        timestampUtc: String,
        elapsedMs: Long,
        category: String,
        eventType: String,
        sourceCollector: String,
        evidence: String,
        confidence: Double?,
        payloadJson: String
    ): String {
        val payloadElement = runCatching { AppJson.instance.parseToJsonElement(payloadJson) }.getOrNull()
        val canonical = CanonicalJson.canonicalize(
            buildJsonObject {
                put("sessionId", sessionId)
                put("timestampUtc", timestampUtc)
                put("elapsedMs", elapsedMs)
                put("category", category)
                put("eventType", eventType)
                put("sourceCollector", sourceCollector)
                put("evidence", evidence)
                confidence?.let { put("confidence", it) }
                if (payloadElement != null) {
                    put("payload", payloadElement)
                } else {
                    put("payloadJson", payloadJson)
                }
            }
        )
        return Hashing.sha256Hex(previousHash + canonical)
    }

    fun verify(events: List<IntegrityEvent>): Boolean {
        var previous = GENESIS_HASH
        events.forEach { event ->
            if (event.previousHash != previous) return false
            val expected = eventHash(
                previous,
                event.sessionId,
                event.timestampUtc,
                event.elapsedMs,
                event.category,
                event.eventType,
                event.sourceCollector,
                event.evidence,
                event.confidence,
                event.payloadJson
            )
            if (event.eventHash != expected) return false
            previous = event.eventHash
        }
        return true
    }
}
