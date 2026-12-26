package dev.alsatianconsulting.phoneintegrity.security

/**
 * How long the PIN is locked after wrong guesses. The first [FREE_TRIES] are
 * free; after that each wrong PIN locks entry for longer, up to an hour per
 * guess. A 6-digit PIN then takes on the order of a century to search through
 * the app; a 4-digit PIN about a year.
 *
 * Nothing is erased on too many tries: wiping the evidence is exactly what
 * someone guessing the PIN might want.
 */
object PinThrottle {
    const val FREE_TRIES = 4
    private val STEPS_MS = longArrayOf(30_000, 60_000, 5 * 60_000, 15 * 60_000, 60 * 60_000)

    /** Lockout that follows the [failures]-th consecutive wrong PIN. */
    fun lockoutMs(failures: Int): Long =
        if (failures <= FREE_TRIES) 0 else STEPS_MS[minOf(failures - FREE_TRIES - 1, STEPS_MS.lastIndex)]

    /** Wrong PINs left before the next one starts a lockout. */
    fun freeTriesLeft(failures: Int): Int = maxOf(0, FREE_TRIES - failures)

    fun describe(ms: Long): String {
        val s = (ms + 999) / 1000
        return when {
            s < 60 -> "$s s"
            s < 3600 -> "${(s + 59) / 60} min"
            else -> "${(s + 3599) / 3600} h"
        }
    }
}
