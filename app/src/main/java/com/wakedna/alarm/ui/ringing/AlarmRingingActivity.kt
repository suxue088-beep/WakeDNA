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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakedna.alarm.WakeDnaApp
import com.wakedna.alarm.alarm.ActiveRingingState
import com.wakedna.alarm.alarm.AlarmRingingService
import com.wakedna.alarm.alarm.RingingStateHolder
import com.wakedna.alarm.domain.PostDismissActionExecutor
import com.wakedna.alarm.ui.theme.WakeDnaTheme

class AlarmRingingActivity : ComponentActivity() {

    private var savedSystemBrightness: Int? = null
    private var savedSystemBrightnessMode: Int? = null
    private var brightnessOverridden = false
    private var dismissHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockscreenFlags()
        enableEdgeToEdge()

        // 响铃期间禁止返回键偷关界面
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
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

                LaunchedEffect(activeState?.alarm?.id, activeState?.alarm?.forceMaxBrightness, activeState?.alarm?.forceSystemBrightness) {
                    val alarm = activeState?.alarm ?: return@LaunchedEffect
                    applyBrightnessPolicy(
                        forceWindowMax = alarm.forceMaxBrightness,
                        forceSystemMax = alarm.forceSystemBrightness
                    )
                }

                LaunchedEffect(activeState) {
                    if (activeState == null && !dismissHandled) {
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
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val state = RingingStateHolder.activeState.value
        val blockVolumeDown = state != null &&
            state.alarm.antiVolumeDown &&
            !state.dormMuteActive &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE)
        if (blockVolumeDown) {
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
        dismissHandled = true
        restoreSystemBrightness()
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

        // 1. 立即停止响铃服务
        startService(
            Intent(this, AlarmRingingService::class.java).apply {
                action = AlarmRingingService.ACTION_DISMISS_RINGING
            }
        )

        val postConfig = state.alarm.postDismissConfig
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
            keyguardManager.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        PostDismissActionExecutor.executeFromForeground(
                            activity = this@AlarmRingingActivity,
                            config = postConfig,
                            dormMuteActive = false
                        )
                        finish()
                    }

                    override fun onDismissCancelled() {
                        Toast.makeText(
                            applicationContext,
                            "已取消解锁，未执行停铃后联动跳转",
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    }

                    override fun onDismissError() {
                        finish()
                    }
                }
            )
        } else {
            PostDismissActionExecutor.executeFromForeground(
                activity = this,
                config = postConfig,
                dormMuteActive = false
            )
            finish()
        }
    }

    override fun onDestroy() {
        restoreSystemBrightness()
        super.onDestroy()
    }
}
