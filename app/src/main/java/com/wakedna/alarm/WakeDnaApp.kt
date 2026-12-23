package com.wakedna.alarm

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.wakedna.alarm.alarm.AlarmScheduler
import com.wakedna.alarm.data.repository.AlarmRepository
import com.wakedna.alarm.data.repository.RecordingRepository
import com.wakedna.alarm.data.repository.VocabRepository

class WakeDnaApp : Application() {

    lateinit var alarmRepository: AlarmRepository
        private set
    lateinit var recordingRepository: RecordingRepository
        private set
    lateinit var vocabRepository: VocabRepository
        private set
    lateinit var alarmScheduler: AlarmScheduler
        private set

    override fun onCreate() {
        super.onCreate()
        alarmRepository = AlarmRepository(this)
        recordingRepository = RecordingRepository(this)
        vocabRepository = VocabRepository(this)
        alarmScheduler = AlarmScheduler(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM_RINGING,
            getString(R.string.channel_alarm_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_alarm_desc)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
            // 音频由 AlarmRingingService 的 MediaPlayer（STREAM_ALARM）精确控制，通知本身静默避免双音
            setSound(null, null)
            enableVibration(false)
        }

        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            getString(R.string.channel_status_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.channel_status_desc)
        }

        manager.createNotificationChannel(alarmChannel)
        manager.createNotificationChannel(statusChannel)
    }

    companion object {
        const val CHANNEL_ALARM_RINGING = "wakedna_alarm_ringing_v1"
        const val CHANNEL_STATUS = "wakedna_status_v1"
    }
}
