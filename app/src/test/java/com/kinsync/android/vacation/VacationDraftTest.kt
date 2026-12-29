package com.kinsync.android.vacation

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VacationDraftTest {

    private val today = LocalDate.of(2027, 1, 18)

    private fun VacationDraft.days() = firstDay to lastDay

    @Test
    fun `suggests three days from today`() {
        val draft = VacationDraft.of(current = null, today = today)

        assertEquals(today to today.plusDays(2), draft.days())
        assertEquals(3, draft.dayCount)
        assertFalse(draft.canMoveFirstDayBack)
    }

    @Test
    fun `moving the first day keeps the length`() {
        val draft = VacationDraft.of(null, today).moveFirstDay(5)

        assertEquals(today.plusDays(5) to today.plusDays(7), draft.days())
        assertEquals(today to today.plusDays(2), draft.moveFirstDay(-5).days())
    }

    @Test
    fun `lasts between 1 and 14 days`() {
        val shortest = VacationDraft.of(null, today).moveLastDay(-20)
        assertEquals(1, shortest.dayCount)
        assertFalse(shortest.canMoveLastDayBack)

        val longest = shortest.moveLastDay(50)
        assertEquals(14, longest.dayCount)
        assertFalse(longest.canMoveLastDayOn)
    }

    @Test
    fun `can be planned at most 30 days ahead`() {
        val draft = VacationDraft.of(null, today).moveFirstDay(100)

        assertEquals(today.plusDays(30), draft.firstDay)
        assertFalse(draft.canMoveFirstDayOn)
        assertTrue(draft.canMoveFirstDayBack)
    }

    @Test
    fun `the first day of a vacation that is on cannot change, and it cannot end in the past`() {
        val current = VacationPeriod(today.minusDays(4), today.plusDays(3))
        val draft = VacationDraft.of(current, today)

        assertFalse(draft.canMoveFirstDayBack || draft.canMoveFirstDayOn)
        assertEquals(current.firstDay, draft.moveFirstDay(2).firstDay)
        assertEquals(today, draft.moveLastDay(-20).lastDay)
        assertEquals(current.firstDay.plusDays(13), draft.moveLastDay(20).lastDay)
    }

    @Test
    fun `a screen left open overnight no longer starts in the past`() {
        val draft = VacationDraft.of(null, today).moveLastDay(-2).on(today.plusDays(1))

        assertEquals(today.plusDays(1) to today.plusDays(1), draft.days())
    }
}
