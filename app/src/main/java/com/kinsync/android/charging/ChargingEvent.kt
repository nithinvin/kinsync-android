package com.kinsync.android.charging

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ChargingEventType {
    STARTED,
    STOPPED,
}

/**
 * The phone was connected to a charger or disconnected from it (FR-2.8). Only the time is stored,
 * not the battery level or the kind of charger. It never leaves the phone (NFR-1).
 *
 * This is not a sign of a person: power can fail and come back by itself. It therefore never causes
 * a heartbeat (kinsync-docs ADR-0007).
 */
@Entity(tableName = "charging_events")
data class ChargingEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventType: ChargingEventType,
    val timestampEpochMillis: Long,
)
