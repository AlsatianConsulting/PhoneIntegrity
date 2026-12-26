package dev.alsatianconsulting.phoneintegrity.export

/**
 * Which password an export ZIP gets. By default it is the PIN, which is easy
 * to share but weak once the file has left the phone: a 6-digit ZIP password
 * can be searched in seconds. The owner can instead choose a separate export
 * passphrase for that export; it is never stored.
 */
object ExportPassword {
    const val MIN_LENGTH = 10

    /** Why [passphrase] can't be used, or null if it can. */
    fun problem(passphrase: String, confirm: String): String? = when {
        passphrase.length < MIN_LENGTH -> "The export passphrase needs at least $MIN_LENGTH characters."
        passphrase.all(Char::isDigit) -> "Use letters as well as digits: an all-number passphrase is quick to guess."
        passphrase != confirm -> "The two export passphrases don't match."
        else -> null
    }

    /** The ZIP password to use, or an error message. The PIN is checked separately. */
    fun choose(pin: String, separate: Boolean, passphrase: String, confirm: String): Result<String> =
        if (!separate) Result.success(pin)
        else problem(passphrase, confirm)?.let { Result.failure(IllegalArgumentException(it)) } ?: Result.success(passphrase)
}
