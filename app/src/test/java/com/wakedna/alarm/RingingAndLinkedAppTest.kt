package com.wakedna.alarm

import com.wakedna.alarm.alarm.ActiveRingingState
import com.wakedna.alarm.alarm.RingingStateHolder
import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.data.model.PostDismissActionType
import com.wakedna.alarm.data.model.PostDismissConfig
import com.wakedna.alarm.domain.AlarmAudioPolicy
import com.wakedna.alarm.util.AppPickerHelper
import com.wakedna.alarm.util.LaunchInstanceCandidate
import com.wakedna.alarm.util.WakeDnaLogger
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RingingAndLinkedAppTest {

    @Before
    fun setUp() {
        RingingStateHolder.resetForTest()
        WakeDnaLogger.clearForTest()
    }

    @After
    fun tearDown() {
        RingingStateHolder.resetForTest()
    }

    @Test
    fun normalAlarmPlaysAudioWhenNotMuted() {
        val alarm = AlarmConfig(id = 1L)
        val decision = AlarmAudioPolicy.evaluateRingingAudio(alarm, dormMuteActive = false)
        assertTrue(decision.shouldPlayAlarmAudio)
        assertFalse(decision.gentleVibration)
        assertFalse(decision.mutedForLinkedApp)
    }

    @Test
    fun dormMuteAlwaysOverridesLinkedAppAudioPolicy() {
        val alarm = AlarmConfig(
            id = 2L,
            postDismissConfig = PostDismissConfig(
                enabled = true,
                actionType = PostDismissActionType.LAUNCH_APP,
                targetAppPackage = "com.hypergryph.arknights",
                muteNormalRingtoneForLinkedApp = true
            )
        )
        val decision = AlarmAudioPolicy.evaluateRingingAudio(alarm, dormMuteActive = true)
        assertFalse(decision.shouldPlayAlarmAudio)
        assertTrue(decision.gentleVibration)
        assertEquals("dorm_mute_mode_active", decision.reason)
    }

    @Test
    fun linkedAppIndependentAudioMutesNormalRingtoneWithoutDormMode() {
        val alarm = AlarmConfig(
            id = 3L,
            postDismissConfig = PostDismissConfig(
                enabled = true,
                actionType = PostDismissActionType.LAUNCH_APP,
                targetAppPackage = "com.hypergryph.arknights",
                muteNormalRingtoneForLinkedApp = true,
                stopAlarmAudioBeforeLaunch = true
            )
        )
        val decision = AlarmAudioPolicy.evaluateRingingAudio(alarm, dormMuteActive = false)
        assertFalse(decision.shouldPlayAlarmAudio)
        assertFalse(decision.gentleVibration)
        assertTrue(decision.mutedForLinkedApp)
        assertEquals("linked_app_independent_audio_mode", decision.reason)
    }

    @Test
    fun stopAudioBeforeLaunchToggleIsRespected() {
        val cutBeforeLaunch = PostDismissConfig(
            enabled = true,
            actionType = PostDismissActionType.LAUNCH_APP,
            targetAppPackage = "com.hypergryph.arknights",
            stopAlarmAudioBeforeLaunch = true
        )
        val keepUntilServiceDismiss = cutBeforeLaunch.copy(stopAlarmAudioBeforeLaunch = false)

        assertTrue(AlarmAudioPolicy.shouldStopAudioSynchronouslyBeforeLaunch(cutBeforeLaunch))
        assertFalse(AlarmAudioPolicy.shouldStopAudioSynchronouslyBeforeLaunch(keepUntilServiceDismiss))
    }

    @Test
    fun ringingStateTracksActiveRingingAndInvokesImmediateAudioStopper() {
        val alarm = AlarmConfig(id = 9L, hour = 7, minute = 0)
        var stopperCalledReason: String? = null

        RingingStateHolder.registerImmediateAudioStopper { reason ->
            stopperCalledReason = reason
            RingingStateHolder.markAudioState(playing = false, reason = reason)
        }
        RingingStateHolder.update(
            ActiveRingingState(alarm = alarm, snoozeUsedCount = 0, dormMuteActive = false, audioPlaying = true),
            reason = "test_start"
        )

        assertTrue(RingingStateHolder.isRinging)
        assertTrue(RingingStateHolder.activeState.value?.audioPlaying == true)

        val stopped = RingingStateHolder.stopAudioImmediately("dismiss_cut_audio_for_linked_app")
        assertTrue(stopped)
        assertEquals("dismiss_cut_audio_for_linked_app", stopperCalledReason)
        assertFalse(RingingStateHolder.activeState.value?.audioPlaying == true)
        assertEquals("dismiss_cut_audio_for_linked_app", RingingStateHolder.lastAudioEventReason)
        assertTrue(WakeDnaLogger.recentLogs().any { it.contains("dismiss_cut_audio_for_linked_app") })

        RingingStateHolder.update(null, reason = "test_stop")
        assertFalse(RingingStateHolder.isRinging)
    }

    @Test
    fun dualAppInstanceSelectionMatchesExplicitUserSerialAndFallsBackToPrimary() {
        val primaryMain = LaunchInstanceCandidate(
            packageName = "com.hypergryph.arknights",
            componentClass = "com.u8.sdk.SplashActivity",
            userSerial = 0L,
            isPrimaryProfile = true,
            displayLabel = "明日方舟 (主空间)"
        )
        val clonedInstance = LaunchInstanceCandidate(
            packageName = "com.hypergryph.arknights",
            componentClass = "com.u8.sdk.SplashActivity",
            userSerial = 999L,
            isPrimaryProfile = false,
            displayLabel = "明日方舟 (分身 #1)"
        )
        val bilibiliChannel = LaunchInstanceCandidate(
            packageName = "com.hypergryph.arknights.bilibili",
            componentClass = "com.u8.sdk.SplashActivity",
            userSerial = 0L,
            isPrimaryProfile = true,
            displayLabel = "明日方舟 B服 (主空间)"
        )

        // 明确指定分身 UserSerial=999
        val pickedClone = AppPickerHelper.selectBestInstance(
            candidates = listOf(primaryMain, clonedInstance, bilibiliChannel),
            preferredPackage = "com.hypergryph.arknights",
            preferredUserSerial = 999L,
            preferredComponentClass = null
        )
        assertEquals(999L, pickedClone?.userSerial)

        // 未指定 UserSerial 时优先选主空间
        val pickedPrimary = AppPickerHelper.selectBestInstance(
            candidates = listOf(clonedInstance, primaryMain),
            preferredPackage = "com.hypergryph.arknights",
            preferredUserSerial = null,
            preferredComponentClass = null
        )
        assertEquals(0L, pickedPrimary?.userSerial)

        // 指定 B 服包名时精准命中 B 服
        val pickedBili = AppPickerHelper.selectBestInstance(
            candidates = listOf(primaryMain, clonedInstance, bilibiliChannel),
            preferredPackage = "com.hypergryph.arknights.bilibili",
            preferredUserSerial = null,
            preferredComponentClass = null
        )
        assertEquals("com.hypergryph.arknights.bilibili", pickedBili?.packageName)
    }

    @Test
    fun legacyPostDismissJsonDeserializesWithSafeDefaults() {
        val legacyJson = """
            {
              "enabled": true,
              "actionType": "LAUNCH_APP",
              "targetUrl": "",
              "targetAppPackage": "com.hypergryph.arknights",
              "targetAppName": "明日方舟",
              "presetGameId": "arknights",
              "adjustMediaVolume": false,
              "mediaVolumePercent": 60
            }
        """.trimIndent()

        val json = Json { ignoreUnknownKeys = true }
        val parsed = json.decodeFromString<PostDismissConfig>(legacyJson)
        assertTrue(parsed.stopAlarmAudioBeforeLaunch)
        assertFalse(parsed.muteNormalRingtoneForLinkedApp)
        assertEquals(null, parsed.targetUserSerial)
        assertEquals(null, parsed.targetComponentClass)
    }

    @Test
    fun diagnosticLoggerExportsHeaderAndRecentEntries() {
        WakeDnaLogger.i("MainActivity", "onResume redirected=true")
        WakeDnaLogger.w("PostDismiss", "fallback startActivity")

        val report = WakeDnaLogger.formatExportReport(
            headerLines = listOf("App版本: 1.0.1")
        )
        assertEquals(2, WakeDnaLogger.entryCount())
        assertTrue(report.contains("WakeDNA 状态诊断日志"))
        assertTrue(report.contains("App版本: 1.0.1"))
        assertTrue(report.contains("记录条数: 2"))
        assertTrue(report.contains("MainActivity: onResume redirected=true"))
        assertTrue(report.contains("PostDismiss: fallback startActivity"))
    }
}
