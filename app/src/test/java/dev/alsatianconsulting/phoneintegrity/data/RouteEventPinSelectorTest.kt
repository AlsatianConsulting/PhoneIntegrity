package dev.alsatianconsulting.phoneintegrity.data

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.repository.RouteEventPinSelector
import org.junit.Assert.assertEquals
import org.junit.Test

class RouteEventPinSelectorTest {
    @Test
    fun selectsRequiredNotableRouteEvents() {
        val events = listOf(
            event("Network Actions", "wifi_joined", 0),
            event("Peripheral Actions", "usb_event", 1_000),
            event("App Actions", "package_added", 2_000),
            event("App Actions", "package_removed", 3_000),
            event("App Actions", "package_updated", 4_000),
            event("Peripheral Actions", "bluetooth_bond_changed", 5_000),
            event("Phone Actions", "developer_options_signal", 6_000),
            event("Phone Actions", "settings_state_changed", 7_000),
            event("Tamper / Integrity", "logging_interruption", 8_000),
            event("Tamper / Integrity", "heartbeat", 9_000)
        )

        assertEquals(
            listOf(
                "wifi_joined",
                "usb_event",
                "package_added",
                "package_removed",
                "package_updated",
                "bluetooth_bond_changed",
                "developer_options_signal",
                "settings_state_changed",
                "logging_interruption"
            ),
            RouteEventPinSelector.notableEvents(events).map { it.eventType }
        )
    }

    @Test
    fun includesDerivedHeartbeatGapPins() {
        val events = listOf(
            event("Tamper / Integrity", "heartbeat", 0).copy(timestampUtc = "2026-06-05T00:00:00Z"),
            event("Tamper / Integrity", "heartbeat", 180_000).copy(timestampUtc = "2026-06-05T00:03:00Z")
        )

        val notable = RouteEventPinSelector.notableEvents(events)

        assertEquals(listOf("heartbeat_gap"), notable.map { it.eventType })
        assertEquals("Inferred", notable.single().evidence)
        assertEquals("HeartbeatAnalyzer", notable.single().sourceCollector)
    }

    private fun event(category: String, eventType: String, elapsedMs: Long): IntegrityEvent =
        IntegrityEvent(
            sessionId = "session-1",
            timestampUtc = "2026-06-05T00:00:00Z",
            elapsedMs = elapsedMs,
            category = category,
            eventType = eventType,
            sourceCollector = "test",
            evidence = "Observed",
            payloadJson = "{}",
            previousHash = "previous",
            eventHash = "hash-$eventType-$elapsedMs"
        )
}
