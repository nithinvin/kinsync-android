package com.kinsync.android.pairing

/** Who uses this phone (FR-1.1). [apiName] is the value used by the backend. */
enum class ProfileRole(val apiName: String) {
    ELDER("elder"),
    CAREGIVER("caregiver"),
    ;

    companion object {
        fun fromApiName(apiName: String): ProfileRole? = entries.firstOrNull { it.apiName == apiName }
    }
}

/** This phone's registration at the backend. The [token] is a secret and must never be logged. */
data class DeviceSession(
    val profileId: String,
    val role: ProfileRole,
    val displayName: String,
    val token: String,
) {
    /** Leaves out the token and the name, so that neither can end up in a log by accident. */
    override fun toString(): String = "DeviceSession(profileId=$profileId, role=$role)"
}
