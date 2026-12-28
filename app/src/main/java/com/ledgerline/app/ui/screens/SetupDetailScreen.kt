package com.ledgerline.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import java.math.BigDecimal
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.R
import com.ledgerline.app.data.local.entity.ScreenshotStage
import com.ledgerline.app.ui.components.AttachScreenshotDialog
import com.ledgerline.app.ui.components.PnlValueText
import com.ledgerline.app.ui.components.ScreenshotGallery
import com.ledgerline.app.ui.components.SetupEditorDialog
import com.ledgerline.app.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupDetailScreen(
    setupId: Long,
    onBack: () -> Unit,
    onOpenTrade: (Long) -> Unit,
    viewModel: SetupDetailViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showEditor by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) pendingUri = uri
    }

    LaunchedEffect(setupId) {
        viewModel.observe(setupId)
    }
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    val setup = state.setup

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(setup?.name ?: "Setup") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                    )
                }
            },
            actions = {
                if (setup != null) {
                    IconButton(onClick = { showEditor = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit setup")
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete setup")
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
            setup == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Setup not found", style = MaterialTheme.typography.bodyLarge)
                }
            }
            else -> {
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
                            if (setup.description.isNotBlank()) {
                                Text(
                                    text = setup.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val stats = state.stats
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                SetupStat(
                                    label = "Closed",
                                    value = stats?.totalTrades?.toString() ?: "0",
                                )
                                SetupStat(
                                    label = "Win rate",
                                    value = stats?.winRate?.let { "${it.toPlainString()}%" } ?: "—",
                                )
                                SetupStat(
                                    label = "Avg R",
                                    value = stats?.expectancyR?.let { "${it.toPlainString()}R" } ?: "—",
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Net P&L",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                PnlValueText(
                                    amount = stats?.totalNetPnl ?: BigDecimal.ZERO,
                                    style = MaterialTheme.typography.titleLarge,
                                    iconSize = 18.dp,
                                )
                            }
                        }
                    }

                    if (setup.rules.isNotEmpty()) {
                        SetupSectionCard(title = "Rules (${setup.rules.size})") {
                            setup.rules.forEach { rule ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 1.dp),
                                    )
                                    Text(
                                        text = rule,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    SetupSectionCard(title = "Example screenshots (${state.screenshots.size})") {
                        ScreenshotGallery(
                            screenshots = state.screenshots,
                            onAddClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onDelete = viewModel::deleteScreenshot,
                        )
                    }

                    SetupSectionCard(title = "Trades with this setup (${state.trades.size})") {
                        if (state.trades.isEmpty()) {
                            Text(
                                text = "No trades tagged with this setup yet. Pick it when logging a trade.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            state.trades.forEach { (details, metrics) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenTrade(details.trade.id) }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(
                                            text = "${details.trade.symbol} · ${details.trade.direction.name}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = details.trade.status.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    PnlValueText(
                                        amount = metrics.netPnl,
                                        style = MaterialTheme.typography.labelLarge,
                                        iconSize = 14.dp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor && setup != null) {
        SetupEditorDialog(
            existing = setup,
            onSave = { name, description, rules ->
                viewModel.saveSetup(name, description, rules)
                showEditor = false
            },
            onDismiss = { showEditor = false },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete this setup?") },
            text = {
                Text("Trades keep their history but lose the setup label. Example screenshots are removed. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteSetup()
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }

    pendingUri?.let { uri ->
        AttachScreenshotDialog(
            availableStages = listOf(ScreenshotStage.EXAMPLE),
            initialStage = ScreenshotStage.EXAMPLE,
            onConfirm = { stage, caption ->
                viewModel.addScreenshot(uri, stage, caption)
                pendingUri = null
            },
            onDismiss = { pendingUri = null },
        )
    }
}

@Composable
private fun SetupStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.tabular(),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SetupSectionCard(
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
