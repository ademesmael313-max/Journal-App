package com.ledgerline.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * Primary "+" button. Tap logs a trade; long-press expands a small menu
 * (animated from the button, respecting the remove-animations setting) with
 * "Log missed trade". Outside touches dismiss via the popup.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LedgerlineAddButton(
    onAddTrade: () -> Unit,
    onAddMissedTrade: () -> Unit,
    animationsEnabled: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    menuAlignment: Alignment = Alignment.BottomCenter,
    menuTransformOrigin: TransformOrigin = TransformOrigin(0.5f, 1f),
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(size)
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .combinedClickable(
                    onClick = onAddTrade,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuExpanded = true
                    },
                )
                .semantics {
                    contentDescription = "Add trade. Long press for more options."
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }

        if (menuExpanded) {
            Popup(
                alignment = menuAlignment,
                onDismissRequest = { menuExpanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                val enter: EnterTransition = if (animationsEnabled) {
                    fadeIn(animationSpec = tween(160)) +
                        scaleIn(
                            initialScale = 0.8f,
                            transformOrigin = menuTransformOrigin,
                            animationSpec = tween(180),
                        )
                } else {
                    EnterTransition.None
                }
                val exit: ExitTransition = if (animationsEnabled) {
                    fadeOut(animationSpec = tween(120)) +
                        scaleOut(
                            targetScale = 0.85f,
                            transformOrigin = menuTransformOrigin,
                            animationSpec = tween(120),
                        )
                } else {
                    ExitTransition.None
                }
                AnimatedVisibility(
                    visible = menuExpanded,
                    enter = enter,
                    exit = exit,
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shadowElevation = 8.dp,
                    ) {
                        Column(modifier = Modifier.padding(4.dp)) {
                            AddMenuRow(
                                label = "Log trade",
                                icon = {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onAddTrade()
                                },
                            )
                            AddMenuRow(
                                label = "Log missed trade",
                                icon = {
                                    Icon(Icons.Rounded.History, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onAddMissedTrade()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddMenuRow(
    label: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
