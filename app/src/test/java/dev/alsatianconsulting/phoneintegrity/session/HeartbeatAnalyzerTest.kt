package dev.alsatianconsulting.phoneintegrity.session

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.repository.HeartbeatAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Test

class HeartbeatAnalyzerTest {
    @Test
    fun detectsHeartbeatGaps() {
        val events = listOf(
            heartbeat("2026-06-05T00:00:00Z"),
            heartbeat("2026-06-05T00:01:00Z"),
            heartbeat("2026-06-05T00:04:00Z")
        )

        val gaps = HeartbeatAnalyzer.gaps(events)

        assertEquals(1, gaps.size)
        assertEquals("Logging Interruption", gaps.single().cause)
    }

    @Test
    fun aQuickRebootIsStillAnInterruption() {
        // Seen on a Pixel 7: the reboot fitted inside the 75 s tolerance.
        val events = listOf(
            heartbeat("2026-12-09T16:27:24Z"),
            event("2026-12-09T16:28:26Z", "boot_resume_requested"),
            heartbeat("2026-12-09T16:28:31Z"),
            heartbeat("2026-12-09T16:29:32Z")
        )
        val gaps = HeartbeatAnalyzer.gaps(events)
        assertEquals(1, gaps.size)
        assertEquals("2026-12-09T16:27:24Z", gaps.single().previousTimestampUtc)
    }

    private fun event(timestamp: String, type: String): IntegrityEvent =
        IntegrityEvent(0, "s", timestamp, 0, "Tamper / Integrity", type, "BootResumeReceiver", "Observed", null, "{}", "p", "h")

    private fun heartbeat(timestamp: String): IntegrityEvent =
        IntegrityEvent(0, "s", timestamp, 0, "Tamper / Integrity", "heartbeat", "HeartbeatManager", "Observed", null, "{}", "p", "h")
}
