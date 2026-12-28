package com.ledgerline.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Immutable
data class LedgerlineSemanticColors(
    val profit: Color,
    val loss: Color,
    val breakeven: Color,
    val warning: Color,
    val surfaceElevated: Color,
)

private val DarkSemanticColors = LedgerlineSemanticColors(
    profit = ProfitGreenDark,
    loss = LossRedDark,
    breakeven = BreakevenNeutralDark,
    warning = WarningAmberDark,
    surfaceElevated = DarkSurfaceElevated,
)

private val LightSemanticColors = LedgerlineSemanticColors(
    profit = ProfitGreenLight,
    loss = LossRedLight,
    breakeven = BreakevenNeutralLight,
    warning = WarningAmberLight,
    surfaceElevated = LightSurface,
)

val LocalSemanticColors = staticCompositionLocalOf { DarkSemanticColors }

private val DarkColorScheme = darkColorScheme(
    primary = AccentTeal,
    onPrimary = Color(0xFF06201D),
    primaryContainer = AccentTealContainerDark,
    onPrimaryContainer = AccentTeal,
    secondary = DarkOnSurfaceVariant,
    onSecondary = DarkBackground,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkOnSurface,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceVariant,
    surfaceContainerHigh = DarkSurfaceElevated,
    surfaceContainerHighest = Color(0xFF252D37),
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = LossRedDark,
    onError = Color(0xFF2B0807),
)

private val LightColorScheme = lightColorScheme(
    primary = AccentTealDark,
    onPrimary = Color.White,
    primaryContainer = AccentTealContainerLight,
    onPrimaryContainer = AccentTealDark,
    secondary = LightOnSurfaceVariant,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightOnSurface,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LossRedLight,
    onError = Color.White,
)

@Composable
fun LedgerlineTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LedgerlineTypography,
            shapes = LedgerlineShapes,
            content = content,
        )
    }
}

object LedgerlineThemeExtras {
    val semanticColors: LedgerlineSemanticColors
        @Composable get() = LocalSemanticColors.current
}
