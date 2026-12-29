package com.kinsync.android.vacation

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate

/**
 * A vacation from [firstDay] to [lastDay], both included (FR-4.7). The days are the elder's days,
 * see [com.kinsync.android.baseline.ElderDay]. The dates never leave the phone, because they say
 * when a home is empty (kinsync-docs ADR-0007).
 */
@Entity(tableName = "vacation_periods")
data class VacationPeriod(
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
) {
    operator fun contains(day: LocalDate): Boolean = day in firstDay..lastDay

    companion object {
        /** With a longer vacation too few normal days are left to know the usual day. */
        const val MAX_DAYS = 14
    }
}

fun List<VacationPeriod>.includes(day: LocalDate): Boolean = any { day in it }

/** The vacation that is on or planned; there is at most one. Earlier ones are only kept for the baseline. */
fun List<VacationPeriod>.currentOn(today: LocalDate): VacationPeriod? = firstOrNull { it.lastDay >= today }
