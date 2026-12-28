package com.ledgerline.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ledgerline.app.ui.screens.EquityPoint
import com.ledgerline.app.ui.theme.LedgerlineThemeExtras
import kotlin.math.roundToInt

/**
 * Self-drawing equity curve chart with optional what-if hindsight overlay
 * and drag-to-scrub with light haptics.
 */
@Composable
fun EquityCurveChart(
    points: List<EquityPoint>,
    whatIfPoints: List<EquityPoint>?,
    onScrubIndexChanged: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (points.size < 2) return
    val lineColor = MaterialTheme.colorScheme.primary
    val overlayColor = LedgerlineThemeExtras.semanticColors.warning
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val haptics = LocalHapticFeedback.current

    val progress = remember { Animatable(0f) }
    var lastScrubIndex by remember { mutableIntStateOf(-1) }

    LaunchedEffect(points.size) {
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(durationMillis = 650))
    }

    val allValues = buildList {
        points.forEach { add(it.equity.toFloat()) }
        whatIfPoints?.forEach { add(it.equity.toFloat()) }
    }
    val minVal = allValues.minOrNull() ?: 0f
    val maxVal = allValues.maxOrNull() ?: 1f
    val range = (maxVal - minVal).takeIf { it > 0f } ?: 1f

    val chartDescription = "Equity curve ending at $${points.last().equity.toPlainString()} " +
        "after ${points.size - 1} closed trade(s)" +
        if (whatIfPoints != null) {
            ", dashed line shows equity excluding the selected symbol"
        } else {
            ""
        }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .semantics { contentDescription = chartDescription }
            .pointerInput(points.size) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        lastScrubIndex = -1
                        onScrubIndexChanged(null)
                    },
                    onDragCancel = {
                        lastScrubIndex = -1
                        onScrubIndexChanged(null)
                    },
                    onHorizontalDrag = { change, _ ->
                        val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val idx = (ratio * (points.size - 1)).roundToInt()
                        if (idx != lastScrubIndex) {
                            lastScrubIndex = idx
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onScrubIndexChanged(idx)
                        }
                    },
                )
            },
    ) {
        val w = size.width
        val h = size.height
        val pad = 8.dp.toPx()
        val chartH = h - pad * 2

        // Horizontal reference lines
        for (i in 0..2) {
            val y = pad + chartH * (i / 2f)
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        clipRect(right = w * progress.value) {
            val mainPath = Path()
            points.forEachIndexed { idx, pt ->
                val x = w * (idx.toFloat() / (points.size - 1))
                val y = pad + chartH * (1f - (pt.equity.toFloat() - minVal) / range)
                if (idx == 0) mainPath.moveTo(x, y) else mainPath.lineTo(x, y)
            }
            drawPath(
                path = mainPath,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            if (whatIfPoints != null && whatIfPoints.size >= 2) {
                val overlayPath = Path()
                whatIfPoints.forEachIndexed { idx, pt ->
                    val x = w * (idx.toFloat() / (whatIfPoints.size - 1))
                    val y = pad + chartH * (1f - (pt.equity.toFloat() - minVal) / range)
                    if (idx == 0) overlayPath.moveTo(x, y) else overlayPath.lineTo(x, y)
                }
                drawPath(
                    path = overlayPath,
                    color = overlayColor,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
                    ),
                )
            }
        }
    }
}

/**
 * Drawdown area chart drawn with Compose Canvas.
 */
@Composable
fun DrawdownChart(
    points: List<EquityPoint>,
    modifier: Modifier = Modifier,
) {
    if (points.size < 2) return
    val lossColor = LedgerlineThemeExtras.semanticColors.loss
    val maxDd = points.maxOf { it.drawdown.toFloat() }.takeIf { it > 0f } ?: 1f

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(96.dp)
            .semantics {
                contentDescription =
                    "Drawdown chart, maximum drawdown $${points.maxOf { it.drawdown }.toPlainString()}"
            },
    ) {
        val w = size.width
        val h = size.height
        val linePath = Path()
        val fillPath = Path()

        fillPath.moveTo(0f, 0f)
        points.forEachIndexed { idx, pt ->
            val x = w * (idx.toFloat() / (points.size - 1))
            val y = h * (pt.drawdown.toFloat() / maxDd)
            if (idx == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
            fillPath.lineTo(x, y)
        }
        fillPath.lineTo(w, 0f)
        fillPath.close()

        drawPath(path = fillPath, color = lossColor.copy(alpha = 0.2f))
        drawPath(path = linePath, color = lossColor, style = Stroke(width = 2.dp.toPx()))
    }
}
