package dev.alsatianconsulting.phoneintegrity

import android.app.Application
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.security.PinManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PhoneIntegrityApp : Application() {
    val repository: IntegrityRepository by lazy { IntegrityRepository(this) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Someone guessing the PIN during a session is evidence: log every wrong PIN.
        PinManager.onWrongPin = { failures, lockMs, whileLocked ->
            appScope.launch {
                runCatching {
                    repository.activeSession()?.let { session ->
                        repository.appendEvent(
                            session = session,
                            category = "Tamper / Integrity",
                            eventType = if (whileLocked) "pin_attempt_while_locked" else "pin_wrong",
                            sourceCollector = "PinManager",
                            payload = IntegrityRepository.mapPayload(
                                "consecutiveWrongPins" to failures.toString(),
                                (if (whileLocked) "lockRemainingMs" else "lockoutMs") to lockMs.toString()
                            )
                        )
                    }
                }
            }
        }
    }
}
