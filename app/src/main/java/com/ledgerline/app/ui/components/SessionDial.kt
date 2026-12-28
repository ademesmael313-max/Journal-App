package com.ledgerline.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerline.app.domain.session.DialSegment
import com.ledgerline.app.domain.session.SessionDefaults
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.SessionStatus
import com.ledgerline.app.domain.session.SessionTransition
import com.ledgerline.app.domain.session.TransitionKind
import com.ledgerline.app.domain.session.overlapRangesOf
import com.ledgerline.app.ui.theme.tabular
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dialTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

/** Shared-element key for the Today strip → dial container transform. */
const val SESSION_STRIP_SHARED_ELEMENT_KEY = "session-strip"

/**
 * Hero 24-hour dial: one ring per session in device local time, sweeping
 * "now" hand, highlighted overlaps. The center shows the time, the active
 * (or next) session, and a live countdown to the next boundary.
 *
 * Motion: arcs draw in on entry; open arcs breathe with a soft alpha pulse;
 * a light sweep travels the overlap arcs; the hand sweeps between ticks.
 * All of it is skipped when [animationsEnabled] is false (the system
 * "remove animations" setting). The 1-second tick that drives the hand and
 * countdown lives *inside* this composable, so only the dial subtree ever
 * recomposes per second — the rest of the screen is untouched, and the
 * effect cancels automatically when the dial leaves composition.
 */
