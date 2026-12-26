package dev.alsatianconsulting.phoneintegrity.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectBootJournalTest {
    @Test
    fun appendEventJsonPreservesExistingEntries() {
        val first = DirectBootJournal.Entry(
            timestampUtc = "2026-06-05T00:00:00Z",
            elapsedRealtime = 100,
            eventType = "boot_resume_requested",
            action = "android.intent.action.BOOT_COMPLETED"
        )
        val second = DirectBootJournal.Entry(
            timestampUtc = "2026-06-05T00:00:10Z",
            elapsedRealtime = 200,
            eventType = "user_unlocked_resume_requested",
            action = "android.intent.action.USER_UNLOCKED"
        )

        val encoded = DirectBootJournal.appendEventJson(
            DirectBootJournal.appendEventJson("[]", first),
            second
        )

        val decoded = DirectBootJournal.decodeEntries(encoded)
        assertEquals(listOf(first, second), decoded)
    }

    @Test
    fun decodeEntriesTreatsCorruptJournalAsEmpty() {
        assertTrue(DirectBootJournal.decodeEntries("not-json").isEmpty())
        assertTrue(DirectBootJournal.decodeEntries(null).isEmpty())
    }

    @Test
    fun appendEventJsonRecoversFromCorruptJournal() {
        val entry = DirectBootJournal.Entry(
            timestampUtc = "2026-06-05T00:00:00Z",
            elapsedRealtime = 100,
            eventType = "locked_boot_service_deferred",
            action = "dev.alsatianconsulting.phoneintegrity.START"
        )

        val decoded = DirectBootJournal.decodeEntries(
            DirectBootJournal.appendEventJson("{corrupt", entry)
        )

        assertEquals(listOf(entry), decoded)
    }

    @Test
    fun resumeBroadcastActionsAllowOnlyExpectedSystemActions() {
        assertTrue(ResumeBroadcastActions.isBootResume("android.intent.action.LOCKED_BOOT_COMPLETED"))
        assertTrue(ResumeBroadcastActions.isBootResume("android.intent.action.BOOT_COMPLETED"))
        assertTrue(ResumeBroadcastActions.isUserUnlocked("android.intent.action.USER_UNLOCKED"))

        assertEquals(false, ResumeBroadcastActions.isBootResume("dev.example.SPOOFED_BOOT"))
        assertEquals(false, ResumeBroadcastActions.isBootResume(null))
        assertEquals(false, ResumeBroadcastActions.isUserUnlocked("dev.example.SPOOFED_UNLOCK"))
        assertEquals(false, ResumeBroadcastActions.isUserUnlocked(null))
    }
}
