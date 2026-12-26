package dev.alsatianconsulting.phoneintegrity.data

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.repository.ReportSummaryFindings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportSummaryFindingsTest {
    @Test
    fun highPriorityFindingsIncludeMajorTamperAndAccessConcerns() {
        val events = listOf(
            event("heartbeat", """{}""", "2026-06-05T00:00:00Z", 0),
            event("service_start", """{}""", "2026-06-05T00:02:00Z", 120_000),
            event("heartbeat", """{}""", "2026-06-05T00:03:00Z", 180_000),
            event("permission_state_changed", """{"usageAccess":false,"lostAccess":["usageAccess"],"batteryOptimizationIgnored":false}""", "2026-06-05T00:03:10Z", 190_000, category = "Phone Actions"),
            event("collector_failed", """{"collector":"NetworkCollector"}""", "2026-06-05T00:03:20Z", 200_000, source = "NetworkCollector", evidence = "Failed")
        )

        val findings = ReportSummaryFindings.highPriorityFindings(events)

        assertEquals(5, findings.size)
        assertTrue(findings.any { it.startsWith("Logging Interruption") })
        assertTrue(findings.any { it.startsWith("Service restart after interruption") })
        assertTrue(findings.any { it == "Permission/access lost: usageAccess" })
        assertTrue(findings.any { it.startsWith("Battery/background restriction concern") })
        assertTrue(findings.any { it.startsWith("Collector failure: NetworkCollector") })
    }

    @Test
    fun highPriorityFindingsDoNotTreatBaselineMissingAccessAsRevocation() {
        val events = listOf(
            event(
                "permission_state_changed",
                """{"usageAccess":false,"lostAccess":[],"batteryOptimizationIgnored":true}""",
                "2026-06-05T00:00:00Z",
                0,
                category = "Phone Actions"
            )
        )

        val findings = ReportSummaryFindings.highPriorityFindings(events)

        assertEquals(emptyList<String>(), findings)
    }

    @Test
    fun highPriorityFindingsIncludeExplicitAccessLossEvents() {
        val events = listOf(
            event(
                "battery_optimization_enabled",
                """{"access":"batteryOptimizationIgnored","finding":"Battery optimization enabled"}""",
                "2026-06-05T00:03:10Z",
                190_000,
                category = "Tamper / Integrity"
            )
        )

        val findings = ReportSummaryFindings.highPriorityFindings(events)

        assertEquals(listOf("Permission/access lost: batteryOptimizationIgnored"), findings)
    }

    private fun event(
        type: String,
        payload: String,
        timestampUtc: String,
        elapsedMs: Long,
        category: String = "Tamper / Integrity",
        source: String = "test",
        evidence: String = "Observed"
    ): IntegrityEvent =
        IntegrityEvent(
            sessionId = "session-1",
            timestampUtc = timestampUtc,
            elapsedMs = elapsedMs,
            category = category,
            eventType = type,
            sourceCollector = source,
            evidence = evidence,
            payloadJson = payload,
            previousHash = "previous",
            eventHash = "hash-$type-$elapsedMs"
        )
}
