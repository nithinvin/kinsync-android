package com.kinsync.android.ui.alerts

import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.KinSyncApiClient
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.FakeSessionStore
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The view model against a small imitation of the backend, with the real client in between. */
@OptIn(ExperimentalCoroutinesApi::class)
class AlertsViewModelTest {

    private val openIds = mutableListOf<String>()
    private val resolvedIds = mutableListOf<String>()
    private var listStatus = 200
    private var resolvedListStatus = 200
    private var resolveStatus = 200
    private val resolveRequests = mutableListOf<String>()
    private val reportedAsResolved = mutableListOf<List<String>>()
    private lateinit var server: MockWebServer

    private val backend = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = synchronized(this) {
            val path = request.path.orEmpty()
            when {
                path.endsWith("/acknowledge") -> {
                    val id = path.split("/")[2]
                    resolveRequests += id
                    if (resolveStatus == 200 && openIds.remove(id)) resolvedIds += id
                    MockResponse().setResponseCode(resolveStatus).setBody("{}")
                        .setHeadersDelay(100, TimeUnit.MILLISECONDS)
                }
                path.endsWith("status=open") -> list(listStatus, openIds)
                else -> list(resolvedListStatus, resolvedIds)
            }
        }

        private fun list(status: Int, ids: List<String>): MockResponse {
            val alerts = ids.joinToString(",") { id ->
                """{"id":"$id","elder":{"display_name":"Amma"},"created_at":"2027-01-21T03:15:40Z"}"""
            }
            return MockResponse().setResponseCode(status).setBody("""{"alerts":[$alerts]}""")
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        server = MockWebServer()
        server.dispatcher = backend
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun viewModel() = AlertsViewModel(
        repository = PairingRepository(
            KinSyncApiClient(server.url("/").toString().removeSuffix("/")),
            FakeSessionStore(DeviceSession("p1", ProfileRole.CAREGIVER, "Priya", "secret")),
        ),
        onResolved = { reportedAsResolved += it },
    )

    private fun AlertsViewModel.resolveAndWait(id: String) = runBlocking {
        resolve(id)
        withTimeout(TIMEOUT_MILLIS) { state.first { it.resolvingId == null } }
    }

    private fun AlertsUiState.openIds() = alerts?.open?.map { it.id }

    @Test
    fun `refresh loads both lists and reports the resolved ones`() = runBlocking {
        openIds += "a2"
        resolvedIds += "a1"
        val viewModel = viewModel()
        assertNull(viewModel.state.value.alerts)

        viewModel.refresh()

        assertEquals(listOf("a2"), viewModel.state.value.openIds())
        assertEquals(listOf("a1"), viewModel.state.value.alerts?.resolved?.map { it.id })
        assertEquals(listOf(listOf("a1")), reportedAsResolved)
    }

    @Test
    fun `a failed refresh keeps the alerts and says that they are outdated`() = runBlocking {
        openIds += "a1"
        val viewModel = viewModel()
        viewModel.refresh()

        listStatus = 502
        viewModel.refresh()
        assertEquals(listOf("a1"), viewModel.state.value.openIds())
        assertTrue(viewModel.state.value.isOutdated)

        listStatus = 200
        resolvedListStatus = 500
        viewModel.refresh()
        assertTrue(viewModel.state.value.isOutdated)

        resolvedListStatus = 200
        viewModel.refresh()
        assertFalse(viewModel.state.value.isOutdated)
    }

    @Test
    fun `resolving moves the alert and shows it at once`() {
        openIds += listOf("a1", "a2")
        val viewModel = viewModel()

        viewModel.resolveAndWait("a1")

        assertEquals(listOf("a2"), viewModel.state.value.openIds())
        assertNull(viewModel.state.value.resolveFailure)
        assertEquals(listOf("a1"), reportedAsResolved.last())
    }

    @Test
    fun `tapping twice sends one request`() = runBlocking {
        openIds += "a1"
        val viewModel = viewModel()

        viewModel.resolve("a1")
        viewModel.resolve("a1")
        withTimeout(TIMEOUT_MILLIS) { viewModel.state.first { it.resolvingId == null } }

        assertEquals(listOf("a1"), resolveRequests)
    }

    @Test
    fun `failed resolving is shown and can be repeated`() {
        openIds += "a1"
        resolveStatus = 502
        val viewModel = viewModel()
        viewModel.resolveAndWait("a1")
        assertEquals(ApiFailure.Unreachable, viewModel.state.value.resolveFailure)
        assertEquals(listOf("a1"), viewModel.state.value.openIds())

        resolveStatus = 200
        viewModel.resolveAndWait("a1")

        assertNull(viewModel.state.value.resolveFailure)
        assertEquals(emptyList<String>(), viewModel.state.value.openIds())
    }

    @Test
    fun `an alert of an elder who left just disappears`() {
        resolveStatus = 404
        val viewModel = viewModel()

        viewModel.resolveAndWait("a1")

        assertNull(viewModel.state.value.resolveFailure)
        assertEquals(emptyList<String>(), viewModel.state.value.openIds())
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
