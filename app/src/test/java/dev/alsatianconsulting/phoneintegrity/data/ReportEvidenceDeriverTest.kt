package dev.alsatianconsulting.phoneintegrity.data

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.repository.ReportEvidenceDeriver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportEvidenceDeriverTest {
    @Test
    fun derivesHeartbeatGapAndServiceRestartFindings() {
        val events = listOf(
            event("heartbeat", "2026-06-05T00:00:00Z", 0),
            event("service_start", "2026-06-05T00:02:00Z", 120_000),
            event("heartbeat", "2026-06-05T00:03:00Z", 180_000)
        )

        val derived = ReportEvidenceDeriver.derivedTamperEvents(events)

        assertEquals(listOf("heartbeat_gap", "service_restart_inferred"), derived.map { it.eventType })
        val restart = derived.single { it.eventType == "service_restart_inferred" }
        assertEquals("Inferred", restart.evidence)
        assertEquals(0.75, restart.confidence ?: 0.0, 0.001)
        assertTrue(restart.payloadJson.contains("Foreground service resumed after a heartbeat gap"))
    }

    private fun event(type: String, timestampUtc: String, elapsedMs: Long): IntegrityEvent =
        IntegrityEvent(
            sessionId = "session-1",
            timestampUtc = timestampUtc,
            elapsedMs = elapsedMs,
            category = "Tamper / Integrity",
            eventType = type,
            sourceCollector = "test",
            evidence = "Observed",
            payloadJson = "{}",
            previousHash = "previous",
            eventHash = "hash-$type-$elapsedMs"
        )
}
