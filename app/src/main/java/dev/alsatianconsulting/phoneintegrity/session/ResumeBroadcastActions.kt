package dev.alsatianconsulting.phoneintegrity.session

import android.content.Intent

object ResumeBroadcastActions {
    fun isBootResume(action: String?): Boolean =
        action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_BOOT_COMPLETED

    fun isUserUnlocked(action: String?): Boolean =
        action == Intent.ACTION_USER_UNLOCKED
}
