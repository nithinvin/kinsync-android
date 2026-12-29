package com.kinsync.android.ui.vacation

import com.kinsync.android.baseline.Baseline
import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.heartbeat.CheckInRules
import com.kinsync.android.heartbeat.HeartbeatState
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.ProfileRole
import com.kinsync.android.vacation.FakeVacationDao
import com.kinsync.android.vacation.VacationPeriod
import com.kinsync.android.vacation.VacationPlanner
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VacationViewModelTest {

    private val zoneId = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2027, 1, 18)
    private val now = LocalDateTime.parse("2027-01-18T10:00").atZone(zoneId).toInstant()
    private val clock = { Clock.fixed(now, zoneId) }
    private val dao = FakeVacationDao()
    private val baseline = MutableStateFlow<Baseline?>(Baseline(0, 14, UsualDay(240, 20, 180, 300, 30, setOf(7))))
    private val heartbeat = MutableStateFlow(HeartbeatState("p1"))
    private val session = MutableStateFlow<DeviceSession?>(DeviceSession("p1", ProfileRole.ELDER, "Amma", "secret"))
    private var reports = 0
    private var reportGate = CompletableDeferred(Unit)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): VacationViewModel {
        val planner = VacationPlanner(
            dao = dao,
            reportChange = {
                reportGate.await()
                reports++
            },
            clock = clock,
        )
        val viewModel = VacationViewModel(
            vacation = observeCurrentVacation(dao, clock),
            baseline = baseline,
            heartbeat = heartbeat,
            session = session,
            planner = planner,
            rules = CheckInRules(),
            nowEpochMillis = { now.toEpochMilli() },
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect { } }
        return viewModel
    }

    private val VacationViewModel.current: VacationUiState
        get() = checkNotNull(state.value)

    @Test
    fun `turning it on stores the chosen dates`() = runTest {
        val viewModel = viewModel()
        assertTrue(viewModel.current.canSave)
        assertFalse(viewModel.current.canEnd)

        viewModel.moveFirstDay(1)
        viewModel.moveLastDay(1)
        viewModel.save()

        val period = dao.periods.value.single()
        assertEquals(today.plusDays(1) to today.plusDays(4), period.firstDay to period.lastDay)
        assertEquals(1, reports)
        assertFalse(viewModel.current.canSave)
        assertTrue(viewModel.current.canEnd)
        assertFalse(viewModel.current.current.isOn)
    }

    @Test
    fun `new dates can be saved only when they differ`() = runTest {
        dao.save(VacationPeriod(today, today.plusDays(2)))
        val viewModel = viewModel()
        assertTrue(viewModel.current.current.isOn)
        assertFalse(viewModel.current.canSave)

        viewModel.moveLastDay(1)
        assertTrue(viewModel.current.canSave)
        viewModel.moveLastDay(-1)
        assertFalse(viewModel.current.canSave)
    }

    @Test
    fun `after ending it today is the last day and there is nothing left to end`() = runTest {
        dao.save(VacationPeriod(today.minusDays(1), today.plusDays(2)))
        val viewModel = viewModel()

        viewModel.end()

        assertTrue(viewModel.current.current.isLastDay)
        assertFalse(viewModel.current.canEnd)
        viewModel.end()
        assertEquals(1, reports)
    }

    @Test
    fun `a second tap while saving does nothing`() = runTest {
        reportGate = CompletableDeferred()
        val viewModel = viewModel()

        viewModel.save()
        assertTrue(viewModel.current.isSaving)
        assertFalse(viewModel.current.canSave || viewModel.current.canEnd)
        viewModel.save()
        reportGate.complete(Unit)

        assertFalse(viewModel.current.isSaving)
        assertEquals(1, reports)
    }

    @Test
    fun `says whether the backend knows the deadline`() = runTest {
        val viewModel = viewModel()
        assertEquals(DeadlineDelivery.UP_TO_DATE, viewModel.current.delivery)

        heartbeat.value = HeartbeatState("p1", pendingActivityEpochMillis = now.toEpochMilli())
        assertEquals(DeadlineDelivery.WAITING, viewModel.current.delivery)

        session.value = null
        assertEquals(DeadlineDelivery.NOT_PROTECTED, viewModel.current.delivery)

        session.value = DeviceSession("p1", ProfileRole.ELDER, "Amma", "secret")
        heartbeat.value = HeartbeatState("p1")
        baseline.value = Baseline(0, 5, null)
        assertEquals(DeadlineDelivery.NOT_PROTECTED, viewModel.current.delivery)
    }
}
