package com.quantstrato.quantmusic.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** 波浪胶囊外形：底部带一排水波，作为 MD3 体系里的「饼干」控件。 */
class WavyPillShape(private val amplitudeRatio: Float = 0.055f) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val w = size.width
        val h = size.height
        val r = h / 2f
        val amp = h * amplitudeRatio
        val period = (h * 0.52f).coerceAtLeast(1f)

        val path = Path().apply {
            moveTo(r, 0f)
            lineTo(w - r, 0f)
            arcTo(Rect(w - 2 * r, 0f, w, 2 * r), -90f, 180f, false)

            var x = w - r
            var up = true
            while (x > r + 0.01f) {
                val next = (x - period).coerceAtLeast(r)
                val controlX = (x + next) / 2f
                val controlY = if (up) h + amp else h - amp
                quadraticTo(controlX, controlY, next, h)
                x = next
                up = !up
            }

            arcTo(Rect(0f, 0f, 2 * r, 2 * r), 90f, 180f, false)
            close()
        }
        return Outline.Generic(path)
    }
}

/**
 * 波浪胶囊按钮（MD3 尺寸：高 40dp、最小点击区 48dp）。
 */
@Composable
fun WavePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val container = when {
        !enabled -> colors.surfaceContainerHighest
        selected -> colors.primary
        else -> colors.surfaceContainerHigh
    }
    val content = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        selected -> colors.onPrimary
        else -> colors.onSurfaceVariant
    }
    val shape = remember { WavyPillShape() }

    Box(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(container)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = content
            )
        }
    }
}

/**
 * 波浪进度条：轨道由正弦波构成，滑块缩小到 4dp 半径，避免遮挡波浪。
 */
@Composable
fun WavyProgressBar(
    progress: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    progressColor: Color = MaterialTheme.colorScheme.primary
) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    val value = if (dragging) dragValue else progress.coerceIn(0f, 1f)

    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    onSeek((offset.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragValue = (offset.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragCancel = { dragging = false },
                    onDragEnd = {
                        dragging = false
                        onSeek(dragValue)
                    },
                    onHorizontalDrag = { change, _ ->
                        dragValue = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                )
            }
    ) {
        val centerY = size.height / 2f
        val amplitude = 2.2.dp.toPx()
        val wavelength = 20.dp.toPx()
        val trackWidth = 5.dp.toPx()

        val wave = Path()
        var x = 0f
        wave.moveTo(0f, centerY)
        while (x <= size.width) {
            val y = centerY + sin((x / wavelength) * 2f * PI.toFloat() + phase) * amplitude
            wave.lineTo(x, y)
            x += 2f
        }

        drawPath(wave, trackColor, style = Stroke(width = trackWidth, cap = StrokeCap.Round))

        val progressX = size.width * value
        clipRect(right = progressX) {
            drawPath(wave, progressColor, style = Stroke(width = trackWidth, cap = StrokeCap.Round))
        }

        val thumbY = centerY + sin((progressX / wavelength) * 2f * PI.toFloat() + phase) * amplitude
        drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(progressX, thumbY))
        drawCircle(progressColor, radius = 4.dp.toPx(), center = Offset(progressX, thumbY))
    }
}

/**
 * Hi-Res Audio 标识：声音波纹图标 + “hi res” 文字，颜色跟随当前页面主题色。
 */
@Composable
fun HiResLogo(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val s = size.minDimension
            drawCircle(
                color = tint,
                radius = s * 0.09f,
                center = Offset(s * 0.18f, s * 0.5f)
            )
            for (index in 1..2) {
                val radius = s * (0.16f + 0.15f * index)
                drawArc(
                    color = tint,
                    startAngle = -52f,
                    sweepAngle = 104f,
                    useCenter = false,
                    topLeft = Offset(s * 0.18f - radius, s * 0.5f - radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width = s * 0.085f, cap = StrokeCap.Round)
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = "hi res",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.SemiBold
        )
    }
}
