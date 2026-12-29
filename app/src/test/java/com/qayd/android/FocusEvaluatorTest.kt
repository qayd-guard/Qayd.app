package com.qayd.android

import com.qayd.android.core.model.FocusEvaluator
import com.qayd.android.core.model.FocusSchedule
import com.qayd.android.core.model.QaydConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class FocusEvaluatorTest {
    @Test
    fun overnightScheduleMatchesCorrectly() {
        val sched = FocusSchedule(
            id = "s1",
            name = "النوم",
            enabled = true,
            daysMask = 0x7F,
            startMinutes = 22 * 60 + 30,
            endMinutes = 6 * 60,
            whitelistedPackages = listOf("com.whatsapp")
        )
        assertTrue(FocusEvaluator.isScheduleActive(sched, LocalDateTime.of(2026, 12, 28, 23, 0)))
        assertTrue(FocusEvaluator.isScheduleActive(sched, LocalDateTime.of(2026, 12, 29, 5, 30)))
        assertFalse(FocusEvaluator.isScheduleActive(sched, LocalDateTime.of(2026, 12, 29, 12, 0)))
    }

    @Test
    fun immediateCountdownExpiresCleanly() {
        val cfg = QaydConfig(focusModeForceEnabled = true, focusActiveUntilEpochSec = 1000L)
        assertTrue(FocusEvaluator.evaluate(cfg, 950L, LocalDateTime.now()).active)
        assertFalse(FocusEvaluator.evaluate(cfg, 1005L, LocalDateTime.now()).active)
    }
}
