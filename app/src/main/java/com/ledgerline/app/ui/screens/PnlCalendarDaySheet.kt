package com.ledgerline.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledgerline.app.domain.calendar.CalendarDayResult
import com.ledgerline.app.domain.calendar.CalendarExitSlice
import com.ledgerline.app.domain.calendar.PnlCalendarFormat
import com.ledgerline.app.ui.theme.LedgerlineThemeExtras
import com.ledgerline.app.ui.theme.tabular
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sheetDateFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US)
private val sheetTimeFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.US)

private val MC = MathContext.DECIMAL128

/**
 * Day detail for the P&L calendar: day P&L in the active unit, win/loss
 * counts, intraday cumulative line, markers (pre-market checklist + manually
 * flagged high-impact news), the daily note, and the day's trades (tap
 * opens trade detail).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PnlCalendarDaySheet(
    date: LocalDate,
    day: CalendarDayResult?,
    markers: CalendarDayMarkers?,
    zone: ZoneId,
    viewMode: PnlCalendarViewMode,
    hideAmounts: Boolean,
    currencySymbol: String,
    onHighImpactNewsChange: (Boolean) -> Unit,
    onOpenTrade: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val checklistDone = markers?.checklistDone == true
    val checklistTotal = markers?.checklistTotal ?: 0
    val checklistDoneCount = markers?.checklistDoneCount ?: 0
    val noteText = markers?.note.orEmpty()
    val newsFlagged = markers?.highImpactNews == true

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(
                text = date.format(sheetDateFormat),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (day == null) {
                        "No exits this day"
                    } else {
                        val tradesWord = if (day.tradeCount == 1) "trade" else "trades"
                        buildString {
                            append("${day.tradeCount} $tradesWord · ${day.wins}W ${day.losses}L")
                            if (day.breakevens > 0) append(" · ${day.breakevens} flat")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (hideAmounts) "•••" else sheetDayValue(day, viewMode, currencySymbol),
                    style = MaterialTheme.typography.titleLarge.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = when {
                        day == null || hideAmounts -> MaterialTheme.colorScheme.onSurface
                        day.netPnl > BigDecimal.ZERO -> semantics.profit
                        day.netPnl < BigDecimal.ZERO -> semantics.loss
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Spacer(Modifier.height(16.dp))

            // ---- Markers ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (checklistDone) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.RadioButtonUnchecked
                    },
                    contentDescription = null,
                    tint = if (checklistDone) {
                        semantics.profit
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        checklistTotal == 0 -> "No pre-market checklist recorded"
                        checklistDone -> "Pre-market checklist done ($checklistDoneCount/$checklistTotal)"
                        else -> "Pre-market checklist $checklistDoneCount/$checklistTotal done"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = semantics.warning,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("High-impact news day", style = MaterialTheme.typography.bodyMedium)
                }
                Switch(
                    checked = newsFlagged,
                    onCheckedChange = onHighImpactNewsChange,
                )
            }

            // ---- Checklist items (read-only recap) ----
            val items = markers?.checklistItems.orEmpty()
            if (items.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                items.forEach { (text, done) ->
                    Row(
                        modifier = Modifier.padding(start = 26.dp, top = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (done) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.RadioButtonUnchecked
                            },
                            contentDescription = null,
                            tint = if (done) {
                                semantics.profit
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (done) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }

            // ---- Daily note ----
            if (noteText.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Daily note",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(text = noteText, style = MaterialTheme.typography.bodyMedium)
            }

            // ---- Intraday cumulative line ----
            if (day != null && day.slices.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Cumulative through the day",
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(8.dp))
                IntradayCumulativeChart(
                    day = day,
                    viewMode = viewMode,
                    hideAmounts = hideAmounts,
                    currencySymbol = currencySymbol,
                )
            }

            // ---- Trades ----
            if (day != null && day.slices.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("Trades", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))

                val tradeGroups = day.slices.groupBy { it.tradeId }.values.toList()
                tradeGroups.forEachIndexed { index, slices ->
                    TradeSliceRow(
                        slices = slices,
                        day = day,
                        zone = zone,
                        viewMode = viewMode,
                        hideAmounts = hideAmounts,
                        currencySymbol = currencySymbol,
                        onClick = { onOpenTrade(slices.first().tradeId) },
                    )
                    if (index < tradeGroups.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            } else {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Trades appear here on the day each exit closes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

private fun sheetDayValue(
    day: CalendarDayResult?,
    viewMode: PnlCalendarViewMode,
    currencySymbol: String,
): String {
    if (day == null) return "—"
    return when (viewMode) {
        PnlCalendarViewMode.MONEY -> PnlCalendarFormat.fullMoney(day.netPnl, currencySymbol)
        PnlCalendarViewMode.R -> PnlCalendarFormat.rMultiple(day.netR)
        PnlCalendarViewMode.PERCENT -> PnlCalendarFormat.percent(day.percentOfDayStartBalance)
    }
}

@Composable
private fun TradeSliceRow(
    slices: List<CalendarExitSlice>,
    day: CalendarDayResult,
    zone: ZoneId,
    viewMode: PnlCalendarViewMode,
    hideAmounts: Boolean,
    currencySymbol: String,
    onClick: () -> Unit,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val first = slices.first()
    val portionPnl = slices.fold(BigDecimal.ZERO) { acc, slice -> acc.add(slice.netPnl, MC) }

    val (valueText, signed) = when (viewMode) {
        PnlCalendarViewMode.MONEY -> {
            val text = if (hideAmounts) "•••" else PnlCalendarFormat.fullMoney(portionPnl, currencySymbol)
            text to portionPnl
        }
        PnlCalendarViewMode.R -> {
            val defined = slices.mapNotNull { it.rMultiple }
            val sum = if (defined.isEmpty()) null else defined.fold(BigDecimal.ZERO, BigDecimal::add)
            val text = if (hideAmounts) "•••" else PnlCalendarFormat.rMultiple(sum)
            text to (sum ?: BigDecimal.ZERO)
        }
        PnlCalendarViewMode.PERCENT -> {
            val percent = if (day.dayStartBalance > BigDecimal.ZERO) {
                portionPnl.multiply(BigDecimal.valueOf(100), MC)
                    .divide(day.dayStartBalance, MC)
                    .setScale(2, RoundingMode.HALF_UP)
            } else {
                null
            }
            val text = if (hideAmounts) "•••" else PnlCalendarFormat.percent(percent)
            text to (percent ?: BigDecimal.ZERO)
        }
    }

    val directionLabel = first.direction.name.lowercase(Locale.US)
        .replaceFirstChar { it.uppercase(Locale.US) }
    val exitsWord = if (slices.size == 1) "exit" else "exits"
    val timesText = slices
        .map { it.executedAt.atZone(zone).format(sheetTimeFormat) }
        .distinct()
        .joinToString(", ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = first.symbol,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "$directionLabel · ${slices.size} $exitsWord · $timesText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelLarge.tabular(),
            fontWeight = FontWeight.Bold,
            color = when {
                hideAmounts -> MaterialTheme.colorScheme.onSurfaceVariant
                signed > BigDecimal.ZERO -> semantics.profit
                signed < BigDecimal.ZERO -> semantics.loss
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Cumulative realized P&L through the day in the active unit. X is exit
 * order (evenly spaced); a zero baseline point is prepended. In R mode only
 * slices with a defined stop contribute.
 */
