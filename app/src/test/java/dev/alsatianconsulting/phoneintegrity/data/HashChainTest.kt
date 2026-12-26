package dev.alsatianconsulting.phoneintegrity.data

import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.repository.HashChain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HashChainTest {
    @Test
    fun verifiesValidChainAndRejectsTampering() {
        val first = event(1, HashChain.GENESIS_HASH, "payload-1")
        val second = event(2, first.eventHash, "payload-2")

        assertTrue(HashChain.verify(listOf(first, second)))
        assertFalse(HashChain.verify(listOf(first, second.copy(payloadJson = "changed"))))
    }

    @Test
    fun eventHashCanonicalizesPayloadJsonBeforeHashing() {
        val first = HashChain.eventHash(
            previousHash = HashChain.GENESIS_HASH,
            sessionId = "session",
            timestampUtc = "2026-06-05T00:00:01Z",
            elapsedMs = 1,
            category = "Phone Actions",
            eventType = "permission_state_changed",
            sourceCollector = "Unit",
            evidence = "Observed",
            confidence = null,
            payloadJson = """{"b":2,"a":{"d":4,"c":3}}"""
        )
        val second = HashChain.eventHash(
            previousHash = HashChain.GENESIS_HASH,
            sessionId = "session",
            timestampUtc = "2026-06-05T00:00:01Z",
            elapsedMs = 1,
            category = "Phone Actions",
            eventType = "permission_state_changed",
            sourceCollector = "Unit",
            evidence = "Observed",
            confidence = null,
            payloadJson = """{"a":{"c":3,"d":4},"b":2}"""
        )

        assertEquals(first, second)
    }

    private fun event(id: Long, previous: String, payload: String): IntegrityEvent {
        val hash = HashChain.eventHash(previous, "session", "2026-06-05T00:00:0${id}Z", id, "App Actions", "test", "Unit", "Observed", null, payload)
        return IntegrityEvent(id, "session", "2026-06-05T00:00:0${id}Z", id, "App Actions", "test", "Unit", "Observed", null, payload, previous, hash)
    }
}
