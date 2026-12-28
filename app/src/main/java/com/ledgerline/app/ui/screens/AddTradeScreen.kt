package com.ledgerline.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ledgerline.app.R
import com.ledgerline.app.data.local.entity.AssetClass
import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.ui.components.PnlValueText
import com.ledgerline.app.ui.components.TagCategorySection
import com.ledgerline.app.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTradeScreen(
    tradeId: Long?,
    onBack: () -> Unit,
    viewModel: AddTradeViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showPositionCalc by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(tradeId) {
        viewModel.loadTradeIfNeeded(tradeId)
    }
    LaunchedEffect(state.savedSuccessfully) {
        if (state.savedSuccessfully) onBack()
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = if (tradeId == null) "Log trade" else "Edit trade",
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
                IconButton(onClick = { showPositionCalc = !showPositionCalc }) {
                    Icon(
                        imageVector = Icons.Rounded.Calculate,
                        contentDescription = "Position size calculator",
                    )
                }
                IconButton(
                    onClick = viewModel::save,
                    enabled = !state.isSaving,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Save trade",
                    )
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

            state.previewMetrics?.let { metrics ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "Preview Net P&L",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            PnlValueText(
                                amount = metrics.netPnl,
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "R Multiple",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = metrics.formatRMultiple(),
                                style = MaterialTheme.typography.titleMedium.tabular(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = state.symbol,
                onValueChange = viewModel::updateSymbol,
                label = { Text("Symbol (e.g. AAPL, EURUSD, BTCUSDT)") },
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

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AssetClass.entries) { assetClass ->
                    FilterChip(
                        selected = state.assetClass == assetClass,
                        onClick = { viewModel.updateAssetClass(assetClass) },
                        label = { Text(assetClass.name) },
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TradeStatus.entries) { status ->
                    FilterChip(
                        selected = state.status == status,
                        onClick = { viewModel.updateStatus(status) },
                        label = { Text(status.name) },
                    )
                }
            }

            AnimatedVisibility(visible = showPositionCalc) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Position size calculator",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.calcBalance,
                                onValueChange = viewModel::updateCalcBalance,
                                label = { Text("Balance") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = state.calcRiskPercent,
                                onValueChange = viewModel::updateCalcRiskPercent,
                                label = { Text("Risk %") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = "Suggested size: ${state.suggestedSize?.toPlainString() ?: "Enter entry & stop"}",
                            style = MaterialTheme.typography.titleSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = state.plannedEntry,
                    onValueChange = viewModel::updatePlannedEntry,
                    label = { Text("Planned entry") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.initialStop,
                    onValueChange = viewModel::updateInitialStop,
                    label = { Text("Initial stop") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.target,
                    onValueChange = viewModel::updateTarget,
                    label = { Text("Target") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Executions (partial fills)",
                    style = MaterialTheme.typography.titleSmall,
                )
                Row {
                    TextButton(onClick = { viewModel.addExecution(ExecutionType.ENTRY) }) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Text("Entry")
                    }
                    TextButton(onClick = { viewModel.addExecution(ExecutionType.EXIT) }) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Text("Exit")
                    }
                }
            }

            state.executions.forEach { draft ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (draft.type == ExecutionType.ENTRY) "IN" else "OUT",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (draft.type == ExecutionType.ENTRY) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    OutlinedTextField(
                        value = draft.price,
                        onValueChange = { viewModel.updateExecution(draft.localId, price = it) },
                        label = { Text("Price") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.quantity,
                        onValueChange = { viewModel.updateExecution(draft.localId, quantity = it) },
                        label = { Text("Qty") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewModel.removeExecution(draft.localId) }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove execution",
                        )
                    }
                }
            }

            HorizontalDivider()

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = state.fees,
                    onValueChange = viewModel::updateFees,
                    label = { Text("Fees") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.contractMultiplier,
                    onValueChange = viewModel::updateMultiplier,
                    label = { Text("Multiplier") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.conversionRate,
                    onValueChange = viewModel::updateConversionRate,
                    label = { Text("FX rate") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }

            OutlinedTextField(
                value = state.timeframe,
                onValueChange = viewModel::updateTimeframe,
                label = { Text("Timeframe (e.g. 15m, 1H, Daily)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()

            // ---- Playbook setup + rules checklist ----
            Text(
                text = "Setup",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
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

            val selectedSetup = state.setups.firstOrNull { it.id == state.selectedSetupId }
            if (selectedSetup != null && selectedSetup.rules.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Rules checklist (${state.checkedRuleIndexes.size}/${selectedSetup.rules.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        selectedSetup.rules.forEachIndexed { index, rule ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = index in state.checkedRuleIndexes,
                                    onCheckedChange = { viewModel.toggleRule(index) },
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
            } else if (state.setups.isEmpty()) {
                Text(
                    text = "No setups yet — create one in the Playbook tab to track its performance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider()

            // ---- Tags (emotion / mistake / market condition) ----
            Text(
                text = "Tags",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            TagCategory.entries.forEach { category: TagCategory ->
                TagCategorySection(
                    category = category,
                    tags = state.tagsByCategory[category].orEmpty(),
                    selectedTagIds = state.selectedTagIds,
                    onToggleTag = { tag -> viewModel.toggleTag(tag.id) },
                    onAddTag = { name -> viewModel.addTag(name, category) },
                )
            }

            HorizontalDivider()

            OutlinedTextField(
                value = state.notes,
                onValueChange = viewModel::updateNotes,
                label = { Text("Notes / trade rationale") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = viewModel::save,
                enabled = !state.isSaving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (tradeId == null) "Save trade" else "Update trade")
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
