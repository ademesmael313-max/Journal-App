package com.ledgerline.app.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.glance.text.FontWeight
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.unit.ColorProvider
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.text.Text
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ledgerline.app.R
import com.ledgerline.app.data.repository.toWidgetInput
import com.ledgerline.app.domain.widget.WidgetTodayCalculator
import com.ledgerline.app.domain.widget.WidgetTodayState
import com.ledgerline.app.ui.theme.AccentTeal
import com.ledgerline.app.ui.theme.AccentTealDark
import com.ledgerline.app.ui.theme.BreakevenNeutralDark
import com.ledgerline.app.ui.theme.BreakevenNeutralLight
import com.ledgerline.app.ui.theme.DarkOutline
import com.ledgerline.app.ui.theme.DarkSurface
import com.ledgerline.app.ui.theme.DarkSurfaceVariant
import com.ledgerline.app.ui.theme.DarkOnSurface
import com.ledgerline.app.ui.theme.DarkOnSurfaceVariant
import com.ledgerline.app.ui.theme.LightOutline
import com.ledgerline.app.ui.theme.LightSurface
import com.ledgerline.app.ui.theme.LightSurfaceVariant
import com.ledgerline.app.ui.theme.LightOnSurface
import com.ledgerline.app.ui.theme.LightOnSurfaceVariant
import com.ledgerline.app.ui.theme.LossRedDark
import com.ledgerline.app.ui.theme.LossRedLight
import com.ledgerline.app.ui.theme.ProfitGreenDark
import com.ledgerline.app.ui.theme.ProfitGreenLight
import com.ledgerline.app.ui.theme.WarningAmberDark
import com.ledgerline.app.ui.theme.WarningAmberLight
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId

/**
 * Ledgerline home-screen widget (small + medium responsive sizes).
 *
 * The account shown is the one chosen in [WidgetConfigActivity] when the
 * widget was added (stored per-widget in Glance preferences state); only
 * that account's trades are ever loaded into the state, so currencies are
 * never mixed. Tapping the body opens Today, the "+" button opens trade
 * entry — both land in MainActivity behind the app lock gate.
 */
class LedgerlineWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        sizes = setOf(
            DpSize(180.dp, 110.dp), // small
            DpSize(320.dp, 190.dp), // medium
        ),
    )

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val journalRepository = WidgetData.journalRepository(context)
        val settingsRepository = WidgetData.settingsRepository(context)

        val accounts = journalRepository.observeAccounts().firstOrNull().orEmpty()
        val allTrades = journalRepository.observeAllTrades().firstOrNull().orEmpty()
        val dailyLossLimitPercent = settingsRepository.dailyLossLimitPercent.firstOrNull()
            ?: BigDecimal.ZERO
        val hideAmounts = settingsRepository.widgetHideAmounts.firstOrNull() ?: false

        // Make sure tomorrow's midnight rollover is scheduled even if the
        // app process was not running to schedule it.
        WidgetScheduler.scheduleMidnightRefresh(context)

        provideContent {
            val prefs = currentState<Preferences>()
            val chosenAccountId = prefs[ACCOUNT_ID_KEY]?.toLong()
            val account = when {
                chosenAccountId != null ->
                    accounts.firstOrNull { it.id == chosenAccountId }
                else ->
                    // Config activity normally sets the id; fall back to the
                    // primary account (accounts are created_at-ordered).
                    accounts.firstOrNull()
            }

            val state = WidgetTodayCalculator.calculate(
                account = account?.toWidgetInput(),
                tradesOfAccount = if (account != null) {
                    allTrades
                        .filter { it.trade.accountId == account.id }
                        .map { it.toWidgetInput() }
                } else {
                    emptyList()
                },
                dailyLossLimitPercent = dailyLossLimitPercent,
                hideAmounts = hideAmounts,
                now = Instant.now(),
                zone = ZoneId.systemDefault(),
            )

            val isMedium = LocalSize.current.width >= 260.dp
            LedgerlineWidgetContent(state = state, isMedium = isMedium)
        }
    }

    companion object {
        val ACCOUNT_ID_KEY = intPreferencesKey("ledgerline_widget_account_id")
    }
}

class LedgerlineWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LedgerlineWidget()
}

/** Day/night providers built from the app's own palette (dark-first theme). */
private object WidgetPalette {
    val surface = ColorProvider(day = LightSurface, night = DarkSurface)
    val onSurface = ColorProvider(day = LightOnSurface, night = DarkOnSurface)
    val onSurfaceVariant = ColorProvider(day = LightOnSurfaceVariant, night = DarkOnSurfaceVariant)
    val primary = ColorProvider(day = AccentTealDark, night = AccentTeal)
    val onPrimary = ColorProvider(day = Color.White, night = Color(0xFF06201D))
    val profit = ColorProvider(day = ProfitGreenLight, night = ProfitGreenDark)
    val loss = ColorProvider(day = LossRedLight, night = LossRedDark)
    val breakeven = ColorProvider(day = BreakevenNeutralLight, night = BreakevenNeutralDark)
    val warning = ColorProvider(day = WarningAmberLight, night = WarningAmberDark)
    val track = ColorProvider(day = LightSurfaceVariant, night = DarkSurfaceVariant)
    val outline = ColorProvider(day = LightOutline, night = DarkOutline)
}

private fun labelStyle(color: ColorProvider, size: Int = 11) = TextStyle(
    color = color,
    fontSize = size.sp,
    fontWeight = FontWeight.Bold,
)

private fun bodyStyle(color: ColorProvider, size: Int = 12) = TextStyle(
    color = color,
    fontSize = size.sp,
)

private fun formatPercent(percent: BigDecimal): String =
    percent.stripTrailingZeros().toPlainString() + "%"

private fun formatMoney(amount: BigDecimal): String =
    "$" + amount.setScale(2, RoundingMode.HALF_UP).abs().toPlainString()

/** Sign + arrow + amount, mirroring the in-app P&L badge (never color alone). */
private fun formatWidgetPnl(amount: BigDecimal, currency: String): String {
    val scaled = amount.setScale(2, RoundingMode.HALF_UP)
    return when {
        scaled > BigDecimal.ZERO -> "▲ +$${scaled.toPlainString()} $currency"
        scaled < BigDecimal.ZERO -> "▼ -$${scaled.abs().toPlainString()} $currency"
        else -> "● $0.00 $currency"
    }
}

private fun pnlColor(amount: BigDecimal): ColorProvider = when {
    amount > BigDecimal.ZERO -> WidgetPalette.profit
    amount < BigDecimal.ZERO -> WidgetPalette.loss
    else -> WidgetPalette.breakeven
}

