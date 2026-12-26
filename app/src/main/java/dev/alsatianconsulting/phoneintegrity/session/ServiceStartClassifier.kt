package dev.alsatianconsulting.phoneintegrity.session

import android.app.Service

data class ServiceStartClassification(
    val recoveryType: String,
    val evidence: String,
    val confidence: Double?,
    val description: String,
    val crashRecoveryLike: Boolean
)

object ServiceStartClassifier {
    fun classify(action: String?, flags: Int, noReboot: Boolean = false): ServiceStartClassification {
        val retry = flags and Service.START_FLAG_RETRY != 0
        val redelivery = flags and Service.START_FLAG_REDELIVERY != 0
        return when {
            retry -> ServiceStartClassification(
                recoveryType = "start_retry_after_failure",
                evidence = "Inferred",
                confidence = 0.75,
                description = "Android retried starting the sticky foreground service after a prior failure.",
                crashRecoveryLike = true
            )
            redelivery -> ServiceStartClassification(
                recoveryType = "redelivered_start_after_process_death",
                evidence = "Inferred",
                confidence = 0.7,
                description = "Android redelivered the foreground service start after the service process ended.",
                crashRecoveryLike = true
            )
            action == null -> ServiceStartClassification(
                recoveryType = "sticky_restart_without_intent",
                evidence = "Inferred",
                confidence = 0.65,
                description = "Android restarted the sticky foreground service without the original start intent.",
                crashRecoveryLike = true
            )
            action.startsWith("boot_") && noReboot -> ServiceStartClassification(
                recoveryType = "restart_after_force_stop",
                evidence = "Inferred",
                confidence = 0.8,
                description = "Android re-sent its boot broadcast but the phone did not reboot (same boot count): the app was most likely force-stopped, then restarted.",
                crashRecoveryLike = true
            )
            action.startsWith("boot_") -> ServiceStartClassification(
                recoveryType = "boot_resume",
                evidence = "Observed",
                confidence = null,
                description = "Foreground service start followed a boot resume broadcast.",
                crashRecoveryLike = false
            )
            action == IntegritySessionService.ACTION_FOREGROUND_RESUME -> ServiceStartClassification(
                recoveryType = "app_opened_resume",
                evidence = "Observed",
                confidence = null,
                description = "The service was not running and restarted when the app was opened during a session.",
                crashRecoveryLike = true
            )
            action == "user_unlocked" -> ServiceStartClassification(
                recoveryType = "user_unlocked_resume",
                evidence = "Observed",
                confidence = null,
                description = "Foreground service start followed user unlock.",
                crashRecoveryLike = false
            )
            else -> ServiceStartClassification(
                recoveryType = "explicit_start",
                evidence = "Observed",
                confidence = null,
                description = "Foreground service start was requested explicitly by the app workflow.",
                crashRecoveryLike = false
            )
        }
    }
}
