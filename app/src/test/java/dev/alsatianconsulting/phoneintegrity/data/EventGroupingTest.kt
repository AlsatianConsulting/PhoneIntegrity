package dev.alsatianconsulting.phoneintegrity.data

import dev.alsatianconsulting.phoneintegrity.data.db.SessionEntity
import dev.alsatianconsulting.phoneintegrity.data.model.AppDiff
import dev.alsatianconsulting.phoneintegrity.data.model.AppSnapshot
import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix
import dev.alsatianconsulting.phoneintegrity.appActionSummaries
import dev.alsatianconsulting.phoneintegrity.bondStateLabel
import dev.alsatianconsulting.phoneintegrity.batteryOptimizationConcernEvents
import dev.alsatianconsulting.phoneintegrity.accessibleSettingsEvents
import dev.alsatianconsulting.phoneintegrity.collectorHealthRows
import dev.alsatianconsulting.phoneintegrity.dataActionSource
import dev.alsatianconsulting.phoneintegrity.evidenceBucketLabel
import dev.alsatianconsulting.phoneintegrity.evidenceBuckets
import dev.alsatianconsulting.phoneintegrity.evidenceEvents
import dev.alsatianconsulting.phoneintegrity.filteredDataActionEvents
import dev.alsatianconsulting.phoneintegrity.filteredTimelineEvents
import dev.alsatianconsulting.phoneintegrity.filteredNotificationEvents
import dev.alsatianconsulting.phoneintegrity.formatTrafficBytes
import dev.alsatianconsulting.phoneintegrity.foregroundDuration
import dev.alsatianconsulting.phoneintegrity.hashChainStatus
import dev.alsatianconsulting.phoneintegrity.interfaceTrafficRows
import dev.alsatianconsulting.phoneintegrity.latestUidTrafficRows
import dev.alsatianconsulting.phoneintegrity.movementSummary
import dev.alsatianconsulting.phoneintegrity.notificationPackages
import dev.alsatianconsulting.phoneintegrity.notableRouteEvents
import dev.alsatianconsulting.phoneintegrity.payloadValue
import dev.alsatianconsulting.phoneintegrity.permissionConcernEvents
import dev.alsatianconsulting.phoneintegrity.phoneServiceAndBootEvents
import dev.alsatianconsulting.phoneintegrity.possibleComputerConnectionEvents
import dev.alsatianconsulting.phoneintegrity.routeBounds
import dev.alsatianconsulting.phoneintegrity.routeEventFixIndex
import dev.alsatianconsulting.phoneintegrity.summaryMetrics
import dev.alsatianconsulting.phoneintegrity.toGpsFixOrNull
import dev.alsatianconsulting.phoneintegrity.timelineCategories
import dev.alsatianconsulting.phoneintegrity.uidTrafficRows
import dev.alsatianconsulting.phoneintegrity.data.repository.HashChain
import dev.alsatianconsulting.phoneintegrity.data.repository.ReportCounters
import org.junit.Assert.assertEquals
import org.junit.Test

class EventGroupingTest {
    @Test
    fun groupsEventsByCategory() {
        val events = listOf(
            event("App Actions"),
            event("App Actions"),
            event("Network Actions"),
            event("Data Actions")
        )

        val grouped = events.groupBy { it.category }

        assertEquals(2, grouped.getValue("App Actions").size)
        assertEquals(1, grouped.getValue("Network Actions").size)
        assertEquals(1, grouped.getValue("Data Actions").size)
    }

    @Test
    fun timelineCategoriesAreDistinctAndSorted() {
        val events = listOf(
            event("Network Actions"),
            event("App Actions"),
            event("Network Actions"),
            event("Tamper / Integrity")
        )

        assertEquals(
            listOf("App Actions", "Network Actions", "Tamper / Integrity"),
            timelineCategories(events)
        )
    }

    @Test
    fun filtersTimelineEventsByCategory() {
        val events = listOf(
            event("App Actions"),
            event("Network Actions"),
            event("App Actions")
        )

        assertEquals(3, filteredTimelineEvents(events, null).size)
        assertEquals(2, filteredTimelineEvents(events, "App Actions").size)
        assertEquals(1, filteredTimelineEvents(events, "Network Actions").size)
    }

