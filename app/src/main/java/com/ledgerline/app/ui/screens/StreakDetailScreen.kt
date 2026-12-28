package com.ledgerline.app.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Pending
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.R
import com.ledgerline.app.domain.streak.DayEvaluation
import com.ledgerline.app.domain.streak.DayFailure
import com.ledgerline.app.domain.streak.DayStatus
import com.ledgerline.app.ui.components.RULE_STREAK_SHARED_ELEMENT_KEY
import com.ledgerline.app.ui.components.RuleStreakCard
import com.ledgerline.app.ui.theme.LedgerlineThemeExtras
import com.ledgerline.app.ui.theme.tabular
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun StreakDetailScreen(
    onBack: () -> Unit,
    onOpenTrade: (Long) -> Unit,
    animationsEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: StreakDetailViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    var selectedDate by remember { mutableStateOf(LocalDate.now(zone)) }

    val sharedModifier = with(sharedTransitionScope) {
        Modifier.sharedElement(
            state = rememberSharedContentState(key = RULE_STREAK_SHARED_ELEMENT_KEY),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = BoundsTransform { _, _ ->
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                )
            },
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Rule streaks", style = MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RuleStreakCard(
                    currentStreak = state.currentStreak,
                    bestStreak = state.bestStreak,
                    todayStatus = state.daysByDate[state.today]?.status ?: DayStatus.IN_PROGRESS,
                    animationsEnabled = animationsEnabled,
                    modifier = sharedModifier,
                )

                StreakCalendarCard(
                    visibleMonth = state.visibleMonth,
                    today = state.today,
                    daysByDate = state.daysByDate,
                    selectedDate = selectedDate,
                    onPreviousMonth = viewModel::previousMonth,
                    onNextMonth = viewModel::nextMonth,
                    onSelectDate = { selectedDate = it },
                )

                val selected = state.daysByDate[selectedDate]
                SelectedDayCard(
                    date = selectedDate,
                    evaluation = selected,
                    onOpenTrade = onOpenTrade,
                )

                state.mostBrokenRule?.let { stat ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Most frequently broken rule",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "“${stat.rule}”",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Failed ${stat.occurrences}× across ${stat.tradeCount} trade(s).",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun StreakCalendarCard(
    visibleMonth: YearMonth,
    today: LocalDate,
    daysByDate: Map<LocalDate, DayEvaluation>,
    selectedDate: LocalDate,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val monthTitle = remember(visibleMonth) {
        visibleMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
    }
    val firstDay = visibleMonth.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1 // Monday = 1
    val monthDays = (1..visibleMonth.lengthOfMonth()).map { visibleMonth.atDay(it) }
    val cells: List<LocalDate?> = List(leadingBlanks) { null } + monthDays

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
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
                IconButton(onClick = onPreviousMonth) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month")
                }
                Text(
                    text = monthTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(
                    onClick = onNextMonth,
                    enabled = visibleMonth.isBefore(YearMonth.from(today)),
                ) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month")
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            cells.chunked(7).forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    week.forEach { date ->
                        if (date == null) {
                            Box(modifier = Modifier.weight(1f).aspectRatio(0.85f))
                        } else {
                            val evaluation = daysByDate[date]
                            val isFuture = date.isAfter(today)
                            val isSelected = date == selectedDate
                            CalendarDayCell(
                                date = date,
                                evaluation = evaluation,
                                isFuture = isFuture,
                                isSelected = isSelected,
                                onClick = { if (!isFuture) onSelectDate(date) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    repeat(7 - week.size) {
                        Box(modifier = Modifier.weight(1f).aspectRatio(0.85f))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LegendItem(Icons.Rounded.CheckCircle, semantics.profit, "Clean")
                LegendItem(Icons.Rounded.Cancel, MaterialTheme.colorScheme.error, "Broken")
                LegendItem(
                    Icons.Rounded.RemoveCircle,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    "Neutral",
                )
                LegendItem(
                    Icons.Rounded.Help,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    "Not rated",
                )
            }
        }
    }
}

@Composable
private fun LegendItem(icon: ImageVector, tint: Color, label: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    evaluation: DayEvaluation?,
    isFuture: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val status = evaluation?.status

    val (background, icon, tint, statusLabel) = when {
        isFuture -> CalendarCellStyle(
            MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
            null,
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            "future day",
        )
        status == DayStatus.CLEAN -> CalendarCellStyle(
            semantics.profit.copy(alpha = 0.22f),
            Icons.Rounded.CheckCircle,
            semantics.profit,
            "clean day",
        )
        status == DayStatus.BROKEN -> CalendarCellStyle(
            semantics.loss.copy(alpha = 0.22f),
            Icons.Rounded.Cancel,
            MaterialTheme.colorScheme.error,
            "broken day",
        )
        status == DayStatus.NOT_RATED -> CalendarCellStyle(
            Color.Transparent,
            Icons.Rounded.Help,
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            "not rated day",
        )
        status == DayStatus.IN_PROGRESS -> CalendarCellStyle(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            Icons.Rounded.Pending,
            MaterialTheme.colorScheme.primary,
            "today, in progress",
        )
        else -> CalendarCellStyle(
            Color.Transparent,
            Icons.Rounded.RemoveCircle,
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            "neutral day, no trades",
        )
    }

    val dayDescription = "${
        date.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))
    }, $statusLabel"

    var cellModifier = modifier
        .aspectRatio(0.85f)
        .clip(MaterialTheme.shapes.extraSmall)
        .background(background)
        .semantics { contentDescription = dayDescription }
    if (!isFuture) {
        cellModifier = cellModifier.clickable(onClick = onClick)
    }
    if (isSelected) {
        cellModifier = cellModifier.border(
            width = 2.dp,
            color = MaterialTheme.colorScheme.onSurface,
            shape = MaterialTheme.shapes.extraSmall,
        )
    }

    Column(
        modifier = cellModifier.padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = date.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = if (isFuture) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

private data class CalendarCellStyle(
    val background: Color,
    val icon: ImageVector?,
    val tint: Color,
    val statusLabel: String,
)

@Composable
private fun SelectedDayCard(
    date: LocalDate,
    evaluation: DayEvaluation?,
    onOpenTrade: (Long) -> Unit,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val title = remember(date) {
        date.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))
    }
    val status = evaluation?.status ?: DayStatus.NEUTRAL

    val (icon, tint, headline) = when (status) {
        DayStatus.CLEAN -> Triple(
            Icons.Rounded.CheckCircle, semantics.profit, "Clean day",
        )
        DayStatus.BROKEN -> Triple(
            Icons.Rounded.Cancel, MaterialTheme.colorScheme.error, "Broken day",
        )
        DayStatus.IN_PROGRESS -> Triple(
            Icons.Rounded.Pending, MaterialTheme.colorScheme.primary, "In progress",
        )
        DayStatus.NOT_RATED -> Triple(
            Icons.Rounded.Help, MaterialTheme.colorScheme.onSurfaceVariant, "Not rated",
        )
        DayStatus.NEUTRAL -> Triple(
            Icons.Rounded.RemoveCircle, MaterialTheme.colorScheme.onSurfaceVariant, "Neutral day",
        )
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.labelLarge,
                        color = tint,
                    )
                }
            }

            when (status) {
                DayStatus.CLEAN -> Text(
                    text = "Every rule followed, loss limit respected, review completed. A losing day like this still counts here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DayStatus.NEUTRAL -> Text(
                    text = "No trades opened — neutral. The streak is unchanged.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DayStatus.NOT_RATED -> Text(
                    text = "These trades were logged before Rule Streaks and aren't rated. Edit and re-save a trade to rate it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DayStatus.IN_PROGRESS -> Text(
                    text = "Today settles when you save your daily review on the Today screen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DayStatus.BROKEN -> Unit
            }

            evaluation?.failures?.forEach { failure ->
                FailureRow(failure = failure, onOpenTrade = onOpenTrade)
            }
        }
    }
}

