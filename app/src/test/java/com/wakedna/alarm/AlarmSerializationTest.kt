package com.wakedna.alarm

import com.wakedna.alarm.alarm.ActiveRingingState
import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.data.model.AppSettings
import com.wakedna.alarm.data.model.PersistedAlarmState
import com.wakedna.alarm.data.model.PostDismissActionType
import com.wakedna.alarm.data.model.PostDismissConfig
import com.wakedna.alarm.data.model.SoundConfig
import com.wakedna.alarm.data.model.SoundSourceType
import com.wakedna.alarm.data.model.TaskConfig
import com.wakedna.alarm.domain.PostDismissActionExecutor
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun fullAlarmStateRoundTripsThroughJson() {
        val state = PersistedAlarmState(
            alarms = listOf(
                AlarmConfig(
                    id = 5L,
                    hour = 6,
                    minute = 45,
                    enabled = true,
                    repeatDays = setOf(1, 3, 5),
                    label = "早八冲刺",
                    bigNote = "再睡就挂科！",
                    maxSnoozeCount = 2,
                    antiVolumeDown = true,
                    forceMaxBrightness = true,
                    forceSystemBrightness = true,
                    soundConfig = SoundConfig(
                        sourceType = SoundSourceType.RECORDING,
                        recordingPath = "/data/user/0/com.wakedna.alarm/files/recordings/rec.m4a",
                        volumePercent = 100,
                        gradualVolume = true
                    ),
                    backgroundImageUri = "content://media/picker/123",
                    taskConfig = TaskConfig(
                        vocabQuizEnabled = true,
                        vocabRequiredCount = 4,
                        vocabRedrawOnWrong = true,
                        game2048Enabled = true,
                        game2048TargetTile = 256
                    ),
                    postDismissConfig = PostDismissConfig(
                        enabled = true,
                        actionType = PostDismissActionType.LAUNCH_APP,
                        presetGameId = "arknights",
                        targetAppPackage = "com.hypergryph.arknights",
                        targetAppName = "明日方舟",
                        adjustMediaVolume = true,
                        mediaVolumePercent = 80
                    )
                )
            ),
            settings = AppSettings(dormMuteMode = true, bedtimeDefaultMinutes = 30),
            nextId = 6L
        )

        val encoded = json.encodeToString(state)
        val decoded = json.decodeFromString<PersistedAlarmState>(encoded)
        assertEquals(state, decoded)
    }

    @Test
    fun snoozeVisibilityRespectsMaxCountBoundary() {
        val disabledAlarm = AlarmConfig(id = 1L, maxSnoozeCount = 0)
        assertFalse(ActiveRingingState(disabledAlarm, snoozeUsedCount = 0, dormMuteActive = false).canSnooze)

        val limitedAlarm = AlarmConfig(id = 2L, maxSnoozeCount = 2)
        assertTrue(ActiveRingingState(limitedAlarm, snoozeUsedCount = 0, dormMuteActive = false).canSnooze)
        assertTrue(ActiveRingingState(limitedAlarm, snoozeUsedCount = 1, dormMuteActive = false).canSnooze)
        assertFalse(ActiveRingingState(limitedAlarm, snoozeUsedCount = 2, dormMuteActive = false).canSnooze)
    }

    @Test
    fun urlNormalizationPrependsHttpsWhenMissing() {
        assertEquals("https://example.com", PostDismissActionExecutor.normalizeUrl("example.com"))
        assertEquals("https://bilibili.com", PostDismissActionExecutor.normalizeUrl("https://bilibili.com"))
        assertEquals("http://192.168.1.1", PostDismissActionExecutor.normalizeUrl("http://192.168.1.1"))
        assertEquals("", PostDismissActionExecutor.normalizeUrl("   "))
    }
}