@Composable
fun SessionDial(
    segments: List<DialSegment>,
    statuses: List<SessionStatus>,
    openNow: List<SessionId>,
    nextBoundary: SessionTransition?,
    now: Instant,
    zone: ZoneId,
    animationsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    // Local 1s ticker (starts from the ViewModel-supplied instant, so the
    // first frame is already correct), cancelled when off-screen.
    var liveNow by remember(now) { mutableStateOf(now) }
    LaunchedEffect(now) {
        liveNow = now
        while (true) {
            delay(1_000L)
            liveNow = Instant.now()
        }
    }

    val primaryStatus = statuses.firstOrNull { it.isOpen }
    val centerTitle = primaryStatus?.schedule?.displayName
        ?: nextBoundary?.let { "${SessionDefaults.schedule(it.sessionId).displayName} opens next" }
        ?: "Markets closed"

    // Entry draw-in: 0 -> 1 sweeps every arc's sweep angle.
    val entryProgress = remember { Animatable(0f) }
    LaunchedEffect(animationsEnabled) {
        if (animationsEnabled) {
            entryProgress.animateTo(1f, tween(1200, easing = FastOutSlowInEasing))
        } else {
            entryProgress.snapTo(1f)
        }
    }

    // Breathing glow for open rings (static alpha when animations are off).
    val breathe = rememberInfiniteTransition(label = "session-breathe")
    val breatheAlpha by breathe.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (animationsEnabled) 1600 else 1),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breatheAlpha",
    )
    val openAlpha = if (animationsEnabled) breatheAlpha else 1f

    // One sweep cycle per 30s for the overlap highlight.
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(animationsEnabled) {
        if (animationsEnabled) {
            while (true) {
                sweep.snapTo(0f)
                sweep.animateTo(1f, tween(30_000))
            }
        }
    }

    // "Now" hand fraction, ticking once per second locally.
    var handFraction by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(liveNow, animationsEnabled) {
        val local = liveNow.atZone(zone)
        val target =
            (local.hour * 3600 + local.minute * 60 + local.second) / 86_400f
        if (!animationsEnabled || handFraction == 0f) {
            handFraction = target
        } else {
            // Wrapped midnight: shortest-path correction so the hand goes
            // forward (through 0) instead of sweeping backwards all day.
            val from = handFraction
            val to = if (target < from - 0.5f) target + 1f else target
            val anim = Animatable(from)
            anim.animateTo(to, tween(500))
            handFraction = anim.value % 1f
        }
    }

    val semanticsDescription = buildString {
        append("24 hour session dial. ")
        if (statuses.isEmpty()) {
            append("No session data.")
        } else {
            append(statuses.joinToString(", ") { status ->
                if (status.isOpen) {
                    "${status.schedule.displayName} open"
                } else {
                    val nextOpen = status.nextInstance?.open?.atZone(zone)
                        ?.format(dialTimeFormat) ?: "later"
                    "Next ${status.schedule.displayName} opens $nextOpen"
                }
            })
            append(".")
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .aspectRatio(1f)
            .semantics(mergeDescendants = true) { contentDescription = semanticsDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val maxRadius = minOf(size.width, size.height) / 2f
            val ringWidth = maxRadius * 0.055f
            val gap = ringWidth * 0.45f
            val outerRadius = maxRadius - ringWidth * 0.5f

            // Faint full-day guide circle.
            drawCircle(
                color = Color.White.copy(alpha = 0.05f),
                radius = outerRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 1f),
            )

            val bySession = segments.groupBy { it.sessionId }
            val present = SessionId.values().filter { !bySession[it].isNullOrEmpty() }

            // Base rings: one per session present on this device day.
            present.forEachIndexed { ringIndex, sessionId ->
                val radius = outerRadius - ringIndex * (ringWidth + gap)
                val baseColor = SessionPalette.color(sessionId)
                val isOpen = sessionId in openNow
                val alpha = if (isOpen) openAlpha else 0.42f
                bySession.getValue(sessionId).forEach { segment ->
                    drawArc(
                        color = baseColor.copy(alpha = alpha),
                        startAngle = segment.startFraction * 360f - 90f,
                        sweepAngle = segment.sweepFraction() * 360f * entryProgress.value,
                        useCenter = false,
                        topLeft = Offset(cx - radius, cy - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = ringWidth, cap = StrokeCap.Butt),
                    )
                }
            }

            // Overlap highlights: brighter sub-arcs where two sessions run
            // at once, with a gentle light sweep travelling along them.
            if (openNow.size >= 2) {
                val sweepStart = sweep.value * 360f - 90f
                present.forEachIndexed { ringIndex, sessionId ->
                    val radius = outerRadius - ringIndex * (ringWidth + gap)
                    bySession.getValue(sessionId).forEach { segment ->
                        overlapRangesOf(segment, segments).forEach { (start, end) ->
                            val startAngle = start * 360f - 90f
                            val sweepAngle = (end - start) * 360f * entryProgress.value
                            if (sweepAngle > 0f) {
                                rotate(degrees = sweepStart - startAngle, pivot = Offset(cx, cy)) {
                                    drawArc(
                                        brush = Brush.sweepGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                Color.White.copy(alpha = 0.28f * entryProgress.value),
                                                Color.Transparent,
                                            ),
                                            center = Offset(cx, cy),
                                        ),
                                        startAngle = startAngle,
                                        sweepAngle = sweepAngle,
                                        useCenter = false,
                                        topLeft = Offset(cx - radius, cy - radius),
                                        size = Size(radius * 2f, radius * 2f),
                                        style = Stroke(width = ringWidth * 1.35f, cap = StrokeCap.Butt),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // "Now" hand.
            val handAngle = handFraction * 360f - 90f
            val radians = Math.toRadians(handAngle.toDouble())
            val handLength = outerRadius + ringWidth
            drawLine(
                color = Color.White.copy(alpha = 0.9f),
                start = Offset(cx, cy),
                end = Offset(
                    x = cx + (handLength * kotlin.math.cos(radians)).toFloat(),
                    y = cy + (handLength * kotlin.math.sin(radians)).toFloat(),
                ),
                strokeWidth = 2.5f,
                cap = StrokeCap.Round,
            )
            drawCircle(color = Color.White, radius = 4f, center = Offset(cx, cy))
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = liveNow.atZone(zone).format(dialTimeFormat),
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
            )
            Text(text = centerTitle, style = MaterialTheme.typography.titleMedium)
            CountdownText(
                statuses = statuses,
                nextBoundary = nextBoundary,
                now = liveNow,
            )
        }
    }
}

@Composable
private fun CountdownText(
    statuses: List<SessionStatus>,
    nextBoundary: SessionTransition?,
    now: Instant,
) {
    val primary = statuses.firstOrNull { it.isOpen }
    val (label, at) = when {
        primary != null -> "Closes in" to primary.nextClose
        nextBoundary != null -> {
            val kindLabel =
                if (nextBoundary.kind == TransitionKind.OPEN) "Opens in" else "Closes in"
            kindLabel to nextBoundary.at
        }
        else -> "Closed" to null
    }
    val countdown = at?.let { formatCountdown(Duration.between(now, it)) } ?: "--:--"

    Text(
        text = if (label == "Closed") label else "$label $countdown",
        style = MaterialTheme.typography.bodyLarge.tabular(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal fun formatCountdown(duration: Duration): String {
    val totalSeconds = duration.seconds.coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
