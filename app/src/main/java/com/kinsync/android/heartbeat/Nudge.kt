package com.kinsync.android.heartbeat

import com.kinsync.android.baseline.UsualDay
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.vacation.VacationPeriod
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Wakes the app at a given time, even while the phone sleeps. There is at most one alarm. */
interface NudgeAlarm {
    fun set(at: Instant)

    fun cancel()
}

interface NudgeNotifier {
    /** Shows the question that fits [phase], or removes it for [NudgePhase.NONE]. */
    fun show(phase: NudgePhase)
}

/**
 * Asks the elder "Everything OK?" before the family is told (FR-4.1 to FR-4.3). It never reports
 * anything itself: only an unlock or the elder's answer does (ADR-0007).
 */
class Nudge(
    private val repository: PairingRepository,
    private val store: HeartbeatStore,
    private val usualDay: suspend () -> UsualDay?,
    private val vacations: suspend () -> List<VacationPeriod>,
    private val mayCollect: () -> Boolean,
    private val rules: CheckInRules,
    private val alarm: NudgeAlarm,
    private val notifier: NudgeNotifier,
    /** Asked every time, because the phone's time zone can change while the app runs. */
    private val clock: () -> Clock = Clock::systemDefaultZone,
) {
    private val mutex = Mutex()
    private val _phase = MutableStateFlow(NudgePhase.NONE)

    /** The question that is open now, also shown inside the app. */
    val phase: StateFlow<NudgePhase> = _phase.asStateFlow()

    /** Follows every change of the check-ins and the registration until cancelled. */
    suspend fun keepUpToDate() {
        combine(store.state, repository.session, repository.isWithdrawing) { _, _, _ -> }.collect { update() }
    }

    /** Compares the clock with the expected check-in. Safe to call at any time. */
    suspend fun update() = mutex.withLock {
        val now = clock()
        val state = store.state.value
        val isActive = mayCollect() && isRegisteredAs(state.profileId)
        val plan = NudgePlan.of(
            state = if (isActive) state else HeartbeatState(),
            usualDay = usualDay(),
            vacations = vacations(),
            rules = rules,
            now = now.instant(),
            zoneId = now.zone,
        )
        if (plan.nextChange == null) alarm.cancel() else alarm.set(plan.nextChange)
        notifier.show(plan.phase)
        _phase.value = plan.phase
    }

    /** Takes everything back when monitoring stops. */
    fun cancel() {
        alarm.cancel()
        notifier.show(NudgePhase.NONE)
        _phase.value = NudgePhase.NONE
    }

    private fun isRegisteredAs(profileId: String?): Boolean =
        profileId != null && !repository.isWithdrawing.value && repository.session.value?.profileId == profileId
}
