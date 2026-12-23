package com.wakedna.alarm.data.repository

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LocalRecording(
    val file: File,
    val displayName: String,
    val createdAtMillis: Long,
    val sizeBytes: Long
)

class RecordingRepository(private val context: Context) {

    private val recordingsDir: File
        get() = File(context.filesDir, "recordings").apply { if (!exists()) mkdirs() }

    fun createNewRecordingFile(): File {
        val stamp = SimpleDateFormat("MMdd_HHmmss", Locale.getDefault()).format(Date())
        return File(recordingsDir, "wakedna_rec_$stamp.m4a")
    }

    fun listRecordings(): List<LocalRecording> {
        val files = recordingsDir.listFiles { file ->
            file.isFile && (file.name.endsWith(".m4a") || file.name.endsWith(".3gp")) && file.length() > 0L
        } ?: emptyArray()
        return files
            .sortedByDescending { it.lastModified() }
            .map { file ->
                LocalRecording(
                    file = file,
                    displayName = formatDisplayName(file.name),
                    createdAtMillis = file.lastModified(),
                    sizeBytes = file.length()
                )
            }
    }

    fun deleteRecording(path: String): Boolean {
        val target = File(path)
        if (!target.exists()) return false
        return runCatching { target.delete() }.getOrDefault(false)
    }

    fun exists(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val f = File(path)
        return f.exists() && f.length() > 0L
    }

    private fun formatDisplayName(fileName: String): String {
        val raw = fileName.removePrefix("wakedna_rec_").substringBeforeLast('.')
        return "我的录音 $raw"
    }
}
