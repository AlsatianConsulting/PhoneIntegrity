package dev.alsatianconsulting.phoneintegrity

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class RouteEventPinsTest {
    @Test
    fun notableRouteEventsSelectsPinsFromRequiredCategories() {
        val events = listOf(
            event("wifi_joined"),
            event("usb_event"),
            event("bluetooth_bond_changed"),
            event("package_added"),
            event("heartbeat")
        )

        assertEquals(
            listOf("wifi_joined", "usb_event", "bluetooth_bond_changed", "package_added"),
            notableRouteEvents(events).map { it.eventType }
        )
    }

    private fun event(type: String): IntegrityEvent =
        IntegrityEvent(0, "s", "2026-06-05T00:00:00Z", 0, "category", type, "source", "Observed", null, "{}", "p", "h")
}
