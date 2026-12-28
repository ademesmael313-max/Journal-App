package com.ledgerline.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerline.app.domain.calendar.PnlCalendarFormat
import com.ledgerline.app.domain.session.SessionId
import com.ledgerline.app.domain.session.SessionSchedule
import com.ledgerline.app.domain.session.SessionStatRow
import com.ledgerline.app.domain.session.SessionStatus
import com.ledgerline.app.domain.session.SessionTransition
import com.ledgerline.app.domain.session.TransitionKind
import com.ledgerline.app.ui.theme.tabular
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val cardTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

/** "2h 14m" / "45m" / "3d 2h" style remaining-time label. */
fun formatRemaining(duration: Duration): String {
    val totalMinutes = (duration.seconds / 60).coerceAtLeast(0)
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes % (24 * 60)) / 60
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}

fun formatLocalTime(instant: Instant, zone: ZoneId): String =
    instant.atZone(zone).format(cardTimeFormat)

/** Shared-element key for a session card → detail morph. */
fun sessionCardSharedElementKey(sessionId: SessionId): String = "session-card-${sessionId.name}"

/**
 * One session card on the tracker: current status, the city's local time,
 * today's hours in device time, progress, time remaining, and the
 * session's performance so far. Tapping expands into the detail screen.
 */
