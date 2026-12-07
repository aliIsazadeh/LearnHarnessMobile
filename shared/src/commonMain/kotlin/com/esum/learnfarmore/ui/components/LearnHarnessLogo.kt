package com.esum.learnfarmore.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private const val CYCLE_DURATION_MS = 1400

/**
 * Static Guided Knowledge Mark emblem: open-book foundation with rising knowledge-graph nodes.
 */
@Composable
fun LearnHarnessLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    bookColor: Color = MaterialTheme.colorScheme.primary,
    branchColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
    nodeColor: Color = MaterialTheme.colorScheme.tertiary,
) {
    Canvas(modifier = modifier.size(size)) {
        drawLogoEmblem(
            bookColor = bookColor,
            branchColor = branchColor,
            nodeColor = nodeColor,
        )
    }
}

/**
 * Animated Guided Knowledge Mark loading indicator following the 2.4s rhythmic loop:
 * gentle breathing on the open-book foundation, traveling dash along the reasoning branches,
 * and sequential node illumination from base to top.
 */
@Composable
fun LearnHarnessLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    bookColor: Color = MaterialTheme.colorScheme.primary,
    branchColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
    nodeColor: Color = MaterialTheme.colorScheme.tertiary,
) {
    val transition = rememberInfiniteTransition(label = "LearnHarnessLoading")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = CYCLE_DURATION_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "CycleProgress",
    )

    Canvas(modifier = modifier.size(size)) {
        // 0..1 smooth sine wave for book breathing: scale 1 -> 1.08, alpha 0.78 -> 1.0
        val breatheWave = 0.5f - 0.5f * kotlin.math.cos(progress * 2f * PI.toFloat())
        val bookScale = 1f + 0.08f * breatheWave
        val bookAlpha = 0.78f + 0.22f * breatheWave

        // Staggered node pulses across the 1400ms cycle
        val basePulse = pulseAt(progress, offset = 0f)
        val leftPulse = pulseAt(progress, offset = 0.18f)
        val topPulse = pulseAt(progress, offset = 0.36f)

        drawLogoEmblem(
            bookColor = bookColor.copy(alpha = bookColor.alpha * bookAlpha),
            branchColor = branchColor,
            nodeColor = nodeColor,
            bookScale = bookScale,
            dashPhaseFraction = progress,
            nodeScales = Triple(
                0.80f + 0.48f * basePulse,
                0.80f + 0.48f * leftPulse,
                0.80f + 0.48f * topPulse,
            ),
            nodeAlphas = Triple(
                0.42f + 0.58f * basePulse,
                0.42f + 0.58f * leftPulse,
                0.42f + 0.58f * topPulse,
            ),
            nodeHalos = Triple(basePulse, leftPulse, topPulse),
        )
    }
}

private fun pulseAt(progress: Float, offset: Float): Float {
    val shifted = (progress - offset + 1f) % 1f
    // Active window across the first 55% of the cycle for a calm sequential wave
    if (shifted > 0.55f) return 0f
    return sin((shifted / 0.55f) * PI.toFloat()).coerceIn(0f, 1f)
}

private fun DrawScope.drawLogoEmblem(
    bookColor: Color,
    branchColor: Color,
    nodeColor: Color,
    bookScale: Float = 1f,
    dashPhaseFraction: Float? = null,
    nodeScales: Triple<Float, Float, Float> = Triple(1f, 1f, 1f),
    nodeAlphas: Triple<Float, Float, Float> = Triple(1f, 1f, 1f),
    nodeHalos: Triple<Float, Float, Float> = Triple(0f, 0f, 0f),
) {
    val unit = minOf(size.width, size.height) / 120f
    fun pt(x: Float, y: Float) = Offset(x * unit, y * unit)

    // Open book foundation
    val bookPath = Path().apply {
        moveTo(22f * unit, 76f * unit)
        cubicTo(22f * unit, 76f * unit, 42f * unit, 71f * unit, 60f * unit, 84f * unit)
        cubicTo(78f * unit, 71f * unit, 98f * unit, 76f * unit, 98f * unit, 76f * unit)
        lineTo(98f * unit, 92f * unit)
        cubicTo(98f * unit, 92f * unit, 78f * unit, 87f * unit, 60f * unit, 99f * unit)
        cubicTo(42f * unit, 87f * unit, 22f * unit, 92f * unit, 22f * unit, 92f * unit)
        close()
    }
    scale(scaleX = bookScale, scaleY = bookScale, pivot = pt(60f, 86f)) {
        drawPath(
            path = bookPath,
            color = bookColor,
            style = Stroke(
                width = 8f * unit,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }

    // Central stem
    drawLine(
        color = branchColor,
        start = pt(60f, 84f),
        end = pt(60f, 56f),
        strokeWidth = 8f * unit,
        cap = StrokeCap.Round,
    )

    // Reasoning branches (with dim track + traveling dash when animating)
    val branchPath = Path().apply {
        moveTo(60f * unit, 56f * unit)
        lineTo(38f * unit, 40f * unit)
        moveTo(60f * unit, 56f * unit)
        lineTo(84f * unit, 34f * unit)
    }
    if (dashPhaseFraction != null) {
        drawPath(
            path = branchPath,
            color = branchColor.copy(alpha = branchColor.alpha * 0.30f),
            style = Stroke(
                width = 7f * unit,
                cap = StrokeCap.Round,
            ),
        )
        val dash = 10f * unit
        val gap = 14f * unit
        val period = dash + gap
        drawPath(
            path = branchPath,
            color = branchColor,
            style = Stroke(
                width = 7f * unit,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(
                    intervals = floatArrayOf(dash, gap),
                    phase = -dashPhaseFraction * period * 2f,
                ),
            ),
        )
    } else {
        drawPath(
            path = branchPath,
            color = branchColor,
            style = Stroke(
                width = 7f * unit,
                cap = StrokeCap.Round,
            ),
        )
    }

    // Knowledge-graph nodes (base -> mid-left -> top-right)
    drawNode(
        center = pt(60f, 56f),
        baseRadius = 7.5f * unit,
        scale = nodeScales.first,
        alpha = nodeAlphas.first,
        haloPulse = nodeHalos.first,
        color = nodeColor,
        unit = unit,
    )
    drawNode(
        center = pt(38f, 40f),
        baseRadius = 7.5f * unit,
        scale = nodeScales.second,
        alpha = nodeAlphas.second,
        haloPulse = nodeHalos.second,
        color = nodeColor,
        unit = unit,
    )
    drawNode(
        center = pt(84f, 34f),
        baseRadius = 9f * unit,
        scale = nodeScales.third,
        alpha = nodeAlphas.third,
        haloPulse = nodeHalos.third,
        color = nodeColor,
        unit = unit,
    )
}

private fun DrawScope.drawNode(
    center: Offset,
    baseRadius: Float,
    scale: Float,
    alpha: Float,
    haloPulse: Float,
    color: Color,
    unit: Float,
) {
    if (haloPulse > 0.05f) {
        drawCircle(
            color = color.copy(alpha = color.alpha * (1f - haloPulse) * 0.55f),
            radius = baseRadius * (1f + 0.75f * haloPulse),
            center = center,
            style = Stroke(width = 2.2f * unit),
        )
    }
    drawCircle(
        color = color.copy(alpha = color.alpha * alpha),
        radius = baseRadius * scale,
        center = center,
    )
}
