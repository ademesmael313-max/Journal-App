package com.ledgerline.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerline.app.domain.session.DialSegment
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.overlapRangesOf
import com.ledgerline.app.ui.theme.tabular
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val timelineTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

/**
 * Draggable 24-hour timeline preview for the current device day: one thin
 * bar per session, a "now" marker, and a scrub marker the trader drags to
 * preview which sessions are open at any time of day. Crossing an
 * open/close boundary while dragging fires a haptic tick. The "Now"
 * button snaps the preview back to the current time.
 *
 * Day length is accounted for: fractions map across the actual local day
 * (23/24/25 hours on DST transition days) via [segments] clipping.
 */
@Composable
fun SessionTimeline(
    segments: List<DialSegment>,
    now: Instant,
    zone: ZoneId,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val day: LocalDate = now.atZone(zone).toLocalDate()
    val dayStart = day.atStartOfDay(zone)
    val nowFraction = remember(now, day, zone) {
        val total = (dayStart.plusDays(1).toInstant().toEpochMilli() - dayStart.toInstant().toEpochMilli())
            .coerceAtLeast(1L)
        ((now.toEpochMilli() - dayStart.toInstant().toEpochMilli()).toFloat() / total.toFloat())
            .coerceIn(0f, 1f)
    }

    // Scrub position; null = following "now".
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var previousOpenSet by remember { mutableStateOf<Set<SessionId>?>(null) }

    fun openAt(fraction: Float): Set<SessionId> =
        segments.filter { it.contains(fraction) }.map { it.sessionId }.toSet()

    fun instantAt(fraction: Float): Instant {
        val totalMillis =
            dayStart.plusDays(1).toInstant().toEpochMilli() - dayStart.toInstant().toEpochMilli()
        return Instant.ofEpochMilli(
            dayStart.toInstant().toEpochMilli() + (fraction * totalMillis).roundToInt(),
        )
    }

    val previewFraction = scrubFraction ?: nowFraction
    val previewInstant = instantAt(previewFraction)
    val previewOpen = openAt(previewFraction)
    val isPreview = scrubFraction != null

    val description = buildString {
        append("24 hour timeline for ")
        append(day)
        append(". ")
        if (previewOpen.isEmpty()) {
            append("No session open at ${previewInstant.atZone(zone).format(timelineTimeFormat)}.")
        } else {
            append(
                previewOpen.joinToString(", ") { id ->
                    SessionDefaultsName(id)
                },
            )
            append(" open at ${previewInstant.atZone(zone).format(timelineTimeFormat)}.")
        }
        append(" Drag to preview another time.")
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isPreview) "Preview" else "Today",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (isPreview) {
                OutlinedButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scrubFraction = null
                        previousOpenSet = null
                    },
                ) {
                    Text("Now")
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = buildString {
                append(previewInstant.atZone(zone).format(timelineTimeFormat))
                append(" · ")
                append(
                    if (previewOpen.isEmpty()) {
                        "No session open"
                    } else {
                        previewOpen.joinToString(" + ") { SessionDefaultsName(it) }
                    },
                )
            },
            style = MaterialTheme.typography.bodyMedium.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { contentDescription = description },
        ) {
            val density = LocalDensity.current
            val trackWidthPx = with(density) { maxWidth.toPx() }
            val rowHeightPx = with(density) { 10.dp.toPx() }
            val rowGapPx = with(density) { 4.dp.toPx() }
            val rows = SessionId.values().size
            val heightPx = rows * rowHeightPx + (rows - 1) * rowGapPx

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(with(density) { heightPx.toDp() })
                    .pointerInput(segments, dayStart) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val f = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                                scrubFraction = f
                                previousOpenSet = openAt(f)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val f = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                                scrubFraction = f
                                val current = openAt(f)
                                val previous = previousOpenSet
                                if (previous != null && current != previous) {
                                    // Crossed an open/close boundary.
                                    haptics.performHapticFeedback(
                                        HapticFeedbackType.TextHandleMove,
                                    )
                                }
                                previousOpenSet = current
                            },
                            onDragEnd = {
                                // Keep the preview pinned until "Now" is tapped.
                            },
                            onDragCancel = {
                                scrubFraction = null
                                previousOpenSet = null
                            },
                        )
                    },
            ) {
                // Track background per session row.
                val background = Color.White.copy(alpha = 0.06f)
                SessionId.values().forEachIndexed { index, sessionId ->
                    val top = index * (rowHeightPx + rowGapPx)
                    drawRoundRect(
                        color = background,
                        topLeft = Offset(0f, top),
                        size = Size(trackWidthPx, rowHeightPx),
                        cornerRadius = CornerRadius(rowHeightPx / 2f, rowHeightPx / 2f),
                    )
                    val color = SessionPalette.color(sessionId)
                    segments.filter { it.sessionId == sessionId }.forEach { segment ->
                        val left = segment.startFraction * trackWidthPx
                        val width = segment.sweepFraction() * trackWidthPx
                        if (width > 0f) {
                            drawRoundRect(
                                color = color.copy(alpha = 0.85f),
                                topLeft = Offset(left, top),
                                size = Size(width, rowHeightPx),
                                cornerRadius = CornerRadius(rowHeightPx / 2f, rowHeightPx / 2f),
                            )
                        }
                        // Overlap brightening.
                        overlapRangesOf(segment, segments).forEach { (start, end) ->
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.35f),
                                topLeft = Offset(start * trackWidthPx, top),
                                size = Size((end - start) * trackWidthPx, rowHeightPx),
                                cornerRadius = CornerRadius(rowHeightPx / 2f, rowHeightPx / 2f),
                            )
                        }
                    }
                }

                // Hour ticks at 00/06/12/18.
                listOf(0f, 0.25f, 0.5f, 0.75f).forEach { fraction ->
                    drawLine(
                        color = Color.White.copy(alpha = 0.18f),
                        start = Offset(fraction * trackWidthPx, -2f),
                        end = Offset(fraction * trackWidthPx, heightPx + 2f),
                        strokeWidth = 1f,
                    )
                }

                // Now marker (white) and preview/scrub marker (amber-ish via primary).
                val nowX = nowFraction * trackWidthPx
                drawLine(
                    color = Color.White.copy(alpha = 0.85f),
                    start = Offset(nowX, -4f),
                    end = Offset(nowX, heightPx + 4f),
                    strokeWidth = 2f,
                )
                if (isPreview) {
                    val x = previewFraction * trackWidthPx
                    drawLine(
                        color = Color(0xFFF59E0B),
                        start = Offset(x, -6f),
                        end = Offset(x, heightPx + 6f),
                        strokeWidth = 3f,
                    )
                    drawCircle(
                        color = Color(0xFFF59E0B),
                        radius = 6f,
                        center = Offset(x, heightPx / 2f),
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().widthIn(max = 400.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        // Legend in dial order.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SessionId.values().forEach { id ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.height(8.dp).widthIn(min = 8.dp, max = 8.dp)) {
                        drawCircle(SessionPalette.color(id), radius = size.minDimension / 2f)
                    }
                    Spacer(Modifier.widthIn(min = 4.dp, max = 4.dp))
                    Text(
                        text = SessionPalette.abbreviation(id),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun SessionDefaultsName(id: SessionId): String =
    com.ledgerline.app.domain.session.SessionDefaults.schedule(id).displayName
