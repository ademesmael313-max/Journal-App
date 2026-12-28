package com.ledgerline.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ledgerline.app.ui.theme.LedgerlineThemeExtras
import com.ledgerline.app.ui.theme.tabular
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Displays profit/loss using color + explicit sign + directional icon
 * so P&L is never communicated by color alone.
 */
@Composable
fun PnlValueText(
    amount: BigDecimal,
    currencySymbol: String = "$",
    style: TextStyle = MaterialTheme.typography.titleMedium,
    iconSize: Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val scaled = amount.setScale(2, RoundingMode.HALF_UP)
    val comparison = scaled.compareTo(BigDecimal.ZERO)

    val color = when {
        comparison > 0 -> semantics.profit
        comparison < 0 -> semantics.loss
        else -> semantics.breakeven
    }
    val icon = when {
        comparison > 0 -> Icons.Rounded.TrendingUp
        comparison < 0 -> Icons.Rounded.TrendingDown
        else -> Icons.Rounded.Remove
    }
    val formatted = when {
        comparison > 0 -> "+$currencySymbol${scaled.toPlainString()}"
        comparison < 0 -> "-$currencySymbol${scaled.abs().toPlainString()}"
        else -> "${currencySymbol}0.00"
    }
    val accessibilityLabel = when {
        comparison > 0 -> "Profit $currencySymbol${scaled.toPlainString()}"
        comparison < 0 -> "Loss $currencySymbol${scaled.abs().toPlainString()}"
        else -> "Breakeven ${currencySymbol}0.00"
    }

    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = accessibilityLabel
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(iconSize),
        )
        Text(
            text = formatted,
            style = style.tabular(),
            color = color,
        )
    }
}
