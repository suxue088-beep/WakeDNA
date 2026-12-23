package com.wakedna.alarm.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class SoundSourceType {
    PRESET,
    SYSTEM_DEFAULT,
    LOCAL_FILE,
    RECORDING
}

enum class PresetRingtone(val id: String, val displayName: String, val subtitle: String) {
    PULSE("pulse", "清脆脉冲", "高频电子滴答，干脆利落"),
    ENERGY("energy", "炸醒电音", "动感爬音旋律，强力提神"),
    MORNING("morning", "轻柔晨光", "柔和清亮风铃，温和唤醒");

    companion object {
        fun fromId(id: String?): PresetRingtone =
            entries.firstOrNull { it.id == id } ?: PULSE
    }
}

@Serializable
data class SoundConfig(
    val sourceType: SoundSourceType = SoundSourceType.PRESET,
    val presetId: String = PresetRingtone.PULSE.id,
    val customUri: String? = null,
    val customDisplayName: String? = null,
    val recordingPath: String? = null,
    val volumePercent: Int = 85,
    val gradualVolume: Boolean = false
)

@Serializable
data class TaskConfig(
    val vocabQuizEnabled: Boolean = false,
    val vocabRequiredCount: Int = 3,
    val vocabRedrawOnWrong: Boolean = true,
    val game2048Enabled: Boolean = false,
    val game2048TargetTile: Int = 128
) {
    val hasAnyTask: Boolean
        get() = vocabQuizEnabled || game2048Enabled
}

@Serializable
enum class PostDismissActionType {
    NONE,
    OPEN_URL,
    LAUNCH_APP
}

enum class GamePreset(
    val id: String,
    val displayName: String,
    val candidatePackages: List<String>
) {
    GENSHIN(
        id = "genshin",
        displayName = "原神",
        candidatePackages = listOf(
            "com.miHoYo.Yuanshen",
            "com.miHoYo.ys.bilibili",
            "com.miHoYo.GenshinImpact"
        )
    ),
    ARKNIGHTS(
        id = "arknights",
        displayName = "明日方舟",
        candidatePackages = listOf(
            "com.hypergryph.arknights",
            "com.hypergryph.arknights.bilibili",
            "com.YoStarEN.Arknights"
        )
    ),
    ENDFIELD(
        id = "endfield",
        displayName = "明日方舟：终末地",
        candidatePackages = listOf(
            "com.hypergryph.endfield",
            "com.gryphline.endfield.gp"
        )
    );

    companion object {
        fun fromId(id: String?): GamePreset? = entries.firstOrNull { it.id == id }
    }
}

@Serializable
data class PostDismissConfig(
    val enabled: Boolean = false,
    val actionType: PostDismissActionType = PostDismissActionType.NONE,
    val targetUrl: String = "",
    val targetAppPackage: String = "",
    val targetAppName: String = "",
    val presetGameId: String? = null,
    /** 多开/工作资料场景下记录的 UserHandle 序列号（UserManager.getSerialNumberForUser），null 表示默认主实例 */
    val targetUserSerial: Long? = null,
    /** 可选精确启动组件类名，配合 LauncherApps.startMainActivity 避免多开歧义 */
    val targetComponentClass: String? = null,
    /** 用于界面展示的实例标签（如“主空间 / 工作资料或分身”） */
    val targetInstanceLabel: String? = null,
    /** 跳转关联应用前立即同步切停闹钟铃声，避免与游戏/应用启动声音混响 */
    val stopAlarmAudioBeforeLaunch: Boolean = true,
    /** 关联应用独立音频模式：响铃时不播普通闹钟铃声（仅震动/亮屏），解锁后直接听关联应用声音 */
    val muteNormalRingtoneForLinkedApp: Boolean = false,
    val adjustMediaVolume: Boolean = false,
    val mediaVolumePercent: Int = 60
) {
    val isLaunchAppConfigured: Boolean
        get() = enabled &&
            actionType == PostDismissActionType.LAUNCH_APP &&
            (targetAppPackage.isNotBlank() || !presetGameId.isNullOrBlank())

    val hasEffectiveAction: Boolean
        get() = enabled && (
            (actionType == PostDismissActionType.OPEN_URL && targetUrl.isNotBlank()) ||
                isLaunchAppConfigured ||
                adjustMediaVolume
            )
}

@Serializable
data class AlarmConfig(
    val id: Long,
    val hour: Int = 7,
    val minute: Int = 30,
    val enabled: Boolean = true,
    /** ISO day of week: 1 = 周一 ... 7 = 周日，空集合表示仅响一次 */
    val repeatDays: Set<Int> = emptySet(),
    val label: String = "",
    val bigNote: String = "",
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    /** 0 表示禁用贪睡；大于 0 表示最多可贪睡次数 */
    val maxSnoozeCount: Int = 3,
    val antiVolumeDown: Boolean = false,
    val forceMaxBrightness: Boolean = false,
    val forceSystemBrightness: Boolean = false,
    val soundConfig: SoundConfig = SoundConfig(),
    val backgroundImageUri: String? = null,
    val taskConfig: TaskConfig = TaskConfig(),
    val postDismissConfig: PostDismissConfig = PostDismissConfig()
) {
    fun formattedTime(): String = "%02d:%02d".format(hour, minute)

    fun repeatSummary(): String {
        if (repeatDays.isEmpty()) return "仅响一次"
        if (repeatDays.size == 7) return "每天"
        if (repeatDays == setOf(1, 2, 3, 4, 5)) return "工作日"
        if (repeatDays == setOf(6, 7)) return "周末"
        val names = mapOf(
            1 to "周一", 2 to "周二", 3 to "周三", 4 to "周四",
            5 to "周五", 6 to "周六", 7 to "周日"
        )
        return repeatDays.sorted().mapNotNull { names[it] }.joinToString(" ")
    }
}

@Serializable
data class AppSettings(
    /** 宿舍静音/应急模式：临时静音外放并跳过停铃自动跳转与媒体音量拉高 */
    val dormMuteMode: Boolean = false,
    val bedtimeDefaultMinutes: Int = 20
)

@Serializable
data class PersistedAlarmState(
    val alarms: List<AlarmConfig> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val nextId: Long = 1L
)
