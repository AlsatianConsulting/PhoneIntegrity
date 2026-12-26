package dev.alsatianconsulting.phoneintegrity.security

class PasscodeGate(private val verifier: (String) -> Boolean) {
    fun requirePin(pin: String): Boolean = pin.isNotBlank() && verifier(pin)
}
