package dev.alsatianconsulting.phoneintegrity.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val startedAtUtc: String,
    val endedAtUtc: String?,
    val startElapsedRealtime: Long,
    val active: Boolean,
    val baselineJson: String?,
    val finalJson: String?,
    val comparisonJson: String?,
    val lastHash: String
)

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val timestampUtc: String,
    val elapsedMs: Long,
    val category: String,
    val eventType: String,
    val sourceCollector: String,
    val evidence: String,
    val confidence: Double?,
    val encryptedPayloadJson: String,
    val previousHash: String,
    val eventHash: String
)

/** A standalone device baseline; [encryptedJson] under its own Keystore key ("baseline-<id>"). */
@Entity(tableName = "baselines")
data class BaselineEntity(
    @PrimaryKey val id: String,
    val takenAtUtc: String,
    val label: String,
    val encryptedJson: String,
    /** SHA-256 of the plaintext JSON, checked when it is read back. */
    val sha256: String
)

@Entity(tableName = "gps_fixes")
data class GpsFixEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val timestampUtc: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val provider: String?
)
