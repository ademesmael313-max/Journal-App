package com.ledgerline.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.domain.calendar.CalendarDayResult
import com.ledgerline.app.domain.calendar.CalendarWeek
import com.ledgerline.app.domain.calendar.PnlCalendarCalculator
import com.ledgerline.app.domain.calendar.PnlCalendarFormat
import com.ledgerline.app.domain.calendar.PnlCalendarMonth
import com.ledgerline.app.ui.components.PlaceholderScreenState
import com.ledgerline.app.ui.theme.LedgerlineThemeExtras
import com.ledgerline.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val CALENDAR_PAGE_COUNT = 2400
private const val CALENDAR_CENTER_PAGE = CALENDAR_PAGE_COUNT / 2

/** Orange ring marking today (matches the design mockup; visible on both themes). */
private val CalendarTodayRing = Color(0xFFF97316)

private val calendarMonthTitleFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val calendarDayLongFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.US)

/**
 * Full-screen P&L calendar: month grid of daily realized P&L (by exit day),
 * $ / R / % units, account selector, swipeable months, and a day-detail
 * bottom sheet. Opened from Insights.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PnlCalendarScreen(
    onBack: () -> Unit,
    onOpenTrade: (Long) -> Unit,
    animationsEnabled: Boolean,
    viewModel: PnlCalendarViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val zone = state.zone
    val baseMonth = remember(zone) { YearMonth.now(zone) }
    val pagerState = rememberPagerState(initialPage = CALENDAR_CENTER_PAGE) { CALENDAR_PAGE_COUNT }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    var selectedEpochDay by rememberSaveable { mutableLongStateOf(state.today.toEpochDay()) }
    var sheetDate by remember { mutableStateOf<LocalDate?>(null) }

    // Pager is the month source of truth while swiping; the settled page
    // syncs the ViewModel month (header title, sheet lookups).
    LaunchedEffect(pagerState, baseMonth) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            viewModel.goToMonth(baseMonth.plusMonths((page - CALENDAR_CENTER_PAGE).toLong()))
        }
    }

    fun scrollToPage(targetPage: Int) {
        val target = targetPage.coerceIn(0, CALENDAR_PAGE_COUNT - 1)
        scope.launch {
            if (animationsEnabled) {
                pagerState.animateScrollToPage(
                    page = target,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            } else {
                pagerState.scrollToPage(target)
            }
        }
    }

    // Day result for the bottom sheet, computed for the sheet date's month.
    val sheetDay = remember(sheetDate, state.trades, state.startingBalance, zone) {
        sheetDate?.let { date ->
            PnlCalendarCalculator.calculateMonth(
                trades = state.trades,
                startingBalance = state.startingBalance,
                month = YearMonth.from(date),
                zone = zone,
            ).days[date]
        }
    }
    val sheetMarkers = sheetDate?.let { state.markersByDate[it] }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("P&L calendar", style = MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
                navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.accounts.isEmpty() -> {
                PlaceholderScreenState(
                    icon = Icons.Outlined.DateRange,
                    title = "No accounts yet",
                    subtitle = "Add an account and log trades to see daily P&L here.",
                    modifier = Modifier.padding(24.dp),
                )
            }
            else -> {
                CalendarHeader(
                    state = state,
                    onPreviousMonth = { scrollToPage(pagerState.settledPage - 1) },
                    onNextMonth = { scrollToPage(pagerState.settledPage + 1) },
                    onSelectAccount = viewModel::selectAccount,
                    onToday = { scrollToPage(CALENDAR_CENTER_PAGE) },
                    onViewModeChange = viewModel::setViewMode,
                    onToggleHideAmounts = { viewModel.setHideAmounts(!state.hideAmounts) },
                )

                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) { page ->
                    val pageMonth = baseMonth.plusMonths((page - CALENDAR_CENTER_PAGE).toLong())
                    MonthPage(
                        month = pageMonth,
                        state = state,
                        selectedDate = LocalDate.ofEpochDay(selectedEpochDay),
                        animationsEnabled = animationsEnabled,
                        onDaySelected = { date ->
                            selectedEpochDay = date.toEpochDay()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDayOpen = { date -> sheetDate = date },
                    )
                }
            }
        }
    }

    val openSheetDate = sheetDate
    if (openSheetDate != null) {
        PnlCalendarDaySheet(
            date = openSheetDate,
            day = sheetDay,
            markers = sheetMarkers,
            zone = zone,
            viewMode = state.viewMode,
            hideAmounts = state.hideAmounts,
            currencySymbol = state.currencySymbol,
            onHighImpactNewsChange = { flagged ->
                viewModel.setHighImpactNews(openSheetDate, flagged)
            },
            onOpenTrade = { tradeId ->
                sheetDate = null
                onOpenTrade(tradeId)
            },
            onDismiss = { sheetDate = null },
        )
    }
}

// ---------------------------------------------------------------------------
// Header: arrows + month title + account selector, then Today / unit toggle / eye
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarHeader(
    state: PnlCalendarUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectAccount: (Long?) -> Unit,
    onToday: () -> Unit,
    onViewModeChange: (PnlCalendarViewMode) -> Unit,
    onToggleHideAmounts: () -> Unit,
) {
    var accountMenuOpen by remember { mutableStateOf(false) }
    val accountSubtitle = if (state.selectedAccountId == null) {
        "All accounts (${state.accounts.size})"
    } else {
        state.selectedAccountName
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CalendarArrowButton(
                description = "Previous month",
                onClick = onPreviousMonth,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = state.month.format(calendarMonthTitleFormat),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Box {
                    Row(
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.extraSmall)
                            .clickable { accountMenuOpen = true }
                            .semantics(mergeDescendants = true) {
                                contentDescription = "Account: $accountSubtitle. Tap to change account."
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = accountSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = accountMenuOpen,
                        onDismissRequest = { accountMenuOpen = false },
                    ) {
                        if (state.canSelectAllAccounts) {
                            DropdownMenuItem(
                                text = { Text("All accounts (${state.accounts.size})") },
                                onClick = {
                                    onSelectAccount(null)
                                    accountMenuOpen = false
                                },
                                leadingIcon = if (state.selectedAccountId == null) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else {
                                    { Spacer(Modifier.size(24.dp)) }
                                },
                            )
                        }
                        state.accounts.forEach { account ->
                            val selected = state.selectedAccountId == account.id
                            DropdownMenuItem(
                                text = { Text("${account.name} · ${account.currency}") },
                                onClick = {
                                    onSelectAccount(account.id)
                                    accountMenuOpen = false
                                },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else {
                                    { Spacer(Modifier.size(24.dp)) }
                                },
                            )
                        }
                    }
                }
            }

            CalendarArrowButton(
                description = "Next month",
                onClick = onNextMonth,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val isCurrentMonth = state.month == YearMonth.now(state.zone)
            TextButton(onClick = onToday, enabled = !isCurrentMonth) {
                Text("Today")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.width(156.dp)) {
                    val modes = listOf(
                        PnlCalendarViewMode.MONEY to "$",
                        PnlCalendarViewMode.R to "R",
                        PnlCalendarViewMode.PERCENT to "%",
                    )
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = state.viewMode == mode,
                            onClick = { onViewModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = modes.size,
                            ),
                        ) {
                            Text(label)
                        }
                    }
                }
                IconButton(onClick = onToggleHideAmounts) {
                    Icon(
                        imageVector = if (state.hideAmounts) {
                            Icons.Rounded.VisibilityOff
                        } else {
                            Icons.Rounded.Visibility
                        },
                        contentDescription = if (state.hideAmounts) {
                            "Show amounts"
                        } else {
                            "Hide amounts"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarArrowButton(
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// ---------------------------------------------------------------------------
// One month page: total, stats, weekday header, grid, weekly summaries
// ---------------------------------------------------------------------------

@Composable
private fun MonthPage(
    month: YearMonth,
    state: PnlCalendarUiState,
    selectedDate: LocalDate,
    animationsEnabled: Boolean,
    onDaySelected: (LocalDate) -> Unit,
    onDayOpen: (LocalDate) -> Unit,
) {
    val calendar = remember(month, state.trades, state.startingBalance) {
        PnlCalendarCalculator.calculateMonth(
            trades = state.trades,
            startingBalance = state.startingBalance,
            month = month,
            zone = state.zone,
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))

        MonthTotal(calendar = calendar, state = state, animationsEnabled = animationsEnabled)

        if (calendar.exitCount == 0) {
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("No exits this month", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Trades appear here on the day each exit closes, " +
                            "including partial exits of still-open trades.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        MonthStatCards(calendar = calendar, state = state)

        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        val maxWeekAbs = calendar.weeks.fold(BigDecimal.ZERO) { acc, week ->
            acc.max(week.netPnl.abs())
        }
        calendar.weeks.forEachIndexed { weekIndex, week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                week.dates.forEachIndexed { columnIndex, date ->
                    if (date == null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 54.dp),
                        )
                    } else {
                        CalendarCell(
                            modifier = Modifier.weight(1f),
                            date = date,
                            day = calendar.days[date],
                            markers = state.markersByDate[date],
                            isToday = date == state.today,
                            isSelected = date == selectedDate,
                            tintFraction = tintFraction(calendar.days[date], calendar.maxAbsDayPnl),
                            state = state,
                            staggerIndex = weekIndex * 7 + columnIndex,
                            animationsEnabled = animationsEnabled,
                            onClick = {
                                onDaySelected(date)
                                onDayOpen(date)
                            },
                        )
                    }
                }
            }

            WeekSummaryRow(week = week, state = state, maxWeekAbs = maxWeekAbs)
            Spacer(Modifier.height(10.dp))
        }

        Spacer(Modifier.height(14.dp))
    }
}

private fun tintFraction(day: CalendarDayResult?, maxAbsDayPnl: BigDecimal): Float {
    if (day == null || maxAbsDayPnl.compareTo(BigDecimal.ZERO) == 0) return 0f
    val fraction = day.netPnl.abs()
        .divide(maxAbsDayPnl, MathContext.DECIMAL128)
        .toFloat()
    return fraction.coerceIn(0f, 1f)
}

/** Big rolling month total + caption ("Month net P&L · 47 trades"). */
@Composable
private fun MonthTotal(
    calendar: PnlCalendarMonth,
    state: PnlCalendarUiState,
    animationsEnabled: Boolean,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val symbol = state.currencySymbol

    val (valueText, label, signAmount) = when (state.viewMode) {
        PnlCalendarViewMode.MONEY ->
            Triple(
                if (state.hideAmounts) "••••••" else PnlCalendarFormat.fullMoney(calendar.monthNetPnl, symbol),
                "Month net P&L",
                calendar.monthNetPnl,
            )
        PnlCalendarViewMode.R ->
            Triple(
                if (state.hideAmounts) "••••••" else PnlCalendarFormat.rMultiple(calendar.monthNetR),
                "Month net R",
                calendar.monthNetR ?: BigDecimal.ZERO,
            )
        PnlCalendarViewMode.PERCENT ->
            Triple(
                if (state.hideAmounts) "••••••" else PnlCalendarFormat.percent(calendar.monthPercent),
                "Month return",
                calendar.monthPercent ?: BigDecimal.ZERO,
            )
    }
    val valueColor = when {
        state.hideAmounts -> MaterialTheme.colorScheme.onBackground
        signAmount > BigDecimal.ZERO -> semantics.profit
        signAmount < BigDecimal.ZERO -> semantics.loss
        else -> MaterialTheme.colorScheme.onBackground
    }

    AnimatedContent(
        targetState = valueText,
        transitionSpec = {
            if (animationsEnabled) {
                (fadeIn(animationSpec = tween(220)) +
                    slideInVertically(animationSpec = tween(220)) { it / 3 }) togetherWith
                    (fadeOut(animationSpec = tween(160)) +
                        slideOutVertically(animationSpec = tween(160)) { -it / 3 })
            } else {
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
        label = "monthTotal",
    ) { text ->
        Text(
            text = text,
            style = MaterialTheme.typography.displaySmall.tabular(),
            fontWeight = FontWeight.Bold,
            color = valueColor,
            modifier = Modifier.semantics(mergeDescendants = true) {
                contentDescription = if (state.hideAmounts) {
                    "$label, amounts hidden"
                } else {
                    "$label $text"
                }
            },
        )
    }

    val tradesWord = if (calendar.tradeCount == 1) "trade" else "trades"
    Text(
        text = "$label · ${calendar.tradeCount} $tradesWord",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Day win rate / best day / worst day cards under the month total. */
@Composable
private fun MonthStatCards(calendar: PnlCalendarMonth, state: PnlCalendarUiState) {
    val semantics = LedgerlineThemeExtras.semanticColors

    fun valueFor(day: CalendarDayResult?): String {
        if (day == null) return "—"
        if (state.hideAmounts) return "•••"
        return when (state.viewMode) {
            PnlCalendarViewMode.MONEY -> PnlCalendarFormat.compactMoney(day.netPnl, state.currencySymbol)
            PnlCalendarViewMode.R -> PnlCalendarFormat.rMultiple(day.netR)
            PnlCalendarViewMode.PERCENT -> PnlCalendarFormat.percent(day.percentOfDayStartBalance)
        }
    }

    @Composable
    fun colorFor(day: CalendarDayResult?): Color {
        if (day == null || state.hideAmounts) return MaterialTheme.colorScheme.onSurface
        val signed = when (state.viewMode) {
            PnlCalendarViewMode.MONEY -> day.netPnl
            PnlCalendarViewMode.R -> day.netR ?: BigDecimal.ZERO
            PnlCalendarViewMode.PERCENT -> day.percentOfDayStartBalance ?: BigDecimal.ZERO
        }
        return when {
            signed > BigDecimal.ZERO -> semantics.profit
            signed < BigDecimal.ZERO -> semantics.loss
            else -> MaterialTheme.colorScheme.onSurface
        }
    }

    val winRateText = calendar.dayWinRatePercent?.let { percent ->
        "${percent.setScale(0, RoundingMode.HALF_UP).toPlainString()}%"
    } ?: "—"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatCard(
            label = "Day win rate",
            value = winRateText,
            valueColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        StatCard(
            label = "Best day",
            value = valueFor(calendar.bestDay),
            valueColor = colorFor(calendar.bestDay),
            modifier = Modifier.weight(1f),
        )
        StatCard(
            label = "Worst day",
            value = valueFor(calendar.worstDay),
            valueColor = colorFor(calendar.worstDay),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.tabular(),
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Grid cell
// ---------------------------------------------------------------------------

@Composable
private fun CalendarCell(
    date: LocalDate,
    day: CalendarDayResult?,
    markers: CalendarDayMarkers?,
    isToday: Boolean,
    isSelected: Boolean,
    tintFraction: Float,
    state: PnlCalendarUiState,
    staggerIndex: Int,
    animationsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val semantics = LedgerlineThemeExtras.semanticColors
    val isFuture = date.isAfter(state.today)

    val progress = remember(date) {
        Animatable(if (animationsEnabled) 0f else 1f)
    }
    LaunchedEffect(date) {
        if (animationsEnabled) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, delayMillis = staggerIndex * 16),
            )
        }
    }

    val background = when {
        day == null && isFuture -> scheme.surfaceVariant.copy(alpha = 0.35f)
        day == null -> scheme.surfaceVariant.copy(alpha = 0.6f)
        day.netPnl > BigDecimal.ZERO ->
            lerp(scheme.surfaceVariant, semantics.profit, 0.30f + 0.55f * tintFraction)
        day.netPnl < BigDecimal.ZERO ->
            lerp(scheme.surfaceVariant, semantics.loss, 0.30f + 0.55f * tintFraction)
        else -> scheme.surfaceVariant
    }
    val ringColor = when {
        isToday -> CalendarTodayRing
        isSelected -> scheme.onSurface
        else -> null
    }

    val valueText = calendarDayValueText(day = day, state = state)
    val valueColor = when {
        day == null || state.hideAmounts -> scheme.onSurfaceVariant
        day.netPnl > BigDecimal.ZERO -> semantics.profit
        day.netPnl < BigDecimal.ZERO -> semantics.loss
        else -> scheme.onSurfaceVariant
    }

    var cellModifier = modifier
        .heightIn(min = 54.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(background)
    if (ringColor != null) {
        cellModifier = cellModifier.border(2.dp, ringColor, RoundedCornerShape(12.dp))
    }
    if (animationsEnabled) {
        cellModifier = cellModifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 8.dp.toPx()
        }
    }
    cellModifier = cellModifier
        .clickable(onClick = onClick)
        .semantics(mergeDescendants = true) {
            contentDescription = calendarDayDescription(
                date = date,
                day = day,
                markers = markers,
                isToday = isToday,
                state = state,
            )
        }

    Box(modifier = cellModifier) {
        Column(
            modifier = Modifier.fillMaxSize().padding(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isFuture && day == null -> scheme.onSurfaceVariant.copy(alpha = 0.45f)
                        isToday -> CalendarTodayRing
                        else -> scheme.onSurfaceVariant
                    },
                )
                DayMarkers(markers = markers)
            }

            Spacer(Modifier.weight(1f))

            if (valueText.isNotEmpty()) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (day != null && day.tradeCount > 0) {
                Text(
                    text = "${day.tradeCount} tr",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Small corner markers: amber triangle = high-impact news, teal dot = checklist done. */
@Composable
private fun DayMarkers(markers: CalendarDayMarkers?) {
    if (markers == null || (!markers.highImpactNews && !markers.checklistDone)) return
    val newsColor = LedgerlineThemeExtras.semanticColors.warning
    val checklistColor = MaterialTheme.colorScheme.primary
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (markers.highImpactNews) {
            Canvas(modifier = Modifier.size(8.dp)) {
                val path = Path().apply {
                    moveTo(size.width / 2f, 0f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(path, newsColor)
            }
        }
        if (markers.checklistDone) {
            Canvas(modifier = Modifier.size(7.dp)) {
                drawCircle(checklistColor, radius = size.minDimension / 2f)
            }
        }
    }
}

/** Compact value shown inside a grid cell for the active unit. */
private fun calendarDayValueText(day: CalendarDayResult?, state: PnlCalendarUiState): String {
    if (day == null) return ""
    if (state.hideAmounts) return "•••"
    return when (state.viewMode) {
        PnlCalendarViewMode.MONEY -> PnlCalendarFormat.compactMoney(day.netPnl, state.currencySymbol)
        PnlCalendarViewMode.R -> PnlCalendarFormat.rMultiple(day.netR)
        PnlCalendarViewMode.PERCENT -> PnlCalendarFormat.percent(day.percentOfDayStartBalance)
    }
}

private fun calendarDayDescription(
    date: LocalDate,
    day: CalendarDayResult?,
    markers: CalendarDayMarkers?,
    isToday: Boolean,
    state: PnlCalendarUiState,
): String {
    val parts = mutableListOf(date.format(calendarDayLongFormat))
    if (day == null) {
        parts += "no trades"
    } else {
        if (state.hideAmounts) {
            parts += "amounts hidden"
        } else {
            val word = when {
                day.netPnl > BigDecimal.ZERO -> "profit"
                day.netPnl < BigDecimal.ZERO -> "loss"
                else -> "breakeven"
            }
            val value = when (state.viewMode) {
                PnlCalendarViewMode.MONEY -> PnlCalendarFormat.fullMoney(day.netPnl, state.currencySymbol)
                PnlCalendarViewMode.R -> PnlCalendarFormat.rMultiple(day.netR)
                PnlCalendarViewMode.PERCENT -> PnlCalendarFormat.percent(day.percentOfDayStartBalance)
            }
            parts += "$word $value"
        }
        val tradesWord = if (day.tradeCount == 1) "trade" else "trades"
        parts += "${day.tradeCount} $tradesWord, ${day.exitCount} exit(s)"
    }
    if (markers?.checklistDone == true) parts += "pre-market checklist done"
    if (markers?.highImpactNews == true) parts += "high-impact news day"
    if (isToday) parts += "today"
    return parts.joinToString(", ")
}

// ---------------------------------------------------------------------------
// Weekly summary row + slim total bar under each week
// ---------------------------------------------------------------------------

@Composable
private fun WeekSummaryRow(
    week: CalendarWeek,
    state: PnlCalendarUiState,
    maxWeekAbs: BigDecimal,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val hasTrades = week.tradeCount > 0

    val (valueText, signed) = when (state.viewMode) {
        PnlCalendarViewMode.MONEY -> {
            val text = if (state.hideAmounts) "•••" else PnlCalendarFormat.compactMoney(week.netPnl, state.currencySymbol)
            text to week.netPnl
        }
        PnlCalendarViewMode.R -> {
            val text = if (state.hideAmounts) "•••" else PnlCalendarFormat.rMultiple(week.netR)
            text to (week.netR ?: BigDecimal.ZERO)
        }
        PnlCalendarViewMode.PERCENT -> {
            val text = if (state.hideAmounts) "•••" else PnlCalendarFormat.percent(week.percentOfWeekStartBalance)
            text to (week.percentOfWeekStartBalance ?: BigDecimal.ZERO)
        }
    }
    val valueColor = when {
        !hasTrades || state.hideAmounts -> MaterialTheme.colorScheme.onSurfaceVariant
        signed > BigDecimal.ZERO -> semantics.profit
        signed < BigDecimal.ZERO -> semantics.loss
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tradesWord = if (week.tradeCount == 1) "trade" else "trades"
            Text(
                text = "Week ${week.index + 1} · ${week.tradeCount} $tradesWord",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (hasTrades) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = valueColor,
                    maxLines = 1,
                )
            }
        }

        Spacer(Modifier.height(5.dp))
        // Slim weekly total bar: fill length proportional to the largest week.
        val fraction = if (maxWeekAbs.compareTo(BigDecimal.ZERO) == 0) {
            0f
        } else {
            week.netPnl.abs().divide(maxWeekAbs, MathContext.DECIMAL128).toFloat().coerceIn(0f, 1f)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        ) {
            if (fraction > 0f) {
                val barColor = when {
                    week.netPnl > BigDecimal.ZERO -> semantics.profit
                    week.netPnl < BigDecimal.ZERO -> semantics.loss
                    else -> semantics.breakeven
                }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .clip(RoundedCornerShape(50))
                        .background(barColor),
                )
            }
        }
    }
}

