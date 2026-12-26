package dev.alsatianconsulting.phoneintegrity.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportPasswordTest {
    @Test fun thePinIsTheDefault() {
        assertEquals("135790", ExportPassword.choose("135790", separate = false, passphrase = "ignored", confirm = "").getOrThrow())
    }

    @Test fun aSeparatePassphraseReplacesThePin() {
        assertEquals("river-copper-9", ExportPassword.choose("135790", true, "river-copper-9", "river-copper-9").getOrThrow())
    }

    @Test fun weakOrMismatchedPassphrasesAreRefused() {
        assertTrue(ExportPassword.choose("1234", true, "short", "short").isFailure)
        assertNotNull(ExportPassword.problem("1234567890123", "1234567890123"))
        assertNotNull(ExportPassword.problem("river-copper-9", "river-copper-8"))
        assertNull(ExportPassword.problem("river-copper-9", "river-copper-9"))
    }
}
