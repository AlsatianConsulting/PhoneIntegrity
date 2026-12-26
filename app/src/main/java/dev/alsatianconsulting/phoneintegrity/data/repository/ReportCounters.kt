package dev.alsatianconsulting.phoneintegrity.data.repository

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent

object ReportCounters {
    fun settingsChangedCount(events: List<IntegrityEvent>): Int =
        events.count {
            it.category == "Phone Actions" &&
                (it.eventType.contains("setting") || it.eventType == "developer_options_signal")
        }

    fun packageInstalledCount(events: List<IntegrityEvent>): Int =
        events.count { it.category == "App Actions" && it.eventType == "package_added" }

    fun packageRemovedCount(events: List<IntegrityEvent>): Int =
        events.count { it.category == "App Actions" && it.eventType == "package_removed" }
}
