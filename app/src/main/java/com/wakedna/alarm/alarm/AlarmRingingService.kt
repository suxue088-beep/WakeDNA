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
import com.wakedna.alarm.ui.ringing.AlarmRingingActivity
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

    private val audioManager: AudioManager
        get() = getSystemService(Context.AUDIO_SERVICE) as AudioManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_RINGING -> {
                val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
                val snoozeUsed = intent.getIntExtra(AlarmReceiver.EXTRA_SNOOZE_USED_COUNT, 0)
                startRingingForAlarm(alarmId, snoozeUsed)
            }

            ACTION_SNOOZE_RINGING -> {
                handleSnooze()
            }

            ACTION_DISMISS_RINGING -> {
                handleDismiss()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRingingForAlarm(alarmId: Long, snoozeUsed: Int) {
        // 先立即前台化避免 Android 8+ ANR
        val placeholderNotification = buildNotification(
            alarm = null,
            snoozeUsed = snoozeUsed,
            dormMute = false
        )
        startForeground(NOTIFICATION_ID, placeholderNotification)

        serviceScope.launch {
            val app = applicationContext as WakeDnaApp
            val snapshot = app.alarmRepository.getSnapshot()
            val alarm = snapshot.alarms.firstOrNull { it.id == alarmId }
            if (alarm == null) {
                stopAllAndFinish()
                return@launch
            }

            stopPlaybackOnly()

            currentAlarm = alarm
            currentSnoozeUsed = snoozeUsed
            currentDormMute = snapshot.settings.dormMuteMode

            acquireWakeLock()

            val activeState = ActiveRingingState(
                alarm = alarm,
                snoozeUsedCount = snoozeUsed,
                dormMuteActive = currentDormMute
            )
            RingingStateHolder.update(activeState)

            // 更新为带完整全屏 Intent 与标签内容的正式响铃通知
            startForeground(
                NOTIFICATION_ID,
                buildNotification(alarm, snoozeUsed, currentDormMute)
            )

            // 声音与震动控制（遵循宿舍静音/应急模式）
            if (!currentDormMute) {
                applyAlarmVolumeAndGuard(alarm)
                startAudioPlayback(alarm)
            }
            if (alarm.vibrate) {
                startVibration(gentle = currentDormMute)
            }

            // 尝试拉起全屏响铃界面（锁屏或后台时由全屏通知 FullScreenIntent 协同兜底）
            val ringingIntent = buildRingingActivityIntent(alarm.id, snoozeUsed)
            runCatching { startActivity(ringingIntent) }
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
            player.release()
            return
        }

        runCatching {
            player.prepare()
            if (alarm.soundConfig.gradualVolume) {
                player.setVolume(0.08f, 0.08f)
                player.start()
                startVolumeRamp(player)
            } else {
                player.setVolume(1.0f, 1.0f)
                player.start()
            }
            mediaPlayer = player
        }.onFailure {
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

        // 兜底：若用户文件失效或权限被收回，自动回退到内置清脆闹铃，绝不静默误事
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
            val stepDelay = 500L // 总计约 20 秒平滑渐强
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
        serviceScope.launch {
            val app = applicationContext as WakeDnaApp
            if (alarm != null && alarm.maxSnoozeCount > 0 && currentSnoozeUsed < alarm.maxSnoozeCount) {
                app.alarmScheduler.scheduleSnooze(alarm, nextCount)
            }
            stopAllAndFinish()
        }
    }

    private fun handleDismiss() {
        val alarm = currentAlarm
        serviceScope.launch {
            val app = applicationContext as WakeDnaApp
            if (alarm != null) {
                if (alarm.repeatDays.isEmpty()) {
                    // 单次闹钟停铃后自动关闭开关
                    app.alarmRepository.setAlarmEnabled(alarm.id, false)
                    app.alarmScheduler.cancel(alarm.id)
                } else {
                    // 重复闹钟安排下一次触发
                    app.alarmScheduler.schedule(alarm)
                }
            }
            stopAllAndFinish()
        }
    }

    private fun stopPlaybackOnly() {
        rampJob?.cancel()
        rampJob = null
        unregisterVolumeGuard()
        mediaPlayer?.let {
            runCatching {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        mediaPlayer = null
        stopVibration()
    }

    private fun stopAllAndFinish() {
        stopPlaybackOnly()
        savedAlarmVolume?.let { orig ->
            runCatching {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, orig, 0)
            }
        }
        savedAlarmVolume = null
        lockedTargetVolume = null
        currentAlarm = null
        RingingStateHolder.update(null)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(
        alarm: AlarmConfig?,
        snoozeUsed: Int,
        dormMute: Boolean
    ): Notification {
        val alarmId = alarm?.id ?: -1L
        val fullScreenIntent = buildRingingActivityIntent(alarmId, snoozeUsed)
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
            if (!alarm?.bigNote.isNullOrBlank()) {
                append(alarm!!.bigNote.take(40))
            } else if (alarm?.taskConfig?.hasAnyTask == true) {
                append("点击进入完成停铃任务")
            } else {
                append("点击查看或关闭闹钟")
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

        if (alarm != null && !alarm.taskConfig.hasAnyTask) {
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

    private fun buildRingingActivityIntent(alarmId: Long, snoozeUsed: Int): Intent {
        return Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_SNOOZE_USED_COUNT, snoozeUsed)
        }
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
        stopPlaybackOnly()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 20261
        const val ACTION_START_RINGING = "com.wakedna.alarm.ACTION_START_RINGING"
        const val ACTION_SNOOZE_RINGING = "com.wakedna.alarm.ACTION_SNOOZE_RINGING"
        const val ACTION_DISMISS_RINGING = "com.wakedna.alarm.ACTION_DISMISS_RINGING"

        fun presetResId(presetId: String?): Int = when (PresetRingtone.fromId(presetId)) {
            PresetRingtone.PULSE -> R.raw.alarm_pulse
            PresetRingtone.ENERGY -> R.raw.alarm_energy
            PresetRingtone.MORNING -> R.raw.alarm_morning
        }
    }
}
