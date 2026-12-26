package dev.alsatianconsulting.phoneintegrity.data.repository

import android.content.Context
import android.os.SystemClock
import androidx.room.Room
import dev.alsatianconsulting.phoneintegrity.data.db.EventEntity
import dev.alsatianconsulting.phoneintegrity.data.db.GpsFixEntity
import dev.alsatianconsulting.phoneintegrity.data.db.IntegrityDatabase
import dev.alsatianconsulting.phoneintegrity.data.db.SessionEntity
import dev.alsatianconsulting.phoneintegrity.data.model.AppDiff
import dev.alsatianconsulting.phoneintegrity.data.model.GpsFix
import dev.alsatianconsulting.phoneintegrity.data.model.IntegrityEvent
import dev.alsatianconsulting.phoneintegrity.data.model.ReportSummary
import dev.alsatianconsulting.phoneintegrity.data.model.SessionSnapshot
import dev.alsatianconsulting.phoneintegrity.security.CryptoManager
import dev.alsatianconsulting.phoneintegrity.security.DatabaseKeyManager
import dev.alsatianconsulting.phoneintegrity.storage.SessionFileStore
import dev.alsatianconsulting.phoneintegrity.util.AppJson
import dev.alsatianconsulting.phoneintegrity.util.CanonicalJson
import dev.alsatianconsulting.phoneintegrity.util.Geo
import dev.alsatianconsulting.phoneintegrity.util.Time
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import java.time.Duration
import java.time.Instant
import java.util.UUID
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import androidx.room.withTransaction

