package dev.alsatianconsulting.phoneintegrity.data.repository

import dev.alsatianconsulting.phoneintegrity.data.model.HeartbeatGap
import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import java.time.Duration
import java.time.Instant

object HeartbeatAnalyzer {
    /** Events that mean logging stopped, however short the gap around them looks. */
    private val RESTART_EVENTS = setOf("boot_resume_requested", "boot_broadcast_without_reboot", "service_crash_recovery")

    fun gaps(events: List<IntegrityEvent>, expectedMs: Long = 60_000L, toleranceMs: Long = 15_000L): List<HeartbeatGap> {
        val heartbeats = events.filter { it.eventType == "heartbeat" }.sortedBy { it.timestampUtc }
        val restarts = events.filter { it.eventType in RESTART_EVENTS }.map { Instant.parse(it.timestampUtc) }
        return heartbeats.zipWithNext().mapNotNull { (previous, next) ->
            val gapMs = Duration.between(
                Instant.parse(previous.timestampUtc),
                Instant.parse(next.timestampUtc)
            ).toMillis()
            val start = Instant.parse(previous.timestampUtc)
            val end = Instant.parse(next.timestampUtc)
            val restarted = restarts.any { it.isAfter(start) && it.isBefore(end) }
            if (gapMs > expectedMs + toleranceMs || restarted) {
                HeartbeatGap(
                    previousTimestampUtc = previous.timestampUtc,
                    nextTimestampUtc = next.timestampUtc,
                    gapMs = gapMs,
                    evidence = "Inferred",
                    cause = "Logging Interruption"
                )
            } else {
                null
            }
        }
    }
}
