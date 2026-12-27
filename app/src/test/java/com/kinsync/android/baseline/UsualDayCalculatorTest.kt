package com.kinsync.android.baseline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class UsualDayCalculatorTest {

    private fun days(vararg firstUnlockMinutes: Int, unlockCount: Int = 40, activeHours: Set<Int> = setOf(7)) =
        firstUnlockMinutes.mapIndexed { index, minute ->
            UsableDay(LocalDate.of(2026, 12, 1).plusDays(index.toLong()), minute, unlockCount, activeHours)
        }

    private fun calculate(days: List<UsableDay>): UsualDay = requireNotNull(UsualDayCalculator.calculate(days))

    @Test
    fun sixDays_areNotEnoughButSevenAre() {
        assertNull(UsualDayCalculator.calculate(emptyList()))
        assertNull(UsualDayCalculator.calculate(days(*IntArray(6) { 240 })))
        assertNotNull(UsualDayCalculator.calculate(days(*IntArray(7) { 240 })))
    }

    @Test
    fun regularElder_getsTheMinimumWindowOfOneHour() {
        val usualDay = calculate(days(*IntArray(7) { 240 }))

        assertEquals(240, usualDay.firstUnlockMinute)
        assertEquals(0, usualDay.firstUnlockSpreadMinutes)
        assertEquals(180, usualDay.windowStartMinute)
        assertEquals(300, usualDay.windowEndMinute)
    }

    @Test
    fun irregularElder_getsAWindowOfTwiceTheSpread() {
        // Mean 240, squared differences add up to 28 * 40 * 40, so the sample variance is 7466.7.
        val usualDay = calculate(days(120, 160, 200, 240, 280, 320, 360))

        assertEquals(240, usualDay.firstUnlockMinute)
        assertEquals(86, usualDay.firstUnlockSpreadMinutes)
        assertEquals(67, usualDay.windowStartMinute)
        assertEquals(413, usualDay.windowEndMinute)
    }

    @Test
    fun evenNumberOfDays_usesTheMiddleOfTheTwoMiddleValues() {
        assertEquals(245, calculate(days(240, 240, 240, 240, 250, 250, 250, 250)).firstUnlockMinute)
    }

    @Test
    fun oneLateDay_doesNotMoveTheUsualFirstUnlock() {
        assertEquals(240, calculate(days(240, 240, 240, 240, 240, 240, 900)).firstUnlockMinute)
    }

    @Test
    fun window_staysInsideTheDay() {
        val early = calculate(days(*IntArray(7) { 10 }))
        val late = calculate(days(*IntArray(7) { 1_430 }))

        assertEquals(0, early.windowStartMinute)
        assertEquals(ElderDay.MINUTES_PER_DAY, late.windowEndMinute)
    }

    @Test
    fun onlyTheLatestFourteenDaysCount_inAnyOrder() {
        val history = days(*IntArray(10) { 600 }, *IntArray(14) { 240 })

        assertEquals(240, calculate(history.reversed()).firstUnlockMinute)
        assertEquals(0, calculate(history.reversed()).firstUnlockSpreadMinutes)
    }

    @Test
    fun activeHours_needHalfOfTheDays() {
        val fourDays = days(240, 240, 240, 240, activeHours = setOf(7, 20))
        val fourOtherDays = days(240, 240, 240, 240, activeHours = setOf(7)).map { it.copy(date = it.date.plusDays(4)) }
        val oneMoreDay = days(240, activeHours = setOf(7)).map { it.copy(date = it.date.plusDays(8)) }

        assertEquals(setOf(7, 20), calculate(fourDays + fourOtherDays).activeHours)
        assertEquals(setOf(7), calculate(fourDays + fourOtherDays + oneMoreDay).activeHours)
    }

    @Test
    fun unlockCount_isTheMedian() {
        val counts = listOf(10, 40, 41, 42, 43, 44, 200)
        val history = days(*IntArray(7) { 240 }).zip(counts) { day, count -> day.copy(unlockCount = count) }

        assertEquals(42, calculate(history).unlockCount)
    }
}
