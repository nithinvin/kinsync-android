package com.kinsync.android.baseline

import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveHourRangesTest {

    @Test
    fun neighbouringHours_areJoined() {
        assertEquals(listOf(HourRange(5, 8), HourRange(17, 18)), ActiveHourRanges.of(setOf(17, 6, 5, 7)))
    }

    @Test
    fun hoursAroundMidnight_areOneRange() {
        assertEquals(listOf(HourRange(7, 8), HourRange(22, 1)), ActiveHourRanges.of(setOf(0, 22, 23, 7)))
    }

    @Test
    fun rangesEndWhereTheDayEnds() {
        assertEquals(listOf(HourRange(3, 4), HourRange(2, 3)), ActiveHourRanges.of(setOf(2, 3)))
    }

    @Test
    fun noHours_noRanges() {
        assertEquals(emptyList<HourRange>(), ActiveHourRanges.of(emptySet()))
    }
}
