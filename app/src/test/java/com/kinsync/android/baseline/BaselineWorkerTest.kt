package com.kinsync.android.baseline

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

class BaselineWorkerTest {

    private fun delayAt(text: String): Duration =
        BaselineWorker.delayUntilNextRun(LocalDateTime.parse(text).atZone(ZoneId.of("Asia/Kolkata")))

    @Test
    fun nextRun_isAtHalfPastThree() {
        assertEquals(Duration.ofMinutes(30), delayAt("2026-12-10T03:00"))
        assertEquals(Duration.ofHours(15).plusMinutes(30), delayAt("2026-12-10T12:00"))
    }

    @Test
    fun exactlyAtRunTime_waitsForTheNextNight() {
        assertEquals(Duration.ofHours(24), delayAt("2026-12-10T03:30"))
    }
}
