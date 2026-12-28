package com.ledgerline.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.SessionStatus
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Stable per-session colors shared by the dial, timeline, cards and strip. */
object SessionPalette {

    fun color(sessionId: SessionId): Color = when (sessionId) {
        SessionId.SYDNEY -> Color(0xFF38BDF8)
        SessionId.TOKYO -> Color(0xFFA78BFA)
        SessionId.LONDON -> Color(0xFF2DD4BF)
        SessionId.NEW_YORK -> Color(0xFFF59E0B)
    }

    fun abbreviation(sessionId: SessionId): String = when (sessionId) {
        SessionId.SYDNEY -> "SYD"
        SessionId.TOKYO -> "TYO"
        SessionId.LONDON -> "LON"
        SessionId.NEW_YORK -> "NYC"
    }
}

private val stripTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

/**
 * Compact live session strip for the Today screen: one segment per session
 * with an open/closed dot. Tapping opens the full Session Tracker.
 */
@Composable
fun SessionStrip(
    statuses: List<SessionStatus>,
    zone: ZoneId,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (statuses.isEmpty()) return
    val description = buildString {
        append("Market sessions. ")
        append(statuses.joinToString(", ") { status ->
            "${status.schedule.displayName} ${if (status.isOpen) "open" else "closed"}"
        })
        append(". Tap to open the session tracker.")
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            statuses.forEach { status ->
                val color = SessionPalette.color(status.schedule.id)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (status.isOpen) color
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = SessionPalette.abbreviation(status.schedule.id),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = if (status.isOpen) {
                            "Open"
                        } else {
                            status.nextInstance?.let { next ->
                                "Opens ${next.open.atZone(zone).format(stripTimeFormat)}"
                            } ?: "Closed"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (status.isOpen) {
                            color
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
