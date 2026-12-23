package com.wakedna.alarm.ui.game2048

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wakedna.alarm.domain.Game2048Engine
import com.wakedna.alarm.ui.theme.SleepBg
import com.wakedna.alarm.ui.theme.SleepBoardBg
import com.wakedna.alarm.ui.theme.SleepTextMuted
import kotlinx.coroutines.delay

@Composable
fun BedtimeSleepScreen(
    initialMinutes: Int,
    onMinutesChanged: (Int) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity

    val engine = remember { Game2048Engine() }
    var boardState by remember { mutableStateOf(engine.state) }

    var selectedMinutes by remember {
        mutableIntStateOf(if (initialMinutes in listOf(10, 20, 30)) initialMinutes else 20)
    }
    var remainingSeconds by remember { mutableIntStateOf(selectedMinutes * 60) }
    var isTimerRunning by remember { mutableStateOf(true) }
    var isTimeUp by remember { mutableStateOf(false) }
    var autoExitCountdown by remember { mutableIntStateOf(4) }
    var windowBrightness by remember { mutableFloatStateOf(0.08f) }

    // 自动调低窗口亮度保护视力，退出页面时无损还原
    DisposableEffect(activity) {
        val window = activity?.window
        val originalBrightness = window?.attributes?.screenBrightness ?: -1f
        onDispose {
            if (window != null) {
                val attrs = window.attributes
                attrs.screenBrightness = originalBrightness
                window.attributes = attrs
            }
        }
    }

    LaunchedEffect(windowBrightness, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val attrs = window.attributes
        attrs.screenBrightness = windowBrightness.coerceIn(0.02f, 0.45f)
        window.attributes = attrs
    }

    // 睡前倒计时主循环
    LaunchedEffect(isTimerRunning, isTimeUp, selectedMinutes) {
        while (isTimerRunning && !isTimeUp && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds = (remainingSeconds - 1).coerceAtLeast(0)
            if (remainingSeconds == 0) {
                isTimeUp = true
                isTimerRunning = false
            }
        }
    }

    // 到点温和提示并自动退出，防止熬夜越玩越精神
    LaunchedEffect(isTimeUp) {
        if (isTimeUp) {
            autoExitCountdown = 4
            while (autoExitCountdown > 0) {
                delay(1000L)
                autoExitCountdown -= 1
            }
            onExit()
        }
    }

    val minutesPart = remainingSeconds / 60
    val secondsPart = remainingSeconds % 60
    val formattedCountdown = "%02d:%02d".format(minutesPart, secondsPart)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SleepBg)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onExit) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = SleepTextMuted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bedtime,
                        contentDescription = null,
                        tint = Color(0xFFB59E7A)
                    )
                    Text(
                        text = "睡前催眠 · 护眼 2048",
                        color = Color(0xFFB8AFA1),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(
                    onClick = { boardState = engine.reset() }
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "重新开局",
                        tint = SleepTextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 倒计时与分数卡片
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = SleepBoardBg
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "自动息游倒计时",
                                color = SleepTextMuted,
                                fontSize = 12.sp
                            )
                            Text(
                                text = formattedCountdown,
                                color = Color(0xFFD6C5AA),
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text("当前得分", color = SleepTextMuted, fontSize = 11.sp)
                                Text(
                                    text = boardState.score.toString(),
                                    color = Color(0xFFC2B7A3),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(onClick = { isTimerRunning = !isTimerRunning }) {
                                Icon(
                                    imageVector = if (isTimerRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isTimerRunning) "暂停倒计时" else "继续倒计时",
                                    tint = Color(0xFFC2B7A3)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(10, 20, 30).forEach { mins ->
                            val selected = selectedMinutes == mins
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedMinutes = mins
                                    remainingSeconds = mins * 60
                                    isTimeUp = false
                                    isTimerRunning = true
                                    onMinutesChanged(mins)
                                },
                                label = {
                                    Text(
                                        text = "${mins} 分钟",
                                        color = if (selected) Color(0xFFE5D2B2) else SleepTextMuted
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF2D2720),
                                    containerColor = Color(0xFF17171D)
                                )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Game2048Board(
                boardState = boardState,
                visualMode = Game2048VisualMode.BEDTIME_EYE_CARE,
                onSwipe = { dir ->
                    if (!isTimeUp) {
                        engine.move(dir)
                        boardState = engine.state
                    }
                }
            )

            if (boardState.isGameOver) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { boardState = engine.reset() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2D2720),
                        contentColor = Color(0xFFE5D2B2)
                    )
                ) {
                    Text("棋盘已满 · 轻触重开一局")
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // 护眼微调亮度滑条
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("护眼页面亮度", color = SleepTextMuted, fontSize = 12.sp)
                    Text("${(windowBrightness * 100).toInt()}%", color = SleepTextMuted, fontSize = 12.sp)
                }
                Slider(
                    value = windowBrightness,
                    onValueChange = { windowBrightness = it },
                    valueRange = 0.02f..0.40f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFA69072),
                        activeTrackColor = Color(0xFF5C4E3C),
                        inactiveTrackColor = Color(0xFF1E1E26)
                    )
                )
            }
        }

        // 到点温和晚安遮罩
        AnimatedVisibility(
            visible = isTimeUp,
            enter = fadeIn()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xEB050507)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bedtime,
                        contentDescription = null,
                        tint = Color(0xFFD6BE96),
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    Text(
                        text = "夜深了，该放下手机啦",
                        color = Color(0xFFE5D5BA),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "睡前倒计时已结束，${autoExitCountdown} 秒后自动退出催眠模式。\n祝你一夜好眠，明天按时炸醒。",
                        color = SleepTextMuted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onExit,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF2D2720),
                            contentColor = Color(0xFFE5D5BA)
                        )
                    ) {
                        Text("晚安，立即退出")
                    }
                }
            }
        }
    }
}
