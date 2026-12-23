package com.wakedna.alarm.ui.home

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakedna.alarm.WakeDnaApp
import com.wakedna.alarm.alarm.AlarmReceiver
import com.wakedna.alarm.alarm.AlarmRingingService
import com.wakedna.alarm.alarm.RingingStateHolder
import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.data.model.PostDismissActionType
import com.wakedna.alarm.domain.AlarmTimeCalculator
import com.wakedna.alarm.ui.ringing.AlarmRingingActivity
import com.wakedna.alarm.ui.theme.WakeAmber
import com.wakedna.alarm.ui.theme.WakeMint
import com.wakedna.alarm.ui.theme.WakeOrange
import com.wakedna.alarm.ui.theme.WakeRed
import com.wakedna.alarm.ui.theme.WakeTeal
import com.wakedna.alarm.util.PermissionHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onCreateAlarm: () -> Unit,
    onEditAlarm: (Long) -> Unit,
    onOpenBedtimeSleep: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as WakeDnaApp
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val alarms by app.alarmRepository.alarms.collectAsStateWithLifecycle()
    val settings by app.alarmRepository.settings.collectAsStateWithLifecycle()
    val activeRinging by RingingStateHolder.activeState.collectAsStateWithLifecycle()

    var missingCorePermissions by remember {
        mutableIntStateOf(
            PermissionHelper.checkAll(context).count { it.requiredForCore && !it.isGranted }
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                missingCorePermissions = PermissionHelper.checkAll(context)
                    .count { it.requiredForCore && !it.isGranted }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "炸醒 WakeDNA",
                            fontWeight = FontWeight.Black,
                            fontSize = 22.sp
                        )
                        Text(
                            text = "模块化防偷懒闹钟",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenBedtimeSleep) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = "睡前催眠模式",
                            tint = WakeTeal
                        )
                    }
                    IconButton(onClick = onOpenPermissions) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "权限自检",
                            tint = if (missingCorePermissions > 0) WakeOrange else WakeMint
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreateAlarm,
                containerColor = WakeOrange,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("新建闹钟", fontWeight = FontWeight.Bold) }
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
            // 响铃中兜底返回条：极端机型延迟自动拉起时可一键回到响铃/解锁界面
            val ringing = activeRinging
            if (ringing != null) {
                item(key = "active_ringing_banner") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                context.startActivity(
                                    AlarmRingingActivity.createResumeIntent(
                                        context = context,
                                        alarmId = ringing.alarm.id,
                                        snoozeUsedCount = ringing.snoozeUsedCount
                                    )
                                )
                            },
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF4A1812),
                        border = BorderStroke(1.5.dp, WakeOrange)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = WakeOrange
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "闹钟正在响铃中 · 点此返回响铃界面",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color.White
                                )
                                Text(
                                    text = "${ringing.alarm.formattedTime()} ${ringing.alarm.label}".trim(),
                                    fontSize = 12.sp,
                                    color = WakeAmber
                                )
                            }
                        }
                    }
                }
            }

            // 宿舍静音 / 应急模式总开关
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = if (settings.dormMuteMode) Color(0xFF102A38) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (settings.dormMuteMode) WakeTeal else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = null,
                            tint = if (settings.dormMuteMode) WakeTeal else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "宿舍静音 / 应急模式",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = if (settings.dormMuteMode) WakeTeal else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (settings.dormMuteMode) {
                                    "已生效：所有闹钟临时静音外放，且跳过停铃自动跳转与媒体调音"
                                } else {
                                    "一键静音外放并跳过停铃联动，在宿舍/自习室防止社死"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.dormMuteMode,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    app.alarmRepository.updateSettings { it.copy(dormMuteMode = enabled) }
                                }
                            }
                        )
                    }
                }
            }

            // 快捷入口行：睡前催眠 2048 + 权限自检
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenBedtimeSleep() },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = null,
                                tint = WakeTeal
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("睡前催眠 2048", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                text = "暗色低亮护眼 · 定时自动退出",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenPermissions() },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = if (missingCorePermissions > 0) {
                            BorderStroke(1.dp, WakeOrange.copy(alpha = 0.6f))
                        } else null
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = if (missingCorePermissions > 0) WakeOrange else WakeMint
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("权限自检与保活", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                text = if (missingCorePermissions > 0) {
                                    "有 $missingCorePermissions 项核心权限待开启"
                                } else {
                                    "核心权限已全部就绪"
                                },
                                fontSize = 11.sp,
                                color = if (missingCorePermissions > 0) WakeOrange else WakeMint
                            )
                        }
                    }
                }
            }

            if (alarms.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = WakeOrange
                            )
                            Text("还没有闹钟", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text(
                                text = "点击右下角「新建闹钟」，自由按需组合你的防偷懒配置。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(alarms, key = { it.id }) { alarm ->
                    AlarmItemCard(
                        alarm = alarm,
                        onClick = { onEditAlarm(alarm.id) },
                        onToggle = { enabled ->
                            scope.launch {
                                val updated = app.alarmRepository.setAlarmEnabled(alarm.id, enabled)
                                if (updated != null) {
                                    if (enabled) {
                                        app.alarmScheduler.schedule(updated)
                                        val tip = AlarmTimeCalculator.formatCountdownText(updated)
                                        Toast.makeText(context, tip, Toast.LENGTH_SHORT).show()
                                    } else {
                                        app.alarmScheduler.cancel(updated.id)
                                    }
                                }
                            }
                        },
                        onPreviewRing = {
                            val svcIntent = Intent(context, AlarmRingingService::class.java).apply {
                                action = AlarmRingingService.ACTION_START_RINGING
                                putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarm.id)
                                putExtra(AlarmReceiver.EXTRA_SNOOZE_USED_COUNT, 0)
                            }
                            ContextCompat.startForegroundService(context, svcIntent)
                        },
                        onDelete = {
                            scope.launch {
                                app.alarmScheduler.cancel(alarm.id)
                                app.alarmRepository.deleteAlarm(alarm.id)
                            }
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(84.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlarmItemCard(
    alarm: AlarmConfig,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onPreviewRing: () -> Unit,
    onDelete: () -> Unit
) {
    val badges = buildList {
        if (alarm.maxSnoozeCount == 0) add("禁贪睡")
        if (alarm.antiVolumeDown) add("防降音")
        if (alarm.forceMaxBrightness) add("最亮屏")
        if (!alarm.backgroundImageUri.isNullOrBlank()) add("自定义背景")
        if (alarm.taskConfig.vocabQuizEnabled) add("单词×${alarm.taskConfig.vocabRequiredCount}")
        if (alarm.taskConfig.game2048Enabled) add("2048→${alarm.taskConfig.game2048TargetTile}")
        if (alarm.postDismissConfig.hasEffectiveAction) {
            when (alarm.postDismissConfig.actionType) {
                PostDismissActionType.OPEN_URL -> add("停铃开网页")
                PostDismissActionType.LAUNCH_APP -> {
                    val name = alarm.postDismissConfig.targetAppName.ifBlank { "App" }
                    val inst = alarm.postDismissConfig.targetInstanceLabel
                    val suffix = if (!inst.isNullOrBlank() && inst != "主空间") "($inst)" else ""
                    add("停铃启动:$name$suffix")
                    if (alarm.postDismissConfig.muteNormalRingtoneForLinkedApp) {
                        add("纯应用音唤醒")
                    }
                }
                PostDismissActionType.NONE -> add("停铃调媒体音")
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (alarm.enabled) WakeOrange.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = alarm.formattedTime(),
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Black,
                        color = if (alarm.enabled) Color.White else Color(0xFF7B8499)
                    )
                    Text(
                        text = buildString {
                            append(alarm.repeatSummary())
                            if (alarm.label.isNotBlank()) append(" · ${alarm.label}")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (alarm.enabled) WakeAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (alarm.enabled) {
                        Text(
                            text = AlarmTimeCalculator.formatCountdownText(alarm),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(checked = alarm.enabled, onCheckedChange = onToggle)
            }

            if (alarm.bigNote.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "备注：${alarm.bigNote}",
                    fontSize = 13.sp,
                    color = Color(0xFFDDE3F0),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (badges.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    badges.forEach { badge ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = badge,
                                fontSize = 11.sp,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPreviewRing) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "试响此闹钟",
                        tint = WakeMint
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "删除闹钟",
                        tint = WakeRed.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}
