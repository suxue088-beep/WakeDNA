package com.wakedna.alarm.domain

import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.data.model.PostDismissConfig

data class RingingAudioDecision(
    val shouldPlayAlarmAudio: Boolean,
    val gentleVibration: Boolean,
    val mutedForLinkedApp: Boolean,
    val reason: String
)

/**
 * 统一决策闹钟响铃与停铃联动时的音频行为，将“关联应用音频”与“普通闹钟声音”解耦，
 * 同时保证宿舍静音/应急模式始终拥有最高防社死优先级。
 */
object AlarmAudioPolicy {

    fun evaluateRingingAudio(
        alarm: AlarmConfig,
        dormMuteActive: Boolean
    ): RingingAudioDecision {
        if (dormMuteActive) {
            return RingingAudioDecision(
                shouldPlayAlarmAudio = false,
                gentleVibration = true,
                mutedForLinkedApp = false,
                reason = "dorm_mute_mode_active"
            )
        }
        val postCfg = alarm.postDismissConfig
        if (postCfg.isLaunchAppConfigured && postCfg.muteNormalRingtoneForLinkedApp) {
            return RingingAudioDecision(
                shouldPlayAlarmAudio = false,
                gentleVibration = false,
                mutedForLinkedApp = true,
                reason = "linked_app_independent_audio_mode"
            )
        }
        return RingingAudioDecision(
            shouldPlayAlarmAudio = true,
            gentleVibration = false,
            mutedForLinkedApp = false,
            reason = "normal_alarm_ringtone"
        )
    }

    fun shouldStopAudioSynchronouslyBeforeLaunch(config: PostDismissConfig): Boolean {
        return !config.isLaunchAppConfigured || config.stopAlarmAudioBeforeLaunch
    }
}
