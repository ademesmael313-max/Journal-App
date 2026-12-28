package com.ledgerline.app.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.R
import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.ScreenshotStage
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.ui.components.AttachScreenshotDialog
import com.ledgerline.app.ui.components.PnlValueText
import com.ledgerline.app.ui.components.displayName
import com.ledgerline.app.ui.components.ScreenshotGallery
import com.ledgerline.app.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun TradeDetailScreen(
    tradeId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onReplay: (Long) -> Unit,
    animationsEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: TradeDetailViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingUri by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) pendingUri = uri
    }

    LaunchedEffect(tradeId) {
        viewModel.observe(tradeId)
    }
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    val details = state.details
    val metrics = state.metrics

    // Shared elements into Trade Replay's first card (symbol + before shot).
    val sharedSymbolModifier = if (animationsEnabled) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                state = rememberSharedContentState(key = "replaySymbol-$tradeId"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = BoundsTransform { _, _ ->
                    spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                },
            )
        }
    } else {
        Modifier
    }
    val firstBeforeScreenshotId =
        state.screenshots.firstOrNull { it.stage == ScreenshotStage.BEFORE }?.id
    val sharedShotModifier = if (animationsEnabled) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                state = rememberSharedContentState(key = "replayShot-$tradeId"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = BoundsTransform { _, _ ->
                    spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                },
            )
        }
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = details?.trade?.symbol ?: "Trade detail",
                    modifier = sharedSymbolModifier,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                    )
                }
            },
            actions = {
                if (details != null) {
                    IconButton(onClick = { onEdit(details.trade.id) }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit trade")
                    }
                    IconButton(onClick = viewModel::delete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete trade")
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            details == null || metrics == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Trade not found", style = MaterialTheme.typography.bodyLarge)
                }
            }
            else -> {
                val trade = details.trade
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = buildString {
                                    append("${trade.direction.name} · ${trade.assetClass.name} · ${trade.status.name}")
                                    details.setup?.name?.let { append(" · $it") }
                                    if (trade.checklistTotal > 0) {
                                        append(" · Checklist ${trade.checklistMet}/${trade.checklistTotal}")
                                    }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PnlValueText(
                                    amount = metrics.netPnl,
                                    style = MaterialTheme.typography.headlineMedium,
                                    iconSize = 22.dp,
                                )
                                Text(
                                    text = metrics.formatRMultiple(),
                                    style = MaterialTheme.typography.titleLarge.tabular(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    if (trade.status == TradeStatus.CLOSED) {
                        OutlinedButton(
                            onClick = { onReplay(trade.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text("Replay trade", modifier = Modifier.padding(start = 8.dp))
                        }
                    }

                    DetailSectionCard(title = "Plan vs. execution") {
                        DetailRow("Planned entry", trade.plannedEntry?.toPlainString() ?: "—")
                        DetailRow("Actual avg entry", metrics.avgEntry?.toPlainString() ?: "—")
                        DetailRow("Actual avg exit", metrics.avgExit?.toPlainString() ?: "—")
                        DetailRow("Initial stop", trade.initialStop?.toPlainString() ?: "—")
                        DetailRow("Target", trade.target?.toPlainString() ?: "—")
                        DetailRow("Initial risk", metrics.initialRisk?.toPlainString() ?: "—")
                        DetailRow("Fees", metrics.totalFees.toPlainString())
                    }

                    DetailSectionCard(title = "Executions (${details.executions.size})") {
                        if (details.executions.isEmpty()) {
                            Text(
                                text = "No executions logged",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            details.executions.forEachIndexed { idx, exec ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (exec.type == ExecutionType.ENTRY) "ENTRY" else "EXIT",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (exec.type == ExecutionType.ENTRY) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                    Text(
                                        text = "${exec.quantity.toPlainString()} @ ${exec.price.toPlainString()}",
                                        style = MaterialTheme.typography.bodyMedium.tabular(),
                                    )
                                }
                            }
                        }
                    }

                    if (details.tags.isNotEmpty()) {
                        DetailSectionCard(title = "Tags") {
                            details.tags.groupBy { it.category }.forEach { (category, tags) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = category.displayName(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = tags.joinToString(", ") { it.name },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    DetailSectionCard(title = "Screenshots (${state.screenshots.size})") {
                        ScreenshotGallery(
                            screenshots = state.screenshots,
                            thumbnailSharedModifier = { shot ->
                                if (shot.id == firstBeforeScreenshotId) {
                                    sharedShotModifier
                                } else {
                                    Modifier
                                }
                            },
                            onAddClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onDelete = viewModel::deleteScreenshot,
                        )
                    }

                    if (trade.notes.isNotBlank()) {
                        DetailSectionCard(title = "Notes") {
                            Text(
                                text = trade.notes,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }

    pendingUri?.let { uri ->
        AttachScreenshotDialog(
            availableStages = listOf(
                ScreenshotStage.BEFORE,
                ScreenshotStage.DURING,
                ScreenshotStage.AFTER,
            ),
            initialStage = ScreenshotStage.AFTER,
            onConfirm = { stage, caption ->
                viewModel.addScreenshot(uri, stage, caption)
                pendingUri = null
            },
            onDismiss = { pendingUri = null },
        )
    }
}

@Composable
private fun DetailSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.tabular(),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
