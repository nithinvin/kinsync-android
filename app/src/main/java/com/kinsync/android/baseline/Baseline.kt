package com.kinsync.android.baseline

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The latest result of learning the usual day. There is only one row, and it never leaves the
 * phone (NFR-1).
 */
@Entity(tableName = "baseline")
data class Baseline(
    val computedAtEpochMillis: Long,
    /** Days the result is based on, at most [UsualDayCalculator.MAX_DAYS]. */
    val usableDayCount: Int,
    /** Null while there are fewer than [UsualDayCalculator.MIN_DAYS] usable days. */
    @Embedded val usualDay: UsualDay?,
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
) {
    companion object {
        const val SINGLE_ROW_ID = 1
    }
}
