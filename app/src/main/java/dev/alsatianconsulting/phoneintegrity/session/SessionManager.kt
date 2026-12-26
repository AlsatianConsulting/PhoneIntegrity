package dev.alsatianconsulting.phoneintegrity.session

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dev.alsatianconsulting.phoneintegrity.PhoneIntegrityApp
import dev.alsatianconsulting.phoneintegrity.security.PinManager
import kotlinx.coroutines.flow.first

class SessionManager(private val context: Context) {
    private val app = context.applicationContext as PhoneIntegrityApp
    // Lazy: constructing a SessionManager in direct boot (BootResumeReceiver, before unlock) must not
    // reach the PIN's credential-encrypted prefs. isActiveDirectBoot() below uses device-protected
    // storage only; the PIN is needed only in start/stop/delete, which run after unlock.
    private val pinManager by lazy { PinManager(context) }

    suspend fun startSession(
        pin: String,
        screenCaptureResultCode: Int? = null,
        screenCaptureData: Intent? = null
    ): Boolean {
        if (pinManager.hasPin()) {
            if (!pinManager.verify(pin)) return false
        } else {
            pinManager.setPin(pin)
        }
        val session = app.repository.startSession()
        markActiveDirectBoot(true, session.id)
        ContextCompat.startForegroundService(
            context,
            Intent(context, IntegritySessionService::class.java)
                .setAction(IntegritySessionService.ACTION_START)
                .apply {
                    if (screenCaptureResultCode != null && screenCaptureData != null) {
                        putExtra(IntegritySessionService.EXTRA_SCREEN_CAPTURE_RESULT_CODE, screenCaptureResultCode)
                        putExtra(IntegritySessionService.EXTRA_SCREEN_CAPTURE_DATA, screenCaptureData)
                    }
                }
        )
        return true
    }

    suspend fun stopSession(pin: String): Boolean {
        val verified = pinManager.verify(pin)
        if (!verified) return false
        app.repository.activeSession()?.let { session ->
            app.repository.appendEvent(
                session = session,
                category = "Tamper / Integrity",
                eventType = "service_stop",
                sourceCollector = "SessionManager",
                payload = dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository.mapPayload(
                    "reason" to "PIN-verified user requested session stop"
                )
            )
        }
        app.repository.stopSession(pinVerified = true)
        context.stopService(Intent(context, IntegritySessionService::class.java))
        markActiveDirectBoot(false)
        return true
    }

    suspend fun deleteLatest(pin: String): Boolean {
        val verified = pinManager.verify(pin)
        if (!verified) return false
        val active = app.repository.activeSession()
        if (active != null) return false
        val latest = app.repository.latestSessionFlow().first() ?: return false
        app.repository.deleteSessionWithCryptoErase(latest.id, true)
        pinManager.resetPinForCryptoErase()
        markActiveDirectBoot(false)
        return true
    }

    suspend fun resetAppForForgottenPin() {
        context.stopService(Intent(context, IntegritySessionService::class.java))
        app.repository.resetAllSessionsWithCryptoErase()
        pinManager.resetPinForCryptoErase()
        context.getSharedPreferences("permission_watch", Context.MODE_PRIVATE).edit().clear().commit()
        markActiveDirectBoot(false)
    }

    fun markActiveDirectBoot(active: Boolean, sessionId: String? = null) {
        val storage = context.createDeviceProtectedStorageContext()
        val editor = storage.getSharedPreferences("direct_boot_session", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("active", active)
        if (active && sessionId != null) {
            editor.putString("session_id", sessionId)
        } else if (!active) {
            editor.remove("session_id")
        }
        editor.commit()
    }

    fun isActiveDirectBoot(): Boolean {
        val storage = context.createDeviceProtectedStorageContext()
        return storage.getSharedPreferences("direct_boot_session", Context.MODE_PRIVATE)
            .getBoolean("active", false)
    }

    fun activeSessionIdDirectBoot(): String? {
        val storage = context.createDeviceProtectedStorageContext()
        return storage.getSharedPreferences("direct_boot_session", Context.MODE_PRIVATE)
            .getString("session_id", null)
    }
}
