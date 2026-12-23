package com.wakedna.alarm.alarm

import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.util.WakeDnaLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveRingingState(
    val alarm: AlarmConfig,
    val snoozeUsedCount: Int,
    val dormMuteActive: Boolean,
    val normalRingtoneMutedForLinkedApp: Boolean = false,
    val audioPlaying: Boolean = false,
    val startedAtMillis: Long = System.currentTimeMillis()
) {
    val canSnooze: Boolean
        get() = alarm.maxSnoozeCount > 0 && snoozeUsedCount < alarm.maxSnoozeCount

    val remainingSnoozeCount: Int
        get() = (alarm.maxSnoozeCount - snoozeUsedCount).coerceAtLeast(0)
}

object RingingStateHolder {
    private val _activeState = MutableStateFlow<ActiveRingingState?>(null)
    val activeState: StateFlow<ActiveRingingState?> = _activeState.asStateFlow()

    @Volatile
    private var immediateAudioStopper: ((reason: String) -> Unit)? = null

    @Volatile
    var lastAudioEventReason: String = "idle"
        private set

    val isRinging: Boolean
        get() = _activeState.value != null

    fun update(state: ActiveRingingState?, reason: String = "state_update") {
        val prev = _activeState.value
        _activeState.value = state
        WakeDnaLogger.i(
            "RingingState",
            "update reason=$reason prevAlarmId=${prev?.alarm?.id} -> newAlarmId=${state?.alarm?.id} " +
                "audioPlaying=${state?.audioPlaying} dormMute=${state?.dormMuteActive} " +
                "linkedAppSilent=${state?.normalRingtoneMutedForLinkedApp}"
        )
    }

    fun markAudioState(playing: Boolean, reason: String) {
        lastAudioEventReason = reason
        val current = _activeState.value
        if (current != null && current.audioPlaying != playing) {
            _activeState.value = current.copy(audioPlaying = playing)
        }
        WakeDnaLogger.i(
            "RingingState",
            "audioState playing=$playing reason=$reason alarmId=${current?.alarm?.id}"
        )
    }

    fun registerImmediateAudioStopper(stopper: ((reason: String) -> Unit)?) {
        immediateAudioStopper = stopper
    }

    /**
     * 同步立即切停闹钟铃声与震动，避免异步 startService(ACTION_DISMISS_RINGING) 尚未执行时
     * 与目标关联应用/游戏的启动音频发生混响。
     */
    fun stopAudioImmediately(reason: String): Boolean {
        lastAudioEventReason = reason
        val stopper = immediateAudioStopper
        return if (stopper != null) {
            WakeDnaLogger.i("RingingState", "stopAudioImmediately invoking stopper, reason=$reason")
            runCatching { stopper(reason) }
                .onFailure { WakeDnaLogger.w("RingingState", "stopAudioImmediately failed", it) }
                .isSuccess
        } else {
            WakeDnaLogger.i("RingingState", "stopAudioImmediately skipped (no active stopper), reason=$reason")
            false
        }
    }

    fun resetForTest() {
        _activeState.value = null
        immediateAudioStopper = null
        lastAudioEventReason = "idle"
    }
}