    @Test
    fun summaryMetricsCoverRequiredSummaryTabCounts() {
        val session = SessionEntity(
            id = "s",
            startedAtUtc = "2026-06-05T00:00:00Z",
            endedAtUtc = "2026-06-05T00:10:00Z",
            startElapsedRealtime = 0,
            active = false,
            baselineJson = "{}",
            finalJson = "{}",
            comparisonJson = "{}",
            lastHash = "h"
        )
        val events = listOf(
            event("Tamper / Integrity", eventType = "heartbeat", elapsedMs = 0).copy(timestampUtc = "2026-06-05T00:00:00Z"),
            event("Tamper / Integrity", eventType = "heartbeat", elapsedMs = 180_000).copy(timestampUtc = "2026-06-05T00:03:00Z"),
            event("App Actions", """{"packageName":"com.example"}""", "app_foreground", 10_000),
            event("App Actions", """{"packageName":"com.added"}""", "package_added", 20_000),
            event("App Actions", """{"packageName":"com.removed"}""", "package_removed", 30_000),
            event("App Actions", """{"packageName":"com.updated","replacing":true}""", "package_replace_added", 35_000),
            event("App Actions", """{"packageName":"com.updated","replacing":true}""", "package_replace_removed", 36_000),
            event("Phone Actions", """{"airplaneModeOn":true}""", "settings_state_changed", 40_000),
            event("Peripheral Actions", """{"action":"USB_DEVICE_ATTACHED"}""", "usb_event", 50_000),
            event("Peripheral Actions", """{"bondState":12}""", "bluetooth_bond_changed", 60_000),
            event("Network Actions", """{"ssid":"Office"}""", "wifi_joined", 70_000),
            event("Notifications", """{"packageName":"com.example"}""", "notification_posted", 80_000),
            event("Data Actions", """{"source":"SAF"}""", "saf_file_created", 90_000),
            event("Movement Actions", """{"latitude":40.0,"longitude":-75.0,"accuracyMeters":5,"provider":"fused"}""", "gps_fix", 100_000),
            event("Movement Actions", """{"latitude":40.001,"longitude":-75.0,"accuracyMeters":5,"provider":"fused"}""", "gps_fix", 160_000)
        )

        val metrics = summaryMetrics(session, events)

        assertEquals(600_000, metrics.sessionLengthMs)
        assertEquals("2026-06-05T00:00:00Z", metrics.startTimeUtc)
        assertEquals("2026-06-05T00:10:00Z", metrics.endTimeUtc)
        assertEquals(events.size, metrics.totalEvents)
        assertEquals(1, metrics.highPriorityFindings.size)
        assertEquals(1, metrics.appsOpenedCount)
        assertEquals(1, metrics.appsInstalledCount)
        assertEquals(1, metrics.appsRemovedCount)
        assertEquals(1, metrics.settingsChangedCount)
        assertEquals(1, metrics.usbEventsCount)
        assertEquals(1, metrics.bluetoothPairingCount)
        assertEquals(1, metrics.wifiJoinsCount)
        assertEquals(1, metrics.notificationCount)
        assertEquals(1, metrics.dataActionsCount)
        assertEquals(1, metrics.loggingInterruptionsCount)
        assertEquals(true, metrics.distanceMeters > 100.0)
    }

    @Test
    fun summaryMetricsUseComparisonCountsWhenAvailable() {
        val session = SessionEntity(
            id = "s",
            startedAtUtc = "2026-06-05T00:00:00Z",
            endedAtUtc = "2026-06-05T00:10:00Z",
            startElapsedRealtime = 0,
            active = false,
            baselineJson = "{}",
            finalJson = "{}",
            comparisonJson = """
                {
                  "installed": [
                    ${appSnapshotJson("com.added.one")},
                    ${appSnapshotJson("com.added.two")}
                  ],
                  "uninstalled": [
                    ${appSnapshotJson("com.removed.one")},
                    ${appSnapshotJson("com.removed.two")},
                    ${appSnapshotJson("com.removed.three")}
                  ],
                  "updated": [],
                  "settingsChanges": [
                    {"key":"adbEnabled","baseline":"false","final":"true"},
                    {"key":"airplaneModeOn","baseline":"false","final":"true"}
                  ]
                }
            """.trimIndent(),
            lastHash = "h"
        )
        val events = listOf(
            event("App Actions", """{"packageName":"com.broadcast.added"}""", "package_added", 20_000),
            event("App Actions", """{"packageName":"com.broadcast.removed"}""", "package_removed", 30_000),
            event("Phone Actions", """{"airplaneModeOn":true}""", "settings_state_changed", 40_000)
        )

        val metrics = summaryMetrics(session, events)

        assertEquals(2, metrics.appsInstalledCount)
        assertEquals(3, metrics.appsRemovedCount)
        assertEquals(2, metrics.settingsChangedCount)
    }

