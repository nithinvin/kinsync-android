package com.kinsync.android.collector

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UnlockEventDao {
    @Insert
    suspend fun insert(event: UnlockEvent): Long

    @Query("SELECT * FROM unlock_events ORDER BY timestampEpochMillis DESC LIMIT :limit")
    fun observeRecentEvents(limit: Int = MAX_DEBUG_SCREEN_EVENTS): Flow<List<UnlockEvent>>

    /** Events inside [fromEpochMillis, toEpochMillis), oldest first. */
    @Query(
        "SELECT * FROM unlock_events " +
            "WHERE timestampEpochMillis >= :fromEpochMillis AND timestampEpochMillis < :toEpochMillis " +
            "ORDER BY timestampEpochMillis",
    )
    fun observeBetween(fromEpochMillis: Long, toEpochMillis: Long): Flow<List<UnlockEvent>>

    /** When the phone was last unlocked, up to and including [untilEpochMillis]; null if never. */
    @Query(
        "SELECT MAX(timestampEpochMillis) FROM unlock_events " +
            "WHERE eventType = 'USER_PRESENT' AND timestampEpochMillis <= :untilEpochMillis",
    )
    suspend fun latestUnlock(untilEpochMillis: Long): Long?

    /** Events from [fromEpochMillis] to [toEpochMillis], both included, oldest first. */
    @Query(
        "SELECT * FROM unlock_events " +
            "WHERE timestampEpochMillis >= :fromEpochMillis AND timestampEpochMillis <= :toEpochMillis " +
            "ORDER BY timestampEpochMillis, id",
    )
    suspend fun eventsBetween(fromEpochMillis: Long, toEpochMillis: Long): List<UnlockEvent>

    @Query("SELECT COUNT(*) FROM unlock_events")
    suspend fun count(): Int

    private companion object {
        const val MAX_DEBUG_SCREEN_EVENTS = 200
    }
}
