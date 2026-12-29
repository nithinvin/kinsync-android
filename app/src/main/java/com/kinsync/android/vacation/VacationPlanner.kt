package com.kinsync.android.vacation

import com.kinsync.android.baseline.ElderDay
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.first

/**
 * Turns vacation mode on, changes it and ends it (FR-4.7). It ends by itself when its last day is
 * over, because every rule asks for the date only.
 *
 * Each change is a tap by the elder, so [reportChange] always reports it as activity. This also
 * replaces the deadline that the backend holds (ADR-0007).
 */
class VacationPlanner(
    private val dao: VacationDao,
    private val reportChange: suspend (tappedAtEpochMillis: Long) -> Unit,
    /** Asked every time, because the phone's time zone can change while the app runs. */
    private val clock: () -> Clock = Clock::systemDefaultZone,
) {
    suspend fun save(draft: VacationDraft) {
        val now = clock()
        val today = today(now)
        val current = dao.observeAll().first().currentOn(today)
        val allowed = draft.on(today)
        dao.save(VacationPeriod(allowed.firstDay, allowed.lastDay, id = current?.id ?: 0))
        reportChange(now.millis())
    }

    /**
     * Cancels a planned vacation. One that is already on ends today: today was not a usual day, so it
     * stays out of the baseline, and from tomorrow the usual window applies again.
     */
    suspend fun end() {
        val now = clock()
        val today = today(now)
        val current = dao.observeAll().first().currentOn(today) ?: return
        if (current.firstDay > today) {
            dao.delete(current)
        } else {
            dao.save(current.copy(lastDay = today))
        }
        reportChange(now.millis())
    }

    private fun today(now: Clock): LocalDate = ElderDay.dateOf(now.millis(), now.zone)
}
