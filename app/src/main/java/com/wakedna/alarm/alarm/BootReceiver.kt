package com.wakedna.alarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wakedna.alarm.WakeDnaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return
        val pendingResult = goAsync()
        val app = context.applicationContext as? WakeDnaApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (app != null) {
                    val snapshot = app.alarmRepository.getSnapshot()
                    app.alarmScheduler.rescheduleAll(snapshot.alarms)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
    }
}
