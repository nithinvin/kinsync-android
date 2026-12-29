package com.kinsync.android.vacation

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Keeps the vacations in memory. */
class FakeVacationDao(vararg initial: VacationPeriod) : VacationDao {
    val periods = MutableStateFlow(initial.toList())

    override fun observeAll(): Flow<List<VacationPeriod>> = periods

    override suspend fun save(period: VacationPeriod) {
        val stored = if (period.id == 0L) period.copy(id = (periods.value.maxOfOrNull { it.id } ?: 0) + 1) else period
        periods.value = (periods.value.filter { it.id != stored.id } + stored).sortedBy { it.firstDay }
    }

    override suspend fun delete(period: VacationPeriod) {
        periods.value = periods.value.filter { it.id != period.id }
    }

    override suspend fun deleteEndedBefore(day: LocalDate) {
        periods.value = periods.value.filter { it.lastDay >= day }
    }
}
