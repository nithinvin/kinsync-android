package com.kinsync.android.vacation

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

@Dao
interface VacationDao {
    @Query("SELECT * FROM vacation_periods ORDER BY firstDay")
    fun observeAll(): Flow<List<VacationPeriod>>

    @Upsert
    suspend fun save(period: VacationPeriod)

    @Delete
    suspend fun delete(period: VacationPeriod)

    @Query("DELETE FROM vacation_periods WHERE lastDay < :day")
    suspend fun deleteEndedBefore(day: LocalDate)
}
