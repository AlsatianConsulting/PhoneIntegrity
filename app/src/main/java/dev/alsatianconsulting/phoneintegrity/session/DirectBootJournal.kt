package dev.alsatianconsulting.phoneintegrity.session

import android.content.Context
import android.os.SystemClock
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import dev.alsatianconsulting.phoneintegrity.util.Time
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object DirectBootJournal {
    private const val PREFS = "direct_boot_journal"
    private const val EVENTS = "events"

    @Synchronized
    fun append(context: Context, eventType: String, action: String?) {
        val storage = context.createDeviceProtectedStorageContext()
        val prefs = storage.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updated = appendEventJson(
            existingJson = prefs.getString(EVENTS, "[]"),
            entry = Entry(
                timestampUtc = Time.utcNow(),
                elapsedRealtime = SystemClock.elapsedRealtime(),
                eventType = eventType,
                action = action ?: ""
            )
        )
        prefs.edit().putString(EVENTS, updated).commit()
    }

    suspend fun mergeIntoEncryptedLog(context: Context, repository: IntegrityRepository): Int {
        val session = repository.activeSession() ?: return 0
        val entries = drain(context)
        entries.forEach { entry ->
            repository.appendEvent(
                session = session,
                category = "Tamper / Integrity",
                eventType = entry.eventType,
                sourceCollector = "DirectBootJournal",
                payload = buildJsonObject {
                    put("bootTimestampUtc", entry.timestampUtc)
                    put("bootElapsedRealtime", entry.elapsedRealtime)
                    put("action", entry.action)
                    put("sessionIdHint", SessionManager(context).activeSessionIdDirectBoot() ?: "")
                    put("message", "Merged from device-protected Direct Boot journal after user unlock")
                },
                evidence = "Observed"
            )
        }
        if (entries.isNotEmpty()) {
            repository.appendEvent(
                session = session,
                category = "Tamper / Integrity",
                eventType = "direct_boot_journal_merged",
                sourceCollector = "DirectBootJournal",
                payload = buildJsonObject {
                    put("count", entries.size)
                    put("message", "Device-protected Direct Boot journal merged into encrypted session log")
                },
                evidence = "Observed"
            )
        }
        return entries.size
    }

    /** Atomic: two service starts racing after boot must not both merge the same entries. */
    @Synchronized
    private fun drain(context: Context): List<Entry> {
        val storage = context.createDeviceProtectedStorageContext()
        val prefs = storage.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val entries = decodeEntries(prefs.getString(EVENTS, "[]"))
        prefs.edit().remove(EVENTS).commit()
        return entries
    }

    internal fun appendEventJson(existingJson: String?, entry: Entry): String {
        return AppJson.instance.encodeToString(decodeEntries(existingJson) + entry)
    }

    internal fun decodeEntries(json: String?): List<Entry> {
        return runCatching {
            AppJson.instance.decodeFromString(ListSerializer(Entry.serializer()), json ?: "[]")
        }.getOrDefault(emptyList())
    }

    @Serializable
    internal data class Entry(
        val timestampUtc: String,
        val elapsedRealtime: Long,
        val eventType: String,
        val action: String
    )
}