    @Test
    fun payloadValueExtractsDisplayableValuesSafely() {
        val event = event("Network Actions", """{"ssid":"Office","mobileRxBytes":42,"vpn":true}""")

        assertEquals("Office", event.payloadValue("ssid"))
        assertEquals("42", event.payloadValue("mobileRxBytes"))
        assertEquals("true", event.payloadValue("vpn"))
        assertEquals("", event.payloadValue("missing"))
        assertEquals("", event("Network Actions", "not-json").payloadValue("ssid"))
    }

    @Test
    fun appActionSummariesAggregatePerPackageActivity() {
        val events = listOf(
            event("App Actions", """{"packageName":"com.example.a","appLabel":"Example A","versionName":"1.2.3","versionCode":123,"installerSource":"com.store","firstInstallTime":10,"lastUpdateTime":20}""", "app_foreground", 1_000),
            event("App Actions", """{"packageName":"com.example.a"}""", "app_background", 6_000),
            event("App Actions", """{"packageName":"com.example.a","appLabel":"Example A","versionName":"1.2.4","versionCode":124,"installerSource":"com.store","firstInstallTime":10,"lastUpdateTime":30}""", "package_updated", 7_000),
            event("App Actions", """{"packageName":"com.example.b"}""", "package_added", 2_000),
            event("App Actions", """{"packageName":"com.example.b"}""", "package_removed", 3_000),
            event("Notifications", """{"packageName":"com.example.a"}""", "notification_posted", 4_000),
            event("Notifications", """{"packageName":"com.example.a"}""", "notification_removed", 5_000),
            event("Network Actions", """{"apps":[{"packageName":"com.example.a","uid":10001,"rxBytes":2048,"txBytes":1024},{"packageName":"com.example.c","uid":10002,"rxBytes":512,"txBytes":256}],"appCount":2}""", "uid_traffic_sample", 8_000)
        )

        val summaries = appActionSummaries(events)
        val appA = summaries.first { it.packageName == "com.example.a" }
        val appB = summaries.first { it.packageName == "com.example.b" }

        assertEquals("Example A", appA.label)
        assertEquals("1.2.4", appA.versionName)
        assertEquals(124L, appA.versionCode)
        assertEquals("com.store", appA.installerSource)
        assertEquals(10L, appA.firstInstallTime)
        assertEquals(30L, appA.lastUpdateTime)
        assertEquals(1, appA.openCount)
        assertEquals(5_000, appA.foregroundDurationMs)
        assertEquals(2, appA.notificationCount)
        assertEquals(2048, appA.rxBytes)
        assertEquals(1024, appA.txBytes)
        assertEquals(true, appA.updated)
        assertEquals(true, appB.installed)
        assertEquals(true, appB.removed)
        assertEquals(512, summaries.first { it.packageName == "com.example.c" }.rxBytes)
    }

    @Test
    fun appActionSummariesIncludeComparisonOnlyPackageDiffs() {
        val comparison = AppDiff(
            installed = listOf(appSnapshot("com.diff.installed", "Installed App", 10)),
            uninstalled = listOf(appSnapshot("com.diff.removed", "Removed App", 20)),
            updated = listOf(appSnapshot("com.diff.updated", "Updated App", 30))
        )

        val summaries = appActionSummaries(emptyList(), comparison)

        val installed = summaries.first { it.packageName == "com.diff.installed" }
        val removed = summaries.first { it.packageName == "com.diff.removed" }
        val updated = summaries.first { it.packageName == "com.diff.updated" }

        assertEquals("Installed App", installed.label)
        assertEquals("1.10", installed.versionName)
        assertEquals(10L, installed.versionCode)
        assertEquals(true, installed.installed)
        assertEquals(true, removed.removed)
        assertEquals(true, updated.updated)
        assertEquals(0, installed.events.size)
    }

