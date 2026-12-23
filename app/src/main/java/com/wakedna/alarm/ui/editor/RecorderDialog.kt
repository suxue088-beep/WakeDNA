package com.wakedna.alarm.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.wakedna.alarm.alarm.AudioRecorderController
import com.wakedna.alarm.data.repository.LocalRecording
import com.wakedna.alarm.data.repository.RecordingRepository
import com.wakedna.alarm.ui.theme.WakeMint
import com.wakedna.alarm.ui.theme.WakeOrange
import com.wakedna.alarm.ui.theme.WakeRed
import kotlinx.coroutines.delay

@Composable
fun RecorderDialog(
    recordingRepository: RecordingRepository,
    selectedRecordingPath: String?,
    onSelectRecording: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val controller = remember { AudioRecorderController(context) }

    var recordings by remember { mutableStateOf(recordingRepository.listRecordings()) }
    var isRecording by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var playingPath by remember { mutableStateOf<String?>(null) }
    var latestRecorded by remember { mutableStateOf<LocalRecording?>(null) }

    DisposableEffect(Unit) {
        onDispose { controller.release() }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            elapsedSeconds = 0
            while (isRecording) {
                delay(1000L)
                elapsedSeconds += 1
            }
        }
    }

    fun startRecordNow() {
        playingPath = null
        val targetFile = recordingRepository.createNewRecordingFile()
        val result = controller.startRecording(targetFile)
        if (result.isSuccess) {
            isRecording = true
        } else {
            Toast.makeText(context, "启动录音失败，请检查麦克风占用或权限", Toast.LENGTH_SHORT).show()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startRecordNow()
        } else {
            Toast.makeText(context, "未授予麦克风权限，无法录音", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestOrStartRecording() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startRecordNow()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun stopRecordAndSave() {
        val savedFile = controller.stopRecording(discard = false)
        isRecording = false
        recordings = recordingRepository.listRecordings()
        if (savedFile != null) {
            latestRecorded = recordings.firstOrNull { it.file.absolutePath == savedFile.absolutePath }
        }
    }

    AlertDialog(
        onDismissRequest = {
            controller.release()
            onDismiss()
        },
        title = {
            Text(text = "App 内录制专属闹铃", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isRecording) {
                                "录音中 %02d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60)
                            } else {
                                "录一段狠话或提醒，明天直接用来炸醒自己"
                            },
                            color = if (isRecording) WakeRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            fontWeight = if (isRecording) FontWeight.Bold else FontWeight.Normal
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (isRecording) stopRecordAndSave() else requestOrStartRecording()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isRecording) WakeRed else WakeOrange
                                )
                            ) {
                                Icon(
                                    imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = null
                                )
                                Text(if (isRecording) " 停止保存" else " 开始录音")
                            }

                            if (!isRecording && latestRecorded != null) {
                                OutlinedButton(
                                    onClick = {
                                        val rec = latestRecorded!!
                                        if (playingPath == rec.file.absolutePath) {
                                            controller.stopPreview()
                                            playingPath = null
                                        }
                                        recordingRepository.deleteRecording(rec.file.absolutePath)
                                        latestRecorded = null
                                        recordings = recordingRepository.listRecordings()
                                        requestOrStartRecording()
                                    }
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Text(" 重录")
                                }
                            }
                        }
                    }
                }

                if (recordings.isEmpty()) {
                    Text(
                        text = "暂无本地录音，点击上方「开始录音」即可录制。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "已保存录音（试听 / 选用 / 删除）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(recordings, key = { it.file.absolutePath }) { rec ->
                            val isSelected = selectedRecordingPath == rec.file.absolutePath
                            val isPlaying = playingPath == rec.file.absolutePath
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = if (isSelected) BorderStroke(1.dp, WakeMint) else null
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = rec.displayName,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = "${(rec.sizeBytes / 1024).coerceAtLeast(1)} KB" +
                                                if (isSelected) " · 当前使用" else "",
                                            fontSize = 11.sp,
                                            color = if (isSelected) WakeMint else Color(0xFF94A3B8)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (isPlaying) {
                                                controller.stopPreview()
                                                playingPath = null
                                            } else {
                                                val ok = controller.playPreviewFile(rec.file.absolutePath) {
                                                    playingPath = null
                                                }
                                                if (ok) playingPath = rec.file.absolutePath
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                            contentDescription = if (isPlaying) "停止试听" else "试听"
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            controller.stopPreview()
                                            playingPath = null
                                            onSelectRecording(rec.file.absolutePath, rec.displayName)
                                            onDismiss()
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "选用此录音",
                                            tint = WakeMint
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (isPlaying) {
                                                controller.stopPreview()
                                                playingPath = null
                                            }
                                            recordingRepository.deleteRecording(rec.file.absolutePath)
                                            if (latestRecorded?.file?.absolutePath == rec.file.absolutePath) {
                                                latestRecorded = null
                                            }
                                            recordings = recordingRepository.listRecordings()
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "删除录音",
                                            tint = WakeRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    controller.release()
                    onDismiss()
                }
            ) {
                Text("完成")
            }
        }
    )
}
