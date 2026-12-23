package com.wakedna.alarm.alarm

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.wakedna.alarm.R
import com.wakedna.alarm.WakeDnaApp
import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.data.model.PresetRingtone
import com.wakedna.alarm.data.model.SoundSourceType
import com.wakedna.alarm.domain.AlarmAudioPolicy
import com.wakedna.alarm.ui.ringing.AlarmRingingActivity
import com.wakedna.alarm.util.WakeDnaLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

class AlarmRingingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var rampJob: Job? = null
    private var volumeGuardJob: Job? = null
    private var volumeObserver: ContentObserver? = null
    private var volumeReceiver: BroadcastReceiver? = null

    private var savedAlarmVolume: Int? = null
    private var lockedTargetVolume: Int? = null
    private var currentAlarm: AlarmConfig? = null
    private var currentSnoozeUsed: Int = 0
    private var currentDormMute: Boolean = false
    private val playbackLock = Any()

    private val audioManager: AudioManager
        get() = getSystemService(Context.AUDIO_SERVICE) as AudioManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        WakeDnaLogger.i("AlarmService", "onStartCommand action=$action startId=$startId")
        when (action) {
            ACTION_START_RINGING -> {
                val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
                val snoozeUsed = intent.getIntExtra(AlarmReceiver.EXTRA_SNOOZE_USED_COUNT, 0)
                startRingingForAlarm(alarmId, snoozeUsed)
            }

            ACTION_SNOOZE_RINGING -> {
                handleSnooze()
            }

            ACTION_DISMISS_RINGING -> {
                val reason = intent.getStringExtra(EXTRA_STOP_REASON) ?: "user_dismiss"
                handleDismiss(reason)
            }

            else -> {
                WakeDnaLogger.w("AlarmService", "onStartCommand ignored unknown action=$action")
            }
        }
        return START_NOT_STICKY
    }

    private fun startRingingForAlarm(alarmId: Long, snoozeUsed: Int) {
        WakeDnaLogger.i(
            "AlarmService",
            "startRingingForAlarm requested alarmId=$alarmId snoozeUsed=$snoozeUsed"
        )
        // 先立即前台化避免 Android 8+ ANR
        val placeholderNotification = buildNotification(
            alarm = null,
            snoozeUsed = snoozeUsed,
            dormMute = false,
            linkedAppSilent = false
        )
        startForeground(NOTIFICATION_ID, placeholderNotification)

        serviceScope.launch {
            val app = applicationContext as WakeDnaApp
            val snapshot = app.alarmRepository.getSnapshot()
            val alarm = snapshot.alarms.firstOrNull { it.id == alarmId }
            if (alarm == null) {
                WakeDnaLogger.w("AlarmService", "alarmId=$alarmId not found in repository, stopping service")
                stopAllAndFinish(reason = "alarm_not_found")
                return@launch
            }

            stopPlaybackOnly(reason = "restart_for_new_alarm")

            currentAlarm = alarm
            currentSnoozeUsed = snoozeUsed
            currentDormMute = snapshot.settings.dormMuteMode

            val audioDecision = AlarmAudioPolicy.evaluateRingingAudio(
                alarm = alarm,
                dormMuteActive = currentDormMute
            )
            WakeDnaLogger.i(
                "AlarmService",
                "ringing started alarmId=${alarm.id} time=${alarm.formattedTime()} " +
                    "snooze=$snoozeUsed/${alarm.maxSnoozeCount} dormMute=$currentDormMute " +
                    "audioDecision=${audioDecision.reason} playAudio=${audioDecision.shouldPlayAlarmAudio}"
            )

            acquireWakeLock()

            // 注册同步停音句柄，确保停铃跳转关联应用时能瞬间切断铃声避免混响
            RingingStateHolder.registerImmediateAudioStopper { stopReason ->
                stopPlaybackOnly(reason = stopReason)
                restoreAlarmVolumeIfSaved(reason = stopReason)
            }

            val activeState = ActiveRingingState(
                alarm = alarm,
                snoozeUsedCount = snoozeUsed,
                dormMuteActive = currentDormMute,
                normalRingtoneMutedForLinkedApp = audioDecision.mutedForLinkedApp,
                audioPlaying = false
            )
            RingingStateHolder.update(activeState, reason = "alarm_ringing_started")

            // 更新为带完整全屏 Intent 与标签内容的正式响铃通知
            startForeground(
                NOTIFICATION_ID,
                buildNotification(
                    alarm = alarm,
                    snoozeUsed = snoozeUsed,
                    dormMute = currentDormMute,
                    linkedAppSilent = audioDecision.mutedForLinkedApp
                )
            )

            // 声音与震动控制（解耦普通闹铃与关联应用独立模式，宿舍静音优先级最高）
            if (audioDecision.shouldPlayAlarmAudio) {
                applyAlarmVolumeAndGuard(alarm)
                startAudioPlayback(alarm)
            } else {
                RingingStateHolder.markAudioState(playing = false, reason = audioDecision.reason)
            }

            if (alarm.vibrate) {
                startVibration(gentle = audioDecision.gentleVibration)
            }

            // 尝试拉起全屏响铃界面（锁屏或后台时由全屏通知 FullScreenIntent 协同兜底）
            val ringingIntent = AlarmRingingActivity.createResumeIntent(
                context = this@AlarmRingingService,
                alarmId = alarm.id,
                snoozeUsedCount = snoozeUsed
            )
            runCatching {
                startActivity(ringingIntent)
                WakeDnaLogger.i("AlarmService", "launched AlarmRingingActivity directly for alarmId=${alarm.id}")
            }.onFailure { err ->
                WakeDnaLogger.w(
                    "AlarmService",
                    "direct startActivity blocked/failed (relying on FullScreenIntent)",
                    err
                )
            }
        }
    }

    private fun applyAlarmVolumeAndGuard(alarm: AlarmConfig) {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
        val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        if (savedAlarmVolume == null) {
            savedAlarmVolume = currentVol
        }
        val targetRatio = alarm.soundConfig.volumePercent.coerceIn(10, 100) / 100f
        val targetVol = (maxVol * targetRatio).roundToInt().coerceIn(1, maxVol)
        lockedTargetVolume = targetVol
        WakeDnaLogger.i(
            "AlarmService",
            "applyAlarmVolume saved=$savedAlarmVolume target=$targetVol/$maxVol (${alarm.soundConfig.volumePercent}%) antiVolumeDown=${alarm.antiVolumeDown}"
        )
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
        }

        if (alarm.antiVolumeDown) {
            registerVolumeGuard(targetVol)
        }
    }

    private fun registerVolumeGuard(targetVol: Int) {
        unregisterVolumeGuard()

        val enforceVolume = {
            val nowVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            if (nowVol < targetVol) {
                WakeDnaLogger.i("AlarmService", "antiVolumeDown restored STREAM_ALARM $nowVol -> $targetVol")
                runCatching {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
                }
            }
        }

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enforceVolume()
            }
        }
        volumeObserver = observer
        runCatching {
            contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                enforceVolume()
            }
        }
        volumeReceiver = receiver
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }

        volumeGuardJob = serviceScope.launch {
            while (isActive) {
                enforceVolume()
                delay(450L)
            }
        }
    }

    private fun unregisterVolumeGuard() {
        volumeGuardJob?.cancel()
        volumeGuardJob = null
        volumeObserver?.let {
            runCatching { contentResolver.unregisterContentObserver(it) }
        }
        volumeObserver = null
        volumeReceiver?.let {
            runCatching { unregisterReceiver(it) }
        }
        volumeReceiver = null
    }

    private fun startAudioPlayback(alarm: AlarmConfig) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val player = MediaPlayer().apply {
            setAudioAttributes(attributes)
            isLooping = true
        }

        val loaded = loadDataSourceWithFallback(player, alarm)
        if (!loaded) {
            WakeDnaLogger.e("AlarmService", "failed to load any audio source for alarmId=${alarm.id}")
            RingingStateHolder.markAudioState(playing = false, reason = "audio_load_failed")
            player.release()
            return
        }

        runCatching {
            player.prepare()
            val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setAcceptsDelayedFocusGain(false)
                .build()
            runCatching {
                audioManager.requestAudioFocus(focusReq)
                synchronized(playbackLock) { audioFocusRequest = focusReq }
            }
            if (alarm.soundConfig.gradualVolume) {
                player.setVolume(0.08f, 0.08f)
                player.start()
                startVolumeRamp(player)
            } else {
                player.setVolume(1.0f, 1.0f)
                player.start()
            }
            synchronized(playbackLock) {
                mediaPlayer = player
            }
            RingingStateHolder.markAudioState(
                playing = true,
                reason = "playback_started_${alarm.soundConfig.sourceType.name.lowercase()}"
            )
        }.onFailure { err ->
            WakeDnaLogger.e("AlarmService", "MediaPlayer prepare/start failed", err)
            RingingStateHolder.markAudioState(playing = false, reason = "playback_start_exception")
            runCatching { player.release() }
        }
    }

    private fun loadDataSourceWithFallback(player: MediaPlayer, alarm: AlarmConfig): Boolean {
        val cfg = alarm.soundConfig
        val primaryOk = runCatching {
            when (cfg.sourceType) {
                SoundSourceType.PRESET -> {
                    setRawDataSource(player, presetResId(cfg.presetId))
                }

                SoundSourceType.SYSTEM_DEFAULT -> {
                    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                        ?: return@runCatching false
                    player.setDataSource(this, uri)
                }

                SoundSourceType.LOCAL_FILE -> {
                    val uriStr = cfg.customUri ?: return@runCatching false
                    player.setDataSource(this, Uri.parse(uriStr))
                }

                SoundSourceType.RECORDING -> {
                    val path = cfg.recordingPath ?: return@runCatching false
                    val file = File(path)
                    if (!file.exists() || file.length() <= 0L) return@runCatching false
                    player.setDataSource(file.absolutePath)
                }
            }
            true
        }.getOrDefault(false)

        if (primaryOk) return true

        WakeDnaLogger.w("AlarmService", "primary sound source (${cfg.sourceType}) failed, falling back to alarm_pulse")
        return runCatching {
            player.reset()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.isLooping = true
            setRawDataSource(player, R.raw.alarm_pulse)
            true
        }.getOrDefault(false)
    }

    private fun setRawDataSource(player: MediaPlayer, resId: Int) {
        val afd = resources.openRawResourceFd(resId)
        afd.use {
            player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
        }
    }

    private fun startVolumeRamp(player: MediaPlayer) {
        rampJob?.cancel()
        rampJob = serviceScope.launch {
            val steps = 40
            val stepDelay = 500L
            for (i in 1..steps) {
                if (!isActive) break
                val level = 0.08f + (0.92f * i / steps)
                runCatching { player.setVolume(level, level) }
                delay(stepDelay)
            }
        }
    }

    private fun startVibration(gentle: Boolean) {
        val vibrator = getVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        val timings = if (gentle) {
            longArrayOf(0, 260, 1200, 260, 1400)
        } else {
            longArrayOf(0, 650, 350, 650, 700)
        }
        val amplitudes = if (gentle) {
            intArrayOf(0, 110, 0, 110, 0)
        } else {
            intArrayOf(0, 255, 0, 255, 0)
        }
        val effect = VibrationEffect.createWaveform(timings, amplitudes, 0)
        runCatching { vibrator.vibrate(effect) }
    }

    private fun stopVibration() {
        runCatching { getVibrator()?.cancel() }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun handleSnooze() {
        val alarm = currentAlarm
        val nextCount = currentSnoozeUsed + 1
        WakeDnaLogger.i("AlarmService", "handleSnooze alarmId=${alarm?.id} nextSnoozeUsed=$nextCount")
        serviceScope.launch {
            val app = applicationContext as WakeDnaApp
            if (alarm != null && alarm.maxSnoozeCount > 0 && currentSnoozeUsed < alarm.maxSnoozeCount) {
                app.alarmScheduler.scheduleSnooze(alarm, nextCount)
            }
            stopAllAndFinish(reason = "snooze_triggered")
        }
    }

    private fun handleDismiss(reason: String) {
        val alarm = currentAlarm
        WakeDnaLogger.i("AlarmService", "handleDismiss alarmId=${alarm?.id} reason=$reason")
        serviceScope.launch {
            val app = applicationContext as WakeDnaApp
            if (alarm != null) {
                if (alarm.repeatDays.isEmpty()) {
                    app.alarmRepository.setAlarmEnabled(alarm.id, false)
                    app.alarmScheduler.cancel(alarm.id)
                } else {
                    app.alarmScheduler.schedule(alarm)
                }
            }
            stopAllAndFinish(reason = reason)
        }
    }

    private fun stopPlaybackOnly(reason: String) {
        rampJob?.cancel()
        rampJob = null
        unregisterVolumeGuard()
        val (playerToStop, focusToAbandon) = synchronized(playbackLock) {
            val p = mediaPlayer
            val f = audioFocusRequest
            mediaPlayer = null
            audioFocusRequest = null
            p to f
        }
        if (playerToStop != null) {
            runCatching {
                if (playerToStop.isPlaying) playerToStop.stop()
                playerToStop.release()
            }.onFailure { err ->
                WakeDnaLogger.w("AlarmService", "error stopping MediaPlayer (reason=$reason)", err)
            }
            RingingStateHolder.markAudioState(playing = false, reason = reason)
        } else {
            WakeDnaLogger.i("AlarmService", "stopPlaybackOnly no active MediaPlayer (reason=$reason)")
        }
        focusToAbandon?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        stopVibration()
    }

    private fun restoreAlarmVolumeIfSaved(reason: String) {
        val orig = savedAlarmVolume ?: return
        savedAlarmVolume = null
        lockedTargetVolume = null
        WakeDnaLogger.i("AlarmService", "restoreAlarmVolume STREAM_ALARM -> $orig (reason=$reason)")
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, orig, 0)
        }
    }

    private fun stopAllAndFinish(reason: String) {
        WakeDnaLogger.i("AlarmService", "stopAllAndFinish alarmId=${currentAlarm?.id} reason=$reason")
        RingingStateHolder.registerImmediateAudioStopper(null)
        stopPlaybackOnly(reason = reason)
        restoreAlarmVolumeIfSaved(reason = reason)
        currentAlarm = null
        RingingStateHolder.update(null, reason = reason)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(
        alarm: AlarmConfig?,
        snoozeUsed: Int,
        dormMute: Boolean,
        linkedAppSilent: Boolean
    ): Notification {
        val alarmId = alarm?.id ?: -1L
        val fullScreenIntent = AlarmRingingActivity.createResumeIntent(
            context = this,
            alarmId = alarmId,
            snoozeUsedCount = snoozeUsed
        )
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            9001,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            alarm == null -> "炸醒 WakeDNA 响铃中"
            alarm.label.isNotBlank() -> "${alarm.formattedTime()} · ${alarm.label}"
            else -> "${alarm.formattedTime()} · 闹钟响铃中"
        }

        val contentText = buildString {
            if (dormMute) append("[宿舍静音] ")
            else if (linkedAppSilent) append("[关联应用独立音效] ")
            if (!alarm?.bigNote.isNullOrBlank()) {
                append(alarm!!.bigNote.take(40))
            } else if (alarm?.taskConfig?.hasAnyTask == true) {
                append("点击返回完成停铃任务")
            } else {
                append("点击返回响铃界面或关闭闹钟")
            }
        }

        val builder = NotificationCompat.Builder(this, WakeDnaApp.CHANNEL_ALARM_RINGING)
            .setSmallIcon(R.drawable.ic_alarm_notification)
            .setContentTitle(title)
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)

        if (alarm != null && alarm.maxSnoozeCount > 0 && snoozeUsed < alarm.maxSnoozeCount) {
            val snoozeIntent = Intent(this, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_SNOOZE_FROM_NOTIFICATION
            }
            val snoozePi = PendingIntent.getBroadcast(
                this,
                9002,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "贪睡 ${alarm.snoozeMinutes} 分钟", snoozePi)
        }

        if (alarm != null && !alarm.taskConfig.hasAnyTask && !alarm.postDismissConfig.hasEffectiveAction) {
            val dismissIntent = Intent(this, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_DISMISS_FROM_NOTIFICATION
            }
            val dismissPi = PendingIntent.getBroadcast(
                this,
                9003,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "停止闹钟", dismissPi)
        }

        return builder.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "WakeDNA:AlarmRingingWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(15 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) runCatching { it.release() }
        }
        wakeLock = null
    }

    override fun onDestroy() {
        WakeDnaLogger.i("AlarmService", "onDestroy currentAlarmId=${currentAlarm?.id}")
        RingingStateHolder.registerImmediateAudioStopper(null)
        stopPlaybackOnly(reason = "service_destroyed")
        restoreAlarmVolumeIfSaved(reason = "service_destroyed")
        if (RingingStateHolder.isRinging) {
            RingingStateHolder.update(null, reason = "service_destroyed_cleanup")
        }
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 20261
        const val ACTION_START_RINGING = "com.wakedna.alarm.ACTION_START_RINGING"
        const val ACTION_SNOOZE_RINGING = "com.wakedna.alarm.ACTION_SNOOZE_RINGING"
        const val ACTION_DISMISS_RINGING = "com.wakedna.alarm.ACTION_DISMISS_RINGING"
        const val EXTRA_STOP_REASON = "extra_stop_reason"

        fun presetResId(presetId: String?): Int = when (PresetRingtone.fromId(presetId)) {
            PresetRingtone.PULSE -> R.raw.alarm_pulse
            PresetRingtone.ENERGY -> R.raw.alarm_energy
            PresetRingtone.MORNING -> R.raw.alarm_morning
        }
    }
}