    @Test
    fun uidTrafficRowsParseLatestNetworkSample() {
        val older = event("Network Actions", """{"apps":[{"packageName":"old","uid":10000,"rxBytes":1,"txBytes":2}]}""", "uid_traffic_sample", 1_000)
        val newer = event("Network Actions", """{"apps":[{"packageName":"new","uid":10001,"rxBytes":10,"txBytes":20},{"packageName":"","uid":10002,"rxBytes":30,"txBytes":40}]}""", "uid_traffic_sample", 2_000)

        assertEquals("old", older.uidTrafficRows().single().packageName)
        val latest = latestUidTrafficRows(listOf(older, newer))
        assertEquals(1, latest.size)
        assertEquals("new", latest.single().packageName)
        assertEquals(10, latest.single().rxBytes)
        assertEquals(20, latest.single().txBytes)
    }

    @Test
    fun uidTrafficRowsPreserveUnavailableCounterLabels() {
        val event = event(
            "Network Actions",
            """{"apps":[{"packageName":"com.example","uid":10001,"rxBytes":"Unavailable","txBytes":20}]}""",
            "uid_traffic_sample",
            1_000
        )

        val row = event.uidTrafficRows().single()
        val summary = appActionSummaries(listOf(event)).single()

        assertEquals(-1L, row.rxBytes)
        assertEquals(true, row.rxUnavailable)
        assertEquals(false, row.txUnavailable)
        assertEquals("Unavailable", formatTrafficBytes(row.rxBytes, row.rxUnavailable))
        assertEquals("20 B", formatTrafficBytes(row.txBytes, row.txUnavailable))
        assertEquals(true, summary.rxUnavailable)
        assertEquals(false, summary.txUnavailable)
    }

    @Test
    fun interfaceTrafficRowsParseTransportCounters() {
        val event = event(
            "Network Actions",
            """{"interfaces":[{"network":"100","interfaceName":"wlan0","transport":"wifi","rxBytes":123,"txBytes":456},{"network":"101","interfaceName":"rmnet_data0","transport":"cellular","rxBytes":789,"txBytes":10}]}""",
            "interface_traffic_sample",
            1_000
        )

        val rows = event.interfaceTrafficRows()

        assertEquals(listOf("wifi", "cellular"), rows.map { it.transport })
        assertEquals(listOf("wlan0", "rmnet_data0"), rows.map { it.interfaceName })
        assertEquals(123L, rows.first().rxBytes)
        assertEquals(10L, rows.last().txBytes)
    }

    @Test
    fun interfaceTrafficRowsPreserveUnavailableCounterLabels() {
        val event = event(
            "Network Actions",
            """{"interfaces":[{"network":"100","interfaceName":"wlan0","transport":"wifi","rxBytes":"Unavailable","txBytes":"Unavailable"}]}""",
            "interface_traffic_sample",
            1_000
        )

        val row = event.interfaceTrafficRows().single()

        assertEquals(-1L, row.rxBytes)
        assertEquals(-1L, row.txBytes)
        assertEquals(true, row.rxUnavailable)
        assertEquals(true, row.txUnavailable)
        assertEquals("Unavailable", formatTrafficBytes(row.rxBytes, row.rxUnavailable))
        assertEquals("Unavailable", formatTrafficBytes(row.txBytes, row.txUnavailable))
    }

    @Test
    fun foregroundDurationIgnoresUnpairedForegroundEvent() {
        val events = listOf(
            event("App Actions", """{"packageName":"com.example"}""", "app_foreground", 1_000),
            event("App Actions", """{"packageName":"com.example"}""", "app_background", 2_500),
            event("App Actions", """{"packageName":"com.example"}""", "app_foreground", 3_000)
        )

        assertEquals(1_500, foregroundDuration(events))
    }