@Composable
private fun IntradayCumulativeChart(
    day: CalendarDayResult,
    viewMode: PnlCalendarViewMode,
    hideAmounts: Boolean,
    currencySymbol: String,
) {
    val points = remember(day, viewMode) {
        val cumulative = mutableListOf<BigDecimal>()
        var running = BigDecimal.ZERO
        day.slices.forEach { slice ->
            val value = when (viewMode) {
                PnlCalendarViewMode.MONEY -> slice.netPnl
                PnlCalendarViewMode.R -> slice.rMultiple
                PnlCalendarViewMode.PERCENT -> slice.netPnl
            } ?: return@forEach
            running = running.add(value, MC)
            cumulative += running
        }
        if (viewMode == PnlCalendarViewMode.PERCENT && day.dayStartBalance > BigDecimal.ZERO) {
            cumulative.map { cumulativePnl ->
                cumulativePnl.multiply(BigDecimal.valueOf(100), MC)
                    .divide(day.dayStartBalance, MC)
                    .setScale(2, RoundingMode.HALF_UP)
            }
        } else {
            cumulative
        }
    }
    if (points.isEmpty()) return

    fun formatValue(value: BigDecimal): String = when (viewMode) {
        PnlCalendarViewMode.MONEY -> PnlCalendarFormat.fullMoney(value, currencySymbol)
        PnlCalendarViewMode.R -> PnlCalendarFormat.rMultiple(value)
        PnlCalendarViewMode.PERCENT -> PnlCalendarFormat.percent(value)
    }

    val allValues = listOf(BigDecimal.ZERO) + points
    val rawMin = allValues.minOrNull() ?: BigDecimal.ZERO
    val rawMax = allValues.maxOrNull() ?: BigDecimal.ZERO
    val range = rawMax.subtract(rawMin, MC)
    val pad = if (range.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ONE else range.multiply(bd("0.08"), MC)
    val minValue = rawMin.subtract(pad, MC)
    val maxValue = rawMax.add(pad, MC)

    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val endValue = points.last()

    Column {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .semantics {
                    contentDescription = if (hideAmounts) {
                        "Intraday cumulative P&L chart, amounts hidden"
                    } else {
                        "Intraday cumulative chart ending at ${formatValue(endValue)}"
                    }
                },
        ) {
            fun xFor(index: Int): Float =
                if (allValues.size == 1) size.width / 2f
                else size.width * index / (allValues.size - 1).toFloat()
            fun yFor(value: BigDecimal): Float {
                val fraction = value.subtract(minValue, MC)
                    .divide(maxValue.subtract(minValue, MC), MC)
                    .toFloat()
                return size.height * (1f - fraction)
            }

            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            listOf(rawMin, BigDecimal.ZERO, rawMax).distinct().forEach { level ->
                if (level >= minValue && level <= maxValue) {
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, yFor(level)),
                        end = Offset(size.width, yFor(level)),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dash,
                    )
                }
            }

            val path = Path()
            allValues.forEachIndexed { index, value ->
                val x = xFor(index)
                val y = yFor(value)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(lineColor, radius = 3.5.dp.toPx(), center = Offset(xFor(allValues.lastIndex), yFor(endValue)))
        }

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (hideAmounts) "Low •••" else "Low ${formatValue(rawMin)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (hideAmounts) "High •••" else "High ${formatValue(rawMax)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun bd(value: String): BigDecimal = BigDecimal(value)
