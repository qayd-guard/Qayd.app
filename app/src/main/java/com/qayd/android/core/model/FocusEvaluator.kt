package com.qayd.android.core.model

import java.time.DayOfWeek
import java.time.LocalDateTime

data class FocusStatus(
    val active: Boolean,
    val reason: String,
    val remainingSeconds: Long,
    val allowedPackages: Set<String>
)

object FocusEvaluator {
    private fun dayBit(day: DayOfWeek): Int = when (day) {
        DayOfWeek.SUNDAY -> 1 shl 0
        DayOfWeek.MONDAY -> 1 shl 1
        DayOfWeek.TUESDAY -> 1 shl 2
        DayOfWeek.WEDNESDAY -> 1 shl 3
        DayOfWeek.THURSDAY -> 1 shl 4
        DayOfWeek.FRIDAY -> 1 shl 5
        DayOfWeek.SATURDAY -> 1 shl 6
    }

    fun isScheduleActive(schedule: FocusSchedule, now: LocalDateTime): Boolean {
        if (!schedule.enabled) return false
        val minuteOfDay = now.hour * 60 + now.minute
        val start = schedule.startMinutes.coerceIn(0, 1439)
        val end = schedule.endMinutes.coerceIn(0, 1439)
        val todayMask = dayBit(now.dayOfWeek)
        val yesterdayMask = dayBit(now.dayOfWeek.minus(1))

        return if (start <= end) {
            (schedule.daysMask and todayMask) != 0 && minuteOfDay in start until end
        } else {
            // Overnight window (e.g. 22:30 -> 06:00)
            ((schedule.daysMask and todayMask) != 0 && minuteOfDay >= start) ||
                ((schedule.daysMask and yesterdayMask) != 0 && minuteOfDay < end)
        }
    }

    fun evaluate(cfg: QaydConfig, nowEpochSec: Long, nowLocal: LocalDateTime): FocusStatus {
        if (!cfg.protectionEnabled) {
            return FocusStatus(false, "", 0L, emptySet())
        }

        // 1. Immediate Deep Focus countdown
        if (cfg.focusModeForceEnabled) {
            val rem = if (cfg.focusActiveUntilEpochSec > 0L) {
                (cfg.focusActiveUntilEpochSec - nowEpochSec).coerceAtLeast(0L)
            } else {
                0L
            }
            if (cfg.focusActiveUntilEpochSec == 0L || rem > 0L) {
                return FocusStatus(
                    active = true,
                    reason = "التركيز العميق الفوري",
                    remainingSeconds = rem,
                    allowedPackages = DomainRules.PROTECTED_SYSTEM_PACKAGES
                )
            }
        }

        // 2. Active scheduled Focus windows
        val activeSchedules = cfg.focusSchedules.filter { isScheduleActive(it, nowLocal) }
        if (activeSchedules.isNotEmpty()) {
            val allowed = buildSet {
                addAll(DomainRules.PROTECTED_SYSTEM_PACKAGES)
                activeSchedules.forEach { addAll(it.whitelistedPackages) }
            }
            return FocusStatus(
                active = true,
                reason = activeSchedules.joinToString(" • ") { it.name.ifBlank { "جدول تركيز" } },
                remainingSeconds = 0L,
                allowedPackages = allowed
            )
        }

        return FocusStatus(false, "", 0L, emptySet())
    }
}
