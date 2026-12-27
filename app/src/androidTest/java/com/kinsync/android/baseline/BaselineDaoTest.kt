package com.kinsync.android.baseline

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.data.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: BaselineDao

    private val usualDay = UsualDay(
        firstUnlockMinute = 240,
        firstUnlockSpreadMinutes = 20,
        windowStartMinute = 180,
        windowEndMinute = 300,
        unlockCount = 42,
        activeHours = setOf(7, 8, 21),
    )

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.baselineDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun emptyDatabase_hasNoBaseline() = runTest {
        assertNull(dao.observe().first())
    }

    @Test
    fun baseline_isReadBackUnchanged() = runTest {
        val baseline = Baseline(computedAtEpochMillis = 1L, usableDayCount = 14, usualDay = usualDay)
        dao.replace(baseline)

        assertEquals(baseline, dao.observe().first())
    }

    @Test
    fun usualDayWithoutActiveHours_isReadBackUnchanged() = runTest {
        val baseline = Baseline(1L, usableDayCount = 14, usualDay = usualDay.copy(activeHours = emptySet()))
        dao.replace(baseline)

        assertEquals(baseline, dao.observe().first())
    }

    @Test
    fun newBaseline_replacesTheOldOne() = runTest {
        dao.replace(Baseline(computedAtEpochMillis = 1L, usableDayCount = 14, usualDay = usualDay))
        val notReady = Baseline(computedAtEpochMillis = 2L, usableDayCount = 3, usualDay = null)
        dao.replace(notReady)

        assertEquals(notReady, dao.observe().first())
    }
}
