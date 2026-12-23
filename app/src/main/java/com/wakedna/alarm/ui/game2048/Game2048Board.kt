package com.wakedna.alarm.ui.game2048

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wakedna.alarm.domain.Board2048State
import com.wakedna.alarm.domain.Direction2048
import com.wakedna.alarm.domain.Tile2048
import com.wakedna.alarm.ui.theme.SleepBoardBg
import com.wakedna.alarm.ui.theme.SleepCellBg
import kotlin.math.abs

enum class Game2048VisualMode {
    WAKE_UP,
    BEDTIME_EYE_CARE
}

@Composable
fun Game2048Board(
    boardState: Board2048State,
    visualMode: Game2048VisualMode,
    onSwipe: (Direction2048) -> Unit,
    modifier: Modifier = Modifier
) {
    val boardBg = if (visualMode == Game2048VisualMode.WAKE_UP) {
        Color(0xFF1D2230)
    } else {
        SleepBoardBg
    }
    val emptyCellBg = if (visualMode == Game2048VisualMode.WAKE_UP) {
        Color(0xFF2B3245)
    } else {
        SleepCellBg
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(18.dp))
            .background(boardBg)
            .pointerInput(Unit) {
                var totalDx = 0f
                var totalDy = 0f
                var handledThisDrag = false
                val swipeThresholdPx = 42f

                detectDragGestures(
                    onDragStart = {
                        totalDx = 0f
                        totalDy = 0f
                        handledThisDrag = false
                    },
                    onDragEnd = {
                        totalDx = 0f
                        totalDy = 0f
                        handledThisDrag = false
                    },
                    onDragCancel = {
                        totalDx = 0f
                        totalDy = 0f
                        handledThisDrag = false
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (handledThisDrag) return@detectDragGestures
                        totalDx += dragAmount.x
                        totalDy += dragAmount.y
                        if (abs(totalDx) > swipeThresholdPx || abs(totalDy) > swipeThresholdPx) {
                            handledThisDrag = true
                            val dir = if (abs(totalDx) > abs(totalDy)) {
                                if (totalDx > 0f) Direction2048.RIGHT else Direction2048.LEFT
                            } else {
                                if (totalDy > 0f) Direction2048.DOWN else Direction2048.UP
                            }
                            onSwipe(dir)
                        }
                    }
                )
            }
            .padding(10.dp)
    ) {
        val gap = 8.dp
        val cellSize = (maxWidth - gap * 3) / 4

        // 静态背景网格
        for (row in 0..3) {
            for (col in 0..3) {
                Box(
                    modifier = Modifier
                        .offset(
                            x = (cellSize + gap) * col,
                            y = (cellSize + gap) * row
                        )
                        .size(cellSize)
                        .clip(RoundedCornerShape(12.dp))
                        .background(emptyCellBg)
                )
            }
        }

        // 动态滑块层（按稳定 tile.id 绑定位置与合并动画）
        boardState.tiles.forEach { tile ->
            key(tile.id) {
                AnimatedTile(
                    tile = tile,
                    cellSize = cellSize,
                    gap = gap,
                    visualMode = visualMode
                )
            }
        }
    }
}

@Composable
private fun AnimatedTile(
    tile: Tile2048,
    cellSize: Dp,
    gap: Dp,
    visualMode: Game2048VisualMode
) {
    val targetX = (cellSize + gap) * tile.col
    val targetY = (cellSize + gap) * tile.row

    val animX by animateDpAsState(
        targetValue = targetX,
        animationSpec = tween(durationMillis = 125),
        label = "tileX"
    )
    val animY by animateDpAsState(
        targetValue = targetY,
        animationSpec = tween(durationMillis = 125),
        label = "tileY"
    )

    val scaleAnim = remember(tile.id) {
        Animatable(if (tile.isNew) 0.35f else if (tile.isMerged) 1.18f else 1f)
    }

    LaunchedEffect(tile.id, tile.isMerged, tile.isNew) {
        if (tile.isMerged) {
            scaleAnim.snapTo(1.22f)
            scaleAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        } else if (tile.isNew) {
            scaleAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    val (bgColor, textColor) = tileColors(tile.value, visualMode)
    val fontSize = when {
        tile.value < 100 -> 28.sp
        tile.value < 1000 -> 23.sp
        else -> 18.sp
    }

    Box(
        modifier = Modifier
            .offset {
                androidx.compose.ui.unit.IntOffset(
                    x = animX.roundToPx(),
                    y = animY.roundToPx()
                )
            }
            .size(cellSize)
            .graphicsLayer(
                scaleX = scaleAnim.value,
                scaleY = scaleAnim.value
            )
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = tile.value.toString(),
            color = textColor,
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

private fun tileColors(value: Int, mode: Game2048VisualMode): Pair<Color, Color> {
    return if (mode == Game2048VisualMode.WAKE_UP) {
        when (value) {
            2 -> Color(0xFF3E465E) to Color(0xFFF3F6FF)
            4 -> Color(0xFF4D5875) to Color(0xFFFFFFFF)
            8 -> Color(0xFFFF8C42) to Color(0xFFFFFFFF)
            16 -> Color(0xFFFF6B35) to Color(0xFFFFFFFF)
            32 -> Color(0xFFE63946) to Color(0xFFFFFFFF)
            64 -> Color(0xFFD62828) to Color(0xFFFFFFFF)
            128 -> Color(0xFFF4A261) to Color(0xFF1A140A)
            256 -> Color(0xFFE9C46A) to Color(0xFF1A140A)
            512 -> Color(0xFF2A9D8F) to Color(0xFFFFFFFF)
            1024 -> Color(0xFF00B4D8) to Color(0xFF051C24)
            else -> Color(0xFFFFD166) to Color(0xFF1A140A)
        }
    } else {
        // 睡前护眼低亮度暖暗配色（低蓝光、低刺激）
        when (value) {
            2 -> Color(0xFF232229) to Color(0xFFA0988A)
            4 -> Color(0xFF2B2830) to Color(0xFFB5AA98)
            8 -> Color(0xFF3B2E26) to Color(0xFFD1B393)
            16 -> Color(0xFF473225) to Color(0xFFDBB692)
            32 -> Color(0xFF523426) to Color(0xFFE3BA94)
            64 -> Color(0xFF5C3528) to Color(0xFFE8C19B)
            128 -> Color(0xFF4D422A) to Color(0xFFE5D29E)
            256 -> Color(0xFF54482A) to Color(0xFFECD8A4)
            512 -> Color(0xFF33473F) to Color(0xFFB4D6C8)
            else -> Color(0xFF3A4252) to Color(0xFFC6D2E6)
        }
    }
}
