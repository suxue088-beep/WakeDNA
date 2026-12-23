package com.wakedna.alarm.ui.ringing

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wakedna.alarm.alarm.ActiveRingingState
import com.wakedna.alarm.data.model.VocabWord
import com.wakedna.alarm.domain.Game2048Engine
import com.wakedna.alarm.domain.VocabQuizEngine
import com.wakedna.alarm.ui.game2048.Game2048Board
import com.wakedna.alarm.ui.game2048.Game2048VisualMode
import com.wakedna.alarm.ui.theme.WakeAmber
import com.wakedna.alarm.ui.theme.WakeMint
import com.wakedna.alarm.ui.theme.WakeOrange
import com.wakedna.alarm.ui.theme.WakeTeal
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private enum class ActiveTaskStep {
    VOCAB,
    GAME_2048
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmRingingScreen(
    ringingState: ActiveRingingState,
    vocabWords: List<VocabWord>,
    onSnooze: () -> Unit,
    onDismissCompleted: () -> Unit
) {
    val alarm = ringingState.alarm
    val taskChain = remember(alarm.id, alarm.taskConfig) {
        buildList {
            if (alarm.taskConfig.vocabQuizEnabled) add(ActiveTaskStep.VOCAB)
            if (alarm.taskConfig.game2048Enabled) add(ActiveTaskStep.GAME_2048)
        }
    }

    var currentTimeText by remember {
        mutableStateOf(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
    }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeText = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            delay(1000L)
        }
    }

    var inTaskMode by remember(alarm.id) { mutableStateOf(false) }
    var currentTaskIndex by remember(alarm.id) { mutableIntStateOf(0) }

    val vocabEngine = remember(alarm.id, alarm.taskConfig, vocabWords) {
        VocabQuizEngine(
            wordBank = vocabWords,
            requiredCount = alarm.taskConfig.vocabRequiredCount,
            redrawOnWrong = alarm.taskConfig.vocabRedrawOnWrong
        )
    }
    var vocabState by remember(vocabEngine) { mutableStateOf(vocabEngine.state) }

    val game2048Engine = remember(alarm.id) { Game2048Engine() }
    var boardState by remember(game2048Engine) { mutableStateOf(game2048Engine.state) }

    fun advanceOrFinishTask() {
        if (currentTaskIndex + 1 < taskChain.size) {
            currentTaskIndex += 1
        } else {
            onDismissCompleted()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 自定义背景图 + 暗色渐变蒙版，保证大字备注在任何图片/表情包上都高对比度可读
        if (!alarm.backgroundImageUri.isNullOrBlank()) {
            AsyncImage(
                model = Uri.parse(alarm.backgroundImageUri),
                contentDescription = "自定义响铃背景",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xB8090B10),
                                Color(0xCC090B10),
                                Color(0xEB090B10)
                            )
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF1F1210),
                                Color(0xFF10131C),
                                Color(0xFF0A0C12)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 状态徽章栏
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (ringingState.dormMuteActive) {
                    RingingBadge(
                        icon = Icons.AutoMirrored.Filled.VolumeOff,
                        text = "宿舍静音/应急模式",
                        tint = WakeTeal
                    )
                } else if (ringingState.normalRingtoneMutedForLinkedApp) {
                    RingingBadge(
                        icon = Icons.AutoMirrored.Filled.VolumeOff,
                        text = "关联应用独立音效（普通铃声静音）",
                        tint = WakeMint
                    )
                }
                if (alarm.antiVolumeDown && !ringingState.dormMuteActive && !ringingState.normalRingtoneMutedForLinkedApp) {
                    RingingBadge(
                        icon = Icons.Default.Shield,
                        text = "防调小音量已锁定",
                        tint = WakeOrange
                    )
                }
                if (alarm.forceMaxBrightness) {
                    RingingBadge(
                        icon = Icons.Default.BrightnessHigh,
                        text = "强制最亮屏",
                        tint = WakeAmber
                    )
                }
                if (alarm.maxSnoozeCount == 0) {
                    RingingBadge(
                        icon = Icons.Default.Snooze,
                        text = "已禁用贪睡",
                        tint = Color(0xFFCBD5E1)
                    )
                } else if (!ringingState.canSnooze) {
                    RingingBadge(
                        icon = Icons.Default.Snooze,
                        text = "贪睡次数已用完",
                        tint = Color(0xFFFCA5A5)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 实时大号时间 + 标签
            Text(
                text = currentTimeText,
                color = Color.White,
                fontSize = if (inTaskMode) 44.sp else 74.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-2).sp
            )

            if (alarm.label.isNotBlank()) {
                Text(
                    text = alarm.label,
                    color = Color(0xFFE2E8F0),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }

            // 超大字备注（全屏醒目展示）
            if (alarm.bigNote.isNotBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xAA000000),
                    border = BorderStroke(1.5.dp, WakeOrange.copy(alpha = 0.7f))
                ) {
                    Text(
                        text = alarm.bigNote,
                        color = Color.White,
                        fontSize = if (inTaskMode) 22.sp else 32.sp,
                        lineHeight = if (inTaskMode) 30.sp else 42.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (inTaskMode && taskChain.isNotEmpty()) {
                val step = taskChain[currentTaskIndex.coerceIn(0, taskChain.lastIndex)]
                if (taskChain.size > 1) {
                    Text(
                        text = "组合停铃任务 · 第 ${currentTaskIndex + 1} / ${taskChain.size} 关",
                        color = WakeMint,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }

                when (step) {
                    ActiveTaskStep.VOCAB -> {
                        VocabQuizSection(
                            quizState = vocabState,
                            onSelectOption = { idx ->
                                val next = vocabEngine.submitAnswer(idx)
                                vocabState = next
                                if (next.isCompleted) {
                                    advanceOrFinishTask()
                                }
                            }
                        )
                    }

                    ActiveTaskStep.GAME_2048 -> {
                        val targetTile = alarm.taskConfig.game2048TargetTile
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = Color(0xCC151924),
                            border = BorderStroke(1.dp, Color(0x44FFFFFF))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "2048 醒神停铃任务",
                                            color = WakeOrange,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "合成目标方块：$targetTile（当前最大：${boardState.maxTile}）",
                                            color = Color.White,
                                            fontSize = 13.sp
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { boardState = game2048Engine.reset() },
                                        border = BorderStroke(1.dp, Color(0x55FFFFFF))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "重开",
                                            tint = Color.White
                                        )
                                        Text("重开", color = Color.White)
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Game2048Board(
                                    boardState = boardState,
                                    visualMode = Game2048VisualMode.WAKE_UP,
                                    onSwipe = { dir ->
                                        game2048Engine.move(dir)
                                        val nextBoard = game2048Engine.state
                                        boardState = nextBoard
                                        if (nextBoard.hasReachedTarget(targetTile)) {
                                            advanceOrFinishTask()
                                        }
                                    }
                                )

                                if (boardState.isGameOver) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Button(
                                        onClick = { boardState = game2048Engine.reset() },
                                        colors = ButtonDefaults.buttonColors(containerColor = WakeOrange)
                                    ) {
                                        Text("棋盘无解，点击重置继续挑战")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f, fill = true))
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 底部控制区：若贪睡次数用完或 maxSnoozeCount == 0，自动隐藏贪睡按钮，仅保留停铃/任务入口
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!inTaskMode) {
                    if (taskChain.isEmpty()) {
                        Button(
                            onClick = onDismissCompleted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WakeOrange,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Default.AlarmOff, contentDescription = null)
                            Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                            Text(
                                text = "停止闹钟",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        val taskTitle = taskChain.joinToString(" + ") { step ->
                            when (step) {
                                ActiveTaskStep.VOCAB -> "四级单词×${alarm.taskConfig.vocabRequiredCount}"
                                ActiveTaskStep.GAME_2048 -> "2048(${alarm.taskConfig.game2048TargetTile})"
                            }
                        }
                        Button(
                            onClick = { inTaskMode = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(62.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WakeOrange,
                                contentColor = Color.White
                            )
                        ) {
                            Text(
                                text = "开始停铃任务：$taskTitle",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (ringingState.canSnooze) {
                    OutlinedButton(
                        onClick = onSnooze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.2.dp, Color(0x88FFFFFF)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0x55000000),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.Snooze, contentDescription = null)
                        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                        Text(
                            text = "贪睡 ${alarm.snoozeMinutes} 分钟（剩余 ${ringingState.remainingSnoozeCount} 次）",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RingingBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0x99000000),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.height(15.dp)
            )
            Text(
                text = text,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
