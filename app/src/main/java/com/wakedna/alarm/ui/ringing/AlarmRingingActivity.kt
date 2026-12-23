package com.wakedna.alarm.ui.ringing

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakedna.alarm.WakeDnaApp
import com.wakedna.alarm.alarm.ActiveRingingState
import com.wakedna.alarm.alarm.AlarmReceiver
import com.wakedna.alarm.alarm.AlarmRingingService
import com.wakedna.alarm.alarm.RingingStateHolder
import com.wakedna.alarm.domain.AlarmAudioPolicy
import com.wakedna.alarm.domain.PostDismissActionExecutor
import com.wakedna.alarm.ui.theme.WakeDnaTheme
import com.wakedna.alarm.util.WakeDnaLogger

class AlarmRingingActivity : ComponentActivity() {

    private var savedSystemBrightness: Int? = null
    private var savedSystemBrightnessMode: Int? = null
    private var brightnessOverridden = false
    private var dismissHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockscreenFlags()
        enableEdgeToEdge()

        val activeAtCreate = RingingStateHolder.activeState.value
        WakeDnaLogger.i(
            "RingingActivity",
            "onCreate intentAlarmId=${intent?.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)} " +
                "activeAlarmId=${activeAtCreate?.alarm?.id} audioPlaying=${activeAtCreate?.audioPlaying}"
        )

