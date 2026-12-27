package com.kinsync.android.baseline

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BaselineDao {
    /** Stores the baseline in place of the previous one. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replace(baseline: Baseline)

    /** The latest baseline, or null if none was calculated yet. */
    @Query("SELECT * FROM baseline LIMIT 1")
    fun observe(): Flow<Baseline?>
}
