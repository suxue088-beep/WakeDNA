package com.wakedna.alarm.domain

import com.wakedna.alarm.data.model.AlarmConfig
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime

object AlarmTimeCalculator {

    /**
     * 计算闹钟的下一次触发时间（毫秒时间戳）。
     * - repeatDays 为空：若今天目标时间严格晚于 now，则为今天，否则为明天。
     * - repeatDays 非空：在 ISO 星期集合（1=周一..7=周日）中寻找最早严格晚于 now 的触发点。
     */
    fun computeNextTriggerMillis(
        alarm: AlarmConfig,
        now: ZonedDateTime = ZonedDateTime.now()
    ): Long {
        val targetTime = LocalTime.of(alarm.hour.coerceIn(0, 23), alarm.minute.coerceIn(0, 59))
        val todayCandidate = now.with(targetTime).withSecond(0).withNano(0)

        if (alarm.repeatDays.isEmpty()) {
            val trigger = if (todayCandidate.isAfter(now)) {
                todayCandidate
            } else {
                todayCandidate.plusDays(1)
            }
            return trigger.toInstant().toEpochMilli()
        }

        val validDays = alarm.repeatDays.filter { it in 1..7 }.toSet()
        if (validDays.isEmpty()) {
            val trigger = if (todayCandidate.isAfter(now)) todayCandidate else todayCandidate.plusDays(1)
            return trigger.toInstant().toEpochMilli()
        }

        for (dayOffset in 0L..7L) {
            val candidate = todayCandidate.plusDays(dayOffset)
            val isoDay = candidate.dayOfWeek.value
            if (isoDay in validDays && candidate.isAfter(now)) {
                return candidate.toInstant().toEpochMilli()
            }
        }
        return todayCandidate.plusDays(7).toInstant().toEpochMilli()
    }

    fun computeSnoozeTriggerMillis(
        snoozeMinutes: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val safeMinutes = snoozeMinutes.coerceAtLeast(1)
        return nowMillis + safeMinutes * 60_000L
    }

    fun formatCountdownText(
        alarm: AlarmConfig,
        now: ZonedDateTime = ZonedDateTime.now()
    ): String {
        val nextMillis = computeNextTriggerMillis(alarm, now)
        val diffMillis = (nextMillis - now.toInstant().toEpochMilli()).coerceAtLeast(0L)
        val duration = Duration.ofMillis(diffMillis)
        val totalMinutes = (duration.toMinutes() + if (duration.seconds % 60 > 0) 1 else 0).coerceAtLeast(1)
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60
        return when {
            days > 0 && hours > 0 -> "${days}天${hours}小时后响铃"
            days > 0 -> "${days}天后响铃"
            hours > 0 && minutes > 0 -> "${hours}小时${minutes}分钟后响铃"
            hours > 0 -> "${hours}小时后响铃"
            else -> "${minutes}分钟后响铃"
        }
    }
}
