package com.kinsync.android.heartbeat

import kotlinx.coroutines.flow.MutableStateFlow

/** Keeps the state in memory. */
class FakeHeartbeatStore(initial: HeartbeatState = HeartbeatState()) : HeartbeatStore {
    override val state = MutableStateFlow(initial)

    override fun save(state: HeartbeatState) {
        this.state.value = state
    }
}
