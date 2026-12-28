package com.ledgerline.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.R
import com.ledgerline.app.data.local.entity.MissedOutcome
import com.ledgerline.app.data.local.entity.MissedReason
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.ui.components.rememberScreenshotBitmap

/**
 * Fast missed-trade entry (create + edit). Required: symbol, direction,
 * reason. Everything else is optional so logging stays under 15 seconds.
 * Date/time defaults to now.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissedTradeScreen(
    missedTradeId: Long?,
    onBack: () -> Unit,
    viewModel: MissedTradeViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) viewModel.attachScreenshot(uri)
    }

    LaunchedEffect(missedTradeId) {
        viewModel.loadIfNeeded(missedTradeId)
    }
    LaunchedEffect(state.savedSuccessfully) {
        if (state.savedSuccessfully) onBack()
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = if (missedTradeId == null) "Log missed trade" else "Edit missed trade",
                    style = MaterialTheme.typography.titleLarge,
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
                IconButton(onClick = viewModel::save, enabled = !state.isSaving) {
                    Icon(Icons.Rounded.Check, contentDescription = "Save missed trade")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.errorMessage?.let { error ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Text(
                text = "What did you skip?",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )

            OutlinedTextField(
                value = state.symbol,
                onValueChange = viewModel::updateSymbol,
                label = { Text("Symbol (e.g. AAPL, EURUSD)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth(),
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                TradeDirection.entries.forEachIndexed { index, direction ->
                    SegmentedButton(
                        selected = state.direction == direction,
                        onClick = { viewModel.updateDirection(direction) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = TradeDirection.entries.size,
                        ),
                    ) {
                        Text(direction.name)
                    }
                }
            }

            Text(
                text = "Reason",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MissedReason.entries) { reason ->
                    FilterChip(
                        selected = state.reason == reason,
                        onClick = { viewModel.updateReason(reason) },
                        label = {
                            Text(
                                text = if (reason.isDiscipline) {
                                    "${reason.label} · discipline"
                                } else {
                                    reason.label
                                },
                            )
                        },
                    )
                }
            }

            if (state.reason.isDiscipline) {
                Text(
                    text = "Skipping at your daily limit is discipline, not hesitation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Text(
                text = "Setup (optional)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = state.selectedSetupId == null,
                        onClick = { viewModel.selectSetup(null) },
                        label = { Text("No setup") },
                    )
                }
                items(state.setups, key = { it.id }) { setup ->
                    FilterChip(
                        selected = state.selectedSetupId == setup.id,
                        onClick = { viewModel.selectSetup(setup.id) },
                        label = { Text(setup.name) },
                    )
                }
            }
            if (state.setups.isEmpty()) {
                Text(
                    text = "No setups yet — optional; create one in the Playbook tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider()

            Text(
                text = "Prices & outcome (optional — fill outcome later)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = state.entryPrice,
                    onValueChange = viewModel::updateEntryPrice,
                    label = { Text("Entry") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.stopPrice,
                    onValueChange = viewModel::updateStopPrice,
                    label = { Text("Stop") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.targetPrice,
                    onValueChange = viewModel::updateTargetPrice,
                    label = { Text("Target") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MissedOutcome.entries) { outcome ->
                    FilterChip(
                        selected = state.outcome == outcome,
                        onClick = { viewModel.updateOutcome(outcome) },
                        label = { Text(outcome.label) },
                    )
                }
            }

            OutlinedTextField(
                value = state.note,
                onValueChange = viewModel::updateNote,
                label = { Text("Note (optional)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()

            Text(
                text = "Screenshot (optional)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val screenshotPath = state.screenshotPath
            if (screenshotPath != null) {
                val bitmap = rememberScreenshotBitmap(screenshotPath, maxDimensionPx = 1024)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "Missed trade screenshot",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Image,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                        }
                        IconButton(
                            onClick = viewModel::removeScreenshot,
                            modifier = Modifier.align(Alignment.TopEnd),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove screenshot")
                        }
                    }
                }
            } else {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = null)
                    Text("Attach screenshot", modifier = Modifier.padding(start = 8.dp))
                }
            }

            state.missedAtLabel?.let { label ->
                Text(
                    text = "Missed at: $label",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = viewModel::save,
                enabled = !state.isSaving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (missedTradeId == null) "Save missed trade" else "Update missed trade")
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
