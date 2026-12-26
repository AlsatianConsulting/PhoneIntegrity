package dev.alsatianconsulting.phoneintegrity.collectors

import android.app.Notification
import android.app.NotificationManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.alsatianconsulting.phoneintegrity.PhoneIntegrityApp
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class NotificationCollector : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seenKeys = mutableSetOf<String>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val type = if (seenKeys.add(sbn.key)) "notification_posted" else "notification_updated"
        emit(type, sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        seenKeys.remove(sbn.key)
        emit("notification_removed", sbn)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun emit(type: String, sbn: StatusBarNotification) {
        scope.launch {
            val repository = (application as PhoneIntegrityApp).repository
            val session = repository.activeSession() ?: return@launch
            runCatching {
                val notification = sbn.notification
                val extras = notification.extras
                val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                    ?.joinToString("\n") { it.toString() }
                    .orEmpty()
                val importance = runCatching {
                    getSystemService(NotificationManager::class.java)
                        ?.getNotificationChannel(notification.channelId)
                        ?.importance
                }.getOrNull()
                repository.appendEvent(session, "Notifications", type, "NotificationCollector", buildJsonObject {
                    put("packageName", sbn.packageName)
                    put("postTime", sbn.postTime)
                    put("key", sbn.key)
                    put("channelId", notification.channelId ?: "")
                    put("importance", importance ?: -1)
                    put("title", extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString() ?: "")
                    put("text", extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() ?: "")
                    put("bigText", extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString() ?: "")
                    put("lines", lines)
                })
            }.onFailure { error ->
                if (error is CancellationException) throw error
                repository.appendEvent(session, "Tamper / Integrity", "collector_failed", "NotificationCollector", buildJsonObject {
                    put("collector", "NotificationCollector")
                    put("errorType", error::class.java.name)
                    put("message", error.message.orEmpty())
                }, evidence = "Failed")
            }
        }
    }
}
