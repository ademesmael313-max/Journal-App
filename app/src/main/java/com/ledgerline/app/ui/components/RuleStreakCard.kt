package com.ledgerline.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Pending
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ledgerline.app.domain.streak.DayStatus
import com.ledgerline.app.ui.theme.LedgerlineThemeExtras
import com.ledgerline.app.ui.theme.tabular
import kotlinx.coroutines.delay

/** Shared-element key linking the Today streak card to the detail header. */
const val RULE_STREAK_SHARED_ELEMENT_KEY = "ruleStreakCard"

/**
 * Streak summary card used on Today (tappable) and as the StreakDetail header.
 * The big number rolls when the streak changes; reaching a milestone
 * (5/10/20/50) triggers one short pulse + light haptic — reported back via
 * [onMilestoneCelebrated] so the view model persists it as seen. When system
 * animations are removed, neither animation nor haptic plays (the milestone
 * is still marked seen so it never replays later).
 */
@Composable
fun RuleStreakCard(
    currentStreak: Int,
    bestStreak: Int,
    todayStatus: DayStatus,
    animationsEnabled: Boolean,
    pendingMilestone: Int? = null,
    onMilestoneCelebrated: (Int) -> Unit = {},
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val semantics = LedgerlineThemeExtras.semanticColors
    val haptics = LocalHapticFeedback.current
    var pulse by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pulse) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "milestonePulse",
    )

    LaunchedEffect(pendingMilestone) {
        val milestone = pendingMilestone ?: return@LaunchedEffect
        if (animationsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            pulse = true
            delay(550)
            pulse = false
        }
        onMilestoneCelebrated(milestone)
    }

    val (todayIcon, todayTint, todayLabel) = todayStatusPresentation(todayStatus, semantics)

    val cardModifier = modifier
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .semantics(mergeDescendants = true) {
            contentDescription =
                "Rule streak: $currentStreak day${if (currentStreak == 1) "" else "s"}. " +
                    "Best streak $bestStreak. Today: ${todayLabel.lowercase()}"
        }
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = cardModifier,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "RULE STREAK",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    RollingStreakNumber(
                        value = currentStreak,
                        animationsEnabled = animationsEnabled,
                    )
                    Text(
                        text = if (currentStreak == 1) "day" else "days",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Text(
                    text = "Best: $bestStreak",
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = todayIcon,
                    contentDescription = null,
                    tint = todayTint,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = todayLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = todayTint,
                )
                if (onClick != null) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private data class TodayStatusPresentation(
    val icon: ImageVector,
    val tint: Color,
    val label: String,
)

@Composable
private fun todayStatusPresentation(
    status: DayStatus,
    semantics: com.ledgerline.app.ui.theme.LedgerlineSemanticColors,
): TodayStatusPresentation {
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val error = MaterialTheme.colorScheme.error
    return when (status) {
        DayStatus.CLEAN -> TodayStatusPresentation(
            Icons.Rounded.CheckCircle, semantics.profit, "Today: clean",
        )
        DayStatus.BROKEN -> TodayStatusPresentation(
            Icons.Rounded.Cancel, error, "Today: broken",
        )
        DayStatus.IN_PROGRESS -> TodayStatusPresentation(
            Icons.Rounded.Pending, primary, "Today: in progress",
        )
        DayStatus.NEUTRAL -> TodayStatusPresentation(
            Icons.Rounded.RemoveCircle, onSurfaceVariant, "Today: no trades",
        )
        DayStatus.NOT_RATED -> TodayStatusPresentation(
            Icons.Rounded.Help, onSurfaceVariant, "Today: not rated",
        )
    }
}

@Composable
private fun RollingStreakNumber(
    value: Int,
    animationsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.displaySmall.tabular()
    val color = MaterialTheme.colorScheme.onSurface
    if (!animationsEnabled) {
        Text(text = value.toString(), style = style, color = color, modifier = modifier)
        return
    }
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            (slideInVertically(animationSpec = tween(220)) { it / 2 } + fadeIn(tween(220))) togetherWith
                (slideOutVertically(animationSpec = tween(220)) { -it / 2 } + fadeOut(tween(220)))
        },
        label = "rollingStreakNumber",
        modifier = modifier,
    ) { current ->
        Text(text = current.toString(), style = style, color = color)
    }
}
