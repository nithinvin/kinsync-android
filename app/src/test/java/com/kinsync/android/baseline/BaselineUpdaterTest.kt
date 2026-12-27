package com.kinsync.android.baseline

import com.kinsync.android.collector.UnlockEvent
import com.kinsync.android.collector.UnlockEventDao
import com.kinsync.android.collector.UnlockEventType
import com.kinsync.android.usage.AppUsageInterval
import com.kinsync.android.usage.AppUsageIntervalDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class BaselineUpdaterTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.parse("2026-12-31T03:30").atZone(zone).toInstant()
    private val unlocks = mutableListOf<UnlockEvent>()
    private val appUsage = mutableListOf<AppUsageInterval>()
    private val baselineDao = FakeBaselineDao()

    private val updater = BaselineUpdater(
        unlockEventDao = object : UnlockEventDao {
            override suspend fun insert(event: UnlockEvent): Long = error("not used")
            override fun observeRecentEvents(limit: Int): Flow<List<UnlockEvent>> = error("not used")
            override fun observeBetween(fromEpochMillis: Long, toEpochMillis: Long) =
                flowOf(unlocks.filter { it.timestampEpochMillis in fromEpochMillis until toEpochMillis })
            override suspend fun count(): Int = error("not used")
        },
        appUsageIntervalDao = object : AppUsageIntervalDao {
            override suspend fun upsertAll(intervals: List<AppUsageInterval>) = error("not used")
            override fun observeOverlapping(fromEpochMillis: Long, toEpochMillis: Long) =
                flowOf(appUsage.filter { it.endEpochMillis > fromEpochMillis && it.startEpochMillis < toEpochMillis })
            override suspend fun count(): Int = error("not used")
        },
        baselineDao = baselineDao,
        clock = { Clock.fixed(now, zone) },
    )

    private class FakeBaselineDao : BaselineDao {
        val stored = MutableStateFlow<Baseline?>(null)
        override suspend fun replace(baseline: Baseline) {
            stored.value = baseline
        }
        override fun observe(): Flow<Baseline?> = stored
    }

    private fun unlockAt(date: LocalDate, hour: Int) {
        unlocks += UnlockEvent(
            eventType = UnlockEventType.USER_PRESENT,
            timestampEpochMillis = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
        )
    }

    private fun unlockOnDaysAgo(daysAgo: IntRange, hour: Int) =
        daysAgo.forEach { unlockAt(LocalDate.of(2026, 12, 31).minusDays(it.toLong()), hour) }

    @Test
    fun enoughDays_storesTheUsualDay() = runTest {
        unlockOnDaysAgo(1..20, hour = 7)

        updater.update()

        val baseline = requireNotNull(baselineDao.stored.value)
        assertEquals(now.toEpochMilli(), baseline.computedAtEpochMillis)
        assertEquals(14, baseline.usableDayCount)
        assertEquals(240, baseline.usualDay?.firstUnlockMinute)
    }

    @Test
    fun tooFewDays_storesOnlyTheirNumber() = runTest {
        unlockOnDaysAgo(1..6, hour = 7)

        updater.update()

        assertEquals(6, baselineDao.stored.value?.usableDayCount)
        assertNull(baselineDao.stored.value?.usualDay)
    }

    @Test
    fun noData_storesZeroDays() = runTest {
        updater.update()

        assertEquals(0, baselineDao.stored.value?.usableDayCount)
        assertNull(baselineDao.stored.value?.usualDay)
    }

    @Test
    fun daysOlderThanTheLookBack_areIgnored() = runTest {
        unlockOnDaysAgo(28..40, hour = 7)

        updater.update()

        assertEquals(3, baselineDao.stored.value?.usableDayCount)
    }

    @Test
    fun recordingGap_leavesTheDayOut() = runTest {
        unlockOnDaysAgo(1..8, hour = 7)
        val earlyApp = LocalDate.of(2026, 12, 30).atTime(4, 0).atZone(zone).toInstant().toEpochMilli()
        appUsage += AppUsageInterval(packageName = "com.example.maps", startEpochMillis = earlyApp, endEpochMillis = earlyApp + 1)

        updater.update()

        assertEquals(7, baselineDao.stored.value?.usableDayCount)
    }
}
