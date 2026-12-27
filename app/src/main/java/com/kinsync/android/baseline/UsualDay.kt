package com.kinsync.android.baseline

import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The elder's usual day (FR-3.1). All minutes count from 03:00, see [ElderDay.clockTime].
 */
data class UsualDay(
    val firstUnlockMinute: Int,
    /** Standard deviation of the first unlock. */
    val firstUnlockSpreadMinutes: Int,
    /** The usual check-in window: the first unlock is expected between these two times. */
    val windowStartMinute: Int,
    val windowEndMinute: Int,
    val unlockCount: Int,
    /** Hours on the clock (0 to 23) with an unlock on at least half of the days. */
    val activeHours: Set<Int>,
)

/** Learns the usual day from past days; the rules are in kinsync-docs ADR-0007. */
object UsualDayCalculator {
    /** How far back days are looked for. */
    const val LOOK_BACK_DAYS = 30

    /** Only the latest usable days count, so the baseline follows slow changes. */
    const val MAX_DAYS = 14

    /** With fewer usable days there is no baseline (FR-3.2). */
    const val MIN_DAYS = 7

    private const val MIN_WINDOW_HALF_WIDTH_MINUTES = 60.0
    private const val WINDOW_SPREAD_FACTOR = 2

    /** Returns null if there are fewer than [MIN_DAYS] days. Extra older days are ignored. */
    fun calculate(usableDays: List<UsableDay>): UsualDay? {
        val days = usableDays.sortedBy { it.date }.takeLast(MAX_DAYS)
        if (days.size < MIN_DAYS) return null

        val firstUnlocks = days.map { it.firstUnlockMinute }
        val median = median(firstUnlocks)
        val spread = standardDeviation(firstUnlocks)
        val halfWidth = max(MIN_WINDOW_HALF_WIDTH_MINUTES, WINDOW_SPREAD_FACTOR * spread)
        return UsualDay(
            firstUnlockMinute = median.roundToInt(),
            firstUnlockSpreadMinutes = spread.roundToInt(),
            // The window never reaches into the day before or after.
            windowStartMinute = (median - halfWidth).roundToInt().coerceAtLeast(0),
            windowEndMinute = (median + halfWidth).roundToInt().coerceAtMost(ElderDay.MINUTES_PER_DAY),
            unlockCount = median(days.map { it.unlockCount }).roundToInt(),
            activeHours = usualActiveHours(days),
        )
    }

    private fun usualActiveHours(days: List<UsableDay>): Set<Int> =
        days.flatMap { it.activeHours }
            .groupingBy { it }
            .eachCount()
            .filterValues { it * 2 >= days.size }
            .keys

    private fun median(values: List<Int>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle].toDouble() else (sorted[middle - 1] + sorted[middle]) / 2.0
    }

    /** Sample standard deviation: the days are a sample of the elder's routine. */
    private fun standardDeviation(values: List<Int>): Double {
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
    }
}
