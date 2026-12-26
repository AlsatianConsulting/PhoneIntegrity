package dev.alsatianconsulting.phoneintegrity.data.repository

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent

object RouteEventPinSelector {
    fun notableEvents(events: List<IntegrityEvent>): List<IntegrityEvent> =
        (events + ReportEvidenceDeriver.derivedTamperEvents(events)).filter(::isNotable)

    fun isNotable(event: IntegrityEvent): Boolean =
        event.eventType in routePinEventTypes ||
            event.eventType.contains("service_start") ||
            event.eventType.contains("heartbeat_gap")

    private val routePinEventTypes = setOf(
        "wifi_joined",
        "package_added",
        "package_removed",
        "package_updated",
        "usb_event",
        "bluetooth_bond_changed",
        "developer_options_signal",
        "settings_state_changed",
        "logging_interruption"
    )
}
