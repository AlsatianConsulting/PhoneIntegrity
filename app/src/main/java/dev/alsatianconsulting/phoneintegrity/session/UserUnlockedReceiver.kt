package dev.alsatianconsulting.phoneintegrity.session

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class UserUnlockedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ResumeBroadcastActions.isUserUnlocked(intent.action)) return
        val manager = SessionManager(context)
        if (manager.isActiveDirectBoot()) {
            DirectBootJournal.append(context, "user_unlocked_resume_requested", intent.action)
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, IntegritySessionService::class.java)
                        .setAction("user_unlocked")
                )
            } catch (e: RuntimeException) {
                // Android refused the background start (ForegroundServiceStartNotAllowedException);
                // the next boot broadcast, a sticky restart or opening the app resumes it.
                DirectBootJournal.append(context, "user_unlocked_resume_blocked", e.javaClass.simpleName)
            }
        }
    }
}