    @Test
    fun notificationHelpersFilterByStateAndPackage() {
        val events = listOf(
            event("Notifications", """{"packageName":"com.chat"}""", "notification_posted", 1_000),
            event("Notifications", """{"packageName":"com.chat"}""", "notification_updated", 2_000),
            event("Notifications", """{"packageName":"com.mail"}""", "notification_removed", 3_000),
            event("App Actions", """{"packageName":"com.chat"}""", "app_foreground", 4_000)
        )

        assertEquals(listOf("com.chat", "com.mail"), notificationPackages(events))
        assertEquals(3, filteredNotificationEvents(events, null, null).size)
        assertEquals(1, filteredNotificationEvents(events, "notification_updated", null).size)
        assertEquals(2, filteredNotificationEvents(events, null, "com.chat").size)
        assertEquals(0, filteredNotificationEvents(events, "notification_removed", "com.chat").size)
    }

    @Test
    fun phoneServiceAndBootEventsSelectsRelatedTamperEvidence() {
        val events = listOf(
            event("Tamper / Integrity", """{"restart":"start"}""", "service_start", 2_000),
            event("Tamper / Integrity", """{"recoveryType":"sticky_restart_without_intent"}""", "service_crash_recovery", 2_500, evidence = "Inferred", confidence = 0.65),
            event("Tamper / Integrity", """{"action":"android.intent.action.BOOT_COMPLETED"}""", "boot_resume_requested", 1_000),
            event("Tamper / Integrity", """{"count":1}""", "direct_boot_journal_merged", 3_000),
            event("Tamper / Integrity", """{"reason":"PIN-verified user requested session stop"}""", "service_stop", 3_500),
            event("Phone Actions", """{"action":"android.intent.action.SCREEN_ON"}""", "screen_on", 4_000),
            event("Tamper / Integrity", "{}", "heartbeat", 5_000)
        )

        val selected = phoneServiceAndBootEvents(events)

        assertEquals(listOf("boot_resume_requested", "service_start", "service_crash_recovery", "direct_boot_journal_merged", "service_stop"), selected.map { it.eventType })
    }

    @Test
    fun accessibleSettingsEventsSelectsSettingsAndDeveloperSignals() {
        val settings = event("Phone Actions", """{"airplaneModeOn":true}""", "settings_state_changed", 2_000)
        val developer = event("Phone Actions", """{"adbEnabled":true}""", "developer_options_signal", 1_000)
        val permission = event("Phone Actions", """{"usageAccess":false}""", "permission_state_changed", 3_000)

        assertEquals(
            listOf("developer_options_signal", "settings_state_changed"),
            accessibleSettingsEvents(listOf(settings, developer, permission)).map { it.eventType }
        )
    }

    @Test
    fun reportCountersCountSettingsAndDeveloperSignals() {
        val events = listOf(
            event("Phone Actions", "{}", "settings_state_changed", 1_000),
            event("Phone Actions", "{}", "developer_options_signal", 2_000),
            event("Phone Actions", "{}", "permission_state_changed", 3_000),
            event("Tamper / Integrity", "{}", "settings_state_changed", 4_000)
        )

        assertEquals(2, ReportCounters.settingsChangedCount(events))
    }

    @Test
    fun reportCountersDoNotCountPackageReplacementStagesAsInstallsOrRemovals() {
        val events = listOf(
            event("App Actions", """{"packageName":"fresh"}""", "package_added", 1_000),
            event("App Actions", """{"packageName":"gone"}""", "package_removed", 2_000),
            event("App Actions", """{"packageName":"updated","replacing":true}""", "package_replace_added", 3_000),
            event("App Actions", """{"packageName":"updated","replacing":true}""", "package_replace_removed", 4_000),
            event("App Actions", """{"packageName":"updated"}""", "package_updated", 5_000)
        )

        assertEquals(1, ReportCounters.packageInstalledCount(events))
        assertEquals(1, ReportCounters.packageRemovedCount(events))
    }

    @Test
    fun gpsFixEventsConvertToMovementFixes() {
        val gps = event(
            "Movement Actions",
            """{"latitude":40.0,"longitude":-75.0,"accuracyMeters":5.5,"provider":"fused"}""",
            "gps_fix"
        ).toGpsFixOrNull()

        assertEquals(40.0, gps?.latitude)
        assertEquals(-75.0, gps?.longitude)
        assertEquals(5.5f, gps?.accuracyMeters)
        assertEquals("fused", gps?.provider)
        assertEquals(null, event("Movement Actions", "{}", "location_permission_missing").toGpsFixOrNull())
    }