@Composable
fun SessionCard(
    status: SessionStatus,
    stat: SessionStatRow?,
    currencySymbol: String,
    now: Instant,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val schedule = status.schedule
    val color = SessionPalette.color(schedule.id)
    val zone = ZoneId.systemDefault()

    // Today's window in device time (may differ from the city wall times).
    val todayInstance = status.currentInstance ?: status.nextInstance

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (status.isOpen) color else MaterialTheme.colorScheme.outlineVariant),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = schedule.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = SessionPalette.abbreviation(schedule.id),
                        style = MaterialTheme.typography.labelMedium,
                        color = color,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = if (status.isOpen) "Open now" else "Closed",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (status.isOpen) color else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${schedule.zone.id} ${formatLocalTime(now, schedule.zone)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                todayInstance?.let { instance ->
                    Text(
                        text = "${formatLocalTime(instance.open, zone)}–${formatLocalTime(instance.close, zone)} your time",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            LinearProgressIndicator(
                progress = { status.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = color,
                trackColor = MaterialTheme.colorScheme.surface,
            )

            val remainingText = when {
                status.isOpen && status.nextClose != null ->
                    "Closes in ${formatRemaining(Duration.between(now, status.nextClose))}"
                status.nextInstance != null ->
                    "Opens in ${formatRemaining(Duration.between(now, status.nextInstance.open))}" +
                        " · ${formatLocalTime(status.nextInstance.open, zone)}"
                else -> "Closed"
            }
            Text(
                text = remainingText,
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (stat != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${stat.trades} trades · ${PnlCalendarFormat.percent(stat.winRatePercent)} win",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PnlValueText(
                        amount = stat.netPnl,
                        currencySymbol = currencySymbol,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Text(
                    text = "Avg ${PnlCalendarFormat.rMultiple(stat.averageR)}",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * "Performance by session" section for the tracker: one row per session,
 * then exact overlap rows, outside-hours and untagged counts, with the
 * double-counting caption the spec requires.
 */
@Composable
fun SessionStatsSection(
    perSession: Map<SessionId, SessionStatRow>,
    overlaps: List<SessionStatRow>,
    outsideHours: SessionStatRow?,
    untaggedTrades: Int,
    accountName: String,
    currencySymbol: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Performance by session",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (accountName.isNotBlank()) {
            Text(
                text = accountName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SessionId.values().forEach { id ->
            val row = perSession[id]
            if (row != null) {
                SessionStatLine(
                    title = com.ledgerline.app.domain.session.SessionDefaults.schedule(id).displayName,
                    color = SessionPalette.color(id),
                    row = row,
                    currencySymbol = currencySymbol,
                )
            }
        }
        if (overlaps.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Overlaps",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            overlaps.forEach { row ->
                val title = row.sessions.joinToString(" + ") { id ->
                    com.ledgerline.app.domain.session.SessionDefaults.schedule(id).displayName
                }
                SessionStatLine(
                    title = title,
                    color = Color.White.copy(alpha = 0.75f),
                    row = row,
                    currencySymbol = currencySymbol,
                )
            }
        }
        outsideHours?.let { row ->
            SessionStatLine(
                title = "Outside session hours",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                row = row,
                currencySymbol = currencySymbol,
            )
        }
        if (untaggedTrades > 0) {
            Text(
                text = "$untaggedTrades trade(s) could not be tagged (no entry time).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = "Trades are tagged by entry time. A trade entered while two " +
                "sessions overlap counts in both sessions, so session totals " +
                "add up to more than your overall P&L.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SessionStatLine(
    title: String,
    color: Color,
    row: SessionStatRow,
    currencySymbol: String,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(text = title, style = MaterialTheme.typography.titleSmall)
                }
                PnlValueText(
                    amount = row.netPnl,
                    currencySymbol = currencySymbol,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${row.trades} trades · ${row.wins} wins · " +
                    "${PnlCalendarFormat.percent(row.winRatePercent)} win rate · " +
                    "avg ${PnlCalendarFormat.rMultiple(row.averageR)}",
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Lead-time chip row for one alert (off / 5 / 15 / 30 / 60 minutes). */
@Composable
fun AlertLeadPicker(
    label: String,
    selectedMinutes: Int?,
    onSelected: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options: List<Int?> = listOf(null, 5, 15, 30, 60)
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                val selected = option == selectedMinutes
                FilterChip(
                    selected = selected,
                    onClick = { onSelected(option) },
                    label = {
                        Text(
                            text = if (option == null) "Off" else "${option}m",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                        )
                    },
                )
            }
        }
    }
}

/** Compact summary chip row used on detail headers (alert state at a glance). */
@Composable
fun AlertSummaryChip(text: String, modifier: Modifier = Modifier) {
    AssistChip(onClick = {}, label = { Text(text) }, modifier = modifier)
}

/**
 * Edit a session's open/close wall times (in the city's own zone). The
 * dialog only confirms valid ranges (open < close); invalid stored values
 * are sanitized by the caller before showing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionTimesDialog(
    schedule: SessionSchedule,
    onConfirm: (open: LocalTime, close: LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    var editingOpen by remember { mutableStateOf(true) }
    val openState = rememberTimePickerState(
        initialHour = schedule.openTime.hour,
        initialMinute = schedule.openTime.minute,
        is24Hour = true,
    )
    val closeState = rememberTimePickerState(
        initialHour = schedule.closeTime.hour,
        initialMinute = schedule.closeTime.minute,
        is24Hour = true,
    )

    fun toLocalTime(hour: Int, minute: Int): LocalTime = LocalTime.of(hour, minute)
    val openValue = toLocalTime(openState.hour, openState.minute)
    val closeValue = toLocalTime(closeState.hour, closeState.minute)
    val valid = openValue < closeValue

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${schedule.displayName} hours") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "City-local time (${schedule.zone.id}). Daylight saving is handled automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { editingOpen = true },
                        label = {
                            Text(
                                "Opens ${"%02d:%02d".format(openValue.hour, openValue.minute)}",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                            )
                        },
                        modifier = Modifier.border(
                            width = if (editingOpen) 2.dp else 0.dp,
                            color = if (editingOpen) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = MaterialTheme.shapes.small,
                        ),
                    )
                    AssistChip(
                        onClick = { editingOpen = false },
                        label = {
                            Text(
                                "Closes ${"%02d:%02d".format(closeValue.hour, closeValue.minute)}",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                            )
                        },
                        modifier = Modifier.border(
                            width = if (!editingOpen) 2.dp else 0.dp,
                            color = if (!editingOpen) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = MaterialTheme.shapes.small,
                        ),
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (editingOpen) {
                    TimePicker(state = openState)
                } else {
                    TimePicker(state = closeState)
                }
                if (!valid) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Opening time must be before closing time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onConfirm(openValue, closeValue) },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Single-value time dialog (quiet hours start/end). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SingleTimePickerDialog(
    title: String,
    initial: LocalTime,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = initial.hour,
        initialMinute = initial.minute,
        is24Hour = true,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            TimePicker(state = state)
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Small edit affordance used next to editable times. */
@Composable
fun EditTimeButton(onClick: () -> Unit, contentDescription: String) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Rounded.Edit,
            contentDescription = contentDescription,
        )
    }
}

/** Next-boundary label helper shared by tracker/detail headers. */
fun nextBoundaryLabel(transition: SessionTransition?, zone: ZoneId): String {
    if (transition == null) return "No upcoming session change"
    val name = com.ledgerline.app.domain.session.SessionDefaults.schedule(transition.sessionId).displayName
    val kind = if (transition.kind == TransitionKind.OPEN) "opens" else "closes"
    return "Next: $name $kind ${formatLocalTime(transition.at, zone)}"
}