class IntegrityRepository(
    private val context: Context,
    private val database: IntegrityDatabase = encryptedDatabase(context),
    private val cryptoManager: CryptoManager = CryptoManager(),
    private val sessionFileStore: SessionFileStore = SessionFileStore(context)
) {
    private val dao = database.dao()
    private val json = AppJson.instance
    private val appendMutex = Mutex()

    fun latestSessionFlow(): Flow<SessionEntity?> = dao.latestSessionFlow()

    suspend fun activeSession(): SessionEntity? = dao.activeSession()

    suspend fun startSession(): SessionEntity {
        val existing = dao.activeSession()
        if (existing != null) return existing
        val sessionId = UUID.randomUUID().toString()
        val started = Time.utcNow()
        val baseline = SnapshotBuilder(context).capture(sessionId)
        val session = SessionEntity(
            id = sessionId,
            startedAtUtc = started,
            endedAtUtc = null,
            startElapsedRealtime = SystemClock.elapsedRealtime(),
            active = true,
            baselineJson = json.encodeToString(baseline),
            finalJson = null,
            comparisonJson = null,
            lastHash = HashChain.GENESIS_HASH
        )
        dao.insertSession(session)
        appendEvent(
            session = session,
            category = "Tamper / Integrity",
            eventType = "session_started",
            sourceCollector = "SessionManager",
            payload = mapPayload("message" to "Integrity session started")
        )
        return dao.session(sessionId) ?: session
    }

    suspend fun stopSession(pinVerified: Boolean): SessionEntity {
        require(pinVerified) { "PIN required to stop session" }
        val active = requireNotNull(dao.activeSession()) { "No active session" }
        val finalState = SnapshotBuilder(context).capture(active.id)
        val baseline = active.baselineJson?.let { json.decodeFromString<SessionSnapshot>(it) }
        val comparison = if (baseline != null) {
            DiffEngine.diffSnapshots(baseline, finalState)
        } else {
            AppDiff(emptyList(), emptyList(), emptyList())
        }
        appendEvent(
            session = active,
            category = "Tamper / Integrity",
            eventType = "session_stopped",
            sourceCollector = "SessionManager",
            payload = mapPayload("message" to "Integrity session stopped")
        )
        // Under the append lock: a collector event landing between the read and
        // the write would otherwise be lost from the chain head.
        return appendMutex.withLock {
            val refreshed = dao.session(active.id) ?: active
            val stopped = refreshed.copy(
                endedAtUtc = Time.utcNow(),
                active = false,
                finalJson = json.encodeToString(finalState),
                comparisonJson = json.encodeToString(comparison)
            )
            dao.updateSession(stopped)
            stopped
        }
    }

    suspend fun appendEvent(
        session: SessionEntity,
        category: String,
        eventType: String,
        sourceCollector: String,
        payload: JsonObject,
        evidence: String = "Observed",
        confidence: Double? = null,
        timestampUtc: String = Time.utcNow()
    ): IntegrityEvent = appendMutex.withLock {
        // One database transaction per append: reading the chain head, inserting
        // the event and moving the head can't interleave with another writer,
        // even one in another process. The head is the last stored event.
        database.withTransaction { appendLocked(session, category, eventType, sourceCollector, payload, evidence, confidence, timestampUtc) }
    }

    private suspend fun appendLocked(
        session: SessionEntity,
        category: String,
        eventType: String,
        sourceCollector: String,
        payload: JsonObject,
        evidence: String,
        confidence: Double?,
        timestampUtc: String
    ): IntegrityEvent {
        val current = dao.session(session.id) ?: session
        val previousHash = dao.lastEvent(current.id)?.eventHash ?: current.lastHash
        val payloadJson = CanonicalJson.canonicalize(payload)
        val elapsedMs = sessionElapsedMs(current, timestampUtc)
        val eventHash = HashChain.eventHash(
            previousHash,
            current.id,
            timestampUtc,
            elapsedMs,
            category,
            eventType,
            sourceCollector,
            evidence,
            confidence,
            payloadJson
        )
        val encrypted = cryptoManager.encrypt(current.id, payloadJson)
        val id = dao.insertEvent(
            EventEntity(
                sessionId = current.id,
                timestampUtc = timestampUtc,
                elapsedMs = elapsedMs,
                category = category,
                eventType = eventType,
                sourceCollector = sourceCollector,
                evidence = evidence,
                confidence = confidence,
                encryptedPayloadJson = encrypted,
                previousHash = previousHash,
                eventHash = eventHash
            )
        )
        dao.updateLastHash(current.id, eventHash)
        return IntegrityEvent(
            id = id,
            sessionId = current.id,
            timestampUtc = timestampUtc,
            elapsedMs = elapsedMs,
            category = category,
            eventType = eventType,
            sourceCollector = sourceCollector,
            evidence = evidence,
            confidence = confidence,
            payloadJson = payloadJson,
            previousHash = previousHash,
            eventHash = eventHash
        )
    }

    /**
     * Time since session start on a clock the user can't set. That clock
     * (elapsedRealtime) restarts at zero on reboot; when it goes backwards,
     * the session start is moved so time carries on from the last event plus
     * the wall-clock time the phone was off.
     */
    private suspend fun sessionElapsedMs(session: SessionEntity, timestampUtc: String): Long {
        val now = SystemClock.elapsedRealtime()
        val last = dao.lastEvent(session.id) ?: return now - session.startElapsedRealtime
        if (now - session.startElapsedRealtime >= last.elapsedMs) return now - session.startElapsedRealtime
        val offMs = runCatching {
            java.time.Duration.between(java.time.Instant.parse(last.timestampUtc), java.time.Instant.parse(timestampUtc)).toMillis()
        }.getOrDefault(0L).coerceAtLeast(0L)
        val rebased = now - (last.elapsedMs + offMs)
        dao.updateStartElapsed(session.id, rebased)
        return now - rebased
    }

    suspend fun events(sessionId: String): List<IntegrityEvent> =
        dao.events(sessionId).map { entity ->
            IntegrityEvent(
                id = entity.id,
                sessionId = entity.sessionId,
                timestampUtc = entity.timestampUtc,
                elapsedMs = entity.elapsedMs,
                category = entity.category,
                eventType = entity.eventType,
                sourceCollector = entity.sourceCollector,
                evidence = entity.evidence,
                confidence = entity.confidence,
                payloadJson = runCatching { cryptoManager.decrypt(entity.sessionId, entity.encryptedPayloadJson) }
                    .getOrElse { """{"unavailable":"Payload key missing or erased"}""" },
                previousHash = entity.previousHash,
                eventHash = entity.eventHash
            )
        }

    suspend fun gpsFixes(sessionId: String): List<GpsFix> = dao.gpsFixes(sessionId).map {
        GpsFix(it.timestampUtc, it.latitude, it.longitude, it.accuracyMeters, it.provider)
    }

    suspend fun insertGpsFix(sessionId: String, fix: GpsFix) {
        dao.insertGpsFix(
            GpsFixEntity(
                sessionId = sessionId,
                timestampUtc = fix.timestampUtc,
                latitude = fix.latitude,
                longitude = fix.longitude,
                accuracyMeters = fix.accuracyMeters,
                provider = fix.provider
            )
        )
    }

    suspend fun reportSummary(session: SessionEntity): ReportSummary {
        val events = events(session.id)
        val fixes = gpsFixes(session.id)
        val comparison = session.comparisonJson?.let { json.decodeFromString<AppDiff>(it) }
        val interruptions = HeartbeatAnalyzer.gaps(events)
        val highPriorityFindings = ReportSummaryFindings.highPriorityFindings(events, interruptions)
        val start = Instant.parse(session.startedAtUtc)
        val end = session.endedAtUtc?.let { Instant.parse(it) } ?: Instant.now()
        return ReportSummary(
            sessionId = session.id,
            startTimeUtc = session.startedAtUtc,
            endTimeUtc = session.endedAtUtc,
            sessionLengthMs = Duration.between(start, end).toMillis(),
            totalEvents = events.size,
            highPriorityFindings = highPriorityFindings,
            appsOpenedCount = events.count { it.eventType == "app_foreground" },
            appsInstalledCount = comparison?.installed?.size ?: ReportCounters.packageInstalledCount(events),
            appsRemovedCount = comparison?.uninstalled?.size ?: ReportCounters.packageRemovedCount(events),
            settingsChangedCount = comparison?.settingsChanges?.size?.takeIf { it > 0 } ?: ReportCounters.settingsChangedCount(events),
            usbEventsCount = events.count { it.category == "Peripheral Actions" && it.eventType.contains("usb") },
            bluetoothPairingCount = events.count { it.eventType.contains("bluetooth") },
            wifiJoinsCount = events.count { it.eventType == "wifi_joined" },
            notificationCount = events.count { it.category == "Notifications" },
            distanceMeters = Geo.distanceMeters(fixes),
            loggingInterruptionsCount = interruptions.size
        )
    }

    suspend fun deleteSessionWithCryptoErase(sessionId: String, pinVerified: Boolean) {
        require(pinVerified) { "PIN required to delete session data" }
        cryptoManager.cryptoErase(sessionId)
        check(sessionFileStore.deleteSessionFiles(sessionId)) { "Unable to delete session files for $sessionId" }
        dao.deleteEvents(sessionId)
        dao.deleteGps(sessionId)
        dao.deleteSession(sessionId)
    }

    // ---- standalone device baselines ----

    fun baselinesFlow(): Flow<List<dev.alsatianconsulting.phoneintegrity.data.db.BaselineEntity>> = dao.baselinesFlow()

    suspend fun captureBaseline(label: String): dev.alsatianconsulting.phoneintegrity.baseline.DeviceBaseline {
        val id = UUID.randomUUID().toString()
        val baseline = dev.alsatianconsulting.phoneintegrity.baseline.BaselineCollector(context)
            .capture(id, label.trim(), Time.utcNow())
        val plain = json.encodeToString(baseline)
        dao.insertBaseline(
            dev.alsatianconsulting.phoneintegrity.data.db.BaselineEntity(
                id = id,
                takenAtUtc = baseline.takenAtUtc,
                label = baseline.label,
                encryptedJson = cryptoManager.encrypt(baselineKey(id), plain),
                sha256 = dev.alsatianconsulting.phoneintegrity.util.Hashing.sha256Hex(plain)
            )
        )
        return baseline
    }

    /** The baseline, or null when missing or when its stored hash no longer matches. */
    suspend fun loadBaseline(id: String): dev.alsatianconsulting.phoneintegrity.baseline.DeviceBaseline? {
        val row = dao.baseline(id) ?: return null
        val plain = runCatching { cryptoManager.decrypt(baselineKey(id), row.encryptedJson) }.getOrNull() ?: return null
        if (dev.alsatianconsulting.phoneintegrity.util.Hashing.sha256Hex(plain) != row.sha256) return null
        return json.decodeFromString<dev.alsatianconsulting.phoneintegrity.baseline.DeviceBaseline>(plain)
    }

    suspend fun deleteBaselineWithCryptoErase(id: String, pinVerified: Boolean) {
        require(pinVerified) { "PIN required to delete a baseline" }
        cryptoManager.cryptoErase(baselineKey(id))
        dao.deleteBaseline(id)
    }

    private fun baselineKey(id: String) = "baseline-$id"

    suspend fun resetAllSessionsWithCryptoErase() {
        dao.baselineIds().forEach { cryptoManager.cryptoErase(baselineKey(it)) }
        dao.deleteAllBaselines()
        dao.sessionIds().forEach { sessionId ->
            cryptoManager.cryptoErase(sessionId)
        }
        check(sessionFileStore.deleteAllSessionFiles()) { "Unable to delete local session files" }
        dao.deleteAllEvents()
        dao.deleteAllGps()
        dao.deleteAllSessions()
    }

    companion object {
        private fun encryptedDatabase(context: Context): IntegrityDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = DatabaseKeyManager(context).getOrCreatePassphrase()
            val factory = SupportOpenHelperFactory(passphrase)
            return Room.databaseBuilder(
                context.applicationContext,
                IntegrityDatabase::class.java,
                "phone_integrity.db"
            )
                .openHelperFactory(factory)
                .addMigrations(IntegrityDatabase.MIGRATION_1_2)
                .build()
        }

        fun mapPayload(vararg pairs: Pair<String, String>): JsonObject =
            dev.alsatianconsulting.phoneintegrity.util.CanonicalJson.simplePayload(*pairs)
    }
}
