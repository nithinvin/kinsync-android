package com.kinsync.android.ui.pairing

import com.kinsync.android.heartbeat.CheckInStatus
import com.kinsync.android.heartbeat.HeartbeatState
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.KinSyncApiClient
import com.kinsync.android.pairing.DeviceSession
import com.kinsync.android.pairing.FakeSessionStore
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The three pairing view models against a local web server, with the real client in between. */
@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelsTest {

    private lateinit var server: MockWebServer
    private var now = Instant.parse("2027-01-20T03:15:00Z")

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun repository(role: ProfileRole?) = PairingRepository(
        KinSyncApiClient(server.url("/").toString().removeSuffix("/")),
        FakeSessionStore(role?.let { DeviceSession("p1", it, "Name", "secret") }),
    )

    private fun answer(status: Int, body: String = "{}") {
        server.enqueue(MockResponse().setResponseCode(status).setBody(body))
    }

    private fun answerPairings(vararg names: String) {
        val items = names.joinToString(",") { name ->
            """{"id":"id-$name","profile":{"id":"p-$name","display_name":"$name"},"paired_at":"2027-01-20T03:16:00Z"}"""
        }
        answer(200, """{"pairings":[$items]}""")
    }

    private fun answerCode() = answer(201, """{"code":"042917","expires_at":"2027-01-20T03:25:00Z"}""")

    private fun familyViewModel() = FamilyViewModel(
        repository = repository(ProfileRole.ELDER),
        baseline = flowOf(null),
        heartbeat = flowOf(HeartbeatState()),
        now = { now },
    )

    private fun FamilyViewModel.requestCodeAndWait() = runBlocking {
        requestCode()
        withTimeout(TIMEOUT_MILLIS) { state.first { !it.isRequestingCode } }
    }

    private fun CaregiverViewModel.redeemAndWait() = runBlocking {
        redeem()
        withTimeout(TIMEOUT_MILLIS) { state.first { !it.isRedeeming } }
    }

    @Test
    fun `registration needs a name`() {
        val viewModel = RegistrationViewModel(ProfileRole.ELDER, repository(null))

        viewModel.onNameChange("   ")
        viewModel.register()

        assertFalse(viewModel.state.value.canSend)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a code on screen makes the list load at once instead of after the long pause`() = runBlocking {
        val viewModel = familyViewModel()
        answerPairings()
        val updates = launch(Dispatchers.Default) { viewModel.keepUpToDate() }
        withTimeout(TIMEOUT_MILLIS) { viewModel.state.first { it.caregivers != null } }

        answerCode()
        answerPairings("Priya")
        viewModel.requestCode()

        withTimeout(TIMEOUT_MILLIS) { viewModel.state.first { it.justConnected == "Priya" } }
        updates.cancel()
    }

    @Test
    fun `registration stores the session, and a failure can be corrected`() = runBlocking {
        val repository = repository(null)
        val viewModel = RegistrationViewModel(ProfileRole.ELDER, repository)
        answer(502)
        viewModel.onNameChange(" Amma ")
        viewModel.register()
        withTimeout(TIMEOUT_MILLIS) { viewModel.state.first { it.failure != null } }
        assertEquals(ApiFailure.Unreachable, viewModel.state.value.failure)

        answer(201, """{"profile_id":"p1","role":"elder","token":"secret"}""")
        viewModel.register()

        val session = withTimeout(TIMEOUT_MILLIS) { repository.session.first { it != null } }
        assertEquals("Amma", session?.displayName)
    }

    @Test
    fun `registering twice in a row sends one request`() = runBlocking {
        val viewModel = RegistrationViewModel(ProfileRole.ELDER, repository(null))
        server.enqueue(
            MockResponse().setResponseCode(201).setHeadersDelay(200, TimeUnit.MILLISECONDS)
                .setBody("""{"profile_id":"p1","role":"elder","token":"secret"}"""),
        )
        viewModel.onNameChange("Amma")

        viewModel.register()
        viewModel.register()

        withTimeout(TIMEOUT_MILLIS) { viewModel.state.first { !it.isSending } }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `no code before the list is known`() {
        val viewModel = familyViewModel()

        viewModel.requestCode()

        assertEquals(0, server.requestCount)
    }

    @Test
    fun `check-in status is learning without a baseline`() = runBlocking {
        val status = withTimeout(TIMEOUT_MILLIS) { familyViewModel().checkInStatus.first { it != null } }

        assertEquals(CheckInStatus.Learning(0), status)
    }

    @Test
    fun `code disappears when a new caregiver appears`() = runBlocking {
        val viewModel = familyViewModel()
        answerPairings("Priya")
        viewModel.refresh()
        assertNull(viewModel.state.value.justConnected)
        answerCode()
        viewModel.requestCodeAndWait()
        assertEquals("042917", viewModel.state.value.code?.code)

        answerPairings("Priya", "Arun")
        viewModel.refresh()

        assertNull(viewModel.state.value.code)
        assertEquals("Arun", viewModel.state.value.justConnected)
        assertFalse(viewModel.state.value.hasCodeExpired)
    }

    @Test
    fun `code stays while nobody used it and goes when it expires`() = runBlocking {
        val viewModel = familyViewModel()
        answerPairings()
        viewModel.refresh()
        answerCode()
        viewModel.requestCodeAndWait()

        now = Instant.parse("2027-01-20T03:24:59Z")
        answerPairings()
        viewModel.refresh()
        assertEquals("042917", viewModel.state.value.code?.code)

        now = Instant.parse("2027-01-20T03:25:00Z")
        answer(502)
        viewModel.refresh()
        assertNull(viewModel.state.value.code)
        assertTrue(viewModel.state.value.hasCodeExpired)
    }

    @Test
    fun `lost connection keeps the known caregivers on screen`() = runBlocking {
        val viewModel = familyViewModel()
        answerPairings("Priya")
        viewModel.refresh()

        answer(502)
        viewModel.refresh()

        assertEquals(listOf("Priya"), viewModel.state.value.caregivers?.map { it.displayName })
        assertEquals(ApiFailure.Unreachable, viewModel.state.value.listFailure)
    }

    @Test
    fun `three caregivers are the limit`() = runBlocking {
        val viewModel = familyViewModel()
        answerPairings("Priya", "Arun", "Meena")
        viewModel.refresh()

        assertTrue(viewModel.state.value.isFull)
        assertFalse(viewModel.state.value.canRequestCode)
    }

    @Test
    fun `refused token clears the code and the list`() = runBlocking {
        val viewModel = familyViewModel()
        answerPairings("Priya")
        viewModel.refresh()
        answerCode()
        viewModel.requestCodeAndWait()

        answer(401)
        viewModel.refresh()

        assertEquals(FamilyUiState(listFailure = ApiFailure.Unauthorized), viewModel.state.value)
    }

    @Test
    fun `caregiver code keeps six plain digits`() {
        val viewModel = CaregiverViewModel(repository(ProfileRole.CAREGIVER))

        viewModel.onCodeChange("042 917 5")
        assertEquals("042917", viewModel.state.value.code)
        viewModel.onCodeChange("௧٣12a")
        assertEquals("12", viewModel.state.value.code)
        assertFalse(viewModel.state.value.canRedeem)
    }

    @Test
    fun `redeeming shows the elder and loads the list`() = runBlocking {
        val viewModel = CaregiverViewModel(repository(ProfileRole.CAREGIVER))
        answer(200, """{"pairing_id":"id-Amma","elder":{"id":"e1","display_name":"Amma"}}""")
        answerPairings("Amma")
        viewModel.onCodeChange("042917")
        viewModel.redeemAndWait()

        val state = withTimeout(TIMEOUT_MILLIS) { viewModel.state.first { it.elders != null } }
        assertEquals("Amma", state.justConnected)
        assertEquals("", state.code)
        assertEquals(listOf("Amma"), state.elders?.map { it.displayName })
    }

    @Test
    fun `wrong code stays in the field and the message goes on the next change`() {
        val viewModel = CaregiverViewModel(repository(ProfileRole.CAREGIVER))
        answer(404)
        viewModel.onCodeChange("111111")
        viewModel.redeemAndWait()
        assertEquals(ApiFailure.NotFound, viewModel.state.value.redeemFailure)
        assertEquals("111111", viewModel.state.value.code)

        viewModel.onCodeChange("11111")

        assertNull(viewModel.state.value.redeemFailure)
    }

    @Test
    fun `waiting time is rounded up to whole minutes`() {
        assertEquals(1, minutesRoundedUp(0))
        assertEquals(1, minutesRoundedUp(60))
        assertEquals(2, minutesRoundedUp(61))
        assertEquals(15, minutesRoundedUp(900))
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