        // 响铃期间禁止返回键偷关界面
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                WakeDnaLogger.i("RingingActivity", "back button blocked while ringing")
                Toast.makeText(
                    this@AlarmRingingActivity,
                    "请完成停铃操作或使用贪睡",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })

        val app = applicationContext as WakeDnaApp
        val vocabWords = app.vocabRepository.loadWords()

        setContent {
            WakeDnaTheme {
                val activeState by RingingStateHolder.activeState.collectAsStateWithLifecycle()

                LaunchedEffect(
                    activeState?.alarm?.id,
                    activeState?.alarm?.forceMaxBrightness,
                    activeState?.alarm?.forceSystemBrightness
                ) {
                    val alarm = activeState?.alarm ?: return@LaunchedEffect
                    applyBrightnessPolicy(
                        forceWindowMax = alarm.forceMaxBrightness,
                        forceSystemMax = alarm.forceSystemBrightness
                    )
                }

                LaunchedEffect(activeState) {
                    if (activeState == null && !dismissHandled) {
                        WakeDnaLogger.i(
                            "RingingActivity",
                            "activeState became null externally -> finishing AlarmRingingActivity"
                        )
                        finish()
                    }
                }

                val current = activeState
                if (current != null) {
                    AlarmRingingScreen(
                        ringingState = current,
                        vocabWords = remember { vocabWords },
                        onSnooze = { triggerSnooze() },
                        onDismissCompleted = { triggerDismissAndPostAction(current) }
                    )
                } else if (dismissHandled) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxSize()
                            .background(androidx.compose.ui.graphics.Color(0xFF0E1016)),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.Text(
                            text = "闹钟已停止，解锁后即将联动跳转…",
                            color = androidx.compose.ui.graphics.Color(0xFFE2E8F0)
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val active = RingingStateHolder.activeState.value
        if (active != null) {
            dismissHandled = false
            configureLockscreenFlags()
            applyBrightnessPolicy(
                forceWindowMax = active.alarm.forceMaxBrightness,
                forceSystemMax = active.alarm.forceSystemBrightness
            )
        }
        WakeDnaLogger.i(
            "RingingActivity",
            "onNewIntent intentAlarmId=${intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)} " +
                "activeAlarmId=${active?.alarm?.id} dismissHandled=$dismissHandled"
        )
    }

    override fun onResume() {
        super.onResume()
        val active = RingingStateHolder.activeState.value
        WakeDnaLogger.i(
            "RingingActivity",
            "onResume activeAlarmId=${active?.alarm?.id} audioPlaying=${active?.audioPlaying} dismissHandled=$dismissHandled"
        )
        if (active == null && !dismissHandled) {
            WakeDnaLogger.i("RingingActivity", "onResume detected no active ringing state -> finish")
            finish()
        }
    }

    override fun onPause() {
        super.onPause()
        WakeDnaLogger.i(
            "RingingActivity",
            "onPause isFinishing=$isFinishing activeAlarmId=${RingingStateHolder.activeState.value?.alarm?.id} dismissHandled=$dismissHandled"
        )
    }

    override fun onStop() {
        super.onStop()
        // 注意：用户切出到 QQ 等其他 App 时绝不在此 finish()，确保切回 WakeDNA 时能立刻恢复本界面
        WakeDnaLogger.i(
            "RingingActivity",
            "onStop isFinishing=$isFinishing activeAlarmId=${RingingStateHolder.activeState.value?.alarm?.id}"
        )
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val state = RingingStateHolder.activeState.value
        val blockVolumeDown = state != null &&
            state.alarm.antiVolumeDown &&
            !state.dormMuteActive &&
            !state.normalRingtoneMutedForLinkedApp &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE)
        if (blockVolumeDown) {
            WakeDnaLogger.i("RingingActivity", "blocked hardware volume keyCode=$keyCode")
            Toast.makeText(this, "防调小音量已开启，请先停铃", Toast.LENGTH_SHORT).show()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun configureLockscreenFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun applyBrightnessPolicy(forceWindowMax: Boolean, forceSystemMax: Boolean) {
        if (forceWindowMax) {
            val attrs = window.attributes
            attrs.screenBrightness = 1.0f
            window.attributes = attrs
        }
        if (forceWindowMax && forceSystemMax && !brightnessOverridden && Settings.System.canWrite(this)) {
            runCatching {
                savedSystemBrightnessMode = Settings.System.getInt(
                    contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE
                )
                savedSystemBrightness = Settings.System.getInt(
                    contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS
                )
                Settings.System.putInt(
                    contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                Settings.System.putInt(
                    contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    255
                )
                brightnessOverridden = true
            }
        }
    }

    private fun restoreSystemBrightness() {
        if (!brightnessOverridden) return
        brightnessOverridden = false
        if (!Settings.System.canWrite(this)) return
        runCatching {
            savedSystemBrightness?.let { orig ->
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, orig)
            }
            savedSystemBrightnessMode?.let { mode ->
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
            }
        }
        savedSystemBrightness = null
        savedSystemBrightnessMode = null
    }

    private fun triggerSnooze() {
        if (dismissHandled) return
        dismissHandled = true
        WakeDnaLogger.i("RingingActivity", "triggerSnooze")
        restoreSystemBrightness()
        RingingStateHolder.stopAudioImmediately(reason = "snooze_button_clicked")
        startService(
            Intent(this, AlarmRingingService::class.java).apply {
                action = AlarmRingingService.ACTION_SNOOZE_RINGING
            }
        )
        finish()
    }

    private fun triggerDismissAndPostAction(state: ActiveRingingState) {
        if (dismissHandled) return
        dismissHandled = true
        restoreSystemBrightness()

        val postConfig = state.alarm.postDismissConfig
        val stopAudioSync = AlarmAudioPolicy.shouldStopAudioSynchronouslyBeforeLaunch(postConfig)
        val stopReason = if (postConfig.isLaunchAppConfigured && postConfig.stopAlarmAudioBeforeLaunch) {
            "dismiss_cut_audio_for_linked_app"
        } else {
            "dismiss_completed"
        }

        WakeDnaLogger.i(
            "RingingActivity",
            "triggerDismissAndPostAction alarmId=${state.alarm.id} hasPostAction=${postConfig.hasEffectiveAction} " +
                "stopAudioSync=$stopAudioSync dormMute=${state.dormMuteActive}"
        )

        // 1. 先同步切停闹钟音频（尤其是跳转关联应用时避免与游戏开屏声混响），再通知服务完成停铃与下次重排，
        //    保证即使后续出现解锁取消或系统双开应用选择弹窗，闹钟也已经 100% 干净停止。
        if (stopAudioSync) {
            RingingStateHolder.stopAudioImmediately(reason = stopReason)
        }
        startService(
            Intent(this, AlarmRingingService::class.java).apply {
                action = AlarmRingingService.ACTION_DISMISS_RINGING
                putExtra(AlarmRingingService.EXTRA_STOP_REASON, stopReason)
            }
        )

        if (!postConfig.hasEffectiveAction) {
            finish()
            return
        }

        if (state.dormMuteActive) {
            PostDismissActionExecutor.executeFromForeground(this, postConfig, dormMuteActive = true)
            finish()
            return
        }

        // 2. Android 10+ 前台解锁合规：若处于锁屏状态，先请求系统解锁，再在前台 Activity 中执行联动跳转
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (keyguardManager.isKeyguardLocked) {
            WakeDnaLogger.i("RingingActivity", "keyguard locked -> requesting dismissKeyguard before post-dismiss launch")
            keyguardManager.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        WakeDnaLogger.i("RingingActivity", "keyguard dismissed -> executing post-dismiss action")
                        val outcome = PostDismissActionExecutor.executeFromForeground(
                            activity = this@AlarmRingingActivity,
                            config = postConfig,
                            dormMuteActive = false
                        )
                        WakeDnaLogger.i(
                            "RingingActivity",
                            "post-dismiss finished executed=${outcome.executed} path=${outcome.launchPath} msg=${outcome.message}"
                        )
                        finish()
                    }

                    override fun onDismissCancelled() {
                        WakeDnaLogger.i("RingingActivity", "keyguard dismiss cancelled (alarm already stopped)")
                        Toast.makeText(
                            applicationContext,
                            "闹钟已停止；已取消解锁，未执行联动跳转",
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    }

                    override fun onDismissError() {
                        WakeDnaLogger.w("RingingActivity", "keyguard dismiss error (alarm already stopped)")
                        finish()
                    }
                }
            )
        } else {
            val outcome = PostDismissActionExecutor.executeFromForeground(
                activity = this,
                config = postConfig,
                dormMuteActive = false
            )
            WakeDnaLogger.i(
                "RingingActivity",
                "post-dismiss finished (unlocked) executed=${outcome.executed} path=${outcome.launchPath} msg=${outcome.message}"
            )
            finish()
        }
    }

    override fun onDestroy() {
        WakeDnaLogger.i(
            "RingingActivity",
            "onDestroy dismissHandled=$dismissHandled activeAlarmId=${RingingStateHolder.activeState.value?.alarm?.id}"
        )
        restoreSystemBrightness()
        super.onDestroy()
    }

    companion object {
        fun createResumeIntent(
            context: Context,
            alarmId: Long,
            snoozeUsedCount: Int
        ): Intent {
            return Intent(context, AlarmRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
                putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmReceiver.EXTRA_SNOOZE_USED_COUNT, snoozeUsedCount)
            }
        }
    }
}