    @Test
    fun movementSummarySeparatesMovingAndStationarySegments() {
        val fixes = listOf(
            event("Movement Actions", """{"latitude":40.0,"longitude":-75.0,"accuracyMeters":5,"provider":"fused"}""", "gps_fix").toGpsFixOrNull()!!.copy(timestampUtc = "2026-06-05T00:00:00Z"),
            event("Movement Actions", """{"latitude":40.00001,"longitude":-75.0,"accuracyMeters":5,"provider":"fused"}""", "gps_fix").toGpsFixOrNull()!!.copy(timestampUtc = "2026-06-05T00:01:00Z"),
            event("Movement Actions", """{"latitude":40.001,"longitude":-75.0,"accuracyMeters":5,"provider":"fused"}""", "gps_fix").toGpsFixOrNull()!!.copy(timestampUtc = "2026-06-05T00:02:00Z")
        )

        val summary = movementSummary(fixes)

        assertEquals(60_000, summary.stationaryTimeMs)
        assertEquals(60_000, summary.movingTimeMs)
        assertEquals(5.0, summary.averageAccuracyMeters ?: 0.0, 0.01)
    }

    @Test
    fun peripheralHelpersIdentifyComputerEvidenceAndBondLabels() {
        val events = listOf(
            event("Peripheral Actions", """{"action":"android.intent.action.ACTION_POWER_CONNECTED","device":"","possibleComputerConnection":true}""", "usb_event", 1_000),
            event("Peripheral Actions", """{"action":"android.hardware.usb.action.USB_DEVICE_ATTACHED","device":"/dev/bus/usb/001","possibleComputerConnection":false}""", "usb_event", 2_000),
            event("Peripheral Actions", """{"bondState":12}""", "bluetooth_bond_changed", 3_000)
        )

        assertEquals(1, possibleComputerConnectionEvents(events).size)
        assertEquals("Unpaired", bondStateLabel("10"))
        assertEquals("Pairing", bondStateLabel("11"))
        assertEquals("Paired", bondStateLabel("12"))
        assertEquals("Unknown bond state ()", bondStateLabel(""))
    }

    @Test
    fun dataActionHelpersInferSourcesAndFilterUnavailable() {
        val events = listOf(
            event("Data Actions", """{"source":"SAF","displayName":"a.txt","contentsRead":false}""", "saf_file_seen", 1_000),
            event("Data Actions", """{"source":"MediaStore","displayName":"b.jpg","contentsRead":false}""", "media_file_created", 2_000),
            event("Data Actions", """{"source":"SAF","contentsRead":false,"note":"Select a SAF folder"}""", "saf_folder_not_selected", 3_000),
            event("Data Actions", """{"source":"MediaStore","contentsRead":false,"uri":"content://media/external/file"}""", "mediastore_changed", 3_500),
            event("Network Actions", """{"source":"SAF"}""", "network_available", 4_000)
        )

        assertEquals("SAF", dataActionSource(events[0]))
        assertEquals("MediaStore", dataActionSource(events[1]))
        assertEquals("MediaStore", dataActionSource(events[3]))
        assertEquals("false", events[3].payloadValue("contentsRead"))
        assertEquals("SAF", dataActionSource(event("Data Actions", "{}", "saf_file_deleted")))
        assertEquals("MediaStore", dataActionSource(event("Data Actions", "{}", "media_file_created")))
        assertEquals(4, filteredDataActionEvents(events, null).size)
        assertEquals(1, filteredDataActionEvents(events, "SAF").size)
        assertEquals(2, filteredDataActionEvents(events, "MediaStore").size)
        assertEquals(1, filteredDataActionEvents(events, "Unavailable").size)
    }

