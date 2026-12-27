package com.kinsync.android.baseline

/** Hours on the clock from [startHour] until [endHour], for example 5 until 9 for 05:00 to 09:00. */
data class HourRange(val startHour: Int, val endHour: Int)

/** Joins single active hours into ranges that are easy to read. */
object ActiveHourRanges {
    private const val HOURS_PER_DAY = 24

    /** Returns the ranges in the order of the elder's day, which starts at 03:00. */
    fun of(activeHours: Set<Int>): List<HourRange> {
        val hoursSinceStart = activeHours.map { Math.floorMod(it - ElderDay.START_HOUR, HOURS_PER_DAY) }.sorted()
        val ranges = mutableListOf<IntRange>()
        for (hour in hoursSinceStart) {
            val previous = ranges.lastOrNull()
            if (previous != null && previous.last == hour - 1) {
                ranges[ranges.lastIndex] = previous.first..hour
            } else {
                ranges += hour..hour
            }
        }
        return ranges.map { HourRange(startHour = clockHour(it.first), endHour = clockHour(it.last + 1)) }
    }

    private fun clockHour(hoursSinceStart: Int): Int = (hoursSinceStart + ElderDay.START_HOUR) % HOURS_PER_DAY
}
