package dev.alsatianconsulting.phoneintegrity.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface IntegrityDao {
    @Query("SELECT * FROM sessions WHERE active = 1 ORDER BY startedAtUtc DESC LIMIT 1")
    suspend fun activeSession(): SessionEntity?

    @Query("SELECT * FROM sessions ORDER BY startedAtUtc DESC LIMIT 1")
    fun latestSessionFlow(): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE id = :sessionId")
    suspend fun session(sessionId: String): SessionEntity?

    @Query("SELECT id FROM sessions")
    suspend fun sessionIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: SessionEntity)

    @Update
    suspend fun updateSession(session: SessionEntity)

    /** Moves only the hash-chain head, so an event logged during a stop cannot undo the stop. */
    @Query("UPDATE sessions SET lastHash = :hash WHERE id = :sessionId")
    suspend fun updateLastHash(sessionId: String, hash: String)

    @Query("SELECT * FROM events WHERE sessionId = :sessionId ORDER BY id DESC LIMIT 1")
    suspend fun lastEvent(sessionId: String): EventEntity?

    @Query("UPDATE sessions SET startElapsedRealtime = :startElapsedRealtime WHERE id = :sessionId")
    suspend fun updateStartElapsed(sessionId: String, startElapsedRealtime: Long)

    @Insert
    suspend fun insertEvent(event: EventEntity): Long

    @Query("SELECT * FROM events WHERE sessionId = :sessionId ORDER BY id ASC")
    suspend fun events(sessionId: String): List<EventEntity>

    @Query("SELECT * FROM events WHERE sessionId = :sessionId ORDER BY id ASC")
    fun eventsFlow(sessionId: String): Flow<List<EventEntity>>

    @Query("SELECT * FROM gps_fixes WHERE sessionId = :sessionId ORDER BY timestampUtc ASC")
    suspend fun gpsFixes(sessionId: String): List<GpsFixEntity>

    @Insert
    suspend fun insertGpsFix(fix: GpsFixEntity)

    @Query("DELETE FROM events WHERE sessionId = :sessionId")
    suspend fun deleteEvents(sessionId: String)

    @Query("DELETE FROM gps_fixes WHERE sessionId = :sessionId")
    suspend fun deleteGps(sessionId: String)

    @Query("DELETE FROM sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM events")
    suspend fun deleteAllEvents()

    @Query("DELETE FROM gps_fixes")
    suspend fun deleteAllGps()

    @Query("DELETE FROM sessions")
    suspend fun deleteAllSessions()

    @Insert
    suspend fun insertBaseline(baseline: BaselineEntity)

    @Query("SELECT * FROM baselines ORDER BY takenAtUtc DESC")
    fun baselinesFlow(): Flow<List<BaselineEntity>>

    @Query("SELECT * FROM baselines WHERE id = :id")
    suspend fun baseline(id: String): BaselineEntity?

    @Query("SELECT id FROM baselines")
    suspend fun baselineIds(): List<String>

    @Query("DELETE FROM baselines WHERE id = :id")
    suspend fun deleteBaseline(id: String)

    @Query("DELETE FROM baselines")
    suspend fun deleteAllBaselines()
}
