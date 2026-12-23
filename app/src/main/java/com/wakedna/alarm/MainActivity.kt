package com.wakedna.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.wakedna.alarm.alarm.AlarmReceiver
import com.wakedna.alarm.alarm.RingingStateHolder
import com.wakedna.alarm.ui.navigation.WakeDnaNavHost
import com.wakedna.alarm.ui.ringing.AlarmRingingActivity
import com.wakedna.alarm.ui.theme.WakeDnaTheme
import com.wakedna.alarm.util.WakeDnaLogger

class MainActivity : ComponentActivity() {

    private var redirectedInCurrentCreate = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WakeDnaLogger.i(
            "MainActivity",
            "onCreate isRinging=${RingingStateHolder.isRinging} activeAlarmId=${RingingStateHolder.activeState.value?.alarm?.id}"
        )
        // 若进程已在响铃中，抢在渲染主界面前立即跳回响铃页，避免闪屏
        redirectedInCurrentCreate = redirectToRingingIfActive(source = "onCreate")

        enableEdgeToEdge()
        setContent {
            WakeDnaTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    WakeDnaNavHost()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        WakeDnaLogger.i(
            "MainActivity",
            "onNewIntent isRinging=${RingingStateHolder.isRinging}"
        )
        redirectedInCurrentCreate = redirectToRingingIfActive(source = "onNewIntent")
    }

    override fun onResume() {
        super.onResume()
        val redirected = if (redirectedInCurrentCreate) {
            redirectedInCurrentCreate = false
            false
        } else {
            redirectToRingingIfActive(source = "onResume")
        }
        WakeDnaLogger.i(
            "MainActivity",
            "onResume isRinging=${RingingStateHolder.isRinging} redirected=$redirected"
        )
    }

    override fun onPause() {
        super.onPause()
        redirectedInCurrentCreate = false
        WakeDnaLogger.i("MainActivity", "onPause")
    }

    private fun redirectToRingingIfActive(source: String): Boolean {
        val active = RingingStateHolder.activeState.value ?: return false
        WakeDnaLogger.i(
            "MainActivity",
            "redirectToRingingIfActive triggered from $source -> launching AlarmRingingActivity " +
                "(alarmId=${active.alarm.id}, snoozeUsed=${active.snoozeUsedCount}, audioPlaying=${active.audioPlaying})"
        )
        val intent = AlarmRingingActivity.createResumeIntent(
            context = this,
            alarmId = active.alarm.id,
            snoozeUsedCount = active.snoozeUsedCount
        )
        startActivity(intent)
        disableTransitionFlicker()
        return true
    }

    private fun disableTransitionFlicker() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
