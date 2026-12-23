package com.wakedna.alarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

import com.wakedna.alarm.util.WakeDnaLogger

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        WakeDnaLogger.i("AlarmReceiver", "onReceive action=${intent.action}")
        when (intent.action) {
            ACTION_TRIGGER_ALARM -> {
                val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
                if (alarmId <= 0L) {
                    WakeDnaLogger.w("AlarmReceiver", "ignored ACTION_TRIGGER_ALARM with invalid alarmId=$alarmId")
                    return
                }
                val snoozeUsedCount = intent.getIntExtra(EXTRA_SNOOZE_USED_COUNT, 0)
                val serviceIntent = Intent(context, AlarmRingingService::class.java).apply {
                    action = AlarmRingingService.ACTION_START_RINGING
                    putExtra(EXTRA_ALARM_ID, alarmId)
                    putExtra(EXTRA_SNOOZE_USED_COUNT, snoozeUsedCount)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            }

            ACTION_SNOOZE_FROM_NOTIFICATION -> {
                val serviceIntent = Intent(context, AlarmRingingService::class.java).apply {
                    action = AlarmRingingService.ACTION_SNOOZE_RINGING
                }
                runCatching { context.startService(serviceIntent) }
                    .onFailure { WakeDnaLogger.w("AlarmReceiver", "startService(snooze) failed", it) }
            }

            ACTION_DISMISS_FROM_NOTIFICATION -> {
                val serviceIntent = Intent(context, AlarmRingingService::class.java).apply {
                    action = AlarmRingingService.ACTION_DISMISS_RINGING
                    putExtra(AlarmRingingService.EXTRA_STOP_REASON, "notification_dismiss")
                }
                runCatching { context.startService(serviceIntent) }
                    .onFailure { WakeDnaLogger.w("AlarmReceiver", "startService(dismiss) failed", it) }
            }
        }
    }

    companion object {
        const val ACTION_TRIGGER_ALARM = "com.wakedna.alarm.ACTION_TRIGGER_ALARM"
        const val ACTION_SNOOZE_FROM_NOTIFICATION = "com.wakedna.alarm.ACTION_SNOOZE_FROM_NOTIFICATION"
        const val ACTION_DISMISS_FROM_NOTIFICATION = "com.wakedna.alarm.ACTION_DISMISS_FROM_NOTIFICATION"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_SNOOZE_USED_COUNT = "extra_snooze_used_count"
        const val EXTRA_IS_SNOOZE = "extra_is_snooze"
    }
}
