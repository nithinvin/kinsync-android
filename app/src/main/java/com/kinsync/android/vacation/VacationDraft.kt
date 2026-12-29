package com.kinsync.android.vacation

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The dates on the vacation screen. They always stay within what is allowed. */
data class VacationDraft(
    val today: LocalDate,
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    /** The vacation is already on, so its first day is fixed. */
    val hasStarted: Boolean = false,
) {
    val dayCount: Int
        get() = ChronoUnit.DAYS.between(firstDay, lastDay).toInt() + 1

    val canMoveFirstDayBack: Boolean
        get() = !hasStarted && firstDay > today

    val canMoveFirstDayOn: Boolean
        get() = !hasStarted && firstDay < today.plusDays(MAX_DAYS_AHEAD)

    val canMoveLastDayBack: Boolean
        get() = lastDay > earliestLastDay

    val canMoveLastDayOn: Boolean
        get() = lastDay < latestLastDay

    private val earliestLastDay: LocalDate
        get() = maxOf(firstDay, today)

    private val latestLastDay: LocalDate
        get() = firstDay.plusDays(VacationPeriod.MAX_DAYS - 1L)

    /** Moves the whole vacation, so that it keeps its length. */
    fun moveFirstDay(days: Long): VacationDraft {
        if (hasStarted) return this
        return copy(firstDay = firstDay.plusDays(days), lastDay = lastDay.plusDays(days)).withinLimits()
    }

    fun moveLastDay(days: Long): VacationDraft = copy(lastDay = lastDay.plusDays(days)).withinLimits()

    /** The same dates seen on [newToday], for a screen that stayed open overnight. */
    fun on(newToday: LocalDate): VacationDraft = copy(today = newToday).withinLimits()

    private fun withinLimits(): VacationDraft {
        val allowedFirstDay =
            if (hasStarted) firstDay else firstDay.coerceIn(today, today.plusDays(MAX_DAYS_AHEAD))
        val moved = copy(firstDay = allowedFirstDay)
        return moved.copy(lastDay = lastDay.coerceIn(moved.earliestLastDay, moved.latestLastDay))
    }

    companion object {
        private const val MAX_DAYS_AHEAD = 30L
        private const val DEFAULT_DAYS = 3L

        /** Starts with the [current] vacation, or with a suggestion if there is none. */
        fun of(current: VacationPeriod?, today: LocalDate): VacationDraft =
            if (current == null) {
                VacationDraft(today, firstDay = today, lastDay = today.plusDays(DEFAULT_DAYS - 1))
            } else {
                VacationDraft(today, current.firstDay, current.lastDay, hasStarted = current.firstDay <= today)
            }
    }
}
