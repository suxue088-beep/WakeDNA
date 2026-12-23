package com.wakedna.alarm.ui.settings

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wakedna.alarm.alarm.RingingStateHolder
import com.wakedna.alarm.ui.theme.WakeAmber
import com.wakedna.alarm.ui.theme.WakeMint
import com.wakedna.alarm.ui.theme.WakeOrange
import com.wakedna.alarm.ui.theme.WakeTeal
import com.wakedna.alarm.util.PermissionCheckItem
import com.wakedna.alarm.util.PermissionHelper
import com.wakedna.alarm.util.PermissionKind
import com.wakedna.alarm.util.WakeDnaLogger

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionCheckScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var itemsList by remember { mutableStateOf(PermissionHelper.checkAll(context)) }

    fun refreshPermissions() {
        itemsList = PermissionHelper.checkAll(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissions()
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissions()
    }

    val coreItems = itemsList.filter { it.requiredForCore }
    val coreGrantedCount = coreItems.count { it.isGranted }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("权限自检与国产 ROM 保活") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (coreGrantedCount == coreItems.size) WakeMint.copy(alpha = 0.5f)
                        else WakeOrange.copy(alpha = 0.6f)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (coreGrantedCount == coreItems.size) {
                                "核心闹钟权限已全部就绪 ($coreGrantedCount/${coreItems.size})"
                            } else {
                                "核心闹钟权限就绪：$coreGrantedCount/${coreItems.size}"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = if (coreGrantedCount == coreItems.size) WakeMint else WakeOrange
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "下方列出精确闹钟、全屏通知、忽略电池优化、通知权限，以及可选的系统亮度与录音权限，点击即可一键前往授权。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(itemsList, key = { it.kind.name }) { item ->
                PermissionRowCard(
                    item = item,
                    onRequest = {
                        when (item.kind) {
                            PermissionKind.POST_NOTIFICATIONS -> {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !item.isGranted) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    PermissionHelper.openPermissionSettings(context, item.kind)
                                }
                            }

                            PermissionKind.RECORD_AUDIO -> {
                                if (!item.isGranted) {
                                    recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    PermissionHelper.openPermissionSettings(context, item.kind)
                                }
                            }

                            else -> {
                                PermissionHelper.openPermissionSettings(context, item.kind)
                            }
                        }
                    }
                )
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = WakeAmber
                    )
                    Text(
                        text = "国产系统自启动与后台保活指南",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            items(PermissionHelper.oemGuides, key = { it.brand }) { guide ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = guide.brand,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = WakeAmber
                        )
                        Text(
                            text = guide.steps,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "diagnostic_log_export") {
                DiagnosticLogExportCard(context = context)
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun DiagnosticLogExportCard(context: Context) {
    val appVersion = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "unknown"
        }.getOrDefault("unknown")
    }
    var showPreview by remember { mutableStateOf(false) }
    var logSnapshot by remember { mutableStateOf(buildDiagnosticReport(appVersion)) }
    var logCount by remember { mutableStateOf(WakeDnaLogger.entryCount()) }

    fun refreshSnapshot(): String {
        val report = buildDiagnosticReport(appVersion)
        logSnapshot = report
        logCount = WakeDnaLogger.entryCount()
        return report
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.BugReport,
                contentDescription = null,
                tint = WakeTeal
            )
            Text(
                text = "诊断与状态日志（免 ADB 导出）",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "版本：WakeDNA v$appVersion · 当前缓存 $logCount 条状态日志",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "包含响铃起停、音频起停原因、Activity 生命周期、切回拉起判定与双开/联动启动路径，测试机未连电脑时可直接复制或分享发送。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            val report = refreshSnapshot()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("WakeDNA 状态日志", report))
                            Toast.makeText(
                                context,
                                "已复制最近 $logCount 条状态日志到剪贴板",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = WakeOrange)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null)
                        Text(" 复制日志", fontSize = 13.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            val report = refreshSnapshot()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "WakeDNA v$appVersion 状态诊断日志")
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(sendIntent, "导出/分享 WakeDNA 状态日志")
                                )
                            }.onFailure {
                                Toast.makeText(context, "未找到可用的分享应用，请改用「复制日志」", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Text(" 导出/分享", fontSize = 13.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            if (!showPreview) refreshSnapshot()
                            showPreview = !showPreview
                        }
                    ) {
                        Text(if (showPreview) "收起日志预览" else "展开预览最近日志", color = WakeTeal)
                    }
                    TextButton(
                        onClick = { refreshSnapshot() }
                    ) {
                        Text("刷新条数")
                    }
                }

                AnimatedVisibility(visible = showPreview) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF0A0C12)
                    ) {
                        SelectionContainer {
                            Text(
                                text = logSnapshot,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = Color(0xFFCBD5E1),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildDiagnosticReport(appVersion: String): String {
    val active = RingingStateHolder.activeState.value
    val header = listOf(
        "App版本: $appVersion",
        "设备型号: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT})",
        "当前响铃态: isRinging=${RingingStateHolder.isRinging}, alarmId=${active?.alarm?.id}, audioPlaying=${active?.audioPlaying}, lastAudioReason=${RingingStateHolder.lastAudioEventReason}"
    )
    return WakeDnaLogger.formatExportReport(header)
}

@Composable
private fun PermissionRowCard(
    item: PermissionCheckItem,
    onRequest: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (item.isGranted) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = when {
                    item.isGranted -> WakeMint
                    item.requiredForCore -> WakeOrange
                    else -> WakeAmber
                }
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.title,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = if (item.requiredForCore) "核心" else "可选",
                        fontSize = 11.sp,
                        color = if (item.requiredForCore) WakeOrange else Color(0xFF94A3B8)
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (item.isGranted) {
                OutlinedButton(onClick = onRequest) {
                    Text(item.statusNote, fontSize = 12.sp)
                }
            } else {
                Button(
                    onClick = onRequest,
                    colors = ButtonDefaults.buttonColors(containerColor = WakeOrange)
                ) {
                    Text("去开启", fontSize = 12.sp)
                }
            }
        }
    }
}
