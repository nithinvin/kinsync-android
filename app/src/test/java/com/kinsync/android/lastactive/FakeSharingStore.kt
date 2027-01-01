package com.kinsync.android.lastactive

import kotlinx.coroutines.flow.MutableStateFlow

class FakeSharingStore(initial: SharingState = SharingState()) : SharingStore {
    override val state = MutableStateFlow(initial)

    override fun setSharing(isOn: Boolean) {
        state.value = SharingState(isOn = isOn, isDeletionPending = !isOn)
    }

    override fun confirmDeletion() {
        state.value = state.value.copy(isDeletionPending = false)
    }
}
