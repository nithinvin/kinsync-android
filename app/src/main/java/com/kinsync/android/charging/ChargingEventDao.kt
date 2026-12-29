package com.kinsync.android.charging

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChargingEventDao {
    @Insert
    suspend fun insert(event: ChargingEvent): Long

    /** The newest events, newest first. */
    @Query("SELECT * FROM charging_events ORDER BY timestampEpochMillis DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ChargingEvent>>

    /** Events inside [fromEpochMillis, toEpochMillis), oldest first. */
    @Query(
        "SELECT * FROM charging_events " +
            "WHERE timestampEpochMillis >= :fromEpochMillis AND timestampEpochMillis < :toEpochMillis " +
            "ORDER BY timestampEpochMillis, id",
    )
    fun observeBetween(fromEpochMillis: Long, toEpochMillis: Long): Flow<List<ChargingEvent>>
}
