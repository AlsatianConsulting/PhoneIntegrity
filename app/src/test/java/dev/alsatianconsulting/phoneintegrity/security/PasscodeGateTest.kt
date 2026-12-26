package dev.alsatianconsulting.phoneintegrity.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasscodeGateTest {
    @Test
    fun requiresNonBlankVerifiedPin() {
        val gate = PasscodeGate { it == "1234" }

        assertTrue(gate.requirePin("1234"))
        assertFalse(gate.requirePin("9999"))
        assertFalse(gate.requirePin(""))
    }
}