    @Test
    fun routeHelpersCreateStableBoundsAndPlaceEventPins() {
        val fixes = listOf(
            fix(40.0, -75.0),
            fix(40.0, -75.0),
            fix(40.1, -74.9)
        )
        val events = listOf(
            event("Network Actions", eventType = "wifi_joined", elapsedMs = 0),
            event("Peripheral Actions", eventType = "usb_event", elapsedMs = 5_000),
            event("Phone Actions", eventType = "developer_options_signal", elapsedMs = 100_000),
            event("Tamper / Integrity", eventType = "heartbeat", elapsedMs = 10_000).copy(timestampUtc = "2026-06-05T00:00:00Z"),
            event("Tamper / Integrity", eventType = "heartbeat", elapsedMs = 190_000).copy(timestampUtc = "2026-06-05T00:03:10Z")
        )
        val notable = notableRouteEvents(events)

        val bounds = routeBounds(fixes)

        assertEquals(40.0, bounds?.minLat ?: 0.0, 0.00001)
        assertEquals(40.1, bounds?.maxLat ?: 0.0, 0.00001)
        assertEquals(listOf("wifi_joined", "usb_event", "developer_options_signal", "heartbeat_gap"), notable.map { it.eventType })
        assertEquals(0, routeEventFixIndex(notable[0], notable, fixes))
        assertEquals(0, routeEventFixIndex(notable[1], notable, fixes))
        assertEquals(1, routeEventFixIndex(notable[2], notable, fixes))
        assertEquals(2, routeEventFixIndex(notable[3], notable, fixes))
        assertEquals(0, routeEventFixIndex(events[0], emptyList(), emptyList()))
    }

    @Test
    fun evidenceHelpersGroupFindingsByReviewPriority() {
        val high = event("Tamper / Integrity", eventType = "heartbeat_gap", elapsedMs = 3_000)
        val medium = event("Tamper / Integrity", eventType = "service_restart_inferred", elapsedMs = 2_000, evidence = "Inferred", confidence = 0.7)
        val info = event("Network Actions", eventType = "wifi_joined", elapsedMs = 1_000)
        val unavailable = event("Movement Actions", eventType = "location_permission_missing", elapsedMs = 4_000, evidence = "Unavailable")

        val buckets = evidenceBuckets(listOf(unavailable, info, medium, high))

        assertEquals("High Confidence", evidenceBucketLabel(high))
        assertEquals("Medium Confidence", evidenceBucketLabel(medium))
        assertEquals("Informational", evidenceBucketLabel(info))
        assertEquals("Unavailable / Permission Missing", evidenceBucketLabel(unavailable))
        assertEquals(listOf("High Confidence", "Medium Confidence", "Informational", "Unavailable / Permission Missing"), buckets.map { it.label })
        assertEquals(listOf(high), buckets.first { it.label == "High Confidence" }.events)
        assertEquals(listOf(unavailable), buckets.first { it.label == "Unavailable / Permission Missing" }.events)
    }

    @Test
    fun evidenceEventsIncludeInferredHeartbeatGaps() {
        val events = listOf(
            event("Tamper / Integrity", eventType = "heartbeat", elapsedMs = 0).copy(timestampUtc = "2026-06-05T00:00:00Z"),
            event("Tamper / Integrity", eventType = "heartbeat", elapsedMs = 180_000).copy(timestampUtc = "2026-06-05T00:03:00Z")
        )

        val evidence = evidenceEvents(events)
        val gap = evidence.single { it.eventType == "heartbeat_gap" }
        val buckets = evidenceBuckets(events)

        assertEquals("Inferred", gap.evidence)
        assertEquals("HeartbeatAnalyzer", gap.sourceCollector)
        assertEquals(true, gap.payloadJson.contains("Logging Interruption"))
        assertEquals(listOf(gap), buckets.first { it.label == "Medium Confidence" }.events)
    }

    @Test
    fun phoneServiceAndBootEventsIncludeInferredRestartAfterGap() {
        val events = listOf(
            event("Tamper / Integrity", eventType = "heartbeat", elapsedMs = 0).copy(timestampUtc = "2026-06-05T00:00:00Z"),
            event("Tamper / Integrity", eventType = "service_start", elapsedMs = 120_000).copy(timestampUtc = "2026-06-05T00:02:00Z"),
            event("Tamper / Integrity", eventType = "heartbeat", elapsedMs = 180_000).copy(timestampUtc = "2026-06-05T00:03:00Z")
        )

        val serviceEvents = phoneServiceAndBootEvents(events)

        assertEquals(listOf("service_start", "service_restart_inferred"), serviceEvents.map { it.eventType })
    }

