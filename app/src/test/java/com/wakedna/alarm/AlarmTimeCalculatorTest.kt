package com.wakedna.alarm

import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.domain.AlarmTimeCalculator
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmTimeCalculatorTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun singleShotLaterTodayTriggersSameDay() {
        val now = ZonedDateTime.of(2026, 12, 23, 7, 0, 0, 0, zone)
        val alarm = AlarmConfig(id = 1L, hour = 7, minute = 30, repeatDays = emptySet())
        val expected = ZonedDateTime.of(2026, 12, 23, 7, 30, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals(expected, AlarmTimeCalculator.computeNextTriggerMillis(alarm, now))
    }

    @Test
    fun singleShotEarlierThanNowRollsToTomorrow() {
        val now = ZonedDateTime.of(2026, 12, 23, 8, 0, 0, 0, zone)
        val alarm = AlarmConfig(id = 1L, hour = 7, minute = 30, repeatDays = emptySet())
        val expected = ZonedDateTime.of(2026, 12, 24, 7, 30, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals(expected, AlarmTimeCalculator.computeNextTriggerMillis(alarm, now))
    }

    @Test
    fun weekdayRepeatSkipsToNextConfiguredWeekday() {
        // 2026-12-25 is Friday (ISO day 5)
        val now = ZonedDateTime.of(2026, 12, 25, 9, 0, 0, 0, zone)
        val alarm = AlarmConfig(
            id = 2L,
            hour = 7,
            minute = 30,
            repeatDays = setOf(1, 2, 3, 4, 5) // Mon..Fri
        )
        // Next Monday is 2026-12-28
        val expected = ZonedDateTime.of(2026, 12, 28, 7, 30, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals(expected, AlarmTimeCalculator.computeNextTriggerMillis(alarm, now))
    }

    @Test
    fun snoozeTriggerAddsExactMinutes() {
        val nowMillis = 1_700_000_000_000L
        assertEquals(
            nowMillis + 10 * 60_000L,
            AlarmTimeCalculator.computeSnoozeTriggerMillis(10, nowMillis)
        )
    }
}
