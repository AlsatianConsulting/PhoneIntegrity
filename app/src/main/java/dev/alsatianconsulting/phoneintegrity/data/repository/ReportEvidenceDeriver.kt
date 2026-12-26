package dev.alsatianconsulting.phoneintegrity.data.repository

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import java.time.Instant
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object ReportEvidenceDeriver {
    fun derivedTamperEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
        heartbeatGapEvidenceEvents(events) + serviceRestartEvidenceEvents(events)

    fun heartbeatGapEvidenceEvents(events: List<IntegrityEvent>): List<IntegrityEvent> {
        val heartbeats = events
            .filter { it.eventType == "heartbeat" }
            .associateBy { it.timestampUtc }
        return HeartbeatAnalyzer.gaps(events).mapIndexed { index, gap ->
            val previous = heartbeats[gap.previousTimestampUtc]
            val next = heartbeats[gap.nextTimestampUtc]
            IntegrityEvent(
                id = -1L - index,
                sessionId = previous?.sessionId ?: next?.sessionId ?: "",
                timestampUtc = gap.nextTimestampUtc,
                elapsedMs = next?.elapsedMs ?: previous?.elapsedMs ?: 0L,
                category = "Tamper / Integrity",
                eventType = "heartbeat_gap",
                sourceCollector = "HeartbeatAnalyzer",
                evidence = gap.evidence,
                confidence = 0.8,
                payloadJson = payload(
                    "cause" to gap.cause,
                    "gapMs" to gap.gapMs.toString(),
                    "previousTimestampUtc" to gap.previousTimestampUtc,
                    "nextTimestampUtc" to gap.nextTimestampUtc
                ),
                previousHash = REPORT_TIME_DERIVED,
                eventHash = REPORT_TIME_DERIVED
            )
        }
    }

    fun serviceRestartEvidenceEvents(events: List<IntegrityEvent>): List<IntegrityEvent> {
        val serviceStarts = events
            .filter { it.category == "Tamper / Integrity" && it.eventType == "service_start" }
            .sortedBy { it.timestampUtc }
        return HeartbeatAnalyzer.gaps(events).mapIndexedNotNull { index, gap ->
            val previous = Instant.parse(gap.previousTimestampUtc)
            val next = Instant.parse(gap.nextTimestampUtc)
            val restart = serviceStarts.firstOrNull { start ->
                val startedAt = Instant.parse(start.timestampUtc)
                startedAt.isAfter(previous) && !startedAt.isAfter(next)
            } ?: return@mapIndexedNotNull null
            IntegrityEvent(
                id = -10_000L - index,
                sessionId = restart.sessionId,
                timestampUtc = restart.timestampUtc,
                elapsedMs = restart.elapsedMs,
                category = "Tamper / Integrity",
                eventType = "service_restart_inferred",
                sourceCollector = "HeartbeatAnalyzer",
                evidence = "Inferred",
                confidence = 0.75,
                payloadJson = payload(
                    "cause" to "Foreground service resumed after a heartbeat gap",
                    "gapMs" to gap.gapMs.toString(),
                    "previousTimestampUtc" to gap.previousTimestampUtc,
                    "nextTimestampUtc" to gap.nextTimestampUtc,
                    "serviceStartEventHash" to restart.eventHash
                ),
                previousHash = REPORT_TIME_DERIVED,
                eventHash = REPORT_TIME_DERIVED
            )
        }
    }

    private fun payload(vararg pairs: Pair<String, String>): String =
        AppJson.instance.encodeToString(
            buildJsonObject {
                pairs.forEach { (key, value) ->
                    value.toLongOrNull()?.let { put(key, it) } ?: put(key, value)
                }
            }
        )

    private const val REPORT_TIME_DERIVED = "report-time-derived"
}
