package com.wakedna.alarm.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import com.wakedna.alarm.data.model.SoundConfig
import com.wakedna.alarm.data.model.SoundSourceType
import java.io.File

class AudioRecorderController(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var previewPlayer: MediaPlayer? = null
    private var currentOutputFile: File? = null

    val isRecording: Boolean
        get() = recorder != null

    fun startRecording(outputFile: File): Result<File> {
        stopPreview()
        stopRecording(discard = true)
        return runCatching {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(44100)
            mr.setAudioEncodingBitRate(128000)
            mr.setOutputFile(outputFile.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            currentOutputFile = outputFile
            outputFile
        }.onFailure {
            runCatching { outputFile.delete() }
            recorder = null
            currentOutputFile = null
        }
    }

    fun stopRecording(discard: Boolean = false): File? {
        val mr = recorder ?: return null
        val file = currentOutputFile
        recorder = null
        currentOutputFile = null
        val stoppedCleanly = runCatching {
            mr.stop()
            true
        }.getOrDefault(false)
        runCatching { mr.release() }
        if (discard || !stoppedCleanly) {
            runCatching { file?.delete() }
            return null
        }
        return file?.takeIf { it.exists() && it.length() > 0L }
    }

    fun playPreviewFile(path: String, onCompleted: () -> Unit = {}): Boolean {
        stopPreview()
        val file = File(path)
        if (!file.exists() || file.length() <= 0L) return false
        return runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopPreview()
                    onCompleted()
                }
                prepare()
                start()
            }
            previewPlayer = mp
            true
        }.getOrDefault(false)
    }

    fun playPreviewSoundConfig(config: SoundConfig, onCompleted: () -> Unit = {}): Boolean {
        stopPreview()
        return runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                when (config.sourceType) {
                    SoundSourceType.PRESET -> {
                        val afd = context.resources.openRawResourceFd(
                            AlarmRingingService.presetResId(config.presetId)
                        )
                        afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                    }

                    SoundSourceType.SYSTEM_DEFAULT -> {
                        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                        if (uri != null) {
                            setDataSource(context, uri)
                        } else {
                            val afd = context.resources.openRawResourceFd(
                                AlarmRingingService.presetResId(config.presetId)
                            )
                            afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                        }
                    }

                    SoundSourceType.LOCAL_FILE -> {
                        val uri = config.customUri?.let(Uri::parse) ?: return@runCatching false
                        setDataSource(context, uri)
                    }

                    SoundSourceType.RECORDING -> {
                        val path = config.recordingPath ?: return@runCatching false
                        setDataSource(path)
                    }
                }
                setOnCompletionListener {
                    stopPreview()
                    onCompleted()
                }
                prepare()
                start()
            }
            previewPlayer = mp
            true
        }.getOrDefault(false)
    }

    fun stopPreview() {
        previewPlayer?.let {
            runCatching {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        previewPlayer = null
    }

    fun release() {
        stopPreview()
        stopRecording(discard = true)
    }
}