@Composable
private fun FailureRow(
    failure: DayFailure,
    onOpenTrade: (Long) -> Unit,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val (icon, tint, text, tradeId) = when (failure) {
        is DayFailure.NoSetup -> FailurePresentation(
            Icons.Rounded.Block,
            MaterialTheme.colorScheme.error,
            "${failure.symbol} — no setup assigned",
            failure.tradeId,
        )
        is DayFailure.RuleFailed -> FailurePresentation(
            Icons.Rounded.Cancel,
            MaterialTheme.colorScheme.error,
            "${failure.symbol} — rule broken: “${failure.rule}”",
            failure.tradeId,
        )
        is DayFailure.OpenedAfterLossLimit -> FailurePresentation(
            Icons.Rounded.WarningAmber,
            semantics.warning,
            "${failure.symbol} — opened after the daily loss limit was hit",
            failure.tradeId,
        )
        DayFailure.MissingReview -> FailurePresentation(
            Icons.Rounded.Edit,
            MaterialTheme.colorScheme.error,
            "Daily review wasn't completed",
            null,
        )
    }

    var rowModifier = Modifier.fillMaxWidth()
    if (tradeId != null) {
        rowModifier = rowModifier.clickable { onOpenTrade(tradeId) }
    }
    Row(
        modifier = rowModifier.padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private data class FailurePresentation(
    val icon: ImageVector,
    val tint: Color,
    val text: String,
    val tradeId: Long?,
)
