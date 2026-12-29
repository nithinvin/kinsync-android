package com.kinsync.android.vacation

import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VacationPlannerTest {

    private val zoneId = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2027, 1, 18)
    private var now = LocalDateTime.parse("2027-01-18T10:00").atZone(zoneId).toInstant()
    private val dao = FakeVacationDao()
    private val reported = mutableListOf<Long>()

    /** The dates as they were stored at the time of each report. */
    private val storedWhenReported = mutableListOf<List<VacationPeriod>>()

    private val planner = VacationPlanner(
        dao = dao,
        reportChange = { tappedAt ->
            reported += tappedAt
            storedWhenReported += dao.periods.value
        },
        clock = { Clock.fixed(now, zoneId) },
    )

    private fun stored() = dao.periods.value.map { it.firstDay to it.lastDay }

    @Test
    fun `a new vacation is stored first and then reported`() = runBlocking {
        planner.save(VacationDraft(today, today, today.plusDays(2)))

        assertEquals(listOf(today to today.plusDays(2)), stored())
        assertEquals(listOf(now.toEpochMilli()), reported)
        assertEquals(dao.periods.value, storedWhenReported.single())
    }

    @Test
    fun `new dates replace the current vacation and keep earlier ones`() = runBlocking {
        dao.save(VacationPeriod(today.minusDays(20), today.minusDays(18)))
        dao.save(VacationPeriod(today.minusDays(1), today.plusDays(1)))

        planner.save(VacationDraft.of(dao.periods.value.currentOn(today), today).moveLastDay(3))

        assertEquals(
            listOf(today.minusDays(20) to today.minusDays(18), today.minusDays(1) to today.plusDays(4)),
            stored(),
        )
    }

    @Test
    fun `ending a vacation makes today its last day`() = runBlocking {
        dao.save(VacationPeriod(today.minusDays(3), today.plusDays(5)))

        planner.end()

        assertEquals(listOf(today.minusDays(3) to today), stored())
        assertEquals(1, reported.size)
    }

    @Test
    fun `cancelling a planned vacation removes it`() = runBlocking {
        dao.save(VacationPeriod(today.plusDays(1), today.plusDays(5)))

        planner.end()

        assertEquals(emptyList<VacationPeriod>(), dao.periods.value)
        assertEquals(1, reported.size)
    }

    @Test
    fun `nothing is reported if there is nothing to end`() = runBlocking {
        dao.save(VacationPeriod(today.minusDays(5), today.minusDays(1)))

        planner.end()

        assertEquals(emptyList<Long>(), reported)
    }

    @Test
    fun `before 3 in the morning it is still the day before`() = runBlocking {
        now = LocalDateTime.parse("2027-01-19T02:59").atZone(zoneId).toInstant()
        dao.save(VacationPeriod(today.minusDays(3), today.plusDays(5)))

        planner.end()

        assertEquals(today, dao.periods.value.single().lastDay)
        assertNull(dao.periods.value.currentOn(today.plusDays(1)))
    }

    @Test
    fun `dates chosen yesterday are moved out of the past`() = runBlocking {
        planner.save(VacationDraft(today.minusDays(1), today.minusDays(1), today.minusDays(1)))

        assertEquals(listOf(today to today), stored())
    }
}
