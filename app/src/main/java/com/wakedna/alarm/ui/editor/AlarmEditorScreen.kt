package com.wakedna.alarm.ui.editor

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wakedna.alarm.WakeDnaApp
import com.wakedna.alarm.alarm.AudioRecorderController
import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.data.model.GamePreset
import com.wakedna.alarm.data.model.PostDismissActionType
import com.wakedna.alarm.data.model.PresetRingtone
import com.wakedna.alarm.data.model.SoundSourceType
import com.wakedna.alarm.ui.theme.WakeAmber
import com.wakedna.alarm.ui.theme.WakeMint
import com.wakedna.alarm.ui.theme.WakeOrange
import com.wakedna.alarm.ui.theme.WakeRed
import com.wakedna.alarm.util.AppPickerHelper
import com.wakedna.alarm.util.InstalledAppInfo
import com.wakedna.alarm.util.PermissionHelper
import com.wakedna.alarm.util.PermissionKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmEditorScreen(
    alarmId: Long?,
    onSaved: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as WakeDnaApp
    val scope = rememberCoroutineScope()

    val previewController = remember { AudioRecorderController(context) }
    var isPreviewPlaying by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { previewController.release() }
    }

    var draft by remember {
        mutableStateOf(
            AlarmConfig(
                id = alarmId ?: 0L,
                hour = 7,
                minute = 30,
                enabled = true
            )
        )
    }
    var loaded by remember { mutableStateOf(alarmId == null || alarmId <= 0L) }

    var showTimePickerDialog by remember { mutableStateOf(false) }
    var showRecorderDialog by remember { mutableStateOf(false) }
    var showAppPickerDialog by remember { mutableStateOf(false) }
    var customBgToggle by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var canWriteSettings by remember { mutableStateOf(Settings.System.canWrite(context)) }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                canWriteSettings = Settings.System.canWrite(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(alarmId) {
        if (alarmId != null && alarmId > 0L) {
            val existing = app.alarmRepository.getAlarmById(alarmId)
            if (existing != null) {
                draft = existing
                customBgToggle = !existing.backgroundImageUri.isNullOrBlank()
            }
            loaded = true
        }
    }

    // SAF 选本地音频文件并持久化 URI 权限
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = queryUriDisplayName(context, uri) ?: "本地音频"
            draft = draft.copy(
                soundConfig = draft.soundConfig.copy(
                    sourceType = SoundSourceType.LOCAL_FILE,
                    customUri = uri.toString(),
                    customDisplayName = displayName
                )
            )
        }
    }

    // SAF 选背景图片/表情包并持久化 URI 权限
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            customBgToggle = true
            draft = draft.copy(backgroundImageUri = uri.toString())
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (alarmId == null || alarmId <= 0L) "新建闹钟" else "编辑闹钟")
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    Button(
                        enabled = !isSaving,
                        onClick = {
                            if (isSaving) return@Button
                            isSaving = true
                            previewController.stopPreview()
                            isPreviewPlaying = false
                            scope.launch {
                                val finalAlarm = draft.copy(
                                    enabled = true,
                                    backgroundImageUri = if (customBgToggle) draft.backgroundImageUri else null
                                )
                                val saved = app.alarmRepository.saveAlarm(finalAlarm)
                                val result = app.alarmScheduler.schedule(saved)
                                if (!result.usedExactAlarm) {
                                    Toast.makeText(
                                        context,
                                        "闹钟已保存（建议在权限自检页开启精确闹钟权限）",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                onSaved()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WakeOrange),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Text(if (isSaving) "保存中…" else "保存", fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        if (!loaded) return@Scaffold

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 时间 + 星期重复（开箱核心区）
            SectionCard(title = "时间与重复") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { showTimePickerDialog = true }
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = draft.formattedTime(),
                            fontSize = 54.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White
                        )
                        Text(
                            text = "点击修改响铃时间 · ${draft.repeatSummary()}",
                            fontSize = 13.sp,
                            color = WakeAmber
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 快捷周期
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draft.repeatDays.isEmpty(),
                        onClick = { draft = draft.copy(repeatDays = emptySet()) },
                        label = { Text("仅一次") }
                    )
                    FilterChip(
                        selected = draft.repeatDays == setOf(1, 2, 3, 4, 5),
                        onClick = { draft = draft.copy(repeatDays = setOf(1, 2, 3, 4, 5)) },
                        label = { Text("工作日") }
                    )
                    FilterChip(
                        selected = draft.repeatDays.size == 7,
                        onClick = { draft = draft.copy(repeatDays = setOf(1, 2, 3, 4, 5, 6, 7)) },
                        label = { Text("每天") }
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 周一 ~ 周日
                val dayLabels = listOf(1 to "一", 2 to "二", 3 to "三", 4 to "四", 5 to "五", 6 to "六", 7 to "日")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    dayLabels.forEach { (dayNum, label) ->
                        val selected = dayNum in draft.repeatDays
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next = if (selected) draft.repeatDays - dayNum else draft.repeatDays + dayNum
                                draft = draft.copy(repeatDays = next)
                            },
                            label = { Text(label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            // 2. 标签、超大字备注与贪睡设置
            SectionCard(title = "标签、超大字备注与贪睡") {
                OutlinedTextField(
                    value = draft.label,
                    onValueChange = { draft = draft.copy(label = it) },
                    label = { Text("闹钟标签（如：早八 / 抢课）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = draft.bigNote,
                    onValueChange = { draft = draft.copy(bigNote = it) },
                    label = { Text("超大字备注（响铃页全屏超大字醒目展示）") },
                    placeholder = { Text("例：今天有早八点名！敢再睡就挂科！") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "10 分钟贪睡最大次数（0 = 禁用贪睡，次数用完隐藏贪睡按钮）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 1, 2, 3, 5).forEach { count ->
                        FilterChip(
                            selected = draft.maxSnoozeCount == count,
                            onClick = { draft = draft.copy(maxSnoozeCount = count) },
                            label = {
                                Text(if (count == 0) "禁用 (0次)" else "最多 ${count} 次")
                            }
                        )
                    }
                }
            }

            // 3. 铃声与音量（含预设、SAF本地音频、App内录音）
            SectionCard(title = "声音与音量（STREAM_ALARM）") {
                val cfg = draft.soundConfig
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = cfg.sourceType == SoundSourceType.PRESET,
                        onClick = {
                            draft = draft.copy(soundConfig = cfg.copy(sourceType = SoundSourceType.PRESET))
                        },
                        label = { Text("预设铃声") }
                    )
                    FilterChip(
                        selected = cfg.sourceType == SoundSourceType.SYSTEM_DEFAULT,
                        onClick = {
                            draft = draft.copy(soundConfig = cfg.copy(sourceType = SoundSourceType.SYSTEM_DEFAULT))
                        },
                        label = { Text("系统默认") }
                    )
                    FilterChip(
                        selected = cfg.sourceType == SoundSourceType.LOCAL_FILE,
                        onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                        label = { Text("本地音频") }
                    )
                    FilterChip(
                        selected = cfg.sourceType == SoundSourceType.RECORDING,
                        onClick = { showRecorderDialog = true },
                        label = { Text("App 内录音") }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                when (cfg.sourceType) {
                    SoundSourceType.PRESET -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PresetRingtone.entries.forEach { preset ->
                                FilterChip(
                                    selected = cfg.presetId == preset.id,
                                    onClick = {
                                        draft = draft.copy(
                                            soundConfig = cfg.copy(presetId = preset.id)
                                        )
                                    },
                                    label = { Text(preset.displayName) }
                                )
                            }
                        }
                    }

                    SoundSourceType.LOCAL_FILE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "已选：${cfg.customDisplayName ?: "未选择音频"}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) }) {
                                Icon(Icons.Default.AudioFile, contentDescription = null)
                                Text(" 重选")
                            }
                        }
                    }

                    SoundSourceType.RECORDING -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (!cfg.recordingPath.isNullOrBlank()) {
                                    "已选录音：${cfg.customDisplayName ?: "我的录音"}"
                                } else {
                                    "尚未选择录音"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(onClick = { showRecorderDialog = true }) {
                                Icon(Icons.Default.Mic, contentDescription = null)
                                Text(" 录音/管理")
                            }
                        }
                    }

                    SoundSourceType.SYSTEM_DEFAULT -> {
                        Text(
                            text = "使用手机系统默认闹钟铃声",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = {
                        if (isPreviewPlaying) {
                            previewController.stopPreview()
                            isPreviewPlaying = false
                        } else {
                            val ok = previewController.playPreviewSoundConfig(draft.soundConfig) {
                                isPreviewPlaying = false
                            }
                            isPreviewPlaying = ok
                            if (!ok) {
                                Toast.makeText(context, "试听失败，请先选择有效音频", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null
                    )
                    Text(if (isPreviewPlaying) " 停止试听" else " 试听当前铃声")
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("响铃音量：${cfg.volumePercent}%", fontWeight = FontWeight.Medium)
                    TextButton(
                        onClick = {
                            draft = draft.copy(soundConfig = cfg.copy(volumePercent = 100))
                        }
                    ) {
                        Text("一键拉满 100%", color = WakeOrange)
                    }
                }
                Slider(
                    value = cfg.volumePercent.toFloat(),
                    onValueChange = {
                        draft = draft.copy(soundConfig = cfg.copy(volumePercent = it.toInt()))
                    },
                    valueRange = 10f..100f
                )

                SwitchRow(
                    title = "音量渐强（20 秒内由弱到强）",
                    subtitle = "避免突然惊吓，同时保证最终足够响亮",
                    checked = cfg.gradualVolume,
                    onCheckedChange = {
                        draft = draft.copy(soundConfig = cfg.copy(gradualVolume = it))
                    }
                )
                SwitchRow(
                    title = "开启震动",
                    subtitle = "响铃时伴随节奏震动",
                    checked = draft.vibrate,
                    onCheckedChange = { draft = draft.copy(vibrate = it) }
                )
            }

            // 4. 防偷懒增强（全部独立开关）
            SectionCard(title = "防偷懒增强（按需独立开关）") {
                SwitchRow(
                    title = "响铃防调小音量",
                    subtitle = "响铃期间拦截音量下键，检测到闹钟音量被手动调低立即自动拉回",
                    checked = draft.antiVolumeDown,
                    onCheckedChange = { draft = draft.copy(antiVolumeDown = it) }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SwitchRow(
                    title = "强制最亮屏幕（响铃页亮度 1.0）",
                    subtitle = "唤醒屏幕后瞬间高亮，快速驱散困意",
                    checked = draft.forceMaxBrightness,
                    onCheckedChange = {
                        draft = draft.copy(
                            forceMaxBrightness = it,
                            forceSystemBrightness = if (it) draft.forceSystemBrightness else false
                        )
                    }
                )
                AnimatedVisibility(visible = draft.forceMaxBrightness) {
                    Column(modifier = Modifier.padding(top = 6.dp)) {
                        SwitchRow(
                            title = "同步拉满全局系统亮度（可选）",
                            subtitle = if (canWriteSettings) {
                                "已获 WRITE_SETTINGS 授权，停铃后自动恢复原系统亮度"
                            } else {
                                "需要「修改系统设置」权限，点击下方按钮一键前往开启"
                            },
                            checked = draft.forceSystemBrightness,
                            onCheckedChange = { enabled ->
                                if (enabled && !Settings.System.canWrite(context)) {
                                    PermissionHelper.openPermissionSettings(context, PermissionKind.WRITE_SETTINGS)
                                }
                                draft = draft.copy(forceSystemBrightness = enabled)
                            }
                        )
                        if (!canWriteSettings) {
                            TextButton(
                                onClick = {
                                    PermissionHelper.openPermissionSettings(context, PermissionKind.WRITE_SETTINGS)
                                }
                            ) {
                                Text("前往开启 WRITE_SETTINGS 权限", color = WakeAmber)
                            }
                        }
                    }
                }
            }

            // 5. 自定义响铃背景图
            SectionCard(title = "自定义响铃背景图（可选）") {
                SwitchRow(
                    title = "使用自定义表情包/相册图片作为全屏背景",
                    subtitle = "响铃页自动叠加暗色渐变蒙版，保证超大字备注清晰可读",
                    checked = customBgToggle,
                    onCheckedChange = { enabled ->
                        customBgToggle = enabled
                        if (!enabled) {
                            draft = draft.copy(backgroundImageUri = null)
                        }
                    }
                )
                AnimatedVisibility(visible = customBgToggle) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!draft.backgroundImageUri.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            ) {
                                AsyncImage(
                                    model = Uri.parse(draft.backgroundImageUri),
                                    contentDescription = "背景预览",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x99000000)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = draft.bigNote.ifBlank { "暗色蒙版文字可读性预览" },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { imagePickerLauncher.launch(arrayOf("image/*")) }
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null)
                                Text(if (draft.backgroundImageUri == null) " 从相册选图" else " 更换图片")
                            }
                            if (draft.backgroundImageUri != null) {
                                TextButton(onClick = { draft = draft.copy(backgroundImageUri = null) }) {
                                    Text("清除图片", color = WakeRed)
                                }
                            }
                        }
                    }
                }
            }

            // 6. 可选停铃任务槽（支持单选、组合或全部关闭）
            SectionCard(title = "停铃任务槽（可单选 / 组合 / 关闭）") {
                val tc = draft.taskConfig
                SwitchRow(
                    title = "四级英语单词问答",
                    subtitle = "内置 CET-4 高频词库，答对规定题数后才能通过",
                    checked = tc.vocabQuizEnabled,
                    onCheckedChange = {
                        draft = draft.copy(taskConfig = tc.copy(vocabQuizEnabled = it))
                    }
                )
                AnimatedVisibility(visible = tc.vocabQuizEnabled) {
                    Column(
                        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("需答对题数：${tc.vocabRequiredCount} 题")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val next = (tc.vocabRequiredCount - 1).coerceAtLeast(1)
                                        draft = draft.copy(taskConfig = tc.copy(vocabRequiredCount = next))
                                    }
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "减少题数")
                                }
                                Text(
                                    text = "${tc.vocabRequiredCount}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                IconButton(
                                    onClick = {
                                        val next = (tc.vocabRequiredCount + 1).coerceAtMost(10)
                                        draft = draft.copy(taskConfig = tc.copy(vocabRequiredCount = next))
                                    }
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "增加题数")
                                }
                            }
                        }
                        SwitchRow(
                            title = "答错自动重抽新题",
                            subtitle = "开启：答错立刻换新词且继续响铃；关闭：答错留在原题继续响铃",
                            checked = tc.vocabRedrawOnWrong,
                            onCheckedChange = {
                                draft = draft.copy(taskConfig = tc.copy(vocabRedrawOnWrong = it))
                            }
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                SwitchRow(
                    title = "原生 2048 起床醒神",
                    subtitle = "滑动合成目标方块达标后停铃（可与单词任务串联组合）",
                    checked = tc.game2048Enabled,
                    onCheckedChange = {
                        draft = draft.copy(taskConfig = tc.copy(game2048Enabled = it))
                    }
                )
                AnimatedVisibility(visible = tc.game2048Enabled) {
                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(128, 256, 512).forEach { target ->
                            FilterChip(
                                selected = tc.game2048TargetTile == target,
                                onClick = {
                                    draft = draft.copy(taskConfig = tc.copy(game2048TargetTile = target))
                                },
                                label = { Text("目标 $target") }
                            )
                        }
                    }
                }
            }

            // 7. 停铃后联动（默认关闭）
            SectionCard(title = "停铃后联动（解锁后前台触发）") {
                val pc = draft.postDismissConfig
                SwitchRow(
                    title = "启用停铃后自动联动",
                    subtitle = "完成停铃并解锁屏幕后自动打开网页或启动 App（宿舍静音模式下自动跳过防社死）",
                    checked = pc.enabled,
                    onCheckedChange = { enabled ->
                        draft = draft.copy(
                            postDismissConfig = pc.copy(
                                enabled = enabled,
                                actionType = if (enabled && pc.actionType == PostDismissActionType.NONE) {
                                    PostDismissActionType.LAUNCH_APP
                                } else {
                                    pc.actionType
                                }
                            )
                        )
                    }
                )

                AnimatedVisibility(visible = pc.enabled) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = pc.actionType == PostDismissActionType.LAUNCH_APP,
                                onClick = {
                                    draft = draft.copy(
                                        postDismissConfig = pc.copy(actionType = PostDismissActionType.LAUNCH_APP)
                                    )
                                },
                                label = { Text("启动指定 App") }
                            )
                            FilterChip(
                                selected = pc.actionType == PostDismissActionType.OPEN_URL,
                                onClick = {
                                    draft = draft.copy(
                                        postDismissConfig = pc.copy(actionType = PostDismissActionType.OPEN_URL)
                                    )
                                },
                                label = { Text("打开指定网页") }
                            )
                            FilterChip(
                                selected = pc.actionType == PostDismissActionType.NONE,
                                onClick = {
                                    draft = draft.copy(
                                        postDismissConfig = pc.copy(actionType = PostDismissActionType.NONE)
                                    )
                                },
                                label = { Text("仅调媒体音量") }
                            )
                        }

                        if (pc.actionType == PostDismissActionType.OPEN_URL) {
                            OutlinedTextField(
                                value = pc.targetUrl,
                                onValueChange = {
                                    draft = draft.copy(postDismissConfig = pc.copy(targetUrl = it))
                                },
                                label = { Text("目标网页 URL") },
                                placeholder = { Text("例如：https://www.bilibili.com") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (pc.actionType == PostDismissActionType.LAUNCH_APP) {
                            Text(
                                text = "常见游戏快捷预设（自动匹配官服 / B服 / 国际服）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GamePreset.entries.forEach { preset ->
                                    val installed = remember(preset.id) {
                                        AppPickerHelper.isPresetInstalled(context, preset)
                                    }
                                    FilterChip(
                                        selected = pc.presetGameId == preset.id,
                                        onClick = {
                                            val matchedInstances = AppPickerHelper.queryInstancesForPackages(
                                                context,
                                                preset.candidatePackages
                                            )
                                            val first = matchedInstances.firstOrNull()
                                            draft = draft.copy(
                                                postDismissConfig = pc.copy(
                                                    presetGameId = preset.id,
                                                    targetAppPackage = first?.packageName ?: preset.candidatePackages.first(),
                                                    targetAppName = preset.displayName,
                                                    targetUserSerial = first?.userSerial,
                                                    targetComponentClass = first?.componentName?.className,
                                                    targetInstanceLabel = first?.profileLabel
                                                )
                                            )
                                        },
                                        label = {
                                            Text(
                                                if (installed) "${preset.displayName} (已装)" else preset.displayName
                                            )
                                        }
                                    )
                                }
                            }

                            // 探测目标应用是否存在多实例（多渠道包或可见的分身/工作资料），支持明确选择目标实例
                            val candidatePackages = remember(pc.presetGameId, pc.targetAppPackage) {
                                val preset = GamePreset.fromId(pc.presetGameId)
                                if (preset != null) {
                                    (listOfNotNull(pc.targetAppPackage.takeIf { it.isNotBlank() }) + preset.candidatePackages).distinct()
                                } else {
                                    listOfNotNull(pc.targetAppPackage.trim().takeIf { it.isNotEmpty() })
                                }
                            }
                            val detectedInstances = remember(candidatePackages) {
                                AppPickerHelper.queryInstancesForPackages(context, candidatePackages)
                            }
                            if (detectedInstances.size > 1) {
                                Text(
                                    text = "检测到多个实例/渠道，请选择要直接启动的目标实例：",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = WakeMint
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    detectedInstances.forEach { inst ->
                                        val isCurrent = pc.targetAppPackage == inst.packageName &&
                                            pc.targetUserSerial == inst.userSerial &&
                                            (pc.targetComponentClass == null || pc.targetComponentClass == inst.componentName?.className)
                                        FilterChip(
                                            selected = isCurrent,
                                            onClick = {
                                                draft = draft.copy(
                                                    postDismissConfig = pc.copy(
                                                        targetAppPackage = inst.packageName,
                                                        targetAppName = inst.label,
                                                        targetUserSerial = inst.userSerial,
                                                        targetComponentClass = inst.componentName?.className,
                                                        targetInstanceLabel = inst.profileLabel
                                                    )
                                                )
                                            },
                                            label = {
                                                Text("${inst.label} · ${inst.profileLabel}")
                                            }
                                        )
                                    }
                                }
                            } else if (!pc.targetInstanceLabel.isNullOrBlank()) {
                                Text(
                                    text = "已锁定启动空间：${pc.targetInstanceLabel}",
                                    fontSize = 12.sp,
                                    color = WakeMint
                                )
                            }

                            OutlinedTextField(
                                value = pc.targetAppPackage,
                                onValueChange = { pkg ->
                                    draft = draft.copy(
                                        postDismissConfig = pc.copy(
                                            presetGameId = null,
                                            targetAppPackage = pkg,
                                            targetAppName = pkg,
                                            targetUserSerial = null,
                                            targetComponentClass = null,
                                            targetInstanceLabel = null
                                        )
                                    )
                                },
                                label = { Text("或手动输入应用包名（如 com.miHoYo.Yuanshen）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedButton(onClick = { showAppPickerDialog = true }) {
                                Icon(Icons.Default.Apps, contentDescription = null)
                                Text(" 从已安装应用中选择（支持区分分身）")
                            }

                            Text(
                                text = "双开兼容说明：支持通过系统多空间接口直达所选实例；若部分国产 ROM 强制弹出「原应用/双开」选择框，闹钟会提前安全停止，不会卡死或残留响铃。",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            HorizontalDivider()

                            Text(
                                text = "关联应用声音解耦（与普通闹钟铃声独立）",
                                style = MaterialTheme.typography.labelMedium,
                                color = WakeAmber,
                                fontWeight = FontWeight.Bold
                            )

                            SwitchRow(
                                title = "跳转关联应用前立即切停闹钟铃声",
                                subtitle = "默认开启：先同步掐断闹钟音频再拉起游戏/应用，避免闹铃和游戏开屏声混在一起",
                                checked = pc.stopAlarmAudioBeforeLaunch,
                                onCheckedChange = {
                                    draft = draft.copy(
                                        postDismissConfig = pc.copy(stopAlarmAudioBeforeLaunch = it)
                                    )
                                }
                            )

                            SwitchRow(
                                title = "响铃时不播普通闹铃（纯关联应用声音唤醒）",
                                subtitle = "默认关闭：开启后响铃仅震动+亮屏提醒，完成停铃解锁后直接听游戏/应用声音冲击大脑",
                                checked = pc.muteNormalRingtoneForLinkedApp,
                                onCheckedChange = {
                                    draft = draft.copy(
                                        postDismissConfig = pc.copy(muteNormalRingtoneForLinkedApp = it)
                                    )
                                }
                            )
                        }

                        HorizontalDivider()

                        SwitchRow(
                            title = "顺带调整媒体音量（STREAM_MUSIC）",
                            subtitle = "默认关闭防社死；开启后在停铃解锁时调节游戏/视频外放音量",
                            checked = pc.adjustMediaVolume,
                            onCheckedChange = {
                                draft = draft.copy(postDismissConfig = pc.copy(adjustMediaVolume = it))
                            }
                        )

                        AnimatedVisibility(visible = pc.adjustMediaVolume) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("目标媒体音量：${pc.mediaVolumePercent}%")
                                    TextButton(
                                        onClick = {
                                            draft = draft.copy(
                                                postDismissConfig = pc.copy(mediaVolumePercent = 100)
                                            )
                                        }
                                    ) {
                                        Text("拉满 100%", color = WakeOrange)
                                    }
                                }
                                Slider(
                                    value = pc.mediaVolumePercent.toFloat(),
                                    onValueChange = {
                                        draft = draft.copy(
                                            postDismissConfig = pc.copy(mediaVolumePercent = it.toInt())
                                        )
                                    },
                                    valueRange = 0f..100f
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (showTimePickerDialog) {
        val timePickerState = rememberTimePickerState(
            initialHour = draft.hour,
            initialMinute = draft.minute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePickerDialog = false },
            title = { Text("选择响铃时间") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        draft = draft.copy(
                            hour = timePickerState.hour,
                            minute = timePickerState.minute
                        )
                        showTimePickerDialog = false
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePickerDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    if (showRecorderDialog) {
        RecorderDialog(
            recordingRepository = app.recordingRepository,
            selectedRecordingPath = draft.soundConfig.recordingPath,
            onSelectRecording = { path, name ->
                draft = draft.copy(
                    soundConfig = draft.soundConfig.copy(
                        sourceType = SoundSourceType.RECORDING,
                        recordingPath = path,
                        customDisplayName = name
                    )
                )
            },
            onDismiss = { showRecorderDialog = false }
        )
    }

    if (showAppPickerDialog) {
        InstalledAppPickerDialog(
            onSelect = { info ->
                draft = draft.copy(
                    postDismissConfig = draft.postDismissConfig.copy(
                        presetGameId = null,
                        targetAppPackage = info.packageName,
                        targetAppName = info.label,
                        targetUserSerial = info.userSerial,
                        targetComponentClass = info.componentClass,
                        targetInstanceLabel = info.profileLabel
                    )
                )
                showAppPickerDialog = false
            },
            onDismiss = { showAppPickerDialog = false }
        )
    }
}

@Composable
private fun InstalledAppPickerDialog(
    onSelect: (InstalledAppInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { AppPickerHelper.queryLaunchableApps(context) }
        loading = false
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true) ||
                it.profileLabel.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择已安装应用") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索应用名、包名或空间") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (loading) {
                    Text("正在扫描已安装应用…")
                } else if (filtered.isEmpty()) {
                    Text("未找到匹配应用，可直接手动输入包名。")
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.uniqueKey }) { item ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(item) },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${item.label} · ${item.profileLabel}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = item.packageName,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = WakeAmber,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun queryUriDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()
}
