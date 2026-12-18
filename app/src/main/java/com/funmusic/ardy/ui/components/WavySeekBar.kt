package com.funmusic.ardy.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Animated Wavy ("Efek Cacing") Progress Bar in Jetpack Compose Canvas.
 */
@Composable
fun WavySeekBar(
    currentPositionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    accentColor: Color,
    trackColor: Color,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val progress = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val infiniteTransition = rememberInfiniteTransition(label = "wavy_worm")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val activePhase = if (isPlaying) wavePhase else 0f
    val amplitude = if (isPlaying) 9f else 1.5f

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    onSeekTo((ratio * safeDuration).toLong())
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val ratio = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    onSeekTo((ratio * safeDuration).toLong())
                }
            }
    ) {
        val midY = size.height / 2f
        val padX = 16f
        val usableWidth = (size.width - padX * 2f).coerceAtLeast(1f)
        val splitX = padX + usableWidth * progress

        // Unplayed straight track
        drawLine(
            color = trackColor,
            start = Offset(splitX, midY),
            end = Offset(size.width - padX, midY),
            strokeWidth = 6f,
            cap = StrokeCap.Round
        )

        // Played wavy "worm" (cacing) path
        if (splitX > padX) {
            val path = Path()
            val wavelength = 48f
            var x = padX
            var started = false
            while (x <= splitX) {
                val edgeStart = min(1f, (x - padX) / 24f)
                val edgeEnd = min(1f, (splitX - x) / 24f)
                val localAmp = amplitude * edgeStart * edgeEnd
                val y = midY + sin(((x - padX) / wavelength) * (2f * PI.toFloat()) - activePhase) * localAmp
                if (!started) {
                    path.moveTo(x, y)
                    started = true
                } else {
                    path.lineTo(x, y)
                }
                x += 4f
            }
            path.lineTo(splitX, midY)

            drawPath(
                path = path,
                color = accentColor,
                style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Scrubber thumb
        drawCircle(
            color = Color.White,
            radius = 12f,
            center = Offset(splitX, midY)
        )
        drawCircle(
            color = accentColor,
            radius = 12f,
            center = Offset(splitX, midY),
            style = Stroke(width = 5f)
        )
    }
}
