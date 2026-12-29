package com.kinsync.android.charging

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.data.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChargingEventDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: ChargingEventDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.chargingEventDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun insert(type: ChargingEventType, at: Long) =
        dao.insert(ChargingEvent(eventType = type, timestampEpochMillis = at))

    @Test
    fun emptyDatabase_hasNoEvents() = runTest {
        assertEquals(emptyList<ChargingEvent>(), dao.observeRecent(limit = 10).first())
    }

    @Test
    fun observeRecent_isNewestFirstAndLimited() = runTest {
        insert(ChargingEventType.STARTED, 100)
        insert(ChargingEventType.STOPPED, 300)
        insert(ChargingEventType.STARTED, 300)

        val recent = dao.observeRecent(limit = 2).first()

        assertEquals(listOf(ChargingEventType.STARTED, ChargingEventType.STOPPED), recent.map { it.eventType })
        assertEquals(listOf(300L, 300L), recent.map { it.timestampEpochMillis })
    }

    @Test
    fun observeBetween_includesTheStartButNotTheEnd() = runTest {
        listOf(300L, 99L, 200L, 100L).forEach { insert(ChargingEventType.STARTED, it) }

        assertEquals(listOf(100L, 200L), dao.observeBetween(100, 300).first().map { it.timestampEpochMillis })
    }
}
