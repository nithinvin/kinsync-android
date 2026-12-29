package com.kinsync.android.vacation

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kinsync.android.data.AppDatabase
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VacationDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: VacationDao

    private val newYear = LocalDate.of(2027, 1, 1)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.vacationDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun stored() = dao.observeAll().first()

    @Test
    fun savedVacation_isReadBackAndCanBeChanged() = runTest {
        dao.save(VacationPeriod(newYear, newYear.plusDays(3)))
        val saved = stored().single()
        assertEquals(newYear to newYear.plusDays(3), saved.firstDay to saved.lastDay)

        dao.save(saved.copy(lastDay = newYear))

        assertEquals(listOf(saved.copy(lastDay = newYear)), stored())
    }

    @Test
    fun vacations_areInOrderAcrossTheYear() = runTest {
        dao.save(VacationPeriod(newYear.plusDays(9), newYear.plusDays(10)))
        dao.save(VacationPeriod(newYear.minusDays(9), newYear.minusDays(8)))

        assertEquals(listOf(newYear.minusDays(9), newYear.plusDays(9)), stored().map { it.firstDay })
    }

    @Test
    fun deleteEndedBefore_keepsTheDayItself() = runTest {
        dao.save(VacationPeriod(newYear.minusDays(5), newYear.minusDays(1)))
        dao.save(VacationPeriod(newYear.minusDays(3), newYear))

        dao.deleteEndedBefore(newYear)

        assertEquals(listOf(newYear), stored().map { it.lastDay })
    }

    @Test
    fun delete_removesOnlyThatVacation() = runTest {
        dao.save(VacationPeriod(newYear, newYear))
        dao.save(VacationPeriod(newYear.plusDays(5), newYear.plusDays(5)))

        dao.delete(stored().first())

        assertEquals(listOf(newYear.plusDays(5)), stored().map { it.firstDay })
    }
}