    @Test
    fun tamperHelpersParseCollectorHealthAndPermissionConcerns() {
        val permissionOk = event(
            "Phone Actions",
            """{"usageAccess":false,"notificationAccess":true,"fineLocation":true,"lostAccess":[],"batteryOptimizationIgnored":true}""",
            "permission_state_changed",
            1_000
        )
        val permissionConcern = event(
            "Phone Actions",
            """{"usageAccess":false,"notificationAccess":true,"fineLocation":true,"lostAccess":["usageAccess"],"batteryOptimizationIgnored":false}""",
            "permission_state_changed",
            2_000
        )
        val health = event(
            "Tamper / Integrity",
            """{"collectors":[{"collector":"UsageCollector","status":"Permission missing","lastSuccessfulEventUtc":"","lastEventType":"","detail":"usage access disabled"},{"collector":"PackageCollector","status":"Active","lastSuccessfulEventUtc":"2026-06-05T00:00:00Z","lastEventType":"package_snapshot","detail":""}],"batteryOptimizationIgnored":false}""",
            "collector_health",
            3_000
        )
        val explicitLoss = event(
            "Tamper / Integrity",
            """{"access":"bluetoothConnect","finding":"Bluetooth permission revoked","bluetoothConnect":false}""",
            "bluetooth_permission_revoked",
            4_000
        )

        val rows = health.collectorHealthRows()

        assertEquals(2, rows.size)
        assertEquals("UsageCollector", rows[0].collector)
        assertEquals("Permission missing", rows[0].status)
        assertEquals(listOf(permissionConcern, explicitLoss), permissionConcernEvents(listOf(permissionOk, permissionConcern, health, explicitLoss)))
        assertEquals(listOf(permissionConcern, health), batteryOptimizationConcernEvents(listOf(permissionOk, permissionConcern, health)))
    }

    @Test
    fun hashChainStatusReportsValidInvalidAndEmptyEventChains() {
        val first = chainedEvent(
            id = 1,
            previousHash = HashChain.GENESIS_HASH,
            payload = """{"a":1}"""
        )
        val second = chainedEvent(
            id = 2,
            previousHash = first.eventHash,
            payload = """{"b":2}"""
        )

        assertEquals("No events", hashChainStatus(emptyList()))
        assertEquals("Valid", hashChainStatus(listOf(second, first)))
        assertEquals("Invalid", hashChainStatus(listOf(first, second.copy(payloadJson = """{"b":3}"""))))
    }

    private fun event(
        category: String,
        payload: String = "{}",
        eventType: String = "type",
        elapsedMs: Long = 0,
        evidence: String = "Observed",
        confidence: Double? = null
    ): IntegrityEvent =
        IntegrityEvent(0, "s", "2026-06-05T00:00:00Z", elapsedMs, category, eventType, "source", evidence, confidence, payload, "p", "h")

    private fun chainedEvent(id: Long, previousHash: String, payload: String): IntegrityEvent {
        val timestamp = "2026-06-05T00:00:0${id}Z"
        val elapsedMs = id * 1_000
        val eventHash = HashChain.eventHash(
            previousHash = previousHash,
            sessionId = "s",
            timestampUtc = timestamp,
            elapsedMs = elapsedMs,
            category = "Tamper / Integrity",
            eventType = "heartbeat",
            sourceCollector = "HeartbeatManager",
            evidence = "Observed",
            confidence = null,
            payloadJson = payload
        )
        return IntegrityEvent(
            id = id,
            sessionId = "s",
            timestampUtc = timestamp,
            elapsedMs = elapsedMs,
            category = "Tamper / Integrity",
            eventType = "heartbeat",
            sourceCollector = "HeartbeatManager",
            evidence = "Observed",
            confidence = null,
            payloadJson = payload,
            previousHash = previousHash,
            eventHash = eventHash
        )
    }

    private fun appSnapshotJson(packageName: String): String =
        """
            {
              "packageName": "$packageName",
              "label": "$packageName",
              "versionName": "1.0",
              "versionCode": 1,
              "installerSource": "com.store",
              "firstInstallTime": 1,
              "lastUpdateTime": 2
            }
        """.trimIndent()

    private fun appSnapshot(packageName: String, label: String, versionCode: Long): AppSnapshot =
        AppSnapshot(
            packageName = packageName,
            label = label,
            versionName = "1.$versionCode",
            versionCode = versionCode,
            installerSource = "com.store",
            firstInstallTime = 1_000L,
            lastUpdateTime = 2_000L
        )

    private fun fix(latitude: Double, longitude: Double): GpsFix =
        GpsFix("2026-06-05T00:00:00Z", latitude, longitude, 5f, "fused")
}
