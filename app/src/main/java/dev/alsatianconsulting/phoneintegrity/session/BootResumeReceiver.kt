package dev.alsatianconsulting.phoneintegrity.session

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.ContextCompat

class BootResumeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ResumeBroadcastActions.isBootResume(intent.action)) return
        val withoutReboot = BootTracking.seenThisBoot(context, intent.action ?: "")
        val manager = SessionManager(context)
        if (manager.isActiveDirectBoot()) {
            DirectBootJournal.append(
                context,
                if (withoutReboot) "boot_broadcast_without_reboot" else "boot_resume_requested",
                intent.action
            )
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, IntegritySessionService::class.java)
                        .setAction("boot_${intent.action}")
                        .putExtra(IntegritySessionService.EXTRA_NO_REBOOT, withoutReboot)
                )
            } catch (e: RuntimeException) {
                // Android refused the background start (ForegroundServiceStartNotAllowedException);
                // the next boot broadcast, a sticky restart or opening the app resumes it.
                DirectBootJournal.append(context, "boot_resume_blocked", e.javaClass.simpleName)
            }
        }
    }
}

/**
 * Tells a real reboot from Android re-sending a boot broadcast. Android 15+
 * re-sends BOOT_COMPLETED to an app leaving the force-stopped state, so a boot
 * broadcast alone is not proof of a reboot. Each boot action arrives once per
 * boot; the same action again under the same boot count means no reboot.
 */
object BootTracking {
    private const val PREFS = "boot_tracking"

    @Synchronized
    fun seenThisBoot(context: Context, action: String): Boolean {
        val bootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        if (bootCount < 0) return false
        val prefs = context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "count_$action"
        val seen = prefs.getInt(key, -1) == bootCount
        prefs.edit().putInt(key, bootCount).commit()
        return seen
    }
}
