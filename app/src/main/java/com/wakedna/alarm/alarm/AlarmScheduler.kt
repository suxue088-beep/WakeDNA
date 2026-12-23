package com.wakedna.alarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.wakedna.alarm.MainActivity
import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.domain.AlarmTimeCalculator

data class ScheduleResult(
    val triggerAtMillis: Long,
    val usedExactAlarm: Boolean
)

class AlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun schedule(alarm: AlarmConfig): ScheduleResult {
        cancel(alarm.id)
        val triggerAtMillis = AlarmTimeCalculator.computeNextTriggerMillis(alarm)
        val pendingIntent = buildAlarmPendingIntent(
            alarmId = alarm.id,
            snoozeUsedCount = 0,
            isSnooze = false
        )
        return scheduleInternal(alarm.id, triggerAtMillis, pendingIntent)
    }

    fun scheduleSnooze(alarm: AlarmConfig, nextSnoozeUsedCount: Int): ScheduleResult {
        val triggerAtMillis = AlarmTimeCalculator.computeSnoozeTriggerMillis(alarm.snoozeMinutes)
        val pendingIntent = buildAlarmPendingIntent(
            alarmId = alarm.id,
            snoozeUsedCount = nextSnoozeUsedCount,
            isSnooze = true
        )
        return scheduleInternal(alarm.id, triggerAtMillis, pendingIntent)
    }

    fun cancel(alarmId: Long) {
        val normalPi = buildAlarmPendingIntent(alarmId, 0, isSnooze = false)
        val snoozePi = buildAlarmPendingIntent(alarmId, 0, isSnooze = true)
        alarmManager.cancel(normalPi)
        alarmManager.cancel(snoozePi)
        normalPi.cancel()
        snoozePi.cancel()
    }

    fun rescheduleAll(alarms: List<AlarmConfig>) {
        alarms.forEach { alarm ->
            if (alarm.enabled) {
                schedule(alarm)
            } else {
                cancel(alarm.id)
            }
        }
    }

    private fun scheduleInternal(
        alarmId: Long,
        triggerAtMillis: Long,
        operation: PendingIntent
    ): ScheduleResult {
        val exactAllowed = canScheduleExactAlarms()
        return if (exactAllowed) {
            val showIntent = PendingIntent.getActivity(
                context,
                showRequestCode(alarmId),
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val clockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
            runCatching {
                alarmManager.setAlarmClock(clockInfo, operation)
                ScheduleResult(triggerAtMillis, usedExactAlarm = true)
            }.getOrElse {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
                ScheduleResult(triggerAtMillis, usedExactAlarm = false)
            }
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
            ScheduleResult(triggerAtMillis, usedExactAlarm = false)
        }
    }

    private fun buildAlarmPendingIntent(
        alarmId: Long,
        snoozeUsedCount: Int,
        isSnooze: Boolean
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIGGER_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_SNOOZE_USED_COUNT, snoozeUsedCount)
            putExtra(AlarmReceiver.EXTRA_IS_SNOOZE, isSnooze)
        }
        return PendingIntent.getBroadcast(
            context,
            alarmRequestCode(alarmId, isSnooze),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun alarmRequestCode(alarmId: Long, isSnooze: Boolean): Int {
        val base = ((alarmId and 0x0FFFFFFFL).toInt()) * 4
        return if (isSnooze) base + 1 else base
    }

    private fun showRequestCode(alarmId: Long): Int =
        ((alarmId and 0x0FFFFFFFL).toInt()) * 4 + 2
}