@androidx.compose.runtime.Composable
private fun LedgerlineWidgetContent(state: WidgetTodayState, isMedium: Boolean) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WidgetPalette.surface)
            .clickable(actionStartActivity(WidgetIntents.todayIntent(context))),
    ) {
        Column(modifier = GlanceModifier.fillMaxSize().padding(12.dp)) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LEDGERLINE",
                    style = labelStyle(WidgetPalette.onSurfaceVariant),
                )
                Spacer(modifier = GlanceModifier.defaultWeight())
                AddTradeButton()
            }

            Spacer(modifier = GlanceModifier.height(8.dp))

            when (state) {
                is WidgetTodayState.AccountMissing -> AccountMissingContent()
                is WidgetTodayState.Content -> WidgetContent(state = state, isMedium = isMedium)
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun AddTradeButton() {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .size(36.dp)
            .background(WidgetPalette.primary)
            .clickable(actionStartActivity(WidgetIntents.addTradeIntent(context)))
            .semantics { contentDescription = "Add trade" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "+",
            style = TextStyle(
                color = WidgetPalette.onPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

@androidx.compose.runtime.Composable
private fun AccountMissingContent() {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_warn),
                contentDescription = null,
                modifier = GlanceModifier.size(18.dp),
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = "Account unavailable",
                style = TextStyle(
                    color = WidgetPalette.loss,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = "Open Ledgerline to choose an account for this widget.",
            style = bodyStyle(WidgetPalette.onSurfaceVariant, 12),
        )
    }
}

@androidx.compose.runtime.Composable
private fun WidgetContent(state: WidgetTodayState.Content, isMedium: Boolean) {
    Text(
        text = "${state.accountName} · ${state.currency}",
        style = bodyStyle(WidgetPalette.onSurfaceVariant, 11),
        maxLines = 1,
    )
    Spacer(modifier = GlanceModifier.height(2.dp))

    if (state.hideAmounts) {
        HiddenAmountsHeadline(state)
    } else {
        val pnl = state.todayNetPnl ?: BigDecimal.ZERO
        Text(
            text = formatWidgetPnl(pnl, state.currency),
            style = TextStyle(
                color = pnlColor(pnl),
                fontSize = if (isMedium) 24.sp else 20.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Text(
            text = "Today's P&L",
            style = bodyStyle(WidgetPalette.onSurfaceVariant, 11),
        )
        if (!state.hasActivityToday) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = "No trades yet today — tap + to log one.",
                style = bodyStyle(WidgetPalette.onSurfaceVariant, 11),
                maxLines = 1,
            )
        }
    }

    if (state.limitReached) {
        Spacer(modifier = GlanceModifier.height(6.dp))
        LimitReachedRow()
    } else if (isMedium && state.remainingPercent != null) {
        Spacer(modifier = GlanceModifier.height(8.dp))
        LimitBar(state)
    }

    if (isMedium) {
        Spacer(modifier = GlanceModifier.height(8.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = "Trades today: ${state.tradesToday}",
                style = bodyStyle(WidgetPalette.onSurfaceVariant, 12),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = "Open: ${state.openTrades}",
                style = bodyStyle(WidgetPalette.onSurfaceVariant, 12),
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun HiddenAmountsHeadline(state: WidgetTodayState.Content) {
    val remainingPercent = state.remainingPercent
    if (remainingPercent != null) {
        Text(
            text = formatPercent(remainingPercent),
            style = TextStyle(
                color = WidgetPalette.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Text(
            text = "of daily loss limit remaining",
            style = bodyStyle(WidgetPalette.onSurfaceVariant, 11),
        )
    } else {
        Text(
            text = "Amounts hidden",
            style = TextStyle(
                color = WidgetPalette.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Text(
            text = "No loss limit set — manage in Ledgerline Settings.",
            style = bodyStyle(WidgetPalette.onSurfaceVariant, 11),
            maxLines = 1,
        )
    }
}

@androidx.compose.runtime.Composable
private fun LimitBar(state: WidgetTodayState.Content) {
    val remainingPercent = state.remainingPercent ?: return
    val fraction = (remainingPercent.toFloat() / 100f).coerceIn(0f, 1f)
    val barColor = when {
        remainingPercent <= BigDecimal.ZERO -> WidgetPalette.loss
        remainingPercent < BigDecimal("25") -> WidgetPalette.warning
        else -> WidgetPalette.primary
    }

    val totalWidth = LocalSize.current.width
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(8.dp)
            .background(WidgetPalette.track),
    ) {
        Box(
            modifier = GlanceModifier
                .width((totalWidth.value * fraction).dp)
                .height(8.dp)
                .background(barColor),
        )
    }

    Spacer(modifier = GlanceModifier.height(4.dp))
    val label = if (state.hideAmounts || state.remainingLimitAmount == null) {
        "Limit: ${formatPercent(remainingPercent)} remaining"
    } else {
        "${formatPercent(remainingPercent)} remaining · ${formatMoney(state.remainingLimitAmount)} left"
    }
    Text(
        text = label,
        style = bodyStyle(WidgetPalette.onSurfaceVariant, 11),
        maxLines = 1,
    )
}

@androidx.compose.runtime.Composable
private fun LimitReachedRow() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_stop),
            contentDescription = null,
            modifier = GlanceModifier.size(16.dp),
        )
        Spacer(modifier = GlanceModifier.width(6.dp))
        Text(
            text = "Limit reached: stop for today",
            style = TextStyle(
                color = WidgetPalette.loss,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}
