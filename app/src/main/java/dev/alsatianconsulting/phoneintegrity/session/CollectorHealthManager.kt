package dev.alsatianconsulting.phoneintegrity.session

import android.content.Context
import dev.alsatianconsulting.phoneintegrity.collectors.DataActionsCollector
import dev.alsatianconsulting.phoneintegrity.collectors.OptionalRecordingSettings
import dev.alsatianconsulting.phoneintegrity.data.repository.IntegrityRepository
import dev.alsatianconsulting.phoneintegrity.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class CollectorHealthManager(
    private val context: Context,
    private val repository: IntegrityRepository
) {
    fun start(scope: CoroutineScope): Job = scope.launch {
        while (true) {
            repository.activeSession()?.let { session ->
                val events = repository.events(session.id)
                repository.appendEvent(
                    session = session,
                    category = "Tamper / Integrity",
                    eventType = "collector_health",
                    sourceCollector = "CollectorHealthManager",
                    payload = CollectorHealthSnapshot.payload(
                        permissions = Permissions.snapshot(context),
                        events = events,
                        safFolderCount = selectedSafRootCount(),
                        audioEnabled = OptionalRecordingSettings.isAudioEnabled(context),
                        screenEnabled = OptionalRecordingSettings.isScreenEnabled(context),
                        screenConsentAvailable = events.any { it.eventType == "screen_recording_started" }
                    )
                )
            }
            delay(60_000L)
        }
    }

    private fun selectedSafRootCount(): Int {
        val prefs = context.getSharedPreferences(DataActionsCollector.SAF_PREFS, Context.MODE_PRIVATE)
        return prefs.getStringSet(DataActionsCollector.SAF_ROOTS, emptySet()).orEmpty().size
    }
}
