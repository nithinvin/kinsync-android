package com.kinsync.android.collector

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.data.AppDatabase
import com.kinsync.android.data.Converters
import com.kinsync.android.lastactive.LastPhoneUse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UnlockEventDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: UnlockEventDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.unlockEventDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertAndObserve_returnsInsertedEventMostRecentFirst() = runTest {
        dao.insert(UnlockEvent(eventType = UnlockEventType.SCREEN_ON, timestampEpochMillis = 100L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.USER_PRESENT, timestampEpochMillis = 200L))

        val events = dao.observeRecentEvents().first()

        assertEquals(2, events.size)
        assertEquals(UnlockEventType.USER_PRESENT, events.first().eventType)
    }

    @Test
    fun observeRecentEvents_emptyDatabase_returnsEmptyList() = runTest {
        val events = dao.observeRecentEvents().first()

        assertTrue(events.isEmpty())
    }

    @Test
    fun observeRecentEvents_respectsLimit() = runTest {
        repeat(5) { index ->
            dao.insert(UnlockEvent(eventType = UnlockEventType.SCREEN_OFF, timestampEpochMillis = index.toLong()))
        }

        val events = dao.observeRecentEvents(limit = 2).first()

        assertEquals(2, events.size)
    }

    @Test
    fun latestUnlock_ignoresLaterAndOtherEvents() = runTest {
        assertEquals(null, dao.latestUnlock(1_000))
        dao.insert(UnlockEvent(eventType = UnlockEventType.USER_PRESENT, timestampEpochMillis = 100L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.USER_PRESENT, timestampEpochMillis = 200L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.SCREEN_ON, timestampEpochMillis = 300L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.USER_PRESENT, timestampEpochMillis = 2_000L))

        assertEquals(200L, dao.latestUnlock(1_000))
        assertEquals(listOf(200L, 300L), dao.eventsBetween(200, 1_000).map { it.timestampEpochMillis })
    }

    @Test
    fun lastPhoneUse_isNowWhileInUseAndTheScreenOffAfterwards() = runTest {
        var isInUse = true
        val lastPhoneUse = LastPhoneUse(dao, isInUse = { isInUse })
        assertEquals(5_000L, lastPhoneUse.at(5_000))

        isInUse = false
        assertEquals(null, lastPhoneUse.at(5_000))

        dao.insert(UnlockEvent(eventType = UnlockEventType.USER_PRESENT, timestampEpochMillis = 100L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.SCREEN_OFF, timestampEpochMillis = 900L))
        assertEquals(900L, lastPhoneUse.at(5_000))
    }

    @Test
    fun count_matchesNumberOfInsertedEvents() = runTest {
        dao.insert(UnlockEvent(eventType = UnlockEventType.SCREEN_ON, timestampEpochMillis = 1L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.SCREEN_OFF, timestampEpochMillis = 2L))

        assertEquals(2, dao.count())
    }

    @Test
    fun observeBetween_returnsOnlyTheDayOldestFirst() = runTest {
        dao.insert(UnlockEvent(eventType = UnlockEventType.USER_PRESENT, timestampEpochMillis = 999L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.USER_PRESENT, timestampEpochMillis = 1_500L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.SCREEN_ON, timestampEpochMillis = 1_000L))
        dao.insert(UnlockEvent(eventType = UnlockEventType.USER_PRESENT, timestampEpochMillis = 2_000L))

        val day = dao.observeBetween(1_000L, 2_000L).first()

        assertEquals(listOf(1_000L, 1_500L), day.map { it.timestampEpochMillis })
    }
}
