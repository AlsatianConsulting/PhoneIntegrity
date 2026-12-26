package dev.alsatianconsulting.phoneintegrity.session

/**
 * Which foreground-service types the session service may claim, so a session
 * survives reboots and restarts on Android 14+ without root.
 *
 * - The base type is `specialUse` on Android 14+ (API 34). `dataSync` cannot be
 *   started from BOOT_COMPLETED on Android 15+ and is capped at 6 hours a day,
 *   which would end a long session or crash the boot resume.
 *   Below API 34 the base type is `dataSync`, which has neither limit there.
 * - A start Android treats as background (boot, unlock, sticky restart) cannot
 *   claim the microphone or MediaProjection, and claims location only with
 *   background location access. Those come back when the app is next opened.
 */
object ForegroundTypePolicy {
    enum class Kind { SPECIAL_USE, DATA_SYNC, LOCATION, MICROPHONE, MEDIA_PROJECTION }

    data class Inputs(
        val sdk: Int,
        val backgroundStart: Boolean,
        val fineLocationGranted: Boolean,
        val backgroundLocationGranted: Boolean,
        val audioWanted: Boolean,
        val microphoneGranted: Boolean,
        val screenRecordingReady: Boolean
    )

    /** Starts that come from the system rather than from the app on screen. */
    fun isBackgroundStart(action: String?): Boolean =
        action == null || action.startsWith("boot_") || action == "user_unlocked"

    fun base(sdk: Int): Kind = if (sdk >= 34) Kind.SPECIAL_USE else Kind.DATA_SYNC

    fun kinds(i: Inputs): Set<Kind> {
        val out = linkedSetOf(base(i.sdk))
        if (i.fineLocationGranted && (!i.backgroundStart || i.backgroundLocationGranted)) out += Kind.LOCATION
        if (!i.backgroundStart && i.audioWanted && i.microphoneGranted) out += Kind.MICROPHONE
        if (!i.backgroundStart && i.screenRecordingReady) out += Kind.MEDIA_PROJECTION
        return out
    }
}
