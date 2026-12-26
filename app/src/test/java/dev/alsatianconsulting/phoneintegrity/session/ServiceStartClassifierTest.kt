package dev.alsatianconsulting.phoneintegrity.session

import android.app.Service
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceStartClassifierTest {
    @Test
    fun classifiesRetryAndRedeliveryAsInferredRecovery() {
        val retry = ServiceStartClassifier.classify("start", Service.START_FLAG_RETRY)
        val redelivery = ServiceStartClassifier.classify("start", Service.START_FLAG_REDELIVERY)

        assertEquals("start_retry_after_failure", retry.recoveryType)
        assertEquals("Inferred", retry.evidence)
        assertEquals(0.75, retry.confidence ?: 0.0, 0.001)
        assertTrue(retry.crashRecoveryLike)

        assertEquals("redelivered_start_after_process_death", redelivery.recoveryType)
        assertEquals("Inferred", redelivery.evidence)
        assertEquals(0.7, redelivery.confidence ?: 0.0, 0.001)
        assertTrue(redelivery.crashRecoveryLike)
    }

    @Test
    fun classifiesStickyNullIntentAsInferredRecovery() {
        val classification = ServiceStartClassifier.classify(null, 0)

        assertEquals("sticky_restart_without_intent", classification.recoveryType)
        assertEquals("Inferred", classification.evidence)
        assertEquals(0.65, classification.confidence ?: 0.0, 0.001)
        assertTrue(classification.crashRecoveryLike)
    }

    @Test
    fun classifiesBootAndExplicitStartsAsObservedNonRecovery() {
        val boot = ServiceStartClassifier.classify("boot_android.intent.action.BOOT_COMPLETED", 0)
        val explicit = ServiceStartClassifier.classify("dev.alsatianconsulting.START", 0)

        assertEquals("boot_resume", boot.recoveryType)
        assertEquals("Observed", boot.evidence)
        assertFalse(boot.crashRecoveryLike)

        assertEquals("explicit_start", explicit.recoveryType)
        assertEquals("Observed", explicit.evidence)
        assertFalse(explicit.crashRecoveryLike)
    }

    @Test
    fun aBootBroadcastWithoutARebootIsAForceStopRestart() {
        val c = ServiceStartClassifier.classify("boot_android.intent.action.BOOT_COMPLETED", 0, noReboot = true)
        org.junit.Assert.assertEquals("restart_after_force_stop", c.recoveryType)
        org.junit.Assert.assertEquals("Inferred", c.evidence)
        org.junit.Assert.assertTrue(c.crashRecoveryLike)
    }
}
